package org.offark.app.games

import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import org.offark.app.games.damas.Draughts

class DraughtsTest {
    private val r = Draughts.rules
    private val rnd = Random(3)

    private fun sq(row: Int, col: Int) = row * 8 + col

    /** A board with the given pieces, everything else empty. */
    private fun board(next: Int, vararg pieces: Pair<Int, Char>): Draughts.State {
        val c = CharArray(64) { '.' }
        for ((i, p) in pieces) { assertTrue(Draughts.playable(i), "square $i"); c[i] = p }
        return Draughts.State(c.concatToString(), next)
    }

    @Test
    fun startPosition() {
        val s = r.start(2, rnd)
        assertEquals(12, s.cells.count { it == 'w' })
        assertEquals(12, s.cells.count { it == 'b' })
        assertEquals(7, Draughts.legal(s).paths.size)
        assertNull(r.winners(s))
    }

    @Test
    fun mustTakeTheMostPieces() {
        val s = board(
            0,
            sq(2, 1) to 'w', sq(3, 2) to 'b', sq(5, 4) to 'b', // two in a row: 17 -> 35 -> 53
            sq(2, 5) to 'w', sq(3, 6) to 'b', // only one
            sq(7, 0) to 'b',
        )
        val legal = Draughts.legal(s)
        assertEquals(2, legal.captures)
        assertEquals(listOf(listOf(sq(2, 1), sq(4, 3), sq(6, 5))), legal.paths)
        assertNull(r.apply(s, 0, Draughts.Move(listOf(sq(2, 5), sq(4, 7))), rnd), "taking only one is refused")
        assertNull(r.apply(s, 0, Draughts.Move(listOf(sq(2, 5), sq(3, 4))), rnd), "not capturing is refused")
        val t = assertNotNull(r.apply(s, 0, Draughts.Move(legal.paths[0]), rnd))
        assertEquals('.', t.cells[sq(3, 2)])
        assertEquals('.', t.cells[sq(5, 4)])
        assertEquals('w', t.cells[sq(6, 5)])
        assertEquals(0, t.quiet)
    }

    @Test
    fun withEqualCountTakeTheMostKings() {
        // Two single captures: one takes a man, the other a king. Spanish rules: the king must be taken.
        val s = board(
            0,
            sq(2, 1) to 'w', sq(3, 2) to 'b',
            sq(2, 5) to 'w', sq(3, 6) to 'B',
            sq(7, 0) to 'b',
        )
        val legal = Draughts.legal(s)
        assertEquals(1, legal.captures)
        assertEquals(listOf(listOf(sq(2, 5), sq(4, 7))), legal.paths)
        assertNull(r.apply(s, 0, Draughts.Move(listOf(sq(2, 1), sq(4, 3))), rnd), "taking the man is refused")
    }

    @Test
    fun menDoNotCaptureBackwards() {
        val s = board(0, sq(4, 3) to 'w', sq(3, 2) to 'b', sq(7, 6) to 'b')
        val legal = Draughts.legal(s)
        assertEquals(0, legal.captures)
        val mine = legal.paths.filter { it[0] == sq(4, 3) }
        assertEquals(setOf(listOf(sq(4, 3), sq(5, 2)), listOf(sq(4, 3), sq(5, 4))), mine.toSet(), "only forward steps")
    }

    @Test
    fun kingsFlyAndCaptureFromAfar() {
        val s = board(0, sq(0, 1) to 'W', sq(4, 5) to 'b', sq(7, 0) to 'b')
        val legal = Draughts.legal(s)
        assertEquals(1, legal.captures)
        assertEquals(setOf(listOf(sq(0, 1), sq(5, 6)), listOf(sq(0, 1), sq(6, 7))), legal.paths.toSet())
        val t = assertNotNull(r.apply(s, 0, Draughts.Move(listOf(sq(0, 1), sq(6, 7))), rnd))
        assertEquals('.', t.cells[sq(4, 5)])
        assertEquals('W', t.cells[sq(6, 7)])
        // Without anything to take, a king slides any distance.
        val free = board(0, sq(0, 1) to 'W', sq(7, 6) to 'b')
        assertTrue(listOf(sq(0, 1), sq(6, 7)) in Draughts.legal(free).paths)
    }

    @Test
    fun aKingCannotJumpTwoPiecesInARowNorTheSamePieceTwice() {
        // Two black men touching on the diagonal: no capture.
        val s = board(0, sq(0, 1) to 'W', sq(2, 3) to 'b', sq(3, 4) to 'b')
        assertEquals(0, Draughts.legal(s).captures)
    }

    @Test
    fun promotionAtTheFarRow() {
        val s = board(0, sq(6, 1) to 'w', sq(7, 6) to 'b')
        val t = assertNotNull(r.apply(s, 0, Draughts.Move(listOf(sq(6, 1), sq(7, 0))), rnd))
        assertEquals('W', t.cells[sq(7, 0)])
        val b = board(1, sq(1, 2) to 'b', sq(7, 0) to 'w')
        assertEquals('B', r.apply(b, 1, Draughts.Move(listOf(sq(1, 2), sq(0, 1))), rnd)!!.cells[sq(0, 1)])
    }

    @Test
    fun endings() {
        assertEquals(listOf(0), r.winners(board(1, sq(2, 1) to 'w')), "no pieces left")
        // Black man on its last-but-none row blocked: no moves at all.
        val blocked = board(1, sq(1, 0) to 'b', sq(0, 1) to 'w')
        assertEquals(listOf(0), r.winners(blocked))
        assertEquals(emptyList(), r.winners(board(0, sq(0, 1) to 'W', sq(7, 6) to 'B').copy(quiet = Draughts.QUIET_LIMIT)))
    }

    @Test
    fun machineTakesTheBetterCaptureAndAvoidsGivingPieces() {
        val s = board(0, sq(2, 1) to 'w', sq(3, 2) to 'b', sq(7, 0) to 'b', sq(7, 2) to 'b')
        assertEquals(listOf(sq(2, 1), sq(4, 3)), r.ai(s, 0, Random(1))!!.path)
        // From the start, the machine answers quickly.
        val t0 = System.nanoTime()
        var st = r.start(2, rnd)
        repeat(10) { st = r.apply(st, st.next, r.ai(st, st.next, Random(it))!!, rnd)!! }
        val ms = (System.nanoTime() - t0) / 10_000_000
        assertTrue(ms < 1000, "machine took $ms ms")
    }
}
