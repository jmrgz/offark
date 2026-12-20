package org.offark.app.maps.route

import kotlin.math.PI
import kotlin.math.atan
import kotlin.math.cos

/**
 * The walkable/drivable ways of one block of the map: a z[BLOCK_Z] tile, i.e. 8 × 8 tiles of z15, about
 * 7.5 km across in Spain. A zone's network is made of these blocks, each built once from the zone's z15
 * tiles and kept on disk (RouteStore); a route loads the blocks it reaches, so there is no distance limit
 * inside the downloaded maps and memory grows with the area searched, not with the size of the zone.
 *
 * Coordinates are "global units": z15 tile units (extent 4096), x = tileX · 4096 + px, which fit an Int
 * (2^27 across the world; one unit ≈ 0.23 m in Madrid, 0.3 m at the equator).
 *
 * Memory, all primitive arrays: per node x, y and the CSR offset (12 B); per edge both ends, length, class,
 * flags (14 B) plus two adjacency entries (8 B). With ~1.2 edges per node that is ~38 B per node, plus
 * ~12 B per node while a search runs (cost and back pointer). A dense city block (Madrid centre: ~2 100
 * nodes per z15 tile, 135 000 per block) takes ~5 MB; a rural one a few hundred kB.
 */
class RoadBlock(
    val bx: Int, val by: Int,
    val nx: IntArray, val ny: IntArray,
    val ea: IntArray, val eb: IntArray, val elen: FloatArray, val ecls: ByteArray, val eflags: ByteArray,
) {
    val nodes: Int get() = nx.size
    val edges: Int get() = ea.size
    val x0: Int get() = bx * SPAN
    val y0: Int get() = by * SPAN
    val x1: Int get() = x0 + SPAN
    val y1: Int get() = y0 + SPAN

    /** Adjacency (CSR): for node n, entries adj[off[n] until off[n+1]] = edge · 2 + (0 if n is its first node, else 1). */
    val off = IntArray(nodes + 1)
    val adj = IntArray(edges * 2)

    init {
        for (e in 0 until edges) { off[ea[e] + 1]++; off[eb[e] + 1]++ }
        for (i in 0 until nodes) off[i + 1] += off[i]
        val fill = off.copyOf(nodes)
        for (e in 0 until edges) { adj[fill[ea[e]]++] = e * 2; adj[fill[eb[e]]++] = e * 2 + 1 }
    }

    /** Nodes on each side of the block (where the ways were cut), sorted along the side. */
    val west: IntArray by lazy { side { nx[it] == x0 }.sortedBy(ny) }
    val east: IntArray by lazy { side { nx[it] == x1 }.sortedBy(ny) }
    val north: IntArray by lazy { side { ny[it] == y0 }.sortedBy(nx) }
    val south: IntArray by lazy { side { ny[it] == y1 }.sortedBy(nx) }

    fun onEdge(n: Int): Boolean = nx[n] == x0 || nx[n] == x1 || ny[n] == y0 || ny[n] == y1

    private inline fun side(pred: (Int) -> Boolean): IntArray {
        var c = 0
        for (i in 0 until nodes) if (pred(i)) c++
        val out = IntArray(c); var k = 0
        for (i in 0 until nodes) if (pred(i)) out[k++] = i
        return out
    }

    private fun IntArray.sortedBy(key: IntArray): IntArray = toTypedArray().sortedBy { key[it] }.toIntArray()

    /** Metres per global unit in this block (at its middle latitude). */
    val metresPerUnit: Double by lazy { metresPerUnit(yToLat(y0 + SPAN / 2.0)) }

    /** Serialized: magic, version, block, counts, then varints (coordinates relative to the block). */
    fun encode(): ByteArray {
        val w = Bytes(16 + nodes * 6 + edges * 12)
        w.int(MAGIC); w.byte(VERSION); w.int(bx); w.int(by); w.varint(nodes); w.varint(edges)
        for (i in 0 until nodes) { w.zig(nx[i] - x0); w.zig(ny[i] - y0) }
        for (e in 0 until edges) {
            w.varint(ea[e]); w.varint(eb[e]); w.varint((elen[e] * 10).toInt().coerceAtLeast(0)); w.byte(ecls[e].toInt()); w.byte(eflags[e].toInt())
        }
        return w.toByteArray()
    }

    companion object {
        const val BLOCK_Z = 12
        const val TILE_Z = 15
        const val EXTENT = 4096
        /** Tiles of z15 per block side. */
        const val TILES = 1 shl (TILE_Z - BLOCK_Z)
        const val SPAN = TILES * EXTENT
        /** Global units across the world. */
        const val WORLD = (1 shl TILE_Z) * EXTENT
        private const val MAGIC = 0x4f524231 // "ORB1"
        private const val VERSION = 1

        fun decode(b: ByteArray): RoadBlock? = runCatching {
            val r = BytesIn(b)
            if (r.int() != MAGIC || r.byte() != VERSION) return null
            val bx = r.int(); val by = r.int(); val n = r.varint(); val m = r.varint()
            val x0 = bx * SPAN; val y0 = by * SPAN
            val nx = IntArray(n); val ny = IntArray(n)
            for (i in 0 until n) { nx[i] = x0 + r.zig(); ny[i] = y0 + r.zig() }
            val ea = IntArray(m); val eb = IntArray(m); val el = FloatArray(m); val ec = ByteArray(m); val ef = ByteArray(m)
            for (e in 0 until m) {
                ea[e] = r.varint(); eb[e] = r.varint(); el[e] = r.varint() / 10f; ec[e] = r.byte().toByte(); ef[e] = r.byte().toByte()
                if (ea[e] !in 0 until n || eb[e] !in 0 until n || ec[e] !in 0 until RoadClass.COUNT) return null
            }
            RoadBlock(bx, by, nx, ny, ea, eb, el, ec, ef)
        }.getOrNull()

        fun lonToX(lon: Double): Double = (lon + 180.0) / 360.0 * WORLD
        fun latToY(lat: Double): Double {
            val r = lat.coerceIn(-85.05112878, 85.05112878) * PI / 180
            return (1 - kotlin.math.ln(kotlin.math.tan(r) + 1 / cos(r)) / PI) / 2 * WORLD
        }
        fun xToLon(x: Double): Double = x / WORLD * 360.0 - 180.0
        fun yToLat(y: Double): Double = atan(kotlin.math.sinh(PI * (1 - 2 * y / WORLD))) * 180 / PI
        fun metresPerUnit(lat: Double): Double = 40_075_016.686 * cos(lat * PI / 180) / WORLD

    }
}

