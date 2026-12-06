package org.offark.app.games.sieteymedia

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card as M3Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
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
import org.offark.app.games.cards.TableArea
import org.offark.app.games.cards.masked
import org.offark.app.generated.resources.*

/**
 * Siete y media, 2–6 players. The bank goes round: every seat is the bank in turn, the same number of times
 * (6 hands, or 2 per player if more). Each hand everyone gets one card face down; each player in turn bets
 * 1–3 chips, asks for cards (face up) and stands, or goes over 7½ and loses the bet. Then the bank plays its
 * own hand: if it goes over it pays everyone still in; else it pays whoever beats it and wins ties.
 * A 7½ with two cards is paid double. Figures are worth ½. Everyone starts with 20 chips; most chips wins.
 */
object SieteYMedia {
    const val START_CHIPS = 20
    const val TOP = 15 // 7½, counted in halves

    @Serializable
    enum class Act { BET, HIT, STAND }

    @Serializable
    data class Move(val act: Act, val bet: Int = 0)

    /** A finished hand, all cards face up, and the chips each seat won or lost. */
    @Serializable
    data class Result(val bank: Int, val cards: List<List<Card>>, val delta: List<Int>)

    @Serializable
    data class State(
        /** Cards per seat; the first is face down (masked for the others until that player goes over). */
        val cards: List<List<Card>>,
        val bets: List<Int>,
        val done: List<Boolean>,
        val bust: List<Boolean>,
        val deck: List<Card>,
        val bank: Int,
        val next: Int,
        val hand: Int = 1,
        val hands: Int,
        val chips: List<Int>,
        val last: Result? = null,
        val finished: Boolean = false,
    ) {
        val n: Int get() = cards.size
    }

    /** Value in halves: 1–7 their number, figures ½. */
    fun halves(c: Card): Int = if (c.figure) 1 else c.r * 2
    fun total(cs: List<Card>): Int = cs.sumOf(::halves)

    /** «5½», «7», «½». */
    fun fmt(h: Int): String = when {
        h == 1 -> "½"
        h % 2 == 1 -> "${h / 2}½"
        else -> "${h / 2}"
    }

    private fun newHand(n: Int, bank: Int, hand: Int, hands: Int, chips: List<Int>, last: Result?, rnd: Random): State {
        val deck = Deck.shuffled(rnd)
        return State(
            cards = (0 until n).map { listOf(deck[it]) }, bets = List(n) { 0 }, done = List(n) { false }, bust = List(n) { false },
            deck = deck.drop(n), bank = bank, next = (bank + 1) % n, hand = hand, hands = hands, chips = chips, last = last,
        )
    }

    /** Pay the hand and deal the next one (or finish). */
    private fun settle(s: State, rnd: Random): State {
        val delta = MutableList(s.n) { 0 }
        val bankTotal = total(s.cards[s.bank])
        for (p in 0 until s.n) {
            if (p == s.bank) continue
            val b = s.bets[p]
            val t = total(s.cards[p])
            val win = when {
                s.bust[p] -> -b
                s.bust[s.bank] || t > bankTotal -> if (t == TOP && s.cards[p].size == 2) 2 * b else b
                else -> -b
            }
            delta[p] = win
            delta[s.bank] -= win
        }
        val chips = s.chips.mapIndexed { i, c -> c + delta[i] }
        val result = Result(s.bank, s.cards, delta)
        if (s.hand >= s.hands) return s.copy(chips = chips, last = result, finished = true, deck = emptyList())
        return newHand(s.n, (s.bank + 1) % s.n, s.hand + 1, s.hands, chips, result, rnd)
    }

    /** After [seat] stands or goes over: the next player, then the bank, then the payout. */
    private fun advance(s: State, seat: Int, rnd: Random): State {
        if (seat == s.bank) return settle(s, rnd)
        val nxt = (seat + 1) % s.n
        if (nxt != s.bank) return s.copy(next = nxt)
        // Everybody went over: the bank needs not play.
        if ((0 until s.n).all { it == s.bank || s.bust[it] }) return settle(s, rnd)
        return s.copy(next = s.bank)
    }

    fun needsBet(s: State, seat: Int) = seat != s.bank && s.bets[seat] == 0

