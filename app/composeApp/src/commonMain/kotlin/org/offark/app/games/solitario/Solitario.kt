package org.offark.app.games.solitario

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.random.Random
import kotlinx.serialization.Serializable
import org.jetbrains.compose.resources.stringResource
import org.offark.app.games.Board
import org.offark.app.games.GameDef
import org.offark.app.games.Rules
import org.offark.app.games.french.FCard
import org.offark.app.games.french.FrenchCardFace
import org.offark.app.games.french.FrenchSuitIcon
import org.offark.app.generated.resources.*

/**
 * Solitario (Klondike patience, draw one) for one player, with a French deck drawn in code. Three passes
 * through the stock; when the stock is spent and no useful move is left, the game is lost (so it always ends).
 */
object Solitario {
    const val STOCK = -1
    const val WASTE = 7
    const val FOUND = 8
    const val MAX_RECYCLES = 2
    /** With the text variation selector: some phones draw ♥ and ♦ as colour emoji otherwise. */
    val SUITS = listOf("♠\uFE0E", "♥\uFE0E", "♦\uFE0E", "♣\uFE0E")

    /** Card 0..51: suit = id / 13 (♠ ♥ ♦ ♣), rank = id % 13 + 1 (1 = ace, 13 = king). */
    fun suit(c: Int) = c / 13
    fun rank(c: Int) = c % 13 + 1
    fun red(c: Int) = suit(c) == 1 || suit(c) == 2

    /**
     * [stock] and [waste]: top = last. [found]: cards on each suit's foundation (= top rank).
     * [piles]: the seven columns, bottom first; the first [down] cards of each are face down.
     */
    @Serializable
    data class State(
        val stock: List<Int>,
        val waste: List<Int> = emptyList(),
        val found: List<Int> = listOf(0, 0, 0, 0),
        val piles: List<List<Int>>,
        val down: List<Int>,
        val recycles: Int = 0,
    )

    /**
     * [from]: [STOCK] (draw, or turn the waste over), [WASTE] or a column 0..6 starting at card [idx].
     * [to]: a column 0..6 or [FOUND].
     */
    @Serializable
    data class Move(val from: Int, val idx: Int = 0, val to: Int = -1)

    fun deal(rnd: Random): State {
        val deck = (0 until 52).shuffled(rnd)
        var k = 0
        val piles = (0 until 7).map { i -> List(i + 1) { deck[k++] } }
        return State(stock = deck.drop(k), piles = piles, down = (0 until 7).toList())
    }

    fun canFound(s: State, c: Int) = s.found[suit(c)] == rank(c) - 1

    fun canStack(c: Int, pile: List<Int>): Boolean {
        val top = pile.lastOrNull() ?: return rank(c) == 13
        return rank(top) == rank(c) + 1 && red(top) != red(c)
    }

    fun canDraw(s: State) = s.stock.isNotEmpty() || (s.waste.isNotEmpty() && s.recycles < MAX_RECYCLES)

    /** The cards a move takes, or null if it can't be taken from there. */
    private fun taken(s: State, m: Move): List<Int>? = when (m.from) {
        WASTE -> s.waste.lastOrNull()?.let { listOf(it) }
        in 0..6 -> {
            val p = s.piles[m.from]
            if (m.idx < s.down[m.from] || m.idx >= p.size) null else p.subList(m.idx, p.size)
        }
        else -> null
    }

    fun play(s: State, m: Move): State? {
        if (m.from == STOCK) return when {
            s.stock.isNotEmpty() -> s.copy(stock = s.stock.dropLast(1), waste = s.waste + s.stock.last())
            s.waste.isNotEmpty() && s.recycles < MAX_RECYCLES -> s.copy(stock = s.waste.reversed(), waste = emptyList(), recycles = s.recycles + 1)
            else -> null
        }
        val cards = taken(s, m) ?: return null
        var found = s.found
        val piles = s.piles.toMutableList()
        when (m.to) {
            FOUND -> {
                if (cards.size != 1 || !canFound(s, cards[0])) return null
                found = found.toMutableList().also { it[suit(cards[0])]++ }
            }
            in 0..6 -> {
                if (m.to == m.from || !canStack(cards[0], piles[m.to])) return null
                piles[m.to] = piles[m.to] + cards
            }
            else -> return null
        }
        var waste = s.waste
        val down = s.down.toMutableList()
        if (m.from == WASTE) waste = waste.dropLast(1)
        else {
            val rest = piles[m.from].subList(0, m.idx).toList()
            piles[m.from] = rest
            if (down[m.from] >= rest.size) down[m.from] = (rest.size - 1).coerceAtLeast(0)
        }
        return s.copy(waste = waste, found = found, piles = piles, down = down)
    }

