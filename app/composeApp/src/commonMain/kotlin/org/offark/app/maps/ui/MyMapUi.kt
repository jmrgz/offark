package org.offark.app.maps.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.filterIsInstance
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import org.jetbrains.compose.resources.StringResource
import org.offark.app.ui.getString
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.stringResource
import org.offark.app.data.AppSettings
import org.offark.app.generated.resources.*
import org.offark.app.maps.mine.CoordParse
import org.offark.app.maps.mine.Gpx
import org.offark.app.maps.mine.GpxData
import org.offark.app.maps.mine.GpxException
import org.offark.app.maps.mine.GpxTrack
import org.offark.app.maps.mine.Leg
import org.offark.app.maps.mine.MyMap
import org.offark.app.maps.mine.MyPoint
import org.offark.app.maps.mine.NavTarget
import org.offark.app.maps.mine.PointShare
import org.offark.app.maps.mine.PointType
import org.offark.app.maps.mine.RouteMeta
import org.offark.app.maps.mine.Stock
import org.offark.app.maps.mine.TrackRecorder
import org.offark.app.maps.mine.rememberGpxPicker
import org.offark.app.maps.mine.rememberGpxSaver
import org.offark.app.platform.SecurePlanStore
import org.offark.app.platform.formatDateTime
import org.offark.app.platform.nowMillis
import org.offark.app.platform.shareText
import org.offark.app.tools.Device
import org.offark.app.tools.GeoFix
import org.offark.app.tools.GpsEvent
import org.offark.app.tools.LocationPermission
import org.offark.app.tools.ToolsData
import org.offark.app.tools.algo.Coords
import org.offark.app.tools.rememberLocationPermissionRequest
import org.offark.app.tools.ui.NoteCard
import org.offark.app.tools.ui.ToolColumn
import org.offark.app.ui.AppTheme
import org.offark.app.ui.LocalAppTheme

// ---------------------------------------------------------------------------
// Labels, badges
// ---------------------------------------------------------------------------
internal fun typeRes(t: PointType): StringResource = when (t) {
    PointType.HOME -> Res.string.my_type_home
    PointType.MEET -> Res.string.my_type_meet
    PointType.WATER -> Res.string.my_type_water
    PointType.FOOD -> Res.string.my_type_food
    PointType.FUEL -> Res.string.my_type_fuel
    PointType.MEDS -> Res.string.my_type_meds
    PointType.POWER -> Res.string.my_type_power
    PointType.CACHE -> Res.string.my_type_cache
    PointType.DANGER -> Res.string.my_type_danger
    PointType.OTHER -> Res.string.my_type_other
}

internal fun stockRes(s: Stock): StringResource = when (s) {
    Stock.AVAILABLE -> Res.string.my_stock_yes
    Stock.EMPTY -> Res.string.my_stock_empty
    Stock.UNKNOWN -> Res.string.my_stock_unknown
}

/** Noche roja: anything colourful (emoji, type colours) is redrawn in shades of red by luminance. */
private val NightRed = ColorFilter.colorMatrix(
    ColorMatrix(floatArrayOf(0.35f, 0.65f, 0.15f, 0f, 10f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 1f, 0f))
)

@Composable
internal fun Modifier.nightRed(): Modifier {
    if (LocalAppTheme.current != AppTheme.NIGHT) return this
    return drawWithContent {
        drawIntoCanvas { c ->
            c.saveLayer(Rect(0f, 0f, size.width, size.height), Paint().apply { colorFilter = NightRed })
            drawContent()
            c.restore()
        }
    }
}

private fun hex(c: String): Color = Color(("FF" + c.removePrefix("#")).toLong(16))

@Composable
internal fun TypeBadge(t: PointType, size: Dp = 36.dp, faded: Boolean = false) {
    Box(
        Modifier.size(size).nightRed().clip(CircleShape).background(hex(t.color).copy(alpha = if (faded) 0.45f else 1f)).padding(3.dp)
            .clip(CircleShape).background(Color.White.copy(alpha = 0.92f)),
        contentAlignment = Alignment.Center,
    ) { Text(t.emoji, fontSize = (size.value * 0.45f).sp) }
}

private fun localNum(s: String) = org.offark.app.data.localDecimal(s, AppSettings.effectiveLanguage)

@Composable
internal fun legText(leg: Leg): String =
    if (leg.distanceM < 10) stringResource(Res.string.my_here_now) else localNum(leg.format(stringResource(Res.string.compass_west_letter)))

/** Where am I for distances outside the map (no GPS here: the last fix the map or the GPS tool saw). */
internal fun lastPosition(): GeoFix? = ToolsData.lastFix ?: Device.lastKnownFix()

/** One GPS fix while a form is open (≤ [timeoutMs]); the best seen if none is accurate (≤ 25 m). */
internal suspend fun oneFix(timeoutMs: Long = 60_000): GeoFix? {
    var best: GeoFix? = null
    withTimeoutOrNull(timeoutMs) {
        Device.gps().filterIsInstance<GpsEvent.Fix>().first { e ->
            if ((e.fix.accuracyM ?: 99.0) < (best?.accuracyM ?: Double.MAX_VALUE)) best = e.fix
            (e.fix.accuracyM ?: 99.0) <= 25.0
        }
    }
    return best
}

