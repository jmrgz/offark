package org.offark.app.games

import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import org.offark.app.games.cincodados.CincoDados
import org.offark.app.games.domino.Domino
import org.offark.app.games.domino.Domino.Tile
import org.offark.app.games.oca.Oca
import org.offark.app.games.parchis.Parchis

/** Dominó, Cinco dados, La oca and Parchís (GamesTest also plays each one to the end). */
class DiceGamesTest {
    // ---------------------------------------------------------------- dominó
    @Test
    fun dominoSetAndDeal() {
        val set = Domino.set()
        assertEquals(28, set.size)
        assertEquals(28, set.map { minOf(it.a, it.b) to maxOf(it.a, it.b) }.toSet().size)
        assertEquals(168, set.sumOf { it.pips })
        for (n in 2..4) {
            val s = Domino.rules.start(n, Random(n))
            assertTrue(s.hands.all { it.size == 7 })
            assertEquals(28, (s.hands.flatten() + s.boneyard).map { minOf(it.a, it.b) to maxOf(it.a, it.b) }.toSet().size)
            assertEquals(if (n == 4) 0 else 28 - 7 * n, s.boneyard.size)
            // The highest double opens.
            val open = assertNotNull(s.opening)
            assertTrue(s.hands[s.next].any { it.same(open) })
            if (n == 4) assertEquals(Tile(6, 6), open)
        }
    }

    @Test
    fun dominoLegalEnds() {
        val r = Domino.rules
        val line = listOf(Tile(3, 5), Tile(5, 5), Tile(5, 2))
        val s = Domino.State(
            hands = listOf(listOf(Tile(2, 6), Tile(1, 3), Tile(4, 4)), listOf(Tile(0, 0))),
            line = line, scores = listOf(0, 0), next = 0,
        )
        val plays = Domino.plays(s, 0)
        assertEquals(setOf(Tile(2, 6) to true, Tile(1, 3) to false), plays.toSet())
        assertNull(r.apply(s, 0, Domino.Move(Tile(4, 4)), Random(1)), "4-4 fits no end")
        assertNull(r.apply(s, 0, Domino.Move(Tile(2, 6), right = false), Random(1)), "2-6 does not fit the 3")
        assertNull(r.apply(s, 0, Domino.Move(draw = true), Random(1)), "can't draw when you can play")
        val a = r.apply(s, 0, Domino.Move(Tile(6, 2), right = true), Random(1))!!
        assertEquals(Tile(2, 6), a.line.last(), "turned to match")
        assertEquals(6, a.right)
        val b = r.apply(s, 0, Domino.Move(Tile(1, 3), right = false), Random(1))!!
        assertEquals(Tile(1, 3), b.line.first())
        assertEquals(1, b.left)
        assertEquals(1, b.next)
    }

    @Test
    fun dominoLogTellsWhatEachSeatDid() {
        val r = Domino.rules
        val s = Domino.State(
            hands = listOf(listOf(Tile(1, 1)), listOf(Tile(4, 4), Tile(0, 6))),
            boneyard = listOf(Tile(2, 2), Tile(6, 3)),
            line = listOf(Tile(6, 6)), scores = listOf(0, 0), next = 0,
        )
        // Seat 0 draws twice (2-2 does not fit, 6-3 does) and plays the 6-3.
        val d1 = r.apply(s, 0, Domino.Move(draw = true), Random(1))!!
        val d2 = r.apply(d1, 0, Domino.Move(draw = true), Random(1))!!
        assertEquals(listOf(Domino.Act(0, drew = 2)), d2.log)
        val p = r.apply(d2, 0, Domino.Move(Tile(6, 3), right = true), Random(1))!!
        assertEquals(listOf(Domino.Act(0, tile = Tile(6, 3), drew = 2)), p.log)
        // Seat 1 plays the 0-6 on the left; the log keeps one turn per seat.
        val q = r.apply(p, 1, Domino.Move(Tile(0, 6), right = false), Random(1))!!
        assertEquals(listOf(Domino.Act(0, tile = Tile(6, 3), drew = 2), Domino.Act(1, tile = Tile(0, 6))), q.log)
        // The log is public: the other seat's view keeps it.
        assertEquals(q.log, r.view(q, 0).log)
    }