    val rules = object : Rules<State, Move> {
        override val stateSerializer = State.serializer()
        override val moveSerializer = Move.serializer()

        override fun start(players: Int, rnd: Random): State {
            val n = players.coerceIn(2, 6)
            return newHand(n, 0, 1, maxOf(6, 2 * n).let { it - it % n }, List(n) { START_CHIPS }, null, rnd)
        }

        override fun turn(s: State) = if (s.finished) emptySet() else setOf(s.next)

        override fun apply(s: State, seat: Int, m: Move, rnd: Random): State? {
            if (s.finished || seat != s.next) return null
            if (needsBet(s, seat)) {
                if (m.act != Act.BET || m.bet !in 1..3) return null
                return s.copy(bets = s.bets.toMutableList().also { it[seat] = m.bet })
            }
            return when (m.act) {
                Act.BET -> null
                Act.STAND -> advance(s.copy(done = s.done.toMutableList().also { it[seat] = true }), seat, rnd)
                Act.HIT -> {
                    if (s.deck.isEmpty() || total(s.cards[seat]) >= TOP) return null
                    val cards = s.cards.toMutableList().also { it[seat] = it[seat] + s.deck.first() }
                    val t = total(cards[seat])
                    val next = s.copy(cards = cards, deck = s.deck.drop(1))
                    when {
                        t > TOP -> advance(next.copy(bust = s.bust.toMutableList().also { it[seat] = true }, done = s.done.toMutableList().also { it[seat] = true }), seat, rnd)
                        t == TOP || next.deck.isEmpty() -> advance(next.copy(done = s.done.toMutableList().also { it[seat] = true }), seat, rnd)
                        else -> next
                    }
                }
            }
        }

        override fun winners(s: State): List<Int>? {
            if (!s.finished) return null
            val best = s.chips.max()
            val top = s.chips.indices.filter { s.chips[it] == best }
            return if (top.size == s.n) emptyList() else top
        }

        override fun view(s: State, seat: Int): State = s.copy(
            cards = s.cards.mapIndexed { i, cs -> if (i == seat || s.bust[i]) cs else cs.take(1).masked() + cs.drop(1) },
            deck = s.deck.masked(),
        )

        override fun ai(s: State, seat: Int, rnd: Random): Move? {
            if (s.finished || seat != s.next) return null
            val mine = s.cards[seat]
            if (needsBet(s, seat)) {
                val c = mine.first()
                return Move(Act.BET, bet = when { c.r == 7 -> 3; c.figure || c.r == 6 -> 2; else -> 1 })
            }
            val t = total(mine)
            val hit = if (seat == s.bank) {
                // The bank sees the face-up cards of those still in (each hidden card is at least ½).
                val best = (0 until s.n).filter { it != seat && !s.bust[it] }.maxOfOrNull { 1 + total(s.cards[it].drop(1)) } ?: 0
                t < 11 || t < best
            } else t < 10 || (t == 10 && rnd.nextInt(3) == 0)
            return Move(if (hit && s.deck.isNotEmpty() && t < TOP) Act.HIT else Act.STAND)
        }

        override fun score(s: State, seat: Int): String = s.chips[seat].toString()
    }

    val def = GameDef(
        id = "siete-y-media", emoji = "🎴", title = Res.string.game_siete, subtitle = Res.string.game_siete_sub,
        rules = rules, players = 2..6, hidden = true, help = Res.string.game_siete_help,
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
            if (!v.finished) {
                Text(stringResource(Res.string.game_siete_hand, v.hand, v.hands), style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
                Text(
                    if (v.bank == b.me) stringResource(Res.string.game_siete_bank_you) else stringResource(Res.string.game_siete_bank_is, name(v.bank)),
                    style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center,
                )
                TableArea {
                    // Players in the order they play, the bank last.
                    for (k in 1..v.n) {
                        val p = (v.bank + k) % v.n
                        SeatRow(v, p, name(p), mine = p == b.me, active = p == v.next)
                    }
                }
                if (b.myTurn && b.me in 0 until v.n) Controls(v, b)
            }
            v.last?.let { LastHand(it, b.me, ::name) }
        }
    }

    /** «Bank» as a small badge next to a name. */
    @Composable
    private fun BankBadge() {
        Text(
            stringResource(Res.string.game_siete_bank), style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onTertiaryContainer,
            modifier = Modifier.clip(RoundedCornerShape(50)).background(MaterialTheme.colorScheme.tertiaryContainer).padding(horizontal = 8.dp, vertical = 2.dp),
        )
    }