// ---------------------------------------------------------------------------
// Card of one of my points on the map
// ---------------------------------------------------------------------------
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun MyPointCard(p: MyPoint, here: GeoFix?, modifier: Modifier, onClose: () -> Unit, onNavigate: () -> Unit, onMove: () -> Unit, onDirections: (() -> Unit)? = null) {
    val lang = AppSettings.effectiveLanguage
    val fromPlan = p.id.startsWith("plan:")
    var askDelete by remember { mutableStateOf(false) }
    var sharing by remember { mutableStateOf(false) }
    val typeLabel = stringResource(typeRes(p.kind))
    val stockLine = if (p.kind.provision) stringResource(Res.string.my_stock_line, stringResource(stockRes(p.stockStatus))) else null
    val confirmedLine = if (p.confirmed > 0) stringResource(Res.string.my_confirmed_on, formatDateTime(p.confirmed, lang)) else null
    Card(
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
        modifier = modifier.fillMaxWidth().widthIn(max = 520.dp).border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(16.dp)),
    ) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                TypeBadge(p.kind, faded = p.kind.provision && p.stockStatus == Stock.EMPTY)
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    Text(p.name, style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Text(
                        typeLabel + (if (fromPlan) "  ·  " + stringResource(Res.string.my_from_plan) else "") +
                            if (p.received) "  ·  " + stringResource(Res.string.my_received_from, p.from) else "",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Icon(
                    painterResource(Res.drawable.ic_close), stringResource(Res.string.usb_close),
                    modifier = Modifier.size(32.dp).clip(CircleShape).clickable(onClick = onClose).padding(4.dp),
                )
            }
            if (stockLine != null) Text(
                stockLine, style = MaterialTheme.typography.labelLarge,
                color = if (p.stockStatus == Stock.EMPTY) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
            )
            if (confirmedLine != null) Text(confirmedLine, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (p.note.isNotBlank()) Text(p.note, style = MaterialTheme.typography.bodyMedium, maxLines = 4, overflow = TextOverflow.Ellipsis)
            Text(Coords.toDecimal(p.lat, p.lon), style = MaterialTheme.typography.bodyMedium, fontFamily = FontFamily.Monospace)
            here?.let { h ->
                Text(
                    stringResource(Res.string.my_from_here, legText(Leg.between(h.lat, h.lon, p.lat, p.lon))),
                    style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary,
                )
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = onNavigate) {
                    Icon(painterResource(Res.drawable.ic_navigation), null, modifier = Modifier.size(18.dp)); Text("  " + stringResource(Res.string.my_navigate))
                }
                onDirections?.let { go ->
                    OutlinedButton(onClick = go) {
                        Icon(painterResource(Res.drawable.ic_route), null, modifier = Modifier.size(18.dp)); Text("  " + stringResource(Res.string.dir_button))
                    }
                }
                OutlinedButton(onClick = { sharing = true }) {
                    Icon(painterResource(Res.drawable.ic_share), null, modifier = Modifier.size(18.dp)); Text("  " + stringResource(Res.string.gps_share))
                }
                if (!fromPlan) {
                    OutlinedButton(onClick = { MapNav.open("tool:mapa?v=punto&id=${p.id}") }) {
                        Icon(painterResource(Res.drawable.ic_pencil), null, modifier = Modifier.size(18.dp)); Text("  " + stringResource(Res.string.my_edit))
                    }
                    TextButton(onClick = onMove) {
                        Icon(painterResource(Res.drawable.ic_pin), null, modifier = Modifier.size(18.dp)); Text("  " + stringResource(Res.string.my_move))
                    }
                    TextButton(onClick = { askDelete = true }) {
                        Icon(painterResource(Res.drawable.ic_trash), null, modifier = Modifier.size(18.dp)); Text("  " + stringResource(Res.string.delete))
                    }
                }
            }
        }
    }
    if (askDelete) DeletePointDialog(p, onDone = { deleted -> askDelete = false; if (deleted) onClose() })
    var showQr by remember { mutableStateOf(false) }
    if (showQr) PointQrDialog(p) { showQr = false }
    if (sharing) SharePointDialog(
        onDismiss = { sharing = false },
        onQr = { sharing = false; showQr = true },
        onText = { sharing = false; shareText(p.name, PointShare.text(p, typeLabel, stockLine, confirmedLine)) },
        onContact = if (org.offark.app.messages.Messages.available) ({ sharing = false; MapNav.open("tool:mensajes?v=compose&k=org.offark.point&pt=${p.id}") }) else null,
        onBoard = if (org.offark.app.messages.Messages.available) ({ sharing = false; MapNav.open("tool:tablon?v=new&pt=${p.id}") }) else null,
    )
}

/** "Compartir" a point (F5b / M2c): as text, encrypted to a contact by the mesh, or public on the Tablón. */
@Composable
private fun SharePointDialog(onDismiss: () -> Unit, onQr: () -> Unit, onText: () -> Unit, onContact: (() -> Unit)?, onBoard: (() -> Unit)?) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(Res.string.pt_share_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                PanelButton(Res.drawable.ic_qr, stringResource(Res.string.pt_share_qr), onQr)
                PanelButton(Res.drawable.ic_share, stringResource(Res.string.pt_share_text), onText)
                onContact?.let { PanelButton(Res.drawable.ic_send, stringResource(Res.string.pt_share_contact), it) }
                onBoard?.let { PanelButton(Res.drawable.tool_tablon, stringResource(Res.string.pt_share_board), it) }
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(Res.string.cancel)) } },
    )
}

/** M2c: the point as a QR (a geo: link): another phone scans it with OffArk (Mensajes → leer QR) or any camera. */
@Composable
private fun PointQrDialog(p: MyPoint, onDismiss: () -> Unit) {
    org.offark.app.tools.MaxBrightness()
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(p.name) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                org.offark.app.messages.ui.QrBox(PointShare.geoUri(p.lat, p.lon, p.name), Modifier.fillMaxWidth())
                Text(stringResource(Res.string.pt_qr_note), style = MaterialTheme.typography.bodySmall)
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(Res.string.msg_close)) } },
    )
}

/** Card of a Tablón notice tapped on the map (F11). */
@Composable
internal fun BoardMapCard(e: org.offark.app.messages.Tablon.Entry, here: GeoFix?, modifier: Modifier, onClose: () -> Unit, onOpen: () -> Unit) {
    val n = e.notice
    Card(
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
        modifier = modifier.fillMaxWidth().widthIn(max = 520.dp).border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(16.dp)),
    ) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                org.offark.app.messages.ui.CategoryBadge(n.category, 36)
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    Text(stringResource(org.offark.app.messages.ui.catRes(n.category)), style = MaterialTheme.typography.titleMedium)
                    Text(org.offark.app.messages.ui.authorLine(e), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Icon(
                    painterResource(Res.drawable.ic_close), stringResource(Res.string.usb_close),
                    modifier = Modifier.size(32.dp).clip(CircleShape).clickable(onClick = onClose).padding(4.dp),
                )
            }
            Text(n.text, style = MaterialTheme.typography.bodyMedium, maxLines = 5, overflow = TextOverflow.Ellipsis)
            if (n.lat != null && n.lon != null) here?.let { h ->
                Text(
                    stringResource(Res.string.my_from_here, legText(Leg.between(h.lat, h.lon, n.lat, n.lon))) + " · " +
                        stringResource(if (n.decimals >= 5) Res.string.tb_place_exact else Res.string.tb_place_approx),
                    style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary,
                )
            }
            Button(onClick = onOpen, modifier = Modifier.heightIn(min = 48.dp)) {
                Icon(painterResource(Res.drawable.tool_tablon), null, modifier = Modifier.size(18.dp)); Text("  " + stringResource(Res.string.tb_open))
            }
        }
    }
}

