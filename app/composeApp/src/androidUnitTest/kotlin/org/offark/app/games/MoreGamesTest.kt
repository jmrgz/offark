package org.offark.app.games

import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.TimeSource
import org.offark.app.games.buscaminas.Buscaminas
import org.offark.app.games.parejas.Parejas
import org.offark.app.games.puzle15.Puzle15
import org.offark.app.games.solitario.Solitario
import org.offark.app.games.sudoku.Sudoku

/** Sudoku, Buscaminas, Solitario, Parejas and Puzle 15 (GamesTest also plays each one to the end). */
class MoreGamesTest {
    // ---------------------------------------------------------------- sudoku
    @Test
    fun sudokuPuzzlesHaveExactlyOneValidSolution() {
        for (level in 0..2) repeat(4) { seed ->
            val t = TimeSource.Monotonic.markNow()
            val (givens, solution) = Sudoku.generate(level, Random(seed * 7 + level))
            val ms = t.elapsedNow().inWholeMilliseconds
            assertTrue(ms < 2000, "slow generator: $ms ms") // a phone should stay well under 300 ms
            assertEquals(1, Sudoku.solutions(givens), "unique solution")
            assertEquals(81, solution.length)
            assertTrue('0' !in solution)
            assertTrue(Sudoku.conflicts(solution).isEmpty(), "valid solution")
            for (i in 0 until 81) if (givens[i] != '0') assertEquals(solution[i], givens[i])
            assertTrue(givens.count { it != '0' } >= Sudoku.CLUES[level], "clues for level $level")
        }
        // Easy has more clues than hard.
        val easy = Sudoku.generate(0, Random(1)).first.count { it != '0' }
        val hard = Sudoku.generate(2, Random(1)).first.count { it != '0' }
        assertTrue(easy > hard)
    }

    @Test
    fun sudokuMovesAndConflicts() {
        val r = Sudoku.rules
        val rnd = Random(5)
        var s = r.start(1, rnd)
        assertNull(r.apply(s, 0, Sudoku.Move(cell = 0, digit = 1), rnd), "pick a level first")
        s = r.apply(s, 0, Sudoku.Move(level = 0), rnd)!!
        val given = s.givens.indexOfFirst { it != '0' }
        assertNull(r.apply(s, 0, Sudoku.Move(cell = given, digit = 1), rnd), "a given can't change")
        val empty = s.givens.indexOf('0')
        val wrong = (1..9).first { it != s.solution[empty] - '0' && Sudoku.conflicts(s.grid.replaceRange(empty, empty + 1, "$it")).contains(empty) }
        val bad = r.apply(s, 0, Sudoku.Move(cell = empty, digit = wrong), rnd)!!
        assertTrue(empty in Sudoku.conflicts(bad.grid))
        val cleared = r.apply(bad, 0, Sudoku.Move(cell = empty, digit = wrong), rnd)!!
        assertEquals('0', cleared.grid[empty], "the same digit again clears")
        assertNull(r.winners(cleared))
        val solved = s.copy(grid = s.solution)
        assertEquals(listOf(0), r.winners(solved))
    }

    // ---------------------------------------------------------------- buscaminas
    @Test
    fun buscaminasFirstTapIsSafeAndFloods() {
        val r = Buscaminas.rules
        for (seed in 0 until 30) {
            val rnd = Random(seed)
            val s0 = r.apply(r.start(1, rnd), 0, Buscaminas.Move(size = seed % 2), rnd)!!
            val cell = rnd.nextInt(s0.open.length)
            val s = r.apply(s0, 0, Buscaminas.Move(cell = cell), rnd)!!
            assertTrue(!s.lost && s.mines[cell] != '*', "first tap safe")
            assertEquals(Buscaminas.mineCount(s), s.mines.count { it == '*' })
            // No mines around the first cell, so the flood opened more than one cell.
            assertEquals(0, Buscaminas.around(s, cell))
            assertTrue(s.open.count { it == 'o' } > 1)
            // Flood: every open cell with no mines around has all its neighbours open, and no mine is open.
            for (i in s.open.indices) {
                if (s.open[i] != 'o') continue
                assertTrue(s.mines[i] != '*')
                if (Buscaminas.around(s, i) == 0) for (n in Buscaminas.neighbours(i, Buscaminas.w(s), Buscaminas.h(s))) assertEquals('o', s.open[n])
            }
        }
    }

