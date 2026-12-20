package org.offark.app.maps.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.DrawableResource
import org.offark.app.ui.getString
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.stringResource
import org.offark.app.data.AppSettings
import org.offark.app.data.DriveItem
import org.offark.app.data.DriveState
import org.offark.app.data.DriveStatus
import org.offark.app.data.formatBytes
import org.offark.app.generated.resources.*
import org.offark.app.maps.BUILTIN_WORLD_MAXZOOM
import org.offark.app.maps.INTERNAL_VOLUME
import org.offark.app.maps.ImportOutcome
import org.offark.app.maps.MapVolume
import org.offark.app.maps.MapCamera
import org.offark.app.maps.MapCanvas
import org.offark.app.maps.MapController
import org.offark.app.maps.MapFlavor
import org.offark.app.maps.MapMath
import org.offark.app.maps.MapStore
import org.offark.app.maps.MapStyle
import org.offark.app.maps.MapZone
import org.offark.app.maps.MapZones
import org.offark.app.maps.MyLayersGeo
import org.offark.app.maps.mine.MyMap
import org.offark.app.maps.mine.MyMapGeo
import org.offark.app.maps.mine.NavTarget
import org.offark.app.maps.mine.TrackRecorder
import org.offark.app.maps.poi.MapPoi
import org.offark.app.maps.poi.PoiHit
import org.offark.app.maps.search.HitSource
import org.offark.app.maps.search.SearchHit
import org.offark.app.maps.OverlayColors
import org.offark.app.maps.StyleZone
import org.offark.app.maps.ReliefLayers
import org.offark.app.maps.ReliefStyle
import org.offark.app.maps.ReliefZoneFile
import org.offark.app.maps.StyleRelief
import org.offark.app.maps.relief.MapRelief
import org.offark.app.maps.relief.ReliefData
import org.offark.app.kit.KitZone
import org.offark.app.kit.MapDownload
import org.offark.app.maps.relief.ReliefColors
import org.offark.app.maps.rememberPmtilesPicker
import org.offark.app.platform.ObserveDriveChanges
import org.offark.app.platform.UsbDrive
import org.offark.app.platform.nowMillis
import org.offark.app.platform.rememberDriveFolderPicker
import org.offark.app.platform.shareText
import org.offark.app.tools.Device
import org.offark.app.tools.GeoFix
import org.offark.app.tools.GpsEvent
import org.offark.app.tools.LocationPermission
import org.offark.app.tools.ToolsData
import org.offark.app.tools.algo.Coords
import org.offark.app.tools.rememberLocationPermissionRequest
import org.offark.app.maps.route.Directions
import org.offark.app.tools.ui.NoteCard
import org.offark.app.tools.ui.OnlyAndroidCard
import org.offark.app.tools.ui.ToolColumn
import org.offark.app.ui.AppTheme
import org.offark.app.ui.LocalAppTheme
import kotlin.math.abs
import kotlin.math.ln
import kotlin.math.roundToInt

/** Navigation hooks set by App.kt (like MessagesNav): the map's own views live on the app back stack. */
object MapNav {
    var open: (String) -> Unit = {}
    var back: () -> Unit = {}
    /** Opens "Preparar Mi kit" (set by App; null = not available). */
    var openKitPrep: (() -> Unit)? = null
    /** Set by "View" in the zone list: the map opens framed on this bbox. */
    internal var pendingFit: List<Double>? = null
    /** Zone manager; with a point, it first lists the drive zones that cover it ("missing zone" banner). */
    fun zones(lat: Double? = null, lon: Double? = null) =
        open("tool:mapa?v=zonas" + if (lat != null && lon != null) "&lat=${Coords.fixed(lat, 4)}&lon=${Coords.fixed(lon, 4)}" else "")
    /** Direct download of "Mi zona actual" (around the point, if any) or a ready-made area to the phone. */
    fun download(lat: Double? = null, lon: Double? = null) =
        open("tool:mapa?v=descargar" + if (lat != null && lon != null) "&lat=${Coords.fixed(lat, 4)}&lon=${Coords.fixed(lon, 4)}" else "")
}

private fun covers(b: List<Double>, lat: Double, lon: Double) = b.size == 4 && lon >= b[0] && lon <= b[2] && lat >= b[1] && lat <= b[3]

/**
 * `tool:mapa` (map), `tool:mapa?v=zonas` (zone manager), `tool:mapa?v=mios` (my points and routes),
 * `tool:mapa?v=punto[&id=…|&lat=…&lon=…|&gps=1][&type=…&name=…]` (add / edit one of my points),
 * `tool:mapa?v=elegir[&lat=…&lon=…]` (pick a place for a Mi plan field, see MapPick),
 * `tool:mapa?v=descargar[&lat=…&lon=…]` (download my area or a region to the phone with internet, MapDownloadUi),
 * `tool:mapa?v=ver&lat=…&lon=…` (open on a place with its coordinates card).
 */
@Composable
fun MapTool(params: Map<String, String>) {
    // The download screen also renders in the browser preview (read-only, "solo Android").
    if (params["v"] == "descargar" || params["v"] == "download") {
        MapDownloadScreen(params["lat"]?.toDoubleOrNull(), params["lon"]?.toDoubleOrNull())
        return
    }
    if (!MapStore.supported) {
        ToolColumn { OnlyAndroidCard(stringResource(Res.string.map_web)) }
        return
    }
    LaunchedEffect(Unit) { if (!MapZones.loaded) MapZones.reload() }
    when (params["v"]) {
        "zonas", "zones" -> ZonesScreen(params["lat"]?.toDoubleOrNull(), params["lon"]?.toDoubleOrNull())
        "mios", "mine" -> MyListScreen(params)
        "punto", "point" -> PointFormScreen(params)
        "elegir", "pick" -> MapScreen(pick = true, at = latLon(params))
        "ver", "show" -> MapScreen(at = latLon(params))
        else -> MapScreen()
    }
}

private fun latLon(params: Map<String, String>): Pair<Double, Double>? {
    val la = params["lat"]?.toDoubleOrNull() ?: return null
    val lo = params["lon"]?.toDoubleOrNull() ?: return null
    return if (la in -90.0..90.0 && lo in -180.0..180.0) la to lo else null
}

// ---------------------------------------------------------------------------
// Map
// ---------------------------------------------------------------------------
/**
 * [pick]: Mi plan's "Elegir en el mapa" (crosshair + "Elegir este sitio", nothing else to tap).
 * [at]: open centred on this place (pick: the field's current coordinates; otherwise "Ver en el mapa",
 * with the coordinates card of that place).
 */
