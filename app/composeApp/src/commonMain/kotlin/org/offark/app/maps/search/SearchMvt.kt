package org.offark.app.maps.search

import org.offark.app.maps.poi.TileMath

/*
 * Mapbox Vector Tile 2.1 reader for the place search: names of the `places`, `pois`, `roads` and
 * `water` layers of the Protomaps basemap (v4 schema), plus the street lines and the house numbers
 * (`buildings` layer, kind `address`) for "Calle Mayor 5". Bad data never throws to the caller: the
 * tile (or the feature) is skipped. Unlike PoiMvt (points of `pois` only) it reads lines and polygons.
 */
internal class Pbf(val b: ByteArray, var i: Int, val end: Int) {
    fun more() = i < end
    fun varint(): Long {
        var r = 0L; var s = 0
        while (true) {
            val c = b[i++].toInt() and 0xff
            r = r or ((c and 0x7f).toLong() shl s); s += 7
            if (c < 0x80) return r
            if (s > 63) throw IllegalStateException("varint")
        }
    }
    fun skip(w: Int) {
        when (w) {
            0 -> varint()
            1 -> i += 8
            2 -> { val l = varint().toInt(); i += l }
            5 -> i += 4
            else -> throw IllegalStateException("wire type $w")
        }
        if (i > end) throw IllegalStateException("truncated")
    }
    fun string(): String { val l = varint().toInt(); val s = b.decodeToString(i, i + l); i += l; return s }
    fun sub(): Pbf { val l = varint().toInt(); val s = Pbf(b, i, i + l); i += l; if (i > end) throw IllegalStateException("truncated"); return s }
}

/** One layer of a tile: keys, values and the (still encoded) features. */
internal class MvtLayer(val name: String, val extent: Int, val keys: List<String>, val values: List<Any?>, val features: List<MvtFeature>) {
    fun key(k: String): Int = keys.indexOf(k)
    /** Value of key index [k] in feature [f] (null when absent). */
    fun value(f: MvtFeature, k: Int): Any? {
        if (k < 0) return null
        val t = f.tags
        var i = 0
        while (i + 1 < t.size) { if (t[i] == k) return values.getOrNull(t[i + 1]); i += 2 }
        return null
    }
    fun string(f: MvtFeature, k: Int): String? = (value(f, k) as? String)?.takeIf { it.isNotBlank() }
}

internal class MvtFeature(val type: Int, val tags: IntArray, private val geom: ByteArray, private val g0: Int, private val g1: Int) {
    /** Geometry as parts (points, lines or rings) of x,y pairs in tile units. */
    fun parts(): List<IntArray> {
        val out = ArrayList<IntArray>(1)
        val g = Pbf(geom, g0, g1)
        var x = 0; var y = 0
        var cur = IntArrayList()
        while (g.more()) {
            val c = g.varint().toInt()
            val id = c and 7; val n = c shr 3
            when (id) {
                1 -> repeat(n) {
                    if (cur.size > 0) { out += cur.toArray(); cur = IntArrayList() }
                    x += zig(g.varint()); y += zig(g.varint()); cur.add(x); cur.add(y)
                    if (type == 1) { out += cur.toArray(); cur = IntArrayList() }
                }
                2 -> repeat(n) { x += zig(g.varint()); y += zig(g.varint()); cur.add(x); cur.add(y) }
                7 -> {}
                else -> return out
            }
        }
        if (cur.size > 0) out += cur.toArray()
        return out
    }

    /**
     * A point that stands for the feature: the point itself, the middle vertex of the longest line, the
     * average of a polygon's outer ring. Null if there is no geometry.
     */
    fun anchor(): Pair<Double, Double>? {
        val ps = parts()
        if (ps.isEmpty()) return null
        return when (type) {
            1 -> ps[0][0].toDouble() to ps[0][1].toDouble()
            2 -> { val l = ps.maxBy { it.size }; val m = (l.size / 2) / 2 * 2; l[m].toDouble() to l[m + 1].toDouble() }
            else -> {
                val r = ps[0]; var sx = 0.0; var sy = 0.0; val n = r.size / 2
                for (i in 0 until n) { sx += r[2 * i]; sy += r[2 * i + 1] }
                sx / n to sy / n
            }
        }
    }

