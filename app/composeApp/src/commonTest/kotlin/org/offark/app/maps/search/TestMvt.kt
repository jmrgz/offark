package org.offark.app.maps.search

import kotlin.math.PI
import kotlin.math.ln
import kotlin.math.roundToInt
import kotlin.math.tan
import kotlin.math.cos

/** Minimal Mapbox Vector Tile encoder for the search tests (Protomaps-like layers). */
internal object TestMvt {
    class F(val type: Int, val props: Map<String, Any>, val pts: List<Pair<Double, Double>>) // pts = (lat, lon)

    fun point(lat: Double, lon: Double, vararg props: Pair<String, Any>) = F(1, mapOf(*props), listOf(lat to lon))
    fun line(pts: List<Pair<Double, Double>>, vararg props: Pair<String, Any>) = F(2, mapOf(*props), pts)

    private class W {
        val b = ArrayList<Byte>()
        fun varint(v0: Long) { var v = v0; while (v and 0x7fL.inv() != 0L) { b += ((v and 0x7f) or 0x80).toByte(); v = v ushr 7 }; b += v.toByte() }
        fun key(field: Int, wire: Int) = varint(((field shl 3) or wire).toLong())
        fun bytes(field: Int, data: ByteArray) { key(field, 2); varint(data.size.toLong()); data.forEach { b += it } }
        fun string(field: Int, s: String) = bytes(field, s.encodeToByteArray())
        fun out() = b.toByteArray()
    }

    private fun zig(v: Int): Long = ((v shl 1) xor (v shr 31)).toLong() and 0xffffffffL

    fun fx(lon: Double, z: Int) = (lon + 180.0) / 360.0 * (1 shl z)
    fun fy(lat: Double, z: Int): Double { val r = lat * PI / 180; return (1 - ln(tan(r) + 1 / cos(r)) / PI) / 2 * (1 shl z) }

    /** Tile [z]/[x]/[y] with these layers (extent 4096). */
    fun tile(z: Int, x: Int, y: Int, layers: Map<String, List<F>>): ByteArray {
        val t = W()
        for ((name, feats) in layers) {
            val l = W()
            l.key(15, 0); l.varint(2)
            l.string(1, name)
            val keys = ArrayList<String>(); val values = ArrayList<Any>()
            for (f in feats) {
                val fw = W()
                fw.key(3, 0); fw.varint(f.type.toLong())
                val tags = W()
                for ((k, v) in f.props) {
                    var ki = keys.indexOf(k); if (ki < 0) { keys += k; ki = keys.size - 1 }
                    var vi = values.indexOf(v); if (vi < 0) { values += v; vi = values.size - 1 }
                    tags.varint(ki.toLong()); tags.varint(vi.toLong())
                }
                fw.bytes(2, tags.out())
                val g = W()
                var cx = 0; var cy = 0
                f.pts.forEachIndexed { i, (lat, lon) ->
                    if (i == 0) g.varint(((1 shl 3) or 1).toLong())
                    if (i == 1) g.varint((((f.pts.size - 1) shl 3) or 2).toLong())
                    val px = ((fx(lon, z) - x) * 4096).roundToInt(); val py = ((fy(lat, z) - y) * 4096).roundToInt()
                    g.varint(zig(px - cx)); g.varint(zig(py - cy)); cx = px; cy = py
                }
                fw.bytes(4, g.out())
                l.bytes(2, fw.out())
            }
            keys.forEach { l.string(3, it) }
            for (v in values) {
                val vw = W()
                when (v) { is String -> vw.string(1, v); is Int -> { vw.key(4, 0); vw.varint(v.toLong()) }; else -> vw.string(1, v.toString()) }
                l.bytes(4, vw.out())
            }
            l.key(5, 0); l.varint(4096)
            t.bytes(3, l.out())
        }
        return t.out()
    }

    /** A ZoneScan over tiles given in memory. */
    fun scan(z: Int, tiles: List<Triple<Int, Int, ByteArray>>) = object : ZoneScan {
        override val maxZoom = z
        override fun forEachTile(z: Int, block: (x: Int, y: Int, mvt: ByteArray, done: Float) -> Unit) {
            tiles.forEachIndexed { i, (x, y, b) -> block(x, y, b, i.toFloat() / tiles.size) }
        }
    }

    fun build(z: Int, tiles: List<Triple<Int, Int, ByteArray>>, segmentRecords: Int = SearchIndex.SEGMENT_RECORDS): SearchIndexReader {
        val out = ArrayList<Byte>()
        val sink = object : ByteSink { override fun write(b: ByteArray, off: Int, len: Int) { for (i in off until off + len) out += b[i] } }
        SearchIndexBuilder.build(scan(z, tiles), sink, "test", { 0L }, segmentRecords = segmentRecords)
        return SearchIndexReader(MemoryIndex(out.toByteArray()))
    }
}
