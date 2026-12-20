package org.offark.app.qrfile.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import org.jetbrains.compose.resources.decodeToImageBitmap
import org.jetbrains.compose.resources.stringResource
import org.offark.app.generated.resources.*
import org.offark.app.messages.QrCode
import org.offark.app.qrfile.Preview
import org.offark.app.qrfile.QrCamera
import org.offark.app.qrfile.QrFile
import org.offark.app.qrfile.rememberAnyFilePicker
import org.offark.app.qrfile.rememberAnyFileSaver
import org.offark.app.sentinel.SentinelPlatform
import org.offark.app.sentinel.rememberCameraPermissionRequest
import org.offark.app.tools.KeepScreenOn
import org.offark.app.tools.MaxBrightness
import org.offark.app.tools.algo.Sstv
import org.offark.app.tools.ui.BigButton
import org.offark.app.tools.ui.NoteCard
import org.offark.app.tools.ui.OnlyAndroidCard
import org.offark.app.tools.ui.ToolColumn
import kotlin.math.roundToInt

private val SPEEDS = listOf(2, 4, 6) // codes a second

/** F73: files from screen to camera as a loop of QR codes. */
@Composable
fun QrFileTool(onOpenWhiteboard: () -> Unit = {}) {
    var receiving by remember { mutableStateOf(false) }
    QrFileWhiteboard.open = onOpenWhiteboard
    ToolColumn {
        Text(stringResource(Res.string.qf_intro), style = MaterialTheme.typography.bodyLarge)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(selected = !receiving, onClick = { receiving = false }, label = { Text(stringResource(Res.string.qf_send_tab)) })
            FilterChip(selected = receiving, onClick = { receiving = true }, label = { Text(stringResource(Res.string.qf_receive_tab)) })
        }
        if (receiving) ReceivePane() else SendPane()
        NoteCard(stringResource(Res.string.qf_note))
    }
}

