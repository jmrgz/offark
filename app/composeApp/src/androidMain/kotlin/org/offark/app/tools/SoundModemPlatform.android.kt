package org.offark.app.tools

import android.Manifest
import android.annotation.SuppressLint
import android.content.pm.PackageManager
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.AudioTrack
import android.media.MediaRecorder
import androidx.core.content.ContextCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import org.offark.app.platform.AndroidPlatform
import org.offark.app.tools.algo.SoundModem
import kotlin.coroutines.coroutineContext

actual object ModemAudio {
    private val ctx get() = AndroidPlatform.appContext
    actual val supported = true

    actual fun micPermission(): Boolean =
        ContextCompat.checkSelfPermission(ctx, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED

    actual suspend fun play(samples: ShortArray) {
        val track = withContext(Dispatchers.IO) {
            runCatching {
                AudioTrack.Builder()
                    .setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build())
                    .setAudioFormat(AudioFormat.Builder().setEncoding(AudioFormat.ENCODING_PCM_16BIT).setSampleRate(SoundModem.RATE).setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build())
                    .setBufferSizeInBytes(samples.size * 2)
                    .setTransferMode(AudioTrack.MODE_STATIC)
                    .build()
                    .also { it.write(samples, 0, samples.size) }
            }.getOrNull()
        } ?: return
        try {
            track.play()
            delay(samples.size * 1000L / SoundModem.RATE + 150)
        } finally {
            runCatching { track.stop() }
            track.release()
        }
    }

    /** VOICE_RECOGNITION: no noise suppression or echo cancelling, which would eat the tones. */
    @SuppressLint("MissingPermission")
    actual fun listen(): Flow<ShortArray> = flow {
        if (!micPermission()) return@flow
        val rate = SoundModem.RATE
        val piece = rate / 4
        val min = AudioRecord.getMinBufferSize(rate, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)
        if (min <= 0) return@flow
        val rec = runCatching {
            AudioRecord(MediaRecorder.AudioSource.VOICE_RECOGNITION, rate, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, maxOf(min, piece * 4))
        }.getOrNull() ?: return@flow
        if (rec.state != AudioRecord.STATE_INITIALIZED) { rec.release(); return@flow }
        try {
            rec.startRecording()
            while (coroutineContext.isActive) {
                val buf = ShortArray(piece)
                var got = 0
                while (got < piece) {
                    val n = rec.read(buf, got, piece - got)
                    if (n <= 0) return@flow
                    got += n
                }
                emit(buf)
            }
        } finally {
            runCatching { rec.stop() }
            rec.release()
        }
    }.flowOn(Dispatchers.IO)
}
