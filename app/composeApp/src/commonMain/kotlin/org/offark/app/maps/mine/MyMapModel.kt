package org.offark.app.maps.mine

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import org.offark.app.tools.algo.Angles
import org.offark.app.tools.algo.Coords
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.PI

/*
 * "Mis puntos" and "Mis rutas" (docs/BACKLOG.md F3, F5b; maps M2). Pure data + maths, no platform
 * code, so it is shared by Android and the browser preview and covered by commonTest.
 * Everything here is personal (it reveals where the family lives and keeps supplies): it is stored
 * only through MyMapRepo -> SecurePlanStore (AES-GCM with a Keystore key on Android).
 */

/** Kind of point. [key] is stored (never rename); [emoji] + [color] are the marker. */
enum class PointType(val key: String, val emoji: String, val color: String, val provision: Boolean) {
    HOME("home", "🏠", "#2E6FB7", false),          // 🏠 casa / refugio
    MEET("meet", "👪", "#7B4FB0", false),          // 👪 punto de encuentro
    WATER("water", "💧", "#1E88C9", true),         // 💧 agua
    FOOD("food", "🍲", "#D9822B", true),           // 🍲 comida
    FUEL("fuel", "⛽", "#5D6B78", true),                 // ⛽ combustible
    MEDS("meds", "💊", "#C2185B", true),           // 💊 medicinas / botiquín
    POWER("power", "🔋", "#3E9B3E", true),         // 🔋 carga eléctrica
    CACHE("cache", "📦", "#8D6E3F", true),         // 📦 alijo / provisiones
    DANGER("danger", "⚠️", "#D32F2F", false),      // ⚠️ peligro
    OTHER("other", "📍", "#607D8B", false);        // 📍 otro

    companion object {
        fun of(key: String?): PointType = entries.firstOrNull { it.key == key } ?: OTHER
    }
}

/** Status of a provision site (F5b): is there still something there? */
enum class Stock(val key: String) {
    AVAILABLE("yes"), EMPTY("empty"), UNKNOWN("unknown");

    companion object {
        fun of(key: String?): Stock = entries.firstOrNull { it.key == key } ?: UNKNOWN
    }
}

@Serializable
data class MyPoint(
    val id: String,
    val name: String,
    /** [PointType.key] */
    val type: String = PointType.OTHER.key,
    val lat: Double,
    val lon: Double,
    val note: String = "",
    /** epoch ms */
    val created: Long = 0,
    /** Last time someone checked it was still right (epoch ms, 0 = never). */
    val confirmed: Long = 0,
    /** [Stock.key]; only meaningful for provision types. */
    val stock: String = Stock.UNKNOWN.key,
    /** Received from another phone (F36 "Mis cosas"): the sender's name; empty = mine. */
    val from: String = "",
) {
    val kind: PointType get() = PointType.of(type)
    val received: Boolean get() = from.isNotEmpty()
    val stockStatus: Stock get() = Stock.of(stock)
}

/** One recorded or imported track point. [ele] metres, [time] epoch ms (0 = unknown). */
@Serializable
data class TrackPt(val lat: Double, val lon: Double, val ele: Double? = null, val time: Long = 0)

/**
 * A route (track). [segments] are the GPX track segments (a pause while recording starts a new one).
 * Stored on its own (routes can be big); the list shows [RouteMeta].
 */
@Serializable
data class MyRoute(
    val id: String,
    val name: String,
    val segments: List<List<TrackPt>> = emptyList(),
    val note: String = "",
    val created: Long = 0,
    /** "gpx" (imported), "rec" (recorded on this phone) or "recv" (received from another phone, see [from]). */
    val origin: String = "gpx",
    /** Marked as a route of "Mi plan" (e.g. to the relatives' house, alternative evacuation route). */
    @SerialName("plan") val planRoute: Boolean = false,
    /** Received from another phone (F36 "Mis cosas"): the sender's name; empty = mine. */
    val from: String = "",
) {
    val points: Int get() = segments.sumOf { it.size }
    val lengthM: Double get() = RouteMath.length(segments)
    fun meta() = RouteMeta(id, name, lengthM, points, created, origin, planRoute, RouteMath.bbox(segments), note, from)
}