    private fun zig(v: Long): Int = ((v ushr 1) xor -(v and 1)).toInt()
}

internal class IntArrayList(cap: Int = 8) {
    var a = IntArray(cap); var size = 0
    fun add(v: Int) { if (size == a.size) a = a.copyOf(a.size * 2); a[size++] = v }
    fun toArray(): IntArray = a.copyOf(size)
}

internal object SearchMvt {
    /** Layers of [tile] whose name is in [wanted] (others are skipped without decoding their values). */
    fun layers(tile: ByteArray, wanted: Set<String>): List<MvtLayer> = runCatching {
        val out = ArrayList<MvtLayer>()
        val t = Pbf(tile, 0, tile.size)
        while (t.more()) {
            val key = t.varint().toInt()
            if (key shr 3 == 3 && key and 7 == 2) layer(t.sub(), wanted)?.let { out += it } else t.skip(key and 7)
        }
        out
    }.getOrDefault(emptyList())

    private fun layer(l: Pbf, wanted: Set<String>): MvtLayer? {
        var name: String? = null
        val keys = ArrayList<String>()
        val values = ArrayList<Any?>()
        val feats = ArrayList<MvtFeature>()
        var extent = 4096
        while (l.more()) {
            val key = l.varint().toInt()
            when (key shr 3) {
                1 -> { name = l.string(); if (name !in wanted) return null }
                2 -> feature(l.sub())?.let { feats += it }
                3 -> keys += l.string()
                4 -> values += value(l.sub())
                5 -> extent = l.varint().toInt()
                else -> l.skip(key and 7)
            }
        }
        val n = name ?: return null
        if (n !in wanted) return null
        return MvtLayer(n, extent, keys, values, feats)
    }

    private fun feature(f: Pbf): MvtFeature? {
        var tags = IntArray(0); var type = 0; var g0 = -1; var g1 = -1
        while (f.more()) {
            val key = f.varint().toInt()
            when {
                key shr 3 == 2 && key and 7 == 2 -> {
                    val p = f.sub(); val l = IntArrayList()
                    while (p.more()) l.add(p.varint().toInt())
                    tags = l.toArray()
                }
                key shr 3 == 3 && key and 7 == 0 -> type = f.varint().toInt()
                key shr 3 == 4 && key and 7 == 2 -> { val g = f.sub(); g0 = g.i; g1 = g.end }
                else -> f.skip(key and 7)
            }
        }
        if (g0 < 0) return null
        return MvtFeature(type, tags, f.b, g0, g1)
    }

    private fun value(v: Pbf): Any? {
        var r: Any? = null
        while (v.more()) {
            val key = v.varint().toInt()
            r = when (key shr 3) {
                1 -> v.string()
                2 -> { val bits = le(v.b, v.i, 4).toInt(); v.i += 4; Float.fromBits(bits).toDouble() }
                3 -> { val bits = le(v.b, v.i, 8); v.i += 8; Double.fromBits(bits) }
                4, 5 -> v.varint()
                6 -> v.varint().let { (it ushr 1) xor -(it and 1) }
                7 -> v.varint() != 0L
                else -> { v.skip(key and 7); r }
            }
        }
        return r
    }

    private fun le(b: ByteArray, i: Int, n: Int): Long {
        var r = 0L
        for (k in n - 1 downTo 0) r = (r shl 8) or (b[i + k].toLong() and 0xff)
        return r
    }

    /** Tile units -> (lat, lon). */
    fun toLatLon(z: Int, x: Int, y: Int, extent: Int, px: Double, py: Double): Pair<Double, Double> =
        TileMath.yToLat(y + py / extent, z) to TileMath.xToLon(x + px / extent, z)