@Composable
private fun SendPane() {
    var name by remember { mutableStateOf<String?>(null) }
    var frames by remember { mutableStateOf<List<String>>(emptyList()) }
    var size by remember { mutableIntStateOf(0) }
    var tooBig by remember { mutableStateOf(false) }
    var speed by remember { mutableIntStateOf(4) }
    var showing by remember { mutableStateOf(false) }
    // A photo too big to send: the smaller versions offered, and its name and real size.
    var photos by remember { mutableStateOf<List<org.offark.app.qrfile.PhotoOption>>(emptyList()) }
    var photoName by remember { mutableStateOf("") }
    var photoSize by remember { mutableStateOf(0L) }
    val pick = rememberAnyFilePicker(
        QrFile.MAX_BYTES,
        onPhoto = { n, sz, opts -> showing = false; tooBig = false; name = null; frames = emptyList(); photos = opts; photoName = n; photoSize = sz },
    ) { n, bytes ->
        showing = false; photos = emptyList()
        if (bytes == null) { tooBig = true; name = null; frames = emptyList(); return@rememberAnyFilePicker }
        tooBig = false; name = QrFile.safeName(n); size = bytes.size
        frames = QrFile.frames(n, bytes)
    }
    LaunchedEffect(Unit) {
        org.offark.app.qrfile.QrFileHandoff.pending?.let { (n, bytes) ->
            org.offark.app.qrfile.QrFileHandoff.pending = null
            tooBig = false; name = QrFile.safeName(n); size = bytes.size; frames = QrFile.frames(n, bytes)
        }
    }
    if (pick == null && frames.isEmpty()) { OnlyAndroidCard(stringResource(Res.string.qf_web)); return }

    if (!showing) {
        if (pick != null) OutlinedButton(onClick = pick, modifier = Modifier.fillMaxWidth()) { Text(stringResource(Res.string.qf_pick)) }
        if (tooBig) NoteCard(stringResource(Res.string.qf_too_big, QrFile.MAX_BYTES / 1024), warning = true)
        if (photos.isNotEmpty()) {
            val mb = if (photoSize > 0) org.offark.app.data.localDecimal(
                "${photoSize / 1_048_576}.${(photoSize % 1_048_576) * 10 / 1_048_576}", org.offark.app.data.AppSettings.effectiveLanguage,
            ) + " MB" else "?"
            NoteCard(stringResource(Res.string.qf_photo_big, mb, QrFile.MAX_BYTES / 1024))
            for (o in photos) {
                val codes = remember(o) { QrFile.frames(photoName, o.bytes).size }
                val secs = (codes.toDouble() / speed).roundToInt().coerceAtLeast(1)
                val turn = if (secs < 90) stringResource(Res.string.qf_secs, secs) else stringResource(Res.string.qf_mins, (secs + 30) / 60)
                OutlinedButton(
                    onClick = { name = QrFile.safeName(photoName); size = o.bytes.size; frames = QrFile.frames(photoName, o.bytes); photos = emptyList() },
                    modifier = Modifier.fillMaxWidth(),
                ) { Text(stringResource(Res.string.qf_photo_opt, o.side, kb(o.bytes.size), turn)) }
            }
        }
        name?.let { n ->
            Text(n, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            Text(stringResource(Res.string.qf_info, kb(size), frames.size), style = MaterialTheme.typography.bodyMedium)
            Text(stringResource(Res.string.qf_speed), style = MaterialTheme.typography.bodyMedium)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                for (s in SPEEDS) FilterChip(selected = speed == s, onClick = { speed = s }, label = { Text(stringResource(Res.string.qf_per_second, s)) })
            }
            // Each code is shown once a turn; with misses it usually takes two or three turns
            val secs = (frames.size.toDouble() / speed).roundToInt().coerceAtLeast(1)
            Text(stringResource(Res.string.qf_turn, secs), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            BigButton(stringResource(Res.string.qf_show), onClick = { showing = true }, modifier = Modifier.fillMaxWidth())
        }
    } else {
        KeepScreenOn()
        MaxBrightness()
        var i by remember { mutableIntStateOf(0) }
        LaunchedEffect(frames, speed) {
            while (true) { delay(1000L / speed); i = (i + 1) % frames.size }
        }
        AnimatedQr(frames[i % frames.size])
        Text(stringResource(Res.string.qf_showing, i % frames.size + 1, frames.size), style = MaterialTheme.typography.titleMedium, modifier = Modifier.fillMaxWidth())
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            for (s in SPEEDS) FilterChip(selected = speed == s, onClick = { speed = s }, label = { Text(stringResource(Res.string.qf_per_second, s)) })
        }
        OutlinedButton(onClick = { showing = false }, modifier = Modifier.fillMaxWidth()) { Text(stringResource(Res.string.qf_stop)) }
    }
}

/** One code, big, on white, at low correction (a screen is clean, and the code stays small). */
@Composable
private fun AnimatedQr(text: String) {
    val qr = remember(text) { QrCode.encode(text, QrCode.Ecc.L, maxVersion = 20) } ?: return
    Box(Modifier.fillMaxWidth().background(Color.White).padding(8.dp), contentAlignment = Alignment.Center) {
        Canvas(Modifier.widthIn(max = 560.dp).fillMaxWidth().aspectRatio(1f)) {
            val quiet = 3
            val n = qr.size + 2 * quiet
            val cell = size.width / n
            for (y in 0 until qr.size) for (x in 0 until qr.size) if (qr[x, y]) {
                drawRect(Color.Black, Offset((x + quiet) * cell, (y + quiet) * cell), Size(cell + 0.5f, cell + 0.5f))
            }
        }
    }
}

