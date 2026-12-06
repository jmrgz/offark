package org.offark.app.games.escoba

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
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
import org.offark.app.games.cards.Card
import org.offark.app.games.cards.CardFace
import org.offark.app.games.cards.Deck
import org.offark.app.games.cards.HandRow
import org.offark.app.games.cards.OROS
import org.offark.app.games.cards.Pile
import org.offark.app.games.cards.TableArea
import org.offark.app.games.cards.cardName
import org.offark.app.games.cards.masked
import org.offark.app.generated.resources.*

/**
 * Escoba (del 15), 2–4 players, each on their own. Play a card and take table cards that add up to 15 with
 * it (sota 8, caballo 9, rey 10); taking is compulsory when the card you play can take. Clearing the table is
 * an escoba. Rounds of 40 cards: 4 on the table, 3 to each player, dealt again when hands are empty; the
 * cards left at the end go to whoever took last. Points per round: each escoba, most cards, most oros, the
 * siete de oros and most sietes (ties score nobody). First to 21 with a clear lead wins.
 */
object Escoba {
    const val TARGET = 21
    private const val MAX_ROUNDS = 30

    @Serializable
    data class Play(val seat: Int, val card: Card, val take: List<Card> = emptyList(), val escoba: Boolean = false)

    @Serializable
    data class RoundScore(val escobas: Int = 0, val cards: Int = 0, val oros: Int = 0, val sieteOros: Boolean = false, val sietes: Int = 0, val points: Int = 0)

    @Serializable
    data class State(
        val hands: List<List<Card>>,
        val deck: List<Card>,
        val table: List<Card>,
        /** Cards taken this round per seat (face down: masked in views). */
        val taken: List<List<Card>>,
        val escobas: List<Int>,
        val next: Int,
        val dealer: Int = 0,
        val lastTaker: Int = -1,
        val scores: List<Int>,
        val round: Int = 1,
        val last: Play? = null,
        /** How the previous round scored, per seat. */
        val prev: List<RoundScore> = emptyList(),
        val finished: Boolean = false,
    ) {
        val n: Int get() = hands.size
    }

    /** A card played; [take] the table cards taken with it (empty = left on the table). */
    @Serializable
    data class Move(val card: Card, val take: List<Card> = emptyList())

    fun value(c: Card): Int = if (c.r <= 7) c.r else c.r - 2

    /** Every set of table cards that adds up to 15 with [card]. */
    fun captures(table: List<Card>, card: Card): List<List<Card>> {
        val need = 15 - value(card)
        val out = mutableListOf<List<Card>>()
        fun dfs(i: Int, sum: Int, acc: List<Card>) {
            if (sum == need && acc.isNotEmpty()) { out += acc; return }
            if (sum >= need) return
            for (j in i until table.size) dfs(j + 1, sum + value(table[j]), acc + table[j])
        }
        dfs(0, 0, emptyList())
        return out
    }

    private fun deal(n: Int, dealer: Int, scores: List<Int>, round: Int, prev: List<RoundScore>, rnd: Random): State {
        val deck = Deck.shuffled(rnd)
        val table = deck.take(4)
        // Traditional rule: if the four cards on the table add up to 15 (or 30), the dealer takes them
        // and scores one escoba (or two).
        val sum = table.sumOf(::value)
        val dealerTakes = sum == 15 || sum == 30
        return State(
            hands = (0 until n).map { deck.subList(4 + it * 3, 7 + it * 3) },
            deck = deck.drop(4 + n * 3),
            table = if (dealerTakes) emptyList() else table,
            taken = List(n) { if (dealerTakes && it == dealer) table else emptyList() },
            escobas = List(n) { if (dealerTakes && it == dealer) sum / 15 else 0 },
            lastTaker = if (dealerTakes) dealer else -1,
            next = (dealer + 1) % n,
            dealer = dealer,
            scores = scores,
            round = round,
            prev = prev,
        )
    }

    /** The points of a finished round, per seat. */
    fun scoreRound(taken: List<List<Card>>, escobas: List<Int>): List<RoundScore> {
        val n = taken.size
        val cards = taken.map { it.size }
        val oros = taken.map { t -> t.count { it.s == OROS } }
        val sietes = taken.map { t -> t.count { it.r == 7 } }
        fun soleBest(xs: List<Int>): Int { val m = xs.max(); return if (xs.count { it == m } == 1) xs.indexOf(m) else -1 }
        val mostCards = soleBest(cards)
        val mostOros = soleBest(oros)
        val mostSietes = soleBest(sietes)
        return (0 until n).map { i ->
            val sieteOros = Card(OROS, 7) in taken[i]
            RoundScore(
                escobas = escobas[i], cards = cards[i], oros = oros[i], sieteOros = sieteOros, sietes = sietes[i],
                points = escobas[i] + (if (i == mostCards) 1 else 0) + (if (i == mostOros) 1 else 0) +
                    (if (sieteOros) 1 else 0) + (if (i == mostSietes) 1 else 0),
            )
        }
    }

