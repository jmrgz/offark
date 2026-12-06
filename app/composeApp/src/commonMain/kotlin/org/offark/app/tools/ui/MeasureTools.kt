package org.offark.app.tools.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.stringResource
import org.offark.app.generated.resources.*
import org.offark.app.tools.Device
import org.offark.app.tools.KeepScreenOn
import org.offark.app.tools.Sound
import org.offark.app.tools.ToneMode
import org.offark.app.tools.ToolsData
import org.offark.app.tools.algo.Level
import org.offark.app.tools.algo.Steps
import org.offark.app.tools.algo.Vec3
import org.offark.app.tools.rememberStepPermissionRequest
import kotlin.math.abs

// ---------------------------------------------------------------------------
// Level, slope and height (F31d). No camera: sight along the phone's top edge.
// ---------------------------------------------------------------------------

private enum class LevelMode { LEVEL, SLOPE, HEIGHT }

@Composable
private fun rememberGravity(): Vec3? {
    var g by remember { mutableStateOf<Vec3?>(null) }
    val has = Device.isAndroid && Device.hasAccelerometer()
    LaunchedEffect(has) { if (has) Device.gravity().collect { g = it } }
    return g
}

@Composable
fun LevelTool(initial: String?, onTool: (ToolId) -> Unit) {
    var mode by remember {
        mutableStateOf(
            when (initial) {
                "pendiente", "slope" -> LevelMode.SLOPE
                "altura", "height" -> LevelMode.HEIGHT
                // without an accelerometer only the height calculator (typed angles) is useful
                else -> if (Device.isAndroid && Device.hasAccelerometer()) LevelMode.LEVEL else LevelMode.HEIGHT
            },
        )
    }
    val has = Device.isAndroid && Device.hasAccelerometer()
    val g = rememberGravity()
    KeepScreenOn()
    ToolColumn {
        ChoiceChips(
            listOf(
                LevelMode.LEVEL to stringResource(Res.string.level_tab_level),
                LevelMode.SLOPE to stringResource(Res.string.level_tab_slope),
                LevelMode.HEIGHT to stringResource(Res.string.level_tab_height),
            ),
            mode, { mode = it },
        )
        if (!Device.isAndroid) OnlyAndroidCard(stringResource(Res.string.level_web))
        else if (!has) NoteCard(stringResource(Res.string.level_no_sensor), warning = true)
        when (mode) {
            LevelMode.LEVEL -> if (has) LevelView(g)
            LevelMode.SLOPE -> if (has) SlopeView(g)
            LevelMode.HEIGHT -> HeightView(g, onTool)
        }
    }
}

@Composable
private fun LevelView(g: Vec3?) {
    if (g == null) return
    val flat = abs(g.z) > 0.7 * g.norm
    val ok = MaterialTheme.colorScheme.primary
    val ring = MaterialTheme.colorScheme.outline
    if (flat) {
        val (x, y) = Level.flatTilt(g)
        val level = abs(x) < 1 && abs(y) < 1
        Text(stringResource(Res.string.level_flat_hint), style = MaterialTheme.typography.bodyLarge)
        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
            Canvas(Modifier.widthIn(max = 280.dp).fillMaxWidth().aspectRatio(1f)) {
                val r = size.minDimension / 2
                val c = Offset(size.width / 2, size.height / 2)
                drawCircle(ring, r - 2.dp.toPx(), c, style = Stroke(2.dp.toPx()))
                drawCircle(ring, r * 0.12f, c, style = Stroke(2.dp.toPx()))
                // the bubble floats to the high side (x > 0: right edge up; y > 0: top edge up); ±10° = rim
                val bx = (x / 10).coerceIn(-1.0, 1.0).toFloat() * (r * 0.85f)
                val by = (-y / 10).coerceIn(-1.0, 1.0).toFloat() * (r * 0.85f)
                drawCircle(if (level) ok else ring, r * 0.11f, Offset(c.x + bx, c.y + by))
            }
        }
        if (level) Text(stringResource(Res.string.level_level), style = MaterialTheme.typography.headlineSmall, color = ok)
        Text(stringResource(Res.string.level_x, num(abs(x), 1)), style = MaterialTheme.typography.titleMedium)
        Text(stringResource(Res.string.level_y, num(abs(y), 1)), style = MaterialTheme.typography.titleMedium)
    } else {
        val a = Level.edgeTilt(g)
        val level = abs(a) < 0.5
        Text(stringResource(Res.string.level_edge_hint), style = MaterialTheme.typography.bodyLarge)
        Canvas(Modifier.fillMaxWidth().height(80.dp)) {
            val cy = size.height / 2
            drawLine(ring, Offset(0f, cy), Offset(size.width, cy), 2.dp.toPx())
            val half = size.width / 2
            val dy = (kotlin.math.tan(a * kotlin.math.PI / 180) * half).toFloat().coerceIn(-cy, cy)
            // the true horizontal as seen on the screen (a < 0 when the phone turns clockwise)
            drawLine(if (level) ok else ring, Offset(0f, cy - dy), Offset(size.width, cy + dy), 6.dp.toPx())
        }
        if (level) Text(stringResource(Res.string.level_level), style = MaterialTheme.typography.headlineSmall, color = ok)
        BigValue(num(abs(a), 1) + "°")
        Text(stringResource(Res.string.level_edge, num(Level.percent(abs(a)), 1) + " %"), style = MaterialTheme.typography.titleMedium)
    }
}

