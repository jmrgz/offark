package org.offark.app.tools.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.jetbrains.compose.resources.stringResource
import org.offark.app.generated.resources.*
import org.offark.app.tools.ModemAudio
import org.offark.app.tools.algo.HamModes
import org.offark.app.voice.rememberMicPermissionRequest
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.sqrt

/**
 * F78: reads RTTY and PSK31 text from the speaker of a short-wave receiver in SSB (receive only). The tone is
 * found by itself in the sound; when the station changes, the reader moves to the new one.
 */
@Composable
fun HamTextReader() {
    if (!ModemAudio.supported) return
    var listening by remember { mutableStateOf(false) }
    var denied by remember { mutableStateOf(false) }
    var psk by remember { mutableStateOf(true) }
    var inverted by remember { mutableStateOf(false) }
    var tone by remember { mutableStateOf<Double?>(null) }
    var text by remember { mutableStateOf("") }
    var level by remember { mutableFloatStateOf(0f) }
    val ask = rememberMicPermissionRequest { ok, _ -> denied = !ok; if (ok) listening = true }

    if (listening) LaunchedEffect(psk, inverted) {
        val spectrum = HamModes.Spectrum()
        var psk31: HamModes.Psk31? = null
        var rtty: HamModes.Rtty? = null
        var since = 0
        // the last seconds of sound: when a signal is found, the reader starts from them, so its beginning is not lost
        val history = ArrayDeque<ShortArray>()
        var historySize = 0
        tone = null
        try {
            ModemAudio.listen(HamModes.RATE).collect { piece ->
                var e = 0.0
                for (s in piece) e += s.toDouble() * s
                level = (sqrt(e / piece.size.coerceAtLeast(1)) / 8000).toFloat()
                spectrum.add(piece)
                since += piece.size
                if (since >= HamModes.RATE * (if (tone == null) 1 else 2) && spectrum.ready) {
                    since = 0
                    val found = withContext(Dispatchers.Default) {
                        val p = spectrum.power()
                        if (psk) HamModes.findPsk(p) else HamModes.findRtty(p)
                    }
                    val now = tone
                    // keep the reader while the same station goes on; move it when another one is clearly there
                    if (found != null && (now == null || abs(found - now) > if (psk) 25.0 else 40.0)) {
                        tone = found
                        if (psk) psk31 = HamModes.Psk31(found) else rtty = HamModes.Rtty(found, inverted = inverted)
                        val past = ShortArray(historySize).also { var at = 0; for (h in history) { h.copyInto(it, at); at += h.size } }
                        val early = withContext(Dispatchers.Default) { psk31?.feed(past) ?: rtty?.feed(past) ?: "" }
                        if (early.isNotEmpty()) text = (text + early).takeLast(TEXT_KEEP)
                    }
                }
                val got = withContext(Dispatchers.Default) { psk31?.feed(piece) ?: rtty?.feed(piece) ?: "" }
                if (got.isNotEmpty()) text = (text + got).takeLast(TEXT_KEEP)
                history.addLast(piece.copyOf()); historySize += piece.size
                while (historySize - history.first().size >= HamModes.RATE * HISTORY_SECONDS) historySize -= history.removeFirst().size
            }
        } finally { level = 0f }
    }

    HorizontalDividerSpaced()
    SectionTitle(stringResource(Res.string.ham_title))
    Text(stringResource(Res.string.ham_intro), style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        FilterChip(selected = psk, onClick = { psk = true }, label = { Text("PSK31") })
        FilterChip(selected = !psk, onClick = { psk = false }, label = { Text("RTTY") })
    }
    if (!psk) Row(verticalAlignment = Alignment.CenterVertically) {
        Text(stringResource(Res.string.ham_invert), style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
        Switch(checked = inverted, onCheckedChange = { inverted = it })
    }
    if (!listening) {
        OutlinedButton(
            onClick = { if (ModemAudio.micPermission()) listening = true else ask() },
            modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp),
        ) { Text(stringResource(Res.string.ham_listen)) }
        if (denied) Text(stringResource(Res.string.sound_denied), color = MaterialTheme.colorScheme.error)
    } else {
        val t = tone
        Text(
            if (t == null) stringResource(Res.string.ham_searching) else stringResource(Res.string.ham_signal, t.roundToInt()),
            color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.titleMedium,
        )
        LinearProgressIndicator(progress = { (level * 3).coerceIn(0f, 1f) }, modifier = Modifier.fillMaxWidth())
        OutlinedButton(onClick = { listening = false }) { Text(stringResource(Res.string.sound_stop_listening)) }
    }
    if (text.isNotEmpty()) Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant), modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(12.dp)) {
            Text(text, style = MaterialTheme.typography.bodyMedium, fontFamily = FontFamily.Monospace)
            TextButton(onClick = { text = "" }) { Text(stringResource(Res.string.dtmf_clear)) }
        }
    }
    NoteCard(stringResource(Res.string.ham_note))
}

private const val TEXT_KEEP = 3000
private const val HISTORY_SECONDS = 4

@Composable
private fun HorizontalDividerSpaced() = androidx.compose.material3.HorizontalDivider(Modifier.padding(vertical = 4.dp))