    val rules = object : Rules<State, Move> {
        override val stateSerializer = State.serializer()
        override val moveSerializer = Move.serializer()

        override fun start(players: Int, rnd: Random): State {
            val n = players.coerceIn(2, 4)
            return deal(n, n - 1, List(n) { 0 }, 1, emptyList(), rnd)
        }

        override fun turn(s: State) = if (s.finished) emptySet() else setOf(s.next)

        override fun apply(s: State, seat: Int, m: Move, rnd: Random): State? {
            if (s.finished || seat != s.next || m.card !in s.hands[seat]) return null
            if (m.take.toSet().size != m.take.size || !s.table.containsAll(m.take)) return null
            if (m.take.isEmpty()) {
                if (captures(s.table, m.card).isNotEmpty()) return null // taking is compulsory
            } else if (m.take.sumOf(::value) + value(m.card) != 15) return null

            val hands = s.hands.toMutableList().also { it[seat] = it[seat] - m.card }
            var table = s.table
            val taken = s.taken.toMutableList()
            val escobas = s.escobas.toMutableList()
            var lastTaker = s.lastTaker
            var escoba = false
            if (m.take.isEmpty()) table = table + m.card else {
                table = table - m.take.toSet()
                taken[seat] = taken[seat] + m.take + m.card
                lastTaker = seat
                if (table.isEmpty()) { escoba = true; escobas[seat]++ }
            }
            var next = s.copy(
                hands = hands, table = table, taken = taken, escobas = escobas, lastTaker = lastTaker,
                next = (seat + 1) % s.n, last = Play(seat, m.card, m.take, escoba),
            )
            if (hands.any { it.isNotEmpty() }) return next
            if (next.deck.isNotEmpty()) {
                val d = next.deck
                return next.copy(hands = (0 until s.n).map { d.subList(it * 3, it * 3 + 3) }, deck = d.drop(s.n * 3))
            }
            // End of the round: the table goes to whoever took last.
            if (table.isNotEmpty() && lastTaker >= 0) {
                taken[lastTaker] = taken[lastTaker] + table
                next = next.copy(taken = taken, table = emptyList())
            }
            val round = scoreRound(taken, escobas)
            val scores = s.scores.mapIndexed { i, p -> p + round[i].points }
            val best = scores.max()
            val done = (best >= TARGET && scores.count { it == best } == 1) || s.round >= MAX_ROUNDS
            if (done) return next.copy(scores = scores, prev = round, finished = true, table = emptyList(), taken = taken)
            val nd = deal(s.n, (s.dealer + 1) % s.n, scores, s.round + 1, round, rnd)
            return nd.copy(last = next.last)
        }

        override fun winners(s: State): List<Int>? {
            if (!s.finished) return null
            val best = s.scores.max()
            val top = s.scores.indices.filter { s.scores[it] == best }
            return if (top.size == s.n) emptyList() else top
        }

        override fun view(s: State, seat: Int): State = s.copy(
            hands = s.hands.mapIndexed { i, h -> if (i == seat) h else h.masked() },
            deck = s.deck.masked(),
            taken = s.taken.map { it.masked() },
        )

        override fun ai(s: State, seat: Int, rnd: Random): Move? {
            if (s.finished || seat != s.next) return null
            return choose(s, seat)
        }

        override fun score(s: State, seat: Int): String = s.scores[seat].toString()
    }

    /** The machine: the take worth most (an escoba, the siete de oros, sietes, oros, cards), else a safe discard. */
    fun choose(s: State, seat: Int): Move {
        val hand = s.hands[seat]
        var best: Move? = null
        var bestScore = Int.MIN_VALUE
        for (c in hand) for (t in captures(s.table, c)) {
            val all = t + c
            val sc = all.size * 2 + all.count { it.s == OROS } * 3 + all.count { it.r == 7 } * 5 +
                (if (Card(OROS, 7) in all) 12 else 0) + (if (t.size == s.table.size) 40 else 0)
            if (sc > bestScore) { bestScore = sc; best = Move(c, t) }
        }
        if (best != null) return best
        // Nothing to take: leave a card that gives nobody an escoba, keeping sietes and oros.
        val tableSum = s.table.sumOf(::value)
        val discard = hand.minBy { c ->
            val after = tableSum + value(c)
            (if (after in 5..14) 20 else 0) + (if (c.r == 7) 6 else 0) + (if (c.s == OROS) 3 else 0) +
                (if (c == Card(OROS, 7)) 20 else 0) - value(c)
        }
        return Move(discard)
    }

    val def = GameDef(
        id = "escoba", emoji = "🧹", title = Res.string.game_escoba, subtitle = Res.string.game_escoba_sub,
        rules = rules, players = 2..4, hidden = true, help = Res.string.game_escoba_help,
    ) { b -> BoardUi(b) }

