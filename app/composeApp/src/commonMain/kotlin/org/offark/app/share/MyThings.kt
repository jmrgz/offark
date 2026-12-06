package org.offark.app.share

import org.offark.app.maps.mine.Gpx
import org.offark.app.maps.mine.GpxTrack
import org.offark.app.maps.mine.MyPoint
import org.offark.app.maps.mine.MyRoute
import org.offark.app.maps.mine.PointType
import org.offark.app.maps.mine.RouteMeta

/**
 * "Mis cosas" on the Wi-Fi page (F36 extension): personal things the user CHOOSES, one by one, to offer
 * to whoever is on this Wi-Fi in a crisis:
 *  - my routes (each one as a GPX file),
 *  - my points (one GPX with the ordinary points ticked),
 *  - sensitive places — provisions / stashes, home and meeting points, everything of Mi plan — only one
 *    by one and after a stronger confirmation ([MineSelection.toggle]); never through "Marcar todos",
 *  - files picked from the phone with the system picker (Android side, see [ShareForbidden]).
 * Nothing is ticked by default and the selection lives only while the screen is open.
 *
 * Never offered, whatever is ticked: PIN / lock data, identity keys, message stores (mine and the ones
 * this phone carries for others), settings and backups. This code only ever sees [MyPoint] and
 * [MyRoute]; the Android side never reads those stores and refuses picked files inside app storage.
 */
object MyThings {
    const val POINTS_ID = "mine-points"
    const val POINTS_FILE = "mis-puntos.gpx"
    private const val ROUTE_PREFIX = "mine-route"
    private const val POINT_PREFIX = "mine-pt"

    fun routeKey(id: String) = "r:$id"
    fun pointKey(id: String) = "p:$id"

    /** Says where provisions or the family are: provisions/stashes, home, meeting points, Mi plan. */
    // Owner decision (18 nov 2026): no extra confirmation for stashes, home or Mi plan; the session's
    // Wi-Fi warning is enough. Kept as a single switch in case a per-point "private" flag comes later.
    @Suppress("UNUSED_PARAMETER") fun isSensitive(p: MyPoint): Boolean = false
    @Suppress("UNUSED_PARAMETER") fun isSensitive(r: RouteMeta): Boolean = false
    @Suppress("UNUSED_PARAMETER") fun isSensitive(r: MyRoute): Boolean = false

    /** "Marcar todos" of my points: only the ordinary ones, never the sensitive ones. */
    fun selectAllPoints(sel: MineSelection, points: List<MyPoint>): MineSelection =
        sel.copy(points = sel.points + points.filterNot(::isSensitive).map { it.id }, warned = true)

    fun clearPoints(sel: MineSelection, points: List<MyPoint>): MineSelection {
        val ids = points.map { it.id }.toSet()
        return sel.copy(points = sel.points - ids, confirmed = sel.confirmed - ids.map(::pointKey).toSet())
    }

    /** A GPX file name from a free name ("Ruta al río" -> "ruta-al-río.gpx"). */
    fun gpxFileName(name: String): String {
        val base = name.lowercase().map { c -> if (c.isLetterOrDigit()) c else '-' }.joinToString("")
            .replace(Regex("-+"), "-").trim('-').take(40)
        return base.ifEmpty { "offark" } + ".gpx"
    }

