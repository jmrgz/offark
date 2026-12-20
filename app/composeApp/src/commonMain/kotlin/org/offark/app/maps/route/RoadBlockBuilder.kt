package org.offark.app.maps.route

import org.offark.app.maps.search.SearchMvt
import kotlin.math.floor
import kotlin.math.roundToInt
import kotlin.math.sqrt

/**
 * Builds a [RoadBlock] from the z15 tiles of its area (Protomaps `roads` layer). What the tiles lack, and
 * how it is mended (measured on central Madrid, 24 tiles, 20 Dec 2026):
 *  - Streets are whole lines, not split where they cross: 5 725 crossings had no shared point. Two ways that
 *    cross at ground level (neither a bridge nor a tunnel) get a node where they cross.
 *  - Many lines stop a hair short of the way they meet (T junctions whose shared vertex was simplified
 *    away, sidewalks that end at the kerb, cuts at tile edges): an end used by one line only is joined to
 *    the nearest way within [SNAP_M].
 *  - A line near a tile edge is in both tiles (the tile buffer): exact repeats are dropped; partial ones
 *    overlap and are joined by the rule above.
 * With both rules 98 % of the nodes were in one network and routes were 1–18 % longer than the straight
 * line (Sol → Atocha 1 757 m, as one walks it).
 *
 * Everything is cut at the block's edges, so two neighbouring blocks end their ways on the same line and
 * RoadNet joins them there (within a metre).
 */
object RoadBlockBuilder {
    const val SNAP_M = 3.0
    private const val CELL = 256
    private val LAYERS = setOf("roads")

    /** Builds block ([bx], [by]) from [tile] (decompressed z15 MVT, or null where the map has none). */
    fun build(bx: Int, by: Int, tile: (tx: Int, ty: Int) -> ByteArray?, checkCancel: () -> Unit = {}): RoadBlock {
        val s = Segments(bx, by)
        val t0x = bx * RoadBlock.TILES; val t0y = by * RoadBlock.TILES
        for (ty in t0y until t0y + RoadBlock.TILES) for (tx in t0x until t0x + RoadBlock.TILES) {
            checkCancel()
            val mvt = tile(tx, ty) ?: continue
            s.addTile(mvt, tx, ty)
        }
        checkCancel()
        return s.assemble()
    }

    /** The ways of one block, cut to it and without exact repeats, before they become a network. */
    class Segments(val bx: Int, val by: Int) {
        private val x0 = bx * RoadBlock.SPAN; private val y0 = by * RoadBlock.SPAN
        private val x1 = x0 + RoadBlock.SPAN; private val y1 = y0 + RoadBlock.SPAN
        internal var ax = IntArray(1024); internal var ay = IntArray(1024)
        internal var qx = IntArray(1024); internal var qy = IntArray(1024)
        internal var cls = ByteArray(1024); internal var fl = IntArray(1024)
        var size = 0; private set
        private val seen = HashSet<Long>()

        /** Adds the ways of one decompressed z15 tile ([tx], [ty]). */
        fun addTile(mvt: ByteArray, tx: Int, ty: Int) {
            for (l in SearchMvt.layers(mvt, LAYERS)) {
                val kKind = l.key("kind"); val kDetail = l.key("kind_detail"); val kOneway = l.key("oneway")
                val kAccess = l.key("access"); val kBridge = l.key("is_bridge"); val kTunnel = l.key("is_tunnel")
                val scale = RoadBlock.EXTENT.toDouble() / l.extent
                for (f in l.features) {
                    if (f.type != 2) continue
                    val c = RoadClass.of(l.string(f, kKind), l.string(f, kDetail)) ?: continue
                    val flags = RoadClass.flags(l.value(f, kOneway), l.value(f, kAccess), l.value(f, kBridge), l.value(f, kTunnel))
                    for (p in f.parts()) {
                        var px = 0; var py = 0
                        for (i in 0 until p.size / 2) {
                            val gx = tx * RoadBlock.EXTENT + (p[2 * i] * scale).roundToInt()
                            val gy = ty * RoadBlock.EXTENT + (p[2 * i + 1] * scale).roundToInt()
                            if (i > 0) add(px, py, gx, gy, c, flags)
                            px = gx; py = gy
                        }
                    }
                }
            }
        }

