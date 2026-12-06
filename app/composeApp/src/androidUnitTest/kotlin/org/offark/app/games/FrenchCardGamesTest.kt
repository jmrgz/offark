package org.offark.app.games

import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import org.offark.app.games.cartablanca.CartaBlanca
import org.offark.app.games.corazones.Corazones
import org.offark.app.games.french.CLUBS
import org.offark.app.games.french.DIAMONDS
import org.offark.app.games.french.FCard
import org.offark.app.games.french.FrenchDeck
import org.offark.app.games.french.HEARTS
import org.offark.app.games.french.SPADES
import org.offark.app.games.french.Tricks
import org.offark.app.games.ocholoco.OchoLoco
import org.offark.app.games.pesca.Pesca
import org.offark.app.games.picas.Picas
import org.offark.app.games.veintiuno.Veintiuno

/** The French-deck games: deck, rules, scoring, what each seat may see, and whole games with the machine. */
class FrenchCardGamesTest {
    private fun c(s: Int, r: Int) = FCard(s, r)

    /** Plays a game to the end with the rules' own moves; returns the final state. */
    private fun <S, M> playOut(r: Rules<S, M>, players: Int, seed: Int): S {
        val rnd = Random(seed)
        var s = r.start(players, rnd)
        var moves = 0
        while (r.winners(s) == null) {
            val seat = r.turn(s).first()
            s = assertNotNull(r.apply(s, seat, assertNotNull(r.anyMove(s, seat, rnd)), rnd))
            assertTrue(++moves < 10_000, "no end")
        }
        return s
    }

    @Test
    fun deckHas52UniqueCards() {
        val d = FrenchDeck.full()
        assertEquals(52, d.size)
        assertEquals(52, d.toSet().size)
        assertEquals(13, d.count { it.s == HEARTS })
        assertEquals(26, d.count { it.red })
        assertTrue(d.none { it.hidden })
        assertEquals(FrenchDeck.shuffled(Random(4)), FrenchDeck.shuffled(Random(4)))
        val (hands, rest) = FrenchDeck.deal(d, 4, 13)
        assertTrue(rest.isEmpty())
        assertEquals(52, hands.flatten().toSet().size)
    }

    @Test
    fun trickWinner() {
        // Highest of the suit led; other suits never win without trumps; ace high.
        assertEquals(2, Tricks.winningIndex(listOf(c(HEARTS, 10), c(SPADES, 1), c(HEARTS, 1), c(HEARTS, 13))))
        assertEquals(0, Tricks.winningIndex(listOf(c(CLUBS, 2), c(DIAMONDS, 13))))
        // Any spade beats the suit led when spades are trumps.
        assertEquals(1, Tricks.winningIndex(listOf(c(HEARTS, 1), c(SPADES, 2), c(DIAMONDS, 1)), SPADES))
        assertEquals(2, Tricks.winningIndex(listOf(c(HEARTS, 1), c(SPADES, 2), c(SPADES, 3)), SPADES))
        assertEquals(listOf(c(HEARTS, 3)), Tricks.following(listOf(c(CLUBS, 1), c(HEARTS, 3)), listOf(c(HEARTS, 9))))
        assertEquals(2, Tricks.following(listOf(c(CLUBS, 1), c(SPADES, 3)), listOf(c(HEARTS, 9))).size)
    }

    // ---------------------------------------------------------------- corazones
    @Test
    fun heartsPassAndFirstTrick() {
        val r = Corazones.rules
        val rnd = Random(1)
        var s = r.start(4, rnd)
        assertTrue(s.passing)
        assertEquals(setOf(0, 1, 2, 3), r.turn(s), "everyone passes at once")
        assertNull(r.apply(s, 0, Corazones.Move(s.hands[0].take(2)), rnd), "3 cards")
        assertNull(r.apply(s, 0, Corazones.Move(s.hands[1].take(3)), rnd), "own cards")
        val chosen = (0 until 4).map { s.hands[it].take(3) }
        for (p in 0 until 4) {
            // Others see that seat 0 has passed, not which cards.
            s = assertNotNull(r.apply(s, p, Corazones.Move(chosen[p]), rnd))
            if (p == 0) assertTrue(r.view(s, 1).passed[0].all { it.hidden })
        }
        assertFalse(s.passing)
        // First hand passes left: seat 1 got seat 0's cards.
        assertTrue(s.hands[1].containsAll(chosen[0]))
        assertEquals(chosen[0], s.got[1])
        assertTrue(Corazones.TWO_CLUBS in s.hands[s.leader])
        assertEquals(listOf(Corazones.TWO_CLUBS), Corazones.legal(s, s.leader), "the 2 of clubs leads")
        assertTrue(r.view(s, 0).hands[2].all { it.hidden })
        assertEquals(13, r.view(s, 0).hands[2].size)
    }