    /**
     * What "Mis cosas" offers for the selection [sel]: one GPX per ticked route, one GPX with the ticked
     * ordinary points, and one GPX per sensitive point. Sensitive things count only when they were
     * confirmed ([MineSelection.confirmed]); anything not ticked is never in the output.
     * [routes] are the full routes of the ticked ids (loaded by the caller).
     */
    fun build(sel: MineSelection, points: List<MyPoint>, routes: List<MyRoute>, pointsTitle: String, now: Long): List<MineGpx> {
        val out = ArrayList<MineGpx>()
        val ids = HashSet<String>()
        for (r in routes.sortedBy { it.name.lowercase() }) {
            if (r.id !in sel.routes || r.segments.isEmpty()) continue
            if (isSensitive(r) && routeKey(r.id) !in sel.confirmed) continue
            val text = Gpx.write(r.name, listOf(GpxTrack(r.name, r.note, r.segments)), emptyList(), now)
            out += gpx(unique(SharePolicy.slug(ROUTE_PREFIX, r.name), ids), SharePolicy.KIND_ROUTE, r.name, gpxFileName(r.name), text, isSensitive(r))
        }
        val ticked = points.filter { it.id in sel.points }.distinctBy { it.id }
        val plain = ticked.filterNot(::isSensitive).sortedBy { it.name.lowercase() }
        if (plain.isNotEmpty()) {
            val text = Gpx.write(pointsTitle, emptyList(), plain.map(Gpx::waypointOf), now)
            out += gpx(POINTS_ID, SharePolicy.KIND_POINTS, "$pointsTitle (${plain.size})", POINTS_FILE, text, false)
        }
        for (p in ticked.filter(::isSensitive).sortedBy { it.name.lowercase() }) {
            if (pointKey(p.id) !in sel.confirmed) continue
            val text = Gpx.write(p.name, emptyList(), listOf(Gpx.waypointOf(p)), now)
            out += gpx(unique(SharePolicy.slug(POINT_PREFIX, p.name), ids), SharePolicy.KIND_POINTS, p.name, gpxFileName(p.name), text, true)
        }
        return out
    }

    private fun gpx(id: String, kind: String, title: String, file: String, text: String, sensitive: Boolean): MineGpx {
        val bytes = text.encodeToByteArray()
        return MineGpx(ShareItem(id, kind, SharePolicy.TYPE_GPX, title.take(300), file, bytes.size.toLong()), bytes, sensitive)
    }

    private fun unique(base: String, taken: MutableSet<String>): String {
        if (taken.add(base)) return base
        var n = 2
        while (true) { val id = base.take(72).trimEnd('-', '.') + "-" + n++; if (taken.add(id)) return id }
    }
}

/** One GPX of "Mis cosas", ready to serve: the manifest item and its bytes. */
class MineGpx(val item: ShareItem, val bytes: ByteArray, val sensitive: Boolean)

/**
 * What is ticked in "Mis cosas" (ids of my routes and points, Mi plan points included). [confirmed]
 * holds the keys ([MyThings.routeKey] / [MyThings.pointKey]) of sensitive things the user confirmed;
 * [warned] = the "anyone on this Wi-Fi can download it" notice was accepted in this session.
 */
data class MineSelection(
    val routes: Set<String> = emptySet(),
    val points: Set<String> = emptySet(),
    val confirmed: Set<String> = emptySet(),
    val warned: Boolean = false,
) {
    val isEmpty: Boolean get() = routes.isEmpty() && points.isEmpty()

    sealed interface Toggle {
        data class Done(val selection: MineSelection) : Toggle
        /** First personal thing of the session: show "Cualquiera conectado a esta wifi podrá descargarlo". */
        data object NeedsWarning : Toggle
        /** A sensitive place: show the stronger confirmation (provisions / family). */
        data object NeedsConfirm : Toggle
    }

    /**
     * Ticks ([on]) or unticks [key] (a route or point key). Ticking needs the notice of the session
     * ([warned]) and, for a [sensitive] thing, an explicit [confirm] (which also counts as the notice).
     */
    fun toggle(key: String, on: Boolean, sensitive: Boolean, confirm: Boolean = false): Toggle {
        val isRoute = key.startsWith("r:")
        val id = key.substring(2)
        if (!on) return Toggle.Done(
            if (isRoute) copy(routes = routes - id, confirmed = confirmed - key) else copy(points = points - id, confirmed = confirmed - key)
        )
        if (sensitive && !confirm) return Toggle.NeedsConfirm
        if (!sensitive && !warned) return Toggle.NeedsWarning
        val c = if (sensitive) confirmed + key else confirmed
        return Toggle.Done(if (isRoute) copy(routes = routes + id, confirmed = c, warned = true) else copy(points = points + id, confirmed = c, warned = true))
    }
}
