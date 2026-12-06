package org.offark.app.games.brisca

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import kotlin.random.Random
import kotlinx.serialization.Serializable
import org.jetbrains.compose.resources.stringResource
import org.offark.app.games.Board
import org.offark.app.games.GameDef
import org.offark.app.games.Rules
import org.offark.app.games.cards.Card
import org.offark.app.games.cards.CardCaption
import org.offark.app.games.cards.CardFace
import org.offark.app.games.cards.Deck
import org.offark.app.games.cards.HandRow
import org.offark.app.games.cards.OROS
import org.offark.app.games.cards.Pile
import org.offark.app.games.cards.TableArea
import org.offark.app.games.cards.masked
import org.offark.app.generated.resources.*

/**
 * Brisca, 2–4 players (4 = two teams of two, partners opposite: seats 0+2 against 1+3; with 3 players the
 * 2 de oros is left out so the tricks come even). One hand of 120 points; more than 60 wins.
 * The triunfo lies face up under the deck and is the last card drawn. No obligation to follow suit.
 */
object Brisca {
    @Serializable
    data class State(
        val hands: List<List<Card>>,
        /** Cards still to draw, top first (face down: masked in views). */
        val deck: List<Card>,
        /** The triunfo, face up under the deck: its suit is trumps. */
        val trump: Card,
        /** The triunfo card is still there (it is the last card drawn). */
        val trumpLeft: Boolean = true,
        /** Cards of the trick in play, in the order played from [leader]. */
        val trick: List<Card> = emptyList(),
        val leader: Int = 0,
        /** Points won per seat. */
        val points: List<Int>,
        /** The last trick, to show it once it is gathered. */
        val last: List<Card> = emptyList(),
        val lastLeader: Int = -1,
        val lastWinner: Int = -1,
    ) {
        val n: Int get() = hands.size
        val next: Int get() = (leader + trick.size) % n
        val over: Boolean get() = trick.isEmpty() && hands.all { it.isEmpty() }
        val left: Int get() = deck.size + if (trumpLeft) 1 else 0
    }

    @Serializable
    data class Move(val card: Card)

    /** As 11, tres 10, rey 4, caballo 3, sota 2: 120 in the deck. */
    fun points(c: Card): Int = when (c.r) { 1 -> 11; 3 -> 10; 12 -> 4; 11 -> 3; 10 -> 2; else -> 0 }

    private val STRENGTH = listOf(2, 4, 5, 6, 7, 10, 11, 12, 3, 1)
    fun strength(c: Card): Int = STRENGTH.indexOf(c.r)

    /** Index in [trick] of the card winning it: the highest triunfo, else the highest of the suit led. */
    fun winningIndex(trick: List<Card>, trumpSuit: Int): Int {
        var best = 0
        for (i in 1 until trick.size) if (beats(trick[i], trick[best], trumpSuit)) best = i
        return best
    }

    private fun beats(a: Card, b: Card, trumpSuit: Int): Boolean = when {
        a.s == b.s -> strength(a) > strength(b)
        a.s == trumpSuit -> true
        else -> false
    }

    fun team(seat: Int, n: Int) = if (n == 4) seat % 2 else seat
    fun teamPoints(s: State, seat: Int): Int = s.points.indices.filter { team(it, s.n) == team(seat, s.n) }.sumOf { s.points[it] }

    val rules = object : Rules<State, Move> {
        override val stateSerializer = State.serializer()
        override val moveSerializer = Move.serializer()

        override fun start(players: Int, rnd: Random): State {
            val n = players.coerceIn(2, 4)
            var deck = Deck.shuffled(rnd)
            if (n == 3) deck = deck - Card(OROS, 2)
            val hands = (0 until n).map { i -> deck.subList(i * 3, i * 3 + 3) }
            val trump = deck[n * 3]
            return State(hands = hands, deck = deck.drop(n * 3 + 1), trump = trump, points = List(n) { 0 })
        }

        override fun turn(s: State) = if (s.over) emptySet() else setOf(s.next)

        override fun apply(s: State, seat: Int, m: Move, rnd: Random): State? {
            if (s.over || seat != s.next || m.card !in s.hands[seat]) return null
            val hands = s.hands.toMutableList().also { it[seat] = it[seat] - m.card }
            val trick = s.trick + m.card
            if (trick.size < s.n) return s.copy(hands = hands, trick = trick)
            // Trick complete: the winner takes the points, then everyone draws, the winner first.
            val winner = (s.leader + winningIndex(trick, s.trump.s)) % s.n
            val points = s.points.toMutableList().also { it[winner] += trick.sumOf(::points) }
            var deck = s.deck
            var trumpLeft = s.trumpLeft
            for (i in 0 until s.n) {
                val p = (winner + i) % s.n
                when {
                    deck.isNotEmpty() -> { hands[p] = hands[p] + deck.first(); deck = deck.drop(1) }
                    trumpLeft -> { hands[p] = hands[p] + s.trump; trumpLeft = false }
                }
            }
            return s.copy(
                hands = hands, deck = deck, trumpLeft = trumpLeft, trick = emptyList(), leader = winner, points = points,
                last = trick, lastLeader = s.leader, lastWinner = winner,
            )
        }

        override fun winners(s: State): List<Int>? {
            if (!s.over) return null
            val byTeam = s.points.indices.groupBy { team(it, s.n) }.mapValues { (_, seats) -> seats.sumOf { s.points[it] } }
            val best = byTeam.values.max()
            val top = byTeam.filterValues { it == best }.keys
            if (top.size == byTeam.size) return emptyList()
            return s.points.indices.filter { team(it, s.n) in top }
        }

        override fun view(s: State, seat: Int): State = s.copy(
            hands = s.hands.mapIndexed { i, h -> if (i == seat) h else h.masked() },
            deck = s.deck.masked(),
        )

        override fun ai(s: State, seat: Int, rnd: Random): Move? {
            if (s.over || seat != s.next) return null
            return Move(choose(s, seat))
        }

        override fun score(s: State, seat: Int): String = teamPoints(s, seat).toString()
    }