    @Test
    fun heartsRulesOfPlay() {
        val base = Corazones.rules.start(4, Random(2)).copy(passing = false, tricks = 1, leader = 0)
        val hand = listOf(c(HEARTS, 5), c(CLUBS, 9), Corazones.QUEEN)
        val s = base.copy(hands = listOf(hand) + base.hands.drop(1))
        assertEquals(setOf(c(CLUBS, 9), Corazones.QUEEN), Corazones.legal(s, 0).toSet(), "no hearts lead before broken")
        assertEquals(hand.toSet(), Corazones.legal(s.copy(broken = true), 0).toSet())
        // First trick, void in clubs: no points if there is anything else.
        val first = base.copy(tricks = 0, trick = listOf(Corazones.TWO_CLUBS), leader = 3, hands = listOf(listOf(c(HEARTS, 5), c(DIAMONDS, 4), Corazones.QUEEN)) + base.hands.drop(1))
        assertEquals(listOf(c(DIAMONDS, 4)), Corazones.legal(first, 0))
    }

    @Test
    fun heartsScoringAndMoon() {
        assertEquals(26, FrenchDeck.full().sumOf(Corazones::points))
        val s = Corazones.rules.start(4, Random(3)).copy(passing = false, hand = 1, taken = listOf(0, 26, 0, 0), totals = listOf(10, 20, 30, 40))
        val moon = Corazones.endHand(s, Random(1))
        assertEquals(listOf(36, 20, 56, 66), moon.totals)
        assertEquals(1, moon.moon)
        val plain = Corazones.endHand(s.copy(taken = listOf(3, 13, 10, 0)), Random(1))
        assertEquals(listOf(13, 33, 40, 40), plain.totals)
        val end = Corazones.endHand(s.copy(taken = listOf(13, 0, 13, 0), totals = listOf(90, 0, 0, 0)), Random(1))
        assertTrue(end.over)
        assertEquals(listOf(1, 3), Corazones.rules.winners(end))
        // Hearts the machine passes: the queen of spades first.
        assertTrue(Corazones.QUEEN in Corazones.choosePass(listOf(c(CLUBS, 2), Corazones.QUEEN, c(HEARTS, 3), c(DIAMONDS, 4), c(HEARTS, 1))))
    }

    @Test
    fun heartsWholeGamesEnd() {
        repeat(3) { seed ->
            val s = playOut(Corazones.rules, 4, seed)
            assertTrue(s.totals.any { it >= Corazones.TARGET } || s.hand == Corazones.MAX_HANDS)
            assertEquals(0, s.totals.sum() % 26, "26 points a hand (or 78 with the moon)")
        }
    }

    // ---------------------------------------------------------------- picas
    @Test
    fun spadesBiddingAndPlay() {
        val r = Picas.rules
        val rnd = Random(5)
        var s = r.start(4, rnd)
        assertTrue(s.bidding)
        assertEquals(0, s.next, "the player after the dealer bids first")
        assertNull(r.apply(s, 0, Picas.Move(bid = 14), rnd))
        assertNull(r.apply(s, 0, Picas.Move(card = s.hands[0][0]), rnd), "bid first")
        for (p in 0 until 4) s = assertNotNull(r.apply(s, p, Picas.Move(bid = 3), rnd))
        assertFalse(s.bidding)
        assertEquals(0, s.next)
        // No spade lead before they are broken (unless only spades).
        val t = s.copy(hands = listOf(listOf(c(SPADES, 1), c(HEARTS, 2))) + s.hands.drop(1))
        assertEquals(listOf(c(HEARTS, 2)), Picas.legal(t, 0))
        assertEquals(listOf(c(SPADES, 1)), Picas.legal(t.copy(hands = listOf(listOf(c(SPADES, 1))) + s.hands.drop(1)), 0))
        assertTrue(r.view(s, 1).hands[0].all { it.hidden })
    }

