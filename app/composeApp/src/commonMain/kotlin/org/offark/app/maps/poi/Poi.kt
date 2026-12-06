package org.offark.app.maps.poi

import org.offark.app.maps.mine.Leg
import org.offark.app.maps.mine.PointType
import kotlin.math.PI
import kotlin.math.atan
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.ln
import kotlin.math.sinh
import kotlin.math.tan

/*
 * "Lugares útiles" (maps M3, docs/BACKLOG.md F2): hospitals, pharmacies, drinking water, shelters…
 * taken from the `pois` layer of the Protomaps basemap (v4 schema) that is ALREADY inside the
 * installed zones. Nothing is downloaded: if a zone has no such place (or no zone covers the area),
 * the layer is simply empty.
 *
 * Data note (measured on Madrid, build 20261117): `hospital`, `police`, `fire_station`, `fuel`,
 * `clinic`, `supermarket` are in z13–z14 tiles; `pharmacy`, `drinking_water`, `water_point`,
 * `shelter`, `convenience`, `toilets` only in **z15** tiles (min_zoom 16–17). Zones cut at z14 (the
 * builder's default until 17 nov 2026, now z15) have none of them. `fountain` is left out: the basemap does not keep
 * `drinking_water=yes`, so a decorative fountain cannot be told from a drinkable one.
 *
 * The same kinds feed the map style (tools/maps/build-map-styles.mjs, POI_GROUPS: keep both in sync;
 * PoiStyleSyncTest checks it).
 */

/** One toggleable layer of useful places. [key] is stored in preferences and in the style layer ids (never rename). */
enum class PoiGroup(
    val key: String,
    val emoji: String,
    val color: String,
    val kinds: List<String>,
    /** Type given to "Guardar en mis puntos". */
    val pointType: PointType,
) {
    HEALTH("health", "🏥", "#D32F2F", listOf("hospital", "clinic", "doctors"), PointType.MEDS),
    PHARMACY("pharmacy", "💊", "#2E7D32", listOf("pharmacy"), PointType.MEDS),
    WATER("water", "💧", "#1E88C9", listOf("drinking_water", "water_point"), PointType.WATER),
    SHELTER("shelter", "🛖", "#8D6E3F", listOf("shelter", "alpine_hut", "wilderness_hut", "refugee_site", "hostel"), PointType.HOME),
    EMERGENCY("emergency", "🚒", "#E65100", listOf("fire_station", "police"), PointType.OTHER),
    FUEL("fuel", "⛽", "#5D6B78", listOf("fuel"), PointType.FUEL),
    FOOD("food", "🛒", "#D9822B", listOf("supermarket", "convenience", "marketplace"), PointType.FOOD);

    companion object {
        private val byKind: Map<String, PoiGroup> = entries.flatMap { g -> g.kinds.map { it to g } }.toMap()
        fun ofKind(kind: String?): PoiGroup? = kind?.let { byKind[it] }
        fun of(key: String?): PoiGroup? = entries.firstOrNull { it.key == key }
        val allKinds: Set<String> get() = byKind.keys
    }
}

/** Rows of "Lo más cercano" (a hospital is not the same as a health centre when it matters). */
enum class NearCategory(val key: String, val group: PoiGroup, val kinds: Set<String>) {
    HOSPITAL("hospital", PoiGroup.HEALTH, setOf("hospital")),
    CLINIC("clinic", PoiGroup.HEALTH, setOf("clinic", "doctors")),
    PHARMACY("pharmacy", PoiGroup.PHARMACY, setOf("pharmacy")),
    WATER("water", PoiGroup.WATER, setOf("drinking_water", "water_point")),
    SHELTER("shelter", PoiGroup.SHELTER, PoiGroup.SHELTER.kinds.toSet());

    /** Kinds that exist only in z15 tiles: a zone cut at z14 never has them. */
    val needsZ15: Boolean get() = this == PHARMACY || this == WATER
}

/** A useful place: from a tap on the map or from the nearest search. */
data class PoiHit(val kind: String, val name: String?, val lat: Double, val lon: Double) {
    val group: PoiGroup? get() = PoiGroup.ofKind(kind)
}

data class PoiNear(val poi: PoiHit, val distanceM: Double)

// ---------------------------------------------------------------------------
// Tiles
// ---------------------------------------------------------------------------

/** Vector tiles of one installed zone, for the nearest search (Android: the PMTiles file, read in place). */
interface PoiTiles {
    val maxZoom: Int
    /** minLon, minLat, maxLon, maxLat (empty = unknown) */
    val bbox: List<Double>
    /** Decompressed MVT bytes, or null when the zone has no such tile. */
    fun tile(z: Int, x: Int, y: Int): ByteArray?
}