    /** The machine: win valuable tricks cheaply, keep the triunfos, load points on a partner who wins. */
    fun choose(s: State, seat: Int): Card {
        val hand = s.hands[seat]
        val ts = s.trump.s
        val plain = hand.filter { it.s != ts }
        val trumps = hand.filter { it.s == ts }
        val lowest: (List<Card>) -> Card = { cs -> cs.minWith(compareBy<Card>({ points(it) }, { strength(it) })) }
        val throwAway = { if (plain.isNotEmpty()) lowest(plain) else lowest(trumps) }
        if (s.trick.isEmpty()) return throwAway()

        val bestIdx = winningIndex(s.trick, ts)
        val bestCard = s.trick[bestIdx]
        val bestSeat = (s.leader + bestIdx) % s.n
        val lastToPlay = s.trick.size == s.n - 1
        val onTable = s.trick.sumOf(::points)
        val partnerWins = s.n == 4 && bestSeat % 2 == seat % 2

        if (partnerWins) {
            // Load points if the partner's card is safe (we play last, or it is a triunfo or a top card).
            val safe = lastToPlay || bestCard.s == ts || strength(bestCard) >= strength(Card(0, 3))
            if (safe && plain.isNotEmpty()) return plain.maxWith(compareBy<Card>({ points(it) }, { -strength(it) }))
            return throwAway()
        }
        val wins = hand.filter { winningIndex(s.trick + it, ts) == s.trick.size }
        val plainWins = wins.filter { it.s != ts }
        if (plainWins.isNotEmpty()) {
            // Same suit, higher: costs no triunfo and brings its own points.
            return plainWins.maxWith(compareBy<Card>({ points(it) }, { strength(it) }))
        }
        val trumpWins = wins.filter { it.s == ts }
        if (trumpWins.isNotEmpty()) {
            val cheap = trumpWins.minWith(compareBy<Card>({ points(it) }, { strength(it) }))
            if (onTable >= 10 || (onTable >= 3 && points(cheap) == 0 && lastToPlay) || s.left == 0 && onTable > 0) return cheap
        }
        return throwAway()
    }

    val def = GameDef(
        id = "brisca", emoji = "🗡️", title = Res.string.game_brisca, subtitle = Res.string.game_brisca_sub,
        rules = rules, players = 2..4, hidden = true, help = Res.string.game_brisca_help,
    ) { b -> BoardUi(b) }

    @Composable
    private fun BoardUi(b: Board<State, Move>) {
        val v = b.view
        val you = stringResource(Res.string.games_you)
        fun name(seat: Int) = if (seat == b.me) you else b.seats.getOrNull(seat)?.name ?: "?"
        Column(
            Modifier.fillMaxWidth().widthIn(max = 520.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(20.dp), verticalAlignment = Alignment.Bottom) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    if (v.trumpLeft) CardFace(v.trump, width = 56.dp) else CardFace(v.trump, width = 56.dp, dim = true)
                    Text(stringResource(Res.string.game_brisca_trump), style = MaterialTheme.typography.labelLarge)
                }
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Pile(v.left)
                    Text(stringResource(Res.string.game_brisca_deck), style = MaterialTheme.typography.labelLarge)
                }
            }
            if (v.n == 4 && b.me >= 0) Text(
                stringResource(Res.string.game_brisca_partner, name((b.me + 2) % 4)),
                style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            TableArea {
                if (v.trick.isNotEmpty()) {
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        v.trick.forEachIndexed { i, c ->
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                CardFace(c, width = 60.dp)
                                CardCaption(name((v.leader + i) % v.n))
                            }
                        }
                    }
                } else if (v.last.isNotEmpty()) {
                    Text(
                        if (v.lastWinner == b.me) stringResource(Res.string.game_brisca_last_you, v.last.sumOf(::points))
                        else stringResource(Res.string.game_brisca_last, name(v.lastWinner), v.last.sumOf(::points)),
                        style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSecondaryContainer,
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        v.last.forEachIndexed { i, c ->
                            val seat = (v.lastLeader + i) % v.n
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                CardFace(c, width = 56.dp, dim = seat != v.lastWinner)
                                CardCaption(name(seat), 56.dp, strong = seat == v.lastWinner)
                            }
                        }
                    }
                } else {
                    Text(stringResource(Res.string.game_brisca_empty), color = MaterialTheme.colorScheme.onSecondaryContainer)
                }
            }
            if (b.me in v.hands.indices) {
                if (b.myTurn) Text(stringResource(Res.string.game_brisca_tap), style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
                HandRow(v.hands[b.me], enabled = b.myTurn, width = 88.dp) { c -> b.play(Move(c)) }
            }
        }
    }
}
