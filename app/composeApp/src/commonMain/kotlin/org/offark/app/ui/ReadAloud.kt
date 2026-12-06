package org.offark.app.ui

import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.stringResource
import org.offark.app.generated.resources.*
import org.offark.app.platform.KeyValueStore
import org.offark.app.platform.Speech
import org.offark.app.platform.SpeechListener
import org.offark.app.platform.VoiceStatus

/** Guide read-aloud (F39): offline TTS, foreground only, pause/resume/stop, speed. */
class ReadAloud(private val chunks: List<String>, private val lang: String) {
    enum class State { IDLE, PLAYING, PAUSED }

    var state by mutableStateOf(State.IDLE)
        private set
    var index by mutableIntStateOf(0)
        private set
    var error by mutableStateOf(false)
        private set
    var rate by mutableStateOf(savedRate())
        private set
    val size: Int get() = chunks.size

    private val listener = object : SpeechListener {
        override fun onChunk(index: Int) { this@ReadAloud.index = index }
        override fun onDone() { state = State.IDLE; index = 0 }
        override fun onError() { state = State.IDLE; error = true }
        override fun onInterrupted() { if (state == State.PLAYING) state = State.PAUSED }
    }

    fun play() {
        if (chunks.isEmpty()) return
        error = false
        state = State.PLAYING
        Speech.speak(chunks, index.coerceIn(0, chunks.lastIndex), lang, rate, listener)
    }

    fun pause() { Speech.stop(); state = State.PAUSED }

    fun stop() { Speech.stop(); state = State.IDLE; index = 0 }

    fun changeRate(r: Float) {
        rate = r
        KeyValueStore.put(RATE_KEY, r.toString())
        if (state == State.PLAYING) play() // restart the current chunk at the new speed
    }

    companion object {
        private const val RATE_KEY = "tts.rate"
        val rates = listOf(0.75f, 1f, 1.25f, 1.5f)
        fun savedRate() = KeyValueStore.get(RATE_KEY)?.toFloatOrNull()?.takeIf { it in rates } ?: 1f
    }
}

private fun rateLabel(r: Float, lang: String): String {
    val s = when (r) { 0.75f -> "0.75"; 1f -> "1"; 1.25f -> "1.25"; else -> "1.5" }
    return org.offark.app.data.localDecimal(s, lang) + "×"
}

/** Voice status for [lang], or null while checking / when the platform has no speech API. */
@Composable
fun rememberVoiceStatus(lang: String): VoiceStatus? {
    val s by produceState<VoiceStatus?>(null, lang) { value = if (Speech.supported) Speech.voiceStatus(lang) else null }
    return s
}

/** "🔊 Escuchar" button for the guide header (or a short note when no offline voice is installed). */
@Composable
fun ListenButton(reader: ReadAloud, status: VoiceStatus?, langName: String, isAndroid: Boolean) {
    when (status) {
        VoiceStatus.READY -> if (reader.state == ReadAloud.State.IDLE) OutlinedButton(
            onClick = { reader.play() }, modifier = Modifier.heightIn(min = 48.dp),
        ) {
            Icon(painterResource(Res.drawable.ic_volume), null, modifier = Modifier.size(20.dp))
            Spacer(Modifier.width(8.dp))
            Text(stringResource(Res.string.listen), style = MaterialTheme.typography.labelLarge)
        }
        // Browser: hide entirely. Android: say why there is no button.
        VoiceStatus.MISSING, VoiceStatus.NO_ENGINE -> if (isAndroid) Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(painterResource(Res.drawable.ic_volume), null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(6.dp))
            Text(
                if (status == VoiceStatus.NO_ENGINE) stringResource(Res.string.phr_no_engine) else stringResource(Res.string.listen_no_voice, langName),
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f),
            )
            TextButton(onClick = { Speech.openSettings() }, modifier = Modifier.heightIn(min = 48.dp)) { Text(stringResource(Res.string.tts_settings)) }
        }
        null -> Unit
    }
    if (reader.error) Text(stringResource(Res.string.listen_error), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
}

