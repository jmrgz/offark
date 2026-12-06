package org.offark.app.games.picas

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
import org.offark.app.games.french.FrenchHand
import org.offark.app.games.french.FrenchTrick
import org.offark.app.games.french.SPADES
import org.offark.app.games.french.Tricks
import org.offark.app.games.french.maskedF
import org.offark.app.generated.resources.*

/**
 * Picas (spades), 4 players in two partnerships, partners opposite (seats 0+2 against 1+3). 13 cards each.
 * Everyone bids how many tricks they expect to take (0 = nil: take none). Spades are always trumps and cannot
 * be led until one has been played (unless that is all you have); follow suit if you can.
 * A pair that makes its bid scores 10 per trick bid plus 1 per extra trick (a "bag"); every 10 bags cost 100.
 * Falling short costs 10 per trick bid. Nil: +100 if made, -100 if not. Game to [TARGET] or [MAX_HANDS] hands.
 */
object Picas {
    const val TARGET = 300
    const val MAX_HANDS = 10
    const val NIL = 0

    @Serializable
    data class State(
        val hands: List<List<FCard>>,
        val dealer: Int = 3,
        /** Bid per seat, -1 = not yet. */
        val bids: List<Int> = List(4) { -1 },
        val trick: List<FCard> = emptyList(),
        val leader: Int = 0,
        val broken: Boolean = false,
        /** Tricks taken this hand per seat. */
        val won: List<Int> = List(4) { 0 },
        /** Per pair (0 = seats 0 and 2, 1 = seats 1 and 3). */
        val scores: List<Int> = listOf(0, 0),
        val bags: List<Int> = listOf(0, 0),
        val hand: Int = 1,
        val last: List<FCard> = emptyList(),
        val lastLeader: Int = -1,
        val lastWinner: Int = -1,
        /** What each pair scored in the hand just finished. */
        val lastHand: List<Int> = emptyList(),
        val over: Boolean = false,
    ) {
        val bidding: Boolean get() = bids.any { it < 0 }
        val next: Int get() = if (bidding) (dealer + 1 + bids.count { it >= 0 }) % 4 else (leader + trick.size) % 4
    }

    /** A bid (0–13) while bidding, else a card. */
    @Serializable
    data class Move(val bid: Int = -1, val card: FCard? = null)

    fun pair(seat: Int) = seat % 2
    fun partner(seat: Int) = (seat + 2) % 4

    private fun deal(hand: Int, dealer: Int, prev: State?, rnd: Random): State {
        val (hands, _) = FrenchDeck.deal(FrenchDeck.shuffled(rnd), 4, 13)
        return State(
            hands = hands, dealer = dealer, hand = hand, leader = (dealer + 1) % 4,
            scores = prev?.scores ?: listOf(0, 0), bags = prev?.bags ?: listOf(0, 0),
            last = prev?.last.orEmpty(), lastLeader = prev?.lastLeader ?: -1, lastWinner = prev?.lastWinner ?: -1,
            lastHand = prev?.lastHand.orEmpty(),
        )
    }

    fun legal(s: State, seat: Int): List<FCard> {
        val hand = s.hands[seat]
        if (s.trick.isEmpty()) return if (s.broken) hand else hand.filter { it.s != SPADES }.ifEmpty { hand }
        return Tricks.following(hand, s.trick)
    }

    /** Points for each pair from a finished hand, and the bags after it. */
    fun scoreHand(bids: List<Int>, won: List<Int>, bags: List<Int>): Pair<List<Int>, List<Int>> {
        val pts = MutableList(2) { 0 }
        val newBags = bags.toMutableList()
        for (t in 0..1) {
            val seats = listOf(t, t + 2)
            val contract = seats.filter { bids[it] > NIL }.sumOf { bids[it] }
            val made = seats.filter { bids[it] > NIL }.sumOf { won[it] }
            var extra = 0
            if (contract > 0) {
                if (made >= contract) { pts[t] += 10 * contract + (made - contract); extra += made - contract }
                else pts[t] -= 10 * contract
            }
            for (p in seats.filter { bids[it] == NIL }) {
                if (won[p] == 0) pts[t] += 100 else { pts[t] -= 100; extra += won[p] }
            }
            newBags[t] += extra
            while (newBags[t] >= 10) { pts[t] -= 100; newBags[t] -= 10 }
        }
        return pts to newBags
    }

