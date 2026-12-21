package org.offark.app.sentinel

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.net.wifi.WifiManager
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import org.offark.app.MainActivity
import org.offark.app.R
import org.offark.app.platform.AndroidPlatform
import org.offark.app.platform.NotificationIds

/**
 * Keeps sentinel mode going with the screen off or the app in the background (F45): a foreground service
 * with its notification, a CPU wake lock (sensors and the microphone keep being read) and a Wi-Fi lock (the
 * link must not doze). The work itself is in SentinelGuard / SentinelWatch, in this same process.
 * Started only from the Centinela screen (Android lets a microphone service start only then).
 */
class SentinelService : Service() {
    private var cpu: PowerManager.WakeLock? = null
    private var wifi: WifiManager.WifiLock? = null
    private var foreground = false

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        AndroidPlatform.appContext = applicationContext
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            SentinelGuard.stop(); SentinelWatch.stop()
            shutdown()
            return START_NOT_STICKY
        }
        if (intent?.hasExtra(EXTRA_TITLE) != true) return START_NOT_STICKY.also { if (!foreground) stopSelf() }
        ensureChannels(this)
        var type = if (Build.VERSION.SDK_INT >= 29) ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE else 0
        if (Build.VERSION.SDK_INT >= 30) {
            if (intent.getBooleanExtra(EXTRA_MIC, false)) type = type or ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
            if (intent.getBooleanExtra(EXTRA_CAMERA, false)) type = type or ServiceInfo.FOREGROUND_SERVICE_TYPE_CAMERA
        }
        val n = status(intent.getStringExtra(EXTRA_TITLE).orEmpty(), intent.getStringExtra(EXTRA_TEXT).orEmpty(), intent.getStringExtra(EXTRA_STOP).orEmpty())
        val ok = runCatching { ServiceCompat.startForeground(this, NotificationIds.SENTINEL, n, type) }.isSuccess
        if (!ok) { shutdown(); return START_NOT_STICKY }
        foreground = true
        if (cpu == null) cpu = (getSystemService(Context.POWER_SERVICE) as PowerManager)
            .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "OffArk:sentinel").apply { setReferenceCounted(false); acquire() }
        @Suppress("DEPRECATION")
        if (wifi == null) wifi = (applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager)
            ?.createWifiLock(WifiManager.WIFI_MODE_FULL_HIGH_PERF, "OffArk:sentinel")?.apply { setReferenceCounted(false); acquire() }
        return START_NOT_STICKY
    }

    private fun status(title: String, text: String, stopLabel: String): Notification {
        val stop = PendingIntent.getService(this, 1, Intent(this, SentinelService::class.java).setAction(ACTION_STOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        return NotificationCompat.Builder(this, CH_STATUS)
            .setSmallIcon(R.drawable.ic_stat_sentinel)
            .setContentTitle(title).setContentText(text)
            .setOngoing(true).setOnlyAlertOnce(true).setSilent(true).setShowWhen(false)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setContentIntent(openIntent(this))
            // Stopping asks to unlock the phone first (Android 12+): someone who finds it must not switch it off
            .addAction(NotificationCompat.Action.Builder(0, stopLabel, stop).setAuthenticationRequired(true).build())
            // and on the lock screen only "OffArk is watching" shows, without the button
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .build()
    }

    private fun shutdown() {
        runCatching { cpu?.release() }; cpu = null
        runCatching { wifi?.release() }; wifi = null
        if (foreground) ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        foreground = false
        stopSelf()
    }

    override fun onDestroy() {
        runCatching { cpu?.release() }; cpu = null
        runCatching { wifi?.release() }; wifi = null
        super.onDestroy()
    }

    companion object {
        private const val CH_STATUS = "sentinel"
        private const val CH_ALARM = "sentinel_alarm"
        private const val ACTION_STOP = "org.offark.app.sentinel.STOP"
        private const val EXTRA_MIC = "mic"
        private const val EXTRA_CAMERA = "camera"
        private const val EXTRA_TITLE = "title"
        private const val EXTRA_TEXT = "text"
        private const val EXTRA_STOP = "stop"

        /** [mic] / [camera]: the sentinel uses them with the screen off (each needs its permission already granted). */
        fun start(ctx: Context, mic: Boolean, camera: Boolean, title: String, text: String, stopLabel: String) {
            val i = Intent(ctx, SentinelService::class.java).putExtra(EXTRA_MIC, mic).putExtra(EXTRA_CAMERA, camera)
                .putExtra(EXTRA_TITLE, title).putExtra(EXTRA_TEXT, text).putExtra(EXTRA_STOP, stopLabel)
            runCatching { ContextCompat.startForegroundService(ctx, i) }
        }

        fun stop(ctx: Context) {
            runCatching { ctx.startService(Intent(ctx, SentinelService::class.java).setAction(ACTION_STOP)) }
        }

        /** The guard's alarm as an urgent notification (heads-up, shown on the lock screen); silent: the guard vibrates or sounds itself. */
        fun alarm(ctx: Context, title: String?, text: String) {
            val nm = ctx.getSystemService(NotificationManager::class.java) ?: return
            if (title == null) { nm.cancel(NotificationIds.SENTINEL_ALARM); return }
            ensureChannels(ctx)
            val n = NotificationCompat.Builder(ctx, CH_ALARM)
                .setSmallIcon(R.drawable.ic_stat_sentinel)
                .setContentTitle(title).setContentText(text)
                .setCategory(NotificationCompat.CATEGORY_ALARM)
                .setPriority(NotificationCompat.PRIORITY_MAX)
                .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
                .setSilent(true).setAutoCancel(true)
                .setContentIntent(openIntent(ctx))
                .build()
            runCatching { nm.notify(NotificationIds.SENTINEL_ALARM, n) }
        }

        private fun openIntent(ctx: Context): PendingIntent = PendingIntent.getActivity(
            ctx, 7, Intent(ctx, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP).putExtra(MainActivity.EXTRA_ROUTE, "tool:centinela"),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )

        private fun ensureChannels(ctx: Context) {
            val nm = ctx.getSystemService(NotificationManager::class.java) ?: return
            if (nm.getNotificationChannel(CH_STATUS) == null)
                nm.createNotificationChannel(NotificationChannel(CH_STATUS, ctx.getString(R.string.sentinel_channel_status), NotificationManager.IMPORTANCE_LOW))
            if (nm.getNotificationChannel(CH_ALARM) == null)
                nm.createNotificationChannel(NotificationChannel(CH_ALARM, ctx.getString(R.string.sentinel_channel_alarm), NotificationManager.IMPORTANCE_HIGH).apply {
                    setSound(null, null); enableVibration(false); lockscreenVisibility = Notification.VISIBILITY_PUBLIC
                })
        }
    }
}
