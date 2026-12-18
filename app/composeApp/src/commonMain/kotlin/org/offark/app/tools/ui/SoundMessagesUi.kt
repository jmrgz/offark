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
    var denied by remember { mutableStateOf(false) }
    var level by remember { mutableFloatStateOf(0f) }
    val received = remember { mutableStateListOf<Pair<Long, String>>() }
    val ask = rememberMicPermissionRequest { ok, _ -> denied = !ok; if (ok) listening = true }
    // F70: photos by sound (SSTV Robot36), sent and received alongside the text messages
    val sstv = remember { SstvReceiver() }
    var rxLines by remember { mutableIntStateOf(0) }
    var rxPreview by remember { mutableStateOf<ImageBitmap?>(null) }
    val photos = remember { mutableStateListOf<Pair<Long, IntArray>>() }
    var photoToSend by remember { mutableStateOf<IntArray?>(null) }
    var photoFailed by remember { mutableStateOf(false) }
    val picker = rememberDocPicker(
        onPages = { pages ->
            photoFailed = false
            scope.launch {
                val px = withContext(Dispatchers.Default) { pages.firstOrNull()?.let { fitForSstv(it) } }
                if (px == null) photoFailed = true else photoToSend = px
            }
        },
        onFailed = { photoFailed = true },
    )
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
            // Photos: the SSTV receiver reads the same sound as it comes
            val done = sstv.completed
            withContext(Dispatchers.Default) { sstv.add(piece) }
            if (sstv.completed > done) {
                photos.add(0, nowMillis() to sstv.pixels.copyOf()); rxLines = 0; rxPreview = null
            } else if (sstv.state == SstvReceiver.State.SEARCH) {
                if (rxPreview != null) { rxPreview = null; rxLines = 0 } // a start that came to nothing
            } else if (sstv.lines != rxLines) {
                rxLines = sstv.lines
                val px = sstv.pixels.copyOf()
                rxPreview = withContext(Dispatchers.Default) { bitmapOf(px) }
            }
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
        SectionTitle(stringResource(Res.string.sound_photo_title))
        Text(stringResource(Res.string.sound_photo_text), style = MaterialTheme.typography.bodyMedium)
        if (picker.available) Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = picker.takePhoto, enabled = sending == null, modifier = Modifier.weight(1f).heightIn(min = 56.dp)) {
                Icon(painterResource(Res.drawable.ic_camera), null, modifier = Modifier.size(18.dp)); Text("  " + stringResource(Res.string.docs_photo))
            }
            OutlinedButton(onClick = picker.pickImages, enabled = sending == null, modifier = Modifier.weight(1f).heightIn(min = 56.dp)) {
                Text(stringResource(Res.string.docs_gallery))
            }
        }
        if (photoFailed) Text(stringResource(Res.string.docs_failed), color = MaterialTheme.colorScheme.error)
        photoToSend?.let { px ->
            val preview = remember(px) { bitmapOf(px) }
            if (preview != null) Image(preview, null, contentScale = ContentScale.Fit, modifier = Modifier.fillMaxWidth().aspectRatio(4f / 3))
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
            Text(stringResource(Res.string.sound_photo_receiving, rxLines, Sstv.H), color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.titleMedium)
            Image(img, null, contentScale = ContentScale.Fit, modifier = Modifier.fillMaxWidth().aspectRatio(4f / 3))
        }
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
            if (img != null) Image(img, null, contentScale = ContentScale.Fit, modifier = Modifier.fillMaxWidth().aspectRatio(4f / 3))
            if (saved) Text(stringResource(Res.string.sound_photo_saved), color = MaterialTheme.colorScheme.primary)
            else TextButton(onClick = {
                saved = true
                scope.launch { Documents.vault.add(title, DocCategory.OTHER, listOf(Sstv.toBmp(px))) }
            }) { Text(stringResource(Res.string.sound_photo_save)) }
        }
    }
}

private fun bitmapOf(px: IntArray): ImageBitmap? = runCatching { Sstv.toBmp(px).decodeToImageBitmap() }.getOrNull()

/** A photo (JPEG bytes from the picker) as the 320 x 240 picture SSTV sends. */
private fun fitForSstv(jpeg: ByteArray): IntArray? = runCatching {
    val img = jpeg.decodeToImageBitmap()
    val map = img.toPixelMap()
    Sstv.fit(img.width, img.height) { x, y -> map[x, y].toArgb() }
}.getOrNull()