@Composable
private fun MapScreen(pick: Boolean = false, at: Pair<Double, Double>? = null) {
    if (!MapZones.loaded) { Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }; return }
    val builtin = MapStore.builtinWorldUrl
    if (MapZones.zones.isEmpty() && builtin == null) { EmptyState(); return }

    val theme = LocalAppTheme.current
    val lang = AppSettings.effectiveLanguage
    val flavor = when (theme) { AppTheme.LIGHT -> MapFlavor.LIGHT; AppTheme.DARK -> MapFlavor.DARK; AppTheme.NIGHT -> MapFlavor.NIGHT }
    val colors = when (theme) {
        AppTheme.LIGHT -> OverlayColors(
            me = "#0E5A66", meHalo = "#FFFFFF", accuracy = "#0E5A66", pin = "#C27A00", pinHalo = "#FFFFFF",
            route = "#7B3FA0", routePlan = "#C2185B", rec = "#E65100", cluster = "#37474F", clusterText = "#FFFFFF", label = "#1B1B1B",
        )
        AppTheme.DARK -> OverlayColors(
            me = "#5CC2CC", meHalo = "#0E1518", accuracy = "#5CC2CC", pin = "#F2B84B", pinHalo = "#0E1518",
            route = "#C59BE0", routePlan = "#F48FB1", rec = "#FFB74D", cluster = "#B0BEC5", clusterText = "#0E1518", label = "#E8EEF0",
        )
        // Noche roja: only reds on black (routes dimmer, recording brighter, plan routes in between).
        AppTheme.NIGHT -> OverlayColors(
            me = "#FF6B5E", meHalo = "#000000", accuracy = "#D9544A", pin = "#FF8A70", pinHalo = "#000000",
            route = "#B33A30", routePlan = "#E0574A", rec = "#FF8A70", cluster = "#7A1F18", clusterText = "#FFB3A8", label = "#FF8A70",
        )
    }
    val template by produceState<String?>(null, flavor) { value = MapStore.styleTemplate(flavor) }
    val version = MapZones.version
    // Relief (F5): hillshade in the style, contour lines made on the phone (MapCanvas), both switchable.
    val reliefColors = when (theme) { AppTheme.LIGHT -> ReliefColors.LIGHT; AppTheme.DARK -> ReliefColors.DARK; AppTheme.NIGHT -> ReliefColors.NIGHT }
    val reliefZones = remember(version) { MapZones.visibleRelief }
    val style = remember(template, version, lang, flavor) {
        val zs = MapZones.visible.map { StyleZone(it.id, MapStore.tileUrl(it), it.world) }
        // The world map bundled in the app goes underneath, unless a (more detailed) world zone is installed.
        val all = if (builtin != null && MapZones.visible.none { it.world }) listOf(StyleZone("world", builtin, true)) + zs else zs
        val relief = reliefZones.takeIf { it.isNotEmpty() }?.let { rz ->
            ReliefStyle(rz.map { StyleRelief(it.id, MapStore.tileUrl(it)) }, MapRelief.shade, reliefColors)
        }
        template?.let { t -> MapStyle.build(t, all, lang, colors, relief) }
    }
    val reliefLayers = ReliefLayers(
        reliefZones.map { ReliefZoneFile(MapStore.tileUrl(it), it.installed, it.bbox) },
        contours = MapRelief.contours, shade = MapRelief.shade, colors = reliefColors,
    )
    val planLabels = planLabels()
    LaunchedEffect(Unit) { MyMap.ensureLoaded(); MyMap.refreshPlanPoints(planLabels.first, planLabels.second) }
    // Opening on a point or a route (list, import, zone "View"): do not jump back to my position.
    val focused = remember { at != null || pick || MyMap.pendingFocus != null || MyMap.pendingFit != null || MapNav.pendingFit != null }
    val initial = remember {
        if (at != null) MapCamera(at.first, at.second, MapZones.savedCamera()?.third?.coerceAtLeast(15.0) ?: 16.0, 0.0) else initialCamera()
    }
    val controller = remember { MapController() }
    var camera by remember { mutableStateOf(initial) }
    var visible by remember { mutableStateOf(false) }

    // ---- GPS: only while "my position" is on AND the map is on screen (battery)
    var perm by remember { mutableStateOf(Device.locationPermission()) }
    var follow by remember { mutableStateOf(MapZones.gpsOn && !focused) }
    var fix by remember { mutableStateOf<GeoFix?>(null) }
    var gpsEnabled by remember { mutableStateOf(true) }
    var afterPermission by remember { mutableStateOf<(() -> Unit)?>(null) }
    val request = rememberLocationPermissionRequest { p ->
        perm = p
        if (p != LocationPermission.NONE) { MapZones.setGps(true); follow = afterPermission == null; afterPermission?.invoke() }
        afterPermission = null
    }
    val gpsActive = Device.isAndroid && MapZones.gpsOn && visible && perm != LocationPermission.NONE
    LaunchedEffect(gpsActive) {
        if (!gpsActive) return@LaunchedEffect
        gpsEnabled = Device.gpsEnabled()
        var lastSave = 0L
        Device.gps().collect { e ->
            when (e) {
                is GpsEvent.Fix -> {
                    val first = fix == null
                    fix = e.fix
                    if (nowMillis() - lastSave > 10_000) { ToolsData.saveFix(e.fix); lastSave = nowMillis() }
                    if (follow) controller.moveTo(e.fix.lat, e.fix.lon, if (first && camera.zoom < 14) 15.0 else null)
                }
                is GpsEvent.ProviderEnabled -> gpsEnabled = e.enabled
                is GpsEvent.Satellites -> {}
            }
        }
    }
    if (!MapZones.gpsOn) fix = null

    var press by remember { mutableStateOf(at.takeIf { !pick }) }
    // Useful places (maps M3): the tapped place and "Lo más cercano"
    var selPoi by remember { mutableStateOf<PoiHit?>(null) }
    var nearOpen by remember { mutableStateOf(false) }
    var nearRun by remember { mutableIntStateOf(0) }
    var nearResult by remember { mutableStateOf<MapPoi.Nearest?>(null) }
    // Place search (F4): the panel, what was typed (kept while the map is open) and the place picked.
    var searchOpen by remember { mutableStateOf(false) }
    var searchQuery by remember { mutableStateOf("") }
    var searchHit by remember { mutableStateOf<SearchHit?>(null) }
    org.offark.app.platform.PlatformBackHandler(enabled = searchOpen) { searchOpen = false }
    val saved = ToolsData.marked?.let { it.lat to it.lon }
    val meGeo = remember(fix) { fix.let { f -> MapStyle.meGeoJson(f?.lat, f?.lon, f?.accuracyM) } }
    val pinMark = press ?: selPoi?.let { it.lat to it.lon }
    val pinsGeo = remember(pinMark, saved) { MapStyle.pinsGeoJson(pinMark, saved) }

    // ---- my points and routes (maps M2)
    var selected by remember { mutableStateOf(MyMap.pendingSelect.also { MyMap.pendingSelect = null }) }
    var selectedRoute by remember { mutableStateOf<String?>(null) }
    var moving by remember { mutableStateOf<String?>(null) }
    var layersOpen by remember { mutableStateOf(false) }
    var addOpen by remember { mutableStateOf(false) }
    var finishOpen by remember { mutableStateOf(false) }
    var recAsk by remember { mutableStateOf(false) }
    var followPending by remember { mutableStateOf<org.offark.app.maps.mine.MyRoute?>(null) }
    val notifNeeded = org.offark.app.kit.KitEngine.notificationPermissionNeeded() != null
    val askNotif = org.offark.app.kit.rememberNotificationPermissionRequest { TrackRecorder.start() }
    val askNotifFollow = org.offark.app.kit.rememberNotificationPermissionRequest { followPending?.let { org.offark.app.maps.mine.RouteFollow.follow(it) }; followPending = null }
    val followRoute: (org.offark.app.maps.mine.MyRoute) -> Unit = { r ->
        followPending = r
        val go = { MapZones.setGps(true); if (notifNeeded) askNotifFollow() else { org.offark.app.maps.mine.RouteFollow.follow(r); followPending = null } }
        if (perm == LocationPermission.NONE) { afterPermission = go; request() } else go()
    }
    val startFollowing: (String) -> Unit = { id -> MyMap.scope.launch { MyMap.route(id)?.let(followRoute) } }
    val startRecording: () -> Unit = {
        val go = { MapZones.setGps(true); if (notifNeeded) askNotif() else TrackRecorder.start() }
        if (perm == LocationPermission.NONE) { afterPermission = go; request() } else go()
    }
    // Tablón (F11): notices with a place, as markers in the same source as my points.
    LaunchedEffect(Unit) { if (org.offark.app.messages.Messages.available && !org.offark.app.messages.Messages.loaded) runCatching { org.offark.app.messages.Messages.load() } }
    val boardItems = org.offark.app.messages.Messages.board.toList()
    val boardMarks = remember(boardItems, MyMap.showBoard, org.offark.app.messages.Messages.boardHidden.toList()) {
        if (!MyMap.showBoard) emptyList() else org.offark.app.messages.Tablon.entries().mapNotNull { e ->
            val n = e.notice
            if (n.lat == null || n.lon == null) null else MyMapGeo.BoardMark(n.idHex, n.category.key, n.lat, n.lon, n.text.take(40))
        }
    }
    // Maps M2d: the point being dragged, drawn where the finger is until it is dropped
    var dragged by remember { mutableStateOf<Triple<String, Double, Double>?>(null) }
    val pointsGeo = remember(MyMap.version, MyMap.points, MyMap.planPoints, MyMap.showPoints, MyMap.showPlan, MyMap.hiddenTypes, boardMarks, dragged) {
        val d = dragged
        val mine = if (!MyMap.showPoints) emptyList() else if (d == null) MyMap.points else MyMap.points.map { if (it.id == d.first) it.copy(lat = d.second, lon = d.third) else it }
        MyMapGeo.points(mine, if (MyMap.showPlan) MyMap.planPoints else emptyList(), MyMap.hiddenTypes, boardMarks)
    }
    val dirLeg = Directions.shown
    val dirName = Directions.target?.let { stringResource(Res.string.dir_route_name, it.name) } ?: ""
    val routesGeo = remember(MyMap.routes, MyMap.routeLines, MyMap.showRoutes, dirLeg) {
        MyMapGeo.withDirections(
            if (MyMap.showRoutes) MyMapGeo.routes(MyMap.routes, MyMap.routeLines) else MyMapGeo.EMPTY,
            Directions.ROUTE_ID, dirName, dirLeg?.points(),
        )
    }
    val recGeo = remember(TrackRecorder.state) { MyMapGeo.recording(TrackRecorder.state?.segments) }
    // Until the GPS answers again, a fix of the last 2 minutes is good enough to point the way.
    val navFrom = fix ?: ToolsData.lastFix?.takeIf { MapZones.gpsOn && nowMillis() - it.timeMillis < 120_000 }
    val dirTarget = Directions.target
    val navGeo = remember(navFrom, MyMap.navTarget, dirTarget) {
        MyMap.navTarget?.let { MyMapGeo.nav(navFrom?.lat, navFrom?.lon, it) }
            // «Cómo llegar»: only the destination flag (the route itself is the line).
            ?: dirTarget?.let { MyMapGeo.nav(null, null, org.offark.app.maps.mine.NavTarget(it.name, it.lat, it.lon)) }
            ?: MyMapGeo.EMPTY
    }
    // «Cómo llegar» (F81)
    var dirOpen by remember { mutableStateOf(Directions.target != null && Directions.state !is Directions.State.Done) }
    val dirFollowing = org.offark.app.maps.mine.RouteFollow.state?.routeId == Directions.ROUTE_ID
    val dirWaiting = Directions.state == Directions.State.WaitingGps
    val dirScope = rememberCoroutineScope()
    LaunchedEffect(Directions.target, dirWaiting, navFrom != null) {
        if (dirWaiting) navFrom?.let { Directions.start(dirScope, it.lat, it.lon) }
    }
    LaunchedEffect(dirLeg) {
        if (dirLeg != null && dirOpen) {
            follow = false
            // The card covers the lower half: frame the route in the upper half.
            val south = dirLeg.lats.min(); val north = dirLeg.lats.max()
            val west = dirLeg.lons.min(); val east = dirLeg.lons.max(); val pad = (east - west) * 0.12 + 0.0005
            controller.fit(listOf(west - pad, south - (north - south) * 1.2 - 0.002, east + pad * 2.5, north + (north - south) * 0.2 + 0.0005))
        }
    }
    val dirPending = followPending?.id == Directions.ROUTE_ID
    LaunchedEffect(dirOpen, dirFollowing, dirPending) { if (!dirOpen && !dirFollowing && !dirPending) Directions.close() }
    LaunchedEffect(press, selected, selectedRoute, selPoi, nearOpen) {
        if (press != null || selected != null || selectedRoute != null || selPoi != null || nearOpen) dirOpen = false
    }
    val openDirections: (String, Double, Double) -> Unit = { name, lat, lon ->
        press = null; selected = null; selectedRoute = null; selPoi = null; nearOpen = false; layersOpen = false; addOpen = false
        Directions.open(Directions.Target(name, lat, lon)); dirOpen = true
        if (perm == LocationPermission.NONE) { afterPermission = {}; request() } else if (!MapZones.gpsOn) MapZones.setGps(true)
    }
    val myGeo = MyLayersGeo(pointsGeo, routesGeo, recGeo, navGeo, night = theme == AppTheme.NIGHT, halo = colors.pinHalo, poi = MapPoi.shown, relief = reliefLayers)
    LaunchedEffect(MyMap.pendingFit) { MyMap.pendingFit?.let { b -> follow = false; delay(300); controller.fit(b); MyMap.pendingFit = null } }
    val selPoint = selected?.let { MyMap.point(it) }
    val selNotice = selected?.takeIf { it.startsWith(MyMapGeo.BOARD_ID) }?.let { org.offark.app.messages.Tablon.entry(it.removePrefix(MyMapGeo.BOARD_ID)) }
    val selRoute = selectedRoute?.let { id -> MyMap.routes.firstOrNull { it.id == id } }
    val navigateTo: (NavTarget) -> Unit = { t ->
        MyMap.navTarget = t
        if (perm == LocationPermission.NONE) { afterPermission = {}; request() } else if (!MapZones.gpsOn) MapZones.setGps(true)
    }
    val cardOpen = dirOpen || press != null || selPoint != null || selNotice != null || selRoute != null || moving != null || selPoi != null || nearOpen || pick || searchOpen
    // "Lo más cercano": from my live position, else the last fix I had, else the centre of the map.
    val nearLang = AppSettings.effectiveLanguage
    LaunchedEffect(nearRun) {
        if (nearRun == 0) return@LaunchedEffect
        nearResult = null
        val live = fix
        val last = ToolsData.lastFix
        val (la, lo, from) = when {
            live != null -> Triple(live.lat, live.lon, MapPoi.From.GPS)
            last != null -> Triple(last.lat, last.lon, MapPoi.From.LAST_FIX)
            else -> Triple(camera.lat, camera.lon, MapPoi.From.MAP_CENTER)
        }
        nearResult = MapPoi.nearest(la, lo, from, nearLang)
    }

    Box(Modifier.fillMaxSize()) {
        if (style == null) CircularProgressIndicator(Modifier.align(Alignment.Center))
        else MapCanvas(
            style = style, initial = initial, controller = controller,
            meGeoJson = meGeo, pinsGeoJson = pinsGeo, my = myGeo,
            onCamera = { camera = it },
            onCameraIdle = { MapZones.saveCamera(it.lat, it.lon, it.zoom) },
            onLongPress = { lat, lon -> if (Directions.pickingStart) { Directions.start(dirScope, lat, lon); dirOpen = true } else if (moving == null && !pick) { press = lat to lon; selected = null; selectedRoute = null; selPoi = null; nearOpen = false } },
            onUserGesture = { follow = false },
            onPointDrag = { id, lat, lon, phase ->
                when (phase) {
                    org.offark.app.maps.DRAG_START -> if (MyMap.point(id) == null || moving != null || pick || Directions.pickingStart) false else {
                        dragged = Triple(id, lat, lon); press = null; selected = null; true
                    }
                    org.offark.app.maps.DRAG_MOVE -> { dragged = Triple(id, lat, lon); true }
                    org.offark.app.maps.DRAG_END -> {
                        MyMap.point(id)?.let { MyMap.upsertPoint(it.copy(lat = lat, lon = lon)) }
                        dragged = null; selected = id; true
                    }
                    else -> { dragged = null; true }
                }
            },
            onVisible = { visible = it },
            onTap = { kind, id ->
                if (moving == null && !pick) when (kind) {
                    "point" -> { selected = id; selectedRoute = null; press = null; selPoi = null; nearOpen = false; layersOpen = false; addOpen = false }
                    "route" -> if (id == Directions.ROUTE_ID) dirOpen = true else { selectedRoute = id; selected = null; press = null; selPoi = null; nearOpen = false; layersOpen = false; addOpen = false }
                    else -> { layersOpen = false; addOpen = false }
                }
            },
            onPoiTap = { p ->
                if (moving == null && !pick) { selPoi = p; selected = null; selectedRoute = null; press = null; nearOpen = false; layersOpen = false; addOpen = false }
            },
            modifier = Modifier.fillMaxSize(),
        )

        // "Missing zone": zoomed in past the world map where no installed zone has detail (non-blocking).
        val worldMax = (MapZones.visible.filter { it.world }.maxOfOrNull { it.maxZoom } ?: BUILTIN_WORLD_MAXZOOM)
        val covered = MapZones.visible.any { !it.world && covers(it.bbox, camera.lat, camera.lon) }
        var dismissed by remember { mutableStateOf(false) }
        if (camera.zoom <= worldMax + 1.0) dismissed = false
        val missing = !covered && !dismissed && camera.zoom > worldMax + 1.5 && !cardOpen

        // Top: GPS status
        val status: String? = when {
            !MapZones.gpsOn -> null
            perm == LocationPermission.NONE -> stringResource(Res.string.map_gps_perm)
            !gpsEnabled -> stringResource(Res.string.map_gps_disabled)
            fix == null -> stringResource(Res.string.map_searching)
            follow -> stringResource(Res.string.map_follow_on) + (fix?.accuracyM?.let { "  ·  ±${it.roundToInt()} m" } ?: "")
            else -> null
        }
        Column(Modifier.align(Alignment.TopStart).padding(10.dp).widthIn(max = 280.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (TrackRecorder.active) RecordingBar(onFinish = { finishOpen = true })
            MyMap.navTarget?.let { t -> NavBanner(t, navFrom, onStop = { MyMap.navTarget = null }) }
            if (!dirOpen) DirectionsBanner(onRecalc = { Directions.recalc(dirName) }, onOpen = { dirOpen = true })
            if (status != null) Text(
                status,
                style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.clip(RoundedCornerShape(10.dp)).background(MaterialTheme.colorScheme.surfaceContainer.copy(alpha = 0.92f))
                    .clickable(enabled = !gpsEnabled) { Device.openLocationSettings() }
                    .padding(horizontal = 10.dp, vertical = 6.dp),
            )
            if (missing) MissingZoneBanner(
                onAdd = { MapNav.zones(camera.lat, camera.lon) }, onDismiss = { dismissed = true },
                onDownload = { MapNav.download(camera.lat, camera.lon) },
            )
        }

        // Top end: zones + compass
        Column(Modifier.align(Alignment.TopEnd).padding(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            if (!pick && !searchOpen) MapButton(Res.drawable.ic_search, stringResource(Res.string.msearch_open)) {
                searchOpen = true; layersOpen = false; addOpen = false; nearOpen = false
                press = null; selected = null; selectedRoute = null; selPoi = null
            }
            if (!pick && !searchOpen) MapButton(Res.drawable.ic_layers, stringResource(Res.string.my_layers_title), active = layersOpen) { layersOpen = !layersOpen; addOpen = false }
            if (abs(camera.bearing) > 0.5 && abs(camera.bearing - 360) > 0.5) {
                MapButton(Res.drawable.ic_navigation, stringResource(Res.string.map_north), rotation = -camera.bearing.toFloat()) { controller.resetNorth() }
            }
        }

        // Bottom end: zoom + my position
        Column(
            Modifier.align(Alignment.BottomEnd).padding(end = 10.dp, bottom = if (cardOpen) 10.dp else 30.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp), horizontalAlignment = Alignment.End,
        ) {
            if (!cardOpen || pick) {
                // Record a route: its own button (owner feedback: hidden in the layers panel it was not found).
                if (!pick && org.offark.app.maps.mine.TrackPlatform.supported && !TrackRecorder.active)
                    MapButton(Res.drawable.ic_route, stringResource(Res.string.my_rec_start)) { layersOpen = false; addOpen = false; recAsk = true }
                if (!pick) MapButton(Res.drawable.ic_pin, stringResource(Res.string.my_add_title), active = addOpen) { addOpen = !addOpen; layersOpen = false }
                MapButton(Res.drawable.ic_plus, stringResource(Res.string.map_zoom_in)) { controller.zoomBy(1.0) }
                MapButton(Res.drawable.ic_minus, stringResource(Res.string.map_zoom_out)) { controller.zoomBy(-1.0) }
                MapButton(
                    Res.drawable.tool_gps, stringResource(Res.string.map_my_position),
                    active = MapZones.gpsOn, filled = MapZones.gpsOn && follow,
                ) {
                    when {
                        perm == LocationPermission.NONE -> request()
                        !MapZones.gpsOn -> { MapZones.setGps(true); follow = true }
                        follow -> { MapZones.setGps(false); follow = false }
                        else -> { follow = true; fix?.let { controller.moveTo(it.lat, it.lon, if (camera.zoom < 14) 15.0 else null) } }
                    }
                }
            }
        }

        // Bottom start: scale bar + OSM attribution (ODbL: always visible)
        Column(Modifier.align(Alignment.BottomStart).padding(start = 10.dp, bottom = 6.dp)) {
            if (!cardOpen) ScaleBar(camera)
            // Relief data (F5): its sources ask for attribution too, while it is drawn.
            val reliefOn = reliefZones.isNotEmpty() && (MapRelief.contours || MapRelief.shade)
            Text(
                if (reliefOn) OSM_ATTRIBUTION + "\n" + stringResource(Res.string.relief_attrib) else OSM_ATTRIBUTION,
                style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.padding(top = 4.dp).clip(RoundedCornerShape(6.dp))
                    .background(MaterialTheme.colorScheme.surfaceContainer.copy(alpha = 0.85f)).padding(horizontal = 6.dp, vertical = 2.dp),
            )
        }

        val cardMod = Modifier.align(Alignment.BottomCenter).padding(start = 10.dp, end = 10.dp, bottom = 34.dp)
        if (pick) PickOverlay(
            Modifier.align(Alignment.Center), Modifier.align(Alignment.BottomStart).padding(start = 10.dp, end = 66.dp, bottom = 34.dp),
            camera.lat, camera.lon,
            onCancel = { MapPick.cancel(); MapNav.back() },
            onPick = { MapPick.deliver(camera.lat, camera.lon); MapNav.back() },
        )
        selPoi?.let { p ->
            PoiCard(
                p, fix ?: ToolsData.lastFix, cardMod, onClose = { selPoi = null },
                onNavigate = { name -> navigateTo(NavTarget(name, p.lat, p.lon)); selPoi = null },
                onSave = { name -> MapNav.open(savePoiHref(p, name)); selPoi = null },
                label = searchHit?.takeIf { it.lat == p.lat && it.lon == p.lon }?.let { searchCardLabel(it) },
            )
        }
        if (nearOpen) NearestPanel(
            cardMod, nearResult, fromTime = (fix ?: ToolsData.lastFix)?.timeMillis,
            onClose = { nearOpen = false }, onAgain = { nearRun++ },
            onPick = { p -> nearOpen = false; selPoi = p; follow = false; controller.moveTo(p.lat, p.lon, if (camera.zoom < 15) 16.0 else null) },
        )
        val markedName = stringResource(Res.string.dir_here)
        press?.let { p ->
            PointCard(
                p.first, p.second, cardMod, onSave = { MapNav.open("tool:mapa?v=punto&lat=${Coords.fixed(p.first, 6)}&lon=${Coords.fixed(p.second, 6)}"); press = null },
                onDirections = if (Directions.supported) ({ openDirections(markedName, p.first, p.second) }) else null,
            ) { press = null }
        }
        if (dirOpen) DirectionsCard(
            cardMod,
            onGo = { Directions.followable(dirName)?.let(followRoute); dirOpen = false },
            onRetry = { Directions.retry() },
            onClose = { dirOpen = false },
            onFrom = { lat, lon -> Directions.start(dirScope, lat, lon) },
        )
        if (moving == null) selPoint?.let { p ->
            MyPointCard(
                p, fix ?: ToolsData.lastFix, cardMod, onClose = { selected = null },
                onNavigate = { navigateTo(NavTarget(p.name, p.lat, p.lon, p.id)); selected = null },
                onMove = { moving = p.id; controller.moveTo(p.lat, p.lon, if (camera.zoom < 15) 16.0 else null) },
                onDirections = if (Directions.supported) ({ openDirections(p.name, p.lat, p.lon) }) else null,
            )
        }
        selNotice?.let { e ->
            BoardMapCard(e, fix ?: ToolsData.lastFix, cardMod, onClose = { selected = null },
                onOpen = { selected = null; MapNav.open("tool:tablon?id=${e.notice.idHex}") })
        }
        selRoute?.let { r -> RouteCard(r, cardMod, onClose = { selectedRoute = null }, onFit = { if (r.bbox.size == 4) controller.fit(r.bbox) }, onFollow = { startFollowing(r.id) }) }
        moving?.let { id -> MoveOverlay(Modifier.align(Alignment.Center), cardMod, onCancel = { moving = null }) {
            MyMap.point(id)?.let { MyMap.upsertPoint(it.copy(lat = camera.lat, lon = camera.lon)) }
            moving = null; selected = id
        } }
        if (layersOpen) LayersPanel(
            Modifier.align(Alignment.TopEnd).padding(top = 66.dp, end = 10.dp, start = 10.dp, bottom = 20.dp), onClose = { layersOpen = false }, onRecord = startRecording,
            onNearest = { selPoi = null; press = null; selected = null; selectedRoute = null; nearOpen = true; nearRun++ },
        )
        if (searchOpen) {
            val from = fix ?: ToolsData.lastFix?.takeIf { MapZones.gpsOn && nowMillis() - it.timeMillis < 120_000 }
            SearchPanel(
                Modifier.align(Alignment.TopCenter).padding(10.dp), searchQuery, { searchQuery = it },
                fromLat = from?.lat ?: camera.lat, fromLon = from?.lon ?: camera.lon, fromGps = from != null,
                onClose = { searchOpen = false },
                onPick = { h ->
                    searchOpen = false; follow = false
                    press = null; selected = null; selectedRoute = null; selPoi = null; nearOpen = false; layersOpen = false; addOpen = false
                    when (h.source) {
                        HitSource.COORDS -> press = h.lat to h.lon
                        HitSource.MINE -> selected = h.pointId
                        else -> { searchHit = h; selPoi = PoiHit(h.kind, h.name.ifBlank { null }, h.lat, h.lon) }
                    }
                    controller.moveTo(h.lat, h.lon, searchZoom(h))
                },
            )
        }
        if (addOpen) AddPointMenu(
            Modifier.align(Alignment.BottomEnd).padding(end = 66.dp, bottom = 30.dp, start = 10.dp), hasFix = fix != null,
            onHere = {
                addOpen = false
                val f = fix
                MapNav.open(if (f != null) "tool:mapa?v=punto&lat=${Coords.fixed(f.lat, 6)}&lon=${Coords.fixed(f.lon, 6)}" else "tool:mapa?v=punto&gps=1")
            },
            onCenter = { addOpen = false; MapNav.open("tool:mapa?v=punto&lat=${Coords.fixed(camera.lat, 6)}&lon=${Coords.fixed(camera.lon, 6)}") },
            onTyped = { addOpen = false; MapNav.open("tool:mapa?v=punto") },
            onClose = { addOpen = false },
        )
    }
    if (recAsk) AlertDialog(
        onDismissRequest = { recAsk = false },
        title = { Text(stringResource(Res.string.my_rec_start)) },
        text = { Text(stringResource(Res.string.my_rec_ask_text), style = MaterialTheme.typography.bodyLarge) },
        confirmButton = { Button(onClick = { recAsk = false; startRecording() }) { Text(stringResource(Res.string.my_rec_ask_go)) } },
        dismissButton = { TextButton(onClick = { recAsk = false }) { Text(stringResource(Res.string.cancel)) } },
    )
    if (finishOpen) FinishRecordingDialog(
        onDone = { id -> finishOpen = false; if (id != null) { MyMap.setLayers(routes = true); selectedRoute = id } },
        onDismiss = { finishOpen = false },
    )
}

/** "Mover": a crosshair in the centre; the user pans the map under it and confirms. */
@Composable
private fun MoveOverlay(center: Modifier, bar: Modifier, onCancel: () -> Unit, onPlace: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    Canvas(center.size(44.dp)) {
        val c = Offset(size.width / 2, size.height / 2)
        for ((col, w) in listOf(cs.surface to 6f, cs.primary to 3f)) {
            drawLine(col, Offset(0f, c.y), Offset(size.width, c.y), w)
            drawLine(col, Offset(c.x, 0f), Offset(c.x, size.height), w)
        }
    }
    Card(
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = cs.surfaceContainer),
        modifier = bar.fillMaxWidth().widthIn(max = 520.dp).border(1.dp, cs.outlineVariant, RoundedCornerShape(16.dp)),
    ) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(stringResource(Res.string.my_move_hint), style = MaterialTheme.typography.bodyMedium)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TextButton(onClick = onCancel) { Text(stringResource(Res.string.cancel)) }
                Button(onClick = onPlace) { Text(stringResource(Res.string.my_move_here)) }
            }
        }
    }
}