    @Test
    fun dominoBlockedGameScoring() {
        val r = Domino.rules
        // Nobody can play on 0…0 and there is nothing to draw: two passes block the game.
        val s = Domino.State(
            hands = listOf(listOf(Tile(1, 2)), listOf(Tile(5, 6), Tile(4, 4))),
            line = listOf(Tile(0, 0)), scores = listOf(0, 0), next = 0,
        )
        assertNull(r.apply(s, 0, Domino.Move(draw = true), Random(1)), "nothing to draw")
        val p1 = r.apply(s, 0, Domino.Move(), Random(1))!!
        assertEquals(1, p1.next)
        val end = r.apply(p1, 1, Domino.Move(), Random(1))!!
        // Seat 0 holds 3 pips, seat 1 holds 19: seat 0 wins the 19.
        assertEquals(listOf(19, 0), end.scores)
        val last = assertNotNull(end.last)
        assertTrue(last.blocked)
        assertEquals(0, last.winner)
        assertEquals(2, end.round)
        assertEquals(0, end.next, "the winner opens the next hand")
        // Pairs: sides are compared, partners' pips add up.
        assertEquals(0 to 13, Domino.blockedResult(listOf(listOf(Tile(1, 1)), listOf(Tile(6, 6)), listOf(Tile(2, 2)), listOf(Tile(0, 1)))))
        assertEquals(-1 to 0, Domino.blockedResult(listOf(listOf(Tile(1, 2)), listOf(Tile(0, 3)))))
        // Going out scores the others' pips and reaching 100 ends the game.
        val near = Domino.State(
            hands = listOf(listOf(Tile(0, 1)), listOf(Tile(6, 6), Tile(5, 5))),
            line = listOf(Tile(1, 1)), scores = listOf(80, 0), next = 0,
        )
        val won = r.apply(near, 0, Domino.Move(Tile(0, 1), right = true), Random(1))!!
        assertTrue(won.finished)
        assertEquals(102, won.scores[0])
        assertEquals(listOf(0), r.winners(won))
    }

    @Test
    fun dominoViewsHideHands() {
        val r = Domino.rules
        val s = r.start(3, Random(7))
        for (seat in 0..2) {
            val v = r.view(s, seat)
            assertEquals(s.hands[seat], v.hands[seat])
            for (o in 0..2) if (o != seat) assertTrue(v.hands[o].all { it.hidden } && v.hands[o].size == 7)
            assertTrue(v.boneyard.all { it.hidden })
            val json = SessionViews.viewJson(Domino.def, s, seat)
            for (o in 0..2) if (o != seat) for (t in s.hands[o]) assertFalse(t in v.hands[o])
            assertNotNull(SessionViews.decodeView(Domino.def, json))
        }
    }

    @Test
    fun dominoMachinePrefersDoubles() {
        val s = Domino.State(
            hands = listOf(listOf(Tile(3, 3), Tile(3, 0)), listOf(Tile(0, 0))),
            line = listOf(Tile(3, 4)), scores = listOf(0, 0), next = 0,
        )
        val m = Domino.rules.ai(s, 0, Random(2))!!
        assertEquals(Tile(3, 3), m.tile)
    }

    // ---------------------------------------------------------------- cinco dados
    @Test
    fun cincoDadosCategories() {
        fun sc(c: Int, vararg d: Int) = CincoDados.scoreFor(c, d.toList())
        assertEquals(9, sc(2, 3, 3, 3, 1, 2), "threes")
        assertEquals(0, sc(5, 1, 2, 3, 4, 5), "no sixes")
        assertEquals(25, sc(CincoDados.FULL, 2, 2, 5, 5, 5))
        assertEquals(0, sc(CincoDados.FULL, 2, 2, 5, 5, 4))
        assertEquals(0, sc(CincoDados.FULL, 4, 4, 4, 4, 4), "five alike is not a full house")
        assertEquals(30, sc(CincoDados.SHORT, 1, 3, 2, 4, 6))
        assertEquals(30, sc(CincoDados.SHORT, 3, 4, 5, 6, 6))
        assertEquals(0, sc(CincoDados.SHORT, 1, 2, 4, 5, 6))
        assertEquals(40, sc(CincoDados.LONG, 2, 3, 4, 5, 6))
        assertEquals(0, sc(CincoDados.LONG, 1, 2, 3, 4, 6))
        assertEquals(22, sc(CincoDados.POKER, 5, 5, 5, 5, 2))
        assertEquals(0, sc(CincoDados.POKER, 5, 5, 5, 2, 2))
        assertEquals(19, sc(CincoDados.TRIO, 5, 5, 5, 2, 2))
        assertEquals(50, sc(CincoDados.FIVE, 6, 6, 6, 6, 6))
        assertEquals(17, sc(CincoDados.CHANCE, 1, 2, 3, 5, 6))
        val sheet = listOf(3, 6, 9, 12, 15, 18) + List(7) { -1 }
        assertEquals(63, CincoDados.upper(sheet))
        assertEquals(63 + 35, CincoDados.total(sheet))
    }

