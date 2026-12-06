package org.offark.app.maps.mine

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.offark.app.data.PlanStore
import org.offark.app.platform.KeyValueStore
import org.offark.app.platform.SecurePlanStore
import org.offark.app.platform.nowMillis
import kotlin.random.Random

/** Production store: the encrypted "Mi plan" store (AES-256-GCM, Keystore key; wiped by "Borrar mis datos"). */
object SecurePlanDocs : SecretDocs {
    override suspend fun read(id: String) = SecurePlanStore.read(id)
    override suspend fun write(id: String, text: String) = SecurePlanStore.write(id, text)
    override suspend fun delete(id: String) = SecurePlanStore.delete(id)
}

/** Where "Navegar" points to: one of my points (or a Mi plan point) or a bare coordinate. */
data class NavTarget(val name: String, val lat: Double, val lon: Double, val pointId: String? = null)

/**
 * App-wide state of my points and routes (Compose state, observed by the map and the list).
 * Writes go through one lock and run in an app scope, so leaving a screen never loses a save.
 */
object MyMap {
    internal var repo = MyMapRepo(SecurePlanDocs)
    private val lock = Mutex()
    internal val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    var loaded by mutableStateOf(false); private set
    var points by mutableStateOf<List<MyPoint>>(emptyList()); private set
    var routes by mutableStateOf<List<RouteMeta>>(emptyList()); private set
    /** Route geometry for drawing (simplified), by id. */
    var routeLines by mutableStateOf<Map<String, List<List<TrackPt>>>>(emptyMap()); private set
    /** Meeting points and destinations of "Mi plan" that have coordinates (read-only). */
    var planPoints by mutableStateOf<List<MyPoint>>(emptyList()); private set
    /** Bumped on every change, for cheap remember() keys. */
    var version by mutableIntStateOf(0); private set

    var navTarget by mutableStateOf<NavTarget?>(null)

    // Layers (not personal: plain preferences)
    private const val KEY_LAYERS = "map.layers"
    private val layerPrefs = (KeyValueStore.get(KEY_LAYERS) ?: "points,routes,plan").split(',').toSet()
    var showPoints by mutableStateOf("points" in layerPrefs); private set
    var showRoutes by mutableStateOf("routes" in layerPrefs); private set
    var showPlan by mutableStateOf("plan" in layerPrefs); private set
    /** Notices of the Tablón with a place (F11), on by default. */
    var showBoard by mutableStateOf(KeyValueStore.get("map.board") != "0"); private set
    fun updateShowBoard(on: Boolean) { showBoard = on; KeyValueStore.put("map.board", if (on) "1" else "0") }
    /** Types hidden on the map (filter of the layers panel). */
    var hiddenTypes by mutableStateOf<Set<String>>(emptySet()); private set

    fun setLayers(points: Boolean = showPoints, routes: Boolean = showRoutes, plan: Boolean = showPlan) {
        showPoints = points; showRoutes = routes; showPlan = plan
        KeyValueStore.put(KEY_LAYERS, listOfNotNull("points".takeIf { points }, "routes".takeIf { routes }, "plan".takeIf { plan }).joinToString(",").ifEmpty { "none" })
    }

    fun toggleType(key: String) { hiddenTypes = if (key in hiddenTypes) hiddenTypes - key else hiddenTypes + key }

    /** Asked by the map: open centred on this point, with its card. */
    var pendingFocus: Pair<Double, Double>? = null
    var pendingSelect: String? = null
    /** Frame this bbox on the map (after an import, or "go to" a route); observed by the map. */
    var pendingFit by mutableStateOf<List<Double>?>(null)

    fun newId(): String = nowMillis().toString(36) + Random.nextInt(0, 36 * 36 * 36).toString(36).padStart(3, '0')

    suspend fun ensureLoaded() {
        if (loaded) return
        lock.withLock {
            if (loaded) return
            points = repo.loadPoints()
            routes = repo.loadRouteIndex()
            routeLines = routes.mapNotNull { m -> repo.loadRoute(m.id)?.let { m.id to drawable(it) } }.toMap()
            loaded = true
            version++
        }
        TrackRecorder.restore()
    }

    private fun drawable(r: MyRoute) = r.segments.map { RouteMath.simplify(it, if (it.size > 2000) 8.0 else 3.0) }

    suspend fun refreshPlanPoints(labels: Map<String, String>, fallback: String) {
        planPoints = PlanPoints.extract(PlanStore.load(PlanPoints.MEETING_PLAN), PlanStore.load(PlanPoints.FAMILY_PLAN), labels, fallback)
        version++
    }

    fun point(id: String): MyPoint? = points.firstOrNull { it.id == id } ?: planPoints.firstOrNull { it.id == id }

    private fun launchLocked(block: suspend () -> Unit) = scope.launch { lock.withLock { block() }; version++ }

    fun upsertPoint(p: MyPoint) {
        points = points.filter { it.id != p.id } + p
        val snapshot = points
        launchLocked { repo.savePoints(snapshot) }
    }