const val OSM_ATTRIBUTION = "© OpenStreetMap contributors"

@Composable
private fun MissingZoneBanner(onAdd: () -> Unit, onDismiss: () -> Unit, onDownload: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    Column(
        Modifier.clip(RoundedCornerShape(12.dp)).background(cs.surfaceContainer.copy(alpha = 0.95f))
            .border(1.dp, cs.outlineVariant, RoundedCornerShape(12.dp)).padding(start = 12.dp, end = 4.dp, top = 6.dp, bottom = 4.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(Res.string.map_missing_title), style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
            Icon(
                painterResource(Res.drawable.ic_close), stringResource(Res.string.usb_close),
                modifier = Modifier.size(32.dp).clip(CircleShape).clickable(onClick = onDismiss).padding(6.dp),
            )
        }
        TextButton(onClick = onAdd) {
            Icon(painterResource(Res.drawable.ic_drive), null, modifier = Modifier.size(18.dp)); Spacer(Modifier.width(6.dp))
            Text(stringResource(Res.string.map_missing_add))
        }
        // "Descargar con internet": "Mi zona actual" around this point straight to the phone (MapDownload, no kit
        // folder needed). The map itself never connects; only the kit engine does, when the user starts it.
        TextButton(onClick = onDownload) {
            Icon(painterResource(Res.drawable.ic_download), null, modifier = Modifier.size(18.dp)); Spacer(Modifier.width(6.dp))
            Text(stringResource(Res.string.kitui_map_download))
        }
    }
}

