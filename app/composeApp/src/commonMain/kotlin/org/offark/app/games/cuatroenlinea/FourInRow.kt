package org.offark.app.games.cuatroenlinea

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import kotlin.random.Random
import kotlinx.serialization.Serializable
import org.offark.app.games.Board
import org.offark.app.games.GameDef
import org.offark.app.games.Rules
import org.offark.app.generated.resources.*

/** Cuatro en línea: drop discs in 7 columns × 6 rows; four in a row (any direction) wins. */
object FourInRow {
    const val COLS = 7
    const val ROWS = 6

    /** [cells]: 42 chars, row 0 (the bottom) first; '.', 'R' (seat 0) or 'Y' (seat 1). [last]: last cell played. */
    @Serializable
    data class State(val cells: String = ".".repeat(COLS * ROWS), val next: Int = 0, val last: Int = -1)

    @Serializable
    data class Move(val col: Int)

    fun mark(seat: Int) = if (seat == 0) 'R' else 'Y'

    /** Every line of four cells on the board. */
    val LINES: List<IntArray> = buildList {
        for (r in 0 until ROWS) for (c in 0 until COLS) {
            for ((dr, dc) in listOf(0 to 1, 1 to 0, 1 to 1, 1 to -1)) {
                val er = r + 3 * dr; val ec = c + 3 * dc
                if (er in 0 until ROWS && ec in 0 until COLS) add(IntArray(4) { k -> (r + k * dr) * COLS + c + k * dc })
            }
        }
    }

    fun line(cells: CharSequence): IntArray? = LINES.firstOrNull { l -> cells[l[0]] != '.' && l.all { cells[it] == cells[l[0]] } }

    /** The row a disc dropped in [col] lands on, or -1 if the column is full. */
    fun drop(cells: CharSequence, col: Int): Int {
        if (col !in 0 until COLS) return -1
        for (r in 0 until ROWS) if (cells[r * COLS + col] == '.') return r
        return -1
    }

    private fun dropIn(cells: CharArray, col: Int): Int {
        for (r in 0 until ROWS) if (cells[r * COLS + col] == '.') return r
        return -1
    }

    val rules = object : Rules<State, Move> {
        override val stateSerializer = State.serializer()
        override val moveSerializer = Move.serializer()
        override fun start(players: Int, rnd: Random) = State()
        override fun turn(s: State) = if (winners(s) == null) setOf(s.next) else emptySet()

        override fun apply(s: State, seat: Int, m: Move, rnd: Random): State? {
            if (seat != s.next || winners(s) != null) return null
            val r = drop(s.cells, m.col)
            if (r < 0) return null
            val i = r * COLS + m.col
            val c = s.cells.toCharArray().also { it[i] = mark(seat) }.concatToString()
            return State(c, 1 - seat, i)
        }

        override fun winners(s: State): List<Int>? {
            line(s.cells)?.let { return listOf(if (s.cells[it[0]] == 'R') 0 else 1) }
            return if ('.' !in s.cells) emptyList() else null
        }

        override fun ai(s: State, seat: Int, rnd: Random): Move? {
            if (seat != s.next || winners(s) != null) return null
            return Move(best(s.cells.toCharArray(), seat, rnd) ?: return null)
        }

        override fun anyMove(s: State, seat: Int, rnd: Random): Move? =
            if (seat != s.next) null else (0 until COLS).filter { drop(s.cells, it) >= 0 }.randomOrNull(rnd)?.let { Move(it) }

        override fun score(s: State, seat: Int): String = if (seat == 0) "🔴" else "🟡"
    }

    // ------------------------------------------------------------------ machine player
    private const val WIN = 100_000
    private const val INF = 1_000_000
    private const val DEPTH = 5
    private val ORDER = intArrayOf(3, 2, 4, 1, 5, 0, 6)

    /** Heuristic for [me]: open windows of 2 and 3, and the centre column. */
    private fun eval(cells: CharArray, me: Char): Int {
        val them = if (me == 'R') 'Y' else 'R'
        var sc = 0
        for (r in 0 until ROWS) {
            val c = cells[r * COLS + 3]
            if (c == me) sc += 3 else if (c == them) sc -= 3
        }
        for (l in LINES) {
            var mine = 0; var theirs = 0
            for (i in l) { val c = cells[i]; if (c == me) mine++ else if (c == them) theirs++ }
            if (theirs == 0) sc += when (mine) { 3 -> 5; 2 -> 2; else -> 0 }
            else if (mine == 0) sc -= when (theirs) { 3 -> 4; 2 -> 2; else -> 0 }
        }
        return sc
    }

