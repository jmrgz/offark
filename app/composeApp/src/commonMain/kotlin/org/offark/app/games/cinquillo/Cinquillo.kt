package org.offark.app.games.cinquillo

import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.random.Random
import kotlinx.serialization.Serializable
import org.jetbrains.compose.resources.stringResource
import org.offark.app.games.Board
import org.offark.app.games.GameDef
import org.offark.app.games.Rules
import org.offark.app.games.cards.Card
import org.offark.app.games.cards.CardFace
import org.offark.app.games.cards.Deck
import org.offark.app.games.cards.HandRow
import org.offark.app.games.cards.OROS
import org.offark.app.games.cards.SuitIcon
import org.offark.app.games.cards.TableArea
import org.offark.app.games.cards.cardHeight
import org.offark.app.games.cards.cardName
import org.offark.app.games.cards.masked
import org.offark.app.generated.resources.*

/**
 * Cinquillo, 2–4 players. All the cards are dealt; whoever has the 5 de oros starts with it. Then each in turn
 * plays a 5 to open a suit, or the card just below or above a suit already on the table (… 4, 5, 6 … 7, sota).
 * Who cannot play passes. The first to empty their hand wins.
 */
object Cinquillo {
    val START = Card(OROS, 5)

    @Serializable
    data class Play(val seat: Int, val card: Card? = null)

    @Serializable
    data class State(
        val hands: List<List<Card>>,
        /** Per suit, the lowest and highest card on the table, as [Card.order]; -1 = suit not open. */
        val lo: List<Int> = List(4) { -1 },
        val hi: List<Int> = List(4) { -1 },
        val next: Int,
        val started: Boolean = false,
        /** The last moves, newest last (to show what the others did). */
        val log: List<Play> = emptyList(),
        val winner: Int = -1,
    ) {
        val n: Int get() = hands.size
    }

    /** A card to play, or null to pass. */
    @Serializable
    data class Move(val card: Card? = null)

    fun legal(s: State, c: Card): Boolean = when {
        c.hidden -> false
        !s.started -> c == START
        s.lo[c.s] < 0 -> c.r == 5
        else -> c.order == s.lo[c.s] - 1 || c.order == s.hi[c.s] + 1
    }

    fun legalCards(s: State, seat: Int): List<Card> = s.hands[seat].filter { legal(s, it) }

    val rules = object : Rules<State, Move> {
        override val stateSerializer = State.serializer()
        override val moveSerializer = Move.serializer()

        override fun start(players: Int, rnd: Random): State {
            val n = players.coerceIn(2, 4)
            val deck = Deck.shuffled(rnd)
            val hands = (0 until n).map { p -> deck.filterIndexed { i, _ -> i % n == p } }
            return State(hands = hands, next = hands.indexOfFirst { START in it })
        }

        override fun turn(s: State) = if (s.winner >= 0) emptySet() else setOf(s.next)

        override fun apply(s: State, seat: Int, m: Move, rnd: Random): State? {
            if (s.winner >= 0 || seat != s.next) return null
            val log = (s.log + Play(seat, m.card)).takeLast(s.n)
            val c = m.card
            if (c == null) {
                if (legalCards(s, seat).isNotEmpty()) return null // pass only when nothing can be played
                return s.copy(next = (seat + 1) % s.n, log = log)
            }
            if (c !in s.hands[seat] || !legal(s, c)) return null
            val hands = s.hands.toMutableList().also { it[seat] = it[seat] - c }
            val lo = s.lo.toMutableList()
            val hi = s.hi.toMutableList()
            if (lo[c.s] < 0) { lo[c.s] = c.order; hi[c.s] = c.order }
            else if (c.order < lo[c.s]) lo[c.s] = c.order else hi[c.s] = c.order
            return s.copy(
                hands = hands, lo = lo, hi = hi, next = (seat + 1) % s.n, started = true, log = log,
                winner = if (hands[seat].isEmpty()) seat else -1,
            )
        }

        override fun winners(s: State): List<Int>? = if (s.winner >= 0) listOf(s.winner) else null

        override fun view(s: State, seat: Int): State = s.copy(hands = s.hands.mapIndexed { i, h -> if (i == seat) h else h.masked() })

        override fun ai(s: State, seat: Int, rnd: Random): Move? {
            if (s.winner >= 0 || seat != s.next) return null
            val legal = legalCards(s, seat)
            if (legal.isEmpty()) return Move(null)
            val mine = s.hands[seat]
            // Open the way to my own cards; avoid opening it for the others.
            return Move(legal.maxBy { c ->
                val below = if (c.r == 5 || c.order < (s.lo[c.s].takeIf { it >= 0 } ?: 99)) c.order else 0
                val above = if (c.r == 5 || c.order > s.hi[c.s]) 9 - c.order else 0
                val myOnes = mine.count { it.s == c.s && it != c && ((it.order < c.order && below > 0) || (it.order > c.order && above > 0)) }
                val theirs = below + above - myOnes
                myOnes * 3 - theirs + rnd.nextInt(2)
            })
        }

        override fun score(s: State, seat: Int): String = s.hands[seat].size.toString()
    }

