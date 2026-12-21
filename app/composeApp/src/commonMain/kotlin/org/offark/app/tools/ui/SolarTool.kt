package org.offark.app.tools.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import org.jetbrains.compose.resources.stringResource
import org.offark.app.generated.resources.*
import org.offark.app.tools.Device
import org.offark.app.tools.KeepScreenOn
import org.offark.app.tools.algo.Angles
import org.offark.app.tools.algo.SolarPanel
import org.offark.app.tools.algo.Vec3
import kotlin.math.abs
import kotlin.math.roundToInt

/** Solar panel aligner (F86): aim a panel or solar charger at the Sun now, or at the best fixed spot for the day. */
@Composable
fun SolarTool(onTool: (ToolId) -> Unit) = ToolColumn {
    val place = declinationPlace()
    if (place == null) {
        NoteCard(stringResource(Res.string.sun_no_place), warning = true) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (Device.isAndroid) OutlinedButton(onClick = { onTool(ToolId.GPS) }) { Text(stringResource(Res.string.sun_open_gps)) }
                OutlinedButton(onClick = { onTool(ToolId.COMPASS) }) { Text(stringResource(Res.string.sun_open_compass)) }
            }
        }
        return@ToolColumn
    }
    KeepScreenOn()
    val west = westLetter()
    val now = rememberNow(30_000)
    // At night the "now" aim does not exist: open on the fixed one
    var follow by remember { mutableStateOf(SolarPanel.now(now, place.lat, place.lon) != null) }
    ChoiceChips(listOf(true to stringResource(Res.string.sol_now), false to stringResource(Res.string.sol_day)), follow, { follow = it })
    // "All day" = today's local day while the sun is still to come today; after today's sunset, tomorrow's
    val day = remember(now / 1_800_000, place.lat, place.lon) {
        val today = org.offark.app.platform.todayEpochDay()
        val set = org.offark.app.tools.algo.SunMoon.sunDay(today, place.lat, place.lon).sun.set
        val d = if (set != null && now > set) today + 1 else today
        val start = d * 86_400_000L - org.offark.app.platform.utcOffsetMillis(d * 86_400_000L)
        SolarPanel.bestFixed(start, start + 86_400_000L, place.lat, place.lon)
    }
    val target: SolarPanel.Aim? = if (follow) SolarPanel.now(now, place.lat, place.lon) else day?.aim
    if (target == null) {
        Text(stringResource(if (follow) Res.string.sol_night else Res.string.sol_polar_night), style = MaterialTheme.typography.titleMedium)
        return@ToolColumn
    }
    Text(
        stringResource(Res.string.sol_target, target.azDeg.roundToInt().toString(), Angles.cardinal(target.azDeg, west), target.tiltDeg.roundToInt().toString()),
        style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold,
    )
    if (!follow && day != null) {
        Text(
            stringResource(Res.string.sol_day_share, (day.fixedShare * 100).roundToInt().toString(), (day.flatShare * 100).roundToInt().toString()),
            style = MaterialTheme.typography.bodyMedium,
        )
    }

    // Live: the phone lying on the panel
    if (Device.hasCompass() && Device.hasAccelerometer()) {
        var heading by remember { mutableStateOf<Double?>(null) }
        var g by remember { mutableStateOf<Vec3?>(null) }
        val decl = remember(place.lat, place.lon) { runCatching { fieldAt(place.lat, place.lon).declination }.getOrDefault(0.0) }
        LaunchedEffect(Unit) { Device.compass().collect { heading = it.magneticAzimuth + decl } }
        LaunchedEffect(Unit) { Device.gravity().collect { g = it } }
        val h = heading; val gv = g
        Text(stringResource(Res.string.sol_how), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (h != null && gv != null) {
            val m = SolarPanel.measured(h, gv.x, gv.y, gv.z)
            val ok = Color(0xFF2E9E5B)
            val dTilt = target.tiltDeg - m.tiltDeg
            val tiltOk = abs(dTilt) <= 5
            Text(
                if (tiltOk) stringResource(Res.string.sol_tilt_ok, m.tiltDeg.roundToInt().toString())
                else stringResource(if (dTilt > 0) Res.string.sol_tilt_up else Res.string.sol_tilt_down, abs(dTilt).roundToInt().toString(), m.tiltDeg.roundToInt().toString()),
                style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold,
                color = if (tiltOk) ok else MaterialTheme.colorScheme.onSurface,
            )
            if (m.tiltDeg < 8 && target.tiltDeg >= 8) {
                Text(stringResource(Res.string.sol_lift_first), style = MaterialTheme.typography.titleMedium)
            } else if (target.tiltDeg >= 8) {
                val turn = SolarPanel.turn(m.azDeg, target.azDeg)
                val turnOk = abs(turn) <= 7
                Text(
                    if (turnOk) stringResource(Res.string.sol_turn_ok, m.azDeg.roundToInt().toString(), Angles.cardinal(m.azDeg, west))
                    else stringResource(if (turn > 0) Res.string.sol_turn_right else Res.string.sol_turn_left, abs(turn).roundToInt().toString()),
                    style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold,
                    color = if (turnOk) ok else MaterialTheme.colorScheme.onSurface,
                )
            }
        }
    }
    NoteCard(stringResource(Res.string.sol_note))
}
