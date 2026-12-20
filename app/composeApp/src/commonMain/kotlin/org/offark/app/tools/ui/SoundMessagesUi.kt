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
import org.offark.app.tools.algo.Aprs
import org.offark.app.tools.algo.Dtmf
import org.offark.app.tools.algo.SoundModem
import org.offark.app.tools.algo.UltraModem
import org.offark.app.tools.algo.Sstv
import org.offark.app.tools.algo.SstvReceiver
import org.offark.app.tools.DocCategory
import org.offark.app.tools.Documents
import org.offark.app.tools.rememberDocPicker
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.MutableState
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Slider
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.layout.ContentScale
import org.jetbrains.compose.resources.decodeToImageBitmap
import org.jetbrains.compose.resources.painterResource
import androidx.compose.material3.Icon
import androidx.compose.material3.TextButton
import androidx.compose.foundation.layout.size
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
    // F74: discreet mode, the text messages in ultrasound (photos and keypad tones stay audible)
    var discreet by remember { mutableStateOf(false) }
    val modem = if (discreet) UltraModem else SoundModem
    var denied by remember { mutableStateOf(false) }
    var level by remember { mutableFloatStateOf(0f) }
    val received = remember { mutableStateListOf<Pair<Long, String>>() }
    // F76: keypad tones (DTMF) heard on the same microphone
    val dtmf = remember { Dtmf.Decoder() }
    var keysHeard by remember { mutableStateOf("") }
    // F75: APRS packets of radio amateurs, heard through a walkie on the same microphone
    val aprs = remember { Aprs.Receiver() }
    val packets = remember { mutableStateListOf<Pair<Long, Aprs.Packet>>() }
    val ask = rememberMicPermissionRequest { ok, _ -> denied = !ok; if (ok) listening = true }
    // F70: photos by sound (SSTV Robot36), sent and received alongside the text messages
    val sstv = remember { SstvReceiver() }
    var rxLines by remember { mutableIntStateOf(0) }
    var rxPreview by remember { mutableStateOf<ImageBitmap?>(null) }
    val photos = remember { mutableStateListOf<Pair<Long, IntArray>>() }
    var source by remember { mutableStateOf<SourcePhoto?>(null) }
    val framing = remember { mutableStateOf(Sstv.Framing()) }
    var photoToSend by remember { mutableStateOf<IntArray?>(null) }
    var photoFailed by remember { mutableStateOf(false) }
    val picker = rememberDocPicker(
        onPages = { pages ->
            photoFailed = false
            scope.launch {
                val src = withContext(Dispatchers.Default) { pages.firstOrNull()?.let { SourcePhoto.of(it) } }
                if (src == null) photoFailed = true else { framing.value = Sstv.Framing(); source = src }
            }
        },
        onFailed = { photoFailed = true },
    )
    // The picture that will be sent, redone whenever the framing changes
    val currentFraming = framing.value
    LaunchedEffect(source, currentFraming) {
        val src = source
        photoToSend = if (src == null) null else withContext(Dispatchers.Default) { Sstv.frame(src.w, src.h, currentFraming, src::at) }
    }
    if (sending != null || listening) KeepScreenOn()

    if (listening) LaunchedEffect(discreet) {
        val m = modem
        val buf = ShortArray(m.rate * LISTEN_SECONDS)
        var filled = 0
        var sinceDecode = 0
        ModemAudio.listen(m.rate).collect { piece ->
            // Keep the last LISTEN_SECONDS of sound
            if (filled + piece.size > buf.size) {
                val drop = filled + piece.size - buf.size
                buf.copyInto(buf, 0, drop, filled); filled -= drop
            }
            piece.copyInto(buf, filled); filled += piece.size
            var peak = 0
            for (s in piece) peak = maxOf(peak, abs(s.toInt()))
            level = peak / 32768f
            if (APRS_ENABLED && m === SoundModem) {
                val heard = withContext(Dispatchers.Default) { aprs.feed(piece) }
                heard.forEach { packets.add(0, nowMillis() to it) }
                while (packets.size > APRS_KEEP) packets.removeAt(packets.lastIndex)
            }
            if (m === SoundModem) dtmf.feed(piece).let { if (it.isNotEmpty()) keysHeard = (keysHeard + it).takeLast(DTMF_KEEP) }
            if (m === SoundModem) {
            // Photos: the SSTV receiver reads the same sound as it comes
            val done = sstv.completed
            withContext(Dispatchers.Default) { sstv.add(piece) }
            if (sstv.completed > done) {
                photos.add(0, nowMillis() to sstv.pixels.copyOf(Sstv.W * sstv.height)); rxLines = 0; rxPreview = null
            } else if (sstv.state == SstvReceiver.State.SEARCH) {
                if (rxPreview != null) { rxPreview = null; rxLines = 0 } // a start that came to nothing
            } else if (sstv.lines != rxLines) {
                rxLines = sstv.lines
                val px = sstv.pixels.copyOf(Sstv.W * sstv.height)
                rxPreview = withContext(Dispatchers.Default) { bitmapOf(px) }
            }
            }
            sinceDecode += piece.size
            if (sinceDecode >= m.rate) {
                sinceDecode = 0
                val snapshot = buf.copyOf(filled)
                val found = withContext(Dispatchers.Default) { m.decodeAll(snapshot) }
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
        Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
            Text(stringResource(Res.string.sound_discreet), style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
            androidx.compose.material3.Switch(checked = discreet, enabled = sending == null, onCheckedChange = { discreet = it })
        }
        if (discreet) NoteCard(stringResource(Res.string.sound_discreet_note))
        val bytes = text.encodeToByteArray().size
        OutlinedTextField(
            text, { if (it.encodeToByteArray().size <= modem.MAX_BYTES) text = it }, minLines = 2,
            label = { Text(stringResource(Res.string.sound_text)) }, placeholder = { Text(stringResource(Res.string.sound_text_hint)) },
            supportingText = { Text("$bytes / ${modem.MAX_BYTES} · ≈ " + stringResource(Res.string.sound_seconds, modem.seconds(text).roundToInt())) },
            modifier = Modifier.fillMaxWidth(),
        )
        if (sending == null) {
            BigButton(
                stringResource(Res.string.sound_send), enabled = text.isNotBlank() && !listening, modifier = Modifier.fillMaxWidth(),
                onClick = {
                    val msg = text.trim()
                    val m = modem
                    sending = scope.launch {
                        try {
                            val sound = withContext(Dispatchers.Default) { m.encode(msg) }
                            ModemAudio.play(sound, m.rate)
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
        SectionTitle(stringResource(Res.string.sound_photo_title))
        Text(stringResource(Res.string.sound_photo_text), style = MaterialTheme.typography.bodyMedium)
        Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer), modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.padding(12.dp)) {
                Text(stringResource(Res.string.sound_photo_tips_title), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                Text(stringResource(Res.string.sound_photo_tips), style = MaterialTheme.typography.bodyMedium)
            }
        }
        if (picker.available) Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = picker.takePhoto, enabled = sending == null, modifier = Modifier.weight(1f).heightIn(min = 56.dp)) {
                Icon(painterResource(Res.drawable.ic_camera), null, modifier = Modifier.size(18.dp)); Text("  " + stringResource(Res.string.docs_photo))
            }
            OutlinedButton(onClick = picker.pickImages, enabled = sending == null, modifier = Modifier.weight(1f).heightIn(min = 56.dp)) {
                Text(stringResource(Res.string.docs_gallery))
            }
        }
        if (photoFailed) Text(stringResource(Res.string.docs_failed), color = MaterialTheme.colorScheme.error)
        source?.let { src ->
            PhotoFramer(src, framing, photoToSend, enabled = sending == null, onRemove = { source = null })
        }
        photoToSend?.let { px ->
            if (sending == null) BigButton(
                stringResource(Res.string.sound_photo_send, Sstv.SECONDS.roundToInt()), enabled = !listening, modifier = Modifier.fillMaxWidth(),
                onClick = {
                    sending = scope.launch {
                        try {
                            val sound = withContext(Dispatchers.Default) { Sstv.encode(px) }
                            ModemAudio.play(sound)
                        } finally { sending = null }
                    }
                },
            )
        }

        HorizontalDivider()
        DtmfKeypad(enabled = sending == null && !listening, onPlay = { keys ->
            sending = scope.launch {
                try {
                    val sound = withContext(Dispatchers.Default) { Dtmf.sequence(keys) }
                    ModemAudio.play(sound)
                } finally { sending = null }
            }
        })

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
        if (received.isEmpty() && photos.isEmpty() && listening && rxPreview == null) WaitingRow()
        rxPreview?.let { img ->
            Text(stringResource(Res.string.sound_photo_receiving, rxLines, sstv.height) + " · " + sstv.modeName, color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.titleMedium)
            Image(img, null, contentScale = ContentScale.Fit, modifier = Modifier.fillMaxWidth().aspectRatio(Sstv.W.toFloat() / sstv.height))
        }
        if (keysHeard.isNotEmpty()) Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.tertiaryContainer), modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.padding(12.dp)) {
                Text(stringResource(Res.string.dtmf_heard), style = MaterialTheme.typography.bodySmall)
                Text(keysHeard.toList().joinToString(" "), style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold, fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace)
                TextButton(onClick = { keysHeard = "" }) { Text(stringResource(Res.string.dtmf_clear)) }
            }
        }
        packets.forEach { (at, pk) -> AprsCard(at, pk, lang) }
        photos.forEach { (at, px) -> ReceivedPhoto(at, px) }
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
        if (APRS_ENABLED) NoteCard(stringResource(Res.string.aprs_note))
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

/** A received picture, with "save in Documentos" (kept encrypted like any other document). */
@Composable
private fun ReceivedPhoto(at: Long, px: IntArray) {
    val lang = AppSettings.effectiveLanguage
    val scope = rememberCoroutineScope()
    val img = remember(px) { bitmapOf(px) }
    var saved by remember(px) { mutableStateOf(false) }
    val title = stringResource(Res.string.sound_photo_doc, formatDateTime(at, lang))
    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer), modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(12.dp)) {
            Text(formatDateTime(at, lang), style = MaterialTheme.typography.bodySmall)
            if (img != null) Image(img, null, contentScale = ContentScale.Fit, modifier = Modifier.fillMaxWidth().aspectRatio(Sstv.W.toFloat() / (px.size / Sstv.W)))
            if (saved) Text(stringResource(Res.string.sound_photo_saved), color = MaterialTheme.colorScheme.primary)
            else TextButton(onClick = {
                saved = true
                scope.launch { Documents.vault.add(title, DocCategory.OTHER, listOf(Sstv.toBmp(px, Sstv.W, px.size / Sstv.W))) }
            }) { Text(stringResource(Res.string.sound_photo_save)) }
        }
    }
}

