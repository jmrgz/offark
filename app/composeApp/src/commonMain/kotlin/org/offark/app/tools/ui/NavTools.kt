package org.offark.app.tools.ui

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.stringResource
import org.offark.app.data.AppSettings
import org.offark.app.data.ContentRepository
import org.offark.app.data.EmergencyNumbers
import org.offark.app.maps.mine.CoordParse
import org.offark.app.generated.resources.*
import org.offark.app.platform.formatDateTime
import org.offark.app.platform.nowMillis
import org.offark.app.platform.formatTime
import org.offark.app.platform.shareText
import org.offark.app.tools.CompassReading
import org.offark.app.tools.Countries
import org.offark.app.tools.Device
import org.offark.app.tools.GeoFix
import org.offark.app.tools.GpsEvent
import org.offark.app.tools.KeepScreenOn
import org.offark.app.tools.LocationPermission
import org.offark.app.tools.SensorAccuracy
import org.offark.app.tools.ToolsData
import org.offark.app.tools.algo.AngleSmoother
import org.offark.app.tools.algo.Angles
import org.offark.app.tools.algo.Coords
import org.offark.app.tools.algo.MagneticField
import org.offark.app.tools.algo.Wmm2025
import org.offark.app.tools.rememberLocationPermissionRequest
import org.offark.app.ui.LocalBrand
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

// ---------------------------------------------------------------------------
// Where are we (for the declination)?
// ---------------------------------------------------------------------------
internal data class Place(val lat: Double, val lon: Double, val fromGps: Boolean, val label: String?, val timeMillis: Long)

/** The newer of the last GPS fix and the place chosen by hand. */
internal fun declinationPlace(): Place? {
    val fix = ToolsData.lastFix
    val manual = ToolsData.manualPlace
    val a = fix?.let { Place(it.lat, it.lon, true, null, it.timeMillis) }
    val b = manual?.let { Place(it.lat, it.lon, false, it.label, it.timeMillis) }
    return listOfNotNull(a, b).maxByOrNull { it.timeMillis }
}

internal fun fieldAt(lat: Double, lon: Double): MagneticField =
    Wmm2025.field(lat, lon, 0.0, Angles.decimalYear(nowMillis()))

@Composable
internal fun westLetter() = stringResource(Res.string.compass_west_letter)

/** "1.2° E" / "3.4° W" */
@Composable
private fun declText(d: Double): String =
    localNum(Coords.fixed(abs(d), 1)) + "° " + if (d >= 0) "E" else westLetter()

/** Spanish writes decimals with a comma (coordinates keep the point, as GPS units do). */
internal fun localNum(s: String) = org.offark.app.data.localDecimal(s, AppSettings.effectiveLanguage)

@Composable
internal fun headingText(deg: Double): String {
    val r = deg.roundToInt() % 360
    return "$r° " + Angles.cardinal(r.toDouble(), westLetter())
}

/** Smoothed magnetic heading while in composition (null when there is no compass). */
@Composable
internal fun rememberHeading(): Pair<Double?, CompassReading?> {
    var reading by remember { mutableStateOf<CompassReading?>(null) }
    var heading by remember { mutableStateOf<Double?>(null) }
    val has = remember { Device.hasCompass() }
    if (has) LaunchedEffect(Unit) {
        val smoother = AngleSmoother(0.15)
        Device.compass().collect { r -> reading = r; heading = smoother.update(r.magneticAzimuth) }
    }
    return heading to reading
}

