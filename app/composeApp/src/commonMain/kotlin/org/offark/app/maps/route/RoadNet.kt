package org.offark.app.maps.route

import kotlin.math.floor
import kotlin.math.sqrt

/** Where the blocks come from (built from a zone's tiles, or from the disk cache). Null = no map there. */
fun interface BlockSource {
    fun block(bx: Int, by: Int): RoadBlock?
}

/** A route found: points (lat, lon) from start to end, length and time for its mode. */
class RoadPath(val lats: DoubleArray, val lons: DoubleArray, val metres: Double, val seconds: Double)

sealed interface RouteOutcome {
    class Found(val path: RoadPath) : RouteOutcome
    /** The start or the end is not near any way this mode may use. */
    data object NoRoad : RouteOutcome
    /** The ways do not join (an island, a private estate, a missing piece of map). */
    data object NotFound : RouteOutcome
    /** The search outgrew the phone's memory budget. */
    data object TooBig : RouteOutcome
}

/**
 * The network of the loaded blocks, joined where their ways were cut on the shared edge, and the A* search
 * over it (cost = seconds for the [TravelMode]; estimate = straight distance at the mode's top speed, so the
 * route found is the quickest the network has). Blocks are loaded as the search reaches their edge.
 *
 * Node ids are Longs: block slot · 2^32 + node of the block.
 */
class RoadNet(private val source: BlockSource, private val maxNodes: Int = 2_500_000) {
    private val blocks = ArrayList<RoadBlock>()
    private val slots = HashMap<Long, Int>()          // block key -> slot, or -1 when there is no map
    private val links = ArrayList<HashMap<Int, LongArray>>()
    var loadedNodes = 0; private set
    val loadedBlocks: Int get() = blocks.size

    private fun key(bx: Int, by: Int) = (bx.toLong() shl 32) or (by.toLong() and 0xffffffffL)

    /** Slot of block ([bx], [by]), loading it (and joining it to its loaded neighbours); -1 if no map there. */
    fun slot(bx: Int, by: Int): Int {
        slots[key(bx, by)]?.let { return it }
        val b = source.block(bx, by)
        if (b == null || b.nodes == 0) { slots[key(bx, by)] = -1; return -1 }
        val s = blocks.size
        blocks += b; links += HashMap(); slots[key(bx, by)] = s
        loadedNodes += b.nodes
        slots[key(bx - 1, by)]?.takeIf { it >= 0 }?.let { join(it, blocks[it].east, s, b.west, vertical = true) }
        slots[key(bx + 1, by)]?.takeIf { it >= 0 }?.let { join(s, b.east, it, blocks[it].west, vertical = true) }
        slots[key(bx, by - 1)]?.takeIf { it >= 0 }?.let { join(it, blocks[it].south, s, b.north, vertical = false) }
        slots[key(bx, by + 1)]?.takeIf { it >= 0 }?.let { join(s, b.south, it, blocks[it].north, vertical = false) }
        return s
    }

    fun block(slot: Int): RoadBlock = blocks[slot]

    /** Joins the cut ends on the shared edge of two blocks: each end to the nearest within [JOIN_UNITS]. */
    private fun join(sa: Int, a: IntArray, sb: Int, b: IntArray, vertical: Boolean) {
        if (a.isEmpty() || b.isEmpty()) return
        val ba = blocks[sa]; val bb = blocks[sb]
        fun pa(i: Int) = if (vertical) ba.ny[a[i]] else ba.nx[a[i]]
        fun pb(i: Int) = if (vertical) bb.ny[b[i]] else bb.nx[b[i]]
        var j = 0
        for (i in a.indices) {
            val v = pa(i)
            while (j < b.size && pb(j) < v - JOIN_UNITS) j++
            var best = -1; var bd = JOIN_UNITS + 1
            var k = j
            while (k < b.size && pb(k) <= v + JOIN_UNITS) { val d = kotlin.math.abs(pb(k) - v); if (d < bd) { bd = d; best = k }; k++ }
            if (best < 0) continue
            link(sa, a[i], id(sb, b[best])); link(sb, b[best], id(sa, a[i]))
        }
    }

    private fun link(s: Int, n: Int, to: Long) {
        val m = links[s]
        val old = m[n]
        if (old == null) m[n] = longArrayOf(to) else if (to !in old) m[n] = old + to
    }

    fun id(slot: Int, node: Int): Long = (slot.toLong() shl 32) or node.toLong()
    private fun slotOf(id: Long) = (id ushr 32).toInt()
    private fun nodeOf(id: Long) = (id and 0xffffffffL).toInt()

