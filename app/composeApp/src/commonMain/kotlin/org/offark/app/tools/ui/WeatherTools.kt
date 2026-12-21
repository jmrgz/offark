package org.offark.app.tools.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.onEach
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.stringResource
import org.offark.app.data.AppSettings
import org.offark.app.generated.resources.*
import org.offark.app.platform.formatTime
import org.offark.app.platform.nowMillis
import org.offark.app.platform.todayEpochDay
import org.offark.app.platform.utcOffsetMillis
import org.offark.app.tools.Days
import org.offark.app.tools.Device
import org.offark.app.tools.GpsEvent
import org.offark.app.tools.KeepScreenOn
import org.offark.app.tools.LocationPermission
import org.offark.app.tools.ToolsData
import org.offark.app.tools.algo.Pressure
import org.offark.app.tools.algo.PressureSample
import org.offark.app.tools.algo.SunMoon
import androidx.compose.ui.text.font.FontWeight
import org.offark.app.platform.KeyValueStore
import org.offark.app.tools.algo.TurnBack
import org.offark.app.tools.rememberLocationPermissionRequest
import kotlin.math.PI
import kotlin.math.cos

// ---------------------------------------------------------------------------
// Barometer and altimeter (F30)
// ---------------------------------------------------------------------------

/**
 * Pressure, altitude and the 3-hour trend. A reading is stored every 10 min while this screen is open
 * (optionally with the screen kept on) and, if the user turns on the storm warning (F69), every ~15 min
 * with OffArk closed (StormWatchPlatform). See README "Tools pack".
 */
@Composable
fun BarometerTool() {
    val hasBaro = Device.isAndroid && Device.hasBarometer()
    var hPa by remember { mutableStateOf<Double?>(null) }
    var keepOn by remember { mutableStateOf(false) }
    if (keepOn) KeepScreenOn()
    LaunchedEffect(hasBaro) {
        if (!hasBaro) return@LaunchedEffect
        var avg: Double? = null
        Device.pressure().onEach { p ->
            val a = avg?.let { it + 0.3 * (p - it) } ?: p
            avg = a; hPa = a
            ToolsData.logPressure(PressureSample(nowMillis(), a))
        }.collect()
    }
    ToolColumn {
        when {
            !Device.isAndroid -> OnlyAndroidCard(stringResource(Res.string.baro_web))
            !hasBaro -> NoteCard(stringResource(Res.string.baro_no_sensor), warning = true)
        }
        if (hasBaro) {
            val p = hPa
            if (p == null) Text(stringResource(Res.string.baro_waiting), style = MaterialTheme.typography.bodyLarge)
            else {
                SectionTitle(stringResource(Res.string.baro_pressure))
                BigValue(num(p, 1), "hPa")
                Text(stringResource(Res.string.ux_baro_units), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(
                    stringResource(Res.string.baro_altitude, num(Pressure.altitude(p, ToolsData.qnh))),
                    style = MaterialTheme.typography.titleLarge,
                )
            }
            TrendCard()
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(Res.string.tp_keep_screen), style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
                Switch(checked = keepOn, onCheckedChange = { keepOn = it })
            }
            StormWatchRow()
            HorizontalDivider()
            QnhCard(p)
        }
        HorizontalDivider()
        GpsAltitudeCard(hPa)
    }
}