private fun bitmapOf(px: IntArray): ImageBitmap? = runCatching { Sstv.toBmp(px, Sstv.W, px.size / Sstv.W).decodeToImageBitmap() }.getOrNull()

/** The photo chosen to send, as plain pixels (0xAARRGGBB), up to [org.offark.app.tools.DOC_MAX_SIDE] a side. */
private class SourcePhoto(val w: Int, val h: Int, private val px: IntArray) {
    fun at(x: Int, y: Int) = px[y * w + x]

    companion object {
        fun of(jpeg: ByteArray): SourcePhoto? = runCatching {
            val img = jpeg.decodeToImageBitmap()
            val buf = IntArray(img.width * img.height)
            img.readPixels(buf)
            SourcePhoto(img.width, img.height, buf)
        }.getOrNull()
    }
}

/**
 * Small assistant before sending: crop (drag the photo to choose the part, zoom with the slider) or send it whole
 * with dark bars, and turn it. What is shown is exactly the picture that will be sent.
 */
@Composable
private fun PhotoFramer(src: SourcePhoto, framing: MutableState<Sstv.Framing>, picture: IntArray?, enabled: Boolean, onRemove: () -> Unit) {
    val f = framing.value
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        FilterChip(
            selected = !f.whole, enabled = enabled, onClick = { framing.value = framing.value.copy(whole = false) },
            label = { Text(stringResource(Res.string.sound_photo_crop)) }, modifier = Modifier.heightIn(min = 48.dp),
        )
        FilterChip(
            selected = f.whole, enabled = enabled, onClick = { framing.value = framing.value.copy(whole = true) },
            label = { Text(stringResource(Res.string.sound_photo_whole)) }, modifier = Modifier.heightIn(min = 48.dp),
        )
        OutlinedButton(onClick = { framing.value = framing.value.turned() }, enabled = enabled, modifier = Modifier.heightIn(min = 48.dp)) {
            Text("↻ " + stringResource(Res.string.sound_photo_rotate))
        }
    }
    val img = remember(picture) { picture?.let { bitmapOf(it) } }
    Box(
        Modifier.fillMaxWidth().aspectRatio(4f / 3).pointerInput(src, enabled) {
            if (!enabled) return@pointerInput
            detectDragGestures { change, d ->
                val cur = framing.value
                if (cur.whole) return@detectDragGestures
                change.consume()
                // Dragging moves the photo under the frame, like a viewfinder
                val (rw, rh) = Sstv.turnedSize(src.w, src.h, cur.turns)
                val c = Sstv.cropOf(src.w, src.h, cur)
                framing.value = Sstv.clamp(src.w, src.h, cur.copy(cx = cur.cx - d.x / size.width * c[2] / rw, cy = cur.cy - d.y / size.height * c[3] / rh))
            }
        },
    ) {
        if (img != null) Image(img, null, contentScale = ContentScale.FillBounds, modifier = Modifier.fillMaxSize())
    }
    if (!f.whole) {
        Text(stringResource(Res.string.sound_photo_drag), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
            Text(stringResource(Res.string.sound_photo_zoom) + "  ", style = MaterialTheme.typography.bodyMedium)
            Slider(
                value = f.zoom.toFloat(), enabled = enabled, valueRange = 1f..Sstv.MAX_ZOOM.toFloat(),
                onValueChange = { framing.value = Sstv.clamp(src.w, src.h, framing.value.copy(zoom = it.toDouble())) },
                modifier = Modifier.weight(1f),
            )
        }
    }
    TextButton(onClick = onRemove, enabled = enabled) { Text(stringResource(Res.string.sound_photo_remove)) }
}