    @Test
    fun cincoDadosTurns() {
        val r = CincoDados.rules
        val rnd = Random(3)
        var s = r.start(2, rnd)
        assertNull(r.apply(s, 0, CincoDados.Move(cat = 0), rnd), "roll first")
        s = r.apply(s, 0, CincoDados.Move(), rnd)!!
        val kept = s.dice[0]
        s = r.apply(s, 0, CincoDados.Move(keep = listOf(true, false, false, false, false)), rnd)!!
        assertEquals(kept, s.dice[0], "a kept die stays")
        s = r.apply(s, 0, CincoDados.Move(), rnd)!!
        assertNull(r.apply(s, 0, CincoDados.Move(), rnd), "only three rolls")
        val pts = CincoDados.scoreFor(CincoDados.CHANCE, s.dice)
        s = r.apply(s, 0, CincoDados.Move(cat = CincoDados.CHANCE), rnd)!!
        assertEquals(pts, s.sheet[0][CincoDados.CHANCE])
        assertEquals(1, s.next)
        assertEquals(0, s.rolls)
        // A box already written can't be used again.
        s = r.apply(s, 1, CincoDados.Move(), rnd)!!
        s = r.apply(s, 1, CincoDados.Move(cat = 0), rnd)!!
        s = r.apply(s, 0, CincoDados.Move(), rnd)!!
        assertNull(r.apply(s, 0, CincoDados.Move(cat = CincoDados.CHANCE), rnd))
        // The machine scores a long run straight away.
        val run = CincoDados.State(sheet = listOf(List(13) { -1 }), dice = listOf(2, 3, 4, 5, 6), rolls = 1)
        assertEquals(CincoDados.LONG, r.ai(run, 0, Random(1))!!.cat)
    }

    // ---------------------------------------------------------------- oca
    private fun oca(n: Int = 2) = Oca.rules.start(n, Random(1))

    @Test
    fun ocaSpecialSquares() {
        // Goose to goose, and roll again.
        var s = Oca.roll(oca(), 0, 5)
        assertEquals(9, s.pos[0]); assertEquals(Oca.EV_OCA, s.event); assertEquals(0, s.next)
        // Bridge: 6 → 12, roll again.
        s = Oca.roll(oca(), 0, 6)
        assertEquals(12, s.pos[0]); assertEquals(0, s.next)
        // Dice: 26 → 53.
        s = Oca.roll(oca().copy(pos = listOf(20, 0)), 0, 6)
        assertEquals(53, s.pos[0]); assertEquals(Oca.EV_DADOS, s.event)
        // Death: back to the start.
        s = Oca.roll(oca().copy(pos = listOf(55, 0)), 0, 3)
        assertEquals(0, s.pos[0]); assertEquals(Oca.EV_MUERTE, s.event); assertEquals(1, s.next)
        // Maze: back to 30.
        s = Oca.roll(oca().copy(pos = listOf(40, 0)), 0, 2)
        assertEquals(30, s.pos[0])
        // Inn: lose a turn (the other player rolls twice).
        s = Oca.roll(oca().copy(pos = listOf(15, 0)), 0, 4)
        assertEquals(19, s.pos[0]); assertEquals(1, s.next)
        s = Oca.roll(s, 1, 1)
        assertEquals(1, s.next, "the inn skips seat 0 once")
        s = Oca.roll(s, 1, 2)
        assertEquals(0, s.next)
        // Well: stuck until someone else falls in.
        s = Oca.roll(oca(3).copy(pos = listOf(28, 0, 29)), 0, 3)
        assertEquals(0, s.well); assertEquals(1, s.next)
        s = Oca.roll(s, 1, 1)
        assertEquals(2, s.next)
        s = Oca.roll(s, 2, 2)
        assertEquals(2, s.well); assertEquals(0, s.freed)
        assertEquals(0, s.next, "seat 0 is free again")
    }

