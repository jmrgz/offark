package org.offark.app.maps.mine

import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import org.offark.app.data.StoredPlan
import org.offark.app.tools.algo.Coords

/** Encrypted documents by id. Production: SecurePlanStore (see MyMap); tests: an in-memory map. */
interface SecretDocs {
    suspend fun read(id: String): String?
    suspend fun write(id: String, text: String)
    suspend fun delete(id: String)
}

/** Recording in progress, saved now and then so a crash or a killed process loses little. */
@Serializable
data class RecordingState(
    val id: String,
    val started: Long,
    val paused: Boolean = false,
    val segments: List<List<TrackPt>> = emptyList(),
)

/**
 * Storage of my points and routes, all in [SecretDocs] (never in plain text on disk):
 *  - `mymap.points`        every point (JSON)
 *  - `mymap.routes`        route index (RouteMeta list)
 *  - `mymap.route.<id>`    one route: a JSON header line + one "lat,lon,ele,time" line per point,
 *                          an empty line between segments (compact: ~35 bytes per point)
 *  - `mymap.rec`           the recording in progress
 * Pure logic: no Compose state, so it is unit-tested with a fake store.
 */
class MyMapRepo(private val store: SecretDocs) {
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = false }

    suspend fun loadPoints(): List<MyPoint> =
        store.read(POINTS)?.takeIf { it.isNotBlank() }?.let { runCatching { json.decodeFromString(ListSerializer(MyPoint.serializer()), it) }.getOrNull() }
            ?: emptyList()

    suspend fun savePoints(points: List<MyPoint>) = store.write(POINTS, json.encodeToString(ListSerializer(MyPoint.serializer()), points))

    suspend fun loadRouteIndex(): List<RouteMeta> =
        store.read(ROUTES)?.takeIf { it.isNotBlank() }?.let { runCatching { json.decodeFromString(ListSerializer(RouteMeta.serializer()), it) }.getOrNull() }
            ?: emptyList()

    private suspend fun saveIndex(list: List<RouteMeta>) = store.write(ROUTES, json.encodeToString(ListSerializer(RouteMeta.serializer()), list))

    suspend fun loadRoute(id: String): MyRoute? = store.read(ROUTE + id)?.let { RouteCodec.decode(it) }

    /** Saves (or replaces) a route and its index entry; returns the new index. */
    suspend fun saveRoute(route: MyRoute): List<RouteMeta> {
        store.write(ROUTE + route.id, RouteCodec.encode(route))
        val idx = loadRouteIndex().filter { it.id != route.id } + route.meta()
        saveIndex(idx)
        return idx
    }

    /** Rename / note / "Mi plan" flag without rewriting the points of the index entry. */
    suspend fun updateRoute(id: String, name: String, note: String, planRoute: Boolean): List<RouteMeta> {
        val r = loadRoute(id) ?: return loadRouteIndex()
        return saveRoute(r.copy(name = name, note = note, planRoute = planRoute))
    }

    suspend fun deleteRoute(id: String): List<RouteMeta> {
        store.delete(ROUTE + id)
        val idx = loadRouteIndex().filter { it.id != id }
        saveIndex(idx)
        return idx
    }

    suspend fun loadRecording(): RecordingState? =
        store.read(REC)?.takeIf { it.isNotBlank() }?.let { runCatching { json.decodeFromString(RecordingState.serializer(), it) }.getOrNull() }

    suspend fun saveRecording(r: RecordingState?) {
        if (r == null) store.delete(REC) else store.write(REC, json.encodeToString(RecordingState.serializer(), r))
    }

    /** Removes every document of my points and routes (used by "Borrar mis datos"). */
    suspend fun wipe() {
        loadRouteIndex().forEach { store.delete(ROUTE + it.id) }
        store.delete(ROUTES)
        store.delete(POINTS)
        store.delete(REC)
    }

    companion object {
        const val POINTS = "mymap.points"
        const val ROUTES = "mymap.routes"
        const val ROUTE = "mymap.route."
        const val REC = "mymap.rec"
    }
}

/** Compact text form of a route (see [MyMapRepo]). */
object RouteCodec {
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = false }

    fun encode(r: MyRoute): String = buildString {
        append(json.encodeToString(MyRoute.serializer(), r.copy(segments = emptyList())))
        append('\n')
        r.segments.forEachIndexed { i, seg ->
            if (i > 0) append('\n')
            for (p in seg) {
                append(Coords.fixed(p.lat, 7)).append(',').append(Coords.fixed(p.lon, 7)).append(',')
                p.ele?.let { append(Coords.fixed(it, 1)) }
                append(',')
                if (p.time > 0) append(p.time)
                append('\n')
            }
        }
    }

    fun decode(text: String): MyRoute? {
        val nl = text.indexOf('\n')
        val head = if (nl < 0) text else text.substring(0, nl)
        val r = runCatching { json.decodeFromString(MyRoute.serializer(), head) }.getOrNull() ?: return null
        if (nl < 0) return r
        val segs = ArrayList<List<TrackPt>>()
        var cur = ArrayList<TrackPt>()
        for (line in text.substring(nl + 1).split('\n')) {
            if (line.isEmpty()) { if (cur.isNotEmpty()) { segs += cur; cur = ArrayList() }; continue }
            val f = line.split(',')
            val lat = f.getOrNull(0)?.toDoubleOrNull() ?: continue
            val lon = f.getOrNull(1)?.toDoubleOrNull() ?: continue
            cur += TrackPt(lat, lon, f.getOrNull(2)?.toDoubleOrNull(), f.getOrNull(3)?.toLongOrNull() ?: 0)
        }
        if (cur.isNotEmpty()) segs += cur
        return r.copy(segments = segs)
    }
}