private fun initialCamera(): MapCamera {
    MapNav.pendingFit?.let { b -> MapNav.pendingFit = null; return fitCamera(b) }
    MyMap.pendingFocus?.let { (lat, lon) ->
        MyMap.pendingFocus = null
        val z = MapZones.savedCamera()?.third?.coerceAtLeast(14.0) ?: 15.0
        return MapCamera(lat, lon, z, 0.0)
    }
    MyMap.pendingFit?.let { b -> MyMap.pendingFit = null; return fitCamera(b) }
    MapZones.savedCamera()?.let { (lat, lon, z) -> return MapCamera(lat, lon, z, 0.0) }
    val zone = MapZone.drawOrder(MapZones.zones).lastOrNull { !it.world } ?: MapZones.zones.firstOrNull()
    return zone?.bbox?.takeIf { it.size == 4 }?.let(::fitCamera) ?: MapCamera(40.0, -3.7, 2.0, 0.0)
}

/** Camera that shows [b] (minLon, minLat, maxLon, maxLat) on a ~360 dp wide screen. */
private fun fitCamera(b: List<Double>): MapCamera {
    val dLon = (b[2] - b[0]).coerceAtLeast(0.001)
    val z = (ln(360.0 * 360.0 / (dLon * 512.0)) / ln(2.0)).coerceIn(1.0, 15.0)
    return MapCamera((b[1] + b[3]) / 2, (b[0] + b[2]) / 2, z, 0.0)
}