    @OptIn(ExperimentalLayoutApi::class)
    @Composable
    private fun BoardUi(b: Board<State, Move>) {
        val v = b.view
        val you = stringResource(Res.string.games_you)
        fun name(seat: Int) = if (seat == b.me) you else b.seats.getOrNull(seat)?.name ?: "?"
        val hand = v.hands.getOrNull(b.me) ?: emptyList()
        var sel by remember(hand, b.myTurn) { mutableStateOf<Card?>(null) }
        Column(
            Modifier.fillMaxWidth().widthIn(max = 520.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Pile(v.deck.size)
                    Text(stringResource(Res.string.game_escoba_deck), style = MaterialTheme.typography.labelLarge)
                }
                Column {
                    Text(stringResource(Res.string.game_escoba_round, v.round, TARGET), style = MaterialTheme.typography.titleMedium)
                    for (i in 0 until v.n) Text(
                        stringResource(Res.string.game_escoba_pile, name(i), v.taken[i].size, v.escobas[i]),
                        style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            v.last?.let { p ->
                val mine = p.seat == b.me
                val text = when {
                    p.take.isEmpty() && mine -> stringResource(Res.string.game_escoba_left_you, cardName(p.card))
                    p.take.isEmpty() -> stringResource(Res.string.game_escoba_left, name(p.seat), cardName(p.card))
                    mine -> stringResource(Res.string.game_escoba_took_you, p.take.size + 1, cardName(p.card))
                    else -> stringResource(Res.string.game_escoba_took, name(p.seat), p.take.size + 1, cardName(p.card))
                }
                Text(text, style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.Center)
                if (p.escoba) Text(stringResource(Res.string.game_escoba_escoba), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
            }
            TableArea {
                if (v.table.isEmpty()) Text(stringResource(Res.string.game_escoba_empty), color = MaterialTheme.colorScheme.onSecondaryContainer)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    for (c in v.table) CardFace(c, width = 56.dp)
                }
            }
            if (b.me in v.hands.indices) {
                if (b.myTurn) Text(
                    stringResource(if (sel == null) Res.string.game_escoba_tap else Res.string.game_escoba_choose),
                    style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary, textAlign = TextAlign.Center,
                )
                val chosen = sel
                if (b.myTurn && chosen != null) {
                    val opts = captures(v.table, chosen)
                    if (opts.isEmpty()) {
                        FilledTonalButton(onClick = { b.play(Move(chosen)); sel = null }, modifier = Modifier.heightIn(min = 48.dp)) {
                            Text(stringResource(Res.string.game_escoba_leave, cardName(chosen)))
                        }
                    } else for (t in opts) {
                        M3Card(
                            onClick = { b.play(Move(chosen, t)); sel = null },
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Column(Modifier.padding(8.dp).heightIn(min = 48.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                                Text(
                                    stringResource(Res.string.game_escoba_take, t.size + 1) + if (t.size == v.table.size) " · " + stringResource(Res.string.game_escoba_escoba) else "",
                                    style = MaterialTheme.typography.titleSmall,
                                )
                                FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    for (c in t) CardFace(c, width = 56.dp)
                                }
                            }
                        }
                    }
                }
                HandRow(hand, enabled = b.myTurn, selected = sel, width = 84.dp) { c -> sel = if (sel == c) null else c }
            }
            if (v.prev.isNotEmpty()) RoundTable(v, ::name)
        }
    }

    @Composable
    private fun RoundTable(v: State, name: (Int) -> String) {
        M3Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer), modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(stringResource(if (v.finished) Res.string.game_escoba_last_round else Res.string.game_escoba_prev_round), style = MaterialTheme.typography.titleSmall)
                val heads = listOf(
                    "", stringResource(Res.string.game_escoba_col_escobas), stringResource(Res.string.game_escoba_col_cards),
                    stringResource(Res.string.game_escoba_col_oros), stringResource(Res.string.game_escoba_col_7oros),
                    stringResource(Res.string.game_escoba_col_sietes), stringResource(Res.string.game_escoba_col_points),
                )
                TableRow(heads, bold = true)
                v.prev.forEachIndexed { i, r ->
                    TableRow(listOf(name(i), "${r.escobas}", "${r.cards}", "${r.oros}", if (r.sieteOros) "✓" else "–", "${r.sietes}", "+${r.points}"))
                }
            }
        }
    }

    @Composable
    private fun TableRow(cells: List<String>, bold: Boolean = false) {
        Row(Modifier.fillMaxWidth()) {
            cells.forEachIndexed { i, t ->
                Text(
                    t, modifier = Modifier.weight(if (i == 0) 1.6f else 1f), maxLines = 1, softWrap = false,
                    style = if (bold) MaterialTheme.typography.labelSmall else MaterialTheme.typography.bodySmall, fontWeight = if (bold || i == cells.lastIndex) FontWeight.Bold else FontWeight.Normal,
                    textAlign = if (i == 0) TextAlign.Start else TextAlign.Center,
                )
            }
        }
    }
}