    private fun negamax(cells: CharArray, seat: Int, depth: Int, alpha0: Int, beta: Int): Int {
        val me = mark(seat)
        var alpha = alpha0
        var any = false
        for (col in ORDER) {
            val r = dropIn(cells, col)
            if (r < 0) continue
            any = true
            val i = r * COLS + col
            cells[i] = me
            val sc = if (wins(cells, i)) WIN + depth
            else if (depth <= 1) -eval(cells, mark(1 - seat))
            else -negamax(cells, 1 - seat, depth - 1, -beta, -alpha)
            cells[i] = '.'
            if (sc > alpha) { alpha = sc; if (alpha >= beta) break }
        }
        return if (any) alpha else 0
    }

    /** Did the disc just put on [i] make four? */
    private fun wins(cells: CharArray, i: Int): Boolean {
        val c = cells[i]
        val r = i / COLS; val col = i % COLS
        for ((dr, dc) in listOf(0 to 1, 1 to 0, 1 to 1, 1 to -1)) {
            var n = 1
            var rr = r + dr; var cc = col + dc
            while (rr in 0 until ROWS && cc in 0 until COLS && cells[rr * COLS + cc] == c) { n++; rr += dr; cc += dc }
            rr = r - dr; cc = col - dc
            while (rr in 0 until ROWS && cc in 0 until COLS && cells[rr * COLS + cc] == c) { n++; rr -= dr; cc -= dc }
            if (n >= 4) return true
        }
        return false
    }

    private fun best(cells: CharArray, seat: Int, rnd: Random, margin: Int = 2): Int? {
        val cols = (0 until COLS).filter { dropIn(cells, it) >= 0 }
        if (cols.size <= 1) return cols.firstOrNull()
        val me = mark(seat)
        var best = -INF
        val scored = ArrayList<Pair<Int, Int>>()
        for (col in cols.shuffled(rnd)) {
            val i = dropIn(cells, col) * COLS + col
            cells[i] = me
            val floor = if (best == -INF) -INF else best - margin - 1
            val sc = if (wins(cells, i)) WIN + DEPTH else -negamax(cells, 1 - seat, DEPTH - 1, -INF, -floor)
            cells[i] = '.'
            scored += col to sc
            if (sc > best) best = sc
        }
        return scored.filter { it.second >= best - margin }.random(rnd).first
    }

    val def = GameDef(
        id = "cuatro-en-linea", emoji = "🟡", title = Res.string.game_cuatro, subtitle = Res.string.game_cuatro_sub,
        rules = rules, players = 2..2, help = Res.string.game_cuatro_help,
    ) { b -> BoardUi(b) }

    // ------------------------------------------------------------------ board
    private val RED = Color(0xFFD93A2B)
    private val YELLOW = Color(0xFFF2C12E)

    @Composable
    private fun BoardUi(b: Board<State, Move>) {
        val s = b.view
        val win = line(s.cells)
        val over = win != null || '.' !in s.cells
        val holes = MaterialTheme.colorScheme.surface
        val frame = MaterialTheme.colorScheme.primary
        val ring = MaterialTheme.colorScheme.onPrimary
        Row(
            Modifier.fillMaxWidth().widthIn(max = 480.dp).aspectRatio(COLS.toFloat() / ROWS)
                .clip(RoundedCornerShape(14.dp)).background(frame).padding(4.dp),
        ) {
            for (col in 0 until COLS) {
                val open = b.myTurn && !over && drop(s.cells, col) >= 0
                Column(
                    Modifier.weight(1f).fillMaxHeight().clip(RoundedCornerShape(10.dp))
                        .clickable(enabled = open) { b.play(Move(col)) }
                        .semantics { contentDescription = "${col + 1}" },
                    verticalArrangement = Arrangement.SpaceEvenly,
                ) {
                    for (row in ROWS - 1 downTo 0) {
                        val i = row * COLS + col
                        val c = s.cells[i]
                        val hit = win != null && i in win
                        Box(
                            Modifier.weight(1f).fillMaxWidth().padding(3.dp).aspectRatio(1f, matchHeightConstraintsFirst = true)
                                .background(
                                    when (c) { 'R' -> RED; 'Y' -> YELLOW; else -> holes },
                                    CircleShape,
                                )
                                .let { m ->
                                    when {
                                        hit -> m.border(4.dp, ring, CircleShape)
                                        i == s.last -> m.border(2.dp, ring.copy(alpha = 0.7f), CircleShape)
                                        else -> m
                                    }
                                },
                        ) { Box(Modifier.fillMaxSize()) }
                    }
                }
            }
        }
    }
}
