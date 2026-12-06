package org.offark.app.games

import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import org.offark.app.games.brisca.Brisca
import org.offark.app.games.cards.BASTOS
import org.offark.app.games.cards.COPAS
import org.offark.app.games.cards.Card
import org.offark.app.games.cards.Deck
import org.offark.app.games.cards.ESPADAS
import org.offark.app.games.cards.OROS
import org.offark.app.games.cinquillo.Cinquillo
import org.offark.app.games.escoba.Escoba
import org.offark.app.games.sieteymedia.SieteYMedia

/** The Spanish-deck games: deck, rules, scoring and what each seat may see. */
class CardGamesTest {
    @Test
    fun deckHas40UniqueCards() {
        val d = Deck.full()
        assertEquals(40, d.size)
        assertEquals(40, d.toSet().size)
        assertTrue(d.none { it.hidden })
        assertEquals(10, d.count { it.s == OROS })
        val a = Deck.shuffled(Random(7))
        assertEquals(a, Deck.shuffled(Random(7)), "same seed, same deck")
        assertEquals(d.toSet(), a.toSet())
    }

    // ---------------------------------------------------------------- brisca
    @Test
    fun briscaTrickWinner() {
        val t = ESPADAS
        // Highest of the suit led wins without triunfos: tres beats rey.
        assertEquals(1, Brisca.winningIndex(listOf(Card(COPAS, 12), Card(COPAS, 3), Card(OROS, 1)), t))
        // Any triunfo beats the as of the suit led.
        assertEquals(1, Brisca.winningIndex(listOf(Card(COPAS, 1), Card(ESPADAS, 2)), t))
        // A card of another suit (not triunfo) never wins.
        assertEquals(0, Brisca.winningIndex(listOf(Card(COPAS, 2), Card(BASTOS, 1)), t))
        // Higher triunfo wins.
        assertEquals(0, Brisca.winningIndex(listOf(Card(ESPADAS, 1), Card(ESPADAS, 3)), t))
    }

    @Test
    fun briscaPointsTotal120AndGameEnds() {
        assertEquals(120, Deck.full().sumOf(Brisca::points))
        for (n in 2..4) repeat(5) { seed ->
            val r = Brisca.rules
            val rnd = Random(seed)
            var s = r.start(n, rnd)
            assertEquals(if (n == 3) 39 else 40, s.hands.sumOf { it.size } + s.deck.size + 1)
            while (r.winners(s) == null) {
                val seat = r.turn(s).single()
                s = assertNotNull(r.apply(s, seat, r.ai(s, seat, rnd)!!, rnd))
            }
            assertEquals(120, s.points.sum(), "all the points are won ($n players)")
        }
    }

    @Test
    fun briscaRefusesCardsNotInHandAndHidesOthers() {
        val r = Brisca.rules
        val s = r.start(4, Random(3))
        val other = s.hands[1].first()
        assertNull(r.apply(s, 0, Brisca.Move(other), Random(1)))
        assertNull(r.apply(s, 1, Brisca.Move(other), Random(1)), "not seat 1's turn")
        val v = r.view(s, 0)
        assertEquals(s.hands[0], v.hands[0])
        for (i in 1..3) { assertEquals(3, v.hands[i].size); assertTrue(v.hands[i].all { it.hidden }) }
        assertTrue(v.deck.all { it.hidden })
        assertEquals(s.trump, v.trump, "the triunfo is face up")
        assertTrue(r.view(s, -1).hands.flatten().all { it.hidden }, "spectators see no hand")
    }

    @Test
    fun briscaTeamsOfFour() {
        val base = Brisca.rules.start(4, Random(1))
        val end = base.copy(hands = List(4) { emptyList() }, deck = emptyList(), trumpLeft = false, points = listOf(30, 20, 31, 39))
        assertEquals(listOf(0, 2), Brisca.rules.winners(end))
        assertEquals("61", Brisca.rules.score(end, 2))
        val draw = end.copy(points = listOf(30, 30, 30, 30))
        assertEquals(emptyList(), Brisca.rules.winners(draw))
    }