@Composable
private fun MapButton(icon: DrawableResource, label: String, rotation: Float = 0f, active: Boolean = false, filled: Boolean = false, onClick: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    Box(
        Modifier.size(48.dp).clip(CircleShape)
            .background(if (filled) cs.primary else cs.surfaceContainer.copy(alpha = 0.95f))
            .border(1.dp, cs.outlineVariant, CircleShape)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            painterResource(icon), label,
            tint = when { filled -> cs.onPrimary; active -> cs.primary; else -> cs.onSurface },
            modifier = Modifier.size(24.dp).rotate(rotation),
        )
    }
}

@Composable
private fun ScaleBar(c: MapCamera) {
    val (m, w) = remember((c.lat * 100).roundToInt(), (c.zoom * 50).roundToInt()) { MapMath.scaleBar(c.lat, c.zoom) }
    val color = MaterialTheme.colorScheme.onSurface
    val halo = MaterialTheme.colorScheme.surface
    Column(
        Modifier.clip(RoundedCornerShape(6.dp)).background(MaterialTheme.colorScheme.surfaceContainer.copy(alpha = 0.75f))
            .padding(horizontal = 6.dp, vertical = 3.dp),
    ) {
        Text(MapMath.formatScale(m), style = MaterialTheme.typography.labelMedium, color = color)
        Canvas(Modifier.width(w.dp).height(6.dp)) {
            val y = size.height - 1.5f
            for ((col, sw) in listOf(halo to 5f, color to 2.5f)) {
                drawLine(col, Offset(0f, y), Offset(size.width, y), sw, StrokeCap.Square)
                drawLine(col, Offset(0f, 0f), Offset(0f, y), sw, StrokeCap.Square)
                drawLine(col, Offset(size.width, 0f), Offset(size.width, y), sw, StrokeCap.Square)
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PointCard(lat: Double, lon: Double, modifier: Modifier, onSave: () -> Unit, onDirections: (() -> Unit)? = null, onClose: () -> Unit) {
    val clipboard = LocalClipboardManager.current
    var info by remember(lat, lon) { mutableStateOf<String?>(null) }
    val utm = Coords.toUtm(lat, lon)?.format()
    val text = Coords.toDecimal(lat, lon) + (utm?.let { " ($it)" } ?: "")
    val title = stringResource(Res.string.map_point)
    val copied = stringResource(Res.string.form_copied)
    val marked = stringResource(Res.string.map_marked)
    Card(
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
        modifier = modifier.fillMaxWidth().widthIn(max = 520.dp).border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(16.dp)),
    ) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(title, style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                Icon(
                    painterResource(Res.drawable.ic_close), stringResource(Res.string.usb_close),
                    modifier = Modifier.size(32.dp).clip(CircleShape).clickable(onClick = onClose).padding(4.dp),
                )
            }
            Text(Coords.toDecimal(lat, lon), style = MaterialTheme.typography.titleMedium, fontFamily = FontFamily.Monospace)
            Text(Coords.toDms(lat, true) + "  " + Coords.toDms(lon, false), style = MaterialTheme.typography.bodyMedium, fontFamily = FontFamily.Monospace)
            Text("UTM " + (utm ?: stringResource(Res.string.fmt_utm_polar)), style = MaterialTheme.typography.bodyMedium, fontFamily = FontFamily.Monospace)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = onSave) {
                    Icon(painterResource(Res.drawable.ic_plus), null, modifier = Modifier.size(18.dp)); Text("  " + stringResource(Res.string.my_save_as_point))
                }
                onDirections?.let { go ->
                    OutlinedButton(onClick = go) {
                        Icon(painterResource(Res.drawable.ic_route), null, modifier = Modifier.size(18.dp)); Text("  " + stringResource(Res.string.dir_button))
                    }
                }
                OutlinedButton(onClick = { clipboard.setText(AnnotatedString(text)); info = copied }) {
                    Icon(painterResource(Res.drawable.ic_copy), null, modifier = Modifier.size(18.dp)); Text("  " + stringResource(Res.string.gps_copy))
                }
                OutlinedButton(onClick = { shareText(title, text) }) {
                    Icon(painterResource(Res.drawable.ic_share), null, modifier = Modifier.size(18.dp)); Text("  " + stringResource(Res.string.gps_share))
                }
                OutlinedButton(onClick = { ToolsData.mark(lat, lon); info = marked }) {
                    Icon(painterResource(Res.drawable.ic_pin), null, modifier = Modifier.size(18.dp)); Text("  " + stringResource(Res.string.map_mark_return))
                }
            }
            info?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.primary) }
        }
    }
    LaunchedEffect(info) { if (info != null) { delay(4000); info = null } }
}