/** What the route list and the map need without loading every point. */
@Serializable
data class RouteMeta(
    val id: String,
    val name: String,
    val lengthM: Double = 0.0,
    val points: Int = 0,
    val created: Long = 0,
    val origin: String = "gpx",
    @SerialName("plan") val planRoute: Boolean = false,
    /** minLon, minLat, maxLon, maxLat */
    val bbox: List<Double> = emptyList(),
    val note: String = "",
    /** Received from another phone: the sender's name; empty = mine. */
    val from: String = "",
) {
    val received: Boolean get() = from.isNotEmpty()
}

object RouteMath {
    fun metres(a: TrackPt, b: TrackPt): Double = Coords.distance(a.lat, a.lon, b.lat, b.lon)

    fun length(segments: List<List<TrackPt>>): Double = segments.sumOf { seg ->
        var d = 0.0
        for (i in 1 until seg.size) d += Coords.distance(seg[i - 1].lat, seg[i - 1].lon, seg[i].lat, seg[i].lon)
        d
    }

    fun bbox(segments: List<List<TrackPt>>): List<Double> {
        val all = segments.flatten()
        if (all.isEmpty()) return emptyList()
        return listOf(all.minOf { it.lon }, all.minOf { it.lat }, all.maxOf { it.lon }, all.maxOf { it.lat })
    }

    fun bboxOfPoints(ps: List<Pair<Double, Double>>): List<Double> =
        if (ps.isEmpty()) emptyList() else listOf(ps.minOf { it.second }, ps.minOf { it.first }, ps.maxOf { it.second }, ps.maxOf { it.first })

    /**
     * Fewer points for drawing (Ramer-Douglas-Peucker, [toleranceM] metres, local equirectangular
     * projection). The stored route keeps every point; this is only what the map draws.
     */
    fun simplify(seg: List<TrackPt>, toleranceM: Double): List<TrackPt> {
        if (seg.size < 3 || toleranceM <= 0) return seg
        val lat0 = seg[0].lat * PI / 180
        val kx = 111_320.0 * cos(lat0)
        val ky = 110_540.0
        val xs = DoubleArray(seg.size) { seg[it].lon * kx }
        val ys = DoubleArray(seg.size) { seg[it].lat * ky }
        val keep = BooleanArray(seg.size)
        keep[0] = true; keep[seg.size - 1] = true
        val stack = ArrayDeque<Pair<Int, Int>>()
        stack.addLast(0 to seg.size - 1)
        while (stack.isNotEmpty()) {
            val (a, b) = stack.removeLast()
            if (b <= a + 1) continue
            val dx = xs[b] - xs[a]; val dy = ys[b] - ys[a]
            val len2 = dx * dx + dy * dy
            var maxD = -1.0; var idx = -1
            for (i in a + 1 until b) {
                val d = if (len2 == 0.0) {
                    val ex = xs[i] - xs[a]; val ey = ys[i] - ys[a]; ex * ex + ey * ey
                } else {
                    val cross = abs(dx * (ys[a] - ys[i]) - dy * (xs[a] - xs[i]))
                    cross * cross / len2
                }
                if (d > maxD) { maxD = d; idx = i }
            }
            if (maxD > toleranceM * toleranceM) {
                keep[idx] = true
                stack.addLast(a to idx); stack.addLast(idx to b)
            }
        }
        return seg.filterIndexed { i, _ -> keep[i] }
    }
}

/** Distance and direction from where I am to a target. */
data class Leg(val distanceM: Double, val bearingDeg: Double) {
    companion object {
        fun between(fromLat: Double, fromLon: Double, toLat: Double, toLon: Double) =
            Leg(Coords.distance(fromLat, fromLon, toLat, toLon), Coords.bearing(fromLat, fromLon, toLat, toLon))
    }

