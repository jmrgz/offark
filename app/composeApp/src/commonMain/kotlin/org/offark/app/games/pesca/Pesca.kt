package org.offark.app.games.pesca

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.widthIn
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
import org.offark.app.games.french.FrenchDeck
import org.offark.app.games.french.FrenchHand
import org.offark.app.games.french.frenchRankLabel
import org.offark.app.games.french.maskedF
import org.offark.app.generated.resources.*

/**
 * Pesca (go fish), 2–5 players. 7 cards each with 2–3 players, 5 with more. In turn, ask another player for a
 * rank you hold: if they have any, they hand them all over and you ask again. If not, "go fish": draw one; if
 * it is the rank you asked for, show it and ask again, else the turn passes. Four of a rank make a book, laid
 * down at once. A player with no cards draws one on their turn (or sits out once the stock is gone). When the
 * 13 books are down, most books wins.
 */
object Pesca {
    @Serializable
    data class Ask(val seat: Int, val target: Int, val rank: Int, val got: Int, val fished: Boolean = false, val lucky: Boolean = false)

    @Serializable
    data class State(
        val hands: List<List<FCard>>,
        val stock: List<FCard>,
        /** Ranks of the books each seat has made. */
        val books: List<List<Int>>,
        val next: Int = 0,
        /** Recent asks, newest last (everyone hears them: the machine remembers who wants what). */
        val log: List<Ask> = emptyList(),
    ) {
        val n: Int get() = hands.size
        val over: Boolean get() = books.sumOf { it.size } == 13
    }

    @Serializable
    data class Move(val target: Int, val rank: Int)

    /** Lay down any four of a kind in [seat]'s hand. */
    private fun book(hands: MutableList<List<FCard>>, books: MutableList<List<Int>>, seat: Int) {
        for ((rank, cs) in hands[seat].groupBy { it.r }) if (cs.size == 4) {
            hands[seat] = hands[seat].filter { it.r != rank }
            books[seat] = books[seat] + rank
        }
    }

    /**
     * Fix the turn: a player with no cards draws one (or is skipped when the stock is empty); a player with
     * nobody to ask draws one and passes.
     */
    private fun settle(s: State, seat: Int): State {
        var st = s.copy(next = seat)
        repeat(4 * st.n + 60) {
            if (st.over) return st
            val p = st.next
            val hands = st.hands.toMutableList()
            val books = st.books.toMutableList()
            val others = (0 until st.n).filter { it != p && hands[it].isNotEmpty() }
            when {
                hands[p].isEmpty() && st.stock.isEmpty() -> st = st.copy(next = (p + 1) % st.n)
                hands[p].isEmpty() -> {
                    hands[p] = hands[p] + st.stock.first(); book(hands, books, p)
                    st = st.copy(hands = hands, books = books, stock = st.stock.drop(1))
                }
                others.isEmpty() && st.stock.isNotEmpty() -> {
                    hands[p] = hands[p] + st.stock.first(); book(hands, books, p)
                    st = st.copy(hands = hands, books = books, stock = st.stock.drop(1), next = (p + 1) % st.n)
                }
                else -> return st
            }
        }
        return st
    }

    fun canAsk(s: State, seat: Int, m: Move): Boolean =
        m.target in 0 until s.n && m.target != seat && s.hands[m.target].isNotEmpty() && s.hands[seat].any { it.r == m.rank }

    val rules = object : Rules<State, Move> {
        override val stateSerializer = State.serializer()
        override val moveSerializer = Move.serializer()

        override fun start(players: Int, rnd: Random): State {
            val n = players.coerceIn(2, 5)
            val (dealt, stock) = FrenchDeck.deal(FrenchDeck.shuffled(rnd), n, if (n <= 3) 7 else 5)
            val hands = dealt.toMutableList()
            val books = MutableList(n) { emptyList<Int>() }
            for (p in 0 until n) book(hands, books, p)
            return settle(State(hands = hands, stock = stock, books = books), 0)
        }

        override fun turn(s: State): Set<Int> = if (s.over) emptySet() else setOf(s.next)

        override fun apply(s: State, seat: Int, m: Move, rnd: Random): State? {
            if (s.over || seat != s.next || !canAsk(s, seat, m)) return null
            val hands = s.hands.toMutableList()
            val books = s.books.toMutableList()
            val given = hands[m.target].filter { it.r == m.rank }
            val log = { a: Ask -> (s.log + a).takeLast(8) }
            if (given.isNotEmpty()) {
                hands[m.target] = hands[m.target] - given.toSet()
                hands[seat] = hands[seat] + given
                book(hands, books, seat)
                return settle(s.copy(hands = hands, books = books, log = log(Ask(seat, m.target, m.rank, given.size))), seat)
            }
            // Go fish.
            if (s.stock.isEmpty()) return settle(s.copy(log = log(Ask(seat, m.target, m.rank, 0))), (seat + 1) % s.n)
            val drawn = s.stock.first()
            hands[seat] = hands[seat] + drawn
            book(hands, books, seat)
            val lucky = drawn.r == m.rank
            return settle(
                s.copy(hands = hands, books = books, stock = s.stock.drop(1), log = log(Ask(seat, m.target, m.rank, 0, fished = true, lucky = lucky))),
                if (lucky) seat else (seat + 1) % s.n,
            )
        }

        override fun winners(s: State): List<Int>? {
            if (!s.over) return null
            val best = s.books.maxOf { it.size }
            val top = s.books.indices.filter { s.books[it].size == best }
            return if (top.size == s.n) emptyList() else top
        }

        override fun view(s: State, seat: Int): State = s.copy(
            hands = s.hands.mapIndexed { i, h -> if (i == seat) h else h.maskedF() },
            stock = s.stock.maskedF(),
        )

        override fun ai(s: State, seat: Int, rnd: Random): Move? {
            if (s.over || seat != s.next) return null
            val mine = s.hands[seat].groupBy { it.r }
            val others = (0 until s.n).filter { it != seat && s.hands[it].isNotEmpty() }
            if (others.isEmpty() || mine.isEmpty()) return null
            // Someone asked for a rank I hold and did not get it all: they still hold it.
            s.log.forEachIndexed { i, a ->
                val since = s.log.drop(i + 1)
                val gaveAway = since.any { it.target == a.seat && it.rank == a.rank && it.got > 0 }
                val triedByMe = since.any { it.seat == seat && it.target == a.seat && it.rank == a.rank }
                if (a.seat != seat && a.seat in others && a.rank in mine && !gaveAway && !triedByMe && s.books.none { a.rank in it }) return Move(a.seat, a.rank)
            }
            // Ask for what I hold most of (any rank, once the stock is gone and asks are all that is left).
            val rank = mine.entries.maxBy { (if (s.stock.isEmpty()) 0 else it.value.size * 10) + rnd.nextInt(10) }.key
            return Move(others.random(rnd), rank)
        }

        override fun score(s: State, seat: Int): String = s.books[seat].size.toString()
    }