@Composable
private fun EmptyState() {
    ToolColumn {
        NoteCard(stringResource(Res.string.map_empty_text), title = stringResource(Res.string.map_empty_title), icon = Res.drawable.ic_map)
        Button(onClick = { MapNav.zones() }, modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp)) {
            Icon(painterResource(Res.drawable.ic_layers), null, modifier = Modifier.size(20.dp)); Spacer(Modifier.width(8.dp))
            Text(stringResource(Res.string.map_open_zones))
        }
        Text(OSM_ATTRIBUTION, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

// ---------------------------------------------------------------------------
// Zones
// ---------------------------------------------------------------------------
@Composable
private fun ZonesScreen(lat: Double?, lon: Double?) {
    val lang = AppSettings.effectiveLanguage
    val scope = rememberCoroutineScope()
    val refresh: () -> Unit = { scope.launch { DriveState.refresh() } }
    LaunchedEffect(Unit) { DriveState.refresh() }
    ObserveDriveChanges(refresh)
    val pickDrive = rememberDriveFolderPicker { chosen -> if (chosen) refresh() }
    val pickFile = rememberPmtilesPicker { token, name, size -> MapZones.importFromFile(token, name, size) }
    val free by produceState(-1L, MapZones.version, MapZones.imports.size) { value = MapStore.freeBytes() }
    val volumes by produceState(emptyList<MapVolume>(), MapZones.version, MapZones.imports.size) { value = MapStore.volumes() }
    val hasCard = volumes.any { it.removable } || (MapZones.zones + MapZones.relief).any { it.onCard } || MapZones.away.isNotEmpty()
    var toDelete by remember { mutableStateOf<MapZone?>(null) }
    val status = DriveState.status
    val driveZones = if (status == DriveStatus.READY) DriveState.manifest?.items?.filter { it.type == "pmtiles" }.orEmpty() else emptyList()
    // Map zones (most detailed first), then the relief zones (F5).
    val phone = MapZone.drawOrder(MapZones.zones).reversed() + MapZone.reliefOrder(MapZones.relief)

    ToolColumn {
        Text(stringResource(Res.string.map_zones_title), style = MaterialTheme.typography.headlineSmall)
        Text(stringResource(Res.string.map_zones_intro), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (free >= 0) Text(stringResource(Res.string.map_free, formatBytes(free, lang)), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)

        // Owner feedback (18 nov 2026): the map of my area straight to the phone, without a kit folder.
        DownloadMyZoneCard(lat, lon)
        // With a memory card in: where new zones (downloads and copies from the drive) go.
        VolumeChooser(volumes, MapZones.target.takeIf { t -> volumes.any { it.id == t } } ?: INTERNAL_VOLUME, lang) { MapZones.chooseTarget(it) }

        MapZones.imports.values.forEach { job ->
            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer), modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(job.title, style = MaterialTheme.typography.titleMedium)
                    Text(
                        stringResource(Res.string.map_copying, (job.progress * 100).toInt()) + if (job.size > 0) "  ·  " + formatBytes(job.size, lang) else "",
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    LinearProgressIndicator(progress = { job.progress }, modifier = Modifier.fillMaxWidth())
                    TextButton(onClick = { MapZones.cancel(job.key) }) { Text(stringResource(Res.string.cancel)) }
                }
            }
        }
        MapZones.lastOutcome?.let { (_, r) -> OutcomeNote(r) }

        // Came from the "missing zone" banner: first, the drive zones that cover that place.
        if (lat != null && lon != null) {
            SectionLabel(stringResource(Res.string.map_here_title) + "  ·  " + Coords.toDecimal(lat, lon, 3))
            val here = driveZones.filter { covers(it.bbox, lat, lon) && !MapMath.isWorld(it.bbox) }
            when {
                status != DriveStatus.READY -> Text(stringResource(Res.string.map_drive_pick), style = MaterialTheme.typography.bodyMedium)
                here.isEmpty() -> NoteCard(stringResource(Res.string.map_here_none), warning = true)
                else -> here.forEach { DriveZoneCard(it) }
            }
            HorizontalDivider()
        }

        SectionLabel(stringResource(Res.string.map_zones_phone))
        if (MapStore.builtinWorldUrl != null) Text(stringResource(Res.string.map_builtin_world), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (phone.isEmpty()) Text(stringResource(Res.string.map_zones_phone_none), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        phone.forEach { z -> PhoneZoneCard(z, showVolume = hasCard, onDelete = { toDelete = z }) }
        if (MapZones.away.isNotEmpty()) {
            SectionLabel(stringResource(Res.string.map_zones_away))
            Text(stringResource(Res.string.map_zones_away_text), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            MapZones.away.forEach { z ->
                Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer), modifier = Modifier.fillMaxWidth()) {
                    Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(painterResource(Res.drawable.ic_drive), null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(26.dp))
                        Spacer(Modifier.width(10.dp))
                        Column(Modifier.weight(1f)) {
                            Text(z.title, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            Text(formatBytes(z.size, lang) + "  ·  " + stringResource(Res.string.map_zone_on_card), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
        }

        SectionLabel(stringResource(Res.string.map_zones_drive))
        when (status) {
            DriveStatus.LOADING -> LinearProgressIndicator(Modifier.fillMaxWidth())
            DriveStatus.READY -> {
                if (driveZones.isEmpty()) Text(stringResource(Res.string.map_zones_drive_none), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                driveZones.forEach { DriveZoneCard(it) }
                if (MapZones.zones.none { it.world } && driveZones.any { MapMath.isWorld(it.bbox) } && driveZones.size > 1)
                    Text(stringResource(Res.string.map_world_hint), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.tertiary)
            }
            DriveStatus.UNAVAILABLE -> {
                NoteCard(stringResource(Res.string.map_drive_gone), warning = true)
                OutlinedButton(onClick = pickDrive) { Text(stringResource(Res.string.usb_choose_other)) }
            }
            else -> {
                NoteCard(stringResource(Res.string.map_drive_pick), icon = Res.drawable.ic_drive)
                Button(onClick = pickDrive, modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp)) { Text(stringResource(Res.string.usb_choose)) }
            }
        }
        HorizontalDivider()
        OutlinedButton(onClick = pickFile, modifier = Modifier.fillMaxWidth()) {
            Icon(painterResource(Res.drawable.ic_file), null, modifier = Modifier.size(18.dp)); Spacer(Modifier.width(8.dp))
            Text(stringResource(Res.string.map_import_file))
        }
        Text(OSM_ATTRIBUTION + " · ODbL 1.0 · Protomaps", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }

    toDelete?.let { z ->
        AlertDialog(
            onDismissRequest = { toDelete = null },
            title = { Text(stringResource(Res.string.map_zone_delete_title)) },
            text = { Text(stringResource(Res.string.map_zone_delete_text, z.title, formatBytes(z.size, lang))) },
            confirmButton = { Button(onClick = { MapZones.delete(z); toDelete = null }) { Text(stringResource(Res.string.delete)) } },
            dismissButton = { TextButton(onClick = { toDelete = null }) { Text(stringResource(Res.string.cancel)) } },
        )
    }
}

@Composable
private fun DownloadMyZoneCard(lat: Double?, lon: Double?) {
    val dl by org.offark.app.kit.MapDownload.state.collectAsState()
    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer), modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(stringResource(Res.string.mapdl_zones_text), style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onPrimaryContainer)
            if (dl.phase != org.offark.app.kit.KitPhase.IDLE && dl.phase != org.offark.app.kit.KitPhase.FINISHED) {
                val pct = if (dl.totalBytes > 0) "${(dl.doneBytes * 100 / dl.totalBytes).coerceIn(0, 100)} %" else "…"
                Text(stringResource(Res.string.mapdl_progress_title) + " · " + pct, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onPrimaryContainer)
            }
            Button(onClick = { MapNav.download(lat, lon) }, modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp)) {
                Icon(painterResource(Res.drawable.ic_download), null, modifier = Modifier.size(20.dp)); Spacer(Modifier.width(8.dp))
                Text(stringResource(Res.string.mapdl_zones_button))
            }
        }
    }
}

@Composable
private fun SectionLabel(text: String) = Text(text, style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(top = 6.dp))

@Composable
private fun OutcomeNote(r: ImportOutcome) {
    val lang = AppSettings.effectiveLanguage
    var text by remember(r) { mutableStateOf("") }
    LaunchedEffect(r) {
        text = when (r) {
            is ImportOutcome.Done -> getString(Res.string.map_import_done, r.zone.title)
            is ImportOutcome.NoSpace -> getString(Res.string.map_import_nospace, formatBytes(r.needed, lang), formatBytes(r.free, lang))
            ImportOutcome.HashMismatch -> getString(Res.string.map_import_hash)
            ImportOutcome.NotPmtiles -> getString(Res.string.map_import_bad)
            ImportOutcome.Cancelled -> getString(Res.string.map_import_cancelled)
            is ImportOutcome.Failed -> getString(Res.string.map_import_failed) +
                (org.offark.app.ui.UserErrors.kind(r.reason).takeIf { it != org.offark.app.ui.ErrorKind.OTHER }
                    ?.let { " " + getString(org.offark.app.ui.errorKindText(it)) } ?: "")
        }
    }
    if (text.isEmpty()) return
    NoteCard(text, warning = r !is ImportOutcome.Done && r !is ImportOutcome.Cancelled) {
        if (r is ImportOutcome.NoSpace) TextButton(onClick = { UsbDrive.requestSpace(r.needed) }) { Text(stringResource(Res.string.usb_free_space)) }
        if (r is ImportOutcome.Failed) org.offark.app.ui.MoreInfo(r.reason)
    }
}

private fun zoneMeta(size: String, minZ: Int, maxZ: Int, date: String, dateFmt: (String) -> String) =
    listOfNotNull(size, if (maxZ > 0) "zoom $minZ–$maxZ" else null, date.takeIf { it.isNotBlank() }?.let(dateFmt)).joinToString("  ·  ")

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PhoneZoneCard(z: MapZone, showVolume: Boolean, onDelete: () -> Unit) {
    val lang = AppSettings.effectiveLanguage
    // The card's second line says when it is relief.
    val title = localZoneTitle(z.id, z.title)
    val datePrefix = stringResource(Res.string.map_zone_date, "")
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
        modifier = Modifier.fillMaxWidth().border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(12.dp)),
    ) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    painterResource(if (z.isRelief) Res.drawable.ic_mountain else if (z.world) Res.drawable.ic_globe else Res.drawable.ic_map), null,
                    tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(26.dp),
                )
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    Text(title, style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    if (z.isRelief) Text(stringResource(Res.string.map_zone_relief), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.tertiary)
                    Text(
                        zoneMeta(formatBytes(z.size, lang), z.minZoom, z.maxZoom, z.date) { datePrefix.trimEnd() + " " + it },
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    if (showVolume) Text(
                        stringResource(if (z.onCard) Res.string.map_zone_on_card else Res.string.map_zone_on_phone),
                        style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary,
                    )
                    if (z.world && title != stringResource(Res.string.map_zone_world)) Text(stringResource(Res.string.map_zone_world), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.tertiary)
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(Res.string.map_zone_visible), style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                Switch(checked = z.id !in MapZones.hidden, onCheckedChange = { MapZones.setHidden(z.id, !it) })
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (z.bbox.size == 4) OutlinedButton(onClick = { MapZones.setHidden(z.id, false); MapNav.pendingFit = z.bbox; MapNav.back() }) {
                    Icon(painterResource(Res.drawable.ic_eye), null, modifier = Modifier.size(18.dp)); Text("  " + stringResource(Res.string.map_zone_view))
                }
                TextButton(onClick = onDelete) {
                    Icon(painterResource(Res.drawable.ic_trash), null, modifier = Modifier.size(18.dp)); Text("  " + stringResource(Res.string.delete))
                }
            }
            // Relief (F5): a map zone without its relief can get it with internet (only the relief is downloaded).
            if (!z.isRelief && !z.world && z.bbox.size == 4 && MapDownload.supported &&
                MapZones.relief.none { it.id == ReliefData.nameFor(z.id) } &&
                org.offark.app.kit.KitPlanner.RELIEF_MAX_KM2 >= org.offark.app.kit.KitSizes.areaKm2(z.bbox)
            ) {
                val busy = MapDownload.state.collectAsState().value.active || org.offark.app.kit.KitEngine.state.collectAsState().value.active
                OutlinedButton(
                    enabled = !busy,
                    onClick = {
                        val kz = KitZone(z.id, z.title, z.bbox, z.maxZoom)
                        MapNav.download()
                        // Not a composition scope: this screen leaves right now and would cancel the download.
                        org.offark.app.ui.appScope.launch { MapDownload.prepare(kz, alsoToKit = false, volume = MapZones.targetNow(), map = false, relief = true) }
                    },
                ) {
                    Icon(painterResource(Res.drawable.ic_mountain), null, modifier = Modifier.size(18.dp))
                    Text("  " + stringResource(Res.string.map_zone_add_relief, formatBytes(ReliefData.estimateBytes(z.bbox), lang)))
                }
            }
        }
    }
}