    /**
     * One seat on the table: name (and the bank badge), then in words its bet, the points that can be seen and
     * whether it is playing, has stood or went over. The player's own lines say «you».
     */
    @OptIn(ExperimentalLayoutApi::class)
    @Composable
    private fun SeatRow(v: State, p: Int, name: String, mine: Boolean, active: Boolean) {
        val cs = v.cards[p]
        val known = cs.none { it.hidden }
        val shown = cs.filter { !it.hidden }
        val points = when {
            cs.isEmpty() -> null
            known -> stringResource(Res.string.game_siete_points, fmt(total(cs)))
            shown.isEmpty() -> stringResource(Res.string.game_siete_hidden_only)
            else -> stringResource(Res.string.game_siete_points_hidden, fmt(total(shown)))
        }
        val bet = when {
            p == v.bank -> stringResource(Res.string.game_siete_bank_role)
            v.bets[p] > 0 -> stringResource(Res.string.game_siete_bet_is, v.bets[p])
            else -> stringResource(Res.string.game_siete_no_bet)
        }
        val status = when {
            v.bust[p] -> stringResource(if (mine) Res.string.game_siete_bust_you else Res.string.game_siete_bust)
            v.done[p] -> stringResource(if (mine) Res.string.game_siete_stood_you else Res.string.game_siete_stood)
            active -> stringResource(if (mine) Res.string.game_siete_playing_you else Res.string.game_siete_playing)
            else -> stringResource(Res.string.game_siete_waiting)
        }
        val color = if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSecondaryContainer
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(name, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, color = color)
                if (p == v.bank) BankBadge()
                Text(status, style = MaterialTheme.typography.bodyMedium, fontWeight = if (active) FontWeight.Bold else FontWeight.Normal, color = color)
            }
            Text(
                listOfNotNull(bet, points).joinToString(" · "),
                style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSecondaryContainer,
            )
            FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                for (c in cs) CardFace(c, width = 56.dp, dim = v.bust[p])
            }
        }
    }

    @Composable
    private fun Controls(v: State, b: Board<State, Move>) {
        val me = b.me
        if (needsBet(v, me)) {
            Text(stringResource(Res.string.game_siete_bet_q), style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                for (n in 1..3) FilledTonalButton(onClick = { b.play(Move(Act.BET, n)) }, modifier = Modifier.heightIn(min = 48.dp)) {
                    Text(stringResource(Res.string.game_siete_bet_n, n))
                }
            }
            return
        }
        Text(stringResource(Res.string.game_siete_you_have, fmt(total(v.cards[me]))), style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilledTonalButton(onClick = { b.play(Move(Act.HIT)) }, enabled = v.deck.isNotEmpty(), modifier = Modifier.heightIn(min = 48.dp)) {
                Text(stringResource(Res.string.game_siete_hit))
            }
            OutlinedButton(onClick = { b.play(Move(Act.STAND)) }, modifier = Modifier.heightIn(min = 48.dp)) {
                Text(stringResource(Res.string.game_siete_stand))
            }
        }
    }

    @OptIn(ExperimentalLayoutApi::class)
    @Composable
    private fun LastHand(r: Result, me: Int, name: (Int) -> String) {
        M3Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer), modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(stringResource(Res.string.game_siete_last), style = MaterialTheme.typography.titleSmall)
                for (k in 1..r.cards.size) {
                    val p = (r.bank + k) % r.cards.size
                    val t = total(r.cards[p])
                    val d = r.delta[p]
                    val bust = t > TOP
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(name(p), style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Bold)
                        if (p == r.bank) BankBadge()
                    }
                    Text(
                        listOf(
                            if (bust) stringResource(if (p == me) Res.string.game_siete_bust_you else Res.string.game_siete_bust)
                            else stringResource(Res.string.game_siete_points, fmt(t)),
                            stringResource(Res.string.game_siete_delta, if (d > 0) "+$d" else "$d"),
                        ).joinToString(" · "),
                        style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Bold,
                        color = if (d > 0) MaterialTheme.colorScheme.primary else if (d < 0) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface,
                    )
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        for (c in r.cards[p]) CardFace(c, width = 56.dp)
                    }
                }
            }
        }
    }
}