    @Test
    fun ocaExactGoalBounces() {
        var s = Oca.roll(oca().copy(pos = listOf(60, 0)), 0, 3)
        assertEquals(63, s.pos[0]); assertTrue(s.finished)
        assertEquals(listOf(0), Oca.rules.winners(s))
        s = Oca.roll(oca().copy(pos = listOf(60, 0)), 0, 5)
        assertEquals(61, s.pos[0]); assertTrue(s.bounced); assertFalse(s.finished)
        // Bouncing onto death still kills.
        s = Oca.roll(oca().copy(pos = listOf(62, 0)), 0, 6)
        assertEquals(0, s.pos[0]); assertEquals(Oca.EV_MUERTE, s.event)
        // The last goose leads to the garden.
        s = Oca.roll(oca().copy(pos = listOf(55, 0)), 0, 4)
        assertTrue(s.finished)
    }

    // ---------------------------------------------------------------- parchís
    @Test
    fun ocaBoardIsASpiral() {
        val sp = Oca.SPIRAL
        assertEquals(Oca.GOAL + 1, sp.size)
        assertEquals(sp.size, sp.toSet().size, "every square has its own cell")
        assertTrue(sp.all { (r, c) -> r in 0 until Oca.SIDE && c in 0 until Oca.SIDE })
        assertEquals(Oca.SIDE - 1 to 0, sp[0], "the start is outside, in the bottom left corner")
        // Each square touches the next one.
        for (i in 1 until sp.size) {
            val (a, b) = sp[i - 1]; val (c, d) = sp[i]
            assertEquals(1, kotlin.math.abs(a - c) + kotlin.math.abs(b - d), "square $i")
        }
        // The garden is in the middle, and the way goes inwards: the outer ring comes first.
        val (r, c) = sp[Oca.GOAL]
        assertTrue(r in 3..4 && c in 3..4)
        fun ring(i: Int) = sp[i].let { (a, b) -> minOf(a, b, Oca.SIDE - 1 - a, Oca.SIDE - 1 - b) }
        for (i in 1 until sp.size) assertTrue(ring(i) >= ring(i - 1), "square $i")
    }

    private fun parchis(n: Int = 2) = Parchis.rules.start(n, Random(1))

    @Test
    fun parchisLeavesHomeOnFive() {
        var s = Parchis.roll(parchis(), 0, 4)
        assertEquals(Parchis.EV_NO_MOVE, s.event); assertEquals(1, s.next)
        s = Parchis.roll(s, 1, 5)
        assertEquals(Parchis.MOVE, s.phase)
        assertEquals(listOf(0, 1, 2, 3), Parchis.movable(s, 1))
        s = Parchis.move(s, 1, 2)
        assertEquals(0, s.pieces[1][2])
        assertEquals(0, s.next)
        // With a 5 and a piece at home, taking it out is compulsory.
        val out = parchis().copy(pieces = listOf(listOf(10, -1, -1, -1), List(4) { -1 }))
        val five = Parchis.roll(out, 0, 5)
        assertEquals(listOf(1, 2, 3), Parchis.movable(five, 0))
        assertNull(Parchis.rules.apply(five, 0, Parchis.Move(0), Random(1)))
    }

    @Test
    fun parchisCaptureGivesTwenty() {
        // Seat 0 (yellow) at 10; seat 1 (red) sits 3 squares ahead on a plain square.
        val target = Parchis.square(0, 13)
        assertFalse(target in Parchis.SAFE)
        val redP = (target - Parchis.exitOf(2) + Parchis.RING) % Parchis.RING
        val s0 = parchis().copy(pieces = listOf(listOf(10, 30, -1, -1), listOf(redP, -1, -1, -1)))
        var s = Parchis.roll(s0, 0, 3)
        s = Parchis.move(s, 0, 0)
        assertEquals(Parchis.NEST, s.pieces[1][0], "captured piece goes home")
        assertEquals(Parchis.EV_CAPTURE, s.event)
        assertEquals(Parchis.MOVE, s.phase); assertEquals(20, s.die); assertFalse(s.fromRoll)
        s = Parchis.move(s, 0, 1)
        assertEquals(50, s.pieces[0][1])
        assertEquals(1, s.next)
        // On a safe square there is no capture.
        val safe = Parchis.SAFE.first { sq -> (sq - Parchis.exitOf(0) + Parchis.RING) % Parchis.RING in 4..60 }
        val myP = (safe - Parchis.exitOf(0) + Parchis.RING) % Parchis.RING
        val theirs = (safe - Parchis.exitOf(2) + Parchis.RING) % Parchis.RING
        val t0 = parchis().copy(pieces = listOf(listOf(myP - 2, -1, -1, -1), listOf(theirs, -1, -1, -1)))
        var t = Parchis.roll(t0, 0, 2)
        t = Parchis.move(t, 0, 0)
        assertEquals(theirs, t.pieces[1][0], "safe squares protect")
        assertEquals(myP, t.pieces[0][0])
    }

