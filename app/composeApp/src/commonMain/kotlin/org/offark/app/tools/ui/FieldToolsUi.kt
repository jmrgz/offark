package org.offark.app.tools.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import org.jetbrains.compose.resources.stringResource
import org.offark.app.generated.resources.*
import org.offark.app.tools.Device
import org.offark.app.tools.KeepScreenOn
import org.offark.app.tools.Sound
import org.offark.app.tools.algo.Lightning
import org.offark.app.tools.algo.MetalDetector
import org.offark.app.tools.algo.MetalDetector3D
import kotlin.math.roundToInt

/** Lightning distance: tap at the flash, tap at the thunder. Strikes are kept while the screen is open. */
@Composable
fun LightningTool() = ToolColumn {
    Text(stringResource(Res.string.lt_intro), style = MaterialTheme.typography.bodyLarge)
    var flashAt by remember { mutableLongStateOf(-1L) }
    var now by remember { mutableLongStateOf(Device.elapsedMillis()) }
    val strikes = remember { mutableStateListOf<Pair<Long, Double>>() } // (when, seconds)
    LaunchedEffect(Unit) { while (true) { delay(100); now = Device.elapsedMillis() } }

    if (flashAt < 0) {
        BigButton(stringResource(Res.string.lt_flash), onClick = { flashAt = Device.elapsedMillis() }, modifier = Modifier.fillMaxWidth().heightIn(min = 96.dp))
    } else {
        val s = (now - flashAt) / 1000.0
        Text(stringResource(Res.string.lt_counting, oneDec(s)), style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
        BigButton(stringResource(Res.string.lt_thunder), emergency = true, onClick = {
            strikes.add(0, Device.elapsedMillis() to (Device.elapsedMillis() - flashAt) / 1000.0); flashAt = -1L
            if (strikes.size > 20) strikes.removeAt(strikes.lastIndex)
        }, modifier = Modifier.fillMaxWidth().heightIn(min = 96.dp))
        OutlinedButton(onClick = { flashAt = -1L }, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) { Text(stringResource(Res.string.lt_cancel)) }
    }
    strikes.firstOrNull()?.let { (at, secs) ->
        val km = Lightning.distanceKm(secs)
        Text(stringResource(Res.string.lt_distance, oneDec(km)), style = MaterialTheme.typography.displaySmall, fontWeight = FontWeight.Bold)
        strikes.getOrNull(1)?.let { prev ->
            Text(stringResource(when (Lightning.trend(Lightning.distanceKm(prev.second), km)) {
                Lightning.Trend.CLOSER -> Res.string.lt_closer
                Lightning.Trend.FARTHER -> Res.string.lt_farther
                Lightning.Trend.SAME -> Res.string.lt_same
            }), style = MaterialTheme.typography.titleMedium)
        }
        if (Lightning.shelter(secs)) NoteCard(stringResource(Res.string.lt_shelter), warning = true)
        val lastAgoMin = ((now - at) / 60_000).toInt()
        val left = Lightning.WAIT_AFTER_MIN - lastAgoMin
        if (strikes.any { Lightning.shelter(it.second) }) {
            Text(
                if (left > 0) stringResource(Res.string.lt_wait, left.toString()) else stringResource(Res.string.lt_wait_done),
                style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary,
            )
        }
        if (strikes.size > 1) {
            Text(stringResource(Res.string.lt_history), style = MaterialTheme.typography.labelLarge)
            val sep = stringResource(Res.string.rd_dec_sep)
            Text(strikes.drop(1).take(8).joinToString("  ·  ") { dec1(Lightning.distanceKm(it.second), sep) + " km" }, style = MaterialTheme.typography.bodyMedium)
        }
        OutlinedButton(onClick = { strikes.clear() }, modifier = Modifier.heightIn(min = 48.dp)) { Text(stringResource(Res.string.lt_clear)) }
    }
    NoteCard(stringResource(Res.string.lt_note))
}

/**
 * Metal detector with the magnetometer: learns the field, then beeps and vibrates on changes. Two modes while the
 * owner compares them (20 dec 2026): "new" (field vector in room axes, automatic threshold) and "classic" (strength).
 */
@Composable
fun MetalTool() = ToolColumn {
    Text(stringResource(Res.string.md_intro), style = MaterialTheme.typography.bodyLarge)
    if (!Device.hasCompass()) { NoteCard(stringResource(Res.string.md_no_sensor), warning = true); return@ToolColumn }
    KeepScreenOn()
    var vector by remember { mutableStateOf(true) }
    var auto by remember { mutableStateOf(true) }
    var threshold by remember { mutableStateOf(8f) }
    var sound by remember { mutableStateOf(true) }
    val classic = remember { MetalDetector() }
    val modern = remember { MetalDetector3D() }
    var delta by remember { mutableStateOf<Double?>(null) }
    var field by remember { mutableDoubleStateOf(0.0) }
    val trace = remember { mutableStateListOf<Float>() }
    DisposableEffect(Unit) { onDispose { Sound.stop() } }
    ChoiceChips(listOf(true to stringResource(Res.string.md_mode_new), false to stringResource(Res.string.md_mode_classic)), vector, {
        vector = it; classic.recalibrate(); modern.recalibrate(); delta = null; trace.clear()
    })
    LaunchedEffect(vector) {
        if (vector) Device.magneticWorld().collect { v ->
            field = v.norm
            delta = modern.add(v)
            trace.add((delta ?: 0.0).toFloat()); if (trace.size > 200) trace.removeAt(0)
        } else Device.compass().collect { r ->
            val f = r.fieldMicroTesla ?: return@collect
            field = f
            delta = classic.add(f)
            trace.add((delta ?: 0.0).toFloat()); if (trace.size > 200) trace.removeAt(0)
        }
    }
    classic.thresholdUt = threshold.toDouble()
    modern.auto = auto; modern.manualThresholdUt = threshold.toDouble()
    val limit = if (vector) modern.thresholdUt else classic.thresholdUt
    val d = delta
    val hit = d != null && d >= limit
    if (hit && sound) LaunchedEffect(Unit) {
        while (true) {
            val now = delta ?: break
            val lim = if (vector) modern.thresholdUt else classic.thresholdUt
            if (now < lim) break
            Sound.beep(1200, 60); Device.vibrate(40)
            delay(if (vector) modern.beepEveryMs(now) else classic.beepEveryMs(now))
        }
    }
    if (d == null) Text(stringResource(Res.string.md_learning), style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
    else {
        Text(
            stringResource(if (hit) Res.string.md_metal else Res.string.md_nothing),
            style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold,
            color = if (hit) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface,
        )
        Text(stringResource(Res.string.md_values, oneDec(d), field.roundToInt().toString()), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
    val lineColor = MaterialTheme.colorScheme.primary
    val limitColor = MaterialTheme.colorScheme.error
    Canvas(Modifier.fillMaxWidth().height(110.dp)) {
        val lim = limit.toFloat()
        val top = maxOf(lim * 3f, trace.maxOrNull() ?: 0f, 1f)
        val y = { v: Float -> size.height - size.height * (v / top).coerceIn(0f, 1f) }
        drawLine(limitColor, Offset(0f, y(lim)), Offset(size.width, y(lim)), 2f)
        val step = size.width / 199f
        for (i in 1 until trace.size) drawLine(lineColor, Offset((i - 1) * step, y(trace[i - 1])), Offset(i * step, y(trace[i])), 4f)
    }
    if (vector) Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(stringResource(Res.string.md_auto), style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
        Switch(checked = auto, onCheckedChange = { auto = it })
    }
    if (vector && auto) {
        Text(
            if (modern.learning) stringResource(Res.string.md_auto_learning)
            else stringResource(Res.string.md_auto_value, oneDec(modern.thresholdUt), oneDec(modern.noiseUt)),
            style = MaterialTheme.typography.labelLarge,
        )
    } else {
        Text(stringResource(Res.string.md_threshold, threshold.roundToInt().toString()), style = MaterialTheme.typography.labelLarge)
        Slider(value = threshold, onValueChange = { threshold = it }, valueRange = if (vector) 1f..40f else 2f..40f)
    }
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(stringResource(Res.string.md_sound), style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
        Switch(checked = sound, onCheckedChange = { sound = it; if (!it) Sound.stop() })
    }
    OutlinedButton(onClick = { classic.recalibrate(); modern.recalibrate(); delta = null; trace.clear() }, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) { Text(stringResource(Res.string.md_recal)) }
    NoteCard(stringResource(if (vector) Res.string.md_note_new else Res.string.md_note))
}

@Composable
private fun oneDec(x: Double): String = dec1(x, stringResource(Res.string.rd_dec_sep))

private fun dec1(x: Double, sep: String): String {
    val t = (x * 10).roundToInt()
    return "${t / 10}$sep${t % 10}"
}
