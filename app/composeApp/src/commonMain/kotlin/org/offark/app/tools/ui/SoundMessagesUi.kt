package org.offark.app.tools.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.jetbrains.compose.resources.stringResource
import org.offark.app.data.AppSettings
import org.offark.app.generated.resources.*
import org.offark.app.platform.formatDateTime
import org.offark.app.platform.nowMillis
import org.offark.app.platform.shareText
import org.offark.app.tools.KeepScreenOn
import org.offark.app.tools.ModemAudio
import org.offark.app.tools.algo.SoundModem
import org.offark.app.voice.rememberMicPermissionRequest
import kotlin.math.abs
import kotlin.math.roundToInt

/** Seconds of sound kept to look for messages in: more than the longest message (about 20 s). */
private const val LISTEN_SECONDS = 24

/**
 * F65: short messages by sound. One phone plays a text as tones; another (or the same walkie-talkie channel)
 * listens and shows it. No network, no pairing; anyone near can hear it, so nothing secret.
 */
@Composable
fun SoundMessagesTool() {
    val lang = AppSettings.effectiveLanguage
    val scope = rememberCoroutineScope()
    var text by remember { mutableStateOf("") }
    var sending by remember { mutableStateOf<Job?>(null) }
    var listening by remember { mutableStateOf(false) }
    var denied by remember { mutableStateOf(false) }
    var level by remember { mutableFloatStateOf(0f) }
    val received = remember { mutableStateListOf<Pair<Long, String>>() }
    val ask = rememberMicPermissionRequest { ok, _ -> denied = !ok; if (ok) listening = true }
    if (sending != null || listening) KeepScreenOn()

    if (listening) LaunchedEffect(Unit) {
        val buf = ShortArray(SoundModem.RATE * LISTEN_SECONDS)
        var filled = 0
        var sinceDecode = 0
        ModemAudio.listen().collect { piece ->
            // Keep the last LISTEN_SECONDS of sound
            if (filled + piece.size > buf.size) {
                val drop = filled + piece.size - buf.size
                buf.copyInto(buf, 0, drop, filled); filled -= drop
            }
            piece.copyInto(buf, filled); filled += piece.size
            var peak = 0
            for (s in piece) peak = maxOf(peak, abs(s.toInt()))
            level = peak / 32768f
            sinceDecode += piece.size
            if (sinceDecode >= SoundModem.RATE) {
                sinceDecode = 0
                val snapshot = buf.copyOf(filled)
                val found = withContext(Dispatchers.Default) { SoundModem.decodeAll(snapshot) }
                if (found.isNotEmpty()) {
                    found.forEach { f -> if (f.text.isNotBlank()) received.add(0, nowMillis() to f.text) }
                    // Forget the sound up to the end of the last message: it is not read twice
                    val end = found.last().end.coerceAtMost(filled)
                    buf.copyInto(buf, 0, end, filled); filled -= end
                }
            }
        }
        listening = false
    }

    ToolColumn {
        if (!ModemAudio.supported) { OnlyAndroidCard(stringResource(Res.string.sound_web)); return@ToolColumn }
        Text(stringResource(Res.string.sound_intro), style = MaterialTheme.typography.bodyLarge)

        SectionTitle(stringResource(Res.string.sound_send_title))
        val bytes = text.encodeToByteArray().size
        OutlinedTextField(
            text, { if (it.encodeToByteArray().size <= SoundModem.MAX_BYTES) text = it }, minLines = 2,
            label = { Text(stringResource(Res.string.sound_text)) }, placeholder = { Text(stringResource(Res.string.sound_text_hint)) },
            supportingText = { Text("$bytes / ${SoundModem.MAX_BYTES} · ≈ " + stringResource(Res.string.sound_seconds, SoundModem.seconds(text).roundToInt())) },
            modifier = Modifier.fillMaxWidth(),
        )
        if (sending == null) {
            BigButton(
                stringResource(Res.string.sound_send), enabled = text.isNotBlank() && !listening, modifier = Modifier.fillMaxWidth(),
                onClick = {
                    val msg = text.trim()
                    sending = scope.launch {
                        try {
                            val sound = withContext(Dispatchers.Default) { SoundModem.encode(msg) }
                            ModemAudio.play(sound)
                        } finally { sending = null }
                    }
                },
            )
        } else {
            Text(stringResource(Res.string.sound_sending), color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.titleMedium)
            LinearProgressIndicator(Modifier.fillMaxWidth())
            OutlinedButton(onClick = { sending?.cancel() }) { Text(stringResource(Res.string.sound_stop)) }
        }
        if (listening) Text(stringResource(Res.string.sound_cant_both), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)

        HorizontalDivider()
        SectionTitle(stringResource(Res.string.sound_listen_title))
        if (!listening) {
            OutlinedButton(
                onClick = { if (ModemAudio.micPermission()) listening = true else ask() }, enabled = sending == null,
                modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp),
            ) { Text(stringResource(Res.string.sound_listen)) }
            if (denied) Text(stringResource(Res.string.sound_denied), color = MaterialTheme.colorScheme.error)
        } else {
            Text(stringResource(Res.string.sound_listening), color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.titleMedium)
            LinearProgressIndicator(progress = { (level * 3).coerceIn(0f, 1f) }, modifier = Modifier.fillMaxWidth())
            OutlinedButton(onClick = { listening = false }) { Text(stringResource(Res.string.sound_stop_listening)) }
        }
        if (received.isEmpty() && listening) WaitingRow()
        received.forEach { (at, msg) ->
            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer), modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.padding(12.dp)) {
                    Text(formatDateTime(at, lang), style = MaterialTheme.typography.bodySmall)
                    Text(msg, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    androidx.compose.material3.TextButton(onClick = { shareText(msg, msg) }) { Text(stringResource(Res.string.form_share)) }
                }
            }
        }
        NoteCard(stringResource(Res.string.sound_tip))
        Text(stringResource(Res.string.sound_privacy), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun WaitingRow() {
    androidx.compose.foundation.layout.Row(horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(8.dp)) {
        CircularProgressIndicator(Modifier.padding(2.dp).heightIn(max = 20.dp))
        Text(stringResource(Res.string.sound_waiting), style = MaterialTheme.typography.bodyMedium)
    }
}
