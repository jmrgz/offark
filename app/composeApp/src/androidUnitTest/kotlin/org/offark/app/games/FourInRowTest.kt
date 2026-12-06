package org.offark.app.games

import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import org.offark.app.games.cuatroenlinea.FourInRow

class FourInRowTest {
    private val r = FourInRow.rules
    private val rnd = Random(5)

    /** Plays the columns in order, alternating seats from seat 0. */
    private fun play(vararg cols: Int): FourInRow.State =
        cols.fold(r.start(2, rnd)) { s, c -> r.apply(s, s.next, FourInRow.Move(c), rnd)!! }

    @Test
    fun dropsAndFullColumns() {
        val s = play(3, 3, 3, 3, 3, 3)
        assertEquals('R', s.cells[3])
        assertEquals('Y', s.cells[5 * 7 + 3])
        assertNull(r.apply(s, 0, FourInRow.Move(3), rnd), "column full")
        assertNull(r.apply(s, 1, FourInRow.Move(2), rnd), "not your turn")
        assertNull(r.apply(s, 0, FourInRow.Move(7), rnd), "no such column")
    }

    @Test
    fun winsInEveryDirection() {
        assertEquals(listOf(0), r.winners(play(0, 0, 1, 1, 2, 2, 3)), "across")
        assertEquals(listOf(0), r.winners(play(0, 1, 0, 1, 0, 1, 0)), "up")
        // Rising diagonal for seat 0: (0,0) (1,1) (2,2) (3,3)
        assertEquals(listOf(0), r.winners(play(0, 1, 1, 2, 2, 3, 2, 3, 3, 6, 3)), "diagonal /")
        // Falling diagonal for seat 0: (3,0) (2,1) (1,2) (0,3)
        assertEquals(listOf(0), r.winners(play(3, 2, 2, 1, 1, 0, 1, 0, 0, 6, 0)), "diagonal \\")
        assertEquals(listOf(1), r.winners(play(0, 1, 0, 1, 0, 1, 6, 1)), "seat 1 up")
        assertNull(r.winners(play(0, 1, 2)))
    }

    @Test
    fun fullBoardIsADraw() {
        // Columns filled in pairs so no four ever line up.
        val order = listOf(0, 1, 0, 1, 0, 1, 1, 0, 1, 0, 1, 0, 2, 3, 2, 3, 2, 3, 3, 2, 3, 2, 3, 2, 4, 5, 4, 5, 4, 5, 5, 4, 5, 4, 5, 4, 6, 6, 6, 6, 6, 6)
        var s = r.start(2, rnd)
        for (c in order) { assertNull(r.winners(s)); s = r.apply(s, s.next, FourInRow.Move(c), rnd)!! }
        assertEquals(emptyList(), r.winners(s))
    }

    @Test
    fun machineBlocksAndWins() {
        // Seat 0 has three across the bottom: seat 1 must block column 3.
        val threat = play(0, 0, 1, 1, 2)
        repeat(20) { assertEquals(FourInRow.Move(3), r.ai(threat, 1, Random(it))) }
        // Seat 0 to move with three across: it takes the win.
        val win = play(0, 0, 1, 1, 2, 6)
        repeat(20) { assertEquals(FourInRow.Move(3), r.ai(win, 0, Random(it))) }
    }
}