    @Test
    fun spadesScoring() {
        // Pair 0 bid 4+3 = 7, took 8: 70 + 1 bag. Pair 1 bid 5 + nil; the nil took 1: -50 - 100.
        val (pts, bags) = Picas.scoreHand(bids = listOf(4, 5, 3, 0), won = listOf(5, 4, 3, 1), bags = listOf(9, 0))
        assertEquals(71 - 100, pts[0], "the 10th bag costs 100")
        assertEquals(0, bags[0])
        assertEquals(-50 - 100, pts[1])
        assertEquals(1, bags[1], "a broken nil's trick is a bag")
        val (nil, _) = Picas.scoreHand(listOf(0, 6, 4, 6), listOf(0, 6, 7, 0), listOf(0, 0))
        assertEquals(100 + 40 + 3, nil[0], "nil made and the partner's 4 with 3 over")
        assertEquals(-120, nil[1])
        assertTrue(Picas.estimate(FrenchDeck.full().filter { it.s == SPADES }) == 13)
    }

    @Test
    fun spadesWholeGamesEnd() {
        repeat(3) { seed ->
            val s = playOut(Picas.rules, 4, seed)
            assertTrue(s.scores.any { it >= Picas.TARGET } || s.hand == Picas.MAX_HANDS)
        }
    }

    // ---------------------------------------------------------------- ocho loco
    @Test
    fun crazyEightsMatchesAndEights() {
        val r = OchoLoco.rules
        val rnd = Random(6)
        val base = r.start(3, rnd)
        assertEquals(listOf(5, 5, 5), base.hands.map { it.size })
        assertEquals(7, r.start(2, rnd).hands[0].size)
        assertTrue(base.top.r != 8, "never an 8 to start")
        assertEquals(52, base.hands.sumOf { it.size } + base.stock.size + base.pile.size)
        val s = base.copy(pile = listOf(c(HEARTS, 5)), suit = HEARTS, next = 0, hands = listOf(listOf(c(HEARTS, 9), c(CLUBS, 5), c(SPADES, 8), c(CLUBS, 2))) + base.hands.drop(1))
        assertEquals(setOf(c(HEARTS, 9), c(CLUBS, 5), c(SPADES, 8)), OchoLoco.playable(s, 0).toSet())
        assertNull(r.apply(s, 0, OchoLoco.Move(c(CLUBS, 2)), rnd), "neither suit nor rank")
        assertNull(r.apply(s, 0, OchoLoco.Move(draw = true), rnd), "can play, so no drawing")
        assertNull(r.apply(s, 0, OchoLoco.Move(c(SPADES, 8)), rnd), "an 8 names a suit")
        val after = assertNotNull(r.apply(s, 0, OchoLoco.Move(c(SPADES, 8), DIAMONDS), rnd))
        assertEquals(DIAMONDS, after.suit)
        assertEquals(1, after.next)
        // Stuck: draw (and keep the turn) until something fits.
        val stuck = s.copy(hands = listOf(listOf(c(CLUBS, 2))) + base.hands.drop(1))
        assertNull(r.apply(stuck, 0, OchoLoco.Move(), rnd), "must draw before passing")
        val drew = assertNotNull(r.apply(stuck, 0, OchoLoco.Move(draw = true), rnd))
        assertEquals(0, drew.next)
        assertEquals(2, drew.hands[0].size)
        assertTrue(r.view(drew, 1).hands[0].all { it.hidden })
        assertTrue(r.view(drew, 1).stock.all { it.hidden })
    }

    @Test
    fun crazyEightsEndsWhenEveryonePasses() {
        val r = OchoLoco.rules
        val base = r.start(2, Random(7))
        var s = base.copy(stock = emptyList(), pile = listOf(c(HEARTS, 5)), suit = HEARTS, next = 0, hands = listOf(listOf(c(CLUBS, 2)), listOf(c(CLUBS, 3), c(SPADES, 4))))
        s = assertNotNull(r.apply(s, 0, OchoLoco.Move(), Random(1)))
        s = assertNotNull(r.apply(s, 1, OchoLoco.Move(), Random(1)))
        assertEquals(listOf(0), r.winners(s), "fewest cards")
    }

