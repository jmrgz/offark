package org.offark.app.games.veintiuno

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.Card as M3Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import kotlin.random.Random
import kotlinx.serialization.Serializable
import org.jetbrains.compose.resources.stringResource
import org.offark.app.games.Board
import org.offark.app.games.GameDef
import org.offark.app.games.Rules
import org.offark.app.games.cards.TableArea
import org.offark.app.games.french.FCard
import org.offark.app.games.french.FrenchDeck
import org.offark.app.games.french.FrenchRow
import org.offark.app.games.french.maskedF
import org.offark.app.generated.resources.*

/**
 * Veintiuno (twenty-one), 1–5 players against the dealer, which the phone plays by fixed rules. Chips only,
 * no money: everyone starts with [START_CHIPS] and the game lasts [ROUNDS] rounds. Each round: bet 10, 20 or 30,
 * get two cards face up; the dealer gets one up and one down. Ask for cards to get close to 21 without going
 * over; double (twice the bet, exactly one more card) on your first two cards. Aces are 1 or 11, figures 10.
 * Then the dealer shows its card and draws up to 17 or more. Beat the dealer to win your bet; 21 with the first
 * two cards (twenty-one) pays 3 to 2; a tie gets the bet back. No splitting. Most chips at the end wins.
 */
object Veintiuno {
    const val START_CHIPS = 100
    const val ROUNDS = 8
    val BETS = listOf(10, 20, 30)

    @Serializable
    enum class Act { BET, HIT, STAND, DOUBLE }

    @Serializable
    data class Move(val act: Act, val bet: Int = 0)

    /** A round played out, every card face up, and what each seat won or lost. */
    @Serializable
    data class Result(val dealer: List<FCard>, val cards: List<List<FCard>>, val delta: List<Int>)

    @Serializable
    data class State(
        val chips: List<Int>,
        /** Bet per seat this round (0 = not yet, or sitting out). */
        val bets: List<Int>,
        val cards: List<List<FCard>>,
        /** The dealer's cards; the second is face down while the players play. */
        val dealer: List<FCard> = emptyList(),
        val stock: List<FCard>,
        val done: List<Boolean>,
        /** Out of chips: sits out the rest of the game. */
        val out: List<Boolean>,
        val next: Int,
        val dealt: Boolean = false,
        val round: Int = 1,
        val last: Result? = null,
        val finished: Boolean = false,
    ) {
        val n: Int get() = chips.size
    }

    /** Best total: aces count 11 while that does not go over 21. */
    fun total(cs: List<FCard>): Int {
        var t = cs.sumOf { if (it.r == 1) 1 else minOf(it.r, 10) }
        if (cs.any { it.r == 1 } && t + 10 <= 21) t += 10
        return t
    }

    fun natural(cs: List<FCard>) = cs.size == 2 && total(cs) == 21

    fun canDouble(s: State, seat: Int) = s.cards[seat].size == 2 && s.chips[seat] >= 2 * s.bets[seat] && s.stock.isNotEmpty()

    private fun newRound(chips: List<Int>, round: Int, last: Result?, rnd: Random): State {
        val n = chips.size
        val out = chips.map { it < BETS[0] }
        val s = State(
            chips = chips, bets = List(n) { 0 }, cards = List(n) { emptyList() }, stock = FrenchDeck.shuffled(rnd),
            done = List(n) { false }, out = out, next = out.indexOfFirst { !it }, round = round, last = last,
        )
        return if (s.next < 0) s.copy(next = 0, finished = true) else s
    }

    /** Everyone has bet: two cards each and two for the dealer. */
    private fun deal(s: State, rnd: Random): State {
        var stock = s.stock
        fun draw(): FCard = stock.first().also { stock = stock.drop(1) }
        val cards = s.cards.map { emptyList<FCard>() }.toMutableList()
        var dealer = emptyList<FCard>()
        repeat(2) {
            for (p in 0 until s.n) if (!s.out[p]) cards[p] = cards[p] + draw()
            dealer = dealer + draw()
        }
        // Twenty-one in two cards stands at once; a dealer's twenty-one ends the round straight away.
        val done = (0 until s.n).map { s.out[it] || natural(cards[it]) }
        val dealtState = s.copy(cards = cards, dealer = dealer, stock = stock, done = done, dealt = true)
        if (natural(dealer)) return settle(dealtState, rnd)
        return advance(dealtState, -1, rnd)
    }

    /** The next player still to play, or the dealer and the payout. */
    private fun advance(s: State, from: Int, rnd: Random): State {
        val nxt = (from + 1 until s.n).firstOrNull { !s.done[it] }
        return if (nxt != null) s.copy(next = nxt) else settle(s, rnd)
    }