private const val DTMF_KEEP = 64

/** F76: a phone keypad that plays its tones, one key at a time or a whole sequence. */
@Composable
private fun DtmfKeypad(enabled: Boolean, onPlay: (String) -> Unit) {
    var seq by remember { mutableStateOf("") }
    SectionTitle(stringResource(Res.string.dtmf_title))
    Text(stringResource(Res.string.dtmf_text), style = MaterialTheme.typography.bodyMedium)
    for (row in Dtmf.KEYS) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            for (k in row) {
                OutlinedButton(
                    onClick = { seq = (seq + k).takeLast(DTMF_KEEP); onPlay(k.toString()) }, enabled = enabled,
                    modifier = Modifier.weight(1f).heightIn(min = 52.dp),
                ) { Text(k.toString(), style = MaterialTheme.typography.titleLarge) }
            }
        }
    }
    OutlinedTextField(
        seq, { v -> seq = v.uppercase().filter { it in Dtmf.ALL }.takeLast(DTMF_KEEP) }, singleLine = true,
        label = { Text(stringResource(Res.string.dtmf_seq)) }, modifier = Modifier.fillMaxWidth(),
    )
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedButton(onClick = { onPlay(seq) }, enabled = enabled && seq.isNotEmpty()) { Text(stringResource(Res.string.dtmf_play)) }
        TextButton(onClick = { seq = "" }, enabled = seq.isNotEmpty()) { Text(stringResource(Res.string.dtmf_clear)) }
    }
}