@Composable
private fun SlopeView(g: Vec3?) {
    var held by remember { mutableStateOf<Double?>(null) }
    val live = g?.let { Level.surfaceSlope(it) }
    val shown = held ?: live
    Text(stringResource(Res.string.slope_hint), style = MaterialTheme.typography.bodyLarge)
    if (shown != null) {
        BigValue(num(shown, 1) + "°", num(Level.percent(shown)) + " %")
    }
    Button(onClick = { held = if (held == null) live else null }, enabled = live != null || held != null, modifier = Modifier.fillMaxWidth().height(56.dp)) {
        Text(stringResource(if (held == null) Res.string.tp_hold else Res.string.tp_release))
    }
    NoteCard(stringResource(Res.string.slope_note))
}

@Composable
private fun HeightView(g: Vec3?, onTool: (ToolId) -> Unit) {
    var distance by remember { mutableStateOf("") }
    var eye by remember { mutableStateOf(num(1.6, 1)) }
    var top by remember { mutableStateOf("") }
    var base by remember { mutableStateOf("") }
    val live = g?.let { Level.sightAngle(it) }
    NoteCard(stringResource(Res.string.height_how))
    NumberField(distance, { distance = it }, stringResource(Res.string.height_distance))
    TextButton(onClick = { onTool(ToolId.PEDOMETER) }) { Text(stringResource(Res.string.height_steps_link)) }
    if (live != null) {
        Text(stringResource(Res.string.height_angle_now, num(live, 1)), style = MaterialTheme.typography.headlineSmall)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            Button(onClick = { top = num(live, 1) }, modifier = Modifier.weight(1f).height(56.dp)) { Text(stringResource(Res.string.height_set_top)) }
            OutlinedButton(onClick = { base = num(live, 1) }, modifier = Modifier.weight(1f).height(56.dp)) { Text(stringResource(Res.string.height_set_base)) }
        }
    }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        NumberField(top, { top = it }, stringResource(Res.string.height_top), modifier = Modifier.weight(1f), signed = true)
        NumberField(base, { base = it }, stringResource(Res.string.height_base), modifier = Modifier.weight(1f), signed = true)
    }
    NumberField(eye, { eye = it }, stringResource(Res.string.height_eye))
    val d = parseNum(distance); val t = parseNum(top); val b = parseNum(base); val e = parseNum(eye) ?: 0.0
    if (d != null && t != null && t > -89 && t < 89) {
        val h = if (b != null) Level.heightTwoAngles(d, t, b) else Level.heightWithEye(d, t, e)
        BigValue(stringResource(Res.string.height_result, num(h, 1)))
    } else {
        Text(stringResource(Res.string.height_need), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
    Text(stringResource(Res.string.height_note), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

// ---------------------------------------------------------------------------
// Pedometer (F31f): manual count first; the step counter sensor is optional (ACTIVITY_RECOGNITION).
// ---------------------------------------------------------------------------

@Composable
fun PedometerTool() {
    val hasSensor = Device.isAndroid && Device.hasStepCounter()
    var sensorNow by remember { mutableStateOf<Long?>(null) }
    var askSensor by remember { mutableStateOf(false) }
    var denied by remember { mutableStateOf(false) }
    var confirmReset by remember { mutableStateOf(false) }
    val baseline = ToolsData.stepBaseline
    val request = rememberStepPermissionRequest { ok ->
        if (ok) ToolsData.updateStepBaseline(-1) else denied = true // -1: take the first reading as the start
    }
    LaunchedEffect(baseline != null, hasSensor) {
        if (baseline == null || !hasSensor || !Device.stepPermission()) return@LaunchedEffect
        Device.stepCounter().collect { v ->
            val b = ToolsData.stepBaseline
            when {
                b == null -> {}
                b < 0 || v < b -> ToolsData.updateStepBaseline(v) // first reading, or the phone rebooted
            }
            sensorNow = v
        }
    }
    val sensorSteps = baseline?.takeIf { it >= 0 }?.let { b -> sensorNow?.let { (it - b).coerceAtLeast(0) } } ?: 0L
    val total = ToolsData.manualSteps + sensorSteps.toInt()
    val len = ToolsData.stepLength
    ToolColumn {
        BigValue(total.toString(), stringResource(Res.string.steps_count))
        Text(stringResource(Res.string.steps_distance, distanceText(Steps.distance(total, len))), style = MaterialTheme.typography.headlineSmall)
        BigButton(
            stringResource(Res.string.steps_add10), onClick = { ToolsData.updateManualSteps(ToolsData.manualSteps + 10); Device.vibrate(30) },
            icon = Res.drawable.ic_plus, modifier = Modifier.fillMaxWidth().height(96.dp),
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            OutlinedButton(onClick = { ToolsData.updateManualSteps(ToolsData.manualSteps + 1) }, modifier = Modifier.weight(1f).height(56.dp)) {
                Text(stringResource(Res.string.steps_add1))
            }
            OutlinedButton(onClick = { ToolsData.updateManualSteps(ToolsData.manualSteps - 10) }, modifier = Modifier.weight(1f).height(56.dp)) {
                Text(stringResource(Res.string.steps_sub10))
            }
            OutlinedButton(onClick = { confirmReset = true }, modifier = Modifier.weight(1f).height(56.dp)) {
                Icon(painterResource(Res.drawable.ic_restart), stringResource(Res.string.steps_reset), modifier = Modifier.size(20.dp))
            }
        }
        NoteCard(stringResource(Res.string.steps_manual_note))

        HorizontalDivider()
        SectionTitle(stringResource(Res.string.steps_sensor_title))
        when {
            !Device.isAndroid -> OnlyAndroidCard(stringResource(Res.string.steps_web))
            !hasSensor -> Text(stringResource(Res.string.steps_no_sensor), style = MaterialTheme.typography.bodyLarge)
            baseline != null && Device.stepPermission() -> {
                Text(stringResource(Res.string.steps_sensor_active), style = MaterialTheme.typography.bodyLarge)
                OutlinedButton(onClick = {
                    ToolsData.updateManualSteps(total); ToolsData.updateStepBaseline(null); sensorNow = null
                }) { Text(stringResource(Res.string.steps_sensor_off)) }
            }
            else -> {
                Text(stringResource(Res.string.steps_sensor_text), style = MaterialTheme.typography.bodyLarge)
                OutlinedButton(onClick = { denied = false; if (Device.stepPermission()) ToolsData.updateStepBaseline(-1) else askSensor = true }) {
                    Text(stringResource(Res.string.steps_sensor_on))
                }
                if (denied) Text(stringResource(Res.string.steps_sensor_denied), color = MaterialTheme.colorScheme.error)
            }
        }

        HorizontalDivider()
        StepLengthCard()
    }
    if (askSensor) AlertDialog(
        onDismissRequest = { askSensor = false },
        title = { Text(stringResource(Res.string.steps_sensor_title)) },
        text = { Text(stringResource(Res.string.steps_sensor_text), style = MaterialTheme.typography.bodyLarge) },
        confirmButton = { Button(onClick = { askSensor = false; request() }) { Text(stringResource(Res.string.steps_sensor_on)) } },
        dismissButton = { TextButton(onClick = { askSensor = false }) { Text(stringResource(Res.string.cancel)) } },
    )
    if (confirmReset) AlertDialog(
        onDismissRequest = { confirmReset = false },
        text = { Text(stringResource(Res.string.steps_reset_q), style = MaterialTheme.typography.bodyLarge) },
        confirmButton = {
            Button(onClick = {
                confirmReset = false
                ToolsData.updateManualSteps(0)
                if (ToolsData.stepBaseline != null) ToolsData.updateStepBaseline(sensorNow ?: -1)
            }) { Text(stringResource(Res.string.steps_reset)) }
        },
        dismissButton = { TextButton(onClick = { confirmReset = false }) { Text(stringResource(Res.string.cancel)) } },
    )
}

/** "850 m" / "1,25 km" */
fun distanceText(m: Double): String = if (m < 1000) num(m) + " m" else num(m / 1000, 2) + " km"

@Composable
private fun StepLengthCard() {
    var lenText by remember { mutableStateOf(num(ToolsData.stepLength, 2)) }
    var calDist by remember { mutableStateOf("100") }
    var calSteps by remember { mutableStateOf("") }
    NumberField(
        lenText, { lenText = it; parseNum(it)?.takeIf { v -> v in 0.2..2.0 }?.let { v -> ToolsData.updateStepLength(v) } },
        stringResource(Res.string.steps_length), supporting = stringResource(Res.string.steps_length_hint),
    )
    SectionTitle(stringResource(Res.string.steps_calibrate_title))
    Text(stringResource(Res.string.steps_calibrate_text), style = MaterialTheme.typography.bodyMedium)
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        NumberField(calDist, { calDist = it }, stringResource(Res.string.steps_cal_distance), modifier = Modifier.weight(1f))
        NumberField(calSteps, { calSteps = it.filter { c -> c.isDigit() } }, stringResource(Res.string.steps_cal_steps), modifier = Modifier.weight(1f))
    }
    val cal = parseNum(calDist)?.let { d -> calSteps.toIntOrNull()?.let { Steps.calibrate(d, it) } }?.takeIf { it in 0.2..2.0 }
    if (cal != null) {
        Text(stringResource(Res.string.steps_cal_result, num(cal, 2)), style = MaterialTheme.typography.titleMedium)
        OutlinedButton(onClick = { ToolsData.updateStepLength(cal); lenText = num(cal, 2) }) { Text(stringResource(Res.string.steps_cal_apply)) }
    }
}

// ---------------------------------------------------------------------------
// Light meter and loud alarm (F31h). No sound meter: it would need RECORD_AUDIO.
// ---------------------------------------------------------------------------

@Composable
fun LightAlarmTool() {
    val hasLight = Device.isAndroid && Device.hasLightSensor()
    var lux by remember { mutableStateOf<Double?>(null) }
    var alarm by remember { mutableStateOf(false) }
    var volumeFailed by remember { mutableStateOf(false) }
    LaunchedEffect(hasLight) { if (hasLight) Device.light().collect { lux = it } }
    DisposableEffect(Unit) { onDispose { Sound.stop(); Device.loudAlarmVolume(false) } }
    if (alarm) KeepScreenOn()
    ToolColumn {
        SectionTitle(stringResource(Res.string.alarm_title))
        BigButton(
            stringResource(if (alarm) Res.string.alarm_stop else Res.string.alarm_start), emergency = !alarm,
            icon = if (alarm) Res.drawable.ic_stop else Res.drawable.tool_lightalarm,
            onClick = {
                if (alarm) { Sound.stop(); Device.loudAlarmVolume(false); alarm = false }
                else {
                    volumeFailed = Device.isAndroid && !Device.loudAlarmVolume(true)
                    Sound.play(ToneMode.SIREN); Device.vibrate(300); alarm = true
                }
            },
            modifier = Modifier.fillMaxWidth().height(88.dp),
        )
        if (volumeFailed) NoteCard(stringResource(Res.string.alarm_volume_fail), warning = true)
        Text(stringResource(Res.string.alarm_text), style = MaterialTheme.typography.bodyLarge)
        NoteCard(stringResource(Res.string.alarm_ear), warning = true)

        HorizontalDivider()
        SectionTitle(stringResource(Res.string.lux_title))
        when {
            !Device.isAndroid -> OnlyAndroidCard(stringResource(Res.string.lux_web))
            !hasLight -> NoteCard(stringResource(Res.string.lux_no_sensor), warning = true)
            else -> {
                val l = lux
                if (l != null) {
                    BigValue(num(l), "lux")
                    Text(
                        stringResource(
                            when {
                                l < 1 -> Res.string.lux_dark
                                l < 50 -> Res.string.lux_dim
                                l < 500 -> Res.string.lux_indoor
                                l < 2000 -> Res.string.lux_bright
                                l < 20000 -> Res.string.lux_cloudy
                                else -> Res.string.lux_sun
                            },
                        ),
                        style = MaterialTheme.typography.titleLarge,
                    )
                }
                Text(stringResource(Res.string.lux_hint), style = MaterialTheme.typography.bodyMedium)
                Text(stringResource(Res.string.lux_uses), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        Text(stringResource(Res.string.alarm_no_meter), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