/** Little growable byte writer (varints, zigzag, big-endian ints). */
internal class Bytes(cap: Int = 64) {
    private var a = ByteArray(cap); private var n = 0
    private fun room(k: Int) { if (n + k > a.size) a = a.copyOf(maxOf(a.size * 2, n + k)) }
    fun byte(v: Int) { room(1); a[n++] = v.toByte() }
    fun int(v: Int) { room(4); for (s in 24 downTo 0 step 8) a[n++] = (v ushr s).toByte() }
    fun varint(v0: Int) { var v = v0; room(5); while (v and 0x7f.inv() != 0) { a[n++] = ((v and 0x7f) or 0x80).toByte(); v = v ushr 7 }; a[n++] = v.toByte() }
    fun zig(v: Int) = varint((v shl 1) xor (v shr 31))
    fun toByteArray(): ByteArray = a.copyOf(n)
}

internal class BytesIn(private val a: ByteArray) {
    private var i = 0
    fun byte(): Int = a[i++].toInt() and 0xff
    fun int(): Int { var v = 0; repeat(4) { v = (v shl 8) or byte() }; return v }
    fun varint(): Int { var r = 0; var s = 0; while (true) { val c = byte(); r = r or ((c and 0x7f) shl s); if (c < 0x80) return r; s += 7; if (s > 28) error("varint") } }
    fun zig(): Int { val v = varint(); return (v ushr 1) xor -(v and 1) }
}
