package org.offark.app.tools.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource
import org.offark.app.generated.resources.*
import org.offark.app.tools.BleScanner
import org.offark.app.tools.Device
import org.offark.app.tools.KeepScreenOn
import org.offark.app.tools.Sound
import org.offark.app.tools.algo.BleSensors
import org.offark.app.tools.algo.Presence
import org.offark.app.tools.rememberBeaconPermission
import kotlin.math.roundToInt
import kotlin.random.Random

/** F51 + F52: Bluetooth sensors (CO₂, temperature, humidity) and how many devices are around. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun RadarTool() = ToolColumn {
    if (!BleScanner.supported) { NoteCard(stringResource(Res.string.rd_unsupported), warning = true); return@ToolColumn }
    var tab by remember { mutableStateOf(0) }
    SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
        SegmentedButton(selected = tab == 0, onClick = { tab = 0 }, shape = SegmentedButtonDefaults.itemShape(0, 2)) { Text(stringResource(Res.string.rd_tab_sensors)) }
        SegmentedButton(selected = tab == 1, onClick = { tab = 1 }, shape = SegmentedButtonDefaults.itemShape(1, 2)) { Text(stringResource(Res.string.rd_tab_presence)) }
    }
    Text(stringResource(if (tab == 0) Res.string.rd_intro_sensors else Res.string.rd_intro_presence), style = MaterialTheme.typography.bodyLarge)

    var listening by remember { mutableStateOf(false) }
    var problem by remember { mutableStateOf<StringResource?>(null) }
    val ask = rememberBeaconPermission { ok ->
        if (!ok) problem = Res.string.rd_perm
        else if (!BleScanner.enabled()) problem = Res.string.rd_bt_off
        else { problem = null; listening = true }
    }
    if (!listening) {
        BigButton(stringResource(Res.string.rd_start), onClick = { ask() }, modifier = Modifier.fillMaxWidth())
        problem?.let { NoteCard(stringResource(it), warning = true) }
        if (tab == 1) NoteCard(stringResource(Res.string.rd_rotation_note))
        return@ToolColumn
    }
    KeepScreenOn()
    // Not a stop: some phones hear anyway; others stay silent with no error, so say why
    if (remember { BleScanner.locationOffBlocksScan() }) NoteCard(stringResource(Res.string.rd_location_off), warning = true)
    // One scan feeds both tabs, so switching keeps what was learnt.
    val sensors = remember { mutableStateMapOf<String, Pair<BleSensors.Reading, Long>>() }
    val names = remember { mutableStateMapOf<String, String>() }
    val presence = remember { Presence(Random.nextLong()) }
    var tick by remember { mutableLongStateOf(0L) }
    var ended by remember { mutableStateOf(false) }
    var beepNew by remember { mutableStateOf(false) }
    var co2Alarm by remember { mutableStateOf(true) }
    var co2Limit by remember { mutableStateOf(1400) }
    var lastNearArrival by remember { mutableLongStateOf(-1L) }
    DisposableEffect(Unit) { onDispose { Sound.stop() } }

    LaunchedEffect(Unit) {
        BleScanner.scan().collect { a ->
            val now = Device.elapsedMillis()
            val arrival = presence.seen(a.id, a.rssi, now)
            if (arrival?.near == true) {
                lastNearArrival = now
                if (beepNew) { Sound.beep(1800, 120); Device.vibrate(300) }
            }
            BleSensors.decode(a.serviceData, a.manufacturer)?.let { r ->
                sensors[a.id] = r to now
                a.name?.takeIf { it.isNotBlank() }?.let { names[a.id] = it }
            }
        }
        ended = true
    }
    LaunchedEffect(Unit) {
        while (true) {
            delay(1_000); tick = Device.elapsedMillis()
            // A sensor not heard for 30 min (taken away, battery dead) leaves the list
            sensors.entries.filter { tick - it.value.second > 30 * 60_000L }.forEach { sensors.remove(it.key) }
        }
    }
    // CO₂ alarm: any sensor over the limit, at most every 20 s
    // Only readings of the last 5 minutes can sound the alarm: an old high one must not beep for ever
    val worstCo2 = sensors.values.filter { tick == 0L || tick - it.second < 5 * 60_000L }.mapNotNull { it.first.co2 }.maxOrNull()
    val co2Alert = co2Alarm && worstCo2 != null && worstCo2 >= co2Limit
    if (co2Alert) LaunchedEffect(worstCo2 != null && worstCo2 >= co2Limit) {
        while (true) { repeat(3) { Sound.beep(2200, 200); delay(300) }; Device.vibrate(600); delay(20_000) }
    }

    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(stringResource(Res.string.rd_listening), style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary, modifier = Modifier.weight(1f))
        OutlinedButton(onClick = { listening = false; Sound.stop() }, modifier = Modifier.heightIn(min = 48.dp)) { Text(stringResource(Res.string.rd_stop)) }
    }
    if (ended) NoteCard(stringResource(Res.string.rd_failed), warning = true)

    if (tab == 0) {
        if (co2Alert) NoteCard(stringResource(Res.string.rd_alarm_now, worstCo2.toString()), warning = true)
        val list = sensors.entries.sortedWith(compareByDescending<Map.Entry<String, Pair<BleSensors.Reading, Long>>> { it.value.first.co2 ?: -1 }.thenBy { it.key })
        if (list.isEmpty()) Text(stringResource(Res.string.rd_no_sensors), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        for ((id, v) in list) SensorCard(names[id], id, v.first, ((tick - v.second) / 1000).coerceAtLeast(0))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(Res.string.rd_alarm), style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
            Switch(checked = co2Alarm, onCheckedChange = { co2Alarm = it; if (!it) Sound.stop() })
        }
        if (co2Alarm) {
            Text(stringResource(Res.string.rd_alarm_at), style = MaterialTheme.typography.labelLarge)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                for (ppm in listOf(1000, 1400, 2000, 5000)) FilterChip(selected = co2Limit == ppm, onClick = { co2Limit = ppm }, label = { Text("$ppm ppm") })
            }
        }
        NoteCard(stringResource(Res.string.rd_co2_note))
    } else {
        val s = remember(tick) { presence.snapshot(tick) }
        if (s.learning) Text(stringResource(Res.string.rd_learning, (s.learnLeftMs / 1000).toString()), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (lastNearArrival >= 0 && tick - lastNearArrival < 60_000) NoteCard(stringResource(Res.string.rd_new_near), warning = true)
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            BigNumber(s.now, Res.string.rd_now, Modifier.weight(1f))
            BigNumber(s.near, Res.string.rd_near, Modifier.weight(1f))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            BigNumber(if (s.learning) null else s.newRecent, Res.string.rd_new, Modifier.weight(1f))
            BigNumber(s.total, Res.string.rd_total, Modifier.weight(1f))
        }
        if (s.perMinute.size > 1) {
            Text(stringResource(Res.string.rd_history), style = MaterialTheme.typography.labelLarge)
            Bars(s.perMinute)
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(Res.string.rd_alarm_presence), style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
            Switch(checked = beepNew, onCheckedChange = { beepNew = it })
        }
        NoteCard(stringResource(Res.string.rd_rotation_note))
    }
    NoteCard(stringResource(Res.string.rd_keep_open))
}

@Composable
private fun SensorCard(name: String?, id: String, r: BleSensors.Reading, agoS: Long) {
    val level = r.co2?.let { BleSensors.co2Level(it) }
    val bg = when (level) {
        BleSensors.Co2Level.DANGER, BleSensors.Co2Level.BAD -> MaterialTheme.colorScheme.errorContainer
        BleSensors.Co2Level.VENTILATE -> MaterialTheme.colorScheme.tertiaryContainer
        else -> MaterialTheme.colorScheme.secondaryContainer
    }
    val sep = stringResource(Res.string.rd_dec_sep)
    Card(colors = CardDefaults.cardColors(containerColor = bg), modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(listOfNotNull(name, r.kind.model).distinct().joinToString(" · ") + " · …" + id.takeLast(5), style = MaterialTheme.typography.labelLarge)
            if (r.encrypted) Text(stringResource(Res.string.rd_encrypted), style = MaterialTheme.typography.bodyMedium)
            r.co2?.let {
                Text("CO₂ $it ppm", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
                Text(stringResource(co2Text(level!!)), style = MaterialTheme.typography.titleMedium)
            }
            val parts = listOfNotNull(
                r.tempC?.let { fmt1(it, sep) + " °C" },
                r.humidity?.let { fmt0(it) + " % " + stringResource(Res.string.rd_hum) },
                r.pressureHpa?.let { fmt0(it) + " hPa" },
                r.pm25?.let { "PM2.5 $it µg/m³" },
                r.pm10?.let { "PM10 $it µg/m³" },
            )
            if (parts.isNotEmpty()) Text(parts.joinToString("  ·  "), style = if (r.co2 == null) MaterialTheme.typography.headlineSmall else MaterialTheme.typography.titleMedium)
            Text(listOfNotNull(r.battery?.let { stringResource(Res.string.rd_battery, it.toString()) }, stringResource(Res.string.rd_ago, agoS.toString())).joinToString("  ·  "),
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

private fun co2Text(l: BleSensors.Co2Level): StringResource = when (l) {
    BleSensors.Co2Level.GOOD -> Res.string.rd_co2_good
    BleSensors.Co2Level.VENTILATE -> Res.string.rd_co2_vent
    BleSensors.Co2Level.BAD -> Res.string.rd_co2_bad
    BleSensors.Co2Level.DANGER -> Res.string.rd_co2_danger
}

@Composable
private fun BigNumber(n: Int?, label: StringResource, modifier: Modifier) {
    Column(
        modifier.clip(RoundedCornerShape(14.dp)).background(MaterialTheme.colorScheme.surfaceContainer).padding(14.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(n?.toString() ?: "–", style = MaterialTheme.typography.displaySmall, fontWeight = FontWeight.Bold)
        Text(stringResource(label), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun Bars(values: List<Int>) {
    val color = MaterialTheme.colorScheme.primary
    val max = (values.maxOrNull() ?: 1).coerceAtLeast(1)
    Canvas(Modifier.fillMaxWidth().height(70.dp)) {
        val w = size.width / 60f
        values.takeLast(60).forEachIndexed { i, v ->
            val h = size.height * v / max
            drawRect(color, Offset(i * w + 1f, size.height - h), Size((w - 2f).coerceAtLeast(1f), h))
        }
        drawRect(color.copy(alpha = 0.25f), Offset(0f, size.height - 1f), Size(size.width, 1f))
    }
}

private fun fmt1(d: Double, sep: String): String { val t = (d * 10).roundToInt(); val a = kotlin.math.abs(t); return (if (t < 0) "-" else "") + "${a / 10}$sep${a % 10}" }
private fun fmt0(d: Double): String = d.roundToInt().toString()