    val def = GameDef(
        id = "pesca", emoji = "🐟", title = Res.string.game_pesca, subtitle = Res.string.game_pesca_sub,
        rules = rules, players = 2..5, hidden = true, help = Res.string.game_pesca_help,
    ) { b -> BoardUi(b) }

    @OptIn(ExperimentalLayoutApi::class)
    @Composable
    private fun BoardUi(b: Board<State, Move>) {
        val v = b.view
        val you = stringResource(Res.string.games_you)
        fun name(seat: Int) = if (seat == b.me) you else b.seats.getOrNull(seat)?.name ?: "?"
        var rank by remember(v) { mutableStateOf(-1) }
        Column(
            Modifier.fillMaxWidth().widthIn(max = 520.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            TableArea {
                Pile(v.stock.size, width = 52.dp)
                for (p in 0 until v.n) {
                    val bk = v.books[p].sorted().map { frenchRankLabel(it) }.joinToString(" ")
                    Text(
                        stringResource(Res.string.game_pesca_seat, name(p), v.hands[p].size, v.books[p].size) + if (bk.isNotEmpty()) " — $bk" else "",
                        style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSecondaryContainer, textAlign = TextAlign.Center,
                    )
                }
            }
            for (a in v.log.takeLast(3)) {
                val r = frenchRankLabel(a.rank)
                Text(
                    when {
                        a.seat == b.me && a.got > 0 -> stringResource(Res.string.game_pesca_got_you, name(a.target), r, a.got)
                        a.seat == b.me && a.lucky -> stringResource(Res.string.game_pesca_lucky_you, name(a.target), r)
                        a.seat == b.me -> stringResource(Res.string.game_pesca_fish_you, name(a.target), r)
                        a.target == b.me && a.got > 0 -> stringResource(Res.string.game_pesca_got_from_you, name(a.seat), r, a.got)
                        a.target == b.me && a.lucky -> stringResource(Res.string.game_pesca_lucky_from_you, name(a.seat), r)
                        a.target == b.me -> stringResource(Res.string.game_pesca_fish_from_you, name(a.seat), r)
                        a.got > 0 -> stringResource(Res.string.game_pesca_got, name(a.seat), name(a.target), r, a.got)
                        a.lucky -> stringResource(Res.string.game_pesca_lucky, name(a.seat), name(a.target), r)
                        else -> stringResource(Res.string.game_pesca_fish, name(a.seat), name(a.target), r)
                    },
                    style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center,
                )
            }
            if (b.me !in 0 until v.n) return@Column
            val hand = FrenchDeck.sorted(v.hands[b.me]).sortedBy { it.high }
            if (b.myTurn) {
                if (rank < 0) Text(stringResource(Res.string.game_pesca_pick_rank), style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary, textAlign = TextAlign.Center)
                else {
                    Text(stringResource(Res.string.game_pesca_pick_player, frenchRankLabel(rank)), style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary, textAlign = TextAlign.Center)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        for (p in 0 until v.n) if (p != b.me) FilledTonalButton(
                            onClick = { b.play(Move(p, rank)); rank = -1 },
                            enabled = v.hands[p].isNotEmpty(), modifier = Modifier.heightIn(min = 48.dp),
                        ) { Text(name(p)) }
                    }
                }
            }
            FrenchHand(hand, enabled = b.myTurn, selected = hand.filter { it.r == rank }.toSet()) { c -> rank = if (rank == c.r) -1 else c.r }
        }
    }
}