        /** Adds one straight piece of way (global units), cut to the block. */
        fun add(ax0: Int, ay0: Int, bx0: Int, by0: Int, c: Byte, flags: Int) {
            if (ax0 == bx0 && ay0 == by0) return
            // Liang–Barsky
            val dx = (bx0 - ax0).toDouble(); val dy = (by0 - ay0).toDouble()
            var t0 = 0.0; var t1 = 1.0
            fun edge(p: Double, q: Double): Boolean {
                if (p == 0.0) return q >= 0
                val r = q / p
                if (p < 0) { if (r > t1) return false; if (r > t0) t0 = r } else { if (r < t0) return false; if (r < t1) t1 = r }
                return true
            }
            if (!edge(-dx, (ax0 - x0).toDouble()) || !edge(dx, (x1 - ax0).toDouble()) ||
                !edge(-dy, (ay0 - y0).toDouble()) || !edge(dy, (y1 - ay0).toDouble())) return
            val sx = if (t0 == 0.0) ax0 else (ax0 + t0 * dx).roundToInt().coerceIn(x0, x1)
            val sy = if (t0 == 0.0) ay0 else (ay0 + t0 * dy).roundToInt().coerceIn(y0, y1)
            val ex = if (t1 == 1.0) bx0 else (ax0 + t1 * dx).roundToInt().coerceIn(x0, x1)
            val ey = if (t1 == 1.0) by0 else (ay0 + t1 * dy).roundToInt().coerceIn(y0, y1)
            if (sx == ex && sy == ey) return
            // Exact repeats (the same piece in two tiles' buffers), whichever way it was drawn.
            val first = sx < ex || (sx == ex && sy < ey)
            val key = if (first) hash4(sx, sy, ex, ey) else hash4(ex, ey, sx, sy)
            if (!seen.add(key)) return
            if (size == ax.size) grow()
            ax[size] = sx; ay[size] = sy; qx[size] = ex; qy[size] = ey; cls[size] = c; fl[size] = flags
            size++
        }

        private fun grow() {
            val n = ax.size * 2
            ax = ax.copyOf(n); ay = ay.copyOf(n); qx = qx.copyOf(n); qy = qy.copyOf(n); cls = cls.copyOf(n); fl = fl.copyOf(n)
        }

        private fun onBox(x: Int, y: Int) = x == x0 || x == x1 || y == y0 || y == y1