    @Test
    fun parchisBarrierBlocks() {
        // Seat 1 holds a barrier 3 squares ahead of seat 0's piece.
        val ahead = Parchis.square(0, 13)
        val redP = (ahead - Parchis.exitOf(2) + Parchis.RING) % Parchis.RING
        val s0 = parchis().copy(pieces = listOf(listOf(10, -1, -1, -1), listOf(redP, redP, -1, -1)))
        assertFalse(Parchis.canMove(s0, 0, 0, 3, true), "can't land on a barrier")
        assertFalse(Parchis.canMove(s0, 0, 0, 4, true), "can't pass a barrier")
        assertTrue(Parchis.canMove(s0, 0, 0, 2, true))
        // Own barrier blocks you too; one piece doesn't.
        val own = parchis().copy(pieces = listOf(listOf(10, 12, 12, -1), List(4) { -1 }))
        assertFalse(Parchis.canMove(own, 0, 0, 4, true))
        val single = own.copy(pieces = listOf(listOf(10, 12, 20, -1), List(4) { -1 }))
        assertTrue(Parchis.canMove(single, 0, 0, 4, true))
    }

    @Test
    fun parchisSixesAndCentre() {
        // A 6 with every piece out counts 7 and rolls again.
        val out = parchis().copy(pieces = listOf(listOf(0, 1, 2, 3), List(4) { -1 }))
        var s = Parchis.roll(out, 0, 6)
        assertEquals(7, s.die)
        s = Parchis.move(s, 0, 3)
        assertEquals(10, s.pieces[0][3]); assertEquals(0, s.next); assertEquals(Parchis.ROLL, s.phase)
        s = Parchis.move(Parchis.roll(s, 0, 6), 0, 3)
        s = Parchis.roll(s, 0, 6)
        assertEquals(Parchis.NEST, s.pieces[0][3], "third six: the last piece moved goes home")
        assertEquals(1, s.next)
        // The centre needs the exact count and gives 10.
        val near = parchis().copy(pieces = listOf(listOf(68, -1, -1, 5), List(4) { -1 }))
        assertFalse(Parchis.canMove(near, 0, 0, 4, true))
        var h = Parchis.move(Parchis.roll(near, 0, 3), 0, 0)
        assertEquals(Parchis.HOME, h.pieces[0][0])
        assertEquals(10, h.die); assertEquals(Parchis.MOVE, h.phase)
        h = Parchis.move(h, 0, 3)
        assertEquals(15, h.pieces[0][3])
        // A third six spares a piece already in its home column.
        var lane = parchis().copy(pieces = listOf(listOf(60, 20, 30, 40), List(4) { -1 }))
        lane = Parchis.move(Parchis.roll(lane, 0, 6), 0, 1)
        lane = Parchis.move(Parchis.roll(lane, 0, 6), 0, 0)
        assertEquals(67, lane.pieces[0][0])
        lane = Parchis.roll(lane, 0, 6)
        assertEquals(Parchis.EV_THREE, lane.event)
        assertEquals(67, lane.pieces[0][0], "in the home column: safe from the third six")
        assertEquals(1, lane.next)
    }

    @Test
    fun parchisSixOpensBarrier() {
        // Every piece out: a 6 counts 7 and the barrier on 10 has to open.
        val s0 = parchis().copy(pieces = listOf(listOf(10, 10, 30, 40), List(4) { -1 }))
        val s = Parchis.roll(s0, 0, 6)
        assertEquals(7, s.die)
        assertEquals(listOf(0, 1), Parchis.movable(s, 0))
        assertNull(Parchis.rules.apply(s, 0, Parchis.Move(2), Random(1)))
        val opened = Parchis.move(s, 0, 1)
        assertEquals(listOf(10, 17, 30, 40), opened.pieces[0])
        assertEquals(0, opened.next, "the 6 still rolls again")
        // Any other count leaves the barrier alone.
        assertEquals(listOf(0, 1, 2, 3), Parchis.movable(Parchis.roll(s0, 0, 4), 0))
        // Two barriers: either may open, but the one on 10 can't pass the one on 12.
        val two = Parchis.roll(parchis().copy(pieces = listOf(listOf(10, 10, 12, 12), List(4) { -1 })), 0, 6)
        assertEquals(listOf(2, 3), Parchis.movable(two, 0))
        // A barrier that can't move (a red barrier ahead) doesn't oblige: other pieces move.
        val ahead = Parchis.square(0, 13)
        val redP = (ahead - Parchis.exitOf(2) + Parchis.RING) % Parchis.RING
        val blocked = Parchis.roll(parchis().copy(pieces = listOf(listOf(10, 10, 40, -1), listOf(redP, redP, -1, -1))), 0, 6)
        assertEquals(6, blocked.die)
        assertEquals(listOf(2), Parchis.movable(blocked, 0))
        // The prize of a capture is not a roll: no obligation.
        assertEquals(listOf(0, 1, 2, 3), Parchis.movable(s.copy(die = 20, fromRoll = false), 0))
    }

