package org.offark.app.tools.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.jetbrains.compose.resources.stringResource
import org.offark.app.generated.resources.*
import org.offark.app.sentinel.SentinelPlatform
import org.offark.app.sentinel.rememberCameraPermissionRequest
import org.offark.app.tools.Device
import org.offark.app.tools.KeepScreenOn
import org.offark.app.tools.algo.MorseReader
import org.offark.app.tools.algo.MorseSpot

private const val GRID_W = 32
private const val GRID_H = 24

/**
 * F66: point the back camera at a blinking light and read its Morse. The light has to be in the middle box of
 * the tiny picture; the reader learns the speed by itself. Nothing is recorded: only that picture is shown.
 */
@Composable
fun MorseCameraReader() {
    if (!Device.isAndroid || !SentinelPlatform.hasCamera()) return
    var open by remember { mutableStateOf(false) }
    var denied by remember { mutableStateOf(false) }
    var granted by remember { mutableStateOf(SentinelPlatform.cameraPermission()) }
    val ask = rememberCameraPermissionRequest { ok -> granted = ok; denied = !ok; if (ok) open = true }
    Text(stringResource(Res.string.morse_read_title), style = MaterialTheme.typography.titleMedium)
    if (!open) {
        Text(stringResource(Res.string.morse_read_text), style = MaterialTheme.typography.bodyMedium)
        OutlinedButton(onClick = { if (granted) open = true else ask() }, modifier = Modifier.fillMaxWidth()) {
            Text(stringResource(Res.string.morse_read_start))
        }
        if (denied) Text(stringResource(Res.string.morse_read_denied), color = MaterialTheme.colorScheme.error)
        return
    }
    KeepScreenOn()
    val reader = remember { MorseReader() }
    var frame by remember { mutableStateOf<ByteArray?>(null) }
    var tick by remember { mutableIntStateOf(0) } // recomposes the text as the reader changes
    var lost by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        SentinelPlatform.fastCameraFrames(GRID_W, GRID_H).collect { px ->
            frame = px
            reader.add(Device.elapsedMillis(), MorseSpot.level(px, GRID_W, GRID_H))
            tick++
        }
        lost = true
    }
    frame?.let { MorsePreview(it, reader.on) }
    if (lost) Text(stringResource(Res.string.morse_read_lost), color = MaterialTheme.colorScheme.error)
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Box(Modifier.size(18.dp).clip(CircleShape).background(if (reader.on) Color(0xFFFFD54F) else Color(0xFF424242)))
        Text(
            stringResource(if (reader.signal) Res.string.morse_read_signal else Res.string.morse_read_nosignal),
            style = MaterialTheme.typography.bodyMedium,
        )
    }
    val (code, text) = remember(tick) { reader.code to reader.text }
    if (code.isNotEmpty()) Text(code.replace('.', '·').replace('-', '–'), fontFamily = FontFamily.Monospace, fontSize = 16.sp)
    Text(
        text.ifEmpty { "…" }, fontFamily = FontFamily.Monospace, fontSize = 26.sp, fontWeight = FontWeight.Bold,
        color = MaterialTheme.colorScheme.primary,
    )
    Text(stringResource(Res.string.morse_read_tip), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedButton(onClick = { reader.reset(); tick++ }) { Text(stringResource(Res.string.morse_read_clear)) }
        TextButton(onClick = { open = false; reader.reset() }) { Text(stringResource(Res.string.morse_read_stop)) }
    }
}

/** The tiny picture, upright, with the middle box where the light must be. */
@Composable
private fun MorsePreview(px: ByteArray, on: Boolean) {
    if (px.size != GRID_W * GRID_H) return
    val window = LocalWindowInfo.current.containerSize
    val rot = remember(window) { ((SentinelPlatform.cameraRotation() % 360) + 360) % 360 }
    val turned = rot == 90 || rot == 270
    val dw = if (turned) GRID_H else GRID_W
    val dh = if (turned) GRID_W else GRID_H
    fun index(dx: Int, dy: Int): Int {
        val (fx, fy) = when (rot) {
            90 -> dy to (GRID_H - 1 - dx)
            180 -> (GRID_W - 1 - dx) to (GRID_H - 1 - dy)
            270 -> (GRID_W - 1 - dy) to dx
            else -> dx to dy
        }
        return fy * GRID_W + fx
    }
    val box = if (on) Color(0xFFFFD54F) else MaterialTheme.colorScheme.primary
    Canvas(Modifier.widthIn(max = 320.dp).fillMaxWidth(if (turned) 0.6f else 1f).aspectRatio(dw.toFloat() / dh)) {
        val cw = size.width / dw
        val ch = size.height / dh
        for (dy in 0 until dh) for (dx in 0 until dw) {
            val v = (px[index(dx, dy)].toInt() and 0xFF) / 255f
            drawRect(Color(v, v, v), Offset(dx * cw, dy * ch), Size(cw + 0.5f, ch + 0.5f))
        }
        // The middle third, where MorseSpot looks (the same box whichever way the picture is turned)
        drawRect(box, Offset(size.width / 3, size.height / 3), Size(size.width / 3, size.height / 3), style = Stroke(4f))
    }
}