@Composable
private fun DeletePointDialog(p: MyPoint, onDone: (Boolean) -> Unit) {
    AlertDialog(
        onDismissRequest = { onDone(false) },
        title = { Text(stringResource(Res.string.my_delete_point_title)) },
        text = { Text(stringResource(Res.string.my_delete_point_text, p.name)) },
        confirmButton = { Button(onClick = { MyMap.deletePoint(p.id); onDone(true) }) { Text(stringResource(Res.string.delete)) } },
        dismissButton = { TextButton(onClick = { onDone(false) }) { Text(stringResource(Res.string.cancel)) } },
    )
}

// ---------------------------------------------------------------------------
// Card of a route on the map
// ---------------------------------------------------------------------------
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun RouteCard(m: RouteMeta, modifier: Modifier, onClose: () -> Unit, onFit: () -> Unit, onFollow: () -> Unit = {}) {
    val export = rememberRouteExport()
    val profile by androidx.compose.runtime.produceState<org.offark.app.maps.mine.ElevationProfile?>(null, m.id) {
        value = MyMap.route(m.id)?.let { org.offark.app.maps.mine.ElevationProfile.of(it.segments) }
    }
    val following = org.offark.app.maps.mine.RouteFollow.state?.takeIf { it.routeId == m.id }
    Card(
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
        modifier = modifier.fillMaxWidth().widthIn(max = 520.dp).border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(16.dp)),
    ) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(painterResource(Res.drawable.ic_route), null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(28.dp).nightRed())
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    Text(m.name, style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Text(routeMetaLine(m), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Icon(
                    painterResource(Res.drawable.ic_close), stringResource(Res.string.usb_close),
                    modifier = Modifier.size(32.dp).clip(CircleShape).clickable(onClick = onClose).padding(4.dp),
                )
            }
            if (m.planRoute) Text(stringResource(Res.string.my_route_plan_badge), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.tertiary)
            if (m.note.isNotBlank()) Text(m.note, style = MaterialTheme.typography.bodyMedium, maxLines = 3, overflow = TextOverflow.Ellipsis)
            profile?.let { ElevationChart(it) }
            if (following != null) {
                val line = when {
                    following.distanceM == null -> stringResource(Res.string.rf_waiting)
                    following.off -> stringResource(Res.string.rf_off, localNum(Coords.formatDistance(following.distanceM)))
                    else -> stringResource(Res.string.rf_on, localNum(Coords.formatDistance(following.leftM ?: 0.0)))
                }
                Text(line, style = MaterialTheme.typography.titleSmall, fontWeight = androidx.compose.ui.text.font.FontWeight.Bold,
                    color = if (following.off) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary)
            }
            if (org.offark.app.maps.mine.TrackPlatform.supported) {
                if (following != null) OutlinedButton(onClick = { org.offark.app.maps.mine.RouteFollow.stop() }, modifier = Modifier.fillMaxWidth()) { Text(stringResource(Res.string.rf_stop)) }
                else Button(onClick = onFollow, modifier = Modifier.fillMaxWidth()) {
                    Icon(painterResource(Res.drawable.ic_route), null, modifier = Modifier.size(18.dp)); Text("  " + stringResource(Res.string.rf_follow))
                }
                if (following == null) Text(stringResource(Res.string.rf_follow_note), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = onFit) {
                    Icon(painterResource(Res.drawable.ic_eye), null, modifier = Modifier.size(18.dp)); Text("  " + stringResource(Res.string.my_route_whole))
                }
                OutlinedButton(onClick = { export(m.id) }) {
                    Icon(painterResource(Res.drawable.ic_download), null, modifier = Modifier.size(18.dp)); Text("  " + stringResource(Res.string.my_export_gpx))
                }
                TextButton(onClick = { MapNav.open("tool:mapa?v=mios&tab=rutas") }) { Text(stringResource(Res.string.my_edit)) }
            }
        }
    }
}