private const val APRS_KEEP = 50

/**
 * F75 APRS is hidden (owner's decision, 19 Dec 2026): through PC speakers it did not decode on the phone, and it is
 * of little use to most people. Turn it on only after it reads packets from a real walkie-talkie.
 */
private const val APRS_ENABLED = false

/** F75: one APRS packet heard: who, to whom, the text, and the place on the map when it has one. */
@Composable
private fun AprsCard(at: Long, p: Aprs.Packet, lang: String) {
    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer), modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(12.dp)) {
            Text("📡 APRS · " + formatDateTime(at, lang), style = MaterialTheme.typography.bodySmall)
            Text(p.source + (p.to?.let { " → $it" } ?: ""), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            if (p.text.isNotBlank()) Text(p.text, style = MaterialTheme.typography.bodyLarge)
            val la = p.lat; val lo = p.lon
            if (la != null && lo != null) {
                Text(org.offark.app.tools.algo.Coords.fixed(la, 5) + ", " + org.offark.app.tools.algo.Coords.fixed(lo, 5), style = MaterialTheme.typography.bodyMedium)
                TextButton(onClick = {
                    org.offark.app.maps.ui.MapNav.open("tool:mapa?v=ver&lat=${org.offark.app.tools.algo.Coords.fixed(la, 6)}&lon=${org.offark.app.tools.algo.Coords.fixed(lo, 6)}")
                }) { Text(stringResource(Res.string.aprs_map)) }
            }
        }
    }
}
