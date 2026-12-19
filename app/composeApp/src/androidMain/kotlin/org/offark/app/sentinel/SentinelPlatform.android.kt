package org.offark.app.sentinel

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import androidx.core.content.ContextCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.isActive
import kotlin.coroutines.coroutineContext
import kotlin.math.log10
import kotlin.math.sqrt
import org.offark.app.platform.AndroidPlatform
import org.offark.app.tools.algo.Vec3

actual object SentinelPlatform {
    private val ctx: Context get() = AndroidPlatform.appContext

    actual val supported: Boolean = true

    actual fun hasMicrophone(): Boolean = ctx.packageManager.hasSystemFeature(PackageManager.FEATURE_MICROPHONE)

    actual fun micPermission(): Boolean =
        ContextCompat.checkSelfPermission(ctx, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED

    /** 16 kHz mono; one RMS level per 1600 samples. The samples are dropped right after: nothing is kept. */
    @SuppressLint("MissingPermission")
    private const val SLICE = 320 // 20 ms at 16 kHz

    actual fun noiseLevels(): Flow<Double> = flow {
        if (!micPermission()) return@flow
        val rate = 16_000
        val min = AudioRecord.getMinBufferSize(rate, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)
        if (min <= 0) return@flow
        val rec = runCatching {
            AudioRecord(MediaRecorder.AudioSource.MIC, rate, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, maxOf(min, 3200 * 2))
        }.getOrNull() ?: return@flow
        if (rec.state != AudioRecord.STATE_INITIALIZED) { rec.release(); return@flow }
        val buf = ShortArray(1600)
        try {
            rec.startRecording()
            while (coroutineContext.isActive) {
                var got = 0
                while (got < buf.size) {
                    val n = rec.read(buf, got, buf.size - got)
                    if (n <= 0) return@flow
                    got += n
                }
                // The loudest 20 ms slice of the 100 ms: a clap or a bang is not diluted in the average
                var rms = 0.0
                for (start in 0 until buf.size step SLICE) {
                    var sum = 0.0
                    for (i in start until minOf(start + SLICE, buf.size)) sum += buf[i].toDouble() * buf[i]
                    rms = maxOf(rms, sqrt(sum / SLICE))
                }
                emit(if (rms < 1.0) -96.0 else 20 * log10(rms / 32768.0))
            }
        } finally {
            runCatching { rec.stop() }
            rec.release()
        }
    }.flowOn(Dispatchers.IO)

    actual fun acceleration(): Flow<Vec3> = callbackFlow {
        val sm = ctx.getSystemService(Context.SENSOR_SERVICE) as? SensorManager
        val sensor = sm?.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
        if (sm == null || sensor == null) { close(); return@callbackFlow }
        val listener = object : SensorEventListener {
            override fun onSensorChanged(e: SensorEvent) { trySend(Vec3(e.values[0].toDouble(), e.values[1].toDouble(), e.values[2].toDouble())) }
            override fun onAccuracyChanged(sensor: Sensor, accuracy: Int) {}
        }
        sm.registerListener(listener, sensor, SensorManager.SENSOR_DELAY_GAME)
        awaitClose { sm.unregisterListener(listener) }
    }

    actual fun lanAddresses(): List<String> = SentinelLink.lanAddresses()

    actual fun listen(port: Int, onLink: (LineLink) -> Unit): Int = SentinelLink.listen(port, onLink)

    actual fun stopListening() = SentinelLink.stopListening()

    actual suspend fun connect(hosts: List<String>, port: Int): LineLink? = SentinelLink.connect(hosts, port)

    actual fun keepRunning(role: String?, title: String, text: String, stopLabel: String) {
        if (role == null) SentinelService.stop(ctx)
        // A microphone or camera service needs that permission already granted (Android 14); without, the link only
        else SentinelService.start(ctx, role == "watch" && micPermission(), role == "watch" && SentinelWatch.cameraOn && cameraPermission(), title, text, stopLabel)
    }

    actual fun alarmNotice(title: String?, text: String) = SentinelService.alarm(ctx, title, text)

    actual fun alarmVibrate(ms: Long) {
        runCatching {
            val v: android.os.Vibrator? = if (android.os.Build.VERSION.SDK_INT >= 31)
                (ctx.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? android.os.VibratorManager)?.defaultVibrator
            else @Suppress("DEPRECATION") (ctx.getSystemService(Context.VIBRATOR_SERVICE) as? android.os.Vibrator)
            if (v?.hasVibrator() != true) return
            val effect = android.os.VibrationEffect.createOneShot(ms, android.os.VibrationEffect.DEFAULT_AMPLITUDE)
            if (android.os.Build.VERSION.SDK_INT >= 33) v.vibrate(effect, android.os.VibrationAttributes.createForUsage(android.os.VibrationAttributes.USAGE_ALARM))
            else @Suppress("DEPRECATION") v.vibrate(effect, android.media.AudioAttributes.Builder().setUsage(android.media.AudioAttributes.USAGE_ALARM).build())
        }
    }

    actual fun hasCamera(): Boolean = SentinelCamera.hasCamera(ctx)
    // The sensor's angle minus the screen's turn: a phone in landscape sees the picture upright too
    actual fun cameraRotation(): Int {
        @Suppress("DEPRECATION")
        val screen = when (ctx.getSystemService(android.view.WindowManager::class.java)?.defaultDisplay?.rotation) {
            android.view.Surface.ROTATION_90 -> 90
            android.view.Surface.ROTATION_180 -> 180
            android.view.Surface.ROTATION_270 -> 270
            else -> 0
        }
        return ((SentinelCamera.rotation(ctx) - screen) % 360 + 360) % 360
    }

    actual fun notificationsBlocked(): Boolean = !androidx.core.app.NotificationManagerCompat.from(ctx).areNotificationsEnabled()

    actual fun openNotificationSettings() {
        val i = android.content.Intent(android.provider.Settings.ACTION_APP_NOTIFICATION_SETTINGS)
            .putExtra(android.provider.Settings.EXTRA_APP_PACKAGE, ctx.packageName)
            .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
        runCatching { ctx.startActivity(i) }
    }

    actual fun cameraPermission(): Boolean =
        ContextCompat.checkSelfPermission(ctx, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED

    actual fun cameraFrames(photos: Boolean): Flow<ByteArray> = if (cameraPermission()) SentinelCamera.frames(ctx, photos = photos) else kotlinx.coroutines.flow.emptyFlow()
    actual suspend fun snapshot(): ByteArray? = SentinelCamera.snapshot(cameraRotation())
    actual fun fastCameraFrames(w: Int, h: Int): Flow<ByteArray> =
        if (cameraPermission()) SentinelCamera.frames(ctx, w, h, frameMs = 30, fast = true) else kotlinx.coroutines.flow.emptyFlow()

    private var hotspot: org.offark.app.kit.share.LocalHotspot? = null

    actual fun startHotspot(onStarted: (ssid: String, password: String?) -> Unit, onFailed: (incompatible: Boolean) -> Unit, onStopped: () -> Unit) {
        val h = hotspot ?: org.offark.app.kit.share.LocalHotspot(ctx).also { hotspot = it }
        h.start { ev ->
            when (ev) {
                is org.offark.app.kit.share.LocalHotspot.Event.Started -> onStarted(ev.ssid, ev.passphrase)
                is org.offark.app.kit.share.LocalHotspot.Event.Failed -> { hotspot = null; onFailed(ev.incompatible) }
                org.offark.app.kit.share.LocalHotspot.Event.Stopped -> { hotspot = null; onStopped() }
            }
        }
    }

    actual fun stopHotspot() { hotspot?.stop(); hotspot = null }

    actual fun log(msg: String) { android.util.Log.i("OffArkSentinel", msg) }
}