/** F3: altitude along the route, with lowest/highest and total up/down. */
@Composable
private fun ElevationChart(p: org.offark.app.maps.mine.ElevationProfile) {
    val line = MaterialTheme.colorScheme.primary
    val fill = MaterialTheme.colorScheme.primary.copy(alpha = 0.18f)
    val grid = MaterialTheme.colorScheme.outlineVariant
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        androidx.compose.foundation.Canvas(Modifier.fillMaxWidth().height(72.dp)) {
            val total = p.distancesM.last().coerceAtLeast(1.0)
            val lo = p.minM; val hi = p.maxM.coerceAtLeast(lo + 10)
            fun x(d: Double) = (d / total * size.width).toFloat()
            fun y(e: Double) = (size.height - (e - lo) / (hi - lo) * (size.height - 4)).toFloat()
            drawLine(grid, androidx.compose.ui.geometry.Offset(0f, size.height - 1), androidx.compose.ui.geometry.Offset(size.width, size.height - 1), 1f)
            val path = androidx.compose.ui.graphics.Path()
            val area = androidx.compose.ui.graphics.Path()
            area.moveTo(0f, size.height)
            for (i in p.distancesM.indices) {
                val px = x(p.distancesM[i]); val py = y(p.elevationsM[i])
                if (i == 0) path.moveTo(px, py) else path.lineTo(px, py)
                area.lineTo(px, py)
            }
            area.lineTo(size.width, size.height); area.close()
            drawPath(area, fill)
            drawPath(path, line, style = androidx.compose.ui.graphics.drawscope.Stroke(width = 2.dp.toPx()))
        }
        Text(stringResource(Res.string.rf_profile, p.minM.toInt(), p.maxM.toInt(), p.ascentM.toInt(), p.descentM.toInt()),
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
internal fun routeMetaLine(m: RouteMeta): String {
    val lang = AppSettings.effectiveLanguage
    return listOf(
        localNum(Coords.formatDistance(m.lengthM)),
        stringResource(Res.string.my_route_points, m.points),
        if (m.received) stringResource(Res.string.my_received_from, m.from)
        else stringResource(if (m.origin == "rec") Res.string.my_route_recorded else Res.string.my_route_imported),
        if (m.created > 0) formatDateTime(m.created, lang) else null,
    ).filterNotNull().joinToString("  ·  ")
}

/** Returns export(routeId): asks where to save and writes the route as GPX. */
@Composable
internal fun rememberRouteExport(): (String) -> Unit {
    val scope = rememberCoroutineScope()
    var info by remember { mutableStateOf<String?>(null) }
    val saved = stringResource(Res.string.my_export_done)
    val failed = stringResource(Res.string.my_export_failed)
    val save = rememberGpxSaver { ok -> info = if (ok) saved else failed }
    info?.let { msg ->
        AlertDialog(onDismissRequest = { info = null }, text = { Text(msg) }, confirmButton = { TextButton(onClick = { info = null }) { Text(stringResource(Res.string.ok)) } })
    }
    return { id ->
        scope.launch {
            val r = MyMap.route(id) ?: return@launch
            val gpx = Gpx.write(r.name, listOf(GpxTrack(r.name, r.note, r.segments)), emptyList(), nowMillis())
            save(fileNameFor(r.name), gpx)
        }
    }
}

internal fun fileNameFor(name: String): String {
    val base = name.lowercase().map { c -> if (c.isLetterOrDigit()) c else '-' }.joinToString("").replace(Regex("-+"), "-").trim('-').take(40)
    return (base.ifEmpty { "offark" }) + ".gpx"
}

// ---------------------------------------------------------------------------
// GPX import (from the list and from the layers panel)
// ---------------------------------------------------------------------------
/** Returns a function that opens the file picker; the parsed file is confirmed in a dialog, then imported. */
@Composable
internal fun rememberGpxImport(onImported: (routes: Int, points: Int) -> Unit = { _, _ -> }): () -> Unit {
    var pending by remember { mutableStateOf<Pair<String, GpxData>?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    val badFile = stringResource(Res.string.my_gpx_bad)
    val tooBig = stringResource(Res.string.my_gpx_unreadable)
    val pick = rememberGpxPicker { name, text ->
        if (text == null) { error = tooBig; return@rememberGpxPicker }
        val data = try { Gpx.parse(text) } catch (e: GpxException) { null } catch (e: Exception) { null }
        if (data == null || data.isEmpty) error = badFile else pending = name to data
    }
    error?.let { msg ->
        AlertDialog(onDismissRequest = { error = null }, text = { Text(msg) }, confirmButton = { TextButton(onClick = { error = null }) { Text(stringResource(Res.string.ok)) } })
    }
    pending?.let { (name, data) ->
        var asPoints by remember(data) { mutableStateOf(true) }
        AlertDialog(
            onDismissRequest = { pending = null },
            title = { Text(stringResource(Res.string.my_gpx_title)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(data.name.ifBlank { name }, style = MaterialTheme.typography.titleSmall)
                    Text(stringResource(Res.string.my_gpx_summary, data.tracks.size, data.waypoints.size), style = MaterialTheme.typography.bodyMedium)
                    data.tracks.take(5).forEach { t ->
                        Text("•  " + t.name.ifBlank { name } + "  ·  " + localNum(Coords.formatDistance(org.offark.app.maps.mine.RouteMath.length(t.segments))), style = MaterialTheme.typography.bodySmall)
                    }
                    if (data.waypoints.isNotEmpty()) Row(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).clickable { asPoints = !asPoints },
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Checkbox(checked = asPoints, onCheckedChange = { asPoints = it })
                        Text(stringResource(Res.string.my_gpx_waypoints_as_points), style = MaterialTheme.typography.bodyMedium)
                    }
                    Text(stringResource(Res.string.my_encrypted_note), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            },
            confirmButton = {
                Button(onClick = {
                    val (r, p) = MyMap.importGpx(data, name, asPoints)
                    pending = null
                    // Frame what was imported on the map.
                    val bb = org.offark.app.maps.mine.RouteMath.bboxOfPoints(
                        data.tracks.flatMap { t -> t.segments.flatten().map { it.lat to it.lon } } +
                            (if (asPoints) data.waypoints.map { it.lat to it.lon } else emptyList())
                    )
                    if (bb.size == 4) MyMap.pendingFit = bb
                    onImported(r, p)
                }) { Text(stringResource(Res.string.my_gpx_import)) }
            },
            dismissButton = { TextButton(onClick = { pending = null }) { Text(stringResource(Res.string.cancel)) } },
        )
    }
    return pick
}

// ---------------------------------------------------------------------------
// Layers panel (the map's layers button)
// ---------------------------------------------------------------------------
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun LayersPanel(modifier: Modifier, onClose: () -> Unit, onRecord: () -> Unit, onNearest: () -> Unit) {
    val importGpx = rememberGpxImport { _, _ -> onClose() }
    Card(
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
        modifier = modifier.widthIn(max = 360.dp).border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(16.dp)),
    ) {
        Column(Modifier.verticalScroll(androidx.compose.foundation.rememberScrollState()).padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(Res.string.my_layers_title), style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                Icon(
                    painterResource(Res.drawable.ic_close), stringResource(Res.string.usb_close),
                    modifier = Modifier.size(32.dp).clip(CircleShape).clickable(onClick = onClose).padding(4.dp),
                )
            }
            LayerSwitch(stringResource(Res.string.my_layer_points, MyMap.points.size), MyMap.showPoints) { MyMap.setLayers(points = it) }
            LayerSwitch(stringResource(Res.string.my_layer_routes, MyMap.routes.size), MyMap.showRoutes) { MyMap.setLayers(routes = it) }
            LayerSwitch(stringResource(Res.string.my_layer_plan, MyMap.planPoints.size), MyMap.showPlan) { MyMap.setLayers(plan = it) }
            if (org.offark.app.messages.Messages.available) {
                val withPlace = org.offark.app.messages.Tablon.entries().count { it.notice.lat != null }
                LayerSwitch(stringResource(Res.string.tb_layer, withPlace), MyMap.showBoard) { MyMap.updateShowBoard(it) }
            }
            if (MyMap.showPoints && MyMap.points.isNotEmpty()) {
                val present = PointType.entries.filter { t -> MyMap.points.any { it.kind == t } || MyMap.planPoints.any { it.kind == t } }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    present.forEach { t ->
                        FilterChip(
                            selected = t.key !in MyMap.hiddenTypes, onClick = { MyMap.toggleType(t.key) },
                            label = { Text(t.emoji, modifier = Modifier.nightRed()) },
                        )
                    }
                }
            }
            HorizontalDivider(Modifier.padding(vertical = 6.dp))
            PoiLayersSection(onNearest = { onClose(); onNearest() })
            HorizontalDivider(Modifier.padding(vertical = 6.dp))
            ReliefLayersSection(onZones = { onClose(); MapNav.zones() })
            HorizontalDivider(Modifier.padding(vertical = 6.dp))
            PanelButton(Res.drawable.ic_pin, stringResource(Res.string.my_list_open)) { onClose(); MapNav.open("tool:mapa?v=mios") }
            PanelButton(Res.drawable.ic_file, stringResource(Res.string.my_gpx_import_button)) { importGpx() }
            if (org.offark.app.maps.mine.TrackPlatform.supported && !TrackRecorder.active)
                PanelButton(Res.drawable.ic_route, stringResource(Res.string.my_rec_start)) { onClose(); onRecord() }
            PanelButton(Res.drawable.ic_layers, stringResource(Res.string.map_open_zones)) { onClose(); MapNav.zones() }
        }
    }
}

@Composable
private fun LayerSwitch(label: String, on: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().heightIn(min = 44.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
        Switch(checked = on, onCheckedChange = onChange)
    }
}

@Composable
private fun PanelButton(icon: org.jetbrains.compose.resources.DrawableResource, label: String, onClick: () -> Unit) {
    TextButton(onClick = onClick, modifier = Modifier.fillMaxWidth()) {
        Icon(painterResource(icon), null, modifier = Modifier.size(20.dp)); Spacer(Modifier.width(10.dp))
        Text(label, modifier = Modifier.weight(1f))
    }
}

// ---------------------------------------------------------------------------
// "Add point" menu, navigate banner, recording bar
// ---------------------------------------------------------------------------
@Composable
internal fun AddPointMenu(modifier: Modifier, hasFix: Boolean, onHere: () -> Unit, onCenter: () -> Unit, onTyped: () -> Unit, onClose: () -> Unit) {
    Card(
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
        modifier = modifier.widthIn(max = 360.dp).border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(16.dp)),
    ) {
        Column(Modifier.padding(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(Res.string.my_add_title), style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f).padding(start = 4.dp))
                Icon(
                    painterResource(Res.drawable.ic_close), stringResource(Res.string.usb_close),
                    modifier = Modifier.size(32.dp).clip(CircleShape).clickable(onClick = onClose).padding(4.dp),
                )
            }
            PanelButton(Res.drawable.tool_gps, stringResource(if (hasFix) Res.string.my_add_here else Res.string.my_add_here_gps), onHere)
            PanelButton(Res.drawable.ic_pin, stringResource(Res.string.my_add_center), onCenter)
            PanelButton(Res.drawable.ic_type, stringResource(Res.string.my_add_typed), onTyped)
            Text(
                stringResource(Res.string.my_add_longpress), style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(horizontal = 4.dp),
            )
        }
    }
}

