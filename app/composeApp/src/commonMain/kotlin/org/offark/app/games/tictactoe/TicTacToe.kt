package org.offark.app.games.tictactoe

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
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
import org.offark.app.games.Board
import org.offark.app.games.GameDef
import org.offark.app.games.Rules
import org.offark.app.generated.resources.*

/** Tres en raya: the reference game for docs/JUEGOS.md (rules, machine player and board in one file). */
object TicTacToe {
    /** [cells]: 9 chars, '.', 'X' (seat 0) or 'O' (seat 1). */
    @Serializable
    data class State(val cells: String = ".........", val next: Int = 0)

    @Serializable
    data class Move(val cell: Int)

    private val LINES = listOf(
        listOf(0, 1, 2), listOf(3, 4, 5), listOf(6, 7, 8), listOf(0, 3, 6), listOf(1, 4, 7), listOf(2, 5, 8), listOf(0, 4, 8), listOf(2, 4, 6),
    )

    fun mark(seat: Int) = if (seat == 0) 'X' else 'O'

    fun line(cells: String): List<Int>? = LINES.firstOrNull { l -> cells[l[0]] != '.' && l.all { cells[it] == cells[l[0]] } }

    val rules = object : Rules<State, Move> {
        override val stateSerializer = State.serializer()
        override val moveSerializer = Move.serializer()
        override fun start(players: Int, rnd: Random) = State()
        override fun turn(s: State) = if (winners(s) == null) setOf(s.next) else emptySet()
        override fun apply(s: State, seat: Int, m: Move, rnd: Random): State? {
            if (seat != s.next || m.cell !in 0..8 || s.cells[m.cell] != '.' || winners(s) != null) return null
            val c = s.cells.toCharArray().also { it[m.cell] = mark(seat) }.concatToString()
            return State(c, 1 - seat)
        }
        override fun winners(s: State): List<Int>? {
            line(s.cells)?.let { return listOf(if (s.cells[it[0]] == 'X') 0 else 1) }
            return if ('.' !in s.cells) emptyList() else null
        }
        override fun ai(s: State, seat: Int, rnd: Random): Move? {
            val free = s.cells.indices.filter { s.cells[it] == '.' }
            if (free.isEmpty()) return null
            // A little human: one move in five is random, so it can be beaten.
            if (rnd.nextInt(5) == 0) return Move(free.random(rnd))
            return Move(free.maxBy { c -> -negamax(s.cells.replaceAt(c, mark(seat)), 1 - seat) * 10 + rnd.nextInt(3) })
        }
    }

    private fun String.replaceAt(i: Int, c: Char) = toCharArray().also { it[i] = c }.concatToString()

    /** Score for [seat] to move: 1 win, 0 draw, -1 loss. */
    private fun negamax(cells: String, seat: Int): Int {
        line(cells)?.let { return if (cells[it[0]] == mark(seat)) 1 else -1 }
        if ('.' !in cells) return 0
        return cells.indices.filter { cells[it] == '.' }.maxOf { -negamax(cells.replaceAt(it, mark(seat)), 1 - seat) }
    }

    val def = GameDef(
        id = "tres-en-raya", emoji = "⭕", title = Res.string.game_ttt, subtitle = Res.string.game_ttt_sub,
        rules = rules, players = 2..2, help = Res.string.game_ttt_help,
    ) { b -> BoardUi(b) }

    @Composable
    private fun BoardUi(b: Board<State, Move>) {
        val win = line(b.view.cells)
        Column(
            Modifier.fillMaxWidth().widthIn(max = 420.dp).aspectRatio(1f),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            for (r in 0..2) Row(Modifier.weight(1f).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                for (c in 0..2) {
                    val i = r * 3 + c
                    val ch = b.view.cells[i]
                    val hit = win != null && i in win
                    Box(
                        Modifier.weight(1f).aspectRatio(1f).clip(RoundedCornerShape(12.dp))
                            .background(if (hit) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerHigh)
                            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(12.dp))
                            .clickable(enabled = b.myTurn && ch == '.') { b.play(Move(i)) }
                            .semantics { contentDescription = "${r + 1},${c + 1}: ${if (ch == '.') "-" else ch}" },
                        contentAlignment = Alignment.Center,
                    ) {
                        if (ch != '.') Text(
                            if (ch == 'X') "✕" else "◯", fontSize = 44.sp, fontWeight = FontWeight.Bold,
                            color = if (ch == 'X') MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.tertiary,
                        )
                    }
                }
            }
        }
    }
}
