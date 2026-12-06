package org.offark.app.games.sudoku

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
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
 * Sudoku for one player. The game starts with a difficulty choice (the first move, [Move.level]); then
 * the generator makes a full grid and removes clues while the solution stays unique.
 */
object Sudoku {
    /** Clues left for easy, medium and hard (hard stops earlier if no more can go without a second solution). */
    val CLUES = intArrayOf(38, 30, 24)

    /**
     * [level] -1 while choosing the difficulty. [givens], [solution] and [grid]: 81 digits, '0' = empty.
     */
    @Serializable
    data class State(val level: Int = -1, val givens: String = "", val solution: String = "", val grid: String = "")

    /** Either the difficulty ([level] 0..2) or a [digit] (0 = erase) in [cell]. */
    @Serializable
    data class Move(val level: Int = -1, val cell: Int = -1, val digit: Int = 0)

    // ---------------------------------------------------------------- generator and solver
    private fun box(i: Int) = (i / 27) * 3 + (i % 9) / 3

    /** Fills [g] (0 = empty) in place; counts solutions up to [limit]. With [rnd], tries digits in random order. */
    private class Solver(val g: IntArray, val rnd: Random?) {
        val rows = IntArray(9); val cols = IntArray(9); val boxes = IntArray(9)
        init {
            for (i in 0 until 81) if (g[i] != 0) { val b = 1 shl g[i]; rows[i / 9] = rows[i / 9] or b; cols[i % 9] = cols[i % 9] or b; boxes[box(i)] = boxes[box(i)] or b }
        }

        fun count(limit: Int, keep: Boolean = false): Int {
            var best = -1; var bestMask = 0; var bestN = 10
            for (i in 0 until 81) if (g[i] == 0) {
                val mask = (rows[i / 9] or cols[i % 9] or boxes[box(i)]).inv() and 0x3FE
                val n = mask.countOneBits()
                if (n == 0) return 0
                if (n < bestN) { best = i; bestMask = mask; bestN = n; if (n == 1) break }
            }
            if (best < 0) return 1
            val digits = (1..9).filter { bestMask and (1 shl it) != 0 }.let { if (rnd != null) it.shuffled(rnd) else it }
            var total = 0
            for (d in digits) {
                set(best, d)
                total += count(limit - total, keep)
                if (total >= limit) { if (!keep) clear(best, d); return total }
                clear(best, d)
            }
            return total
        }

        private fun set(i: Int, d: Int) { val b = 1 shl d; g[i] = d; rows[i / 9] = rows[i / 9] or b; cols[i % 9] = cols[i % 9] or b; boxes[box(i)] = boxes[box(i)] or b }
        private fun clear(i: Int, d: Int) { val b = (1 shl d).inv(); g[i] = 0; rows[i / 9] = rows[i / 9] and b; cols[i % 9] = cols[i % 9] and b; boxes[box(i)] = boxes[box(i)] and b }
    }

    /** Number of solutions of [puzzle] (81 digits, '0' empty), counting up to [limit]. */
    fun solutions(puzzle: String, limit: Int = 2): Int = Solver(IntArray(81) { puzzle[it] - '0' }, null).count(limit)

    /** A puzzle with a unique solution: (givens, solution). */
    fun generate(level: Int, rnd: Random): Pair<String, String> {
        val full = IntArray(81)
        Solver(full, rnd).count(1, keep = true)
        val solution = full.joinToString("")
        val g = full.copyOf()
        var clues = 81
        val target = CLUES[level.coerceIn(0, 2)]
        for (i in (0 until 81).shuffled(rnd)) {
            if (clues <= target) break
            val d = g[i]
            g[i] = 0
            if (Solver(g.copyOf(), null).count(2) == 1) clues-- else g[i] = d
        }
        return g.joinToString("") to solution
    }

    /** Cells whose digit repeats in its row, column or box. */
    fun conflicts(grid: String): Set<Int> {
        val out = HashSet<Int>()
        for (i in 0 until 81) {
            val d = grid[i]
            if (d == '0') continue
            for (j in 0 until 81) if (j != i && grid[j] == d && (i / 9 == j / 9 || i % 9 == j % 9 || box(i) == box(j))) { out += i; break }
        }
        return out
    }

    val rules = object : Rules<State, Move> {
        override val stateSerializer = State.serializer()
        override val moveSerializer = Move.serializer()
        override fun start(players: Int, rnd: Random) = State()
        override fun turn(s: State) = if (winners(s) == null) setOf(0) else emptySet()
        override fun apply(s: State, seat: Int, m: Move, rnd: Random): State? {
            if (seat != 0 || winners(s) != null) return null
            if (s.level < 0) {
                if (m.level !in 0..2) return null
                val (givens, solution) = generate(m.level, rnd)
                return State(m.level, givens, solution, givens)
            }
            if (m.cell !in 0..80 || m.digit !in 0..9 || s.givens[m.cell] != '0') return null
            // The same digit again clears the cell.
            val d = if (s.grid[m.cell] - '0' == m.digit) '0' else '0' + m.digit
            return s.copy(grid = s.grid.toCharArray().also { it[m.cell] = d }.concatToString())
        }
        override fun winners(s: State): List<Int>? = if (s.level >= 0 && s.grid == s.solution) listOf(0) else null
        override fun anyMove(s: State, seat: Int, rnd: Random): Move? {
            if (s.level < 0) return Move(level = rnd.nextInt(3))
            val todo = (0 until 81).filter { s.grid[it] != s.solution[it] }
            if (todo.isEmpty()) return null
            val c = todo.random(rnd)
            return Move(cell = c, digit = s.solution[c] - '0')
        }
        override fun score(s: State, seat: Int): String? = if (s.level < 0) null else "▢ ${s.grid.count { it == '0' }}"
    }