@Composable
internal fun NavBanner(t: NavTarget, here: GeoFix?, onStop: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    Row(
        Modifier.clip(RoundedCornerShape(12.dp)).background(cs.primaryContainer.copy(alpha = 0.96f))
            .border(1.dp, cs.outlineVariant, RoundedCornerShape(12.dp)).padding(start = 12.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f, fill = false)) {
            Text("→ " + t.name, style = MaterialTheme.typography.titleSmall, color = cs.onPrimaryContainer, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                here?.let { legText(Leg.between(it.lat, it.lon, t.lat, t.lon)) } ?: stringResource(Res.string.my_nav_need_gps),
                style = MaterialTheme.typography.titleMedium, color = cs.onPrimaryContainer,
            )
            Text(stringResource(Res.string.my_nav_straight), style = MaterialTheme.typography.labelSmall, color = cs.onPrimaryContainer)
        }
        Icon(
            painterResource(Res.drawable.ic_close), stringResource(Res.string.my_nav_stop), tint = cs.onPrimaryContainer,
            modifier = Modifier.padding(start = 4.dp).size(36.dp).clip(CircleShape).clickable(onClick = onStop).padding(6.dp),
        )
    }
}

@Composable
internal fun RecordingBar(onFinish: () -> Unit) {
    val s = TrackRecorder.state ?: return
    val cs = MaterialTheme.colorScheme
    var now by remember { mutableStateOf(nowMillis()) }
    LaunchedEffect(s.paused) { while (!s.paused) { now = nowMillis(); delay(1000) } }
    val mins = ((now - s.started) / 60_000).coerceAtLeast(0)
    Column(
        Modifier.clip(RoundedCornerShape(12.dp)).background(cs.surfaceContainer.copy(alpha = 0.96f))
            .border(1.dp, cs.outlineVariant, RoundedCornerShape(12.dp)).padding(start = 12.dp, end = 4.dp, top = 8.dp, bottom = 2.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(12.dp).clip(CircleShape).background(if (s.paused) cs.outline else cs.error))
            Spacer(Modifier.width(8.dp))
            Text(
                stringResource(if (s.paused) Res.string.my_rec_paused else Res.string.my_rec_on),
                style = MaterialTheme.typography.labelLarge, color = cs.onSurface,
            )
        }
        Text(
            localNum(Coords.formatDistance(TrackRecorder.lengthM)) + "  ·  " + "${mins / 60}:${(mins % 60).toString().padStart(2, '0')} h" +
                (TrackRecorder.lastAccuracy?.let { "  ·  ±${it.toInt()} m" } ?: ""),
            style = MaterialTheme.typography.bodyMedium, color = cs.onSurfaceVariant, modifier = Modifier.padding(start = 20.dp, top = 2.dp),
        )
        if (TrackRecorder.waitingGps) Text(
            stringResource(Res.string.my_rec_waiting_gps), style = MaterialTheme.typography.bodySmall, color = cs.tertiary,
            modifier = Modifier.padding(start = 20.dp, end = 8.dp),
        )
        if (TrackRecorder.interrupted) Text(stringResource(Res.string.my_rec_interrupted), style = MaterialTheme.typography.bodySmall, color = cs.tertiary)
        Row {
            TextButton(onClick = { if (s.paused) TrackRecorder.resume() else TrackRecorder.pause() }) {
                Icon(painterResource(if (s.paused) Res.drawable.ic_play else Res.drawable.ic_pause), null, modifier = Modifier.size(18.dp))
                Text(" " + stringResource(if (s.paused) Res.string.my_rec_resume else Res.string.my_rec_pause))
            }
            TextButton(onClick = onFinish) {
                Icon(painterResource(Res.drawable.ic_stop), null, modifier = Modifier.size(18.dp))
                Text(" " + stringResource(Res.string.my_rec_finish))
            }
        }
    }
}