    @Test
    fun buscaminasFlagsAndLosing() {
        val r = Buscaminas.rules
        val rnd = Random(3)
        var s = r.apply(r.start(1, rnd), 0, Buscaminas.Move(size = 0), rnd)!!
        s = r.apply(s, 0, Buscaminas.Move(cell = 40), rnd)!!
        val mine = s.mines.indexOf('*')
        val flagged = r.apply(s, 0, Buscaminas.Move(cell = mine, flag = true), rnd)!!
        assertEquals('f', flagged.open[mine])
        assertNull(r.apply(flagged, 0, Buscaminas.Move(cell = mine), rnd), "a flagged cell can't be opened")
        assertEquals("🚩 9", r.score(flagged, 0))
        val boom = r.apply(s, 0, Buscaminas.Move(cell = mine), rnd)!!
        assertEquals(emptyList(), r.winners(boom))
        // Opening every free cell wins.
        val won = s.copy(open = s.mines.map { if (it == '*') '.' else 'o' }.joinToString(""))
        assertEquals(listOf(0), r.winners(won))
    }

    @Test
    fun buscaminasTapOnASatisfiedNumberOpensAround() {
        val r = Buscaminas.rules
        val rnd = Random(1)
        // One mine at 0 (top left); the number at 10 (row 1, column 1) has it flagged.
        val mines = "*" + ".".repeat(80)
        val open = CharArray(81) { '.' }.also { it[10] = 'o'; it[0] = 'f' }.concatToString()
        val s = Buscaminas.State(size = 0, mines = mines, open = open)
        assertEquals(1, Buscaminas.around(s, 10))
        val t = assertNotNull(r.apply(s, 0, Buscaminas.Move(cell = 10), rnd))
        for (n in listOf(1, 2, 9, 11, 18, 19, 20)) assertEquals('o', t.open[n], "cell $n opened")
        assertEquals('f', t.open[0])
        // Without the flag the tap does nothing; with a wrong flag it loses.
        assertNull(r.apply(s.copy(open = open.replaceRange(0, 1, ".")), 0, Buscaminas.Move(cell = 10), rnd))
        val wrong = CharArray(81) { '.' }.also { it[10] = 'o'; it[1] = 'f' }.concatToString()
        val boom = assertNotNull(r.apply(s.copy(open = wrong), 0, Buscaminas.Move(cell = 10), rnd))
        assertEquals(emptyList(), r.winners(boom))
    }

    // ---------------------------------------------------------------- solitario
    private fun card(rank: Int, suit: Int) = suit * 13 + rank - 1