    val def = GameDef(
        id = "sudoku", emoji = "🔢", title = Res.string.game_sudoku, subtitle = Res.string.game_sudoku_sub,
        rules = rules, players = 1..1, help = Res.string.game_sudoku_help,
    ) { b -> BoardUi(b) }

    @Composable
    private fun BoardUi(b: Board<State, Move>) {
        val s = b.view
        if (s.level < 0) { LevelPicker(b); return }
        var sel by remember(s.givens) { mutableStateOf(-1) }
        val bad = conflicts(s.grid)
        val cs = MaterialTheme.colorScheme
        val selDigit = if (sel >= 0) s.grid[sel] else '0'
        Column(Modifier.fillMaxWidth().widthIn(max = 480.dp), verticalArrangement = Arrangement.spacedBy(12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(stringResource(listOf(Res.string.game_sudoku_easy, Res.string.game_sudoku_medium, Res.string.game_sudoku_hard)[s.level]), style = MaterialTheme.typography.titleMedium)
            Column(Modifier.fillMaxWidth().aspectRatio(1f).clip(RoundedCornerShape(6.dp)).background(cs.onSurface).padding(2.dp)) {
                for (r in 0..8) {
                    if (r > 0) Spacer(Modifier.height(if (r % 3 == 0) 2.dp else 1.dp))
                    Row(Modifier.weight(1f).fillMaxWidth()) {
                        for (c in 0..8) {
                            if (c > 0) Spacer(Modifier.width(if (c % 3 == 0) 2.dp else 1.dp).fillMaxHeight())
                            val i = r * 9 + c
                            val ch = s.grid[i]
                            val given = s.givens[i] != '0'
                            val related = sel >= 0 && (sel / 9 == r || sel % 9 == c || box(sel) == box(i))
                            val bg = when {
                                i == sel -> cs.primaryContainer
                                ch != '0' && ch == selDigit -> cs.secondaryContainer
                                related -> cs.surfaceContainerHighest
                                else -> cs.surface
                            }
                            Box(
                                Modifier.weight(1f).fillMaxHeight().background(bg)
                                    .clickable(enabled = b.myTurn) { sel = i }
                                    .semantics { contentDescription = "${r + 1},${c + 1}: ${if (ch == '0') "-" else ch}" },
                                contentAlignment = Alignment.Center,
                            ) {
                                if (ch != '0') Text(
                                    ch.toString(), fontSize = 20.sp,
                                    fontWeight = if (given) FontWeight.Bold else FontWeight.Normal,
                                    color = when { i in bad && !given -> cs.error; given -> cs.onSurface; else -> cs.primary },
                                )
                            }
                        }
                    }
                }
            }
            // Number pad: big keys, a digit already placed nine times is dimmed.
            val canType = b.myTurn && sel >= 0 && s.givens[sel] == '0'
            for (row in listOf(listOf(1, 2, 3, 4, 5), listOf(6, 7, 8, 9, 0))) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    for (d in row) {
                        val done = d != 0 && s.grid.count { it == '0' + d } >= 9
                        val label = if (d == 0) "⌫" else "$d"
                        val mod = Modifier.weight(1f).heightIn(min = 56.dp).semantics { if (d == 0) contentDescription = "erase" }
                        // No inner padding: five keys per row leave ~60 dp each on a phone.
                        val pad = androidx.compose.foundation.layout.PaddingValues(0.dp)
                        if (done) OutlinedButton(onClick = { b.play(Move(cell = sel, digit = d)) }, enabled = canType, modifier = mod, contentPadding = pad) { Text(label, fontSize = 22.sp) }
                        else FilledTonalButton(onClick = { b.play(Move(cell = sel, digit = d)) }, enabled = canType, modifier = mod, contentPadding = pad) { Text(label, fontSize = 22.sp) }
                    }
                }
            }
            if (bad.isNotEmpty()) Text(stringResource(Res.string.game_sudoku_conflict), color = cs.error, style = MaterialTheme.typography.bodyMedium)
        }
    }

    @Composable
    private fun LevelPicker(b: Board<State, Move>) {
        Column(Modifier.fillMaxWidth().widthIn(max = 480.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(stringResource(Res.string.game_sudoku_pick), style = MaterialTheme.typography.titleMedium)
            listOf(Res.string.game_sudoku_easy, Res.string.game_sudoku_medium, Res.string.game_sudoku_hard).forEachIndexed { i, r ->
                FilledTonalButton(onClick = { b.play(Move(level = i)) }, enabled = b.myTurn, modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp)) {
                    Text(stringResource(r), fontSize = 18.sp)
                }
            }
        }
    }
}
