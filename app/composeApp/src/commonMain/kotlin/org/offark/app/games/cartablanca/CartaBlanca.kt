package org.offark.app.games.cartablanca

import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.width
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
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import kotlin.random.Random
import kotlinx.serialization.Serializable
import org.jetbrains.compose.resources.stringResource
import org.offark.app.games.Board
import org.offark.app.games.GameDef
import org.offark.app.games.Rules
import org.offark.app.games.french.FCard
import org.offark.app.games.french.FrenchCardFace
import org.offark.app.games.french.FrenchDeck
import org.offark.app.games.french.FrenchSlot
import org.offark.app.games.french.FrenchSuitIcon
import org.offark.app.games.french.frenchHeight
import org.offark.app.generated.resources.*

/**
 * Carta blanca (free cells patience), one player, French deck. All 52 cards are dealt face up into 8 columns.
 * Build the four foundations up by suit from ace to king. In the columns, a card goes on one a rank higher of
 * the other colour; any card goes in an empty column. Four free cells hold one card each. Several ordered
 * cards move together if there is room to do it one by one: (free cells + 1) × 2 per empty column.
 * The game is lost when no move is left, or when you give up.
 */
object CartaBlanca {
    const val CELL = 8
    const val FOUND = 12
    const val GIVE_UP = -1
    /** anyMove gives up after this many moves without a card going up (random play never ends otherwise). */
    const val PATIENCE = 60

    @Serializable
    data class State(
        val cols: List<List<FCard>>,
        val cells: List<FCard?> = List(4) { null },
        /** Top rank on each suit's foundation (0 = empty), by suit. */
        val found: List<Int> = List(4) { 0 },
        val sinceFound: Int = 0,
        val gaveUp: Boolean = false,
    ) {
        val won: Boolean get() = found.sum() == 52
    }

    /** Move [count] cards from [from] (column 0–7 or cell 8–11) to [to] (column, cell or [FOUND]); [GIVE_UP] in from ends the game. */
    @Serializable
    data class Move(val from: Int, val to: Int = FOUND, val count: Int = 1)

    fun deal(rnd: Random): State {
        val deck = FrenchDeck.shuffled(rnd)
        return State(cols = (0 until 8).map { c -> deck.filterIndexed { i, _ -> i % 8 == c } })
    }

    fun stacks(lower: FCard, upper: FCard) = upper.r == lower.r + 1 && upper.red != lower.red

    /** How many cards at the bottom of a column form an ordered run (each on one a rank higher, colours alternating). */
    fun runLength(col: List<FCard>): Int {
        if (col.isEmpty()) return 0
        var k = 1
        while (k < col.size && stacks(col[col.size - k], col[col.size - k - 1])) k++
        return k
    }

    fun maxMovable(s: State, toEmptyColumn: Boolean): Int {
        val free = s.cells.count { it == null }
        val empty = s.cols.count { it.isEmpty() } - if (toEmptyColumn) 1 else 0
        return (free + 1) shl empty.coerceAtLeast(0)
    }

    fun canFound(s: State, c: FCard) = s.found[c.s] == c.r - 1

    fun play(s: State, m: Move): State? {
        if (s.won || s.gaveUp) return null
        if (m.from == GIVE_UP) return s.copy(gaveUp = true)
        val cards: List<FCard> = when (m.from) {
            in 0..7 -> {
                val col = s.cols[m.from]
                if (m.count < 1 || m.count > runLength(col)) return null
                col.takeLast(m.count)
            }
            in CELL until CELL + 4 -> if (m.count == 1) listOfNotNull(s.cells[m.from - CELL]).ifEmpty { return null } else return null
            else -> return null
        }
        val cols = s.cols.toMutableList()
        val cells = s.cells.toMutableList()
        var found = s.found
        when (m.to) {
            FOUND -> {
                if (cards.size != 1 || !canFound(s, cards[0])) return null
                found = found.toMutableList().also { it[cards[0].s] = cards[0].r }
            }
            in CELL until CELL + 4 -> {
                if (cards.size != 1 || cells[m.to - CELL] != null || m.from == m.to) return null
                cells[m.to - CELL] = cards[0]
            }
            in 0..7 -> {
                if (m.to == m.from) return null
                val dest = cols[m.to]
                if (cards.size > maxMovable(s, dest.isEmpty())) return null
                if (dest.isNotEmpty() && !stacks(cards[0], dest.last())) return null
                cols[m.to] = dest + cards
            }
            else -> return null
        }
        if (m.from in 0..7) cols[m.from] = s.cols[m.from].dropLast(cards.size) else cells[m.from - CELL] = null
        return s.copy(cols = cols, cells = cells, found = found, sinceFound = if (m.to == FOUND) 0 else s.sinceFound + 1)
    }