    @Test
    fun solitarioLegalMoves() {
        val empty = Solitario.State(stock = emptyList(), piles = List(7) { emptyList() }, down = List(7) { 0 })
        val k = card(13, 0) // K♠
        val q = card(12, 1) // Q♥
        val qBlack = card(12, 3) // Q♣
        // Alternating colours, one rank lower.
        assertTrue(Solitario.canStack(q, listOf(k)))
        assertTrue(!Solitario.canStack(qBlack, listOf(k)), "same colour")
        assertTrue(!Solitario.canStack(card(11, 1), listOf(k)), "two ranks lower")
        // Only kings to empty columns.
        assertTrue(Solitario.canStack(k, emptyList()))
        assertTrue(!Solitario.canStack(q, emptyList()))
        // Foundations by suit, from the ace.
        val s = empty.copy(piles = listOf(listOf(card(1, 2)), listOf(card(2, 2)), listOf(card(2, 1))) + List(4) { emptyList() })
        assertNull(Solitario.play(s, Solitario.Move(1, 0, Solitario.FOUND)), "2 before the ace")
        val s1 = Solitario.play(s, Solitario.Move(0, 0, Solitario.FOUND))!!
        assertEquals(1, s1.found[2])
        assertNull(Solitario.play(s1, Solitario.Move(2, 0, Solitario.FOUND)), "2♥ on the ♦ ace")
        assertEquals(2, Solitario.play(s1, Solitario.Move(1, 0, Solitario.FOUND))!!.found[2])
        // A run moves together and the card below turns over.
        val t = empty.copy(
            piles = listOf(listOf(card(5, 0), k, q), listOf()) + List(5) { emptyList() },
            down = listOf(1) + List(6) { 0 },
        )
        val t1 = Solitario.play(t, Solitario.Move(0, 1, 1))!!
        assertEquals(listOf(k, q), t1.piles[1])
        assertEquals(0, t1.down[0], "turned over")
        assertNull(Solitario.play(t, Solitario.Move(0, 0, 1)), "face-down cards don't move")
    }

    @Test
    fun solitarioStockPassesAndDealing() {
        val s = Solitario.deal(Random(9))
        assertEquals(24, s.stock.size)
        assertEquals((1..7).toList(), s.piles.map { it.size })
        assertEquals(52, (s.stock + s.piles.flatten()).toSet().size)
        var t = s
        var draws = 0
        while (Solitario.canDraw(t)) { t = Solitario.play(t, Solitario.Move(Solitario.STOCK))!!; draws++ }
        assertEquals(24 * 3 + Solitario.MAX_RECYCLES, draws, "three passes")
        assertNull(Solitario.play(t, Solitario.Move(Solitario.STOCK)))
    }

    @Test
    fun solitarioRandomPlaySometimesWins() {
        var won = 0
        repeat(60) { seed ->
            val r = Solitario.rules
            val rnd = Random(seed)
            var s = r.start(1, rnd)
            while (r.winners(s) == null) s = r.apply(s, 0, r.anyMove(s, 0, rnd)!!, rnd)!!
            if (r.winners(s) == listOf(0)) won++
        }
        assertTrue(won > 0, "some deals are won by the simple player")
    }

    // ---------------------------------------------------------------- parejas
    @Test
    fun parejasScoringTurnsAndHiddenView() {
        val r = Parejas.rules
        val rnd = Random(2)
        val s0 = r.start(2, rnd)
        assertEquals(Parejas.ICONS.size * 2, s0.tiles.size)
        val v = r.view(s0, 1)
        assertTrue(v.tiles.all { it == Parejas.HIDDEN }, "all face down")
        assertTrue(r.view(s0, -1).tiles.all { it == Parejas.HIDDEN })
        val a = 0
        val pair = s0.tiles.indices.first { it != a && s0.tiles[it] == s0.tiles[a] }
        val other = s0.tiles.indices.first { s0.tiles[it] != s0.tiles[a] }
        // A match: the pair is seat 0's and seat 0 goes again.
        var s = r.apply(s0, 0, Parejas.Move(a), rnd)!!
        assertEquals(s0.tiles[a], r.view(s, 1).tiles[a], "a turned tile is seen by all")
        assertEquals(1, r.view(s, 1).tiles.count { it != Parejas.HIDDEN })
        s = r.apply(s, 0, Parejas.Move(pair), rnd)!!
        assertEquals("1", r.score(s, 0))
        assertEquals(0, s.next)
        assertNull(r.apply(s, 0, Parejas.Move(a), rnd), "taken")
        // A miss: the turn passes, the two tiles stay in view until seat 1 plays.
        val b = s.tiles.indices.first { s.owner[it] == -1 }
        val c = s.tiles.indices.first { s.owner[it] == -1 && s.tiles[it] != s.tiles[b] }
        s = r.apply(r.apply(s, 0, Parejas.Move(b), rnd)!!, 0, Parejas.Move(c), rnd)!!
        assertEquals(1, s.next)
        assertNull(r.apply(s, 0, Parejas.Move(other), rnd), "not seat 0's turn")
        assertEquals(4, r.view(s, 0).tiles.count { it != Parejas.HIDDEN })
        val d = s.tiles.indices.first { s.owner[it] == -1 && it != b && it != c }
        s = r.apply(s, 1, Parejas.Move(d), rnd)!!
        assertEquals(3, r.view(s, 0).tiles.count { it != Parejas.HIDDEN }, "the miss is face down again")
        // Most pairs wins; equal for everyone is a draw.
        val n = s0.tiles.size
        val end = s0.copy(owner = List(n) { if (it < n / 2 + 2) 0 else 1 })
        assertEquals(listOf(0), r.winners(end))
        val tie = s0.copy(owner = List(n) { if (it < n / 2) 0 else 1 })
        assertEquals(emptyList(), r.winners(tie))
        assertEquals(listOf(0), r.winners(s0.copy(players = 1, owner = List(n) { 0 })))
    }

