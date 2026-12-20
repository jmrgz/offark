package org.offark.app.maps.route

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.offark.app.maps.MapZone
import org.offark.app.maps.MapZones
import org.offark.app.maps.mine.MyRoute
import org.offark.app.maps.mine.RouteFollow
import org.offark.app.maps.mine.TrackPt
import org.offark.app.maps.poi.PoiFiles
import org.offark.app.maps.poi.PoiTiles
import org.offark.app.tools.algo.Coords
import kotlin.coroutines.coroutineContext

/**
 * F81 «Cómo llegar»: a walking route over the ways of the downloaded maps (z15 detail), plus rough bike and car
 * times (their own routes, one-way streets respected, but no turn bans or signs: the card says so). The walking
 * route can be followed with «Seguir esta ruta» (RouteFollow) and recalculated from where one is.
 */
object Directions {
    const val ROUTE_ID = "directions"
    /** Blocks kept in memory between searches (~50 B per node). */
    private const val KEEP_NODES = 1_200_000
    /** Free-flow car times times this: junctions, traffic lights, finding a spot. */
    private const val CAR_DELAY = 1.3

    val supported: Boolean get() = RouteStore.supported && PoiFiles.supported

    data class Target(val name: String, val lat: Double, val lon: Double)

    class Leg(val mode: TravelMode, val lats: DoubleArray, val lons: DoubleArray, val metres: Double, val seconds: Double) {
        fun points(): List<TrackPt> = lats.indices.map { TrackPt(lats[it], lons[it]) }
    }

    enum class Problem { NO_ZONE, NO_ZONE_TARGET, NO_DETAIL, NO_ROAD, NOT_FOUND, TOO_BIG, ERROR }

    sealed interface State {
        data object WaitingGps : State
        data class Working(val built: Int) : State
        class Done(val foot: Leg, val bike: Leg?, val car: Leg?) : State
        data class Failed(val problem: Problem) : State
    }

    var target by mutableStateOf<Target?>(null); private set
    var state by mutableStateOf<State?>(null); private set
    /** The walking route on the map (kept while it is being followed, after the card is closed). */
    val shown: Leg? get() = (state as? State.Done)?.foot

    private val lock = Mutex()
    private var net: RoadNet? = null
    private var netKey = ""

    /** After [recalc]: the new walking route replaces the one being followed. */
    private var refollow: String? = null

    /** Waiting for a long press on the map that gives the start (no GPS indoors, or planning from elsewhere). */
    var pickingStart by mutableStateOf(false)

    /** Opens the card: at once «outside the maps» if no downloaded map covers the destination, else waits for a start. */
    fun open(t: Target) {
        job?.cancel(); job = null
        target = t; refollow = null; pickingStart = false
        val inMaps = MapZones.zones.any { z ->
            z.kind == MapZone.KIND_MAP && !z.world && z.bbox.size == 4 &&
                t.lon >= z.bbox[0] && t.lon <= z.bbox[2] && t.lat >= z.bbox[1] && t.lat <= z.bbox[3]
        }
        state = if (inMaps) State.WaitingGps else State.Failed(Problem.NO_ZONE_TARGET)
    }

    fun close() { job?.cancel(); job = null; target = null; state = null; refollow = null; pickingStart = false }

    private var job: Job? = null

    /** Starts working out the routes from ([lat], [lon]) if they are waiting for a position; runs in [scope]. */
    fun start(scope: CoroutineScope, lat: Double, lon: Double) {
        if (state != State.WaitingGps || target == null) return
        pickingStart = false
        state = State.Working(0)
        job = scope.launch { plan(lat, lon) }
    }

    /** Works it out again from the next GPS fix. */
    fun retry() { if (target != null) state = State.WaitingGps }

    /** «Recalcular desde aquí» while following: a new route from where one is, followed at once. */
    fun recalc(routeName: String) { if (target != null) { refollow = routeName; state = State.WaitingGps } }

    /** «Recalcular» from the notification: the same, for the walking route being followed now. */
    fun recalcFollowing() { RouteFollow.state?.takeIf { it.routeId == ROUTE_ID }?.let { recalc(it.name) } }