/** Player bar shown at the bottom of the guide while reading or paused. */
@Composable
fun ReadAloudBar(reader: ReadAloud, modifier: Modifier = Modifier) {
    if (reader.state == ReadAloud.State.IDLE) return
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        shape = RoundedCornerShape(18.dp),
        shadowElevation = 6.dp,
        modifier = modifier.fillMaxWidth().padding(12.dp)
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(18.dp)),
    ) {
        Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                val playing = reader.state == ReadAloud.State.PLAYING
                Button(
                    onClick = { if (playing) reader.pause() else reader.play() },
                    modifier = Modifier.heightIn(min = 52.dp),
                ) {
                    Icon(painterResource(if (playing) Res.drawable.ic_pause else Res.drawable.ic_play), null, modifier = Modifier.size(22.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(stringResource(if (playing) Res.string.listen_pause else Res.string.listen_resume))
                }
                OutlinedButton(onClick = { reader.stop() }, modifier = Modifier.heightIn(min = 52.dp)) {
                    Icon(painterResource(Res.drawable.ic_stop), null, modifier = Modifier.size(20.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(stringResource(Res.string.listen_stop))
                }
                Spacer(Modifier.weight(1f))
                Text(
                    stringResource(Res.string.listen_progress, reader.index + 1, reader.size),
                    style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                val speed = stringResource(Res.string.listen_speed)
                Text(speed, style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(end = 4.dp))
                ReadAloud.rates.forEach { r ->
                    val sel = reader.rate == r
                    val label = rateLabel(r, org.offark.app.data.AppSettings.effectiveLanguage)
                    if (sel) Button(onClick = {}, modifier = Modifier.heightIn(min = 44.dp).semantics { contentDescription = "$speed $label" }) { Text(label) }
                    else TextButton(onClick = { reader.changeRate(r) }, modifier = Modifier.heightIn(min = 44.dp).semantics { contentDescription = "$speed $label" }) { Text(label) }
                }
            }
        }
    }
}

/** Creates the reader for a guide and stops speech when the guide is left. */
@Composable
fun rememberReadAloud(chunks: List<String>, lang: String): ReadAloud {
    val reader = remember(chunks, lang) { ReadAloud(chunks, lang) }
    DisposableEffect(reader) { onDispose { reader.stop() } }
    return reader
}

/**
 * F39 "Lectura fácil": reads ONE step when it is tapped (tap again to stop). Shares the voice and speed of
 * the guide reader; [beforeSpeak] stops the whole-guide reading first so the two never talk over each other.
 */
class StepSpeaker(private val lang: String, private val rate: () -> Float, private val beforeSpeak: () -> Unit) {
    /** The text being spoken now, or null. */
    var speaking by mutableStateOf<String?>(null)
        private set

    private val listener = object : SpeechListener {
        override fun onChunk(index: Int) {}
        override fun onDone() { speaking = null }
        override fun onError() { speaking = null }
        override fun onInterrupted() { speaking = null }
    }

    fun toggle(text: String) {
        if (text.isBlank()) return
        if (speaking == text) { stop(); return }
        beforeSpeak()
        speaking = text
        Speech.speak(listOf(text), 0, lang, rate(), listener)
    }

    fun stop() {
        if (speaking == null) return
        Speech.stop()
        speaking = null
    }

    /** Someone else (the whole-guide reader) took over the voice. */
    fun forget() { speaking = null }
}

@Composable
fun rememberStepSpeaker(reader: ReadAloud, lang: String): StepSpeaker {
    val speaker = remember(reader, lang) { StepSpeaker(lang, { reader.rate }) { reader.stop() } }
    DisposableEffect(speaker) { onDispose { speaker.stop() } }
    return speaker
}