@Composable
internal fun FinishRecordingDialog(onDone: (savedId: String?) -> Unit, onDismiss: () -> Unit) {
    val lang = AppSettings.effectiveLanguage
    val default = stringResource(Res.string.my_rec_default_name, formatDateTime(TrackRecorder.state?.started ?: nowMillis(), lang))
    var name by remember { mutableStateOf(default) }
    var plan by remember { mutableStateOf(false) }
    var askDiscard by remember { mutableStateOf(false) }
    val enough = (TrackRecorder.state?.segments?.any { it.size >= 2 } == true)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(Res.string.my_rec_finish_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(localNum(Coords.formatDistance(TrackRecorder.lengthM)) + "  ·  " + stringResource(Res.string.my_route_points, TrackRecorder.pointCount))
                if (!enough) Text(stringResource(Res.string.my_rec_too_short), color = MaterialTheme.colorScheme.tertiary, style = MaterialTheme.typography.bodyMedium)
                OutlinedTextField(name, { name = it.take(80) }, label = { Text(stringResource(Res.string.my_name)) }, singleLine = true, modifier = Modifier.fillMaxWidth())
                Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).clickable { plan = !plan }, verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(checked = plan, onCheckedChange = { plan = it })
                    Text(stringResource(Res.string.my_route_plan_check), style = MaterialTheme.typography.bodyMedium)
                }
                TextButton(onClick = { askDiscard = true }) { Text(stringResource(Res.string.my_rec_discard), color = MaterialTheme.colorScheme.error) }
            }
        },
        confirmButton = { Button(onClick = { onDone(TrackRecorder.finish(name, plan)) }, enabled = enough) { Text(stringResource(Res.string.my_save)) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(Res.string.my_rec_keep)) } },
    )
    if (askDiscard) AlertDialog(
        onDismissRequest = { askDiscard = false },
        title = { Text(stringResource(Res.string.my_rec_discard_title)) },
        confirmButton = { Button(onClick = { TrackRecorder.discard(); askDiscard = false; onDone(null) }) { Text(stringResource(Res.string.delete)) } },
        dismissButton = { TextButton(onClick = { askDiscard = false }) { Text(stringResource(Res.string.cancel)) } },
    )
}

// ---------------------------------------------------------------------------
// Point form: tool:mapa?v=punto [&id=…] [&lat=…&lon=…] [&gps=1]
// ---------------------------------------------------------------------------
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun PointFormScreen(params: Map<String, String>) {
    LaunchedEffect(Unit) { MyMap.ensureLoaded() }
    if (!MyMap.loaded) return
    val lang = AppSettings.effectiveLanguage
    val existing = params["id"]?.let { id -> MyMap.points.firstOrNull { it.id == id } }
    val now = remember { nowMillis() }
    val startLat = existing?.lat ?: params["lat"]?.toDoubleOrNull()
    val startLon = existing?.lon ?: params["lon"]?.toDoubleOrNull()
    var name by remember { mutableStateOf(existing?.name ?: params["name"]?.take(80) ?: "") }
    var type by remember { mutableStateOf(existing?.kind ?: PointType.entries.firstOrNull { it.key == params["type"] } ?: PointType.OTHER) }
    var stock by remember { mutableStateOf(existing?.stockStatus ?: Stock.UNKNOWN) }
    var note by remember { mutableStateOf(existing?.note ?: "") }
    var confirmed by remember { mutableStateOf(existing?.confirmed ?: now) }
    var coords by remember { mutableStateOf(if (startLat != null && startLon != null) Coords.toDecimal(startLat, startLon, 6) else "") }
    var askDelete by remember { mutableStateOf(false) }
    val parsed = CoordParse.parse(coords)
    val scope = rememberCoroutineScope()

    // "Use my position": GPS only while this lookup runs.
    var perm by remember { mutableStateOf(Device.locationPermission()) }
    var searching by remember { mutableStateOf(false) }
    var gpsInfo by remember { mutableStateOf<String?>(null) }
    val noFix = stringResource(Res.string.my_gps_nofix)
    val useGps: () -> Unit = {
        if (!searching) {
            searching = true; gpsInfo = null
            scope.launch {
                val f = oneFix() ?: run { searching = false; gpsInfo = noFix; return@launch }
                coords = Coords.toDecimal(f.lat, f.lon, 6)
                gpsInfo = f.accuracyM?.let { "±${it.toInt()} m" }
                ToolsData.saveFix(f)
                searching = false
            }
        }
    }
    val request = rememberLocationPermissionRequest { p -> perm = p; if (p != LocationPermission.NONE) useGps() }
    LaunchedEffect(Unit) { if (params["gps"] == "1" && existing == null) { if (perm == LocationPermission.NONE) request() else useGps() } }

    ToolColumn {
        Text(stringResource(if (existing == null) Res.string.my_new_point else Res.string.my_edit_point), style = MaterialTheme.typography.headlineSmall)
        OutlinedTextField(
            name, { name = it.take(80) }, label = { Text(stringResource(Res.string.my_name)) },
            placeholder = { Text(stringResource(typeRes(type))) }, singleLine = true, modifier = Modifier.fillMaxWidth(),
        )
        Text(stringResource(Res.string.my_type), style = MaterialTheme.typography.titleSmall)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            PointType.entries.forEach { t ->
                FilterChip(
                    selected = t == type, onClick = { type = t },
                    leadingIcon = { Text(t.emoji, modifier = Modifier.nightRed()) },
                    label = { Text(stringResource(typeRes(t))) },
                )
            }
        }
        if (type.provision) {
            Text(stringResource(Res.string.my_stock_label), style = MaterialTheme.typography.titleSmall)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Stock.entries.forEach { s -> FilterChip(selected = s == stock, onClick = { stock = s }, label = { Text(stringResource(stockRes(s))) }) }
            }
        }
        Text(stringResource(Res.string.my_place), style = MaterialTheme.typography.titleSmall)
        OutlinedTextField(
            coords, { coords = it.take(60) }, label = { Text(stringResource(Res.string.my_coords)) },
            placeholder = { Text("40.4168, -3.7038") }, singleLine = true,
            isError = coords.isNotBlank() && parsed == null, modifier = Modifier.fillMaxWidth(),
            supportingText = {
                Text(
                    if (parsed != null) Coords.toDms(parsed.first, true) + "  " + Coords.toDms(parsed.second, false) +
                        (Coords.toUtm(parsed.first, parsed.second)?.let { "\nUTM " + it.format() } ?: "")
                    else stringResource(Res.string.my_coords_help),
                )
            },
        )
        if (Device.isAndroid && Device.hasGps()) Row(verticalAlignment = Alignment.CenterVertically) {
            OutlinedButton(onClick = { if (perm == LocationPermission.NONE) request() else useGps() }, enabled = !searching) {
                Icon(painterResource(Res.drawable.tool_gps), null, modifier = Modifier.size(18.dp))
                Text("  " + stringResource(if (searching) Res.string.map_searching else Res.string.my_use_position))
            }
            gpsInfo?.let { Text("  $it", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary) }
        }
        OutlinedTextField(
            note, { note = it.take(2000) }, label = { Text(stringResource(Res.string.my_note)) },
            placeholder = { Text(stringResource(Res.string.my_note_hint)) }, minLines = 3, modifier = Modifier.fillMaxWidth(),
        )
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                if (confirmed > 0) stringResource(Res.string.my_confirmed_on, formatDateTime(confirmed, lang)) else stringResource(Res.string.my_confirmed_never),
                style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f),
            )
            TextButton(onClick = { confirmed = nowMillis() }) { Text(stringResource(Res.string.my_confirm_today)) }
        }
        if (existing != null) Text(
            stringResource(Res.string.my_created_on, formatDateTime(existing.created, lang)),
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        val typeName = stringResource(typeRes(type))
        Button(
            onClick = {
                val (la, lo) = parsed ?: return@Button
                val p = MyPoint(
                    id = existing?.id ?: MyMap.newId(), name = name.trim().ifBlank { typeName }, type = type.key,
                    lat = la, lon = lo, note = note.trim(), created = existing?.created ?: now, confirmed = confirmed, stock = stock.key,
                )
                MyMap.upsertPoint(p)
                MyMap.pendingSelect = p.id
                MyMap.pendingFocus = la to lo
                MapNav.back()
            },
            enabled = parsed != null, modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp),
        ) {
            Icon(painterResource(Res.drawable.ic_save), null, modifier = Modifier.size(20.dp)); Spacer(Modifier.width(8.dp))
            Text(stringResource(Res.string.my_save))
        }
        if (existing != null) TextButton(onClick = { askDelete = true }) {
            Icon(painterResource(Res.drawable.ic_trash), null, modifier = Modifier.size(18.dp)); Text("  " + stringResource(Res.string.delete))
        }
        Text(
            stringResource(if (SecurePlanStore.encrypted) Res.string.my_encrypted_note else Res.string.form_web_banner),
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
    if (askDelete && existing != null) DeletePointDialog(existing) { deleted -> askDelete = false; if (deleted) MapNav.back() }
}