@Composable
private fun ReceivePane() {
    if (!QrCamera.supported) { OnlyAndroidCard(stringResource(Res.string.qf_web)); return }
    var on by remember { mutableStateOf(false) }
    var denied by remember { mutableStateOf(false) }
    val collector = remember { QrFile.Collector() }
    var got by remember { mutableIntStateOf(0) }
    var total by remember { mutableIntStateOf(0) }
    var damaged by remember { mutableStateOf(false) }
    var done by remember { mutableStateOf<QrFile.Received?>(null) }
    var preview by remember { mutableStateOf<ImageBitmap?>(null) }
    var saved by remember { mutableStateOf<Boolean?>(null) }
    val ask = rememberCameraPermissionRequest { ok -> denied = !ok; if (ok) on = true }
    val save = rememberAnyFileSaver { ok -> saved = ok }

    if (on && done == null) {
        KeepScreenOn()
        LaunchedEffect(Unit) {
            QrCamera.frames().collect { seen ->
                for (t in seen.texts) {
                    val r = collector.add(t)
                    got = collector.got; total = collector.total; damaged = collector.damaged
                    if (r != null) { done = r; on = false }
                }
                seen.preview?.let { p -> preview = withContext(Dispatchers.Default) { bitmapOf(p) } }
            }
            on = false
        }
    }

    val file = done
    if (file != null) {
        Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer), modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(stringResource(Res.string.qf_received), style = MaterialTheme.typography.bodyMedium)
                Text(file.name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                Text(stringResource(Res.string.qf_size, kb(file.bytes.size)), style = MaterialTheme.typography.bodyMedium)
                if (file.name.endsWith(org.offark.app.qrfile.QrFileHandoff.DRAWING_SUFFIX)) BigButton(stringResource(Res.string.wb_open_received), onClick = {
                    org.offark.app.qrfile.QrFileHandoff.drawing = file.bytes.decodeToString(); QrFileWhiteboard.open()
                }, modifier = Modifier.fillMaxWidth())
                if (save != null) BigButton(stringResource(Res.string.qf_save), onClick = { save(file.name, file.bytes) }, modifier = Modifier.fillMaxWidth())
                saved?.let { Text(stringResource(if (it) Res.string.qf_saved else Res.string.qf_save_failed), color = if (it) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error) }
            }
        }
        OutlinedButton(onClick = { done = null; saved = null; collector.reset(); got = 0; total = 0; preview = null }, modifier = Modifier.fillMaxWidth()) {
            Text(stringResource(Res.string.qf_another))
        }
        return
    }
    if (!on) {
        BigButton(stringResource(Res.string.qf_start_camera), onClick = { if (SentinelPlatform.cameraPermission()) on = true else ask() }, modifier = Modifier.fillMaxWidth())
        if (denied) Text(stringResource(Res.string.qf_denied), color = MaterialTheme.colorScheme.error)
    } else {
        Text(stringResource(Res.string.qf_aim), style = MaterialTheme.typography.bodyMedium)
        preview?.let { Image(it, null, contentScale = ContentScale.Fit, modifier = Modifier.fillMaxWidth().aspectRatio(it.width.toFloat() / it.height)) }
        if (total > 0) {
            Text(stringResource(Res.string.qf_progress, got, total), style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
            LinearProgressIndicator(progress = { got.toFloat() / total }, modifier = Modifier.fillMaxWidth())
        } else {
            Text(stringResource(Res.string.qf_waiting), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (damaged) NoteCard(stringResource(Res.string.qf_damaged), warning = true)
        OutlinedButton(onClick = { on = false }, modifier = Modifier.fillMaxWidth()) { Text(stringResource(Res.string.qf_stop_camera)) }
    }
}

internal fun bitmapOf(p: Preview): ImageBitmap? = runCatching {
    val argb = IntArray(p.w * p.h) { i -> val g = p.gray[i].toInt() and 0xff; (0xff shl 24) or (g shl 16) or (g shl 8) or g }
    Sstv.toBmp(argb, p.w, p.h).decodeToImageBitmap()
}.getOrNull()

private fun kb(bytes: Int): String = if (bytes < 1024) "$bytes B" else "${(bytes + 512) / 1024} KB"

private object QrFileWhiteboard { var open: () -> Unit = {} }
