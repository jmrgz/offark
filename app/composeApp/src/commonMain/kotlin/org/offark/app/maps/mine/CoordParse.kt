package org.offark.app.maps.mine

import org.offark.app.tools.algo.Coords

/**
 * Reads coordinates typed (or pasted) by the user, in whatever format a paper map, a GPS unit or
 * a message gives them. Accepted:
 *  - decimal: "40.4168, -3.7038", "40,4168; -3,7038", "40.4168N 3.7038W", "N40.4168 W3.7038"
 *  - degrees, minutes, seconds: 40°25'00.5"N 3°42'13.7"W, "40 25 0.5 N 3 42 13.7 O" (O = oeste)
 *  - degrees + decimal minutes: 40°25.008'N 3°42.228'W
 *  - signed with degree symbols: 40°25'00.5" -3°42'13.7"
 *  - UTM (WGS84): "30T 440291 4474254", "30 T 440291E 4474254N"
 * Longitude first is accepted when hemisphere letters say so. Returns (lat, lon) or null.
 */
object CoordParse {
    private val utm = Regex("""^(\d{1,2})\s*([C-HJ-NP-X])\s+(\d{1,7}(?:[.,]\d+)?)\s*(?:M?E)?\s*[,;]?\s*(\d{1,8}(?:[.,]\d+)?)\s*(?:M?N)?$""")
    private val number = Regex("""\d+(?:[.,]\d+)?""")
    private val signedDeg = Regex("""([-+−]?)\s*(\d+(?:[.,]\d+)?)\s*°\s*(?:(\d+(?:[.,]\d+)?)\s*['′]\s*)?(?:(\d+(?:[.,]\d+)?)\s*(?:["″]|''))?""")

    fun parse(text: String): Pair<Double, Double>? {
        val s = text.trim().uppercase().replace('º', '°').replace('˚', '°').replace("’", "'").replace("”", "\"").replace(Regex("\\s+"), " ")
        if (s.isEmpty()) return null
        parseUtm(s)?.let { return it }
        if (s.none { it in "NSEWO" }) {
            if ('°' in s) return parseSignedDegrees(s)
            return Coords.parseDecimalPair(s)
        }
        return parseHemispheres(s)
    }

    private fun num(t: String) = t.replace(',', '.').toDoubleOrNull()

    private fun parseUtm(s: String): Pair<Double, Double>? {
        val m = utm.matchEntire(s) ?: return null
        val zone = m.groupValues[1].toInt()
        val band = m.groupValues[2][0]
        val e = num(m.groupValues[3]) ?: return null
        val n = num(m.groupValues[4]) ?: return null
        if (zone !in 1..60 || e !in 100_000.0..900_000.0 || n !in 0.0..10_000_000.0) return null
        val (lat, lon) = Coords.fromUtm(zone, band < 'N', e, n)
        return if (Coords.isValid(lat, lon)) lat to lon else null
    }

    private fun parseSignedDegrees(s: String): Pair<Double, Double>? {
        val ms = signedDeg.findAll(s).toList()
        if (ms.size != 2) return null
        val v = ms.map { m ->
            val d = num(m.groupValues[2]) ?: return null
            val mi = m.groupValues[3].takeIf { it.isNotEmpty() }?.let { num(it) ?: return null } ?: 0.0
            val se = m.groupValues[4].takeIf { it.isNotEmpty() }?.let { num(it) ?: return null } ?: 0.0
            if (mi >= 60 || se >= 60) return null
            val abs = d + mi / 60 + se / 3600
            if (m.groupValues[1].isNotEmpty() && m.groupValues[1] != "+") -abs else abs
        }
        return v[0].let { lat -> if (Coords.isValid(lat, v[1])) lat to v[1] else null }
    }

    /** Two components, each with one hemisphere letter (all prefixes or all suffixes). */
    private fun parseHemispheres(s: String): Pair<Double, Double>? {
        val letters = s.indices.filter { s[it] in "NSEWO" }
        if (letters.size != 2) return null
        val prefix = s.first() in "NSEWO"
        val suffix = s.last() in "NSEWO"
        if (prefix == suffix) return null
        val parts = if (suffix) listOf(s.substring(0, letters[0] + 1), s.substring(letters[0] + 1))
        else listOf(s.substring(0, letters[1]), s.substring(letters[1]))
        var lat: Double? = null
        var lon: Double? = null
        for (p in parts) {
            val hemi = p.first { it in "NSEWO" }
            // A decimal comma would split "40,4168" in two numbers; a separator comma sits next to a space or the end.
            val body = p.replace(Regex(""",\s*$"""), "").replace(Regex("""^\s*[,;]"""), "")
            val ns = number.findAll(body).map { it.value }.toList()
            if (ns.isEmpty() || ns.size > 3) return null
            val d = num(ns[0]) ?: return null
            val mi = ns.getOrNull(1)?.let { num(it) ?: return null } ?: 0.0
            val se = ns.getOrNull(2)?.let { num(it) ?: return null } ?: 0.0
            if (mi >= 60 || se >= 60) return null
            val v = (d + mi / 60 + se / 3600) * if (hemi in "SWO") -1 else 1
            when (hemi) {
                'N', 'S' -> { if (lat != null) return null; lat = v }
                else -> { if (lon != null) return null; lon = v }
            }
        }
        val la = lat ?: return null
        val lo = lon ?: return null
        return if (Coords.isValid(la, lo)) la to lo else null
    }
}
