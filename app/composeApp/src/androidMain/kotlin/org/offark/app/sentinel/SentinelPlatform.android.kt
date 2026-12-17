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
                var sum = 0.0
                for (s in buf) sum += s.toDouble() * s
                val rms = sqrt(sum / buf.size)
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
}