    /**
     * A GPS fix from the location service (the map may be closed and the phone locked): starts a recalculation
     * that is waiting for one. A fix worse than [RouteFollow.MAX_ACCURACY_M] does not count.
     */
    fun onFix(scope: CoroutineScope, lat: Double, lon: Double, accuracyM: Double?) {
        if (refollow == null || state != State.WaitingGps) return
        if (accuracyM != null && accuracyM > RouteFollow.MAX_ACCURACY_M) return
        start(scope, lat, lon)
    }

    /** The walking route as a temporary route for «Seguir esta ruta» (never saved). */
    fun followable(name: String): MyRoute? = shown?.let { MyRoute(ROUTE_ID, name, listOf(it.points()), origin = "nav") }

    /**
     * The maps changed (MapZones reload): forget the network in memory, and delete the cache of zones gone or
     * replaced by a newer copy (a block's cache says which copy it was built from).
     */
    fun sync(zones: List<MapZone>) {
        if (!RouteStore.supported) return
        kotlinx.coroutines.CoroutineScope(Dispatchers.Default).launch {
            lock.withLock {
                net = null; netKey = ""
                val current = zones.associateBy { safeName(it.id) }
                for (dir in RouteStore.zones()) {
                    val z = current[dir]
                    if (z == null || RouteStore.meta(dir) != metaOf(z)) RouteStore.delete(dir)
                }
            }
        }
    }

    private fun metaOf(z: MapZone) = "route:1:${z.id}:${z.installed}:${z.size}"

    /** Works out the routes from ([fromLat], [fromLon]) to the [target]; updates [state] as it goes. */
    private suspend fun plan(fromLat: Double, fromLon: Double): State {
        val t = target ?: return State.Failed(Problem.ERROR)
        state = State.Working(0)
        val result = try {
            compute(fromLat, fromLon, t)
        } catch (e: kotlinx.coroutines.CancellationException) {
            // The map was left: start again when it comes back.
            if (target == t) state = State.WaitingGps
            throw e
        } catch (e: Throwable) {
            State.Failed(Problem.ERROR)
        }
        if (target == t) {
            state = result
            val name = refollow
            if (name != null && result is State.Done && RouteFollow.state?.routeId == ROUTE_ID) followable(name)?.let { RouteFollow.follow(it) }
            refollow = null
        }
        return result
    }

    private suspend fun compute(fromLat: Double, fromLon: Double, t: Target): State = withContext(Dispatchers.Default) {
        lock.withLock {
            val ctx = coroutineContext
            val maps = MapZones.zones.filter { it.kind == MapZone.KIND_MAP && !it.world }
            val detailed = maps.mapNotNull { z -> PoiFiles.open(z)?.takeIf { it.maxZoom >= RoadBlock.TILE_Z }?.let { z to it } }
            fun inside(z: MapZone, lat: Double, lon: Double) = z.bbox.size == 4 && lon >= z.bbox[0] && lon <= z.bbox[2] && lat >= z.bbox[1] && lat <= z.bbox[3]
            for ((la, lo) in listOf(fromLat to fromLon, t.lat to t.lon)) {
                if (detailed.none { inside(it.first, la, lo) }) {
                    return@withContext State.Failed(if (maps.any { inside(it, la, lo) }) Problem.NO_DETAIL else Problem.NO_ZONE)
                }
            }
            val key = detailed.joinToString("|") { "${it.first.id}:${it.first.installed}" }
            var built = 0
            val source = ZoneBlocks(detailed) { built++; state = State.Working(built) }
            val n = net?.takeIf { netKey == key && it.loadedNodes < KEEP_NODES } ?: RoadNet(source).also { net = it; netKey = key }
            val check = { ctx.ensureActive() }
            source.checkCancel = check

            fun leg(mode: TravelMode): Pair<Leg?, Problem?> {
                val a = n.snap(fromLat, fromLon, mode) ?: return null to Problem.NO_ROAD
                val b = n.snap(t.lat, t.lon, mode) ?: return null to Problem.NO_ROAD
                return when (val r = n.route(a, b, mode, check)) {
                    is RouteOutcome.Found -> withEnds(mode, fromLat, fromLon, r.path, t) to null
                    RouteOutcome.NotFound -> null to Problem.NOT_FOUND
                    RouteOutcome.NoRoad -> null to Problem.NO_ROAD
                    RouteOutcome.TooBig -> null to Problem.TOO_BIG
                }
            }
            val (foot, problem) = leg(TravelMode.FOOT)
            if (foot == null) {
                if (problem == Problem.TOO_BIG) net = null
                return@withContext State.Failed(problem ?: Problem.ERROR)
            }
            val bike = leg(TravelMode.BIKE).first
            val car = leg(TravelMode.CAR).first
            if (n.loadedNodes > KEEP_NODES) net = null
            State.Done(foot, bike, car)
        }
    }