    fun x(id: Long): Int = blocks[slotOf(id)].nx[nodeOf(id)]
    fun y(id: Long): Int = blocks[slotOf(id)].ny[nodeOf(id)]

    /** Makes sure the blocks beyond the edge [node] lies on are loaded (and so joined). */
    private fun reach(slot: Int, node: Int) {
        val b = blocks[slot]
        if (!b.onEdge(node)) return
        val x = b.nx[node]; val y = b.ny[node]
        if (x == b.x0) slot(b.bx - 1, b.by)
        if (x == b.x1) slot(b.bx + 1, b.by)
        if (y == b.y0) slot(b.bx, b.by - 1)
        if (y == b.y1) slot(b.bx, b.by + 1)
    }

    /**
     * The node to start from (or arrive at) for [lat], [lon]: among the nearest that [mode] may use, the first
     * that is part of the wider network (not a car park or a cut-off path). Null if none within [maxM].
     */
    fun snap(lat: Double, lon: Double, mode: TravelMode, maxM: Double = 2_000.0): Long? {
        val gx = RoadBlock.lonToX(lon); val gy = RoadBlock.latToY(lat)
        val bx = floor(gx / RoadBlock.SPAN).toInt(); val by = floor(gy / RoadBlock.SPAN).toInt()
        val mpu = RoadBlock.metresPerUnit(lat)
        val r = maxM / mpu
        val cands = ArrayList<Pair<Double, Long>>()
        for (dy in -1..1) for (dx in -1..1) {
            val b0x = (bx + dx) * RoadBlock.SPAN; val b0y = (by + dy) * RoadBlock.SPAN
            // Neighbouring blocks only when the point is close enough to them.
            if (dx != 0 && (if (dx < 0) gx - b0x - RoadBlock.SPAN else b0x - gx) > r) continue
            if (dy != 0 && (if (dy < 0) gy - b0y - RoadBlock.SPAN else b0y - gy) > r) continue
            val s = slot(bx + dx, by + dy).takeIf { it >= 0 } ?: continue
            val b = blocks[s]
            for (n in 0 until b.nodes) {
                val ddx = b.nx[n] - gx; val ddy = b.ny[n] - gy
                val d = sqrt(ddx * ddx + ddy * ddy)
                if (d > r || !usable(b, n, mode)) continue
                cands += d to id(s, n)
            }
        }
        if (cands.isEmpty()) return null
        cands.sortBy { it.first }
        for ((_, n) in cands.take(25)) if (wide(n, mode)) return n
        return cands[0].second
    }

    private fun usable(b: RoadBlock, n: Int, mode: TravelMode): Boolean {
        for (k in b.off[n] until b.off[n + 1]) { val e = b.adj[k] shr 1; if (mode.allows(b.ecls[e], b.eflags[e].toInt())) return true }
        return false
    }

    /** True when [start] reaches [WIDE] nodes or a block edge through ways [mode] may use (either direction). */
    private fun wide(start: Long, mode: TravelMode): Boolean {
        val seen = HashSet<Long>(); val stack = ArrayList<Long>()
        seen += start; stack += start
        while (stack.isNotEmpty()) {
            val v = stack.removeAt(stack.size - 1)
            val s = slotOf(v); val n = nodeOf(v); val b = blocks[s]
            if (b.onEdge(n) || seen.size >= WIDE) return true
            for (k in b.off[n] until b.off[n + 1]) {
                val e = b.adj[k] shr 1
                if (!mode.allows(b.ecls[e], b.eflags[e].toInt())) continue
                val o = id(s, if (b.adj[k] and 1 == 0) b.eb[e] else b.ea[e])
                if (seen.add(o)) stack += o
            }
        }
        return false
    }