        /** Joins crossings and loose ends and makes the network. */
        fun assemble(): RoadBlock {
            val n = size
            val mpu = RoadBlock.metresPerUnit(RoadBlock.yToLat(y0 + RoadBlock.SPAN / 2.0))
            // How many pieces end at each point.
            val ends = HashMap<Long, Int>(n * 2)
            for (i in 0 until n) { ends.inc(pack(ax[i], ay[i])); ends.inc(pack(qx[i], qy[i])) }

            // Grid of cells (CSR) holding the pieces whose box touches them.
            val side = RoadBlock.SPAN / CELL
            fun cell(v: Int, o: Int) = ((v - o) / CELL).coerceIn(0, side - 1)
            val count = IntArray(side * side + 1)
            for (i in 0 until n) forCells(i, ::cell) { c -> count[c + 1]++ }
            for (c in 0 until side * side) count[c + 1] += count[c]
            val items = IntArray(count[side * side]); val fill = count.copyOf(side * side)
            for (i in 0 until n) forCells(i, ::cell) { c -> items[fill[c]++] = i }

            val sp = Splits()
            // 1) Ways that cross at ground level get a common node (each pair once: in the cell of the crossing).
            for (c in 0 until side * side) {
                val from = count[c]; val to = count[c + 1]
                for (u in from until to) {
                    val i = items[u]
                    if (fl[i] and RoadClass.F_GRADE != 0) continue
                    for (v in u + 1 until to) {
                        val j = items[v]
                        if (fl[j] and RoadClass.F_GRADE != 0) continue
                        if (shareEnd(i, j)) continue
                        val hit = cross(i, j) ?: continue
                        val px = hit[0]; val py = hit[1]
                        if (cell(floor(px).toInt(), x0) + cell(floor(py).toInt(), y0) * side != c) continue
                        val rx = px.roundToInt(); val ry = py.roundToInt()
                        sp.add(i, hit[2], rx, ry); sp.add(j, hit[3], rx, ry)
                    }
                }
            }
            // 2) Loose ends (used by one piece, not cut by the block edge) join the nearest way within SNAP_M.
            val r = SNAP_M / mpu
            val links = ArrayList<IntArray>() // x, y, x, y, class, flags
            for (i in 0 until n) for (end in 0..1) {
                val px = if (end == 0) ax[i] else qx[i]; val py = if (end == 0) ay[i] else qy[i]
                if (ends[pack(px, py)] != 1 || onBox(px, py)) continue
                var best = r; var bk = -1; var bt = 0.0
                val cx0 = cell((px - r).toInt(), x0); val cx1 = cell((px + r).toInt() + 1, x0)
                val cy0 = cell((py - r).toInt(), y0); val cy1 = cell((py + r).toInt() + 1, y0)
                for (cy in cy0..cy1) for (cx in cx0..cx1) {
                    val c = cx + cy * side
                    for (u in count[c] until count[c + 1]) {
                        val k = items[u]
                        if (k == i) continue
                        if ((fl[k] xor fl[i]) and RoadClass.F_GRADE != 0) continue
                        if ((ax[k] == px && ay[k] == py) || (qx[k] == px && qy[k] == py)) continue
                        val dx = (qx[k] - ax[k]).toDouble(); val dy = (qy[k] - ay[k]).toDouble()
                        val l2 = dx * dx + dy * dy
                        val t = (((px - ax[k]) * dx + (py - ay[k]) * dy) / l2).coerceIn(0.0, 1.0)
                        val ex = ax[k] + t * dx - px; val ey = ay[k] + t * dy - py
                        val d = sqrt(ex * ex + ey * ey)
                        if (d < best) { best = d; bk = k; bt = t }
                    }
                }
                if (bk < 0) continue
                val qxk: Int; val qyk: Int
                when {
                    bt <= 0.0 -> { qxk = ax[bk]; qyk = ay[bk] }
                    bt >= 1.0 -> { qxk = qx[bk]; qyk = qy[bk] }
                    else -> {
                        qxk = (ax[bk] + bt * (qx[bk] - ax[bk])).roundToInt(); qyk = (ay[bk] + bt * (qy[bk] - ay[bk])).roundToInt()
                        sp.add(bk, bt, qxk, qyk)
                    }
                }
                if (qxk != px || qyk != py) links += intArrayOf(px, py, qxk, qyk, cls[i].toInt(), (fl[i] and ACCESS) or RoadClass.F_CONNECTOR)
            }

            // 3) The network: every piece cut at its split points; nodes shared by position.
            val g = GraphOut(mpu)
            val order = sp.sorted()
            var o = 0
            for (i in 0 until n) {
                var lx = ax[i]; var ly = ay[i]
                while (o < order.size && sp.seg[order[o]] < i) o++
                while (o < order.size && sp.seg[order[o]] == i) {
                    val k = order[o++]
                    val sx = sp.x[k]; val sy = sp.y[k]
                    if (sx != lx || sy != ly) { g.edge(lx, ly, sx, sy, cls[i], fl[i]); lx = sx; ly = sy }
                }
                if (qx[i] != lx || qy[i] != ly) g.edge(lx, ly, qx[i], qy[i], cls[i], fl[i])
            }
            for (l in links) g.edge(l[0], l[1], l[2], l[3], l[4].toByte(), l[5])
            return g.block(bx, by)
        }

        private inline fun forCells(i: Int, cell: (Int, Int) -> Int, f: (Int) -> Unit) {
            val side = RoadBlock.SPAN / CELL
            val cx0 = cell(minOf(ax[i], qx[i]), x0); val cx1 = cell(maxOf(ax[i], qx[i]), x0)
            val cy0 = cell(minOf(ay[i], qy[i]), y0); val cy1 = cell(maxOf(ay[i], qy[i]), y0)
            for (cy in cy0..cy1) for (cx in cx0..cx1) f(cx + cy * side)
        }

        private fun shareEnd(i: Int, j: Int): Boolean =
            (ax[i] == ax[j] && ay[i] == ay[j]) || (ax[i] == qx[j] && ay[i] == qy[j]) ||
                (qx[i] == ax[j] && qy[i] == ay[j]) || (qx[i] == qx[j] && qy[i] == qy[j])