    @Test
    fun briscaMachineLoadsPointsOnPartnerAndWinsCheaply() {
        val base = Brisca.rules.start(4, Random(1))
        // Trumps: bastos. Partner (seat 0) leads the as de copas; seat 1 threw a 2; seat 2 plays last-but-one.
        val s = base.copy(
            trump = Card(BASTOS, 4), leader = 0,
            trick = listOf(Card(COPAS, 1), Card(OROS, 2)),
            hands = listOf(emptyList(), emptyList(), listOf(Card(ESPADAS, 3), Card(OROS, 4), Card(BASTOS, 2)), base.hands[3]),
        )
        assertEquals(Card(ESPADAS, 3), Brisca.choose(s, 2), "partner wins with an as: load the tres")
        // Opponent's as on the table: win it with the tres of the same suit rather than a triunfo.
        val t = base.copy(
            trump = Card(BASTOS, 4), leader = 0, trick = listOf(Card(COPAS, 12)),
            hands = listOf(emptyList(), listOf(Card(COPAS, 3), Card(BASTOS, 1), Card(OROS, 2)), base.hands[2], base.hands[3]),
        )
        assertEquals(Card(COPAS, 3), Brisca.choose(t, 1))
        // Nothing worth taking: throw the 2 away, keep the triunfo.
        val u = t.copy(trick = listOf(Card(ESPADAS, 4)), hands = listOf(emptyList(), listOf(Card(BASTOS, 1), Card(OROS, 2), Card(COPAS, 10)), base.hands[2], base.hands[3]))
        assertEquals(Card(OROS, 2), Brisca.choose(u, 1))
    }

    // ---------------------------------------------------------------- escoba
    @Test
    fun escobaCapturesSumTo15() {
        assertEquals(8, Escoba.value(Card(OROS, 10)))
        assertEquals(10, Escoba.value(Card(OROS, 12)))
        val table = listOf(Card(OROS, 5), Card(COPAS, 3), Card(BASTOS, 2), Card(ESPADAS, 10))
        // Play a 5: need 10 = 5+3+2, or sota(8)+2.
        val caps = Escoba.captures(table, Card(COPAS, 5)).map { it.toSet() }.toSet()
        assertEquals(setOf(setOf(Card(OROS, 5), Card(COPAS, 3), Card(BASTOS, 2)), setOf(Card(BASTOS, 2), Card(ESPADAS, 10))), caps)
        assertTrue(caps.all { c -> c.sumOf(Escoba::value) + 5 == 15 })
        assertTrue(Escoba.captures(listOf(Card(OROS, 1)), Card(OROS, 2)).isEmpty())
    }

    @Test
    fun escobaDetectionAndCompulsoryTake() {
        val r = Escoba.rules
        val rnd = Random(2)
        val base = r.start(2, rnd)
        val s = base.copy(
            table = listOf(Card(OROS, 5), Card(COPAS, 3)),
            hands = listOf(listOf(Card(BASTOS, 7), Card(ESPADAS, 1), Card(COPAS, 2)), base.hands[1]),
            next = 0,
        )
        // 7 + 5 + 3 = 15 clears the table: escoba.
        assertNull(r.apply(s, 0, Escoba.Move(Card(BASTOS, 7)), rnd), "can take, so must take")
        assertNull(r.apply(s, 0, Escoba.Move(Card(BASTOS, 7), listOf(Card(OROS, 5))), rnd), "7 + 5 is not 15")
        val after = assertNotNull(r.apply(s, 0, Escoba.Move(Card(BASTOS, 7), listOf(Card(OROS, 5), Card(COPAS, 3))), rnd))
        assertEquals(1, after.escobas[0])
        assertTrue(after.table.isEmpty())
        assertEquals(3, after.taken[0].size)
        assertTrue(after.last!!.escoba)
        // A card that takes nothing stays on the table.
        val s2 = s.copy(table = listOf(Card(OROS, 1)))
        val left = assertNotNull(r.apply(s2, 0, Escoba.Move(Card(ESPADAS, 1)), rnd))
        assertEquals(2, left.table.size)
        assertEquals(0, left.escobas[0])
        // The machine takes the escoba.
        assertEquals(Escoba.Move(Card(BASTOS, 7), listOf(Card(OROS, 5), Card(COPAS, 3))), r.ai(s, 0, rnd))
    }