    @Test
    fun parejasMachineUsesItsMemory() {
        val r = Parejas.rules
        val s0 = r.start(2, Random(4))
        val a = 0
        val pair = s0.tiles.indices.first { it != a && s0.tiles[it] == s0.tiles[a] }
        // Both tiles of a pair were seen just now: the machine usually goes for them.
        val seen = s0.copy(seenAt = s0.seenAt.toMutableList().also { it[a] = 10; it[pair] = 11 }, flips = 12, next = 1)
        var hits = 0
        repeat(50) { val m = r.ai(seen, 1, Random(it))!!; if (m.tile == a || m.tile == pair) hits++ }
        assertTrue(hits in 25..49, "remembers, not perfectly ($hits/50)")
    }

    // ---------------------------------------------------------------- puzle 15
    @Test
    fun puzle15ShufflesAreSolvable() {
        val r = Puzle15.rules
        assertTrue(Puzle15.solvable(Puzle15.SOLVED))
        assertTrue(!Puzle15.solvable(Puzle15.SOLVED.toMutableList().also { it[13] = 15; it[14] = 14 }), "14-15 swapped")
        repeat(30) { seed ->
            val rnd = Random(seed)
            var s = r.start(1, rnd)
            assertEquals((0..15).toSet(), s.tiles.toSet())
            assertTrue(s.tiles != Puzle15.SOLVED)
            assertTrue(Puzle15.solvable(s.tiles))
            assertNull(r.winners(s))
            var n = 0
            while (r.winners(s) == null) { s = r.apply(s, 0, r.anyMove(s, 0, rnd)!!, rnd)!!; n++ }
            assertEquals(listOf(0), r.winners(s))
            assertEquals(n, s.moves)
        }
    }

    @Test
    fun puzle15SlidesRowsAndColumns() {
        val r = Puzle15.rules
        val rnd = Random(0)
        val s = Puzle15.State(Puzle15.SOLVED)
        // Hole at 15: tapping 12 slides 13, 14, 15 one place right (3 moves).
        val t = r.apply(s.copy(tiles = Puzle15.SOLVED), 0, Puzle15.Move(12), rnd)
        assertNull(t, "the game is already solved")
        val open = Puzle15.State(Puzle15.SOLVED.toMutableList().also { it[15] = 15; it[14] = 0 })
        val t2 = assertNotNull(r.apply(open, 0, Puzle15.Move(12), rnd))
        assertEquals(listOf(0, 13, 14, 15), t2.tiles.subList(12, 16))
        assertEquals(2, t2.moves)
        assertNull(r.apply(open, 0, Puzle15.Move(0), rnd), "not in line with the hole")
    }
}
