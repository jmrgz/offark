package org.offark.app.maps.mine

import kotlinx.serialization.json.JsonPrimitive
import org.offark.app.tools.algo.Coords

/** GeoJSON for the overlay sources of my points, routes, the recording and the "navigate" line. */
object MyMapGeo {
    const val EMPTY = "{\"type\":\"FeatureCollection\",\"features\":[]}"

    private fun str(s: String) = JsonPrimitive(s).toString()
    private fun c(v: Double) = Coords.fixed(v, 6)

    /** A notice of the Tablón with a place (F11), drawn in the same source as my points. */
    class BoardMark(val id: String, val category: String, val lat: Double, val lon: Double, val label: String)

    /** Prefix of the marker type ("t") of board notices: `board-<category key>`; ids are `board:<notice id>`. */
    const val BOARD_TYPE = "board-"
    const val BOARD_ID = "board:"

    /** Points: properties id, t (type key), n (name), s (stock key or ""), plan (from Mi plan). */
    fun points(points: List<MyPoint>, plan: List<MyPoint>, hiddenTypes: Set<String>, board: List<BoardMark> = emptyList()): String {
        val all = (points.map { it to false } + plan.map { it to true }).filter { it.first.type !in hiddenTypes }
        if (all.isEmpty() && board.isEmpty()) return EMPTY
        val fs = all.map { (p, fromPlan) ->
            val stock = if (p.kind.provision) p.stock else ""
            "{\"type\":\"Feature\",\"geometry\":{\"type\":\"Point\",\"coordinates\":[${c(p.lon)},${c(p.lat)}]}," +
                "\"properties\":{\"id\":${str(p.id)},\"t\":${str(p.kind.key)},\"n\":${str(p.name)},\"s\":${str(stock)},\"plan\":$fromPlan}}"
        } + board.map { b ->
            "{\"type\":\"Feature\",\"geometry\":{\"type\":\"Point\",\"coordinates\":[${c(b.lon)},${c(b.lat)}]}," +
                "\"properties\":{\"id\":${str(BOARD_ID + b.id)},\"t\":${str(BOARD_TYPE + b.category)},\"n\":${str(b.label)},\"s\":\"\",\"plan\":false}}"
        }
        return fs.joinToString(",", "{\"type\":\"FeatureCollection\",\"features\":[", "]}")
    }

    private fun line(segs: List<List<TrackPt>>): String = if (segs.size == 1)
        "{\"type\":\"LineString\",\"coordinates\":" + coords(segs[0]) + "}"
    else "{\"type\":\"MultiLineString\",\"coordinates\":[" + segs.joinToString(",") { coords(it) } + "]}"

    private fun coords(seg: List<TrackPt>) = seg.joinToString(",", "[", "]") { "[${c(it.lon)},${c(it.lat)}]" }

    /** Routes: properties id, n (name), plan (route of Mi plan). */
    fun routes(metas: List<RouteMeta>, lines: Map<String, List<List<TrackPt>>>): String {
        val fs = metas.mapNotNull { m ->
            val segs = lines[m.id]?.filter { it.size >= 2 } ?: return@mapNotNull null
            if (segs.isEmpty()) return@mapNotNull null
            "{\"type\":\"Feature\",\"geometry\":${line(segs)},\"properties\":{\"id\":${str(m.id)},\"n\":${str(m.name)},\"plan\":${m.planRoute}}}"
        }
        return if (fs.isEmpty()) EMPTY else fs.joinToString(",", "{\"type\":\"FeatureCollection\",\"features\":[", "]}")
    }

    /** [routes] plus the walking route of «Cómo llegar» (F81), drawn like a route of my plan, on top. */
    fun withDirections(routes: String, id: String, name: String, pts: List<TrackPt>?): String {
        if (pts == null || pts.size < 2) return routes
        val f = "{\"type\":\"Feature\",\"geometry\":${line(listOf(pts))},\"properties\":{\"id\":${str(id)},\"n\":${str(name)},\"plan\":true}}"
        return if (routes == EMPTY) "{\"type\":\"FeatureCollection\",\"features\":[$f]}" else routes.removeSuffix("]}") + ",$f]}"
    }

    fun recording(segs: List<List<TrackPt>>?): String {
        val s = segs?.filter { it.size >= 2 }.orEmpty()
        if (s.isEmpty()) return EMPTY
        return "{\"type\":\"FeatureCollection\",\"features\":[{\"type\":\"Feature\",\"geometry\":${line(s)},\"properties\":{}}]}"
    }

    /** Straight line from my position to the target (no road routing: offline, and roads may be blocked). */
    fun nav(fromLat: Double?, fromLon: Double?, to: NavTarget?): String {
        if (to == null) return EMPTY
        val target = "{\"type\":\"Feature\",\"geometry\":{\"type\":\"Point\",\"coordinates\":[${c(to.lon)},${c(to.lat)}]},\"properties\":{\"k\":\"target\"}}"
        if (fromLat == null || fromLon == null) return "{\"type\":\"FeatureCollection\",\"features\":[$target]}"
        val l = "{\"type\":\"Feature\",\"geometry\":{\"type\":\"LineString\",\"coordinates\":[[${c(fromLon)},${c(fromLat)}],[${c(to.lon)},${c(to.lat)}]]},\"properties\":{\"k\":\"line\"}}"
        return "{\"type\":\"FeatureCollection\",\"features\":[$l,$target]}"
    }
}
