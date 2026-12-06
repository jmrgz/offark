package org.offark.app.maps.mine

import org.offark.app.tools.algo.Angles
import org.offark.app.tools.algo.Coords

/*
 * GPX 1.0/1.1 read and write, in common code (no dependency): a tiny XML pull tokenizer that is
 * enough for GPX (elements, attributes, text, CDATA, comments, entities, namespace prefixes are
 * dropped). Unknown elements (extensions of Garmin, OsmAnd, Strava…) are skipped.
 */

data class GpxWaypoint(
    val lat: Double, val lon: Double, val name: String = "", val desc: String = "",
    val ele: Double? = null, val time: Long = 0, val sym: String = "", val type: String = "",
)

data class GpxTrack(val name: String = "", val desc: String = "", val segments: List<List<TrackPt>> = emptyList()) {
    val points: Int get() = segments.sumOf { it.size }
}

data class GpxData(val name: String = "", val tracks: List<GpxTrack> = emptyList(), val waypoints: List<GpxWaypoint> = emptyList()) {
    val isEmpty: Boolean get() = tracks.all { it.points == 0 } && waypoints.isEmpty()
}

class GpxException(message: String) : Exception(message)

object Gpx {
    // ------------------------------------------------------------------ reading
    fun parse(xml: String): GpxData {
        val r = XmlReader(xml)
        var docName = ""
        val tracks = ArrayList<GpxTrack>()
        val wpts = ArrayList<GpxWaypoint>()
        val stack = ArrayList<String>()
        var sawGpx = false

        // current objects
        var trkName = ""; var trkDesc = ""; var segs = ArrayList<List<TrackPt>>(); var seg = ArrayList<TrackPt>()
        var pt: MutableMap<String, String>? = null
        var ptLat = 0.0; var ptLon = 0.0; var ptOk = false
        val text = StringBuilder()

        while (true) {
            val ev = r.next() ?: break
            when (ev) {
                is XmlEvent.Start -> {
                    val n = ev.name
                    text.setLength(0)
                    when (n) {
                        "gpx" -> sawGpx = true
                        "trk", "rte" -> { trkName = ""; trkDesc = ""; segs = ArrayList(); seg = ArrayList() }
                        "trkseg" -> seg = ArrayList()
                        "trkpt", "rtept", "wpt" -> {
                            val la = ev.attrs["lat"]?.trim()?.toDoubleOrNull()
                            val lo = ev.attrs["lon"]?.trim()?.toDoubleOrNull()
                            ptOk = la != null && lo != null && Coords.isValid(la, lo)
                            ptLat = la ?: 0.0; ptLon = lo ?: 0.0
                            pt = HashMap()
                        }
                    }
                    if (!ev.selfClosing) stack += n
                    else when (n) {
                        "trkpt", "rtept" -> { if (ptOk) seg += TrackPt(ptLat, ptLon); pt = null }
                        "wpt" -> { if (ptOk) wpts += GpxWaypoint(ptLat, ptLon); pt = null }
                    }
                }
                is XmlEvent.Text -> text.append(ev.text)
                is XmlEvent.End -> {
                    val n = ev.name
                    if (stack.lastOrNull() != n) {
                        // Tolerate sloppy files: pop up to the matching element.
                        val i = stack.lastIndexOf(n)
                        if (i < 0) continue
                        while (stack.size > i + 1) stack.removeAt(stack.size - 1)
                    }
                    stack.removeAt(stack.size - 1)
                    val parent = stack.lastOrNull()
                    val value = text.toString().trim()
                    text.setLength(0)
                    val p = pt
                    when {
                        p != null && parent in setOf("trkpt", "rtept", "wpt") -> p[n] = value
                        n == "name" && parent == "metadata" -> docName = value
                        n == "name" && parent == "gpx" -> docName = value // GPX 1.0
                        n == "name" && (parent == "trk" || parent == "rte") -> trkName = value
                        n == "desc" && (parent == "trk" || parent == "rte") -> trkDesc = value
                        n == "trkpt" || n == "rtept" -> {
                            if (ptOk && p != null) seg += TrackPt(ptLat, ptLon, p["ele"]?.toDoubleOrNull(), p["time"]?.let(::parseTime) ?: 0)
                            pt = null
                        }
                        n == "wpt" -> {
                            if (ptOk && p != null) wpts += GpxWaypoint(
                                ptLat, ptLon, p["name"].orEmpty(), (p["desc"] ?: p["cmt"]).orEmpty(),
                                p["ele"]?.toDoubleOrNull(), p["time"]?.let(::parseTime) ?: 0, p["sym"].orEmpty(), p["type"].orEmpty(),
                            )
                            pt = null
                        }
                        n == "trkseg" -> { if (seg.isNotEmpty()) segs += seg; seg = ArrayList() }
                        n == "trk" -> tracks += GpxTrack(trkName, trkDesc, segs.toList())
                        n == "rte" -> { if (seg.isNotEmpty()) segs += seg; tracks += GpxTrack(trkName, trkDesc, segs.toList()) }
                    }
                }
            }
        }
        if (!sawGpx) throw GpxException("not a GPX file")
        // A file cut short (bad copy, full disk) would import half a route without saying so.
        if ("gpx" in stack) throw GpxException("truncated GPX file")
        return GpxData(docName, tracks.filter { it.points > 0 }, wpts)
    }

