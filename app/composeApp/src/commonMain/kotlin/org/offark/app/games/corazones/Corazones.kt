package org.offark.app.games.corazones

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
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
import org.offark.app.games.cards.TableArea
import org.offark.app.games.french.CLUBS
import org.offark.app.games.french.FCard
import org.offark.app.games.french.FrenchTrick
import org.offark.app.games.french.FrenchDeck
import org.offark.app.games.french.FrenchHand
import org.offark.app.games.french.FrenchRow
import org.offark.app.games.french.HEARTS
import org.offark.app.games.french.SPADES
import org.offark.app.games.french.Tricks
import org.offark.app.games.french.maskedF
import org.offark.app.generated.resources.*

/**
 * Corazones (hearts), 4 players, each on their own. 13 cards each; before each hand everyone passes 3 cards
 * (left, right, across, then no passing, and round again). The 2♣ leads the first trick; follow suit if you
 * can. No hearts or Q♠ on the first trick unless there is nothing else; hearts cannot be led until one has
 * been played. Each heart taken is 1 point, the Q♠ 13. Taking all 26 (shooting the moon) gives 26 to each of
 * the others instead. The game ends when someone reaches [TARGET] or after [MAX_HANDS] hands: fewest wins.
 */
object Corazones {
    const val TARGET = 100
    const val MAX_HANDS = 10
    val QUEEN = FCard(SPADES, 12)
    val TWO_CLUBS = FCard(CLUBS, 2)

    @Serializable
    data class State(
        val hands: List<List<FCard>>,
        /** Passing: the 3 cards each seat chose (empty = not yet; masked for the others). */
        val passed: List<List<FCard>> = List(4) { emptyList() },
        /** The cards each seat got in the pass (shown to it at the start of the hand). */
        val got: List<List<FCard>> = List(4) { emptyList() },
        val passing: Boolean = true,
        /** 1-based number of the hand being played. */
        val hand: Int = 1,
        val trick: List<FCard> = emptyList(),
        val leader: Int = 0,
        val broken: Boolean = false,
        /** Tricks played this hand (the first one has extra rules). */
        val tricks: Int = 0,
        /** Points taken this hand. */
        val taken: List<Int> = List(4) { 0 },
        val totals: List<Int> = List(4) { 0 },
        val last: List<FCard> = emptyList(),
        val lastLeader: Int = -1,
        val lastWinner: Int = -1,
        /** Points each seat got in the hand just finished, and who shot the moon (-1 = nobody). */
        val lastHand: List<Int> = emptyList(),
        val moon: Int = -1,
        val over: Boolean = false,
    ) {
        val next: Int get() = (leader + trick.size) % 4
    }

    /** Passing: 3 cards. Playing: 1 card. */
    @Serializable
    data class Move(val cards: List<FCard>)

    /** Who gets my 3 cards: left, right, across, nobody. */
    fun passOffset(hand: Int): Int = when ((hand - 1) % 4) { 0 -> 1; 1 -> 3; 2 -> 2; else -> 0 }

    fun points(c: FCard): Int = when { c.s == HEARTS -> 1; c == QUEEN -> 13; else -> 0 }

    private fun deal(hand: Int, totals: List<Int>, prev: State?, rnd: Random): State {
        val (hands, _) = FrenchDeck.deal(FrenchDeck.shuffled(rnd), 4, 13)
        val base = State(
            hands = hands, hand = hand, totals = totals,
            last = prev?.last.orEmpty(), lastLeader = prev?.lastLeader ?: -1, lastWinner = prev?.lastWinner ?: -1,
            lastHand = prev?.lastHand.orEmpty(), moon = prev?.moon ?: -1,
        )
        return if (passOffset(hand) == 0) startPlay(base.copy(passing = false)) else base
    }

    private fun startPlay(s: State): State = s.copy(passing = false, leader = s.hands.indexOfFirst { TWO_CLUBS in it })

    fun legal(s: State, seat: Int): List<FCard> {
        val hand = s.hands[seat]
        if (s.passing) return hand
        if (s.trick.isEmpty()) {
            if (s.tricks == 0) return hand.filter { it == TWO_CLUBS }
            if (!s.broken) return hand.filter { it.s != HEARTS }.ifEmpty { hand }
            return hand
        }
        val follow = Tricks.following(hand, s.trick)
        if (s.tricks == 0 && follow.none { it.s == s.trick[0].s }) {
            // Void on the first trick: no points unless there is nothing else.
            return follow.filter { points(it) == 0 }.ifEmpty { follow }
        }
        return follow
    }