    /** The dealer plays (draws to 17, unless everyone went over) and the bets are paid. */
    private fun settle(s: State, rnd: Random): State {
        var dealer = s.dealer
        var stock = s.stock
        val playing = (0 until s.n).filter { !s.out[it] }
        val anyStanding = playing.any { total(s.cards[it]) <= 21 }
        if (anyStanding && !natural(dealer)) while (total(dealer) < 17 && stock.isNotEmpty()) { dealer = dealer + stock.first(); stock = stock.drop(1) }
        val d = total(dealer)
        val delta = (0 until s.n).map { p ->
            if (s.out[p]) return@map 0
            val b = s.bets[p]
            val t = total(s.cards[p])
            when {
                t > 21 -> -b
                natural(s.cards[p]) && !natural(dealer) -> b * 3 / 2
                natural(dealer) && !natural(s.cards[p]) -> -b
                natural(dealer) -> 0
                d > 21 || t > d -> b
                t == d -> 0
                else -> -b
            }
        }
        val chips = s.chips.mapIndexed { i, c -> c + delta[i] }
        val result = Result(dealer, s.cards, delta)
        if (s.round >= ROUNDS) return s.copy(chips = chips, dealer = dealer, stock = emptyList(), last = result, finished = true)
        return newRound(chips, s.round + 1, result, rnd)
    }

    val rules = object : Rules<State, Move> {
        override val stateSerializer = State.serializer()
        override val moveSerializer = Move.serializer()

        override fun start(players: Int, rnd: Random): State = newRound(List(players.coerceIn(1, 5)) { START_CHIPS }, 1, null, rnd)

        override fun turn(s: State): Set<Int> = if (s.finished) emptySet() else setOf(s.next)

        override fun apply(s: State, seat: Int, m: Move, rnd: Random): State? {
            if (s.finished || seat != s.next || s.out[seat]) return null
            if (!s.dealt) {
                if (m.act != Act.BET || m.bet !in BETS || m.bet > s.chips[seat]) return null
                val bets = s.bets.toMutableList().also { it[seat] = m.bet }
                val nxt = (seat + 1 until s.n).firstOrNull { !s.out[it] }
                val after = s.copy(bets = bets)
                return if (nxt != null) after.copy(next = nxt) else deal(after, rnd)
            }
            if (s.done[seat]) return null
            val done = s.done.toMutableList()
            return when (m.act) {
                Act.BET -> null
                Act.STAND -> { done[seat] = true; advance(s.copy(done = done), seat, rnd) }
                Act.HIT, Act.DOUBLE -> {
                    if (s.stock.isEmpty()) return null
                    if (m.act == Act.DOUBLE && !canDouble(s, seat)) return null
                    val cards = s.cards.toMutableList().also { it[seat] = it[seat] + s.stock.first() }
                    val bets = if (m.act == Act.DOUBLE) s.bets.toMutableList().also { it[seat] *= 2 } else s.bets
                    val after = s.copy(cards = cards, bets = bets, stock = s.stock.drop(1))
                    if (m.act == Act.DOUBLE || total(cards[seat]) >= 21 || after.stock.isEmpty()) {
                        done[seat] = true
                        advance(after.copy(done = done), seat, rnd)
                    } else after
                }
            }
        }

        override fun winners(s: State): List<Int>? {
            if (!s.finished) return null
            // Alone against the dealer: win by ending with more chips than you started with.
            if (s.n == 1) return if (s.chips[0] > START_CHIPS) listOf(0) else emptyList()
            val best = s.chips.max()
            val top = s.chips.indices.filter { s.chips[it] == best }
            return if (top.size == s.n) emptyList() else top
        }

        /** Players' cards are face up for all; only the dealer's second card (and the stock) stay hidden. */
        override fun view(s: State, seat: Int): State = s.copy(
            dealer = if (s.dealt && !s.finished) s.dealer.take(1) + s.dealer.drop(1).maskedF() else s.dealer,
            stock = s.stock.maskedF(),
        )

        override fun ai(s: State, seat: Int, rnd: Random): Move? {
            if (s.finished || seat != s.next || s.out[seat]) return null
            if (!s.dealt) return Move(Act.BET, if (s.chips[seat] >= 150) 20 else 10)
            val t = total(s.cards[seat])
            val up = s.dealer.first().let { if (it.r == 1) 11 else minOf(it.r, 10) }
            val soft = s.cards[seat].any { it.r == 1 } && t <= 21 && t - 10 == s.cards[seat].sumOf { if (it.r == 1) 1 else minOf(it.r, 10) }
            if ((t == 10 || t == 11) && up < 10 && canDouble(s, seat)) return Move(Act.DOUBLE)
            val hit = when {
                soft -> t <= 17
                t <= 11 -> true
                t <= 16 -> up >= 7
                else -> false
            }
            return Move(if (hit && s.stock.isNotEmpty()) Act.HIT else Act.STAND)
        }

        override fun score(s: State, seat: Int): String = s.chips[seat].toString()
    }

    val def = GameDef(
        id = "veintiuno", emoji = "🪙", title = Res.string.game_veintiuno, subtitle = Res.string.game_veintiuno_sub,
        // Nothing secret between players (the dealer's hidden card is hidden from everyone): no screen cover.
        rules = rules, players = 1..5, hidden = false, help = Res.string.game_veintiuno_help,
    ) { b -> BoardUi(b) }