    /** "1.2 km · 245° SW" */
    fun format(west: String = "W"): String = Coords.formatDistance(distanceM) + " · " +
        "${kotlin.math.round(bearingDeg).toInt() % 360}° " + Angles.cardinal(bearingDeg, west)
}

/**
 * Plain text to share a point (system share sheet, no network): name, type, coordinates in the
 * three formats, a geo: URI (opens in any map app) and the note.
 * Sharing by mesh (F5b / M2c) uses messages/SharedPoint.kt instead: the point as a structured field
 * of an encrypted LXMF message to a contact, or of a public Tablón notice; this text goes along as the
 * readable body for other LXMF clients.
 */
object PointShare {
    fun geoUri(lat: Double, lon: Double, name: String): String {
        val c = "${Coords.fixed(lat, 6)},${Coords.fixed(lon, 6)}"
        val label = name.replace(Regex("[()\\n\\r]"), " ").trim()
        return "geo:$c?q=$c" + if (label.isNotEmpty()) "(" + encodeLabel(label) + ")" else ""
    }

    private fun encodeLabel(s: String): String = buildString {
        for (b in s.encodeToByteArray()) {
            val c = b.toInt() and 0xFF
            val ch = c.toChar()
            if (ch in 'A'..'Z' || ch in 'a'..'z' || ch in '0'..'9' || ch in "-_.~") append(ch)
            else if (ch == ' ') append("%20")
            else { append('%'); append("0123456789ABCDEF"[c shr 4]); append("0123456789ABCDEF"[c and 15]) }
        }
    }

    /**
     * A point from a scanned `geo:` link (any app's, or the QR of «Compartir → QR», M2c): "geo:lat,lon" with an optional
     * "?q=lat,lon(name)" and ";u=…" parameters. Null if it is not one or the numbers are out of range.
     */
    fun parseGeo(text: String): org.offark.app.messages.SharedPoint? {
        val t = text.trim()
        if (!t.startsWith("geo:", ignoreCase = true)) return null
        val body = t.substring(4)
        val coords = body.substringBefore('?').substringBefore(';').split(',')
        val lat = coords.getOrNull(0)?.trim()?.toDoubleOrNull() ?: return null
        val lon = coords.getOrNull(1)?.trim()?.toDoubleOrNull() ?: return null
        if (lat !in -90.0..90.0 || lon !in -180.0..180.0) return null
        if (lat == 0.0 && lon == 0.0 && "q=" !in body) return null // "geo:0,0?q=address": a search, not a place
        val name = body.substringAfter("(", "").substringBeforeLast(")", "").let { decode(it) }.trim().take(80)
        return org.offark.app.messages.SharedPoint(name = name, type = "other", lat = lat, lon = lon)
    }

    private fun decode(s: String): String {
        val out = ArrayList<Byte>()
        var i = 0
        while (i < s.length) {
            val c = s[i]
            if (c == '%' && i + 2 < s.length && s.substring(i + 1, i + 3).toIntOrNull(16) != null) {
                out += s.substring(i + 1, i + 3).toInt(16).toByte(); i += 3
            } else if (c == '+') { out += ' '.code.toByte(); i++ }
            else { out.addAll(c.toString().encodeToByteArray().toList()); i++ }
        }
        return out.toByteArray().decodeToString()
    }

    fun text(p: MyPoint, typeLabel: String, stockLine: String?, confirmedLine: String?): String = buildString {
        appendLine("${p.kind.emoji} ${p.name} ($typeLabel)")
        appendLine(Coords.toDecimal(p.lat, p.lon))
        appendLine(Coords.toDms(p.lat, true) + " " + Coords.toDms(p.lon, false))
        Coords.toUtm(p.lat, p.lon)?.let { appendLine("UTM " + it.format()) }
        if (stockLine != null) appendLine(stockLine)
        if (confirmedLine != null) appendLine(confirmedLine)
        if (p.note.isNotBlank()) appendLine(p.note.trim())
        append(geoUri(p.lat, p.lon, p.name))
    }
}