    val rules = object : Rules<State, Move> {
        override val stateSerializer = State.serializer()
        override val moveSerializer = Move.serializer()

        override fun start(players: Int, rnd: Random): State = deal(1, List(4) { 0 }, null, rnd)

        override fun turn(s: State): Set<Int> = when {
            s.over -> emptySet()
            s.passing -> (0 until 4).filter { s.passed[it].isEmpty() }.toSet()
            else -> setOf(s.next)
        }

        override fun apply(s: State, seat: Int, m: Move, rnd: Random): State? {
            if (s.over || seat !in turn(s)) return null
            if (s.passing) {
                if (m.cards.size != 3 || m.cards.toSet().size != 3 || !s.hands[seat].containsAll(m.cards)) return null
                val passed = s.passed.toMutableList().also { it[seat] = m.cards }
                if (passed.any { it.isEmpty() }) return s.copy(passed = passed)
                val off = passOffset(s.hand)
                val hands = (0 until 4).map { p -> s.hands[p] - passed[p].toSet() + passed[(p - off + 4) % 4] }
                val got = (0 until 4).map { p -> passed[(p - off + 4) % 4] }
                return startPlay(s.copy(hands = hands, passed = List(4) { emptyList() }, got = got))
            }
            val c = m.cards.singleOrNull() ?: return null
            if (c !in legal(s, seat)) return null
            val hands = s.hands.toMutableList().also { it[seat] = it[seat] - c }
            val trick = s.trick + c
            val broken = s.broken || c.s == HEARTS
            if (trick.size < 4) return s.copy(hands = hands, trick = trick, broken = broken)
            val winner = (s.leader + Tricks.winningIndex(trick)) % 4
            val taken = s.taken.toMutableList().also { it[winner] += trick.sumOf(::points) }
            val after = s.copy(
                hands = hands, trick = emptyList(), leader = winner, broken = broken, tricks = s.tricks + 1, taken = taken,
                last = trick, lastLeader = s.leader, lastWinner = winner, got = List(4) { emptyList() },
            )
            if (hands.any { it.isNotEmpty() }) return after
            return endHand(after, rnd)
        }

        override fun winners(s: State): List<Int>? {
            if (!s.over) return null
            val best = s.totals.min()
            val top = s.totals.indices.filter { s.totals[it] == best }
            return if (top.size == 4) emptyList() else top
        }

        override fun view(s: State, seat: Int): State = s.copy(
            hands = s.hands.mapIndexed { i, h -> if (i == seat) h else h.maskedF() },
            passed = s.passed.mapIndexed { i, h -> if (i == seat) h else h.maskedF() },
            got = s.got.mapIndexed { i, h -> if (i == seat) h else emptyList() },
        )

        override fun ai(s: State, seat: Int, rnd: Random): Move? {
            if (seat !in turn(s)) return null
            return if (s.passing) Move(choosePass(s.hands[seat])) else Move(listOf(choosePlay(s, seat)))
        }

        override fun score(s: State, seat: Int): String =
            if (s.taken[seat] > 0) "${s.totals[seat]} (+${s.taken[seat]})" else s.totals[seat].toString()
    }

    /** Score the hand (shooting the moon), then deal again or finish. */
    fun endHand(s: State, rnd: Random): State {
        val moon = s.taken.indexOfFirst { it == 26 }
        val add = if (moon >= 0) List(4) { if (it == moon) 0 else 26 } else s.taken
        val totals = s.totals.mapIndexed { i, t -> t + add[i] }
        val done = totals.any { it >= TARGET } || s.hand >= MAX_HANDS
        val finished = s.copy(totals = totals, lastHand = add, moon = moon, taken = List(4) { 0 })
        return if (done) finished.copy(over = true) else deal(s.hand + 1, totals, finished, rnd)
    }

    /** Pass the dangerous cards: Q♠ and the high spades over it, then high hearts, then high cards. */
    fun choosePass(hand: List<FCard>): List<FCard> = hand.sortedByDescending { c ->
        when {
            c == QUEEN -> 100
            c.s == SPADES && c.high > 12 -> 90 + c.high
            c.s == HEARTS -> 20 + c.high * 2
            else -> c.high
        }
    }.take(3)

    /** The machine: duck under the winning card, dump the Q♠ and hearts when void, take clean tricks high when last. */
    fun choosePlay(s: State, seat: Int): FCard {
        val legal = legal(s, seat)
        if (legal.size == 1) return legal[0]
        if (s.trick.isEmpty()) {
            // Lead low, and not a spade that could pull the Q♠ onto me if I hold high spades.
            val safe = legal.filter { !(it.s == SPADES && it.high >= 12) }.ifEmpty { legal }
            return safe.minWith(compareBy({ points(it) }, { it.high }))
        }
        val led = s.trick[0].s
        val winning = s.trick[Tricks.winningIndex(s.trick)]
        if (legal.all { it.s != led }) {
            // Void: get rid of trouble.
            legal.firstOrNull { it == QUEEN }?.let { return it }
            legal.filter { it.s == SPADES && it.high > 12 }.maxByOrNull { it.high }?.let { return it }
            legal.filter { it.s == HEARTS }.maxByOrNull { it.high }?.let { return it }
            return legal.maxBy { it.high }
        }
        val under = legal.filter { it.high < winning.high }
        val onTable = s.trick.sumOf(::points)
        if (s.trick.size == 3 && onTable == 0) {
            // Last to play and nothing to take: win with the highest (not the Q♠ itself).
            return legal.filter { it != QUEEN }.maxByOrNull { it.high } ?: legal[0]
        }
        if (under.isNotEmpty()) {
            // The Q♠ goes under a higher spade.
            under.firstOrNull { it == QUEEN }?.let { return it }
            return under.maxBy { it.high }
        }
        // Must win: as cheaply as the trick goes, or the highest if I am last (it is mine anyway).
        val notQueen = legal.filter { it != QUEEN }.ifEmpty { legal }
        return if (s.trick.size == 3) notQueen.maxBy { it.high } else notQueen.minBy { it.high }
    }

