package org.offark.app.fall

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.media.AudioAttributes
import android.media.Ringtone
import android.media.RingtoneManager
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.os.IBinder
import android.os.PowerManager
import android.os.VibrationEffect
import android.os.Vibrator
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.offark.app.MainActivity
import org.offark.app.R
import org.offark.app.checkin.SosSender
import org.offark.app.platform.AndroidPlatform
import org.offark.app.platform.NotificationIds
import org.offark.app.tools.ToolsData

actual object FallPlatform {
    actual val supported: Boolean
        get() = runCatching {
            AndroidPlatform.appContext.getSystemService(SensorManager::class.java)?.getDefaultSensor(Sensor.TYPE_ACCELEROMETER) != null
        }.getOrDefault(false)

    actual fun start() {
        val ctx = AndroidPlatform.appContext
        runCatching { ContextCompat.startForegroundService(ctx, Intent(ctx, FallService::class.java)) }
    }

    actual fun stop() {
        val ctx = AndroidPlatform.appContext
        FallService.instance?.endAlarm()
        runCatching { ctx.stopService(Intent(ctx, FallService::class.java)) }
    }

    actual fun alarmEnded() { FallService.instance?.endAlarm() }

    actual fun test() {
        val s = FallService.instance
        if (s != null) s.raise(FallReason.TEST)
        else { // not watching: ring for a few seconds from here
            FallStore.alarm = FallAlarm(FallReason.TEST, System.currentTimeMillis(), System.currentTimeMillis() + 10_000)
            FallSound.start(AndroidPlatform.appContext)
            CoroutineScope(Dispatchers.Main).launch { delay(10_000); if (FallStore.alarm?.reason == FallReason.TEST) FallStore.alarm = null; FallSound.stop() }
        }
    }
}

/** The alarm's sound (the phone's alarm tone, on the alarm stream so it rings in silent mode) and vibration. */
internal object FallSound {
    private var ringtone: Ringtone? = null
    /** Since Android 12, cancel() only stops what this same Vibrator instance started (each Context has its own). */
    private var vibrator: Vibrator? = null
    fun start(ctx: Context) {
        stop()
        runCatching {
            val uri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM) ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE)
            ringtone = RingtoneManager.getRingtone(ctx, uri)?.apply {
                audioAttributes = AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM).setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build()
                if (Build.VERSION.SDK_INT >= 28) isLooping = true
                play()
            }
        }
        runCatching {
            vibrator = ctx.applicationContext.getSystemService(Vibrator::class.java)?.apply {
                val effect = VibrationEffect.createWaveform(longArrayOf(0, 800, 400), 0)
                // As an alarm, so it also vibrates in silent mode / Do not disturb
                if (Build.VERSION.SDK_INT >= 33) vibrate(effect, android.os.VibrationAttributes.createForUsage(android.os.VibrationAttributes.USAGE_ALARM))
                else @Suppress("DEPRECATION") vibrate(effect, AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM).build())
            }
        }
    }
    fun stop() {
        runCatching { ringtone?.stop() }; ringtone = null
        runCatching { vibrator?.cancel() }; vibrator = null
    }
}

/**
 * F48: a foreground service of type `health` (its prerequisite, HIGH_SAMPLING_RATE_SENSORS, is an install-time
 * permission) that reads the accelerometer about 50 times a second on its own thread, with a partial wake lock so it
 * keeps reading with the screen off. Lives only while the user has the detector on.
 */
