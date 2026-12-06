package org.offark.app.games.buscaminas

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.random.Random
import kotlinx.serialization.Serializable
import org.jetbrains.compose.resources.stringResource
import org.offark.app.games.Board
import org.offark.app.games.GameDef
import org.offark.app.games.Rules
import org.offark.app.generated.resources.*

/**
 * Buscaminas (minesweeper) for one player. The first move picks the size; mines are laid on the first
 * reveal, never on that cell or around it, so the first tap always opens an area.
 */
object Buscaminas {
    /** (width, height, mines) per size. */
    val SIZES = listOf(Triple(9, 9, 10), Triple(16, 16, 40))

    /**
     * [size] -1 while choosing. [mines]: one char per cell, '*' mine, '.' free; empty until the first
     * reveal. [open]: '.' hidden, 'o' open, 'f' flagged.
     */
    @Serializable
    data class State(val size: Int = -1, val mines: String = "", val open: String = "", val lost: Boolean = false)

    /** Either the [size] (0..1) or a [cell] to reveal (or to flag / unflag with [flag]). */
    @Serializable
    data class Move(val size: Int = -1, val cell: Int = -1, val flag: Boolean = false)

    fun w(s: State) = SIZES[s.size].first
    fun h(s: State) = SIZES[s.size].second
    fun mineCount(s: State) = SIZES[s.size].third

    fun neighbours(i: Int, w: Int, h: Int): List<Int> {
        val r = i / w; val c = i % w
        val out = ArrayList<Int>(8)
        for (dr in -1..1) for (dc in -1..1) {
            if (dr == 0 && dc == 0) continue
            val rr = r + dr; val cc = c + dc
            if (rr in 0 until h && cc in 0 until w) out += rr * w + cc
        }
        return out
    }

    /** Mines around [i]. */
    fun around(s: State, i: Int): Int = neighbours(i, w(s), h(s)).count { s.mines[it] == '*' }

    private fun layMines(s: State, first: Int, rnd: Random): String {
        val n = w(s) * h(s)
        val safe = neighbours(first, w(s), h(s)).toSet() + first
        val spots = (0 until n).filter { it !in safe }.shuffled(rnd).take(mineCount(s)).toSet()
        return (0 until n).joinToString("") { if (it in spots) "*" else "." }
    }

    /** Opens [start] and, from every cell with no mine around, its neighbours. */
    fun flood(s: State, start: Int): String {
        val open = s.open.toCharArray()
        val stack = ArrayDeque<Int>().apply { add(start) }
        while (stack.isNotEmpty()) {
            val i = stack.removeLast()
            if (open[i] == 'o') continue
            open[i] = 'o'
            if (around(s, i) == 0) for (n in neighbours(i, w(s), h(s))) if (open[n] == '.' && s.mines[n] != '*') stack.add(n)
        }
        return open.concatToString()
    }

    /**
     * Tap on an open number whose mines are all flagged: opens every other hidden cell around it (a wrong
     * flag loses, as in the classic game). Null when it does nothing.
     */
    fun chord(s: State, cell: Int): State? {
        if (s.mines.isEmpty()) return null
        val n = around(s, cell)
        val ns = neighbours(cell, w(s), h(s))
        if (n == 0 || ns.count { s.open[it] == 'f' } != n) return null
        val hidden = ns.filter { s.open[it] == '.' }
        if (hidden.isEmpty()) return null
        hidden.firstOrNull { s.mines[it] == '*' }?.let { boom ->
            return s.copy(lost = true, open = s.open.toCharArray().also { it[boom] = 'o' }.concatToString())
        }
        var t = s
        for (i in hidden) if (t.open[i] == '.') t = t.copy(open = flood(t, i))
        return t
    }

    val rules = object : Rules<State, Move> {
        override val stateSerializer = State.serializer()
        override val moveSerializer = Move.serializer()
        override fun start(players: Int, rnd: Random) = State()
        override fun turn(s: State) = if (winners(s) == null) setOf(0) else emptySet()
        override fun apply(s: State, seat: Int, m: Move, rnd: Random): State? {
            if (seat != 0 || winners(s) != null) return null
            if (s.size < 0) {
                if (m.size !in SIZES.indices) return null
                return State(m.size, open = ".".repeat(SIZES[m.size].first * SIZES[m.size].second))
            }
            if (m.cell !in s.open.indices) return null
            val st = s.open[m.cell]
            if (m.flag) {
                if (st == 'o') return null
                return s.copy(open = s.open.toCharArray().also { it[m.cell] = if (st == 'f') '.' else 'f' }.concatToString())
            }
            if (st == 'o') return chord(s, m.cell)
            if (st != '.') return null
            val laid = if (s.mines.isEmpty()) s.copy(mines = layMines(s, m.cell, rnd)) else s
            if (laid.mines[m.cell] == '*') return laid.copy(lost = true, open = laid.open.toCharArray().also { it[m.cell] = 'o' }.concatToString())
            return laid.copy(open = flood(laid, m.cell))
        }
        override fun winners(s: State): List<Int>? = when {
            s.lost -> emptyList()
            s.size >= 0 && s.mines.isNotEmpty() && s.open.indices.all { s.mines[it] == '*' || s.open[it] == 'o' } -> listOf(0)
            else -> null
        }
        override fun anyMove(s: State, seat: Int, rnd: Random): Move? {
            if (s.size < 0) return Move(size = rnd.nextInt(SIZES.size))
            val hidden = s.open.indices.filter { s.open[it] == '.' }
            if (hidden.isEmpty() || rnd.nextInt(10) == 0) {
                val flaggable = s.open.indices.filter { s.open[it] != 'o' }
                return Move(cell = flaggable.random(rnd), flag = true)
            }
            // Half the time a safe cell, so random play also wins.
            val safe = if (s.mines.isEmpty()) hidden else hidden.filter { s.mines[it] != '*' }
            return Move(cell = (if (rnd.nextBoolean() && safe.isNotEmpty()) safe else hidden).random(rnd))
        }
        override fun score(s: State, seat: Int): String? = if (s.size < 0) null else "🚩 ${mineCount(s) - s.open.count { it == 'f' }}"
    }