    /** Every allowed move (without giving up). Runs to columns are tried at every length that fits. */
    fun moves(s: State): List<Move> {
        val out = ArrayList<Move>()
        val froms = (0..7).filter { s.cols[it].isNotEmpty() } + (0..3).filter { s.cells[it] != null }.map { CELL + it }
        for (f in froms) {
            val max = if (f < CELL) runLength(s.cols[f]) else 1
            for (k in 1..max) for (t in (0..7) + (if (k == 1) (CELL until CELL + 4) + FOUND else emptyList())) {
                val m = Move(f, t, k)
                if (play(s, m) != null) out += m
            }
        }
        return out
    }

    fun stuck(s: State) = !s.won && moves(s).isEmpty()

    val rules = object : Rules<State, Move> {
        override val stateSerializer = State.serializer()
        override val moveSerializer = Move.serializer()
        override fun start(players: Int, rnd: Random) = deal(rnd)
        override fun turn(s: State) = if (winners(s) == null) setOf(0) else emptySet()
        override fun apply(s: State, seat: Int, m: Move, rnd: Random): State? = if (seat != 0) null else play(s, m)
        override fun winners(s: State): List<Int>? = when {
            s.won -> listOf(0)
            s.gaveUp || stuck(s) -> emptyList()
            else -> null
        }

        /** Foundations first, then any move at random; gives up after [PATIENCE] moves with nothing going up. */
        override fun anyMove(s: State, seat: Int, rnd: Random): Move? {
            if (winners(s) != null) return null
            val all = moves(s)
            all.firstOrNull { it.to == FOUND }?.let { return it }
            if (s.sinceFound >= PATIENCE || all.isEmpty()) return Move(GIVE_UP)
            // Prefer moves that do not just fill a free cell.
            val better = all.filter { it.to !in CELL until CELL + 4 }
            return (better.ifEmpty { all }).random(rnd)
        }

        override fun score(s: State, seat: Int): String = "${s.found.sum()}/52"
    }

    val def = GameDef(
        id = "carta-blanca", emoji = "🗃️", title = Res.string.game_cartablanca, subtitle = Res.string.game_cartablanca_sub,
        rules = rules, players = 1..1, help = Res.string.game_cartablanca_help,
    ) { b -> BoardUi(b) }

    // ---------------------------------------------------------------- board
    /** Selected: [count] cards at the bottom of [from]. */
    private data class Sel(val from: Int, val count: Int)