    @Test
    fun escobaRoundScoring() {
        val all = Deck.full()
        val a = all.filter { it.s == OROS } + listOf(Card(COPAS, 7), Card(ESPADAS, 7)) // 12 cards, 10 oros, 3 sietes
        val b = all - a.toSet()
        val sc = Escoba.scoreRound(listOf(a, b), listOf(2, 1))
        // a: 2 escobas + most oros + siete de oros + most sietes (3 vs 1); b: 1 escoba + most cards.
        assertEquals(5, sc[0].points)
        assertEquals(2, sc[1].points)
        // Ties score nobody: 20 cards each, 5 oros each, 2 sietes each, siete de oros to b.
        val c = all.filter { (it.s == OROS || it.s == COPAS) && it.r in listOf(1, 2, 3, 4, 7) || (it.s == ESPADAS || it.s == BASTOS) && it.r in listOf(5, 6, 10, 11, 12) }
        val d = all - c.toSet()
        assertEquals(20, c.size)
        val tie = Escoba.scoreRound(listOf(c, d), listOf(0, 0))
        assertEquals(1, tie[0].points, "only the siete de oros")
        assertEquals(0, tie[1].points)
    }

    @Test
    fun escobaHidesHandsDeckAndPiles() {
        val r = Escoba.rules
        val s = r.start(3, Random(5))
        val v = r.view(s, 1)
        assertEquals(s.hands[1], v.hands[1])
        assertTrue(v.hands[0].all { it.hidden } && v.hands[2].all { it.hidden })
        assertTrue(v.deck.all { it.hidden })
        assertEquals(s.table, v.table, "the table is public")
    }

    @Test
    fun escobaDealerSweepsATableOf15() {
        val r = Escoba.rules
        var found = 0
        for (seed in 0 until 400) {
            val s = r.start(2, Random(seed))
            val dealer = s.dealer
            if (s.table.isEmpty()) {
                found++
                assertEquals(4, s.taken[dealer].size)
                val sum = s.taken[dealer].sumOf(Escoba::value)
                assertTrue(sum == 15 || sum == 30)
                assertEquals(sum / 15, s.escobas[dealer])
                assertEquals(dealer, s.lastTaker)
            } else {
                val sum = s.table.sumOf(Escoba::value)
                assertTrue(sum != 15 && sum != 30, "seed $seed")
                assertEquals(0, s.escobas.sum())
            }
        }
        assertTrue(found > 0, "some deals give the dealer an escoba")
    }

    // ---------------------------------------------------------------- cinquillo
    @Test
    fun cinquilloLegalPlays() {
        val r = Cinquillo.rules
        val rnd = Random(4)
        val s = r.start(4, rnd)
        assertEquals(40, s.hands.sumOf { it.size })
        val first = s.next
        assertTrue(Cinquillo.START in s.hands[first])
        assertEquals(listOf(Cinquillo.START), Cinquillo.legalCards(s, first), "only the 5 de oros to start")
        assertNull(r.apply(s, first, Cinquillo.Move(null), rnd), "cannot pass with a play")
        val s1 = assertNotNull(r.apply(s, first, Cinquillo.Move(Cinquillo.START), rnd))
        // Now: 4 and 6 de oros, and any other 5.
        assertTrue(Cinquillo.legal(s1, Card(OROS, 4)))
        assertTrue(Cinquillo.legal(s1, Card(OROS, 6)))
        assertTrue(Cinquillo.legal(s1, Card(COPAS, 5)))
        assertFalse(Cinquillo.legal(s1, Card(OROS, 3)))
        assertFalse(Cinquillo.legal(s1, Card(COPAS, 4)))
        // 7 is followed by the sota.
        val s2 = s1.copy(hi = listOf(6, -1, -1, -1))
        assertTrue(Cinquillo.legal(s2, Card(OROS, 10)))
        // Pass only when nothing can be played.
        val stuck = s1.copy(hands = s1.hands.toMutableList().also { it[s1.next] = listOf(Card(COPAS, 1)) })
        assertNotNull(r.apply(stuck, s1.next, Cinquillo.Move(null), rnd))
        // Others' hands are hidden.
        val v = r.view(s1, 0)
        assertTrue((1..3).all { i -> v.hands[i].all { it.hidden } && v.hands[i].size == s1.hands[i].size })
    }