    val rules = object : Rules<State, Move> {
        override val stateSerializer = State.serializer()
        override val moveSerializer = Move.serializer()

        override fun start(players: Int, rnd: Random): State = deal(1, 3, null, rnd)

        override fun turn(s: State): Set<Int> = if (s.over) emptySet() else setOf(s.next)

        override fun apply(s: State, seat: Int, m: Move, rnd: Random): State? {
            if (s.over || seat != s.next) return null
            if (s.bidding) {
                if (m.card != null || m.bid !in 0..13) return null
                return s.copy(bids = s.bids.toMutableList().also { it[seat] = m.bid })
            }
            val c = m.card ?: return null
            if (c !in legal(s, seat)) return null
            val hands = s.hands.toMutableList().also { it[seat] = it[seat] - c }
            val trick = s.trick + c
            val broken = s.broken || c.s == SPADES
            if (trick.size < 4) return s.copy(hands = hands, trick = trick, broken = broken)
            val winner = (s.leader + Tricks.winningIndex(trick, SPADES)) % 4
            val won = s.won.toMutableList().also { it[winner]++ }
            val after = s.copy(
                hands = hands, trick = emptyList(), leader = winner, broken = broken, won = won,
                last = trick, lastLeader = s.leader, lastWinner = winner,
            )
            if (hands.any { it.isNotEmpty() }) return after
            val (pts, bags) = scoreHand(after.bids, won, after.bags)
            val scores = after.scores.mapIndexed { i, x -> x + pts[i] }
            val done = scores.any { it >= TARGET } || after.hand >= MAX_HANDS
            val finished = after.copy(scores = scores, bags = bags, lastHand = pts)
            return if (done) finished.copy(over = true) else deal(after.hand + 1, (after.dealer + 1) % 4, finished, rnd)
        }

        override fun winners(s: State): List<Int>? {
            if (!s.over) return null
            if (s.scores[0] == s.scores[1]) return emptyList()
            val t = if (s.scores[0] > s.scores[1]) 0 else 1
            return listOf(t, t + 2)
        }

        override fun view(s: State, seat: Int): State = s.copy(hands = s.hands.mapIndexed { i, h -> if (i == seat) h else h.maskedF() })

        override fun ai(s: State, seat: Int, rnd: Random): Move? {
            if (s.over || seat != s.next) return null
            return if (s.bidding) Move(bid = estimate(s.hands[seat])) else Move(card = choosePlay(s, seat))
        }

        override fun score(s: State, seat: Int): String {
            val b = s.bids[seat]
            return s.scores[pair(seat)].toString() + if (b >= 0) " · ${s.won[seat]}/$b" else ""
        }
    }

    /** Tricks a hand should take: aces, guarded kings, high and long spades, short suits to trump in. */
    fun estimate(hand: List<FCard>): Int {
        var t = 0.0
        val spades = hand.filter { it.s == SPADES }
        for (suit in 1..3) {
            val cs = hand.filter { it.s == suit }
            if (cs.any { it.r == 1 }) t += 1.0
            if (cs.any { it.r == 13 } && cs.size >= 2) t += 0.8
            if (cs.any { it.r == 12 } && cs.size >= 3) t += 0.3
            if (cs.size <= 1 && spades.size >= 3) t += if (cs.isEmpty()) 1.0 else 0.5
        }
        t += spades.count { it.high >= 13 } + spades.count { it.r == 12 && spades.size >= 3 } * 0.8
        t += (spades.size - 4).coerceAtLeast(0)
        return t.toInt().coerceIn(1, 13)
    }

    /** The machine: make the pair's bid cheaply, then duck to avoid bags; cover a partner who bid nil. */
    fun choosePlay(s: State, seat: Int): FCard {
        val legal = legal(s, seat)
        if (legal.size == 1) return legal[0]
        val cost = compareBy<FCard>({ if (it.s == SPADES) 1 else 0 }, { it.high })
        val lowest = { cs: List<FCard> -> cs.minWith(cost) }
        val p = partner(seat)
        if (s.bids[seat] == NIL) {
            // Nil: stay under the winning card, else throw the highest.
            if (s.trick.isEmpty()) return lowest(legal)
            val under = legal.filter { Tricks.winningIndex(s.trick + it, SPADES) != s.trick.size }
            return under.maxWithOrNull(cost) ?: lowest(legal)
        }
        val contract = listOf(seat, p).filter { s.bids[it] > NIL }.sumOf { s.bids[it] }
        val made = listOf(seat, p).filter { s.bids[it] > NIL }.sumOf { s.won[it] }
        val need = made < contract
        if (s.trick.isEmpty()) {
            if (need) {
                legal.filter { it.s != SPADES && it.r == 1 }.firstOrNull()?.let { return it }
                legal.filter { it.s == SPADES && it.high >= 13 }.maxByOrNull { it.high }?.let { return it }
            }
            return lowest(legal)
        }
        val win = s.trick.size
        val bestSeat = (s.leader + Tricks.winningIndex(s.trick, SPADES)) % 4
        val partnerWins = bestSeat == p
        val winning = legal.filter { Tricks.winningIndex(s.trick + it, SPADES) == win }
        val coverNil = s.bids[p] == NIL && partnerWins
        if ((need && !partnerWins || coverNil) && winning.isNotEmpty()) return winning.minWith(cost)
        val losing = legal - winning.toSet()
        return if (losing.isNotEmpty()) losing.maxWith(cost).takeIf { !need } ?: lowest(losing) else lowest(legal)
    }

