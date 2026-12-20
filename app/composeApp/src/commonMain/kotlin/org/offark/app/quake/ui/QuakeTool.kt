package org.offark.app.quake.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.stringResource
import org.offark.app.data.AppSettings
import org.offark.app.generated.resources.*
import org.offark.app.platform.KeyValueStore
import org.offark.app.platform.formatDateTime
import org.offark.app.platform.nowMillis
import org.offark.app.quake.PressureJump
import org.offark.app.quake.QuakeEvent
import org.offark.app.quake.QuakeLog
import org.offark.app.quake.ShakeDetector
import org.offark.app.tools.Device
import org.offark.app.tools.KeepScreenOn
import org.offark.app.tools.ui.NoteCard
import org.offark.app.tools.ui.OnlyAndroidCard
import org.offark.app.tools.ui.SectionTitle
import org.offark.app.tools.ui.ToolColumn

private val SENSITIVITY = listOf(8.0, 5.0, 3.0) // noise factor: low, normal, high

/** F53 «Sismógrafo»: shaking and pressure jumps while the tool is open. */
@Composable
fun QuakeTool() {
    ToolColumn {
        Text(stringResource(Res.string.qk_intro), style = MaterialTheme.typography.bodyLarge)
        if (!Device.hasAccelerometer() && !Device.hasBarometer()) { OnlyAndroidCard(stringResource(Res.string.qk_no_sensor)); return@ToolColumn }
        KeepScreenOn()
        val lang = AppSettings.effectiveLanguage
        var sens by remember { mutableStateOf(KeyValueStore.get("quake.sens")?.toIntOrNull()?.coerceIn(0, 2) ?: 1) }
        var alarm by remember { mutableStateOf(KeyValueStore.get("quake.alarm") == "1") }
        val shake = remember { ShakeDetector() }
        val jump = remember { PressureJump() }
        shake.factor = SENSITIVITY[sens]
        val trace = remember { mutableStateListOf<Float>() }
        var hPa by remember { mutableStateOf<Double?>(null) }
        var now by remember { mutableStateOf<String?>(null) }
        val scope = androidx.compose.runtime.rememberCoroutineScope()
        val shakingNow = stringResource(Res.string.qk_shaking_now)

        LaunchedEffect(Unit) {
            var n = 0
            Device.shake().collect { a ->
                val t = nowMillis()
                shake.feed(t, a)?.let { s ->
                    QuakeLog.add(QuakeEvent(s.startedAt, QuakeEvent.SHAKE, s.peak, s.seconds))
                    if (alarm) scope.launch { Device.vibrate(600) }
                }
                if (++n % 5 == 0) { // 10 points a second on the trace
                    trace.add(shake.level.toFloat()); if (trace.size > 300) trace.removeAt(0)
                    now = if (shake.level > shake.floor && shake.level > 0.08) shakingNow else null
                }
            }
        }
        if (Device.hasBarometer()) LaunchedEffect(Unit) {
            Device.pressureFast().collect { p ->
                hPa = p
                jump.feed(nowMillis(), p)?.let { d ->
                    QuakeLog.add(QuakeEvent(nowMillis(), QuakeEvent.PRESSURE, d))
                    if (alarm) Device.vibrate(600)
                }
            }
        }

        if (Device.hasAccelerometer()) {
            val c = MaterialTheme.colorScheme.primary
            val grid = MaterialTheme.colorScheme.outlineVariant
            Canvas(Modifier.fillMaxWidth().height(120.dp)) {
                val max = (trace.maxOrNull() ?: 0f).coerceAtLeast(0.15f)
                drawLine(grid, Offset(0f, size.height / 2), Offset(size.width, size.height / 2), 1f)
                val step = size.width / 300f
                trace.forEachIndexed { i, v ->
                    val h = (v / max) * size.height / 2
                    val x = i * step
                    drawLine(c, Offset(x, size.height / 2 - h), Offset(x, size.height / 2 + h), step.coerceAtLeast(1.5f))
                }
            }
            Text(now ?: stringResource(Res.string.qk_quiet), style = MaterialTheme.typography.titleMedium,
                color = if (now != null) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant)
        }
        hPa?.let { Text(stringResource(Res.string.qk_pressure, ((it * 100).toLong() / 100.0).toString()), style = MaterialTheme.typography.bodyMedium) }

        Text(stringResource(Res.string.qk_sensitivity), style = MaterialTheme.typography.titleSmall)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(Res.string.qk_low, Res.string.qk_normal, Res.string.qk_high).forEachIndexed { i, r ->
                FilterChip(sens == i, { sens = i; KeyValueStore.put("quake.sens", i.toString()) }, label = { Text(stringResource(r)) })
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(Res.string.qk_vibrate), style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
            Switch(alarm, { alarm = it; KeyValueStore.put("quake.alarm", if (it) "1" else null) })
        }

        SectionTitle(stringResource(Res.string.qk_log))
        val events = QuakeLog.events
        if (events.isEmpty()) Text(stringResource(Res.string.qk_log_empty), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        events.take(30).forEach { e ->
            val what = if (e.kind == QuakeEvent.SHAKE) stringResource(Res.string.qk_ev_shake, ((e.seconds * 10).toLong() / 10.0).toString(), ((e.value * 100).toLong() / 100.0).toString())
            else stringResource(Res.string.qk_ev_pressure, (if (e.value > 0) "+" else "") + ((e.value * 100).toLong() / 100.0).toString())
            Text(formatDateTime(e.at, lang) + " · " + what, style = MaterialTheme.typography.bodyMedium)
        }
        if (events.isNotEmpty()) TextButton(onClick = { QuakeLog.clear() }) { Text(stringResource(Res.string.qk_clear)) }
        NoteCard(stringResource(Res.string.qk_note))
    }
}
