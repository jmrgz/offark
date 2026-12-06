package org.offark.app.games.ocholoco

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import kotlin.random.Random
import kotlinx.serialization.Serializable
import org.jetbrains.compose.resources.stringResource
import org.offark.app.games.Board
import org.offark.app.games.GameDef
import org.offark.app.games.Rules
import org.offark.app.games.cards.Pile
import org.offark.app.games.cards.TableArea
import org.offark.app.games.french.FCard
import org.offark.app.games.french.FrenchCardFace
import org.offark.app.games.french.FrenchDeck
import org.offark.app.games.french.FrenchHand
import org.offark.app.games.french.FrenchSuitIcon
import org.offark.app.games.french.frenchCardName
import org.offark.app.games.french.frenchSuitName
import org.offark.app.games.french.maskedF
import org.offark.app.generated.resources.*

/**
 * Ocho loco (crazy eights), 2–5 players. 7 cards each with 2 players, 5 with more; one card starts the pile.
 * In turn, play a card of the same suit or the same rank as the top of the pile. An 8 can always be played and
 * whoever plays it chooses the suit to follow. Who cannot play draws one card at a time until they can; with
 * the stock spent (the pile is shuffled back in when it can be), they pass. First to empty their hand wins.
 * If everyone passes in a row the game stops and the fewest cards win.
 */
object OchoLoco {
    @Serializable
    data class Play(val seat: Int, val card: FCard? = null, val suit: Int = -1, val drew: Boolean = false)

    @Serializable
    data class State(
        val hands: List<List<FCard>>,
        /** Face down, top first. */
        val stock: List<FCard>,
        /** The pile, top last. */
        val pile: List<FCard>,
        /** The suit to follow (the top card's, or the one chosen with an 8). */
        val suit: Int,
        val next: Int = 0,
        /** Passes in a row (everybody stuck ends the game). */
        val passes: Int = 0,
        /** Recent moves, newest last. */
        val log: List<Play> = emptyList(),
        val over: Boolean = false,
    ) {
        val n: Int get() = hands.size
        val top: FCard get() = pile.last()
    }

    /** Play [card] (with [suit] for an 8), or draw one ([draw]), or pass (neither). */
    @Serializable
    data class Move(val card: FCard? = null, val suit: Int = -1, val draw: Boolean = false)

    fun matches(s: State, c: FCard) = !c.hidden && (c.r == 8 || c.s == s.suit || c.r == s.top.r)
    fun playable(s: State, seat: Int) = s.hands[seat].filter { matches(s, it) }

    /** Cards left to draw, counting the pile that can be shuffled back. */
    fun canDraw(s: State) = s.stock.isNotEmpty() || s.pile.size > 1

    val rules = object : Rules<State, Move> {
        override val stateSerializer = State.serializer()
        override val moveSerializer = Move.serializer()

        override fun start(players: Int, rnd: Random): State {
            val n = players.coerceIn(2, 5)
            val (hands, rest) = FrenchDeck.deal(FrenchDeck.shuffled(rnd), n, if (n == 2) 7 else 5)
            // The first card of the pile is never an 8: it goes under the stock.
            val first = rest.indexOfFirst { it.r != 8 }
            val starter = rest[first]
            val stock = rest.filterIndexed { i, _ -> i != first }.let { it.drop(first) + it.take(first) }
            return State(hands = hands, stock = stock, pile = listOf(starter), suit = starter.s)
        }

        override fun turn(s: State): Set<Int> = if (s.over) emptySet() else setOf(s.next)

        override fun apply(s: State, seat: Int, m: Move, rnd: Random): State? {
            if (s.over || seat != s.next) return null
            val log = { p: Play -> (s.log + p).takeLast(s.n + 1) }
            val c = m.card
            if (c != null) {
                if (m.draw || c !in s.hands[seat] || !matches(s, c)) return null
                if (c.r == 8 && m.suit !in 0..3) return null
                val hands = s.hands.toMutableList().also { it[seat] = it[seat] - c }
                val suit = if (c.r == 8) m.suit else c.s
                return s.copy(
                    hands = hands, pile = s.pile + c, suit = suit, next = (seat + 1) % s.n, passes = 0,
                    log = log(Play(seat, c, if (c.r == 8) suit else -1)), over = hands[seat].isEmpty(),
                )
            }
            if (playable(s, seat).isNotEmpty()) return null // draw or pass only when nothing fits
            if (m.draw) {
                if (!canDraw(s)) return null
                var stock = s.stock
                var pile = s.pile
                if (stock.isEmpty()) { stock = pile.dropLast(1).shuffled(rnd); pile = listOf(pile.last()) }
                val hands = s.hands.toMutableList().also { it[seat] = it[seat] + stock.first() }
                // Same seat goes on: plays what it drew, or draws again.
                val lastIsDraw = s.log.lastOrNull()?.let { it.seat == seat && it.drew } == true
                val newLog = if (lastIsDraw) s.log else log(Play(seat, drew = true))
                return s.copy(hands = hands, stock = stock.drop(1), pile = pile, passes = 0, log = newLog)
            }
            if (canDraw(s)) return null // must draw first
            val passes = s.passes + 1
            return s.copy(next = (seat + 1) % s.n, passes = passes, log = log(Play(seat)), over = passes >= s.n)
        }

        override fun winners(s: State): List<Int>? {
            if (!s.over) return null
            val fewest = s.hands.minOf { it.size }
            val top = s.hands.indices.filter { s.hands[it].size == fewest }
            return if (top.size == s.n) emptyList() else top
        }

        override fun view(s: State, seat: Int): State = s.copy(
            hands = s.hands.mapIndexed { i, h -> if (i == seat) h else h.maskedF() },
            stock = s.stock.maskedF(),
        )

        override fun ai(s: State, seat: Int, rnd: Random): Move? {
            if (s.over || seat != s.next) return null
            val hand = s.hands[seat]
            val ok = playable(s, seat)
            if (ok.isEmpty()) return if (canDraw(s)) Move(draw = true) else Move()
            // Keep the 8s for when nothing else fits; play into the suit I hold most of.
            val plain = ok.filter { it.r != 8 }
            if (plain.isNotEmpty()) return Move(plain.maxBy { c -> hand.count { it.s == c.s } * 20 + c.r + rnd.nextInt(3) })
            val rest = hand - ok[0]
            val suit = (0..3).maxBy { su -> rest.count { it.s == su } * 10 + rnd.nextInt(5) }
            return Move(ok[0], suit)
        }

        override fun score(s: State, seat: Int): String = s.hands[seat].size.toString()
    }