    @Test
    fun parchisExitCapture() {
        // Yellow's exit holds a red and a blue piece: coming out with a 5 takes one of them (20 to count).
        val exit = Parchis.exitOf(0)
        val s0 = Parchis.rules.start(3, Random(1)).let { st ->
            st.copy(pieces = listOf(listOf(-1, 20, -1, -1), listOf((exit - Parchis.exitOf(1) + 68) % 68, -1, -1, -1), listOf((exit - Parchis.exitOf(2) + 68) % 68, -1, -1, -1)))
        }
        var s = Parchis.move(Parchis.roll(s0, 0, 5), 0, 0)
        assertEquals(0, s.pieces[0][0])
        assertEquals(Parchis.EV_CAPTURE, s.event)
        assertEquals(1, listOf(s.pieces[1][0], s.pieces[2][0]).count { it == Parchis.NEST })
        assertEquals(20, s.die)
        // Only one foreign piece there: it is a seguro, both stay.
        val one = s0.copy(pieces = listOf(s0.pieces[0], s0.pieces[1], List(4) { -1 }))
        s = Parchis.move(Parchis.roll(one, 0, 5), 0, 0)
        assertEquals(Parchis.EV_OUT, s.event)
        assertEquals(one.pieces[1][0], s.pieces[1][0])
    }

    @Test
    fun parchisBoardLinesUp() {
        // 12 seguros on the traditional numbers; the ring runs counter-clockwise as on a real board.
        assertEquals(setOf(5, 12, 17, 22, 29, 34, 39, 46, 51, 56, 63, 68), Parchis.SAFE.map { it + 1 }.toSet())
        assertEquals(listOf(5, 22, 39, 56), (0..3).map { Parchis.exitOf(it) + 1 })
        assertEquals(listOf(68, 17, 34, 51), (0..3).map { Parchis.entryOf(it) + 1 })
        for (c in 0..3) assertEquals(Parchis.entryOf(c), Parchis.square(c, Parchis.LANE - 1))
        val path = Parchis.PATH
        assertEquals(68, path.size)
        assertEquals(68, path.map { it.cx to it.cy }.toSet().size)
        var area = 0f
        for (i in path.indices) {
            val a = path[i]; val b = path[(i + 1) % path.size]
            val d = kotlin.math.hypot(a.cx - b.cx, a.cy - b.cy)
            assertTrue(d <= 2.2f, "squares ${i + 1} and ${i + 2} touch")
            area += a.cx * b.cy - b.cx * a.cy
        }
        // Screen y grows downwards: a negative area is counter-clockwise on screen.
        assertTrue(area < 0f, "counter-clockwise")
        for (c in 0..3) {
            // The exit is next to the colour's nest and the home column starts next to its entry.
            val (nx, ny) = Parchis.nestCenter(c)
            val e = path[Parchis.exitOf(c)]
            assertTrue(kotlin.math.abs(e.cx - nx) <= 4f + e.w / 2 && kotlin.math.abs(e.cy - ny) <= 4f + e.h / 2, "exit of $c by its nest")
            val en = path[Parchis.entryOf(c)]; val l1 = Parchis.laneSq(c, 1); val l7 = Parchis.laneSq(c, 7)
            assertEquals(1f, kotlin.math.hypot(en.cx - l1.cx, en.cy - l1.cy), 0.01f)
            assertEquals(3.5f, kotlin.math.hypot(l7.cx - 11f, l7.cy - 11f), 0.01f, "home column ends at the centre")
        }
    }
}