// ---------------------------------------------------------------------------
// Compass
// ---------------------------------------------------------------------------
@Composable
fun CompassTool(onOpenGps: () -> Unit) {
    val place = declinationPlace()
    val year = Angles.decimalYear(nowMillis())
    val field = remember(place) { place?.let { fieldAt(it.lat, it.lon) } }
    val decl = field?.declination
    val useTrue = ToolsData.trueNorth && decl != null
    val (heading, reading) = rememberHeading()
    var showPlace by remember { mutableStateOf(false) }
    val hasCompass = remember { Device.hasCompass() }
    val lang = AppSettings.effectiveLanguage
    if (hasCompass) KeepScreenOn()

    ToolColumn {
        when {
            !Device.isAndroid -> OnlyAndroidCard(stringResource(Res.string.compass_web))
            !hasCompass -> NoteCard(stringResource(Res.string.compass_none), warning = true)
            else -> {
                val shown = heading?.let { if (useTrue) Angles.normalize(it + decl!!) else it }
                // Marked point, as a bearing in the same reference as the dial.
                val here = ToolsData.lastFix
                val mark = ToolsData.marked
                val markBearing = if (here != null && mark != null) {
                    val tb = Coords.bearing(here.lat, here.lon, mark.lat, mark.lon)
                    if (useTrue) tb else Angles.normalize(tb - (decl ?: 0.0))
                } else null
                CompassDial(shown, markBearing, Modifier.align(Alignment.CenterHorizontally))
                Text(
                    shown?.let { headingText(it) } ?: "—", fontSize = 48.sp, fontWeight = FontWeight.Bold,
                    modifier = Modifier.align(Alignment.CenterHorizontally),
                )
                Text(
                    stringResource(if (useTrue) Res.string.compass_true else Res.string.compass_magnetic),
                    style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.align(Alignment.CenterHorizontally),
                )
                val acc = reading?.accuracy
                if (acc == SensorAccuracy.UNRELIABLE || acc == SensorAccuracy.LOW) CalibrationCard()
                val ut = reading?.fieldMicroTesla
                if (ut != null) {
                    val expected = field?.total?.div(1000)
                    val off = if (expected != null) abs(ut - expected) / expected > 0.35 else ut < 20 || ut > 70
                    if (off) NoteCard(
                        stringResource(Res.string.compass_metal, ut.roundToInt(), expected?.roundToInt()?.toString() ?: "25–65"),
                        warning = true, title = stringResource(Res.string.compass_metal_title),
                    )
                }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(selected = !useTrue, onClick = { ToolsData.updateTrueNorth(false) }, label = { Text(stringResource(Res.string.compass_magnetic)) })
            FilterChip(selected = useTrue, enabled = decl != null, onClick = { ToolsData.updateTrueNorth(true) }, label = { Text(stringResource(Res.string.compass_true)) })
        }
        NorthHelp(decl, hasMark = Device.isAndroid && hasCompass && ToolsData.lastFix != null && ToolsData.marked != null)
        // Declination
        Card(
            shape = RoundedCornerShape(16.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
            modifier = Modifier.fillMaxWidth().border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(16.dp)),
        ) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(stringResource(Res.string.decl_title), style = MaterialTheme.typography.titleMedium)
                if (place != null && decl != null) {
                    Text(declText(decl), fontSize = 32.sp, fontWeight = FontWeight.Bold)
                    Text(
                        if (place.fromGps) stringResource(Res.string.decl_from_gps, Coords.toDecimal(place.lat, place.lon, 3), formatDateTime(place.timeMillis, lang))
                        else stringResource(Res.string.decl_from_place, place.label ?: Coords.toDecimal(place.lat, place.lon, 3)),
                        style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text(stringResource(Res.string.decl_how), style = MaterialTheme.typography.bodySmall)
                } else {
                    Text(stringResource(Res.string.decl_need_place), style = MaterialTheme.typography.bodyMedium)
                }
                OutlinedButton(onClick = { showPlace = true }, modifier = Modifier.heightIn(min = 48.dp)) {
                    Icon(painterResource(Res.drawable.ic_pin), null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(stringResource(if (place == null) Res.string.decl_set_place else Res.string.decl_change_place))
                }
            }
        }
        if (field?.blackout == true) NoteCard(stringResource(Res.string.decl_blackout), warning = true)
        else if (field?.caution == true) NoteCard(stringResource(Res.string.decl_caution), warning = true)
        if (!Wmm2025.isValid(year)) NoteCard(stringResource(Res.string.decl_expired), warning = true)
        NoteCard(stringResource(Res.string.compass_howto))
        Text(stringResource(Res.string.decl_model), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
    if (showPlace) PlaceDialog(onOpenGps = { showPlace = false; onOpenGps() }, onDismiss = { showPlace = false })
}

/** "Which north?" in plain words, with the difference (declination) for this place. */
@Composable
private fun NorthHelp(decl: Double?, hasMark: Boolean) {
    HelpExpander(stringResource(Res.string.ux_north_q)) {
        HelpText(stringResource(Res.string.ux_north_mag))
        HelpText(stringResource(Res.string.ux_north_true))
        if (decl != null) HelpText(
            stringResource(
                Res.string.ux_north_diff, localNum(Coords.fixed(abs(decl), 1)) + "°",
                stringResource(if (decl >= 0) Res.string.ux_east else Res.string.ux_west),
            ),
        ) else HelpText(stringResource(Res.string.ux_north_diff_unknown))
        HelpText(stringResource(Res.string.ux_north_advice), strong = true)
        if (hasMark) HelpText(stringResource(Res.string.ux_compass_mark_dot))
    }
}

/** Compass card rotating so that N points north; fixed index at the top; optional target marker. */
@Composable
fun CompassDial(heading: Double?, markerBearing: Double?, modifier: Modifier = Modifier) {
    val measurer = rememberTextMeasurer()
    val fg = MaterialTheme.colorScheme.onSurface
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    val ring = MaterialTheme.colorScheme.outline
    val north = LocalBrand.current.emergency.let { if (it.red < 0.5f) MaterialTheme.colorScheme.primary else it }
    val accent = LocalBrand.current.accent
    val bg = MaterialTheme.colorScheme.surfaceContainer
    val labels = listOf("N", "E", "S", westLetter())
    Canvas(modifier.size(280.dp)) {
        val c = center
        val r = size.minDimension / 2 - 8.dp.toPx()
        drawCircle(bg, r, c)
        drawCircle(ring, r, c, style = Stroke(2.dp.toPx()))
        rotate(-(heading ?: 0.0).toFloat(), c) {
            for (d in 0 until 360 step 5) {
                val long = d % 30 == 0
                val len = if (long) 18.dp.toPx() else if (d % 10 == 0) 11.dp.toPx() else 6.dp.toPx()
                val a = (d - 90) * PI / 180
                val p1 = Offset(c.x + (r * cos(a)).toFloat(), c.y + (r * sin(a)).toFloat())
                val p2 = Offset(c.x + ((r - len) * cos(a)).toFloat(), c.y + ((r - len) * sin(a)).toFloat())
                drawLine(if (d == 0) north else if (long) fg else muted, p1, p2, strokeWidth = (if (long) 3.dp else 1.5.dp).toPx())
            }
            for (i in 0 until 4) {
                val a = (i * 90 - 90) * PI / 180
                val style = TextStyle(fontSize = 26.sp, fontWeight = FontWeight.Bold, color = if (i == 0) north else fg)
                val layout = measurer.measure(labels[i], style)
                val rr = r - 42.dp.toPx()
                val pos = Offset(c.x + (rr * cos(a)).toFloat() - layout.size.width / 2f, c.y + (rr * sin(a)).toFloat() - layout.size.height / 2f)
                drawText(layout, topLeft = pos)
            }
            for (d in listOf(30, 60, 120, 150, 210, 240, 300, 330)) {
                val a = (d - 90) * PI / 180
                val layout = measurer.measure("$d", TextStyle(fontSize = 13.sp, color = muted))
                val rr = r - 32.dp.toPx()
                drawText(layout, topLeft = Offset(c.x + (rr * cos(a)).toFloat() - layout.size.width / 2f, c.y + (rr * sin(a)).toFloat() - layout.size.height / 2f))
            }
            // North needle half (red) and south half
            val nPath = Path().apply {
                moveTo(c.x, c.y - r * 0.55f); lineTo(c.x - 10.dp.toPx(), c.y); lineTo(c.x + 10.dp.toPx(), c.y); close()
            }
            val sPath = Path().apply {
                moveTo(c.x, c.y + r * 0.55f); lineTo(c.x - 10.dp.toPx(), c.y); lineTo(c.x + 10.dp.toPx(), c.y); close()
            }
            drawPath(nPath, north)
            drawPath(sPath, muted.copy(alpha = 0.5f))
            if (markerBearing != null) {
                val a = (markerBearing - 90) * PI / 180
                val rr = r - 6.dp.toPx()
                drawCircle(accent, 9.dp.toPx(), Offset(c.x + (rr * cos(a)).toFloat(), c.y + (rr * sin(a)).toFloat()))
            }
        }
        drawCircle(fg, 5.dp.toPx(), c)
        // Fixed index (lubber line) at the top
        val idx = Path().apply {
            moveTo(c.x, c.y - r + 2.dp.toPx()); lineTo(c.x - 9.dp.toPx(), c.y - r - 8.dp.toPx() + 2.dp.toPx())
            lineTo(c.x + 9.dp.toPx(), c.y - r - 8.dp.toPx() + 2.dp.toPx()); close()
        }
        drawPath(idx, fg)
    }
}

@Composable
private fun CalibrationCard() {
    val t = rememberInfiniteTransition()
    val phase by t.animateFloat(0f, 1f, infiniteRepeatable(tween(2400, easing = LinearEasing), RepeatMode.Restart))
    val color = MaterialTheme.colorScheme.onTertiaryContainer
    NoteCard(stringResource(Res.string.compass_calibrate), warning = true, title = stringResource(Res.string.compass_calibrate_title)) {
        Canvas(Modifier.size(width = 160.dp, height = 70.dp).padding(top = 6.dp)) {
            val w = size.width / 2 - 8.dp.toPx()
            val h = size.height / 2 - 4.dp.toPx()
            fun pt(u: Double): Offset { // lemniscate of Gerono: a figure 8
                return Offset(center.x + (w * sin(u)).toFloat(), center.y + (h * sin(u) * cos(u) * 2).toFloat())
            }
            val path = Path()
            for (i in 0..64) { val p = pt(i / 64.0 * 2 * PI); if (i == 0) path.moveTo(p.x, p.y) else path.lineTo(p.x, p.y) }
            drawPath(path, color.copy(alpha = 0.5f), style = Stroke(2.dp.toPx()))
            drawCircle(color, 7.dp.toPx(), pt(phase * 2 * PI))
        }
    }
}

/** Choose the place for the declination: GPS, typed coordinates or a country. */
@Composable
internal fun PlaceDialog(onOpenGps: () -> Unit, onDismiss: () -> Unit) {
    val lang = AppSettings.effectiveLanguage
    var coords by remember { mutableStateOf("") }
    var q by remember { mutableStateOf("") }
    val parsed = CoordParse.parse(coords)
    val countries = EmergencyNumbers.data?.countries.orEmpty().filter { it.iso2 in Countries.CENTROIDS }.sortedBy { it.name(lang) }
    val norm = { s: String -> ContentRepository.normalize(s) }
    val shown = countries.filter { q.isBlank() || norm(it.name(lang)).contains(norm(q)) }
    val typedLabel = stringResource(Res.string.place_typed)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(Res.string.place_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (Device.isAndroid && Device.hasGps()) {
                    OutlinedButton(onClick = onOpenGps, modifier = Modifier.fillMaxWidth()) {
                        Icon(painterResource(Res.drawable.tool_gps), null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(stringResource(Res.string.place_use_gps))
                    }
                }
                OutlinedTextField(
                    value = coords, onValueChange = { coords = it.take(40) }, singleLine = true,
                    label = { Text(stringResource(Res.string.place_coords)) },
                    placeholder = { Text("40.4168, -3.7038") },
                    isError = coords.isNotBlank() && parsed == null,
                    modifier = Modifier.fillMaxWidth(),
                )
                Button(
                    enabled = parsed != null,
                    onClick = { parsed?.let { ToolsData.setManualPlace(it.first, it.second, typedLabel + " " + Coords.toDecimal(it.first, it.second, 3)) }; onDismiss() },
                ) { Text(stringResource(Res.string.place_use_coords)) }
                HorizontalDivider()
                Text(stringResource(Res.string.place_country), style = MaterialTheme.typography.titleSmall)
                OutlinedTextField(
                    value = q, onValueChange = { q = it }, singleLine = true,
                    placeholder = { Text(stringResource(Res.string.country_search)) }, modifier = Modifier.fillMaxWidth(),
                )
                LazyColumn(Modifier.heightIn(max = 240.dp)) {
                    items(shown, key = { it.iso2 }) { c ->
                        val large = c.iso2 in Countries.LARGE
                        Column(
                            Modifier.fillMaxWidth().heightIn(min = 44.dp).clip(RoundedCornerShape(8.dp)).clickable {
                                val (la, lo) = Countries.CENTROIDS.getValue(c.iso2)
                                ToolsData.setManualPlace(la, lo, c.name(lang))
                                onDismiss()
                            }.padding(horizontal = 8.dp, vertical = 6.dp),
                        ) {
                            Text(c.name(lang), style = MaterialTheme.typography.bodyLarge)
                            if (large) Text(stringResource(Res.string.place_large), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.tertiary)
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(Res.string.cancel)) } },
    )
}

// ---------------------------------------------------------------------------
// GPS
// ---------------------------------------------------------------------------
@Composable
fun GpsTool() {
    val lang = AppSettings.effectiveLanguage
    var perm by remember { mutableStateOf(Device.locationPermission()) }
    val request = rememberLocationPermissionRequest { perm = it }
    var live by remember { mutableStateOf<GeoFix?>(null) }
    var sats by remember { mutableStateOf<Pair<Int, Int>?>(null) }
    var enabled by remember { mutableStateOf(Device.gpsEnabled()) }
    val searchingSince = remember { nowMillis() }
    val now = rememberNow()
    val android = Device.isAndroid
    if (android) KeepScreenOn()

    if (android && perm != LocationPermission.NONE) LaunchedEffect(perm) {
        var lastSave = 0L
        Device.gps().collect { e ->
            when (e) {
                is GpsEvent.Fix -> {
                    live = e.fix
                    if (nowMillis() - lastSave > 10_000) { ToolsData.saveFix(e.fix); lastSave = nowMillis() }
                }
                is GpsEvent.Satellites -> sats = e.used to e.visible
                is GpsEvent.ProviderEnabled -> enabled = e.enabled
            }
        }
    }
    if (android && !enabled) LaunchedEffect(Unit) { while (true) { delay(2000); enabled = Device.gpsEnabled() } }
    val (magHeading, _) = rememberHeading()

    ToolColumn {
        when {
            !android -> OnlyAndroidCard(stringResource(Res.string.gps_web))
            !Device.hasGps() -> NoteCard(stringResource(Res.string.gps_none), warning = true)
            perm == LocationPermission.NONE -> {
                NoteCard(stringResource(Res.string.gps_perm_why), title = stringResource(Res.string.gps_perm_title), icon = Res.drawable.tool_gps)
                BigButton(stringResource(Res.string.gps_perm_button), onClick = request, icon = Res.drawable.ic_pin, modifier = Modifier.fillMaxWidth())
            }
            else -> {
                if (perm == LocationPermission.COARSE) NoteCard(stringResource(Res.string.gps_coarse), warning = true)
                if (!enabled) {
                    NoteCard(stringResource(Res.string.gps_disabled), warning = true)
                    OutlinedButton(onClick = { Device.openLocationSettings() }) { Text(stringResource(Res.string.gps_open_settings)) }
                }
                val f = live
                val satText = sats?.let { stringResource(Res.string.gps_sats, it.first, it.second) }
                if (f == null) {
                    NoteCard(
                        stringResource(Res.string.gps_searching_hint), title = stringResource(Res.string.gps_searching, clock(now - searchingSince)),
                        icon = Res.drawable.tool_gps,
                    ) { satText?.let { Text(it, style = MaterialTheme.typography.titleSmall) } }
                } else {
                    Text(
                        listOfNotNull(
                            f.accuracyM?.let { "±${it.roundToInt()} m" },
                            satText,
                            stringResource(Res.string.gps_age, clock((now - (f.clockOffsetMs ?: 0L) - f.timeMillis).coerceAtLeast(0L))),
                        ).joinToString("  ·  "),
                        style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary,
                    )
                    f.clockOffsetMs?.let { off ->
                        val real = formatTime(now - off, lang)
                        when {
                            kotlin.math.abs(off) < 30_000L -> Text(stringResource(Res.string.gps_clock_ok), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            off > 0 -> NoteCard(stringResource(Res.string.gps_clock_ahead, offsetText(off), real), warning = true)
                            else -> NoteCard(stringResource(Res.string.gps_clock_behind, offsetText(-off), real), warning = true)
                        }
                    }
                }
            }
        }
        val shown = live ?: ToolsData.lastFix
        if (shown != null) {
            if (live == null) Text(
                stringResource(Res.string.gps_last_known, formatDateTime(shown.timeMillis, lang)),
                style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.tertiary,
            )
            CoordinatesCard(shown.lat, shown.lon, shown.accuracyM, shown.altitudeM, shown.timeMillis)
        }
        if (shown != null || !android) FormatsHelp()
        MarkedPointCard(shown, magHeading)
        HelpExpander(stringResource(Res.string.ux_conv_advanced), startOpen = !android) { ConverterBody() }
    }
}

@Composable
private fun FormatRow(label: String, value: String, big: Boolean = false) {
    Column {
        Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, fontSize = if (big) 24.sp else 19.sp, fontWeight = if (big) FontWeight.Bold else FontWeight.Normal, fontFamily = FontFamily.Monospace)
    }
}

/** Text to share: "Estoy en 40.41680, -3.70380 (30T 440290 4474257) ±8 m · 17/11/26 14:32" + geo: URI. */
@Composable
private fun shareTextFor(lat: Double, lon: Double, acc: Double?, time: Long?): String {
    val lang = AppSettings.effectiveLanguage
    val utm = Coords.toUtm(lat, lon)?.format()
    val parts = buildString {
        append(stringResource(Res.string.gps_share_prefix)).append(' ').append(Coords.toDecimal(lat, lon))
        if (utm != null) append(" (").append(utm).append(')')
        if (acc != null) append(" ±").append(acc.roundToInt()).append(" m")
        if (time != null) append(" · ").append(formatDateTime(time, lang))
        append("\ngeo:").append(Coords.fixed(lat, 6)).append(',').append(Coords.fixed(lon, 6))
    }
    return parts
}

@Composable
private fun CoordinatesCard(lat: Double, lon: Double, acc: Double?, alt: Double?, time: Long?) {
    val clipboard = LocalClipboardManager.current
    val text = shareTextFor(lat, lon, acc, time)
    var copied by remember { mutableStateOf(false) }
    val title = stringResource(Res.string.tool_gps)
    Card(
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
        modifier = Modifier.fillMaxWidth().border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(16.dp)),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            FormatRow(stringResource(Res.string.fmt_decimal), Coords.toDecimal(lat, lon), big = true)
            FormatRow(stringResource(Res.string.fmt_dms), Coords.toDms(lat, true) + "  " + Coords.toDms(lon, false))
            FormatRow(stringResource(Res.string.fmt_dm), Coords.toDm(lat, true) + "  " + Coords.toDm(lon, false))
            FormatRow("UTM (WGS84)", Coords.toUtm(lat, lon)?.format() ?: stringResource(Res.string.fmt_utm_polar))
            if (alt != null) FormatRow(stringResource(Res.string.fmt_altitude), "${alt.roundToInt()} m")
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = { clipboard.setText(AnnotatedString(text)); copied = true }) {
                    Icon(painterResource(Res.drawable.ic_copy), null, modifier = Modifier.size(18.dp))
                    Text("  " + stringResource(Res.string.gps_copy))
                }
                OutlinedButton(onClick = { copied = shareText(title, text) }) {
                    Icon(painterResource(Res.drawable.ic_share), null, modifier = Modifier.size(18.dp))
                    Text("  " + stringResource(Res.string.gps_share))
                }
            }
            if (copied) Text(stringResource(Res.string.form_copied), color = MaterialTheme.colorScheme.primary)
        }
    }
    LaunchedEffect(copied) { if (copied) { delay(2500); copied = false } }
}