object TileMath {
    fun lonToX(lon: Double, z: Int): Int = floor((lon + 180.0) / 360.0 * (1 shl z)).toInt().coerceIn(0, (1 shl z) - 1)
    fun latToY(lat: Double, z: Int): Int {
        val r = lat.coerceIn(-85.05112878, 85.05112878) * PI / 180
        return floor((1 - ln(tan(r) + 1 / cos(r)) / PI) / 2 * (1 shl z)).toInt().coerceIn(0, (1 shl z) - 1)
    }
    fun xToLon(x: Double, z: Int): Double = x / (1 shl z) * 360.0 - 180.0
    fun yToLat(y: Double, z: Int): Double = atan(sinh(PI * (1 - 2 * y / (1 shl z)))) * 180 / PI
    /** Width of one tile on the ground at [lat], metres. */
    fun tileMetres(lat: Double, z: Int): Double = 40_075_016.686 * cos(lat * PI / 180) / (1 shl z)
}

// ---------------------------------------------------------------------------
// MVT (Mapbox Vector Tile 2.1) reader: just the `pois` layer, points only
// ---------------------------------------------------------------------------
object PoiMvt {
    private class Buf(val b: ByteArray, var i: Int, val end: Int) {
        fun more() = i < end
        fun varint(): Long {
            var r = 0L; var s = 0
            while (true) {
                val c = b[i++].toInt() and 0xff
                r = r or ((c and 0x7f).toLong() shl s); s += 7
                if (c < 0x80) return r
            }
        }
        /** Skips a field of wire type [w]. */
        fun skip(w: Int) {
            when (w) {
                0 -> varint()
                1 -> i += 8
                2 -> { val l = varint().toInt(); i += l }
                5 -> i += 4
                else -> throw IllegalStateException("wire type $w")
            }
        }
        fun string(): String { val l = varint().toInt(); val s = b.decodeToString(i, i + l); i += l; return s }
        fun sub(): Buf { val l = varint().toInt(); val s = Buf(b, i, i + l); i += l; return s }
    }

    /**
     * Places of the `pois` layer of tile [z]/[x]/[y] whose kind is in [kinds] (all kinds if null).
     * [lang]: preferred `name:<lang>`, else `name`. Bad data never throws: the tile is skipped.
     */
    fun pois(tile: ByteArray, z: Int, x: Int, y: Int, kinds: Set<String>?, lang: String): List<PoiHit> = runCatching {
        val out = ArrayList<PoiHit>()
        val t = Buf(tile, 0, tile.size)
        while (t.more()) {
            val key = t.varint().toInt()
            if (key shr 3 == 3 && key and 7 == 2) {
                readLayer(t.sub(), z, x, y, kinds, "name:$lang", out)
            } else t.skip(key and 7)
        }
        out
    }.getOrDefault(emptyList())

    private fun readLayer(l: Buf, z: Int, tx: Int, ty: Int, kinds: Set<String>?, localKey: String, out: MutableList<PoiHit>) {
        var name: String? = null
        val keys = ArrayList<String>()
        val values = ArrayList<String?>()
        val features = ArrayList<Buf>()
        var extent = 4096
        while (l.more()) {
            val key = l.varint().toInt()
            when (key shr 3) {
                1 -> name = l.string().also { if (it != "pois") return }
                2 -> features += l.sub()
                3 -> keys += l.string()
                4 -> values += value(l.sub())
                5 -> extent = l.varint().toInt()
                else -> l.skip(key and 7)
            }
        }
        if (name != "pois") return
        val kindKey = keys.indexOf("kind")
        val nameKey = keys.indexOf("name")
        val localKeyIdx = keys.indexOf(localKey)
        if (kindKey < 0) return
        for (f in features) {
            var tags: IntArray? = null
            var geom: Buf? = null
            while (f.more()) {
                val key = f.varint().toInt()
                when {
                    key shr 3 == 2 && key and 7 == 2 -> {
                        val p = f.sub(); val list = ArrayList<Int>()
                        while (p.more()) list += p.varint().toInt()
                        tags = list.toIntArray()
                    }
                    key shr 3 == 4 && key and 7 == 2 -> geom = f.sub()
                    else -> f.skip(key and 7)
                }
            }
            val tg = tags ?: continue
            var kind: String? = null; var nm: String? = null; var local: String? = null
            var k = 0
            while (k + 1 < tg.size) {
                when (tg[k]) {
                    kindKey -> kind = values.getOrNull(tg[k + 1])
                    nameKey -> nm = values.getOrNull(tg[k + 1])
                    localKeyIdx -> local = values.getOrNull(tg[k + 1])
                }
                k += 2
            }
            if (kind == null || (kinds != null && kind !in kinds)) continue
            val g = geom ?: continue
            // First MoveTo of the geometry (Protomaps pois are points; for anything else, its first vertex).
            if (!g.more()) continue
            val cmd = g.varint().toInt()
            if (cmd and 7 != 1 || cmd shr 3 < 1) continue
            val px = zigzag(g.varint()); val py = zigzag(g.varint())
            val lon = TileMath.xToLon(tx + px.toDouble() / extent, z)
            val lat = TileMath.yToLat(ty + py.toDouble() / extent, z)
            out += PoiHit(kind, (local ?: nm)?.takeIf { it.isNotBlank() }, lat, lon)
        }
    }