    // ---------------------------------------------------------------- siete y media
    @Test
    fun sieteYMediaScoringAndBust() {
        assertEquals(15, SieteYMedia.total(listOf(Card(OROS, 7), Card(COPAS, 12))))
        assertEquals("7½", SieteYMedia.fmt(15))
        assertEquals("½", SieteYMedia.fmt(1))
        val r = SieteYMedia.rules
        val rnd = Random(1)
        val base = r.start(2, rnd)
        assertEquals(0, base.bank)
        assertEquals(1, base.next)
        assertNull(r.apply(base, 1, SieteYMedia.Move(SieteYMedia.Act.HIT), rnd), "bet first")
        var s = assertNotNull(r.apply(base, 1, SieteYMedia.Move(SieteYMedia.Act.BET, 2), rnd))
        // Player holds a 6 and draws a 5: over 7½, loses 2 without the bank playing.
        s = s.copy(cards = listOf(listOf(Card(OROS, 3)), listOf(Card(COPAS, 6))), deck = listOf(Card(BASTOS, 5)) + s.deck)
        val after = assertNotNull(r.apply(s, 1, SieteYMedia.Move(SieteYMedia.Act.HIT), rnd))
        assertEquals(2, after.hand, "next hand dealt")
        assertEquals(listOf(22, 18), after.chips)
        assertEquals(listOf(2, -2), after.last!!.delta)
        assertEquals(1, after.bank, "the bank goes round")

        // 7½ with two cards beats the bank and is paid double; the bank wins ties.
        val t = s.copy(cards = listOf(listOf(Card(OROS, 6), Card(OROS, 1)), listOf(Card(COPAS, 7), Card(COPAS, 11))), done = listOf(false, true), next = 0)
        val paid = assertNotNull(r.apply(t, 0, SieteYMedia.Move(SieteYMedia.Act.STAND), rnd))
        assertEquals(listOf(-4, 4), paid.last!!.delta)
        val tie = t.copy(cards = listOf(listOf(Card(OROS, 5)), listOf(Card(COPAS, 4), Card(COPAS, 1))))
        assertEquals(listOf(2, -2), assertNotNull(r.apply(tie, 0, SieteYMedia.Move(SieteYMedia.Act.STAND), rnd)).last!!.delta)
    }

    @Test
    fun sieteYMediaHidesTheFaceDownCard() {
        val r = SieteYMedia.rules
        val s0 = r.start(3, Random(9))
        val s = s0.copy(cards = listOf(listOf(Card(OROS, 3)), listOf(Card(COPAS, 2), Card(COPAS, 4)), listOf(Card(BASTOS, 1))))
        val v = r.view(s, 0)
        assertEquals(listOf(Card(OROS, 3)), v.cards[0])
        assertTrue(v.cards[1][0].hidden, "the first card is face down")
        assertEquals(Card(COPAS, 4), v.cards[1][1], "the others are face up")
        assertTrue(v.cards[2][0].hidden)
        assertTrue(v.deck.all { it.hidden })
        // Over 7½: the cards are shown.
        val bust = s.copy(bust = listOf(false, true, false))
        assertEquals(s.cards[1], r.view(bust, 0).cards[1])
    }

    @Test
    fun viewsNeverCarryHiddenCards() {
        // Every view of every seat, through a whole game, only shows that seat's own hand.
        for (def in listOf(Brisca.def, Escoba.def, Cinquillo.def)) {
            @Suppress("UNCHECKED_CAST")
            val r = def.rules as Rules<Any?, Any?>
            val rnd = Random(11)
            var s = r.start(3, rnd)
            var moves = 0
            while (r.winners(s) == null && moves < 200) {
                for (seat in -1..2) {
                    val v = r.view(s, seat)
                    val hands = when (v) {
                        is Brisca.State -> v.hands
                        is Escoba.State -> v.hands
                        is Cinquillo.State -> v.hands
                        else -> error("unknown")
                    }
                    hands.forEachIndexed { i, h -> if (i != seat) assertTrue(h.all { it.hidden }, "${def.id}: seat $seat sees hand $i") }
                }
                val seat = r.turn(s).first()
                s = r.apply(s, seat, r.ai(s, seat, rnd), rnd)!!
                moves++
            }
        }
    }
}