@Composable
private fun MarkedPointCard(here: GeoFix?, magHeading: Double?) {
    val lang = AppSettings.effectiveLanguage
    val mark = ToolsData.marked
    Card(
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(painterResource(Res.drawable.ic_flag), null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(24.dp))
                Spacer(Modifier.width(8.dp))
                Text(stringResource(Res.string.mark_title), style = MaterialTheme.typography.titleMedium)
            }
            if (mark == null) {
                Text(stringResource(Res.string.mark_explain), style = MaterialTheme.typography.bodyMedium)
                Button(enabled = here != null, onClick = { here?.let { ToolsData.mark(it.lat, it.lon) } }, modifier = Modifier.heightIn(min = 48.dp)) {
                    Text(stringResource(Res.string.mark_here))
                }
            } else {
                Text(
                    stringResource(Res.string.mark_saved, formatDateTime(mark.timeMillis, lang)) + "\n" + Coords.toDecimal(mark.lat, mark.lon),
                    style = MaterialTheme.typography.bodyMedium,
                )
                if (here != null) {
                    val dist = Coords.distance(here.lat, here.lon, mark.lat, mark.lon)
                    val bearing = Coords.bearing(here.lat, here.lon, mark.lat, mark.lon)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        val decl = fieldAt(here.lat, here.lon).declination
                        val trueHeading = magHeading?.let { Angles.normalize(it + decl) }
                        if (trueHeading != null) {
                            DirectionArrow(Angles.normalize(bearing - trueHeading))
                            Spacer(Modifier.width(14.dp))
                        }
                        Column {
                            Text(localNum(Coords.formatDistance(dist)), fontSize = 34.sp, fontWeight = FontWeight.Bold)
                            Text(stringResource(Res.string.mark_bearing, headingText(bearing)), style = MaterialTheme.typography.titleSmall)
                            if (trueHeading == null) Text(stringResource(Res.string.mark_no_compass), style = MaterialTheme.typography.bodySmall)
                        }
                    }
                    if (magHeading != null) Text(
                        stringResource(Res.string.ux_arrow_legend, localNum(Coords.formatDistance(dist))),
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    if (here.accuracyM != null && dist < here.accuracyM * 2) Text(stringResource(Res.string.mark_near), style = MaterialTheme.typography.bodyMedium)
                } else {
                    Text(stringResource(Res.string.mark_need_fix), style = MaterialTheme.typography.bodyMedium)
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(enabled = here != null, onClick = { here?.let { ToolsData.mark(it.lat, it.lon) } }) { Text(stringResource(Res.string.mark_again)) }
                    TextButton(onClick = { ToolsData.clearMark() }) { Text(stringResource(Res.string.delete)) }
                }
            }
        }
    }
}