    val def = GameDef(
        id = "corazones", emoji = "♥️", title = Res.string.game_corazones, subtitle = Res.string.game_corazones_sub,
        rules = rules, players = 4..4, hidden = true, help = Res.string.game_corazones_help,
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
            Text(
                stringResource(Res.string.game_corazones_hand, v.hand, MAX_HANDS, TARGET),
                style = MaterialTheme.typography.titleSmall, textAlign = TextAlign.Center,
            )
            if (v.lastHand.isNotEmpty() && v.tricks == 0 && v.trick.isEmpty()) {
                val text = if (v.moon >= 0 && v.moon == b.me) stringResource(Res.string.game_corazones_moon_you)
                else if (v.moon >= 0) stringResource(Res.string.game_corazones_moon, name(v.moon))
                else stringResource(Res.string.game_corazones_last_hand, (0 until 4).joinToString(" · ") { name(it) + " +" + v.lastHand[it] })
                Text(text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.primary, textAlign = TextAlign.Center)
            }
            TableArea {
                when {
                    v.passing -> {
                        val dir = when (passOffset(v.hand)) { 1 -> Res.string.game_corazones_pass_left; 3 -> Res.string.game_corazones_pass_right; else -> Res.string.game_corazones_pass_across }
                        val to = if (b.me in 0 until 4) name((b.me + passOffset(v.hand)) % 4) else ""
                        Text(stringResource(dir, to), style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSecondaryContainer, textAlign = TextAlign.Center)
                    }
                    v.trick.isNotEmpty() -> FrenchTrick(v.trick, v.leader, 4, -1, ::name)
                    v.last.isNotEmpty() -> {
                        Text(
                            if (v.lastWinner == b.me) stringResource(Res.string.game_corazones_last_you, v.last.sumOf(::points))
                            else stringResource(Res.string.game_corazones_last, name(v.lastWinner), v.last.sumOf(::points)),
                            style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSecondaryContainer,
                        )
                        FrenchTrick(v.last, v.lastLeader, 4, v.lastWinner, ::name)
                    }
                    else -> Text(stringResource(Res.string.game_corazones_lead), color = MaterialTheme.colorScheme.onSecondaryContainer, textAlign = TextAlign.Center)
                }
                if (!v.passing && v.broken) Text(stringResource(Res.string.game_corazones_broken), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSecondaryContainer)
            }
            if (b.me !in 0 until 4) return@Column
            val mine = v.got[b.me]
            if (mine.isNotEmpty()) {
                Text(stringResource(Res.string.game_corazones_got), style = MaterialTheme.typography.labelLarge)
                FrenchRow(mine, width = 44.dp)
            }
            val hand = FrenchDeck.sorted(v.hands[b.me])
            if (v.passing) {
                var chosen by remember(v.hand, v.passed[b.me].isEmpty()) { mutableStateOf(setOf<FCard>()) }
                val waiting = v.passed[b.me].isNotEmpty()
                if (waiting) {
                    Text(stringResource(Res.string.game_corazones_wait_pass), style = MaterialTheme.typography.titleSmall)
                    FrenchHand(hand, enabled = false, selected = v.passed[b.me].toSet()) {}
                } else {
                    Text(stringResource(Res.string.game_corazones_choose, chosen.size), style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
                    Button(onClick = { b.play(Move(chosen.toList())) }, enabled = b.myTurn && chosen.size == 3, modifier = Modifier.heightIn(min = 48.dp)) {
                        Text(stringResource(Res.string.game_corazones_pass_btn))
                    }
                    FrenchHand(hand, enabled = b.myTurn, selected = chosen) { c ->
                        chosen = if (c in chosen) chosen - c else if (chosen.size < 3) chosen + c else chosen
                    }
                }
            } else {
                val legal = legal(v, b.me).toSet()
                if (b.myTurn) Text(stringResource(Res.string.game_corazones_tap), style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
                FrenchHand(hand, enabled = b.myTurn, playable = { it in legal }) { c -> b.play(Move(listOf(c))) }
            }
        }
    }
}