/** Accepts a GPS fix into a recorded track or not (battery + noise: every ≥ 10 s and ≥ 10 m). */
/**
 * Which GPS fixes become track points. Phone in a pocket or between buildings gives fixes that
 * wander 20–40 m: kept as-is they draw zigzags the user never walked (seen on the test phone, nov 2026).
 */
object TrackFilter {
    const val MIN_INTERVAL_MS = 10_000L
    const val MIN_DISTANCE_M = 10.0
    /** Worse fixes are ignored (the UI then says it is waiting for a good GPS signal). */
    const val MAX_ACCURACY_M = 30.0
    /** The first point of a segment must be better: the GPS is often still settling. */
    const val FIRST_ACCURACY_M = 20.0
    /** Faster than this between two fixes is a jump of the GPS, not movement (~250 km/h). */
    const val MAX_SPEED_MS = 70.0
    /** A point that goes out and comes back ([spikeAt]) with legs at least this long is dropped. */
    const val SPIKE_MIN_LEG_M = 20.0

    fun accept(last: TrackPt?, lat: Double, lon: Double, accuracyM: Double?, time: Long): Boolean {
        if (accuracyM != null && accuracyM > MAX_ACCURACY_M) return false
        if (last == null) return accuracyM == null || accuracyM <= FIRST_ACCURACY_M
        val d = Coords.distance(last.lat, last.lon, lat, lon)
        // Moving less than the fix's own error can be pure GPS wander.
        val minD = maxOf(MIN_DISTANCE_M, accuracyM ?: 0.0)
        if (d < minD) return false
        if (last.time == 0L) return true
        val dt = time - last.time
        if (dt < MIN_INTERVAL_MS) return false
        return d / (dt / 1000.0) <= MAX_SPEED_MS
    }

    /**
     * True when the point before the last one of [seg] is a spike: A → B far → C back next to A.
     * The walker would have had to turn back sharply in 10 s; it is almost always the GPS. Legs under
     * [SPIKE_MIN_LEG_M] are kept, so a hairpin on a mountain path walked at normal pace stays.
     */
    fun spikeAt(seg: List<TrackPt>): Boolean {
        if (seg.size < 3) return false
        val a = seg[seg.size - 3]; val b = seg[seg.size - 2]; val c = seg[seg.size - 1]
        val ab = Coords.distance(a.lat, a.lon, b.lat, b.lon)
        val bc = Coords.distance(b.lat, b.lon, c.lat, c.lon)
        val ac = Coords.distance(a.lat, a.lon, c.lat, c.lon)
        if (ab < SPIKE_MIN_LEG_M || bc < SPIKE_MIN_LEG_M) return false
        // Angle at B sharper than 45°: law of cosines, no trigonometry needed.
        val cosB = (ab * ab + bc * bc - ac * ac) / (2 * ab * bc)
        return cosB > SPIKE_COS
    }

    private const val SPIKE_COS = 0.7071 // cos 45°

    /** Whole-segment pass used when saving: drops every spike left (also chained ones). */
    fun clean(seg: List<TrackPt>): List<TrackPt> {
        val out = ArrayList<TrackPt>(seg.size)
        for (p in seg) {
            out += p
            while (spikeAt(out)) out.removeAt(out.size - 2)
        }
        return out
    }
}

/**
 * Points saved in "Mi plan" (meeting points, evacuation destinations) shown on the map read-only.
 * Only fields that hold coordinates are used (an address cannot be placed without internet).
 */
object PlanPoints {
    const val MEETING_PLAN = "mi_plan-puntos-encuentro"
    const val FAMILY_PLAN = "mi_plan-plan-familiar"

    /** [labels]: fallback names for the family plan fields (meet_near, meet_far, meet_out, dest_1, dest_2). */
    fun extract(meeting: StoredPlan?, family: StoredPlan?, labels: Map<String, String>, fallbackName: String): List<MyPoint> {
        val out = ArrayList<MyPoint>()
        meeting?.lists?.get("list:name")?.forEachIndexed { i, item ->
            val loc = item["location"]?.let(CoordParse::parse) ?: return@forEachIndexed
            out += MyPoint(
                id = "plan:meet:$i", name = item["name"]?.takeIf { it.isNotBlank() } ?: "$fallbackName ${i + 1}",
                type = PointType.MEET.key, lat = loc.first, lon = loc.second,
                note = listOfNotNull(item["when"], item["place"]).filter { it.isNotBlank() }.joinToString("\n"),
                created = meeting.updated,
            )
        }
        if (family != null) {
            for (k in listOf("meet_near", "meet_far", "meet_out", "dest_1", "dest_2")) {
                val loc = family.values[k + "_loc"]?.let(CoordParse::parse) ?: continue
                out += MyPoint(
                    id = "plan:$k", name = family.values[k]?.takeIf { it.isNotBlank() } ?: labels[k] ?: fallbackName,
                    type = if (k.startsWith("dest")) PointType.HOME.key else PointType.MEET.key,
                    lat = loc.first, lon = loc.second, note = labels[k].orEmpty(), created = family.updated,
                )
            }
        }
        return out
    }
}