    /** ISO 8601 ("2026-11-17T10:05:00Z", fractions, "+01:00" offsets) to epoch ms; null if unreadable. */
    fun parseTime(s: String): Long? {
        val m = Regex("""^(\d{4})-(\d{2})-(\d{2})[T ](\d{2}):(\d{2})(?::(\d{2})(?:[.,](\d+))?)?\s*(Z|[+-]\d{2}:?\d{2})?$""").matchEntire(s.trim()) ?: return null
        val g = m.groupValues
        val days = Angles.daysFromCivil(g[1].toLong(), g[2].toInt(), g[3].toInt())
        var ms = days * 86_400_000L + g[4].toLong() * 3_600_000L + g[5].toLong() * 60_000L + (g[6].toLongOrNull() ?: 0) * 1000L
        if (g[7].isNotEmpty()) ms += (g[7] + "00").take(3).toLong()
        val z = g[8]
        if (z.isNotEmpty() && z != "Z") {
            val sign = if (z[0] == '-') -1 else 1
            val digits = z.substring(1).replace(":", "")
            ms -= sign * (digits.take(2).toLong() * 3_600_000L + digits.drop(2).toLong() * 60_000L)
        }
        return ms
    }

    fun formatTime(ms: Long): String {
        val days = ms.floorDiv(86_400_000L)
        val rem = ms - days * 86_400_000L
        val (y, mo, d) = civil(days)
        fun p2(v: Long) = v.toString().padStart(2, '0')
        return "$y-${p2(mo.toLong())}-${p2(d.toLong())}T${p2(rem / 3_600_000)}:${p2(rem / 60_000 % 60)}:${p2(rem / 1000 % 60)}Z"
    }

    private fun civil(z0: Long): Triple<Long, Int, Int> {
        val z = z0 + 719468
        val era = (if (z >= 0) z else z - 146096) / 146097
        val doe = z - era * 146097
        val yoe = (doe - doe / 1460 + doe / 36524 - doe / 146096) / 365
        val doy = doe - (365 * yoe + yoe / 4 - yoe / 100)
        val mp = (5 * doy + 2) / 153
        val d = (doy - (153 * mp + 2) / 5 + 1).toInt()
        val m = (if (mp < 10) mp + 3 else mp - 9).toInt()
        return Triple(yoe + era * 400 + if (m <= 2) 1 else 0, m, d)
    }

    // ------------------------------------------------------------------ writing
    fun write(name: String, tracks: List<GpxTrack>, waypoints: List<GpxWaypoint>, nowMs: Long): String = buildString {
        append("<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n")
        append("<gpx version=\"1.1\" creator=\"OffArk\" xmlns=\"http://www.topografix.com/GPX/1/1\" ")
        append("xmlns:xsi=\"http://www.w3.org/2001/XMLSchema-instance\" ")
        append("xsi:schemaLocation=\"http://www.topografix.com/GPX/1/1 http://www.topografix.com/GPX/1/1/gpx.xsd\">\n")
        append("  <metadata>\n")
        if (name.isNotBlank()) append("    <name>").append(esc(name)).append("</name>\n")
        append("    <time>").append(formatTime(nowMs)).append("</time>\n")
        append("  </metadata>\n")
        for (w in waypoints) {
            append("  <wpt lat=\"").append(c(w.lat)).append("\" lon=\"").append(c(w.lon)).append("\">\n")
            w.ele?.let { append("    <ele>").append(Coords.fixed(it, 1)).append("</ele>\n") }
            if (w.time > 0) append("    <time>").append(formatTime(w.time)).append("</time>\n")
            if (w.name.isNotBlank()) append("    <name>").append(esc(w.name)).append("</name>\n")
            if (w.desc.isNotBlank()) append("    <desc>").append(esc(w.desc)).append("</desc>\n")
            if (w.sym.isNotBlank()) append("    <sym>").append(esc(w.sym)).append("</sym>\n")
            if (w.type.isNotBlank()) append("    <type>").append(esc(w.type)).append("</type>\n")
            append("  </wpt>\n")
        }
        for (t in tracks) {
            append("  <trk>\n")
            if (t.name.isNotBlank()) append("    <name>").append(esc(t.name)).append("</name>\n")
            if (t.desc.isNotBlank()) append("    <desc>").append(esc(t.desc)).append("</desc>\n")
            for (s in t.segments) {
                append("    <trkseg>\n")
                for (p in s) {
                    append("      <trkpt lat=\"").append(c(p.lat)).append("\" lon=\"").append(c(p.lon)).append("\">")
                    p.ele?.let { append("<ele>").append(Coords.fixed(it, 1)).append("</ele>") }
                    if (p.time > 0) append("<time>").append(formatTime(p.time)).append("</time>")
                    append("</trkpt>\n")
                }
                append("    </trkseg>\n")
            }
            append("  </trk>\n")
        }
        append("</gpx>\n")
    }