    /** Adds the straight bits from the real start to the first node and from the last node to the target. */
    private fun withEnds(mode: TravelMode, fromLat: Double, fromLon: Double, p: RoadPath, t: Target): Leg {
        val a = Coords.distance(fromLat, fromLon, p.lats.first(), p.lons.first())
        val b = Coords.distance(p.lats.last(), p.lons.last(), t.lat, t.lon)
        val lats = doubleArrayOf(fromLat) + p.lats + t.lat
        val lons = doubleArrayOf(fromLon) + p.lons + t.lon
        // Off the network one walks (to the car, to the bike, across a square).
        val walk = (a + b) / (4.8 / 3.6)
        // The car table is free-flow: junctions, lights and parking add about a third in town.
        val drive = if (mode == TravelMode.CAR) p.seconds * CAR_DELAY else p.seconds
        return Leg(mode, lats, lons, p.metres + a + b, drive + walk)
    }

    /** Blocks from the disk cache, or built from the zone that covers them best (and then cached). */
    private class ZoneBlocks(private val zones: List<Pair<MapZone, PoiTiles>>, private val onBuild: () -> Unit) : BlockSource {
        var checkCancel: () -> Unit = {}
        private val metaOk = HashSet<String>()

        override fun block(bx: Int, by: Int): RoadBlock? {
            val w = RoadBlock.xToLon(bx * RoadBlock.SPAN.toDouble()); val e = RoadBlock.xToLon((bx + 1) * RoadBlock.SPAN.toDouble())
            val n = RoadBlock.yToLat(by * RoadBlock.SPAN.toDouble()); val s = RoadBlock.yToLat((by + 1) * RoadBlock.SPAN.toDouble())
            val cLat = (n + s) / 2; val cLon = (w + e) / 2
            fun overlaps(b: List<Double>) = b.size == 4 && b[0] <= e && b[2] >= w && b[1] <= n && b[3] >= s
            fun contains(b: List<Double>) = b.size == 4 && cLon >= b[0] && cLon <= b[2] && cLat >= b[1] && cLat <= b[3]
            fun area(b: List<Double>) = (b[2] - b[0]) * (b[3] - b[1])
            val pick = zones.filter { overlaps(it.first.bbox) }
                .sortedWith(compareBy<Pair<MapZone, PoiTiles>> { if (contains(it.first.bbox)) 0 else 1 }.thenBy { area(it.first.bbox) })
                .firstOrNull() ?: return null
            val (zone, tiles) = pick
            val dir = zone.id
            if (dir !in metaOk) {
                val meta = metaOf(zone)
                if (RouteStore.meta(dir) != meta) { RouteStore.delete(dir); RouteStore.setMeta(dir, meta) }
                metaOk += dir
            }
            val name = "${bx}_$by"
            RouteStore.read(dir, name)?.let { RoadBlock.decode(it) }?.takeIf { it.bx == bx && it.by == by }?.let { return it }
            onBuild()
            val b = RoadBlockBuilder.build(bx, by, { tx, ty -> tiles.tile(RoadBlock.TILE_Z, tx, ty) }, checkCancel)
            RouteStore.write(dir, name, b.encode())
            return b
        }
    }

}