@Composable
private fun TrendCard() {
    val log = ToolsData.pressureLog
    val trend = remember(log) { Pressure.trend(log) }
    SectionTitle(stringResource(Res.string.baro_trend_title))
    if (trend == null) {
        NoteCard(stringResource(if (ToolsData.stormWatch) Res.string.baro_trend_need_bg else Res.string.baro_trend_need))
    } else {
        val label = stringResource(
            when (trend.direction) {
                Pressure.Direction.STEADY -> Res.string.baro_t_steady
                Pressure.Direction.RISING -> when (trend.rate) {
                    Pressure.Rate.SLOW -> Res.string.baro_t_rising_slow
                    Pressure.Rate.NORMAL -> Res.string.baro_t_rising
                    Pressure.Rate.QUICK -> Res.string.baro_t_rising_quick
                    else -> Res.string.baro_t_rising_vquick
                }
                Pressure.Direction.FALLING -> when (trend.rate) {
                    Pressure.Rate.SLOW -> Res.string.baro_t_falling_slow
                    Pressure.Rate.NORMAL -> Res.string.baro_t_falling
                    Pressure.Rate.QUICK -> Res.string.baro_t_falling_quick
                    else -> Res.string.baro_t_falling_vquick
                }
            }
        )
        val sign = if (trend.change3h > 0) "+" else ""
        Text(label, style = MaterialTheme.typography.headlineSmall)
        Text(stringResource(Res.string.baro_trend_change, sign + num(trend.change3h, 1)), style = MaterialTheme.typography.titleMedium)
        if (trend.approximate) Text(
            stringResource(Res.string.baro_trend_approx, ago(trend.spanMs)),
            style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        val hint = when (trend.hint) {
            Pressure.Hint.STORM -> Res.string.baro_hint_storm
            Pressure.Hint.WORSE -> Res.string.baro_hint_worse
            Pressure.Hint.SAME -> Res.string.baro_hint_same
            Pressure.Hint.BETTER -> Res.string.baro_hint_better
        }
        NoteCard(stringResource(hint), warning = trend.hint == Pressure.Hint.STORM || trend.hint == Pressure.Hint.WORSE)
        ForecastCard(log.last().hPa, trend.direction)
    }
    if (log.size >= 2) PressureChart(log)
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(
            stringResource(Res.string.baro_log_count, log.size),
            style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f),
        )
        if (log.isNotEmpty()) TextButton(onClick = { ToolsData.clearPressureLog() }) { Text(stringResource(Res.string.baro_log_clear)) }
    }
    Text(stringResource(Res.string.baro_hint_note), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

/**
 * Zambretti outlook for the next hours. Needs sea-level pressure, so only after the user has given the
 * altitude of where they are (calibrate with a known altitude or the GPS below); it is right only there.
 */
@Composable
private fun ForecastCard(hPa: Double, direction: Pressure.Direction) {
    SectionTitle(stringResource(Res.string.baro_fc_title))
    val alt = ToolsData.baroAlt
    if (alt == null) {
        NoteCard(stringResource(Res.string.baro_fc_need_alt))
        return
    }
    val now = nowMillis()
    val month = Days.ymd((now + utcOffsetMillis(now)) / 86_400_000L).m
    val south = (ToolsData.lastFix?.lat ?: 1.0) < 0
    val sea = Pressure.qnhFor(hPa, alt)
    val o = Pressure.outlook(Pressure.zambrettiNumber(sea, direction, month, south))
    val text = when (o) {
        Pressure.Outlook.SETTLED -> Res.string.baro_fc_settled
        Pressure.Outlook.FINE_WORSENING -> Res.string.baro_fc_fine_worsening
        Pressure.Outlook.FAIR_SHOWERS -> Res.string.baro_fc_fair_showers
        Pressure.Outlook.SHOWERY -> Res.string.baro_fc_showery
        Pressure.Outlook.IMPROVING -> Res.string.baro_fc_improving
        Pressure.Outlook.UNSETTLED -> Res.string.baro_fc_unsettled
        Pressure.Outlook.VERY_UNSETTLED -> Res.string.baro_fc_very_unsettled
        Pressure.Outlook.STORMY -> Res.string.baro_fc_stormy
    }
    Text(stringResource(text), style = MaterialTheme.typography.headlineSmall)
    Text(
        stringResource(Res.string.baro_fc_note, num(sea, 0), num(alt)),
        style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

/** Line of the stored readings (last 48 h), scaled to their own range (at least 4 hPa). */
@Composable
private fun PressureChart(log: List<PressureSample>) {
    val color = MaterialTheme.colorScheme.primary
    val grid = MaterialTheme.colorScheme.outlineVariant
    Canvas(Modifier.fillMaxWidth().height(96.dp)) {
        val t0 = log.first().timeMillis.toFloat(); val t1 = log.last().timeMillis.toFloat()
        val lo = log.minOf { it.hPa }; val hi = log.maxOf { it.hPa }
        val mid = (lo + hi) / 2; val half = maxOf((hi - lo) / 2, 2.0)
        fun x(t: Long) = if (t1 > t0) (t - t0) / (t1 - t0) * size.width else size.width / 2
        fun y(p: Double) = (size.height * (0.5 - (p - mid) / (2 * half) * 0.9)).toFloat()
        drawLine(grid, Offset(0f, size.height / 2), Offset(size.width, size.height / 2), strokeWidth = 1.dp.toPx())
        val path = Path()
        log.forEachIndexed { i, s -> if (i == 0) path.moveTo(x(s.timeMillis), y(s.hPa)) else path.lineTo(x(s.timeMillis), y(s.hPa)) }
        drawPath(path, color, style = Stroke(width = 3.dp.toPx()))
    }
}

@Composable
private fun QnhCard(hPa: Double?) {
    var qnhText by remember { mutableStateOf(num(ToolsData.qnh, 2)) }
    var known by remember { mutableStateOf("") }
    NumberField(
        qnhText, { qnhText = it; parseNum(it)?.takeIf { v -> v in 850.0..1090.0 }?.let { v -> ToolsData.updateQnh(v) } },
        stringResource(Res.string.baro_qnh), supporting = stringResource(Res.string.baro_qnh_hint),
    )
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        NumberField(known, { known = it }, stringResource(Res.string.baro_known_alt), modifier = Modifier.weight(1f), signed = true)
    }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedButton(
            onClick = {
                val alt = parseNum(known); val p = hPa
                if (alt != null && p != null) {
                    val q = Pressure.qnhFor(p, alt)
                    ToolsData.updateQnh(q); qnhText = num(q, 2); ToolsData.updateBaroAlt(alt)
                }
            },
            enabled = hPa != null && parseNum(known) != null,
        ) { Text(stringResource(Res.string.baro_calibrate)) }
        TextButton(onClick = { ToolsData.updateQnh(Pressure.STANDARD_HPA); qnhText = num(Pressure.STANDARD_HPA, 2); ToolsData.updateBaroAlt(null) }) {
            Text(stringResource(Res.string.baro_qnh_reset))
        }
    }
}

@Composable
private fun GpsAltitudeCard(hPa: Double?) {
    SectionTitle(stringResource(Res.string.baro_gps_title))
    if (!Device.isAndroid || !Device.hasGps()) {
        if (Device.isAndroid) NoteCard(stringResource(Res.string.gps_none), warning = true)
        return
    }
    var running by remember { mutableStateOf(false) }
    var denied by remember { mutableStateOf(false) }
    var alt by remember { mutableStateOf<Double?>(null) }
    var acc by remember { mutableStateOf<Double?>(null) }
    val request = rememberLocationPermissionRequest { p -> if (p == LocationPermission.FINE) running = true else denied = true }
    LaunchedEffect(running) {
        if (!running) return@LaunchedEffect
        Device.gps().collect { e ->
            if (e is GpsEvent.Fix) {
                ToolsData.saveFix(e.fix)
                e.fix.altitudeM?.let { alt = it; acc = e.fix.accuracyM }
            }
        }
    }
    if (!running) {
        OutlinedButton(onClick = {
            denied = false
            if (Device.locationPermission() == LocationPermission.FINE) running = true else request()
        }) {
            Icon(painterResource(Res.drawable.tool_gps), null, modifier = Modifier.size(18.dp))
            Text("  " + stringResource(Res.string.baro_gps_button))
        }
        if (denied) Text(stringResource(Res.string.baro_gps_denied), color = MaterialTheme.colorScheme.error)
    } else {
        val a = alt
        if (a == null) Text(stringResource(Res.string.baro_gps_searching), style = MaterialTheme.typography.bodyLarge)
        else {
            Text(
                acc?.let { stringResource(Res.string.baro_gps_alt, num(a), num(it)) } ?: stringResource(Res.string.baro_gps_alt_noacc, num(a)),
                style = MaterialTheme.typography.titleLarge,
            )
            if (hPa != null) OutlinedButton(onClick = { ToolsData.updateQnh(Pressure.qnhFor(hPa, a)); ToolsData.updateBaroAlt(a) }) {
                Text(stringResource(Res.string.baro_gps_use))
            }
        }
        TextButton(onClick = { running = false }) { Text(stringResource(Res.string.stop)) }
    }
    Text(stringResource(Res.string.baro_gps_note), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

// ---------------------------------------------------------------------------
// Sun and moon (F31e)
// ---------------------------------------------------------------------------

@Composable
fun SunMoonTool(onTool: (ToolId) -> Unit) {
    val lang = AppSettings.effectiveLanguage
    val fix = ToolsData.lastFix
    val manual = ToolsData.manualPlace
    // newest of the last GPS fix and the compass's manual place
    val place: Triple<Double, Double, String>? = when {
        fix != null && (manual == null || fix.timeMillis >= manual.timeMillis) ->
            Triple(fix.lat, fix.lon, stringResource(Res.string.sun_place_fix, org.offark.app.platform.formatDateTime(fix.timeMillis, lang)))
        manual != null -> Triple(manual.lat, manual.lon, stringResource(Res.string.sun_place_manual, manual.label.ifBlank { num(manual.lat, 2) + ", " + num(manual.lon, 2) }))
        else -> null
    }
    val now = rememberNow(30_000)
    val today = remember(now / 600_000) { todayEpochDay() }
    var offset by remember { mutableLongStateOf(0L) }
    val day = today + offset
    ToolColumn {
        if (place == null) {
            NoteCard(stringResource(Res.string.sun_no_place), warning = true) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (Device.isAndroid) OutlinedButton(onClick = { onTool(ToolId.GPS) }) { Text(stringResource(Res.string.sun_open_gps)) }
                    OutlinedButton(onClick = { onTool(ToolId.COMPASS) }) { Text(stringResource(Res.string.sun_open_compass)) }
                }
            }
            return@ToolColumn
        }
        val (lat, lon, label) = place
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = { offset-- }) {
                Icon(painterResource(Res.drawable.ic_chevron), stringResource(Res.string.sun_prev_day), modifier = Modifier.size(24.dp).then(Modifier.flipped()))
            }
            Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    if (offset == 0L) stringResource(Res.string.sun_today) + " · " + Days.format(day, lang) else Days.format(day, lang),
                    style = MaterialTheme.typography.titleMedium,
                )
                if (offset != 0L) TextButton(onClick = { offset = 0 }) { Text(stringResource(Res.string.sun_today)) }
            }
            IconButton(onClick = { offset++ }) {
                Icon(painterResource(Res.drawable.ic_chevron), stringResource(Res.string.sun_next_day), modifier = Modifier.size(24.dp))
            }
        }
        Text(label, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)

        val sun = remember(day, lat, lon) { SunMoon.sunDay(day, lat, lon) }
        fun t(ms: Long?) = ms?.let { formatTime(it, lang) } ?: "—"
        SectionTitle(stringResource(Res.string.sun_title))
        if (offset == 0L) {
            val s = sun.sun
            val line = when {
                s.alwaysUp -> stringResource(Res.string.sun_always_up)
                s.alwaysDown -> sun.civil.set?.takeIf { now < it }?.let { stringResource(Res.string.sun_left_civil, t(it)) }
                    ?: stringResource(Res.string.sun_always_down)
                s.rise != null && now < s.rise -> stringResource(Res.string.sun_before, t(s.rise), ago(s.rise - now))
                s.set != null && now < s.set -> stringResource(Res.string.sun_left, ago(s.set - now), t(s.set))
                sun.civil.set != null && now < sun.civil.set -> stringResource(Res.string.sun_left_civil, t(sun.civil.set))
                else -> stringResource(Res.string.sun_night)
            }
            Text(line, style = MaterialTheme.typography.titleLarge)
        } else if (sun.sun.alwaysUp || sun.sun.alwaysDown) {
            Text(stringResource(if (sun.sun.alwaysUp) Res.string.sun_always_up else Res.string.sun_always_down), style = MaterialTheme.typography.titleLarge)
        }
        InfoRow(stringResource(Res.string.sun_dawn), t(sun.civil.rise))
        InfoRow(stringResource(Res.string.sun_rise), t(sun.sun.rise), strong = true)
        InfoRow(stringResource(Res.string.sun_noon), t(sun.noon))
        InfoRow(stringResource(Res.string.sun_set), t(sun.sun.set), strong = true)
        InfoRow(stringResource(Res.string.sun_dusk), t(sun.civil.set))
        InfoRow(stringResource(Res.string.sun_length), clockHm(sun.dayLengthMs))
        if (offset == 0L) {
            val dusk = sun.civil.set
            val sunset = sun.sun.set
            if (sunset != null && dusk != null && now < dusk) TurnBackCard(now, sun.civil.rise ?: sun.sun.rise ?: (now - 12 * 3_600_000L), sunset, dusk, lang)
        }

        HorizontalDivider()
        SectionTitle(stringResource(Res.string.moon_title))
        val dayStart = day * 86_400_000L - utcOffsetMillis(day * 86_400_000L)
        val at = if (offset == 0L) now else dayStart + 12 * 3_600_000L
        val phase = remember(at / 3_600_000) { SunMoon.moonPhase(at) }
        val moon = remember(dayStart, lat, lon) { SunMoon.moonRiseSet(dayStart, lat, lon) }
        Row(verticalAlignment = Alignment.CenterVertically) {
            MoonDisc(phase, lat < 0, Modifier.size(72.dp))
            Spacer(Modifier.width(16.dp))
            Column {
                Text(stringResource(phaseName(phase.phase)), style = MaterialTheme.typography.titleLarge)
                Text(stringResource(Res.string.moon_illum, num(phase.illumination * 100) + " %"), style = MaterialTheme.typography.bodyLarge)
            }
        }
        val noEvent = stringResource(Res.string.moon_no_event)
        InfoRow(stringResource(Res.string.moon_rise), moon.rise?.let { t(it) } ?: noEvent)
        InfoRow(stringResource(Res.string.moon_set), moon.set?.let { t(it) } ?: noEvent)
        val nextFull = remember(day) { SunMoon.nextPhase(dayStart, 180.0) }
        val nextNew = remember(day) { SunMoon.nextPhase(dayStart, 0.0) }
        InfoRow(stringResource(Res.string.moon_next_full), Days.format((nextFull + utcOffsetMillis(nextFull)) / 86_400_000L, lang))
        InfoRow(stringResource(Res.string.moon_next_new), Days.format((nextNew + utcOffsetMillis(nextNew)) / 86_400_000L, lang))
        NoteCard(stringResource(Res.string.sun_moon_note))
        Text(stringResource(Res.string.sun_clock_note), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** "When to turn back" (to be home before dark): halfway between leaving and the deadline, less a margin. */
@Composable
private fun TurnBackCard(now: Long, dawn: Long, sunset: Long, dusk: Long, lang: String) {
    // Kept across visits on the same outing: saved the first time, forgotten if it was before today's first light
    var start by remember {
        val kept = KeyValueStore.get("tools.turnStart")?.toLongOrNull()?.takeIf { it in dawn..now }
        mutableLongStateOf(kept ?: now.also { KeyValueStore.put("tools.turnStart", it.toString()) })
    }
    var byDusk by remember { mutableStateOf(KeyValueStore.get("tools.turnDusk") == "1") }
    var margin by remember { mutableStateOf(KeyValueStore.get("tools.turnMargin")?.toIntOrNull() ?: 30) }
    var alarmSet by remember { mutableStateOf(false) }
    fun setStart(v: Long) { start = minOf(v, now); KeyValueStore.put("tools.turnStart", start.toString()); alarmSet = false }
    HorizontalDivider()
    SectionTitle(stringResource(Res.string.tb_title))
    Text(stringResource(Res.string.tb_text), style = MaterialTheme.typography.bodyLarge)
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(stringResource(Res.string.tb_start, formatTime(start, lang)), style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
        OutlinedButton(onClick = { setStart(start - 15 * 60_000L) }) { Text("−15 min") }
        OutlinedButton(onClick = { setStart(start + 15 * 60_000L) }, enabled = start + 15 * 60_000L <= now) { Text("+15 min") }
    }
    TextButton(onClick = { setStart(now) }) { Text(stringResource(Res.string.tb_now)) }
    Text(stringResource(Res.string.tb_by), style = MaterialTheme.typography.labelLarge)
    ChoiceChips(listOf(false to stringResource(Res.string.sun_set) + " " + formatTime(sunset, lang), true to stringResource(Res.string.sun_dusk) + " " + formatTime(dusk, lang)), byDusk, {
        byDusk = it; KeyValueStore.put("tools.turnDusk", if (it) "1" else "0"); alarmSet = false
    })
    Text(stringResource(Res.string.tb_margin), style = MaterialTheme.typography.labelLarge)
    ChoiceChips(listOf(0, 30, 60, 90).map { it to "$it min" }, margin, {
        margin = it; KeyValueStore.put("tools.turnMargin", it.toString()); alarmSet = false
    })
    val turn = TurnBack.at(start, if (byDusk) dusk else sunset, margin * 60_000L)
    if (turn == null || turn <= now) {
        NoteCard(stringResource(Res.string.tb_late), warning = true)
    } else {
        Text(stringResource(Res.string.tb_at, formatTime(turn, lang)), style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
        Text(stringResource(Res.string.tb_in, ago(turn - now)), style = MaterialTheme.typography.bodyLarge)
        val label = stringResource(Res.string.tb_timer_label)
        if (alarmSet) Text(stringResource(Res.string.tb_alarm_set), color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.bodyMedium)
        else OutlinedButton(onClick = { ToolsData.startTimer(label, (turn - nowMillis()) / 60_000.0); alarmSet = true }) { Text(stringResource(Res.string.tb_alarm)) }
    }
    Text(stringResource(Res.string.tb_note), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

internal fun phaseName(p: SunMoon.Phase) = when (p) {
    SunMoon.Phase.NEW -> Res.string.moon_new
    SunMoon.Phase.WAXING_CRESCENT -> Res.string.moon_waxing_crescent
    SunMoon.Phase.FIRST_QUARTER -> Res.string.moon_first_quarter
    SunMoon.Phase.WAXING_GIBBOUS -> Res.string.moon_waxing_gibbous
    SunMoon.Phase.FULL -> Res.string.moon_full
    SunMoon.Phase.WANING_GIBBOUS -> Res.string.moon_waning_gibbous
    SunMoon.Phase.LAST_QUARTER -> Res.string.moon_last_quarter
    SunMoon.Phase.WANING_CRESCENT -> Res.string.moon_waning_crescent
}

/** "11 h 05 min" */
private fun clockHm(ms: Long): String {
    val m = ms / 60_000
    return "${m / 60} h ${(m % 60).toString().padStart(2, '0')} min"
}

@Composable
private fun InfoRow(label: String, value: String, strong: Boolean = false) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(label, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
        Text(value, style = if (strong) MaterialTheme.typography.titleLarge else MaterialTheme.typography.titleMedium)
    }
}

/** Mirrored icon (a left chevron from the right one). */
private fun Modifier.flipped(): Modifier = this.graphicsLayer(scaleX = -1f)

/**
 * The lit part of the Moon as seen from the northern hemisphere (lit on the right while waxing);
 * mirrored in the southern hemisphere.
 */
@Composable
private fun MoonDisc(phase: SunMoon.MoonPhase, south: Boolean, modifier: Modifier) {
    val lit = MaterialTheme.colorScheme.primary
    val dark = MaterialTheme.colorScheme.surfaceContainerHighest
    val edge = MaterialTheme.colorScheme.outline
    Canvas(modifier) {
        val r = size.minDimension / 2
        val c = Offset(size.width / 2, size.height / 2)
        drawCircle(dark, r, c)
        // terminator: an ellipse of half-width |cos(angle)|·r
        val k = cos(phase.angle * PI / 180).toFloat() // 1 new, 0 quarter, -1 full
        val rightLit = phase.waxing != south
        val path = Path()
        val steps = 48
        for (i in 0..steps) { // outer limb, half circle on the lit side
            val a = -PI / 2 + PI * i / steps
            val x = (cos(a) * r).toFloat() * (if (rightLit) 1 else -1)
            val y = (kotlin.math.sin(a) * r).toFloat()
            if (i == 0) path.moveTo(c.x + x, c.y + y) else path.lineTo(c.x + x, c.y + y)
        }
        for (i in steps downTo 0) { // terminator back up
            val a = -PI / 2 + PI * i / steps
            val x = (cos(a) * r).toFloat() * k * (if (rightLit) 1 else -1)
            val y = (kotlin.math.sin(a) * r).toFloat()
            path.lineTo(c.x + x, c.y + y)
        }
        path.close()
        drawPath(path, lit)
        drawCircle(edge, r, c, style = Stroke(width = 1.5.dp.toPx()))
    }
}

/** F69: the storm warning with OffArk closed; asks for notifications first (Android 13+), works the same if denied. */
@Composable
private fun StormWatchRow() {
    if (!org.offark.app.tools.StormWatchPlatform.supported) return
    val on = ToolsData.stormWatch
    val ask = org.offark.app.kit.rememberNotificationPermissionRequest { ToolsData.updateStormWatch(true) }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(stringResource(Res.string.baro_storm_watch), style = MaterialTheme.typography.bodyLarge)
            Text(stringResource(Res.string.baro_storm_watch_text), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Switch(checked = on, onCheckedChange = { if (it) ask() else ToolsData.updateStormWatch(false) })
    }
}