    // ---------------------------------------------------------------- pesca
    @Test
    fun goFishAskingAndBooks() {
        val r = Pesca.rules
        val rnd = Random(8)
        val base = r.start(3, rnd)
        assertEquals(52, base.hands.sumOf { it.size } + base.stock.size + base.books.sumOf { it.size } * 4)
        val s = base.copy(
            next = 0, books = List(3) { emptyList() },
            hands = listOf(listOf(c(SPADES, 7), c(HEARTS, 7), c(CLUBS, 7), c(CLUBS, 2)), listOf(c(DIAMONDS, 7), c(HEARTS, 3)), listOf(c(HEARTS, 9))),
            stock = listOf(c(DIAMONDS, 2), c(SPADES, 9)),
        )
        assertNull(r.apply(s, 0, Pesca.Move(1, 3), rnd), "ask only for a rank you hold")
        assertNull(r.apply(s, 0, Pesca.Move(0, 7), rnd), "not yourself")
        val got = assertNotNull(r.apply(s, 0, Pesca.Move(1, 7), rnd))
        assertEquals(listOf(7), got.books[0], "four sevens make a book")
        assertEquals(0, got.next, "a good ask goes again")
        assertEquals(1, got.log.last().got)
        // Go fish and catch the rank asked for: go again.
        val lucky = assertNotNull(r.apply(got, 0, Pesca.Move(2, 2), rnd))
        assertTrue(lucky.log.last().lucky)
        assertEquals(0, lucky.next)
        // Go fish without luck: the turn passes.
        val miss = assertNotNull(r.apply(s, 0, Pesca.Move(2, 2), rnd).let { it!!.copy(stock = listOf(c(SPADES, 9))) }.let { r.apply(it, 0, Pesca.Move(2, 7), rnd) })
        assertEquals(1, miss.next)
        assertTrue(r.view(s, 1).hands[0].all { it.hidden })
    }

    @Test
    fun goFishWholeGamesBookEverything() {
        for (n in 2..5) {
            val s = playOut(Pesca.rules, n, n)
            assertEquals(13, s.books.sumOf { it.size })
            assertTrue(s.hands.all { it.isEmpty() })
        }
    }

    // ---------------------------------------------------------------- veintiuno
    @Test
    fun twentyOneTotals() {
        assertEquals(21, Veintiuno.total(listOf(c(SPADES, 1), c(HEARTS, 13))))
        assertTrue(Veintiuno.natural(listOf(c(SPADES, 1), c(HEARTS, 10))))
        assertEquals(12, Veintiuno.total(listOf(c(SPADES, 1), c(HEARTS, 1))))
        assertEquals(13, Veintiuno.total(listOf(c(SPADES, 1), c(HEARTS, 9), c(CLUBS, 3))))
        assertEquals(22, Veintiuno.total(listOf(c(SPADES, 12), c(HEARTS, 9), c(CLUBS, 3))))
    }

    @Test
    fun twentyOneRoundAndHiddenDealerCard() {
        val r = Veintiuno.rules
        val rnd = Random(9)
        var s = r.start(2, rnd)
        assertFalse(s.dealt)
        assertNull(r.apply(s, 0, Veintiuno.Move(Veintiuno.Act.BET, 15), rnd), "10, 20 or 30")
        assertNull(r.apply(s, 0, Veintiuno.Move(Veintiuno.Act.HIT), rnd), "bet first")
        s = assertNotNull(r.apply(s, 0, Veintiuno.Move(Veintiuno.Act.BET, 10), rnd))
        s = assertNotNull(r.apply(s, 1, Veintiuno.Move(Veintiuno.Act.BET, 20), rnd))
        if (s.round == 1) {
            assertTrue(s.dealt)
            assertEquals(2, s.dealer.size)
            val v = r.view(s, 0)
            assertFalse(v.dealer[0].hidden)
            assertTrue(v.dealer[1].hidden, "the dealer's second card is hidden")
            assertEquals(s.cards, v.cards, "players' cards are face up")
        }
        // Settle a known round: player 0 stands on 20, player 1 goes over, the dealer has 18.
        val base = r.start(2, Random(1))
        val t = base.copy(
            bets = listOf(10, 20), dealt = true, next = 0, done = listOf(false, true),
            cards = listOf(listOf(c(SPADES, 10), c(HEARTS, 13)), listOf(c(SPADES, 9), c(HEARTS, 8), c(CLUBS, 7))),
            dealer = listOf(c(DIAMONDS, 10), c(CLUBS, 8)),
        )
        val after = assertNotNull(r.apply(t, 0, Veintiuno.Move(Veintiuno.Act.STAND), Random(1)))
        assertEquals(listOf(10, -20), after.last!!.delta)
        assertEquals(listOf(110, 80), after.chips)
        assertEquals(2, after.round)
        // A natural pays 3 to 2.
        val nat = t.copy(cards = listOf(listOf(c(SPADES, 1), c(HEARTS, 13)), t.cards[1]))
        assertEquals(15, assertNotNull(r.apply(nat, 0, Veintiuno.Move(Veintiuno.Act.STAND), Random(1))).last!!.delta[0])
    }