    @Composable
    private fun BoardUi(b: Board<State, Move>) {
        val s = b.view
        var sel by remember(s) { mutableStateOf<Sel?>(null) }
        fun tryPlay(m: Move): Boolean = if (b.myTurn && play(s, m) != null) { b.play(m); true } else false
        /** Move the selection to [to]; if [to] is a column, try fewer cards when the whole run does not fit. */
        fun moveSel(to: Int): Boolean {
            val cur = sel ?: return false
            if (to in 0..7) for (k in cur.count downTo 1) if (tryPlay(Move(cur.from, to, k))) return true
            return tryPlay(Move(cur.from, to, cur.count))
        }
        fun firstFreeCell(): Int? = s.cells.indexOfFirst { it == null }.takeIf { it >= 0 }?.let { CELL + it }
        val gap = 4.dp
        BoxWithConstraints(Modifier.fillMaxWidth().widthIn(max = 520.dp)) {
            val cw = (maxWidth - gap * 7) / 8
            val ch = frenchHeight(cw)
            val step = maxOf(24.dp, ch * 0.3f)
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                // Top: four free cells, four foundations.
                Row(horizontalArrangement = Arrangement.spacedBy(gap)) {
                    for (i in 0..3) {
                        val c = s.cells[i]
                        val here = CELL + i
                        FrenchSlot(cw, ch, Modifier.clickable(enabled = b.myTurn) {
                            when {
                                sel?.from == here -> { if (!tryPlay(Move(here, FOUND))) sel = null }
                                sel != null && c == null -> { moveSel(here); sel = null }
                                c != null -> sel = Sel(here, 1)
                            }
                        }) { if (c != null) FrenchCardFace(c, width = cw, height = ch, selected = sel?.from == here, lift = false) }
                    }
                    for (f in 0..3) {
                        val top = s.found[f]
                        FrenchSlot(cw, ch, Modifier.clickable(enabled = b.myTurn) { moveSel(FOUND); sel = null }) {
                            if (top > 0) FrenchCardFace(FCard(f, top), width = cw, height = ch, lift = false)
                            else FrenchSuitIcon(f, Modifier.size(cw * 0.45f), color = MaterialTheme.colorScheme.outline)
                        }
                    }
                }
                // Columns.
                val tallest = s.cols.maxOf { if (it.isEmpty()) ch else ch + step * (it.size - 1) }
                Row(horizontalArrangement = Arrangement.spacedBy(gap)) {
                    for (i in 0..7) {
                        val col = s.cols[i]
                        val run = runLength(col)
                        Box(Modifier.width(cw).height(tallest).clickable(enabled = b.myTurn) { if (!moveSel(i)) sel = null }) {
                            if (col.isEmpty()) FrenchSlot(cw, ch)
                            col.forEachIndexed { k, c ->
                                val count = col.size - k
                                val selected = sel?.let { it.from == i && count <= it.count } == true
                                Box(Modifier.offset(y = step * k).clickable(enabled = b.myTurn) {
                                    val cur = sel
                                    when {
                                        cur != null && cur.from != i -> { if (!moveSel(i)) sel = if (count <= run) Sel(i, count) else null }
                                        cur == Sel(i, count) -> { if (!(count == 1 && tryPlay(Move(i, FOUND)))) sel = null }
                                        count <= run -> sel = Sel(i, count)
                                        else -> sel = null
                                    }
                                }) { FrenchCardFace(c, width = cw, height = ch, selected = selected, lift = false) }
                            }
                        }
                    }
                }
                val cur = sel
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    val toFound = cur?.takeIf { it.count == 1 }?.let { Move(it.from, FOUND) }?.takeIf { play(s, it) != null }
                    FilledTonalButton(
                        onClick = { toFound?.let { tryPlay(it) } }, enabled = b.myTurn && toFound != null,
                        modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                    ) { Text(stringResource(Res.string.game_cartablanca_to_found)) }
                    val cell = firstFreeCell()
                    val toCell = if (cur != null && cur.count == 1 && cur.from < CELL && cell != null) Move(cur.from, cell) else null
                    FilledTonalButton(
                        onClick = { toCell?.let { tryPlay(it) } }, enabled = b.myTurn && toCell != null,
                        modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                    ) { Text(stringResource(Res.string.game_cartablanca_to_cell)) }
                }
                // Giving up takes two taps, so a stray touch does not end the game.
                var sure by remember(s) { mutableStateOf(false) }
                OutlinedButton(
                    onClick = { if (sure) tryPlay(Move(GIVE_UP)) else sure = true },
                    enabled = b.myTurn, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                ) { Text(stringResource(if (sure) Res.string.game_cartablanca_give_up_sure else Res.string.game_cartablanca_give_up)) }
                Text(
                    stringResource(Res.string.game_cartablanca_can_move, maxMovable(s, false)),
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }

}