    /**
     * Moves that get somewhere: to a foundation, from the waste, turning over a hidden card, or uncovering a
     * card that can go up or take the waste card. Moving runs between columns for nothing is allowed but
     * doesn't count.
     */
    fun usefulMoves(s: State): List<Move> {
        val out = ArrayList<Move>()
        s.waste.lastOrNull()?.let { c ->
            if (canFound(s, c)) out += Move(WASTE, 0, FOUND)
            for (j in 0..6) if (canStack(c, s.piles[j])) out += Move(WASTE, 0, j)
        }
        for (i in 0..6) {
            val p = s.piles[i]
            if (p.isEmpty()) continue
            if (canFound(s, p.last())) out += Move(i, p.size - 1, FOUND)
            for (k in s.down[i] until p.size) {
                val reveals = k == s.down[i] && s.down[i] > 0
                val uncovers = k > s.down[i] && (canFound(s, p[k - 1]) || s.waste.lastOrNull()?.let { canStack(it, p.subList(0, k)) } == true)
                if (!reveals && !uncovers) continue
                for (j in 0..6) if (j != i && canStack(p[k], s.piles[j])) out += Move(i, k, j)
            }
        }
        return out
    }

    fun lost(s: State) = s.found.sum() < 52 && !canDraw(s) && usefulMoves(s).isEmpty()

    val rules = object : Rules<State, Move> {
        override val stateSerializer = State.serializer()
        override val moveSerializer = Move.serializer()
        override fun start(players: Int, rnd: Random) = deal(rnd)
        override fun turn(s: State) = if (winners(s) == null) setOf(0) else emptySet()
        override fun apply(s: State, seat: Int, m: Move, rnd: Random): State? =
            if (seat != 0 || winners(s) != null) null else play(s, m)
        override fun winners(s: State): List<Int>? = when {
            s.found.sum() == 52 -> listOf(0)
            lost(s) -> emptyList()
            else -> null
        }
        /** Foundations first, then turning cards over, then the waste, then drawing: always ends. */
        override fun anyMove(s: State, seat: Int, rnd: Random): Move? {
            val useful = usefulMoves(s)
            val byKind = listOf<(Move) -> Boolean>(
                { it.to == FOUND },
                { it.from in 0..6 && it.idx == s.down[it.from] },
                { it.from == WASTE },
                { true },
            )
            for (k in byKind) useful.filter(k).takeIf { it.isNotEmpty() }?.let { return it.random(rnd) }
            return if (canDraw(s)) Move(STOCK) else null
        }
        override fun score(s: State, seat: Int): String = "${s.found.sum()}/52"
    }

    val def = GameDef(
        id = "solitario", emoji = "🂡", title = Res.string.game_solitario, subtitle = Res.string.game_solitario_sub,
        rules = rules, players = 1..1, help = Res.string.game_solitario_help,
    ) { b -> BoardUi(b) }

    // ---------------------------------------------------------------- board
    private data class Sel(val from: Int, val idx: Int)

    private val DOWN_STEP = 10.dp
    private val UP_STEP = 28.dp