class FallService : Service(), SensorEventListener {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var thread: HandlerThread? = null
    private var sensorHandler: Handler? = null
    private var wake: PowerManager.WakeLock? = null
    private val detector = FallDetector()
    private var countdown: Job? = null
    private var started = false

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        AndroidPlatform.appContext = applicationContext
        when (intent?.action) {
            ACTION_FINE -> { FallStore.imFine(); return START_STICKY }
            ACTION_STOP -> { FallStore.turn(false); return START_NOT_STICKY }
        }
        if (!started) {
            started = true
            ensureChannels(this)
            val type = if (Build.VERSION.SDK_INT >= 34) ServiceInfo.FOREGROUND_SERVICE_TYPE_HEALTH else 0
            val ok = runCatching { ServiceCompat.startForeground(this, NotificationIds.FALL, watching(), type) }.isSuccess
            if (!ok) { FallStore.turn(false); stopSelf(); return START_NOT_STICKY }
            instance = this
            val s = FallStore.settings
            detector.fallsOn = s.falls; detector.stillMs = s.stillMin * 60_000L
            detector.reset(System.currentTimeMillis())
            // Held for as long as the detector is on (released in onDestroy): with a time limit it used to lapse after
            // 24 h, and with the screen off the accelerometer then stopped reaching us while the notification stayed.
            wake = getSystemService(PowerManager::class.java)?.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "offark:fall")?.apply {
                setReferenceCounted(false)
                @android.annotation.SuppressLint("WakelockTimeout") acquire()
            }
            val sm = getSystemService(SensorManager::class.java)
            val acc = sm?.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
            if (sm == null || acc == null) { FallStore.turn(false); stopSelf(); return START_NOT_STICKY }
            thread = HandlerThread("fall").also { it.start() }
            sensorHandler = Handler(thread!!.looper)
            sm.registerListener(this, acc, 20_000, sensorHandler)
        } else {
            val s = FallStore.settings
            detector.fallsOn = s.falls; detector.stillMs = s.stillMin * 60_000L
        }
        return START_STICKY
    }

    /** The detector lives on the sensor thread: reset it there, never half-way through a feed. */
    private fun resetDetector() {
        val h = sensorHandler
        if (h == null) detector.reset(System.currentTimeMillis()) else h.post { detector.reset(System.currentTimeMillis()) }
    }

    override fun onSensorChanged(e: SensorEvent) {
        // Only while an alarm is counting down. Once the SOS has gone (sent != null) it keeps watching: before, it stayed
        // deaf until "Understood" was tapped in the app, and the "sent" notice can be swiped away without opening it.
        val a = FallStore.alarm
        if (a != null && a.sent == null) return
        val ev = detector.feed(System.currentTimeMillis(), e.values[0], e.values[1], e.values[2]) ?: return
        scope.launch { raise(if (ev == FallDetector.Event.FALL) FallReason.FALL else FallReason.STILL) }
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) {}

    fun raise(reason: FallReason) {
        if (FallStore.alarm?.sent == null && FallStore.alarm != null) return
        val now = System.currentTimeMillis()
        val secs = if (reason == FallReason.TEST) 10 else FallStore.settings.countdownS
        FallStore.alarm = FallAlarm(reason, now, now + secs * 1_000L)
        FallSound.start(this)
        notifyAlarm(reason, secs)
        countdown?.cancel()
        countdown = scope.launch {
            delay(secs * 1_000L)
            val a = FallStore.alarm ?: return@launch
            if (a.at != now) return@launch
            FallSound.stop()
            if (reason == FallReason.TEST) { FallStore.alarm = null; cancelAlarmNotice(); return@launch }
            val s = FallStore.settings
            val fix = if (s.withPosition) ToolsData.lastFix else null
            val text = getString(if (reason == FallReason.FALL) R.string.fall_msg_fall else R.string.fall_msg_still, s.stillMin) +
                (fix?.let { " " + getString(R.string.fall_msg_position, org.offark.app.platform.formatTime(it.timeMillis, resources.configuration.locales[0]?.language ?: "en")) } ?: "")
            // Messaging may not be ready yet (just after a reboot): keep trying for a few minutes instead of "sent to 0"
            var sent = SosSender.send(s.contacts, text, fix)
            var tries = 0
            while (sent == null && tries++ < 10) { delay(30_000); sent = SosSender.send(s.contacts, text, fix) }
            val n = sent ?: 0
            FallStore.alarm = a.copy(sent = n)
            notifySent(n)
            resetDetector()
        }
    }

    fun endAlarm() {
        countdown?.cancel(); countdown = null
        FallSound.stop()
        cancelAlarmNotice()
        resetDetector()
    }

    private fun pending(action: String, code: Int) = PendingIntent.getService(this, code, Intent(this, FallService::class.java).setAction(action),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)

    private fun openApp() = PendingIntent.getActivity(this, NotificationIds.FALL, Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)

    private fun watching(): Notification = Notification.Builder(this, CHANNEL_WATCH)
        .setSmallIcon(android.R.drawable.ic_menu_compass)
        .setContentTitle(getString(R.string.fall_notif_title))
        .setContentText(getString(R.string.fall_notif_text))
        .setOngoing(true)
        .setContentIntent(openApp())
        .addAction(Notification.Action.Builder(null, getString(R.string.fall_notif_stop), pending(ACTION_STOP, 1)).build())
        .build()

    private fun notifyAlarm(reason: FallReason, secs: Int) {
        val n = Notification.Builder(this, CHANNEL_ALARM)
            .setSmallIcon(android.R.drawable.stat_sys_warning)
            .setContentTitle(getString(R.string.fall_alarm_title))
            .setContentText(getString(if (reason == FallReason.STILL) R.string.fall_alarm_still else R.string.fall_alarm_text, secs))
            .setCategory(Notification.CATEGORY_ALARM)
            .setOngoing(true)
            .setContentIntent(openApp())
            .addAction(Notification.Action.Builder(null, getString(R.string.fall_fine), pending(ACTION_FINE, 2)).build())
            .build()
        runCatching { getSystemService(NotificationManager::class.java)?.notify(NotificationIds.FALL_ALARM, n) }
    }

    private fun notifySent(n: Int) {
        val nf = Notification.Builder(this, CHANNEL_ALARM)
            .setSmallIcon(android.R.drawable.stat_sys_warning)
            .setContentTitle(getString(R.string.fall_sent_title))
            .setContentText(getString(R.string.fall_sent_text, n))
            .setAutoCancel(true)
            .setContentIntent(openApp())
            .build()
        runCatching { getSystemService(NotificationManager::class.java)?.notify(NotificationIds.FALL_ALARM, nf) }
    }

    private fun cancelAlarmNotice() { runCatching { getSystemService(NotificationManager::class.java)?.cancel(NotificationIds.FALL_ALARM) } }

    override fun onDestroy() {
        instance = null
        runCatching { getSystemService(SensorManager::class.java)?.unregisterListener(this) }
        thread?.quitSafely(); thread = null
        countdown?.cancel()
        FallSound.stop()
        runCatching { wake?.release() }
        scope.cancel()
        super.onDestroy()
    }

    companion object {
        @Volatile var instance: FallService? = null
        private const val CHANNEL_WATCH = "fall_watch"
        private const val CHANNEL_ALARM = "fall_alarm"
        private const val ACTION_FINE = "org.offark.app.fall.FINE"
        private const val ACTION_STOP = "org.offark.app.fall.STOP"

        private fun ensureChannels(ctx: Context) {
            val nm = ctx.getSystemService(NotificationManager::class.java) ?: return
            if (nm.getNotificationChannel(CHANNEL_WATCH) == null)
                nm.createNotificationChannel(NotificationChannel(CHANNEL_WATCH, ctx.getString(R.string.fall_channel_watch), NotificationManager.IMPORTANCE_LOW))
            if (nm.getNotificationChannel(CHANNEL_ALARM) == null)
                nm.createNotificationChannel(NotificationChannel(CHANNEL_ALARM, ctx.getString(R.string.fall_channel_alarm), NotificationManager.IMPORTANCE_HIGH).apply { setSound(null, null) })
        }
    }
}