/** "What are these numbers?": the four formats in plain words and when to use each. */
@Composable
private fun FormatsHelp() {
    HelpExpander(stringResource(Res.string.ux_gps_what_q)) {
        HelpText(stringResource(Res.string.ux_gps_what))
        HelpText(stringResource(Res.string.ux_fmt_decimal))
        HelpText(stringResource(Res.string.ux_fmt_dms))
        HelpText(stringResource(Res.string.ux_fmt_dm))
        HelpText(stringResource(Res.string.ux_fmt_utm))
        HelpText(stringResource(Res.string.ux_gps_which), strong = true)
    }
}

/** Arrow pointing [relDeg] clockwise from the top of the phone. */
@Composable
private fun DirectionArrow(relDeg: Double) {
    val color = LocalBrand.current.accent
    val outline = MaterialTheme.colorScheme.onSurface
    Canvas(Modifier.size(96.dp)) {
        rotate(relDeg.toFloat()) {
            val w = size.width; val h = size.height
            val p = Path().apply {
                moveTo(w / 2, h * 0.06f); lineTo(w * 0.86f, h * 0.9f); lineTo(w / 2, h * 0.7f); lineTo(w * 0.14f, h * 0.9f); close()
            }
            drawPath(p, color)
            drawPath(p, outline, style = Stroke(2.dp.toPx()))
        }
    }
}

