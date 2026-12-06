package org.offark.app.tools.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.stringResource
import org.offark.app.data.AppSettings
import org.offark.app.data.ThemePref
import org.offark.app.generated.resources.*
import org.offark.app.platform.formatDateTime
import org.offark.app.platform.formatTime
import org.offark.app.tools.Device
import org.offark.app.tools.KeepScreenOn
import org.offark.app.tools.algo.Angles
import org.offark.app.tools.algo.Coords
import org.offark.app.tools.algo.Figure
import org.offark.app.tools.algo.Sky
import org.offark.app.tools.algo.SkyProjection
import org.offark.app.tools.algo.SkySnapshot
import org.offark.app.tools.algo.StarCatalog
import org.offark.app.ui.AppTheme
import org.offark.app.ui.LocalAppTheme
import org.offark.app.ui.LocalBrand
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

// ---------------------------------------------------------------------------
// Star map for orientation (F31): Pole Star / Southern Cross, following the compass
// ---------------------------------------------------------------------------

/** Horizontal field of view of the "in front of you" view, in degrees. */
private const val FRONT_FOV = 100.0

@Composable
fun StarsTool(onTool: (ToolId) -> Unit) {
    val lang = AppSettings.effectiveLanguage
    val place = declinationPlace()
    var showPlace by remember { mutableStateOf(false) }
    val hasCompass = remember { Device.isAndroid && Device.hasCompass() }
    var follow by remember { mutableStateOf(hasCompass) }
    var dome by remember { mutableStateOf(false) }
    val south = place != null && place.lat < 0
    var manualHeading by remember(south) { mutableDoubleStateOf(if (south) 180.0 else 0.0) }
    var hourShift by remember { mutableIntStateOf(0) }
    val now = rememberNow(20_000)
    if (follow) KeepScreenOn()

    ToolColumn {
        if (place == null) {
            NoteCard(stringResource(Res.string.stars_no_place), warning = true) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = { showPlace = true }) { Text(stringResource(Res.string.stars_choose_place)) }
                    if (Device.isAndroid && Device.hasGps()) OutlinedButton(onClick = { onTool(ToolId.GPS) }) { Text(stringResource(Res.string.stars_open_gps)) }
                }
            }
            MethodCards(lat = null)
            if (showPlace) PlaceDialog(onOpenGps = { showPlace = false; onTool(ToolId.GPS) }, onDismiss = { showPlace = false })
            return@ToolColumn
        }
        val t = now + hourShift * 3_600_000L
        val snap = remember(place.lat, place.lon, t / 60_000) { SkySnapshot.compute(place.lat, place.lon, t) }
        val decl = remember(place.lat, place.lon) { fieldAt(place.lat, place.lon).declination }
        val heading: Double = if (follow && hasCompass) {
            val (magnetic, _) = rememberHeading()
            magnetic?.let { Sky.norm360(it + decl) } ?: manualHeading
        } else manualHeading
        val currentHeading by rememberUpdatedState(heading)

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(selected = !dome, onClick = { dome = false }, label = { Text(stringResource(Res.string.stars_view_front)) })
            FilterChip(selected = dome, onClick = { dome = true }, label = { Text(stringResource(Res.string.stars_view_dome)) })
        }
        SkyCanvas(
            snap, heading, dome, lang == "es",
            onTurn = { deg -> if (follow) { manualHeading = currentHeading; follow = false }; manualHeading = Sky.norm360(manualHeading + deg) },
            modifier = Modifier.fillMaxWidth().aspectRatio(if (dome) 1f else 1.05f).clip(RoundedCornerShape(16.dp)),
        )
        Text(stringResource(Res.string.stars_facing, headingText(heading)), style = MaterialTheme.typography.titleLarge)
        if (hasCompass) Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(selected = follow, onClick = { follow = true }, label = { Text(stringResource(Res.string.stars_follow)) })
            FilterChip(selected = !follow, onClick = { manualHeading = heading; follow = false }, label = { Text(stringResource(Res.string.stars_manual)) })
        }
        Text(
            stringResource(
                when {
                    !Device.isAndroid -> Res.string.stars_web
                    !hasCompass -> Res.string.stars_no_compass
                    follow -> Res.string.stars_hold_flat
                    else -> Res.string.stars_drag_hint
                },
            ),
            style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        // Time: now, or a few hours before/after ("where will it be later?")
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(selected = false, onClick = { hourShift = (hourShift - 1).coerceAtLeast(-12) }, label = { Text(stringResource(Res.string.stars_minus_hour)) })
            FilterChip(selected = hourShift == 0, onClick = { hourShift = 0 }, label = { Text(stringResource(Res.string.stars_now)) })
            FilterChip(selected = false, onClick = { hourShift = (hourShift + 1).coerceAtMost(12) }, label = { Text(stringResource(Res.string.stars_plus_hour)) })
        }
        Text(
            if (hourShift == 0) stringResource(Res.string.stars_time_now, formatTime(t, lang))
            else stringResource(Res.string.stars_time_shift, formatTime(t, lang), (if (hourShift > 0) "+" else "−") + abs(hourShift) + " h"),
            style = MaterialTheme.typography.bodyLarge,
        )
        when (snap.darkness) {
            Sky.Darkness.DAY -> NoteCard(stringResource(Res.string.stars_day), warning = true)
            Sky.Darkness.TWILIGHT -> NoteCard(stringResource(Res.string.stars_twilight))
            Sky.Darkness.NIGHT -> {}
        }
        val phase = stringResource(phaseName(snap.moonPhase.phase)).lowercase()
        Text(
            if (snap.moon.altDeg > 0) stringResource(
                Res.string.stars_moon_up, phase, num(snap.moonPhase.illumination * 100) + " %",
                num(snap.moon.altDeg), Angles.cardinal(snap.moon.azDeg, westLetter()),
            ) else stringResource(Res.string.stars_moon_down, phase),
            style = MaterialTheme.typography.bodyLarge,
        )
        if (LocalAppTheme.current != AppTheme.NIGHT) {
            NoteCard(stringResource(Res.string.stars_night_mode_why)) {
                OutlinedButton(onClick = { AppSettings.updateTheme(ThemePref.NIGHT) }, modifier = Modifier.heightIn(min = 48.dp)) {
                    Text(stringResource(Res.string.stars_night_mode))
                }
            }
        }
        MethodCards(place.lat)
        // Where
        Text(
            if (place.fromGps) stringResource(Res.string.stars_place_gps, formatDateTime(place.timeMillis, lang))
            else stringResource(Res.string.stars_place_manual, place.label ?: Coords.toDecimal(place.lat, place.lon, 2)),
            style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        OutlinedButton(onClick = { showPlace = true }, modifier = Modifier.heightIn(min = 48.dp)) {
            Icon(painterResource(Res.drawable.ic_pin), null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(6.dp))
            Text(stringResource(Res.string.stars_change_place))
        }
        Text(stringResource(Res.string.stars_clock_note), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(
            stringResource(Res.string.stars_data_note, StarCatalog.stars.size),
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (showPlace) PlaceDialog(onOpenGps = { showPlace = false; onTool(ToolId.GPS) }, onDismiss = { showPlace = false })
    }
}

/** The two methods in plain steps; the one for this hemisphere first and open. */
@Composable
private fun MethodCards(lat: Double?) {
    val southFirst = lat != null && lat < 0
    val north = @Composable { open: Boolean ->
        HelpExpander(stringResource(Res.string.stars_north_title), startOpen = open) {
            if (lat != null && lat < 8) HelpText(stringResource(Res.string.stars_polaris_low), strong = true)
            HelpText(stringResource(Res.string.stars_north_1))
            HelpText(stringResource(Res.string.stars_north_2))
            HelpText(stringResource(Res.string.stars_north_3))
            HelpText(stringResource(Res.string.stars_north_4))
            HelpText(stringResource(Res.string.stars_north_5), strong = true)
            HelpText(stringResource(Res.string.stars_north_6))
        }
    }
    val southCard = @Composable { open: Boolean ->
        HelpExpander(stringResource(Res.string.stars_south_title), startOpen = open) {
            if (lat != null && lat > 15) HelpText(stringResource(Res.string.stars_cross_low), strong = true)
            HelpText(stringResource(Res.string.stars_south_1))
            HelpText(stringResource(Res.string.stars_south_2))
            HelpText(stringResource(Res.string.stars_south_3))
            HelpText(stringResource(Res.string.stars_south_4))
            HelpText(stringResource(Res.string.stars_south_5), strong = true)
            HelpText(stringResource(Res.string.stars_south_6))
        }
    }
    if (southFirst) { southCard(true); north(false) } else { north(lat != null); southCard(false) }
    HelpExpander(stringResource(Res.string.stars_more_title)) {
        HelpText(stringResource(Res.string.stars_more_1))
        HelpText(stringResource(Res.string.stars_more_2))
        HelpText(stringResource(Res.string.stars_more_3))
    }
}

/** Colours of the sky view: dark and dim always; all red in night mode. */
private data class SkyColors(
    val sky: Color, val ground: Color, val star: Color, val line: Color, val label: Color,
    val guide: Color, val horizon: Color, val north: Color,
)

@Composable
private fun skyColors(): SkyColors {
    val night = LocalAppTheme.current == AppTheme.NIGHT
    val cs = MaterialTheme.colorScheme
    return if (night) {
        val red = cs.primary
        SkyColors(
            sky = Color.Black, ground = Color(0xFF140303), star = red, line = red.copy(alpha = 0.45f), label = red.copy(alpha = 0.8f),
            guide = red, horizon = red.copy(alpha = 0.7f), north = red,
        )
    } else {
        SkyColors(
            sky = Color(0xFF070B16), ground = Color(0xFF15171C), star = Color(0xFFDDE3EE), line = Color(0x7097A6C4),
            label = Color(0xFFAAB4C8), guide = Color(0xFFE0B050), horizon = Color(0xFF7F8AA0), north = Color(0xFFE07060),
        )
    }
}

/**
 * The sky: "in front of you" (horizon at the bottom, facing direction in the middle) or the whole
 * dome (zenith in the centre, facing direction at the bottom). Dragging sideways turns it ([onTurn]
 * gets degrees to add to the heading).
 */
@Composable
private fun SkyCanvas(snap: SkySnapshot, heading: Double, dome: Boolean, spanish: Boolean, onTurn: (Double) -> Unit, modifier: Modifier) {
    val col = skyColors()
    val measurer = rememberTextMeasurer()
    val west = westLetter()
    val txtNorth = stringResource(Res.string.stars_north_here)
    val txtSouth = stringResource(Res.string.stars_south_here)
    val txtPole = stringResource(Res.string.stars_pole_south)
    val txtMoon = stringResource(Res.string.stars_moon)
    val txtSun = stringResource(Res.string.stars_sun)
    val turn by rememberUpdatedState(onTurn)
    Canvas(
        modifier.pointerInput(dome) {
            detectHorizontalDragGestures { change, dx ->
                change.consume()
                // front: follow the finger (degrees per pixel of the view); dome: half a turn per width
                val degPerPx = if (dome) 180.0 / size.width else FRONT_FOV / size.width
                turn(-dx * degPerPx)
            }
        },
    ) {
        val w = size.width; val h = size.height
        drawRect(col.sky)
        val labelPad = 26.dp.toPx()
        // Projection to pixels; null when off screen / below the horizon (unless [allowBelow]).
        val horizonY = h - labelPad
        val k = min(w / FRONT_FOV, (horizonY - 10.dp.toPx()) / 90.0).toFloat() // px per degree (front)
        val cx = w / 2f; val cy = h / 2f
        val radius = min(w, h) / 2f - labelPad
        fun proj(alt: Double, az: Double, allowBelow: Boolean = false): Offset? {
            if (alt < -0.5 && !allowBelow) return null
            return if (dome) {
                val (x, y) = SkyProjection.dome(alt, az, heading)
                Offset(cx + (x * radius).toFloat(), cy + (y * radius).toFloat())
            } else {
                val (x, y) = SkyProjection.front(alt, az, heading)
                val p = Offset(cx + (x * k).toFloat(), horizonY - (y * k).toFloat())
                if (p.x < -40f || p.x > w + 40f) null else p
            }
        }
        // ground and horizon
        if (dome) {
            drawRect(col.ground)
            drawCircle(col.sky, radius, Offset(cx, cy))
            drawCircle(col.horizon, radius, Offset(cx, cy), style = Stroke(1.5.dp.toPx()))
        } else {
            drawRect(col.ground, topLeft = Offset(0f, horizonY), size = androidx.compose.ui.geometry.Size(w, h - horizonY))
            drawLine(col.horizon, Offset(0f, horizonY), Offset(w, horizonY), 1.5.dp.toPx())
        }
        // altitude rings in the dome (30°, 60°), faint
        if (dome) for (a in listOf(30.0, 60.0)) {
            val r = SkyProjection.dome(a, heading, heading).second * radius
            drawCircle(col.line.copy(alpha = 0.18f), r.toFloat(), Offset(cx, cy), style = Stroke(1.dp.toPx()))
        }
        // constellation figures
        for (f in Figure.entries) for ((a, b) in StarCatalog.segments(f)) {
            val sa = snap.star(a) ?: continue
            val sb = snap.star(b) ?: continue
            if (!dome && abs(Sky.angleDiff(sa.azDeg, sb.azDeg)) > 90) continue
            val pa = proj(sa.altDeg, sa.azDeg) ?: continue
            val pb = proj(sb.altDeg, sb.azDeg) ?: continue
            drawLine(col.line, pa, pb, 1.5.dp.toPx())
        }
        // stars, brightest on top
        for (s in snap.stars.sortedByDescending { it.mag }) {
            val p = proj(s.altDeg, s.azDeg) ?: continue
            val r = (2.7 - 0.42 * s.mag).coerceIn(0.7, 4.2).dp.toPx()
            val alpha = (1.0 - (s.mag + 0.5) / 7.0).coerceIn(0.35, 1.0).toFloat()
            drawCircle(col.star.copy(alpha = alpha), r, p)
        }
        // method guides
        val labelStyle = TextStyle(fontSize = 11.sp, color = col.label)
        val guideStyle = TextStyle(fontSize = 14.sp, fontWeight = FontWeight.Bold, color = col.guide)
        val dash = PathEffect.dashPathEffect(floatArrayOf(8.dp.toPx(), 6.dp.toPx()))
        fun guideLine(a: Offset, b: Offset) = drawLine(col.guide.copy(alpha = 0.85f), a, b, 1.6.dp.toPx(), pathEffect = dash)
        fun dropToHorizon(alt: Double, az: Double, label: String) {
            val top = proj(alt, az) ?: return
            val bottom = proj(0.0, az) ?: return
            guideLine(top, bottom)
            drawLabel(measurer, label, bottom, guideStyle, above = true)
        }
        val polaris = snap.star(StarCatalog.POLARIS)
        if (snap.lat > 0 && polaris != null && polaris.altDeg > 0) {
            val pp = proj(polaris.altDeg, polaris.azDeg)
            val merak = snap.star(StarCatalog.MERAK)
            val pm = merak?.let { proj(it.altDeg, it.azDeg) }
            if (pp != null && pm != null && (dome || abs(Sky.angleDiff(merak.azDeg, polaris.azDeg)) < 90)) guideLine(pm, pp)
            if (pp != null) {
                drawCircle(col.guide, 9.dp.toPx(), pp, style = Stroke(2.dp.toPx()))
                dropToHorizon(polaris.altDeg, polaris.azDeg, txtNorth)
            }
        }
        if (snap.lat < 0) {
            val pole = snap.pole
            val pPole = proj(pole.altDeg, pole.azDeg)
            val g = snap.star(StarCatalog.GACRUX)
            val a = snap.star(StarCatalog.ACRUX)
            val pg = g?.let { proj(it.altDeg, it.azDeg) }
            val pa = a?.let { proj(it.altDeg, it.azDeg) }
            if (pPole != null) {
                if (pg != null && pa != null) guideLine(pg, pPole)
                val m = 7.dp.toPx()
                drawLine(col.guide, pPole - Offset(m, 0f), pPole + Offset(m, 0f), 2.dp.toPx())
                drawLine(col.guide, pPole - Offset(0f, m), pPole + Offset(0f, m), 2.dp.toPx())
                drawLabel(measurer, txtPole, pPole + Offset(10.dp.toPx(), 0f), labelStyle)
                dropToHorizon(pole.altDeg, pole.azDeg, txtSouth)
            }
            if (pa != null) drawCircle(col.guide, 9.dp.toPx(), pa, style = Stroke(2.dp.toPx()))
        }
        // names of the bright and method stars
        for ((hr, _) in StarCatalog.names) {
            val s = snap.star(hr) ?: continue
            val p = proj(s.altDeg, s.azDeg) ?: continue
            val name = StarCatalog.name(hr, spanish) ?: continue
            drawLabel(measurer, name, p + Offset(6.dp.toPx(), 2.dp.toPx()), labelStyle)
        }
        // Moon and Sun
        proj(snap.moon.altDeg, snap.moon.azDeg)?.let { p ->
            val r = 7.dp.toPx()
            drawCircle(col.star.copy(alpha = 0.25f), r, p)
            drawCircle(col.star, r, p, style = Stroke(1.5.dp.toPx()))
            drawMoonLit(p, r, snap.moonPhase.angle, snap.lat < 0, col.star)
            drawLabel(measurer, txtMoon, p + Offset(r + 4.dp.toPx(), -r), labelStyle)
        }
        proj(snap.sun.altDeg, snap.sun.azDeg)?.let { p ->
            val r = 8.dp.toPx()
            drawCircle(col.guide, r, p)
            for (i in 0 until 8) {
                val a = i * PI / 4
                drawLine(col.guide, p + Offset((cos(a) * r * 1.4).toFloat(), (sin(a) * r * 1.4).toFloat()), p + Offset((cos(a) * r * 2).toFloat(), (sin(a) * r * 2).toFloat()), 1.5.dp.toPx())
            }
            drawLabel(measurer, txtSun, p + Offset(r * 2 + 2.dp.toPx(), -r), labelStyle)
        }
        // cardinal points on the horizon
        for (i in 0 until 8) {
            val az = i * 45.0
            val label = Angles.cardinal(az, west)
            val isN = i == 0
            val style = TextStyle(
                fontSize = if (i % 2 == 0) 16.sp else 12.sp, fontWeight = if (i % 2 == 0) FontWeight.Bold else FontWeight.Normal,
                color = if (isN) col.north else col.horizon,
            )
            if (dome) {
                val (x, y) = SkyProjection.dome(0.0, az, heading)
                val rr = radius + labelPad / 2
                val lay = measurer.measure(label, style)
                drawText(lay, topLeft = Offset(cx + (x * rr).toFloat() - lay.size.width / 2f, cy + (y * rr).toFloat() - lay.size.height / 2f))
            } else {
                val d = Sky.angleDiff(az, heading)
                if (abs(d) > FRONT_FOV / 2 + 5) continue
                val x = cx + (d * k).toFloat()
                drawLine(col.horizon, Offset(x, horizonY), Offset(x, horizonY + 5.dp.toPx()), 1.5.dp.toPx())
                val lay = measurer.measure(label, style)
                drawText(lay, topLeft = Offset(x - lay.size.width / 2f, horizonY + 5.dp.toPx()))
            }
        }
        // "you are looking here" mark
        val m = 7.dp.toPx()
        val tip = if (dome) Offset(cx, cy + radius) else Offset(cx, horizonY)
        val mark = Path().apply { moveTo(tip.x, tip.y - 2f); lineTo(tip.x - m, tip.y - m * 1.6f); lineTo(tip.x + m, tip.y - m * 1.6f); close() }
        drawPath(mark, col.horizon)
    }
}

private fun DrawScope.drawLabel(measurer: TextMeasurer, text: String, at: Offset, style: TextStyle, above: Boolean = false) {
    val lay = measurer.measure(text, style)
    val x = (at.x - if (above) lay.size.width / 2f else 0f).coerceIn(2f, maxOf(2f, size.width - lay.size.width - 2f))
    val y = (if (above) at.y - lay.size.height - 4f else at.y - lay.size.height / 2f).coerceIn(2f, maxOf(2f, size.height - lay.size.height - 2f))
    drawText(lay, topLeft = Offset(x, y))
}

/** Lit part of the Moon (same convention as the Sun and moon tool: lit on the right while waxing in the north). */
private fun DrawScope.drawMoonLit(c: Offset, r: Float, angle: Double, south: Boolean, color: Color) {
    val k = cos(angle * PI / 180).toFloat()
    val rightLit = (angle < 180) != south
    val path = Path()
    val steps = 24
    val sign = if (rightLit) 1 else -1
    for (i in 0..steps) {
        val a = -PI / 2 + PI * i / steps
        val p = Offset(c.x + (cos(a) * r).toFloat() * sign, c.y + (sin(a) * r).toFloat())
        if (i == 0) path.moveTo(p.x, p.y) else path.lineTo(p.x, p.y)
    }
    for (i in steps downTo 0) {
        val a = -PI / 2 + PI * i / steps
        path.lineTo(c.x + (cos(a) * r).toFloat() * k * sign, c.y + (sin(a) * r).toFloat())
    }
    path.close()
    drawPath(path, color)
}