    private fun c(v: Double) = Coords.fixed(v, 7)

    fun esc(s: String): String = buildString {
        for (ch in s) when (ch) {
            '&' -> append("&amp;"); '<' -> append("&lt;"); '>' -> append("&gt;")
            '"' -> append("&quot;"); '\'' -> append("&apos;")
            else -> if (ch.code < 0x20 && ch != '\n' && ch != '\t' && ch != '\r') append(' ') else append(ch)
        }
    }

    // ------------------------------------------------------------------ points <-> waypoints
    /** Our point as a waypoint: the type key goes in <type>, plus a common <sym> so other apps show an icon. */
    fun waypointOf(p: MyPoint): GpxWaypoint = GpxWaypoint(
        p.lat, p.lon, p.name, p.note, null, p.created, symFor(p.kind), "offark:" + p.kind.key,
    )

    private fun symFor(t: PointType) = when (t) {
        PointType.HOME -> "Residence"
        PointType.MEET -> "Flag, Blue"
        PointType.WATER -> "Drinking Water"
        PointType.FOOD -> "Restaurant"
        PointType.FUEL -> "Gas Station"
        PointType.MEDS -> "Medical Facility"
        PointType.POWER -> "Information"
        PointType.CACHE -> "Flag, Green"
        PointType.DANGER -> "Danger Area"
        PointType.OTHER -> "Waypoint"
    }

    /** Best guess of our type for an imported waypoint (our own <type>, else common <sym>/<type> words). */
    fun typeOf(w: GpxWaypoint): PointType {
        val t = w.type.lowercase()
        if (t.startsWith("offark:")) return PointType.of(t.removePrefix("offark:"))
        val s = (w.sym + " " + w.type).lowercase()
        return when {
            listOf("water", "agua", "fuente", "spring", "fountain").any { it in s } -> PointType.WATER
            listOf("residence", "house", "home", "casa", "shelter", "refugio", "lodging", "hut").any { it in s } -> PointType.HOME
            listOf("gas", "fuel", "combustible", "gasolin").any { it in s } -> PointType.FUEL
            listOf("medic", "first aid", "pharmacy", "hospital", "farmacia", "botiqu").any { it in s } -> PointType.MEDS
            listOf("restaurant", "food", "comida", "shopping", "store", "grocery").any { it in s } -> PointType.FOOD
            listOf("danger", "skull", "peligro", "hazard").any { it in s } -> PointType.DANGER
            listOf("meeting", "encuentro").any { it in s } -> PointType.MEET
            listOf("cache", "alijo", "provision").any { it in s } -> PointType.CACHE
            listOf("power", "charge", "electric", "carga").any { it in s } -> PointType.POWER
            else -> PointType.OTHER
        }
    }
}

// ---------------------------------------------------------------------- tiny XML tokenizer
internal sealed interface XmlEvent {
    /** [name] and attribute names without namespace prefix. */
    data class Start(val name: String, val attrs: Map<String, String>, val selfClosing: Boolean) : XmlEvent
    data class End(val name: String) : XmlEvent
    data class Text(val text: String) : XmlEvent
}

internal class XmlReader(private val s: String) {
    private var i = if (s.startsWith('﻿')) 1 else 0