    // ------------------------------------------------------------------ names for the index
    /** One searchable name found in a tile. */
    data class Named(val cls: Int, val kind: String, val rank: Int, val name: String, val alt: String, val lat: Double, val lon: Double)

    private val indexLayers = setOf("places", "pois", "roads", "water")

    /**
     * Named features of tile [z]/[x]/[y]: places (with the Spanish and English names as alternatives), named
     * pois, named roads and named water. Points outside the tile (in its buffer) are kept; the index dedupes.
     */
    fun named(tile: ByteArray, z: Int, x: Int, y: Int, out: (Named) -> Unit) {
        for (l in layers(tile, indexLayers)) {
            val cls = when (l.name) { "places" -> SearchIndex.PLACE; "pois" -> SearchIndex.POI; "roads" -> SearchIndex.ROAD; else -> SearchIndex.WATER }
            val kName = l.key("name"); if (kName < 0) continue
            val kKind = l.key("kind"); val kEs = l.key("name:es"); val kEn = l.key("name:en")
            val kRank = if (cls == SearchIndex.PLACE) l.key("population_rank") else -1
            val kDetail = if (cls == SearchIndex.PLACE) l.key("kind_detail") else -1
            for (f in l.features) {
                val name = l.string(f, kName) ?: continue
                var kind = l.string(f, kKind) ?: ""
                // Places: "city", "town", "village", "hamlet", "suburb"… say more than "locality" / "neighbourhood".
                if (kDetail >= 0 && kind != "country" && kind != "region") l.string(f, kDetail)?.let { kind = it }
                if (cls == SearchIndex.POI && kind in SearchIndex.SKIP_POIS) continue
                val a = runCatching { f.anchor() }.getOrNull() ?: continue
                val (lat, lon) = toLatLon(z, x, y, l.extent, a.first, a.second)
                if (lat !in -85.06..85.06 || lon !in -180.0..180.0) continue
                val es = l.string(f, kEs)?.takeIf { it != name }
                val en = l.string(f, kEn)?.takeIf { it != name && it != es }
                val alt = buildString {
                    if (es != null) append("es:").append(es)
                    if (en != null) { if (isNotEmpty()) append(SearchIndex.ALT_SEP); append("en:").append(en) }
                }
                val rank = ((l.value(f, kRank) as? Number)?.toInt() ?: 0).coerceIn(0, 255)
                out(Named(cls, kind, rank, name, alt, lat, lon))
            }
        }
    }

    // ------------------------------------------------------------------ "Calle Mayor 5"
    private val addrLayers = setOf("roads", "buildings")

    /**
     * Lines of the road called [streetKey] (SearchText.key) and the address points numbered [number]
     * (folded) in tile [z]/[x]/[y], in global tile units of zoom [z] (x + px/extent).
     */
    fun streetAndNumbers(tile: ByteArray, z: Int, x: Int, y: Int, streetKey: String, number: String): Pair<List<DoubleArray>, List<Pair<Double, Double>>> {
        val lines = ArrayList<DoubleArray>()
        val pts = ArrayList<Pair<Double, Double>>()
        for (l in layers(tile, addrLayers)) {
            val e = l.extent.toDouble()
            if (l.name == "roads") {
                val kName = l.key("name"); if (kName < 0) continue
                for (f in l.features) {
                    val n = l.string(f, kName) ?: continue
                    if (SearchText.key(n) != streetKey) continue
                    for (p in f.parts()) lines += DoubleArray(p.size) { i -> (if (i % 2 == 0) x else y) + p[i] / e }
                }
            } else {
                val kNum = l.key("addr_housenumber"); if (kNum < 0) continue
                for (f in l.features) {
                    val n = l.value(f, kNum)?.toString() ?: continue
                    if (SearchText.key(n).replace(" ", "") != number) continue
                    val a = f.anchor() ?: continue
                    pts += (x + a.first / e) to (y + a.second / e)
                }
            }
        }
        return lines to pts
    }
}