    val def = GameDef(
        id = "ocho-loco", emoji = "8️⃣", title = Res.string.game_ocholoco, subtitle = Res.string.game_ocholoco_sub,
        rules = rules, players = 2..5, hidden = true, help = Res.string.game_ocholoco_help,
    ) { b -> BoardUi(b) }

    @Composable
    private fun BoardUi(b: Board<State, Move>) {
        val v = b.view
        val you = stringResource(Res.string.games_you)
        fun name(seat: Int) = if (seat == b.me) you else b.seats.getOrNull(seat)?.name ?: "?"
        var eight by remember(v) { mutableStateOf<FCard?>(null) }
        Column(
            Modifier.fillMaxWidth().widthIn(max = 520.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            TableArea {
                Row(horizontalArrangement = Arrangement.spacedBy(20.dp), verticalAlignment = Alignment.CenterVertically) {
                    Pile(v.stock.size, width = 56.dp)
                    FrenchCardFace(v.top, width = 64.dp)
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        FrenchSuitIcon(v.suit, Modifier.size(32.dp))
                        Text(frenchSuitName(v.suit), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSecondaryContainer)
                    }
                }
            }
            for (p in v.log) {
                val c = p.card
                Text(
                    if (p.seat == b.me) when {
                        c != null && p.suit >= 0 -> stringResource(Res.string.game_ocholoco_played_eight_you, frenchSuitName(p.suit))
                        c != null -> stringResource(Res.string.game_ocholoco_played_you, frenchCardName(c))
                        p.drew -> stringResource(Res.string.game_ocholoco_drew_you)
                        else -> stringResource(Res.string.game_ocholoco_passed_you)
                    } else when {
                        c != null && p.suit >= 0 -> stringResource(Res.string.game_ocholoco_played_eight, name(p.seat), frenchSuitName(p.suit))
                        c != null -> stringResource(Res.string.game_ocholoco_played, name(p.seat), frenchCardName(c))
                        p.drew -> stringResource(Res.string.game_ocholoco_drew, name(p.seat))
                        else -> stringResource(Res.string.game_ocholoco_passed, name(p.seat))
                    },
                    style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center,
                )
            }
            Text(
                (0 until v.n).filter { it != b.me }.map { stringResource(Res.string.game_ocholoco_cards, name(it), v.hands[it].size) }.joinToString(" · "),
                style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.Center,
            )
            if (b.me !in 0 until v.n) return@Column
            val hand = FrenchDeck.sorted(v.hands[b.me])
            val canPlay = playable(v, b.me).isNotEmpty()
            val chosen = eight
            if (b.myTurn && chosen != null) {
                Text(stringResource(Res.string.game_ocholoco_choose_suit), style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    for (su in 0..3) OutlinedButton(onClick = { b.play(Move(chosen, su)); eight = null }, modifier = Modifier.size(64.dp)) {
                        FrenchSuitIcon(su, Modifier.size(28.dp))
                    }
                }
            } else if (b.myTurn) {
                if (canPlay) Text(stringResource(Res.string.game_ocholoco_tap), style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary, textAlign = TextAlign.Center)
                else FilledTonalButton(onClick = { b.play(if (canDraw(v)) Move(draw = true) else Move()) }, modifier = Modifier.heightIn(min = 48.dp)) {
                    Text(stringResource(if (canDraw(v)) Res.string.game_ocholoco_draw else Res.string.game_ocholoco_pass))
                }
            }
            FrenchHand(hand, enabled = b.myTurn, playable = { matches(v, it) }, selected = setOfNotNull(eight)) { c ->
                if (c.r == 8) eight = c else b.play(Move(c))
            }
        }
    }
}