/**
 * Typed coordinates (any format: decimal, DMS, DM, UTM; see CoordParse) -> all formats + declination.
 * Works in the browser too. Lives under "Avanzado" in the GPS screen.
 */
@Composable
private fun ConverterBody() {
    var input by remember { mutableStateOf("") }
    val p = CoordParse.parse(input)
    val typedLabel = stringResource(Res.string.place_typed)
    HelpText(stringResource(Res.string.ux_conv_purpose))
    OutlinedTextField(
        value = input, onValueChange = { input = it.take(60) }, singleLine = true,
        label = { Text(stringResource(Res.string.place_coords)) }, placeholder = { Text("40.4168, -3.7038  ·  30T 440291 4474254") },
        isError = input.isNotBlank() && p == null, modifier = Modifier.fillMaxWidth(),
    )
    if (p != null) {
        val (lat, lon) = p
        FormatRow(stringResource(Res.string.fmt_decimal), Coords.toDecimal(lat, lon))
        FormatRow(stringResource(Res.string.fmt_dms), Coords.toDms(lat, true) + "  " + Coords.toDms(lon, false))
        FormatRow(stringResource(Res.string.fmt_dm), Coords.toDm(lat, true) + "  " + Coords.toDm(lon, false))
        FormatRow("UTM (WGS84)", Coords.toUtm(lat, lon)?.format() ?: stringResource(Res.string.fmt_utm_polar))
        val field = fieldAt(lat, lon)
        FormatRow(stringResource(Res.string.decl_title), declText(field.declination))
        if (field.blackout) Text(stringResource(Res.string.decl_blackout), style = MaterialTheme.typography.bodySmall)
        OutlinedButton(onClick = { ToolsData.setManualPlace(lat, lon, typedLabel + " " + Coords.toDecimal(lat, lon, 3)) }) {
            Text(stringResource(Res.string.conv_use_for_compass))
        }
        if (ToolsData.manualPlace?.let { it.lat == lat && it.lon == lon } == true) {
            Text(stringResource(Res.string.conv_used), color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.bodySmall)
        }
    }
}

/** "45 s" under a minute, else like [ago]. */
private fun offsetText(ms: Long): String = if (ms < 60_000L) "${ms / 1000} s" else ago(ms)