    /**
     * Quickest route from [from] to [to] (snapped nodes) for [mode]. [checkCancel] is called now and then and may
     * throw to stop.
     */
    fun route(from: Long, to: Long, mode: TravelMode, checkCancel: () -> Unit = {}): RouteOutcome {
        val tx = x(to).toDouble(); val ty = y(to).toDouble()
        val mpu = RoadBlock.metresPerUnit(RoadBlock.yToLat(ty))
        // Units per second at top speed, a little faster than real (the scale changes with latitude).
        val k = mpu / mode.vmax * 0.98
        fun h(x: Int, y: Int): Float { val dx = x - tx; val dy = y - ty; return (sqrt(dx * dx + dy * dy) * k).toFloat() }

        val g = ArrayList<FloatArray?>(); val prev = ArrayList<LongArray?>()
        fun gOf(s: Int): FloatArray {
            while (g.size <= s) { g += null; prev += null }
            return g[s] ?: FloatArray(blocks[s].nodes) { Float.POSITIVE_INFINITY }.also { g[s] = it; prev[s] = LongArray(blocks[s].nodes) { -1L } }
        }
        val heap = Heap()
        gOf(slotOf(from))[nodeOf(from)] = 0f
        heap.push(h(x(from), y(from)), from)
        var pops = 0
        while (heap.size > 0) {
            val f = heap.topKey(); val v = heap.pop()
            val s = slotOf(v); val n = nodeOf(v)
            val gv = gOf(s)[n]
            if (f > gv + h(blocks[s].nx[n], blocks[s].ny[n]) + 1e-3f) continue // stale entry
            if (v == to) return RouteOutcome.Found(path(from, to, g, prev))
            if (++pops and 0x3fff == 0) { checkCancel(); if (pops > maxNodes * 2) return RouteOutcome.TooBig }
            reach(s, n)
            if (loadedNodes > maxNodes) return RouteOutcome.TooBig
            val b = blocks[s]
            for (q in b.off[n] until b.off[n + 1]) {
                val e = b.adj[q] shr 1; val fwd = b.adj[q] and 1 == 0
                val c = mode.seconds(b.ecls[e], b.eflags[e].toInt(), b.elen[e], fwd)
                if (c < 0f) continue
                val o = if (fwd) b.eb[e] else b.ea[e]
                val go = gOf(s)
                val nc = gv + c
                if (nc < go[o]) { go[o] = nc; prev[s]!![o] = v; heap.push(nc + h(b.nx[o], b.ny[o]), id(s, o)) }
            }
            links[s][n]?.let { outs ->
                for (o in outs) {
                    val so = slotOf(o); val no = nodeOf(o); val go = gOf(so)
                    if (gv < go[no]) { go[no] = gv; prev[so]!![no] = v; heap.push(gv + h(blocks[so].nx[no], blocks[so].ny[no]), o) }
                }
            }
        }
        return RouteOutcome.NotFound
    }

    private fun path(from: Long, to: Long, g: ArrayList<FloatArray?>, prev: ArrayList<LongArray?>): RoadPath {
        val ids = ArrayList<Long>()
        var v = to
        while (true) { ids += v; if (v == from) break; v = prev[slotOf(v)]!![nodeOf(v)]; if (v < 0) break }
        ids.reverse()
        val lats = DoubleArray(ids.size); val lons = DoubleArray(ids.size)
        var metres = 0.0
        for (i in ids.indices) {
            lats[i] = RoadBlock.yToLat(y(ids[i]).toDouble()); lons[i] = RoadBlock.xToLon(x(ids[i]).toDouble())
            if (i > 0) {
                val dx = (x(ids[i]) - x(ids[i - 1])).toDouble(); val dy = (y(ids[i]) - y(ids[i - 1])).toDouble()
                metres += sqrt(dx * dx + dy * dy) * RoadBlock.metresPerUnit(lats[i])
            }
        }
        return RoadPath(lats, lons, metres, g[slotOf(to)]!![nodeOf(to)].toDouble())
    }

    /** Binary min-heap of (key, id) in primitive arrays. */
    private class Heap {
        private var k = FloatArray(1024); private var v = LongArray(1024); var size = 0; private set
        fun push(key: Float, id: Long) {
            if (size == k.size) { k = k.copyOf(size * 2); v = v.copyOf(size * 2) }
            var i = size++
            while (i > 0) { val p = (i - 1) / 2; if (k[p] <= key) break; k[i] = k[p]; v[i] = v[p]; i = p }
            k[i] = key; v[i] = id
        }
        fun topKey(): Float = k[0]
        fun pop(): Long {
            val top = v[0]
            val lk = k[--size]; val lv = v[size]
            var i = 0
            while (true) {
                var c = 2 * i + 1
                if (c >= size) break
                if (c + 1 < size && k[c + 1] < k[c]) c++
                if (k[c] >= lk) break
                k[i] = k[c]; v[i] = v[c]; i = c
            }
            if (size > 0) { k[i] = lk; v[i] = lv }
            return top
        }
    }

    companion object {
        /** Cut ends on the two sides of a block edge closer than this are the same way (~1 m). */
        const val JOIN_UNITS = 4
        /** A start whose network reaches this many nodes is not an island. */
        const val WIDE = 1_500
    }
}