    val def = GameDef(
        id = "buscaminas", emoji = "💣", title = Res.string.game_buscaminas, subtitle = Res.string.game_buscaminas_sub,
        rules = rules, players = 1..1, help = Res.string.game_buscaminas_help,
    ) { b -> BoardUi(b) }

    @Composable
    private fun BoardUi(b: Board<State, Move>) {
        val s = b.view
        if (s.size < 0) { SizePicker(b); return }
        var flagMode by remember { mutableStateOf(false) }
        val big = w(s) > 9
        Column(Modifier.fillMaxWidth().widthIn(max = 480.dp), verticalArrangement = Arrangement.spacedBy(10.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                val dig = stringResource(Res.string.game_buscaminas_dig)
                val flag = stringResource(Res.string.game_buscaminas_flag)
                if (!flagMode) FilledTonalButton(onClick = {}, modifier = Modifier.weight(1f).heightIn(min = 48.dp)) { Text("⛏ $dig") }
                else OutlinedButton(onClick = { flagMode = false }, modifier = Modifier.weight(1f).heightIn(min = 48.dp)) { Text("⛏ $dig") }
                if (flagMode) FilledTonalButton(onClick = {}, modifier = Modifier.weight(1f).heightIn(min = 48.dp)) { Text("🚩 $flag") }
                else OutlinedButton(onClick = { flagMode = true }, modifier = Modifier.weight(1f).heightIn(min = 48.dp)) { Text("🚩 $flag") }
            }
            if (big) {
                Box(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState())) {
                    Grid(b, flagMode, Modifier.size((w(s) * 40).dp, (h(s) * 40).dp))
                }
            } else Grid(b, flagMode, Modifier.fillMaxWidth().aspectRatio(w(s).toFloat() / h(s)))
            Text(stringResource(Res.string.game_buscaminas_tip), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }

    @OptIn(ExperimentalFoundationApi::class)
    @Composable
    private fun Grid(b: Board<State, Move>, flagMode: Boolean, modifier: Modifier) {
        val s = b.view
        val cs = MaterialTheme.colorScheme
        val over = s.lost || rules.winners(s) != null
        val numColors = listOf(cs.primary, cs.tertiary, cs.error, cs.secondary, cs.error, cs.tertiary, cs.onSurface, cs.onSurface)
        Column(modifier.clip(RoundedCornerShape(6.dp)).background(cs.outlineVariant)) {
            for (r in 0 until h(s)) Row(Modifier.weight(1f).fillMaxWidth()) {
                for (c in 0 until w(s)) {
                    val i = r * w(s) + c
                    val st = s.open[i]
                    val mine = s.mines.isNotEmpty() && s.mines[i] == '*'
                    val shownMine = mine && (st == 'o' || s.lost)
                    val n = if (st == 'o' && !mine) around(s, i) else 0
                    // A wrong flag, shown when the game is lost.
                    val wrongFlag = s.lost && st == 'f' && !mine
                    val bg = when {
                        shownMine && st == 'o' -> cs.errorContainer
                        st == 'o' || (over && mine) -> cs.surface
                        else -> cs.surfaceContainerHighest
                    }
                    Box(
                        Modifier.weight(1f).fillMaxHeight().padding(1.dp).clip(RoundedCornerShape(3.dp)).background(bg)
                            .combinedClickable(
                                enabled = b.myTurn && (st != 'o' || n > 0),
                                onLongClick = { if (st != 'o') b.play(Move(cell = i, flag = true)) },
                            ) { b.play(Move(cell = i, flag = st != 'o' && (flagMode || st == 'f'))) }
                            .semantics { contentDescription = "${r + 1},${c + 1}" },
                        contentAlignment = Alignment.Center,
                    ) {
                        val txt = when {
                            wrongFlag -> "❌"
                            shownMine && st != 'f' -> "💣"
                            st == 'f' -> "🚩"
                            n > 0 -> "$n"
                            else -> ""
                        }
                        if (txt.isNotEmpty()) Text(
                            txt, fontSize = if (n > 0) 18.sp else 16.sp, fontWeight = FontWeight.Bold,
                            color = if (n > 0) numColors[n - 1] else cs.onSurface,
                        )
                    }
                }
            }
        }
    }

    @Composable
    private fun SizePicker(b: Board<State, Move>) {
        Column(Modifier.fillMaxWidth().widthIn(max = 480.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(stringResource(Res.string.game_buscaminas_pick), style = MaterialTheme.typography.titleMedium)
            SIZES.forEachIndexed { i, (w, h, m) ->
                FilledTonalButton(onClick = { b.play(Move(size = i)) }, enabled = b.myTurn, modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp)) {
                    Text(stringResource(Res.string.game_buscaminas_size, w, h, m), fontSize = 18.sp)
                }
            }
        }
    }
}
