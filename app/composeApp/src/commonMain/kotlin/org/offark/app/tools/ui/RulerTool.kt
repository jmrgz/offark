package org.offark.app.tools.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.jetbrains.compose.resources.stringResource
import org.offark.app.generated.resources.*
import org.offark.app.platform.KeyValueStore
import org.offark.app.tools.Device

/** A bank card's long side (ISO/IEC 7810 ID-1): what the ruler is calibrated against. */
private const val CARD_MM = 85.60

/**
 * Ruler on the screen (idea from Trail Sense, MIT; own code): millimetres and centimetres from the top of the
 * ruler, or inches. The size of a pixel comes from what the phone says about its screen; some phones say it
 * wrong, so it can be calibrated once with a bank card (85.6 mm).
 */
@Composable
fun RulerTool() {
    val density = LocalDensity.current.density
    val ydpi = remember { Device.screenYdpi() ?: (density * 160.0) }
    var scale by remember { mutableFloatStateOf(KeyValueStore.get("tools.rulerScale")?.toFloatOrNull()?.coerceIn(0.8f, 1.2f) ?: 1f) }
    var inches by remember { mutableStateOf(KeyValueStore.get("tools.rulerInch") == "1") }
    var calibrating by remember { mutableStateOf(false) }
    val pxPerMm = (ydpi / 25.4 * scale).toFloat()
    val line = MaterialTheme.colorScheme.onSurface
    val accent = MaterialTheme.colorScheme.primary
    val measurer = rememberTextMeasurer()
    Row(Modifier.fillMaxSize()) {
        Canvas(Modifier.width(96.dp).fillMaxHeight()) {
            drawLine(line, Offset(0f, 0f), Offset(size.width, 0f), 3f)
            if (inches) drawInches(pxPerMm * 25.4f, line, measurer)
            else drawMm(pxPerMm, line, measurer)
            if (calibrating) {
                val h = (CARD_MM * pxPerMm).toFloat()
                drawRect(accent, Offset(2f, 0f), Size(size.width - 4f, h), style = Stroke(4f))
            }
        }
        Column(
            Modifier.weight(1f).fillMaxHeight().verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(stringResource(Res.string.ruler_intro), style = MaterialTheme.typography.bodyLarge)
            ChoiceChips(listOf(false to "cm", true to "in"), inches, { inches = it; KeyValueStore.put("tools.rulerInch", if (it) "1" else "0") })
            if (!calibrating) {
                OutlinedButton(onClick = { calibrating = true }, modifier = Modifier.fillMaxWidth()) { Text(stringResource(Res.string.ruler_calibrate)) }
                if (scale != 1f) Text(stringResource(Res.string.ruler_calibrated), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            } else {
                Text(stringResource(Res.string.ruler_cal_text), style = MaterialTheme.typography.bodyLarge)
                Slider(scale, { scale = it }, valueRange = 0.8f..1.2f)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = { calibrating = false; KeyValueStore.put("tools.rulerScale", scale.toString()) }) { Text(stringResource(Res.string.ruler_cal_done)) }
                    TextButton(onClick = { scale = 1f; KeyValueStore.put("tools.rulerScale", null) }) { Text(stringResource(Res.string.ruler_cal_reset)) }
                }
            }
            Text(stringResource(Res.string.ruler_note), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawMm(pxPerMm: Float, color: androidx.compose.ui.graphics.Color, measurer: TextMeasurer) {
    var mm = 0
    while (mm * pxPerMm <= size.height) {
        val y = mm * pxPerMm
        val len = when { mm % 10 == 0 -> size.width * 0.55f; mm % 5 == 0 -> size.width * 0.38f; else -> size.width * 0.22f }
        drawLine(color, Offset(0f, y), Offset(len, y), if (mm % 10 == 0) 3f else 2f)
        if (mm % 10 == 0 && mm > 0) label((mm / 10).toString(), size.width * 0.62f, y, color, measurer)
        mm++
    }
}

private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawInches(pxPerInch: Float, color: androidx.compose.ui.graphics.Color, measurer: TextMeasurer) {
    var i = 0
    while (i * pxPerInch / 16 <= size.height) {
        val y = i * pxPerInch / 16
        val len = when { i % 16 == 0 -> size.width * 0.55f; i % 8 == 0 -> size.width * 0.42f; i % 4 == 0 -> size.width * 0.32f; else -> size.width * 0.2f }
        drawLine(color, Offset(0f, y), Offset(len, y), if (i % 16 == 0) 3f else 2f)
        if (i % 16 == 0 && i > 0) label((i / 16).toString(), size.width * 0.62f, y, color, measurer)
        i++
    }
}

private fun androidx.compose.ui.graphics.drawscope.DrawScope.label(text: String, x: Float, y: Float, color: androidx.compose.ui.graphics.Color, measurer: TextMeasurer) {
    val r = measurer.measure(text, TextStyle(fontSize = 14.sp, color = color))
    drawText(r, topLeft = Offset(x, y - r.size.height / 2f))
}
