package org.offark.app.games.ajedrez

import kotlin.math.abs
import kotlin.random.Random

/**
 * Chess rules and a small machine player, on a mutable board with make/unmake (fast enough for a
 * 3-ply search on a phone). Squares: rank * 8 + file, a1 = 0, h8 = 63. Pieces: 1 pawn, 2 knight,
 * 3 bishop, 4 rook, 5 queen, 6 king; positive white, negative black. A move is an Int:
 * from | to << 6 | promotion piece << 12.
 */
internal class Pos(
    val b: IntArray,
    var white: Boolean,
    /** 1 white short, 2 white long, 4 black short, 8 black long. */
    var castle: Int,
    var ep: Int,
    var half: Int,
) {
    private val uCap = IntArray(MAX_PLY)
    private val uCastle = IntArray(MAX_PLY)
    private val uEp = IntArray(MAX_PLY)
    private val uHalf = IntArray(MAX_PLY)
    private var sp = 0

    fun copy() = Pos(b.copyOf(), white, castle, ep, half)

    fun kingSq(w: Boolean): Int {
        val k = if (w) 6 else -6
        for (i in 0 until 64) if (b[i] == k) return i
        return -1
    }

    /** Is [sq] attacked by the side [byWhite]? */
    fun attacked(sq: Int, byWhite: Boolean): Boolean {
        if (sq < 0) return false
        val s = if (byWhite) 1 else -1
        val f = sq and 7
        val r = sq shr 3
        val pr = r - s
        if (pr in 0..7) {
            if (f > 0 && b[pr * 8 + f - 1] == s) return true
            if (f < 7 && b[pr * 8 + f + 1] == s) return true
        }
        for (t in KNIGHT[sq]) if (b[t] == 2 * s) return true
        for (t in KING[sq]) if (b[t] == 6 * s) return true
        for (d in 0 until 8) {
            val diag = d >= 4
            for (t in RAYS[d][sq]) {
                val p = b[t]
                if (p == 0) continue
                if (p == 5 * s || p == (if (diag) 3 else 4) * s) return true
                break
            }
        }
        return false
    }

    fun inCheck(): Boolean = attacked(kingSq(white), !white)

    /** Pseudo-legal moves into [buf]; returns how many. [capturesOnly] for the quiescence search. */
    fun pseudo(buf: IntArray, capturesOnly: Boolean = false): Int {
        var n = 0
        val s = if (white) 1 else -1
        fun add(from: Int, to: Int, promo: Int = 0) { buf[n++] = from or (to shl 6) or (promo shl 12) }
        for (from in 0 until 64) {
            val p = b[from] * s
            if (p <= 0) continue
            when (p) {
                1 -> {
                    val f = from and 7
                    val r = from shr 3
                    val r2 = r + s
                    val last = if (white) 7 else 0
                    val startRank = if (white) 1 else 6
                    fun pawn(to: Int) {
                        if (r2 == last) { add(from, to, 5); add(from, to, 4); add(from, to, 3); add(from, to, 2) } else add(from, to)
                    }
                    val one = r2 * 8 + f
                    if (b[one] == 0 && (!capturesOnly || r2 == last)) {
                        pawn(one)
                        if (!capturesOnly && r == startRank && b[one + 8 * s] == 0) add(from, one + 8 * s)
                    }
                    for (df in intArrayOf(-1, 1)) {
                        val f2 = f + df
                        if (f2 !in 0..7) continue
                        val t = r2 * 8 + f2
                        if (b[t] * s < 0 || t == ep) pawn(t)
                    }
                }
                2, 6 -> {
                    for (t in if (p == 2) KNIGHT[from] else KING[from]) {
                        val q = b[t] * s
                        if (q < 0 || (q == 0 && !capturesOnly)) add(from, t)
                    }
                    if (p == 6 && !capturesOnly) castling(from, s) { to -> add(from, to) }
                }
                else -> {
                    val d0 = if (p == 4) 0 else if (p == 3) 4 else 0
                    val d1 = if (p == 3) 8 else if (p == 4) 4 else 8
                    for (d in d0 until d1) for (t in RAYS[d][from]) {
                        val q = b[t] * s
                        if (q > 0) break
                        if (q < 0) { add(from, t); break }
                        if (!capturesOnly) add(from, t)
                    }
                }
            }
        }
        return n
    }

    private inline fun castling(from: Int, s: Int, add: (Int) -> Unit) {
        val base = if (s > 0) 0 else 56
        if (from != base + 4) return
        val short = if (s > 0) 1 else 4
        val long = if (s > 0) 2 else 8
        val enemyWhite = s < 0
        if (castle and short != 0 && b[base + 5] == 0 && b[base + 6] == 0 && b[base + 7] == 4 * s &&
            !attacked(base + 4, enemyWhite) && !attacked(base + 5, enemyWhite) && !attacked(base + 6, enemyWhite)
        ) add(base + 6)
        if (castle and long != 0 && b[base + 3] == 0 && b[base + 2] == 0 && b[base + 1] == 0 && b[base] == 4 * s &&
            !attacked(base + 4, enemyWhite) && !attacked(base + 3, enemyWhite) && !attacked(base + 2, enemyWhite)
        ) add(base + 2)
    }

    fun make(m: Int) {
        val from = m and 63
        val to = (m shr 6) and 63
        val promo = (m shr 12) and 7
        val p = b[from]
        val cap = b[to]
        uCap[sp] = cap; uCastle[sp] = castle; uEp[sp] = ep; uHalf[sp] = half; sp++
        val s = if (p > 0) 1 else -1
        val type = p * s
        b[to] = p
        b[from] = 0
        if (type == 1) {
            if (to == ep) b[to - 8 * s] = 0
            if (promo != 0) b[to] = promo * s
        }
        if (type == 6 && abs(to - from) == 2) {
            if (to > from) { b[from + 1] = b[from + 3]; b[from + 3] = 0 } else { b[from - 1] = b[from - 4]; b[from - 4] = 0 }
        }
        castle = castle and CASTLE_MASK[from] and CASTLE_MASK[to]
        ep = if (type == 1 && abs(to - from) == 16) (from + to) / 2 else -1
        half = if (type == 1 || cap != 0) 0 else half + 1
        white = !white
    }

    fun unmake(m: Int) {
        sp--
        white = !white
        val from = m and 63
        val to = (m shr 6) and 63
        val promo = (m shr 12) and 7
        var p = b[to]
        val s = if (p > 0) 1 else -1
        if (promo != 0) p = s
        b[from] = p
        b[to] = uCap[sp]
        if (p * s == 1 && to == uEp[sp] && uCap[sp] == 0) b[to - 8 * s] = -s
        if (p * s == 6 && abs(to - from) == 2) {
            if (to > from) { b[from + 3] = b[from + 1]; b[from + 1] = 0 } else { b[from - 4] = b[from - 1]; b[from - 1] = 0 }
        }
        castle = uCastle[sp]; ep = uEp[sp]; half = uHalf[sp]
    }

    /** Did the side that just moved leave its own king in check? */
    fun leftInCheck(): Boolean = attacked(kingSq(!white), white)

    fun legal(): List<Int> {
        val buf = IntArray(256)
        val n = pseudo(buf)
        val out = ArrayList<Int>(n)
        for (i in 0 until n) {
            make(buf[i])
            if (!leftInCheck()) out += buf[i]
            unmake(buf[i])
        }
        return out
    }

    fun perft(depth: Int): Long {
        if (depth == 0) return 1
        val buf = IntArray(256)
        val n = pseudo(buf)
        var total = 0L
        for (i in 0 until n) {
            make(buf[i])
            if (!leftInCheck()) total += perft(depth - 1)
            unmake(buf[i])
        }
        return total
    }

    /** Only kings, or kings and one minor piece, or kings and bishops all on squares of one colour. */
    fun insufficient(): Boolean {
        var minors = 0
        var knights = 0
        var bishopColours = 0
        for (i in 0 until 64) {
            when (abs(b[i])) {
                1, 4, 5 -> return false
                2 -> { minors++; knights++ }
                3 -> { minors++; bishopColours = bishopColours or (1 shl (((i shr 3) + (i and 7)) and 1)) }
            }
        }
        if (minors <= 1) return true
        return knights == 0 && bishopColours != 3
    }

    // ------------------------------------------------------------ machine player
    private var nodes = 0
    private var aborted = false
    private val bufs = Array(MAX_PLY) { IntArray(256) }
    private val keys = IntArray(256)

    /** Material and piece-square tables, from the side to move. */
    fun eval(): Int {
        var nonPawn = 0
        for (i in 0 until 64) { val t = abs(b[i]); if (t in 2..5) nonPawn += VALUE[t] }
        val end = nonPawn <= 1600
        var sc = 0
        for (i in 0 until 64) {
            val p = b[i]
            if (p == 0) continue
            val t = abs(p)
            val idx = if (p > 0) (7 - (i shr 3)) * 8 + (i and 7) else i
            val pst = when (t) {
                1 -> PST_P[idx]; 2 -> PST_N[idx]; 3 -> PST_B[idx]; 4 -> PST_R[idx]; 5 -> PST_Q[idx]
                else -> if (end) PST_K_END[idx] else PST_K[idx]
            }
            val v = VALUE[t] + pst
            sc += if (p > 0) v else -v
        }
        return if (white) sc else -sc
    }

    private fun order(buf: IntArray, n: Int) {
        for (i in 0 until n) {
            val m = buf[i]
            val victim = abs(b[(m shr 6) and 63])
            val attacker = abs(b[m and 63])
            val promo = (m shr 12) and 7
            keys[i] = (if (victim != 0) 10 * VALUE[victim] / 100 * 10 - attacker else 0) + promo * 100
        }
        // insertion sort, best first
        for (i in 1 until n) {
            val m = buf[i]; val k = keys[i]
            var j = i - 1
            while (j >= 0 && keys[j] < k) { buf[j + 1] = buf[j]; keys[j + 1] = keys[j]; j-- }
            buf[j + 1] = m; keys[j + 1] = k
        }
    }

    private fun quiesce(alpha0: Int, beta: Int, ply: Int, qd: Int): Int {
        nodes++
        val stand = eval()
        if (stand >= beta) return stand
        var alpha = maxOf(alpha0, stand)
        if (qd >= 6 || ply >= MAX_PLY - 1) return alpha
        val buf = bufs[ply]
        val n = pseudo(buf, capturesOnly = true)
        order(buf, n)
        for (i in 0 until n) {
            val m = buf[i]
            make(m)
            if (leftInCheck()) { unmake(m); continue }
            val sc = -quiesce(-beta, -alpha, ply + 1, qd + 1)
            unmake(m)
            if (sc > alpha) { alpha = sc; if (alpha >= beta) break }
        }
        return alpha
    }

    private fun search(depth: Int, alpha0: Int, beta: Int, ply: Int): Int {
        if (nodes > NODE_LIMIT) { aborted = true; return 0 }
        if (half >= 100) return 0
        if (depth <= 0) return quiesce(alpha0, beta, ply, 0)
        nodes++
        val buf = bufs[ply]
        val n = pseudo(buf)
        order(buf, n)
        var alpha = alpha0
        var legal = 0
        for (i in 0 until n) {
            val m = buf[i]
            make(m)
            if (leftInCheck()) { unmake(m); continue }
            legal++
            val sc = -search(depth - 1, -beta, -alpha, ply + 1)
            unmake(m)
            if (aborted) return 0
            if (sc > alpha) { alpha = sc; if (alpha >= beta) return alpha }
        }
        if (legal == 0) return if (inCheck()) -MATE + ply else 0
        return alpha
    }

    /** The machine's move: iterative deepening up to [maxDepth], random among moves within [margin]. */
    fun choose(rnd: Random, maxDepth: Int = 3, margin: Int = 15): Int? {
        val root = legal().shuffled(rnd).toMutableList()
        if (root.size <= 1) return root.firstOrNull()
        nodes = 0
        aborted = false
        var chosen: List<Pair<Int, Int>>? = null
        for (d in 1..maxDepth) {
            val scored = ArrayList<Pair<Int, Int>>()
            var best = -INF
            for (m in root) {
                val floor = if (best == -INF) -INF else best - margin - 1
                make(m)
                val sc = -search(d - 1, -INF, -floor, 1)
                unmake(m)
                if (aborted) break
                scored += m to sc
                if (sc > best) best = sc
            }
            if (aborted) break
            chosen = scored
            if (best >= MATE - 100) break
            // Search the best moves first next time: more cut-offs.
            root.sortByDescending { m -> scored.first { it.first == m }.second }
        }
        val list = chosen ?: return root.random(rnd)
        val best = list.maxOf { it.second }
        return list.filter { it.second >= best - margin }.random(rnd).first
    }

    companion object {
        const val MAX_PLY = 64
        const val INF = 1_000_000
        const val MATE = 100_000
        /** Keeps the machine well under a second on a phone; past it, the last full depth is used. */
        const val NODE_LIMIT = 60_000

        val VALUE = intArrayOf(0, 100, 320, 330, 500, 900, 20_000)

        private fun sq(f: Int, r: Int) = if (f in 0..7 && r in 0..7) r * 8 + f else -1

        private val DIRS = listOf(1 to 0, -1 to 0, 0 to 1, 0 to -1, 1 to 1, 1 to -1, -1 to 1, -1 to -1)
        val RAYS: Array<Array<IntArray>> = Array(8) { d ->
            Array(64) { s ->
                val (df, dr) = DIRS[d]
                val out = ArrayList<Int>()
                var f = (s and 7) + df
                var r = (s shr 3) + dr
                while (f in 0..7 && r in 0..7) { out += r * 8 + f; f += df; r += dr }
                out.toIntArray()
            }
        }
        val KNIGHT: Array<IntArray> = Array(64) { s ->
            listOf(1 to 2, 2 to 1, 2 to -1, 1 to -2, -1 to -2, -2 to -1, -2 to 1, -1 to 2)
                .map { (df, dr) -> sq((s and 7) + df, (s shr 3) + dr) }.filter { it >= 0 }.toIntArray()
        }
        val KING: Array<IntArray> = Array(64) { s -> DIRS.map { (df, dr) -> sq((s and 7) + df, (s shr 3) + dr) }.filter { it >= 0 }.toIntArray() }
        val CASTLE_MASK = IntArray(64) { 15 }.also {
            it[0] = 15 and 2.inv(); it[4] = 15 and 3.inv(); it[7] = 15 and 1.inv()
            it[56] = 15 and 8.inv(); it[60] = 15 and 12.inv(); it[63] = 15 and 4.inv()
        }

        // Piece-square tables (Michniewski's simplified evaluation), written from rank 8 down to rank 1.
        val PST_P = intArrayOf(
            0, 0, 0, 0, 0, 0, 0, 0,
            50, 50, 50, 50, 50, 50, 50, 50,
            10, 10, 20, 30, 30, 20, 10, 10,
            5, 5, 10, 25, 25, 10, 5, 5,
            0, 0, 0, 20, 20, 0, 0, 0,
            5, -5, -10, 0, 0, -10, -5, 5,
            5, 10, 10, -20, -20, 10, 10, 5,
            0, 0, 0, 0, 0, 0, 0, 0,
        )
        val PST_N = intArrayOf(
            -50, -40, -30, -30, -30, -30, -40, -50,
            -40, -20, 0, 0, 0, 0, -20, -40,
            -30, 0, 10, 15, 15, 10, 0, -30,
            -30, 5, 15, 20, 20, 15, 5, -30,
            -30, 0, 15, 20, 20, 15, 0, -30,
            -30, 5, 10, 15, 15, 10, 5, -30,
            -40, -20, 0, 5, 5, 0, -20, -40,
            -50, -40, -30, -30, -30, -30, -40, -50,
        )
        val PST_B = intArrayOf(
            -20, -10, -10, -10, -10, -10, -10, -20,
            -10, 0, 0, 0, 0, 0, 0, -10,
            -10, 0, 5, 10, 10, 5, 0, -10,
            -10, 5, 5, 10, 10, 5, 5, -10,
            -10, 0, 10, 10, 10, 10, 0, -10,
            -10, 10, 10, 10, 10, 10, 10, -10,
            -10, 5, 0, 0, 0, 0, 5, -10,
            -20, -10, -10, -10, -10, -10, -10, -20,
        )
        val PST_R = intArrayOf(
            0, 0, 0, 0, 0, 0, 0, 0,
            5, 10, 10, 10, 10, 10, 10, 5,
            -5, 0, 0, 0, 0, 0, 0, -5,
            -5, 0, 0, 0, 0, 0, 0, -5,
            -5, 0, 0, 0, 0, 0, 0, -5,
            -5, 0, 0, 0, 0, 0, 0, -5,
            -5, 0, 0, 0, 0, 0, 0, -5,
            0, 0, 0, 5, 5, 0, 0, 0,
        )
        val PST_Q = intArrayOf(
            -20, -10, -10, -5, -5, -10, -10, -20,
            -10, 0, 0, 0, 0, 0, 0, -10,
            -10, 0, 5, 5, 5, 5, 0, -10,
            -5, 0, 5, 5, 5, 5, 0, -5,
            0, 0, 5, 5, 5, 5, 0, -5,
            -10, 5, 5, 5, 5, 5, 0, -10,
            -10, 0, 5, 0, 0, 0, 0, -10,
            -20, -10, -10, -5, -5, -10, -10, -20,
        )
        val PST_K = intArrayOf(
            -30, -40, -40, -50, -50, -40, -40, -30,
            -30, -40, -40, -50, -50, -40, -40, -30,
            -30, -40, -40, -50, -50, -40, -40, -30,
            -30, -40, -40, -50, -50, -40, -40, -30,
            -20, -30, -30, -40, -40, -30, -30, -20,
            -10, -20, -20, -20, -20, -20, -20, -10,
            20, 20, 0, 0, 0, 0, 20, 20,
            20, 30, 10, 0, 0, 10, 30, 20,
        )
        val PST_K_END = intArrayOf(
            -50, -40, -30, -20, -20, -30, -40, -50,
            -30, -20, -10, 0, 0, -10, -20, -30,
            -30, -10, 20, 30, 30, 20, -10, -30,
            -30, -10, 30, 40, 40, 30, -10, -30,
            -30, -10, 30, 40, 40, 30, -10, -30,
            -30, -10, 20, 30, 30, 20, -10, -30,
            -30, -30, 0, 0, 0, 0, -30, -30,
            -50, -30, -30, -30, -30, -30, -30, -50,
        )
    }
}