    val def = GameDef(
        id = "cinquillo", emoji = "5️⃣", title = Res.string.game_cinquillo, subtitle = Res.string.game_cinquillo_sub,
        rules = rules, players = 2..4, hidden = true, help = Res.string.game_cinquillo_help,
    ) { b -> BoardUi(b) }

    /**
     * One suit on the table as in a real game: the cards from the lowest to the highest laid in their places
     * (1 on the left, rey on the right), overlapping so the ten places fit a phone; the number of each card
     * shows in its corner. An empty suit shows where its 5 goes; faint outlines mark the next places to play.
     */
    @Composable
    private fun SuitRun(suit: Int, lo: Int, hi: Int) {
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val cw = minOf(48.dp, maxWidth / 4)
            val step = (maxWidth - cw) / 9
            val ch = cardHeight(cw)
            Box(Modifier.fillMaxWidth().height(ch)) {
                if (lo < 0) {
                    RunSlot(step * Deck.RANKS.indexOf(5), cw, ch, "5")
                } else {
                    if (lo > 0) RunSlot(step * (lo - 1), cw, ch, "")
                    if (hi < Deck.RANKS.size - 1) RunSlot(step * (hi + 1), cw, ch, "")
                    for (i in lo..hi) CardFace(Card(suit, Deck.RANKS[i]), Modifier.offset(x = step * i), width = cw)
                }
            }
        }
    }

    @Composable
    private fun RunSlot(x: Dp, cw: Dp, ch: Dp, label: String) {
        val outline = MaterialTheme.colorScheme.outline
        Box(
            Modifier.offset(x = x).size(cw, ch).border(1.dp, outline.copy(alpha = 0.6f), RoundedCornerShape(8.dp)),
            contentAlignment = Alignment.Center,
        ) { if (label.isNotEmpty()) Text(label, style = MaterialTheme.typography.titleMedium, color = outline) }
    }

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
            TableArea {
                for (suit in 0..3) Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    SuitIcon(suit, Modifier.size(24.dp))
                    SuitRun(suit, v.lo[suit], v.hi[suit])
                }
            }
            for (p in v.log) {
                val c = p.card
                Text(
                    when {
                        c == null && p.seat == b.me -> stringResource(Res.string.game_cinquillo_passed_you)
                        c == null -> stringResource(Res.string.game_cinquillo_passed, name(p.seat))
                        p.seat == b.me -> stringResource(Res.string.game_cinquillo_played_you, cardName(c))
                        else -> stringResource(Res.string.game_cinquillo_played, name(p.seat), cardName(c))
                    },
                    style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (b.me in v.hands.indices) {
                val hand = v.hands[b.me].sortedWith(compareBy({ it.s }, { it.order }))
                val canPlay = legalCards(v, b.me).isNotEmpty()
                if (b.myTurn) {
                    if (canPlay) Text(
                        stringResource(if (!v.started) Res.string.game_cinquillo_first else Res.string.game_cinquillo_tap),
                        style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary, textAlign = TextAlign.Center,
                    ) else FilledTonalButton(onClick = { b.play(Move(null)) }, modifier = Modifier.heightIn(min = 48.dp)) {
                        Text(stringResource(Res.string.game_cinquillo_pass))
                    }
                }
                HandRow(hand, enabled = b.myTurn, playable = { legal(v, it) }, width = 56.dp) { c -> b.play(Move(c)) }
            }
        }
    }
}