/**
 * A zone's name in the app language: catalogue zones (and the basic world) by their id (owner, 29 nov 2026),
 * others by their own title, without the Spanish " (relieve)" the download gave a relief zone's title.
 */
@Composable
private fun localZoneTitle(id: String, title: String): String {
    val lang = AppSettings.effectiveLanguage
    val catalog by produceState<org.offark.app.kit.KitCatalog?>(null) { value = runCatching { org.offark.app.kit.KitCatalogs.bundled() }.getOrNull() }
    return catalog?.regionTitle(id.removeSuffix(org.offark.app.kit.KitManifest.RELIEF_SUFFIX), lang)
        ?: title.removeSuffix(org.offark.app.kit.KitPlanner.RELIEF_TAG)
}

@Composable
private fun DriveZoneCard(item: DriveItem) {
    val lang = AppSettings.effectiveLanguage
    val id = MapZone.idFor(item.fileName)
    val installed = (MapZones.zones + MapZones.relief).firstOrNull { it.id == id }
    val same = installed != null && installed.size == item.size && (item.sha256 == null || installed.sha256 == null || installed.sha256.equals(item.sha256, true))
    val busy = MapZones.imports.containsKey("usb:" + item.path)
    val datePrefix = stringResource(Res.string.map_zone_date, "")
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
            val relief = org.offark.app.maps.relief.ReliefData.isReliefName(id)
            Icon(
                painterResource(if (relief) Res.drawable.ic_mountain else if (MapMath.isWorld(item.bbox)) Res.drawable.ic_globe else Res.drawable.ic_map), null,
                tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(26.dp),
            )
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                val name = localZoneTitle(id, item.displayTitle)
                Text(
                    if (relief) stringResource(Res.string.kitui_relief_of, name) else name,
                    style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis,
                )
                Text(
                    zoneMeta(formatBytes(item.size, lang), item.minzoom, item.maxzoom, item.date) { datePrefix.trimEnd() + " " + it },
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (same) Text(stringResource(Res.string.map_zone_installed), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
            }
            Spacer(Modifier.width(8.dp))
            if (!same) Button(onClick = { MapZones.importFromDrive(item) }, enabled = !busy) {
                Icon(painterResource(Res.drawable.ic_download), null, modifier = Modifier.size(16.dp)); Spacer(Modifier.width(6.dp))
                Text(stringResource(if (installed != null) Res.string.map_zone_update else Res.string.map_zone_copy))
            }
        }
    }
}