    @Composable
    private fun BoardUi(b: Board<State, Move>) {
        val v = b.view
        val you = stringResource(Res.string.games_you)
        fun name(seat: Int) = if (seat == b.me) you else b.seats.getOrNull(seat)?.name ?: "?"
        val dealerName = stringResource(Res.string.game_veintiuno_dealer)
        Column(
            Modifier.fillMaxWidth().widthIn(max = 520.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            if (!v.finished) {
                Text(stringResource(Res.string.game_veintiuno_round, v.round, ROUNDS), style = MaterialTheme.typography.titleMedium)
                TableArea {
                    if (v.dealt) {
                        val shown = v.dealer.filter { !it.hidden }
                        HandBlock(
                            dealerName + " · " + if (shown.size == v.dealer.size) stringResource(Res.string.game_veintiuno_points, total(shown))
                            else stringResource(Res.string.game_veintiuno_dealer_hidden, total(shown)),
                            v.dealer, active = false,
                        )
                    }
                    for (p in 0 until v.n) {
                        if (v.out[p]) { Text(stringResource(Res.string.game_veintiuno_out, name(p)), color = MaterialTheme.colorScheme.onSecondaryContainer); continue }
                        val label = buildString {
                            append(name(p))
                            if (v.bets[p] > 0) append(" · ").append(stringResource(Res.string.game_veintiuno_bet_is, v.bets[p]))
                            if (v.cards[p].isNotEmpty()) append(" · ").append(stringResource(Res.string.game_veintiuno_points, total(v.cards[p])))
                            if (total(v.cards[p]) > 21) append(" · ").append(stringResource(if (p == b.me) Res.string.game_veintiuno_bust_you else Res.string.game_veintiuno_bust))
                            else if (natural(v.cards[p])) append(" · ").append(stringResource(Res.string.game_veintiuno_natural))
                        }
                        HandBlock(label, v.cards[p], active = p == v.next)
                    }
                }
                if (b.myTurn && b.me in 0 until v.n) Controls(v, b)
            }
            v.last?.let { LastRound(it, dealerName, ::name) }
        }
    }

    @Composable
    private fun HandBlock(label: String, cards: List<FCard>, active: Boolean) {
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
                label, style = MaterialTheme.typography.titleSmall, fontWeight = if (active) FontWeight.Bold else FontWeight.Normal,
                color = if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSecondaryContainer,
            )
            if (cards.isNotEmpty()) FrenchRow(cards, width = 48.dp)
        }
    }

    @OptIn(ExperimentalLayoutApi::class)
    @Composable
    private fun Controls(v: State, b: Board<State, Move>) {
        val me = b.me
        if (!v.dealt) {
            Text(stringResource(Res.string.game_veintiuno_bet_q), style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                for (x in BETS) FilledTonalButton(onClick = { b.play(Move(Act.BET, x)) }, enabled = x <= v.chips[me], modifier = Modifier.heightIn(min = 48.dp)) {
                    Text(stringResource(Res.string.game_veintiuno_bet_n, x))
                }
            }
            return
        }
        Text(stringResource(Res.string.game_veintiuno_you_have, total(v.cards[me])), style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            FilledTonalButton(onClick = { b.play(Move(Act.HIT)) }, enabled = v.stock.isNotEmpty(), modifier = Modifier.heightIn(min = 48.dp)) {
                Text(stringResource(Res.string.game_veintiuno_hit))
            }
            OutlinedButton(onClick = { b.play(Move(Act.STAND)) }, modifier = Modifier.heightIn(min = 48.dp)) {
                Text(stringResource(Res.string.game_veintiuno_stand))
            }
            if (canDouble(v, me)) OutlinedButton(onClick = { b.play(Move(Act.DOUBLE)) }, modifier = Modifier.heightIn(min = 48.dp)) {
                Text(stringResource(Res.string.game_veintiuno_double))
            }
        }
    }

    @Composable
    private fun LastRound(r: Result, dealerName: String, name: (Int) -> String) {
        M3Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer), modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(stringResource(Res.string.game_veintiuno_last), style = MaterialTheme.typography.titleSmall)
                Text(dealerName + " · " + stringResource(Res.string.game_veintiuno_points, total(r.dealer)) + if (total(r.dealer) > 21) " · " + stringResource(Res.string.game_veintiuno_bust) else "", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Bold)
                FrenchRow(r.dealer, width = 44.dp)
                for (p in r.cards.indices) {
                    if (r.cards[p].isEmpty()) continue
                    val d = r.delta[p]
                    Text(
                        name(p) + " · " + stringResource(Res.string.game_veintiuno_points, total(r.cards[p])) + " · " +
                            stringResource(Res.string.game_veintiuno_delta, if (d > 0) "+$d" else "$d"),
                        style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Bold, textAlign = TextAlign.Start,
                        color = if (d > 0) MaterialTheme.colorScheme.primary else if (d < 0) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface,
                    )
                    FrenchRow(r.cards[p], width = 44.dp)
                }
            }
        }
    }
}