    val def = GameDef(
        id = "picas", emoji = "♠️", title = Res.string.game_picas, subtitle = Res.string.game_picas_sub,
        rules = rules, players = 4..4, hidden = true, help = Res.string.game_picas_help,
    ) { b -> BoardUi(b) }

    @OptIn(ExperimentalLayoutApi::class)
    @Composable
    private fun BoardUi(b: Board<State, Move>) {
        val v = b.view
        val you = stringResource(Res.string.games_you)
        fun name(seat: Int) = if (seat == b.me) you else b.seats.getOrNull(seat)?.name ?: "?"
        val nil = stringResource(Res.string.game_picas_nil)
        fun bidText(x: Int) = if (x == NIL) nil else x.toString()
        Column(
            Modifier.fillMaxWidth().widthIn(max = 520.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(stringResource(Res.string.game_picas_hand, v.hand, MAX_HANDS, TARGET), style = MaterialTheme.typography.titleSmall, textAlign = TextAlign.Center)
            if (b.me in 0 until 4) Text(
                stringResource(Res.string.game_picas_partner, name(partner(b.me))),
                style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            // Pairs: names and points, bags, then each player's bid and tricks taken this hand.
            for (t in 0..1) {
                val seats = listOf(t, t + 2)
                val ours = b.me >= 0 && pair(b.me) == t
                M3Card(
                    colors = CardDefaults.cardColors(
                        containerColor = if (ours) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainer,
                    ),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    val on = if (ours) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface
                    Column(Modifier.padding(horizontal = 12.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        if (ours) Text(stringResource(Res.string.game_picas_team_yours), style = MaterialTheme.typography.labelMedium, color = on)
                        Text(
                            stringResource(Res.string.game_picas_team, name(seats[0]), name(seats[1]), v.scores[t]),
                            style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, color = on,
                        )
                        for (s in seats) Text(
                            if (v.bids[s] >= 0) stringResource(Res.string.game_picas_seat, name(s), bidText(v.bids[s]), v.won[s])
                            else stringResource(Res.string.game_picas_seat_nobid, name(s)),
                            style = MaterialTheme.typography.bodyMedium, color = on,
                        )
                        Text(stringResource(Res.string.game_picas_bags, v.bags[t]), style = MaterialTheme.typography.bodySmall, color = on)
                        if (v.lastHand.isNotEmpty() && v.bidding) {
                            val d = v.lastHand[t]
                            Text(stringResource(Res.string.game_picas_team_last, if (d > 0) "+$d" else "$d"), style = MaterialTheme.typography.bodySmall, color = on)
                        }
                    }
                }
            }
            TableArea {
                when {
                    v.bidding -> Text(stringResource(Res.string.game_picas_bidding), color = MaterialTheme.colorScheme.onSecondaryContainer, textAlign = TextAlign.Center)
                    v.trick.isNotEmpty() -> FrenchTrick(v.trick, v.leader, 4, -1, ::name)
                    v.last.isNotEmpty() -> {
                        Text(if (v.lastWinner == b.me) stringResource(Res.string.game_picas_last_you) else stringResource(Res.string.game_picas_last, name(v.lastWinner)), style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSecondaryContainer)
                        FrenchTrick(v.last, v.lastLeader, 4, v.lastWinner, ::name)
                    }
                    else -> Text(stringResource(Res.string.game_picas_lead), color = MaterialTheme.colorScheme.onSecondaryContainer, textAlign = TextAlign.Center)
                }
                if (!v.bidding && v.broken) Text(stringResource(Res.string.game_picas_broken), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSecondaryContainer)
            }
            if (b.me !in 0 until 4) return@Column
            val hand = FrenchDeck.sorted(v.hands[b.me])
            if (v.bidding) {
                if (b.myTurn) {
                    Text(stringResource(Res.string.game_picas_bid_q), style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        for (x in 0..13) FilledTonalButton(onClick = { b.play(Move(bid = x)) }, modifier = Modifier.heightIn(min = 48.dp).widthIn(min = 48.dp)) {
                            Text(bidText(x))
                        }
                    }
                }
                FrenchHand(hand, enabled = false) {}
            } else {
                val legal = legal(v, b.me).toSet()
                if (b.myTurn) Text(stringResource(Res.string.game_picas_tap), style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
                FrenchHand(hand, enabled = b.myTurn, playable = { it in legal }) { c -> b.play(Move(card = c)) }
            }
        }
    }
}