        /** Proper crossing of pieces [i] and [j]: x, y, t along i, u along j; null if they do not cross. */
        private fun cross(i: Int, j: Int): DoubleArray? {
            val rx = (qx[i] - ax[i]).toDouble(); val ry = (qy[i] - ay[i]).toDouble()
            val sx = (qx[j] - ax[j]).toDouble(); val sy = (qy[j] - ay[j]).toDouble()
            val d = rx * sy - ry * sx
            if (d == 0.0) return null
            val wx = (ax[j] - ax[i]).toDouble(); val wy = (ay[j] - ay[i]).toDouble()
            val t = (wx * sy - wy * sx) / d
            val u = (wx * ry - wy * rx) / d
            if (t <= EPS || t >= 1 - EPS || u <= EPS || u >= 1 - EPS) return null
            return doubleArrayOf(ax[i] + t * rx, ay[i] + t * ry, t, u)
        }
    }

    private const val EPS = 1e-9
    private const val ACCESS = RoadClass.F_ACCESS_NO or RoadClass.F_ACCESS_PRIVATE or RoadClass.F_ACCESS_DEST

    /** Points where pieces are cut: piece, position along it (0..1), and the point. */
    private class Splits {
        var seg = IntArray(256); var t = DoubleArray(256); var x = IntArray(256); var y = IntArray(256); var n = 0
        fun add(s: Int, tt: Double, px: Int, py: Int) {
            if (n == seg.size) { val m = n * 2; seg = seg.copyOf(m); t = t.copyOf(m); x = x.copyOf(m); y = y.copyOf(m) }
            seg[n] = s; t[n] = tt; x[n] = px; y[n] = py; n++
        }
        fun sorted(): IntArray = (0 until n).sortedWith(compareBy<Int> { seg[it] }.thenBy { t[it] }).toIntArray()
    }

    /** Collects nodes (by position) and edges (each pair of nodes once). */
    private class GraphOut(private val mpu: Double) {
        private val ids = HashMap<Long, Int>()
        private var nx = IntArray(1024); private var ny = IntArray(1024); private var nn = 0
        private var ea = IntArray(1024); private var eb = IntArray(1024); private var el = FloatArray(1024)
        private var ec = ByteArray(1024); private var ef = ByteArray(1024); private var ne = 0
        private val pairs = HashSet<Long>()

        private fun node(x: Int, y: Int): Int = ids.getOrPut(pack(x, y)) {
            if (nn == nx.size) { nx = nx.copyOf(nn * 2); ny = ny.copyOf(nn * 2) }
            nx[nn] = x; ny[nn] = y; nn++
        }

        fun edge(x0: Int, y0: Int, x1: Int, y1: Int, c: Byte, f: Int) {
            val a = node(x0, y0); val b = node(x1, y1)
            if (a == b) return
            if (!pairs.add(if (a < b) (a.toLong() shl 32) or b.toLong() else (b.toLong() shl 32) or a.toLong())) return
            if (ne == ea.size) { val m = ne * 2; ea = ea.copyOf(m); eb = eb.copyOf(m); el = el.copyOf(m); ec = ec.copyOf(m); ef = ef.copyOf(m) }
            val dx = (x1 - x0).toDouble(); val dy = (y1 - y0).toDouble()
            ea[ne] = a; eb[ne] = b; el[ne] = (sqrt(dx * dx + dy * dy) * mpu).toFloat(); ec[ne] = c; ef[ne] = f.toByte(); ne++
        }

        fun block(bx: Int, by: Int) = RoadBlock(bx, by, nx.copyOf(nn), ny.copyOf(nn), ea.copyOf(ne), eb.copyOf(ne), el.copyOf(ne), ec.copyOf(ne), ef.copyOf(ne))
    }

    internal fun pack(x: Int, y: Int): Long = (x.toLong() shl 32) or (y.toLong() and 0xffffffffL)

    private fun HashMap<Long, Int>.inc(k: Long) { this[k] = (this[k] ?: 0) + 1 }

    private fun hash4(a: Int, b: Int, c: Int, d: Int): Long {
        var h = a.toLong() * -0x61c8864680b583ebL
        h = (h xor b.toLong()) * -0x40a7b892e31b1a47L
        h = (h xor c.toLong()) * -0x61c8864680b583ebL
        h = (h xor d.toLong()) * -0x40a7b892e31b1a47L
        return h xor (h ushr 31)
    }

}