    @Test
    fun twentyOneAloneWinsOnlyAboveTheStart() {
        val s = Veintiuno.rules.start(1, Random(1))
        assertEquals(emptyList(), Veintiuno.rules.winners(s.copy(finished = true)))
        assertEquals(listOf(0), Veintiuno.rules.winners(s.copy(finished = true, chips = listOf(130))))
        repeat(5) { seed ->
            val end = playOut(Veintiuno.rules, 1 + seed, seed)
            assertTrue(end.finished)
        }
    }

    // ---------------------------------------------------------------- carta blanca
    @Test
    fun freeCellsDealAndMoves() {
        val s = CartaBlanca.deal(Random(10))
        assertEquals(listOf(7, 7, 7, 7, 6, 6, 6, 6), s.cols.map { it.size })
        assertEquals(52, s.cols.flatten().toSet().size)
        assertEquals(5, CartaBlanca.maxMovable(s, false), "4 free cells + 1")
        val cols = listOf(
            listOf(c(SPADES, 9), c(HEARTS, 8), c(CLUBS, 7)), listOf(c(DIAMONDS, 10)), listOf(c(HEARTS, 1)), emptyList(),
        ) + List(4) { emptyList<FCard>() }
        val t = CartaBlanca.State(cols)
        assertEquals(3, CartaBlanca.runLength(cols[0]))
        // The 9-8-7 run goes onto the red 10 (enough room); the ace goes up; a card goes to a cell.
        val moved = assertNotNull(CartaBlanca.play(t, CartaBlanca.Move(0, 1, 3)))
        assertEquals(4, moved.cols[1].size)
        assertNull(CartaBlanca.play(t, CartaBlanca.Move(0, 2, 1)), "an 8 does not go on an ace")
        val up = assertNotNull(CartaBlanca.play(t, CartaBlanca.Move(2, CartaBlanca.FOUND)))
        assertEquals(1, up.found[HEARTS])
        val cell = assertNotNull(CartaBlanca.play(t, CartaBlanca.Move(1, CartaBlanca.CELL + 2)))
        assertEquals(c(DIAMONDS, 10), cell.cells[2])
        assertNull(CartaBlanca.play(cell, CartaBlanca.Move(0, CartaBlanca.CELL + 2)), "a cell holds one card")
        // Too many cards for the room there is: all cells full and no empty column but the target.
        val full = t.copy(cells = List(4) { c(CLUBS, 13 - it) }, cols = cols.map { it.ifEmpty { listOf(c(DIAMONDS, 2)) } })
        assertEquals(1, CartaBlanca.maxMovable(full, false))
        assertNull(CartaBlanca.play(full, CartaBlanca.Move(0, 1, 3)))
    }

    @Test
    fun freeCellsWinAndGiveUp() {
        // Everything up but the kings, which sit in the cells: four moves win.
        var s = CartaBlanca.State(cols = List(8) { emptyList() }, cells = (0..3).map { c(it, 13) }, found = List(4) { 12 })
        for (i in 0..3) s = assertNotNull(CartaBlanca.rules.apply(s, 0, assertNotNull(CartaBlanca.rules.anyMove(s, 0, Random(1))), Random(1)))
        assertEquals(listOf(0), CartaBlanca.rules.winners(s))
        val g = CartaBlanca.play(CartaBlanca.deal(Random(1)), CartaBlanca.Move(CartaBlanca.GIVE_UP))!!
        assertEquals(emptyList(), CartaBlanca.rules.winners(g))
        assertTrue(CartaBlanca.rules.turn(g).isEmpty())
    }
}