    @Composable
    private fun BoardUi(b: Board<State, Move>) {
        val s = b.view
        var sel by remember(s) { mutableStateOf<Sel?>(null) }
        fun legal(m: Move) = play(s, m) != null
        fun tryPlay(m: Move): Boolean = if (b.myTurn && legal(m)) { b.play(m); true } else false
        val gap = 4.dp
        BoxWithConstraints(Modifier.fillMaxWidth().widthIn(max = 480.dp)) {
            val cw = (maxWidth - gap * 6) / 7
            val ch = cw * 1.4f
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                // Top row: stock, waste, gap, four foundations.
                Row(horizontalArrangement = Arrangement.spacedBy(gap)) {
                    Slot(cw, ch, Modifier.clickable(enabled = b.myTurn) { sel = null; tryPlay(Move(STOCK)) }.semantics { contentDescription = "stock" }) {
                        if (s.stock.isNotEmpty()) CardBack(cw, ch)
                        else if (canDraw(s)) Text("↻", fontSize = 24.sp, color = MaterialTheme.colorScheme.primary)
                    }
                    val wTop = s.waste.lastOrNull()
                    Slot(cw, ch, Modifier.clickable(enabled = b.myTurn && wTop != null) {
                        if (sel == Sel(WASTE, 0)) { if (!tryPlay(Move(WASTE, 0, FOUND))) sel = null } else sel = Sel(WASTE, 0)
                    }) { if (wTop != null) CardFace(wTop, cw, ch, sel == Sel(WASTE, 0)) }
                    Spacer(Modifier.width(cw))
                    for (f in 0..3) {
                        val n = s.found[f]
                        Slot(cw, ch, Modifier.clickable(enabled = b.myTurn) { sel?.let { tryPlay(Move(it.from, it.idx, FOUND)) }; sel = null }) {
                            if (n > 0) CardFace(f * 13 + n - 1, cw, ch, false)
                            else FrenchSuitIcon(f, Modifier.size(cw * 0.45f), color = MaterialTheme.colorScheme.outline)
                        }
                    }
                }
                // Tableau.
                val tallest = (0..6).maxOf { i -> colHeight(s, i, ch) }
                Row(horizontalArrangement = Arrangement.spacedBy(gap)) {
                    for (i in 0..6) {
                        val p = s.piles[i]
                        Box(
                            Modifier.width(cw).height(tallest).clickable(enabled = b.myTurn) {
                                sel?.let { if (!tryPlay(Move(it.from, it.idx, i))) sel = null }
                            },
                        ) {
                            if (p.isEmpty()) Slot(cw, ch, Modifier) {}
                            var y = 0.dp
                            p.forEachIndexed { k, c ->
                                val up = k >= s.down[i]
                                val m = Modifier.offset(y = y).clickable(enabled = b.myTurn) {
                                    val cur = sel
                                    when {
                                        !up -> { cur?.let { if (!tryPlay(Move(it.from, it.idx, i))) sel = null } }
                                        cur == Sel(i, k) -> { if (!tryPlay(Move(i, k, FOUND))) sel = null }
                                        cur != null && cur.from != i && tryPlay(Move(cur.from, cur.idx, i)) -> {}
                                        else -> sel = Sel(i, k)
                                    }
                                }
                                Box(m) { if (up) CardFace(c, cw, ch, sel?.let { it.from == i && k >= it.idx } == true) else CardBack(cw, ch) }
                                y += if (up) UP_STEP else DOWN_STEP
                            }
                        }
                    }
                }
                val toFound = sel?.let { Move(it.from, it.idx, FOUND) }?.takeIf { legal(it) }
                FilledTonalButton(
                    onClick = { toFound?.let { tryPlay(it) } },
                    enabled = b.myTurn && toFound != null,
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                ) { Text(stringResource(Res.string.game_solitario_to_found)) }
                Text(
                    stringResource(Res.string.game_solitario_passes, (MAX_RECYCLES - s.recycles + if (s.stock.isNotEmpty()) 1 else 0).coerceAtLeast(0)),
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }

    private fun colHeight(s: State, i: Int, ch: Dp): Dp {
        val p = s.piles[i]
        if (p.isEmpty()) return ch
        val down = s.down[i].coerceAtMost(p.size - 1)
        return DOWN_STEP * down + UP_STEP * (p.size - 1 - down) + ch
    }

    @Composable
    private fun Slot(w: Dp, h: Dp, modifier: Modifier, content: @Composable () -> Unit) {
        Box(
            modifier.size(w, h).clip(RoundedCornerShape(6.dp)).border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(6.dp)),
            contentAlignment = Alignment.Center,
        ) { content() }
    }

    /** The shared French card back and face (light face in both themes, pips and figures). */
    @Composable
    private fun CardBack(w: Dp, h: Dp) = org.offark.app.games.cards.CardBack(Modifier.size(w, h), w)

    @Composable
    private fun CardFace(c: Int, w: Dp, h: Dp, selected: Boolean) =
        FrenchCardFace(FCard(suit(c), rank(c)), width = w, height = h, selected = selected, lift = false)
}