    fun deletePoint(id: String) {
        points = points.filter { it.id != id }
        if (navTarget?.pointId == id) navTarget = null
        val snapshot = points
        launchLocked { repo.savePoints(snapshot) }
    }

    fun addPoints(ps: List<MyPoint>) {
        if (ps.isEmpty()) return
        points = points + ps
        val snapshot = points
        launchLocked { repo.savePoints(snapshot) }
    }

    suspend fun route(id: String): MyRoute? = lock.withLock { repo.loadRoute(id) }

    fun saveRoute(r: MyRoute) {
        routeLines = routeLines + (r.id to drawable(r))
        routes = routes.filter { it.id != r.id } + r.meta()
        launchLocked { routes = repo.saveRoute(r) }
    }

    fun updateRoute(id: String, name: String, note: String, planRoute: Boolean) {
        routes = routes.map { if (it.id == id) it.copy(name = name, note = note, planRoute = planRoute) else it }
        launchLocked { routes = repo.updateRoute(id, name, note, planRoute) }
    }

    fun deleteRoute(id: String) {
        routes = routes.filter { it.id != id }
        routeLines = routeLines - id
        launchLocked { routes = repo.deleteRoute(id) }
    }

    /** Recording in progress (encrypted like the rest). */
    internal suspend fun saveRecording(r: RecordingState?, stillCurrent: () -> Boolean = { true }) =
        lock.withLock { if (stillCurrent()) repo.saveRecording(r) }
    internal suspend fun loadRecording() = lock.withLock { repo.loadRecording() }

    /**
     * Imports a parsed GPX: each track becomes a route; waypoints become my points if [waypointsAsPoints].
     * Returns (routes, points) added.
     */
    fun importGpx(data: GpxData, fileName: String, waypointsAsPoints: Boolean): Pair<Int, Int> {
        val now = nowMillis()
        val base = data.name.ifBlank { fileName.substringBeforeLast('.') }.ifBlank { "GPX" }
        var nr = 0
        data.tracks.forEachIndexed { i, t ->
            val name = t.name.ifBlank { if (data.tracks.size > 1) "$base ${i + 1}" else base }
            saveRoute(MyRoute(newId(), name, t.segments, t.desc, now, "gpx")); nr++
        }
        val pts = if (waypointsAsPoints) data.waypoints.map { w ->
            MyPoint(newId(), w.name.ifBlank { base }, Gpx.typeOf(w).key, w.lat, w.lon, w.desc, if (w.time > 0) w.time else now)
        } else emptyList()
        addPoints(pts)
        return nr to pts.size
    }

    /**
     * A GPX received from another phone (F36 "Mis cosas"): its tracks and waypoints are added marked as
     * received from [from] ([ReceivedGpx]), so they never mix silently with mine. Loads the stored
     * points first (saving before loading would overwrite them). Returns (routes, points) added.
     */
    suspend fun importReceived(data: GpxData, fileName: String, from: String): Pair<Int, Int> {
        ensureLoaded()
        val (rs, ps) = ReceivedGpx.build(data, fileName, from, nowMillis(), ::newId)
        rs.forEach { saveRoute(it) }
        addPoints(ps)
        return rs.size to ps.size
    }

    /** "Borrar mis datos": the files are already gone (SecurePlanStore.deleteAll); stop recording, drop memory. */
    suspend fun forget() {
        TrackRecorder.forget()
        lock.withLock { runCatching { repo.wipe() } }
        points = emptyList(); routes = emptyList(); routeLines = emptyMap(); planPoints = emptyList()
        navTarget = null; pendingFocus = null; pendingSelect = null; pendingFit = null
        hiddenTypes = emptySet()
        version++
    }
}

/** Received GPX -> routes and points marked with who sent them (pure, unit-tested). */
object ReceivedGpx {
    const val ORIGIN = "recv"
    private const val MAX_FROM = 60

    /** The sender's name as stored: one line, trimmed, at most 60 characters; "?" if empty. */
    fun cleanFrom(raw: String): String =
        raw.map { if (it < ' ' || it == '\u007f') ' ' else it }.joinToString("").replace(Regex("\\s+"), " ").trim().take(MAX_FROM).ifEmpty { "?" }

    fun build(data: GpxData, fileName: String, from: String, now: Long, newId: () -> String): Pair<List<MyRoute>, List<MyPoint>> {
        val who = cleanFrom(from)
        val base = data.name.ifBlank { fileName.substringBeforeLast('.') }.ifBlank { "GPX" }.take(80)
        val routes = data.tracks.mapIndexed { i, t ->
            val name = t.name.ifBlank { if (data.tracks.size > 1) "$base ${i + 1}" else base }.take(80)
            MyRoute(newId(), name, t.segments, t.desc.take(2000), now, ORIGIN, planRoute = false, from = who)
        }
        val points = data.waypoints.map { w ->
            MyPoint(newId(), w.name.ifBlank { base }.take(80), Gpx.typeOf(w).key, w.lat, w.lon, w.desc.take(2000), if (w.time > 0) w.time else now, from = who)
        }
        return routes to points
    }
}