    fun next(): XmlEvent? {
        while (i < s.length) {
            if (s[i] != '<') {
                val j = s.indexOf('<', i).let { if (it < 0) s.length else it }
                val t = s.substring(i, j)
                i = j
                if (t.isNotBlank()) return XmlEvent.Text(decode(t))
                continue
            }
            when {
                s.startsWith("<!--", i) -> i = skipPast("-->", i + 4)
                s.startsWith("<![CDATA[", i) -> {
                    val end = s.indexOf("]]>", i + 9)
                    if (end < 0) throw GpxException("unterminated CDATA")
                    val t = s.substring(i + 9, end)
                    i = end + 3
                    return XmlEvent.Text(t)
                }
                s.startsWith("<?", i) -> i = skipPast("?>", i + 2)
                s.startsWith("<!", i) -> i = skipDoctype(i + 2)
                s.startsWith("</", i) -> {
                    val end = s.indexOf('>', i)
                    if (end < 0) throw GpxException("unterminated tag")
                    val name = local(s.substring(i + 2, end).trim())
                    i = end + 1
                    return XmlEvent.End(name)
                }
                else -> return startTag()
            }
        }
        return null
    }

    private fun skipPast(token: String, from: Int): Int {
        val e = s.indexOf(token, from)
        if (e < 0) throw GpxException("unterminated $token")
        return e + token.length
    }

    private fun skipDoctype(from: Int): Int {
        var depth = 0
        var k = from
        while (k < s.length) {
            when (s[k]) {
                '[' -> depth++
                ']' -> depth--
                '>' -> if (depth <= 0) return k + 1
            }
            k++
        }
        throw GpxException("unterminated declaration")
    }

    private fun startTag(): XmlEvent {
        var k = i + 1
        val nameStart = k
        while (k < s.length && !s[k].isWhitespace() && s[k] != '>' && s[k] != '/') k++
        val name = local(s.substring(nameStart, k))
        if (name.isEmpty()) throw GpxException("bad tag")
        val attrs = HashMap<String, String>()
        while (true) {
            while (k < s.length && s[k].isWhitespace()) k++
            if (k >= s.length) throw GpxException("unterminated tag")
            if (s[k] == '>') { i = k + 1; return XmlEvent.Start(name, attrs, false) }
            if (s[k] == '/' && k + 1 < s.length && s[k + 1] == '>') { i = k + 2; return XmlEvent.Start(name, attrs, true) }
            val aStart = k
            while (k < s.length && s[k] != '=' && !s[k].isWhitespace() && s[k] != '>' && s[k] != '/') k++
            val aName = local(s.substring(aStart, k))
            while (k < s.length && s[k].isWhitespace()) k++
            if (k < s.length && s[k] == '=') {
                k++
                while (k < s.length && s[k].isWhitespace()) k++
                if (k >= s.length) throw GpxException("unterminated tag")
                val q = s[k]
                if (q == '"' || q == '\'') {
                    val e = s.indexOf(q, k + 1)
                    if (e < 0) throw GpxException("unterminated attribute")
                    attrs[aName] = decode(s.substring(k + 1, e))
                    k = e + 1
                } else {
                    val vs = k
                    while (k < s.length && !s[k].isWhitespace() && s[k] != '>') k++
                    attrs[aName] = decode(s.substring(vs, k))
                }
            } else if (aName.isEmpty()) {
                k++ // stray character
            }
        }
    }

    private fun local(n: String) = n.substringAfterLast(':')

    private fun decode(t: String): String {
        if ('&' !in t) return t
        val sb = StringBuilder(t.length)
        var k = 0
        while (k < t.length) {
            val c = t[k]
            if (c == '&') {
                val semi = t.indexOf(';', k)
                if (semi in (k + 2)..(k + 10)) {
                    val ent = t.substring(k + 1, semi)
                    val rep: String? = when {
                        ent == "amp" -> "&"; ent == "lt" -> "<"; ent == "gt" -> ">"; ent == "quot" -> "\""; ent == "apos" -> "'"
                        ent.startsWith("#x") || ent.startsWith("#X") -> ent.drop(2).toIntOrNull(16)?.let(::codePoint)
                        ent.startsWith("#") -> ent.drop(1).toIntOrNull()?.let(::codePoint)
                        else -> null
                    }
                    if (rep != null) { sb.append(rep); k = semi + 1; continue }
                }
            }
            sb.append(c); k++
        }
        return sb.toString()
    }

    private fun codePoint(cp: Int): String? = when {
        cp < 0 || cp > 0x10FFFF -> null
        cp < 0x10000 -> cp.toChar().toString()
        else -> { val v = cp - 0x10000; charArrayOf((0xD800 + (v shr 10)).toChar(), (0xDC00 + (v and 0x3FF)).toChar()).concatToString() }
    }
}