    private fun zigzag(v: Long): Long = (v ushr 1) xor -(v and 1)

    private fun value(v: Buf): String? {
        var r: String? = null
        while (v.more()) {
            val key = v.varint().toInt()
            if (key shr 3 == 1 && key and 7 == 2) r = v.string() else v.skip(key and 7)
        }
        return r
    }
}

// ---------------------------------------------------------------------------
// "Lo más cercano": ring search over the tiles around a point
// ---------------------------------------------------------------------------
object PoiSearch {
    /** Highest zoom read: Protomaps puts every place in its z15 tiles. */
    const val MAX_ZOOM = 15

    /**
     * Nearest places of each category from ([lat], [lon]), up to [perCategory] each, within [maxRadiusM].
     * Reads the tiles of every zone ring by ring around the point and stops as soon as no unread tile can
     * hold anything closer (or after [maxTiles] tiles per zone: 2 100 covers the 25 km radius at z15, ~22
     * rings, the zones' zoom since 17 nov 2026). Duplicates from overlapping zones are merged.
     */
    fun nearest(
        zones: List<PoiTiles>, lat: Double, lon: Double, categories: List<NearCategory>, lang: String,
        perCategory: Int = 3, maxRadiusM: Double = 25_000.0, maxTiles: Int = 2_100,
    ): Map<NearCategory, List<PoiNear>> {
        val kinds = categories.flatMap { it.kinds }.toSet()
        val found = HashMap<NearCategory, MutableList<PoiNear>>()
        val seen = HashSet<String>()
        for (zone in zones) {
            val z = minOf(zone.maxZoom, MAX_ZOOM)
            if (z < 12) continue // a world map: no places worth listing
            val b = zone.bbox
            val cx = TileMath.lonToX(lon, z); val cy = TileMath.latToY(lat, z)
            val tileM = TileMath.tileMetres(lat, z)
            val n = 1 shl z
            var read = 0
            var r = 0
            while (true) {
                for ((x, y) in ring(cx, cy, r)) {
                    if (y < 0 || y >= n) continue
                    val xx = ((x % n) + n) % n
                    if (b.size == 4 && !tileTouches(b, xx, y, z)) continue
                    val bytes = zone.tile(z, xx, y) ?: continue
                    read++
                    for (p in PoiMvt.pois(bytes, z, xx, y, kinds, lang)) {
                        val id = p.kind + "|" + (p.lat * 1e5).toLong() + "|" + (p.lon * 1e5).toLong()
                        if (!seen.add(id)) continue
                        val d = Leg.between(lat, lon, p.lat, p.lon).distanceM
                        if (d > maxRadiusM) continue
                        categories.filter { p.kind in it.kinds }.forEach { c -> found.getOrPut(c) { ArrayList() } += PoiNear(p, d) }
                    }
                }
                // Every tile not read yet is at least r tile widths away.
                val reach = r * tileM
                val done = categories.all { c ->
                    val l = found[c].orEmpty()
                    l.size >= perCategory && l.sortedBy { it.distanceM }[perCategory - 1].distanceM <= reach
                }
                r++
                if (done || reach > maxRadiusM || read >= maxTiles || r > n) break
            }
        }
        return categories.associateWith { c -> found[c].orEmpty().sortedBy { it.distanceM }.take(perCategory) }
    }

    /** Tiles at Chebyshev distance [r] from ([cx], [cy]). */
    internal fun ring(cx: Int, cy: Int, r: Int): List<Pair<Int, Int>> {
        if (r == 0) return listOf(cx to cy)
        val out = ArrayList<Pair<Int, Int>>(8 * r)
        for (dx in -r..r) { out += (cx + dx) to (cy - r); out += (cx + dx) to (cy + r) }
        for (dy in -r + 1 until r) { out += (cx - r) to (cy + dy); out += (cx + r) to (cy + dy) }
        return out
    }

    private fun tileTouches(b: List<Double>, x: Int, y: Int, z: Int): Boolean {
        val w = TileMath.xToLon(x.toDouble(), z); val e = TileMath.xToLon(x + 1.0, z)
        val north = TileMath.yToLat(y.toDouble(), z); val south = TileMath.yToLat(y + 1.0, z)
        return e >= b[0] && w <= b[2] && north >= b[1] && south <= b[3]
    }

    /** True when every zone covering the point is cut below z15, so pharmacies and water points cannot be in it. */
    fun lacksDetail(zones: List<PoiTiles>, lat: Double, lon: Double): Boolean {
        val covering = zones.filter { it.bbox.size == 4 && lon >= it.bbox[0] && lon <= it.bbox[2] && lat >= it.bbox[1] && lat <= it.bbox[3] && it.maxZoom >= 12 }
        return covering.isNotEmpty() && covering.all { it.maxZoom < MAX_ZOOM }
    }
}