// ---------------------------------------------------------------------------
// List: tool:mapa?v=mios [&tab=rutas]
// ---------------------------------------------------------------------------
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun MyListScreen(params: Map<String, String>) {
    LaunchedEffect(Unit) {
        // Back here from the form: forget its "show it on the map" request (only "Ver en el mapa" asks for that).
        MyMap.pendingFocus = null; MyMap.pendingSelect = null
        MyMap.ensureLoaded()
    }
    val planLabels = planLabels()
    LaunchedEffect(Unit) { MyMap.refreshPlanPoints(planLabels.first, planLabels.second) }
    var routesTab by remember { mutableStateOf(params["tab"] == "rutas") }
    var info by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    val importGpx = rememberGpxImport { r, p ->
        scope.launch { info = getString(Res.string.my_gpx_imported, r, p) }
        if (r > 0 && p == 0) routesTab = true
    }
    val saved = stringResource(Res.string.my_export_done)
    val failed = stringResource(Res.string.my_export_failed)
    val saveAll = rememberGpxSaver { ok -> info = if (ok) saved else failed }
    val here = remember { lastPosition() }
    val lang = AppSettings.effectiveLanguage

    ToolColumn {
        Text(stringResource(Res.string.my_list_title), style = MaterialTheme.typography.headlineSmall)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(selected = !routesTab, onClick = { routesTab = false }, label = { Text(stringResource(Res.string.my_tab_points, MyMap.points.size)) })
            FilterChip(selected = routesTab, onClick = { routesTab = true }, label = { Text(stringResource(Res.string.my_tab_routes, MyMap.routes.size)) })
        }
        info?.let { NoteCard(it) }
        LaunchedEffect(info) { if (info != null) { delay(6000); info = null } }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (!routesTab) OutlinedButton(onClick = { MapNav.open("tool:mapa?v=punto") }) {
                Icon(painterResource(Res.drawable.ic_plus), null, modifier = Modifier.size(18.dp)); Text("  " + stringResource(Res.string.my_add_typed_short))
            }
            OutlinedButton(onClick = importGpx) {
                Icon(painterResource(Res.drawable.ic_file), null, modifier = Modifier.size(18.dp)); Text("  " + stringResource(Res.string.my_gpx_import_button))
            }
            if (MyMap.points.isNotEmpty() || MyMap.routes.isNotEmpty()) OutlinedButton(onClick = {
                scope.launch {
                    val tracks = MyMap.routes.mapNotNull { m -> MyMap.route(m.id)?.let { GpxTrack(it.name, it.note, it.segments) } }
                    val gpx = Gpx.write("OffArk", tracks, MyMap.points.map { Gpx.waypointOf(it) }, nowMillis())
                    saveAll("offark-" + org.offark.app.maps.mine.Gpx.formatTime(nowMillis()).take(10) + ".gpx", gpx)
                }
            }) {
                Icon(painterResource(Res.drawable.ic_download), null, modifier = Modifier.size(18.dp)); Text("  " + stringResource(Res.string.my_export_all))
            }
        }
        if (!routesTab) PointsList(here, lang) else RoutesList()
        Text(
            stringResource(if (SecurePlanStore.encrypted) Res.string.my_encrypted_note else Res.string.form_web_banner),
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/** Fallback names of the family-plan fields, and the generic "Punto de encuentro". */
@Composable
internal fun planLabels(): Pair<Map<String, String>, String> = mapOf(
    "meet_near" to stringResource(Res.string.my_plan_meet_near),
    "meet_far" to stringResource(Res.string.my_plan_meet_far),
    "meet_out" to stringResource(Res.string.my_plan_meet_out),
    "dest_1" to stringResource(Res.string.my_plan_dest, 1),
    "dest_2" to stringResource(Res.string.my_plan_dest, 2),
) to stringResource(Res.string.my_type_meet)

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PointsList(here: GeoFix?, lang: String) {
    var filter by remember { mutableStateOf<PointType?>(null) }
    // Received from other phones (F36 "Mis cosas"): a filter of their own, never mixed silently with mine.
    var onlyReceived by remember { mutableStateOf<Boolean?>(null) }
    val all = MyMap.points + MyMap.planPoints
    if (all.isEmpty()) { NoteCard(stringResource(Res.string.my_points_empty), icon = Res.drawable.ic_pin); return }
    val present = PointType.entries.filter { t -> all.any { it.kind == t } }
    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        FilterChip(selected = filter == null && onlyReceived == null, onClick = { filter = null; onlyReceived = null }, label = { Text(stringResource(Res.string.my_filter_all)) })
        if (all.any { it.received }) {
            FilterChip(selected = onlyReceived == false, onClick = { onlyReceived = if (onlyReceived == false) null else false }, label = { Text(stringResource(Res.string.my_filter_mine)) })
            FilterChip(selected = onlyReceived == true, onClick = { onlyReceived = if (onlyReceived == true) null else true }, label = { Text(stringResource(Res.string.my_filter_received)) })
        }
        present.forEach { t ->
            FilterChip(
                selected = filter == t, onClick = { filter = if (filter == t) null else t },
                leadingIcon = { Text(t.emoji, modifier = Modifier.nightRed()) }, label = { Text(stringResource(typeRes(t))) },
            )
        }
    }
    if (here != null) Text(
        stringResource(Res.string.my_distances_from, formatDateTime(here.timeMillis, lang)),
        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
    ) else Text(stringResource(Res.string.my_distances_none), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    val shown = all.filter { (filter == null || it.kind == filter) && (onlyReceived == null || it.received == onlyReceived) }.let { ps ->
        if (here != null) ps.sortedBy { Coords.distance(here.lat, here.lon, it.lat, it.lon) } else ps.sortedBy { it.name.lowercase() }
    }
    shown.forEach { p -> PointRow(p, here) }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PointRow(p: MyPoint, here: GeoFix?) {
    val fromPlan = p.id.startsWith("plan:")
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
        modifier = Modifier.fillMaxWidth().border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(12.dp)),
    ) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                TypeBadge(p.kind, 34.dp, faded = p.kind.provision && p.stockStatus == Stock.EMPTY)
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    Text(p.name, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(
                        listOfNotNull(
                            stringResource(typeRes(p.kind)),
                            if (p.kind.provision) stringResource(stockRes(p.stockStatus)) else null,
                            if (fromPlan) stringResource(Res.string.my_from_plan) else null,
                            if (p.received) stringResource(Res.string.my_received_from, p.from) else null,
                        ).joinToString("  ·  "),
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                here?.let { h ->
                    Text(legText(Leg.between(h.lat, h.lon, p.lat, p.lon)), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                }
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                TextButton(onClick = { MyMap.pendingFocus = p.lat to p.lon; MyMap.pendingSelect = p.id; MapNav.back() }) {
                    Icon(painterResource(Res.drawable.ic_map), null, modifier = Modifier.size(18.dp)); Text("  " + stringResource(Res.string.my_go_to))
                }
                TextButton(onClick = {
                    MyMap.navTarget = NavTarget(p.name, p.lat, p.lon, p.id)
                    MyMap.pendingFocus = p.lat to p.lon; MyMap.pendingSelect = p.id; MapNav.back()
                }) {
                    Icon(painterResource(Res.drawable.ic_navigation), null, modifier = Modifier.size(18.dp)); Text("  " + stringResource(Res.string.my_navigate))
                }
                if (!fromPlan) TextButton(onClick = { MapNav.open("tool:mapa?v=punto&id=${p.id}") }) {
                    Icon(painterResource(Res.drawable.ic_pencil), null, modifier = Modifier.size(18.dp)); Text("  " + stringResource(Res.string.my_edit))
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun RoutesList() {
    val export = rememberRouteExport()
    var editing by remember { mutableStateOf<RouteMeta?>(null) }
    var deleting by remember { mutableStateOf<RouteMeta?>(null) }
    if (MyMap.routes.isEmpty()) { NoteCard(stringResource(Res.string.my_routes_empty), icon = Res.drawable.ic_route); return }
    MyMap.routes.sortedWith(compareByDescending<RouteMeta> { it.planRoute }.thenByDescending { it.created }).forEach { m ->
        Card(
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
            modifier = Modifier.fillMaxWidth().border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(12.dp)),
        ) {
            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(painterResource(Res.drawable.ic_route), null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(26.dp))
                    Spacer(Modifier.width(10.dp))
                    Column(Modifier.weight(1f)) {
                        Text(m.name, style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        Text(routeMetaLine(m), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        if (m.planRoute) Text(stringResource(Res.string.my_route_plan_badge), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.tertiary)
                    }
                }
                if (m.note.isNotBlank()) Text(m.note, style = MaterialTheme.typography.bodyMedium, maxLines = 3, overflow = TextOverflow.Ellipsis)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    if (m.bbox.size == 4) TextButton(onClick = { MyMap.setLayers(routes = true); MyMap.pendingFit = m.bbox; MapNav.back() }) {
                        Icon(painterResource(Res.drawable.ic_map), null, modifier = Modifier.size(18.dp)); Text("  " + stringResource(Res.string.my_go_to))
                    }
                    TextButton(onClick = { export(m.id) }) {
                        Icon(painterResource(Res.drawable.ic_download), null, modifier = Modifier.size(18.dp)); Text("  " + stringResource(Res.string.my_export_gpx))
                    }
                    TextButton(onClick = { editing = m }) {
                        Icon(painterResource(Res.drawable.ic_pencil), null, modifier = Modifier.size(18.dp)); Text("  " + stringResource(Res.string.my_edit))
                    }
                    TextButton(onClick = { deleting = m }) {
                        Icon(painterResource(Res.drawable.ic_trash), null, modifier = Modifier.size(18.dp)); Text("  " + stringResource(Res.string.delete))
                    }
                }
            }
        }
    }
    editing?.let { m ->
        var name by remember(m) { mutableStateOf(m.name) }
        var note by remember(m) { mutableStateOf(m.note) }
        var plan by remember(m) { mutableStateOf(m.planRoute) }
        AlertDialog(
            onDismissRequest = { editing = null },
            title = { Text(stringResource(Res.string.my_route_edit)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(name, { name = it.take(80) }, label = { Text(stringResource(Res.string.my_name)) }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(note, { note = it.take(2000) }, label = { Text(stringResource(Res.string.my_note)) }, minLines = 2, modifier = Modifier.fillMaxWidth())
                    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).clickable { plan = !plan }, verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(checked = plan, onCheckedChange = { plan = it })
                        Text(stringResource(Res.string.my_route_plan_check), style = MaterialTheme.typography.bodyMedium)
                    }
                }
            },
            confirmButton = { Button(onClick = { MyMap.updateRoute(m.id, name.trim().ifBlank { m.name }, note.trim(), plan); editing = null }) { Text(stringResource(Res.string.my_save)) } },
            dismissButton = { TextButton(onClick = { editing = null }) { Text(stringResource(Res.string.cancel)) } },
        )
    }
    deleting?.let { m ->
        AlertDialog(
            onDismissRequest = { deleting = null },
            title = { Text(stringResource(Res.string.my_delete_route_title)) },
            text = { Text(stringResource(Res.string.my_delete_route_text, m.name)) },
            confirmButton = { Button(onClick = { MyMap.deleteRoute(m.id); deleting = null }) { Text(stringResource(Res.string.delete)) } },
            dismissButton = { TextButton(onClick = { deleting = null }) { Text(stringResource(Res.string.cancel)) } },
        )
    }
}
