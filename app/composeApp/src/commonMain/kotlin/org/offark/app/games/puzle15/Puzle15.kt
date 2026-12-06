package org.offark.app.games.puzle15

import androidx.compose.foundation.background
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
import kotlin.math.abs
import kotlin.random.Random
import kotlinx.serialization.Serializable
import org.offark.app.games.Board
import org.offark.app.games.GameDef
import org.offark.app.games.Rules
import org.offark.app.generated.resources.*

/**
 * Puzle 15 (sliding puzzle) for one player. Shuffled by sliding from the solved board, so it is always
 * solvable. [State.path] keeps the way back (the hole's earlier places, straight back-and-forth steps
 * cancelled), which gives the tests a sure way to finish.
 */
object Puzle15 {
    const val N = 4
    val SOLVED = (1 until N * N).toList() + 0
    private const val SHUFFLE_STEPS = 400

    /** [tiles]: 16 numbers row by row, 0 = the hole. */
    @Serializable
    data class State(val tiles: List<Int> = SOLVED, val moves: Int = 0, val path: List<Int> = emptyList())

    /** Tap a tile in the hole's row or column: it and those between slide into the hole. */
    @Serializable
    data class Move(val cell: Int)

    private fun adjacent(a: Int, b: Int) = (a / N == b / N && abs(a - b) == 1) || (a % N == b % N && abs(a - b) == N)

    /** Moves the hole to the next cell [to] (adjacent). */
    private fun step(tiles: MutableList<Int>, path: MutableList<Int>, to: Int) {
        val hole = tiles.indexOf(0)
        tiles[hole] = tiles[to]; tiles[to] = 0
        if (path.lastOrNull() == to) path.removeAt(path.size - 1) else path.add(hole)
    }

    fun shuffle(rnd: Random): State {
        val tiles = SOLVED.toMutableList()
        val path = mutableListOf<Int>()
        var prev = -1
        var steps = 0
        while (steps < SHUFFLE_STEPS || tiles == SOLVED) {
            val hole = tiles.indexOf(0)
            val options = (0 until N * N).filter { adjacent(it, hole) && it != prev }
            val to = options.random(rnd)
            step(tiles, path, to)
            prev = hole
            steps++
        }
        return State(tiles, 0, path)
    }

    /** Standard check: a 4×4 board is solvable when inversions + the hole's row from the bottom is odd. */
    fun solvable(tiles: List<Int>): Boolean {
        val t = tiles.filter { it != 0 }
        var inv = 0
        for (i in t.indices) for (j in i + 1 until t.size) if (t[i] > t[j]) inv++
        val rowFromBottom = N - tiles.indexOf(0) / N
        return (inv + rowFromBottom) % 2 == 1
    }

    val rules = object : Rules<State, Move> {
        override val stateSerializer = State.serializer()
        override val moveSerializer = Move.serializer()
        override fun start(players: Int, rnd: Random) = shuffle(rnd)
        override fun turn(s: State) = if (winners(s) == null) setOf(0) else emptySet()
        override fun apply(s: State, seat: Int, m: Move, rnd: Random): State? {
            if (seat != 0 || winners(s) != null || m.cell !in 0 until N * N) return null
            val hole = s.tiles.indexOf(0)
            if (m.cell == hole || (m.cell / N != hole / N && m.cell % N != hole % N)) return null
            val tiles = s.tiles.toMutableList()
            val path = s.path.toMutableList()
            val dir = if (m.cell / N == hole / N) (if (m.cell > hole) 1 else -1) else (if (m.cell > hole) N else -N)
            var moved = 0
            var h = hole
            while (h != m.cell) { step(tiles, path, h + dir); h += dir; moved++ }
            return State(tiles, s.moves + moved, path)
        }
        override fun winners(s: State): List<Int>? = if (s.tiles == SOLVED) listOf(0) else null
        override fun anyMove(s: State, seat: Int, rnd: Random): Move? = s.path.lastOrNull()?.let { Move(it) }
        override fun score(s: State, seat: Int): String = "⇄ ${s.moves}"
    }

    val def = GameDef(
        id = "puzle-15", emoji = "🧩", title = Res.string.game_puzle15, subtitle = Res.string.game_puzle15_sub,
        rules = rules, players = 1..1, help = Res.string.game_puzle15_help,
    ) { b -> BoardUi(b) }

    @Composable
    private fun BoardUi(b: Board<State, Move>) {
        val s = b.view
        val cs = MaterialTheme.colorScheme
        val hole = s.tiles.indexOf(0)
        Column(
            Modifier.fillMaxWidth().widthIn(max = 480.dp).aspectRatio(1f).clip(RoundedCornerShape(12.dp)).background(cs.surfaceContainer),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            for (r in 0 until N) Row(Modifier.weight(1f).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                for (c in 0 until N) {
                    val i = r * N + c
                    val t = s.tiles[i]
                    val inLine = i / N == hole / N || i % N == hole % N
                    Box(
                        Modifier.weight(1f).aspectRatio(1f).clip(RoundedCornerShape(10.dp))
                            .background(
                                when {
                                    t == 0 -> cs.surfaceContainer
                                    t == SOLVED[i] -> cs.primaryContainer
                                    else -> cs.secondaryContainer
                                },
                            )
                            .clickable(enabled = b.myTurn && t != 0 && inLine) { b.play(Move(i)) }
                            .semantics { contentDescription = if (t == 0) "-" else "$t" },
                        contentAlignment = Alignment.Center,
                    ) {
                        if (t != 0) Text(
                            "$t", fontSize = 28.sp, fontWeight = FontWeight.Bold,
                            color = if (t == SOLVED[i]) cs.onPrimaryContainer else cs.onSecondaryContainer,
                        )
                    }
                }
            }
        }
    }
}
