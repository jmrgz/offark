package org.offark.app.games.parejas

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
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.random.Random
import kotlinx.serialization.Serializable
import org.offark.app.games.Board
import org.offark.app.games.GameDef
import org.offark.app.games.Rules
import org.offark.app.generated.resources.*

/**
 * Parejas (memory) for 1 to 4 players. Turn over two tiles: a pair is yours and you go again; if not,
 * they stay face up until the next player turns a tile, and the turn passes. Most pairs wins.
 */
object Parejas {
    /** Survival things, one per pair. */
    val ICONS = listOf("🔦", "🧭", "⛺", "🔥", "💧", "🩹", "🔋", "🔪", "🗺️", "🎒", "🧤", "📻")
    const val COLS = 4
    const val HIDDEN = -1

    /**
     * [tiles]: the icon of each tile ([HIDDEN] in a view when it is face down). [owner]: seat that found it,
     * -1 still on the table. [up]: tiles face up and not yet taken (0, 1 or 2; two = a miss being shown).
     * [seenAt]: the flip number when each tile was last face up, for the machine's memory; [flips] counts flips.
     */
    @Serializable
    data class State(
        val tiles: List<Int>,
        val owner: List<Int>,
        val up: List<Int> = emptyList(),
        val next: Int = 0,
        val players: Int = 1,
        val seenAt: List<Int> = emptyList(),
        val flips: Int = 0,
    )

    @Serializable
    data class Move(val tile: Int)

    fun pairs(s: State, seat: Int) = s.owner.count { it == seat } / 2

    /** A tile the player may turn: still on the table and face down (a miss on show counts as face down). */
    private fun turnable(s: State, i: Int) = s.owner[i] == -1 && (i !in s.up || s.up.size == 2)

    val rules = object : Rules<State, Move> {
        override val stateSerializer = State.serializer()
        override val moveSerializer = Move.serializer()
        override fun start(players: Int, rnd: Random): State {
            val tiles = (ICONS.indices + ICONS.indices).shuffled(rnd)
            return State(tiles, List(tiles.size) { -1 }, players = players, seenAt = List(tiles.size) { -1 })
        }
        override fun turn(s: State) = if (winners(s) == null) setOf(s.next) else emptySet()
        override fun apply(s: State, seat: Int, m: Move, rnd: Random): State? {
            if (seat != s.next || winners(s) != null || m.tile !in s.tiles.indices || !turnable(s, m.tile)) return null
            val up = (if (s.up.size == 2) emptyList() else s.up) + m.tile
            val seen = s.seenAt.toMutableList().also { it[m.tile] = s.flips }
            val base = s.copy(up = up, seenAt = seen, flips = s.flips + 1)
            if (up.size < 2) return base
            val (a, b) = up
            return if (s.tiles[a] == s.tiles[b]) {
                base.copy(owner = s.owner.toMutableList().also { it[a] = seat; it[b] = seat }, up = emptyList())
            } else base.copy(next = (seat + 1) % s.players)
        }
        override fun winners(s: State): List<Int>? {
            if (s.owner.any { it == -1 }) return null
            val counts = (0 until s.players).map { pairs(s, it) }
            val best = counts.max()
            val top = counts.indices.filter { counts[it] == best }
            return if (s.players > 1 && top.size == s.players) emptyList() else top
        }
        override fun view(s: State, seat: Int): State =
            s.copy(tiles = s.tiles.indices.map { if (s.owner[it] != -1 || it in s.up) s.tiles[it] else HIDDEN })
        override fun ai(s: State, seat: Int, rnd: Random): Move? {
            val free = s.tiles.indices.filter { turnable(s, it) }
            if (free.isEmpty()) return null
            // Imperfect memory: recent tiles are usually remembered, old ones often forgotten.
            fun remembers(i: Int): Boolean {
                if (s.seenAt[i] < 0) return false
                val age = s.flips - s.seenAt[i]
                val p = when { age <= 3 -> 0.9; age <= 8 -> 0.6; else -> 0.3 }
                return rnd.nextDouble() < p
            }
            val known = free.filter { s.seenAt[it] >= 0 && remembers(it) }
            val first = s.up.singleOrNull()
            if (first != null) {
                known.firstOrNull { it != first && s.tiles[it] == s.tiles[first] }?.let { return Move(it) }
                val unseen = free.filter { it != first && s.seenAt[it] < 0 }
                return Move((unseen.ifEmpty { free.filter { it != first } }).random(rnd))
            }
            // A remembered pair: take it.
            known.groupBy { s.tiles[it] }.values.firstOrNull { it.size >= 2 }?.let { return Move(it[0]) }
            val unseen = free.filter { s.seenAt[it] < 0 }
            return Move(unseen.ifEmpty { free }.random(rnd))
        }
        /** A miss stays on show a little longer before the machine turns the next tile. */
        override fun aiPause(s: State): Long = if (s.up.size == 2) 1300 else 0
        override fun score(s: State, seat: Int): String = "${pairs(s, seat)}"
    }

    val def = GameDef(
        id = "parejas", emoji = "🃏", title = Res.string.game_parejas, subtitle = Res.string.game_parejas_sub,
        rules = rules, players = 1..4, help = Res.string.game_parejas_help,
    ) { b -> BoardUi(b) }

    @Composable
    private fun BoardUi(b: Board<State, Move>) {
        val s = b.view
        val cs = MaterialTheme.colorScheme
        val miss = s.up.size == 2
        Column(Modifier.fillMaxWidth().widthIn(max = 480.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            for (r in 0 until s.tiles.size / COLS) Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                for (c in 0 until COLS) {
                    val i = r * COLS + c
                    val icon = s.tiles[i]
                    val taken = s.owner[i] != -1
                    val faceUp = icon != HIDDEN
                    Box(
                        Modifier.weight(1f).aspectRatio(1f).clip(RoundedCornerShape(12.dp))
                            .background(
                                when {
                                    taken -> cs.surfaceContainerLow
                                    faceUp && miss -> cs.errorContainer
                                    faceUp -> cs.secondaryContainer
                                    else -> cs.primary
                                },
                            )
                            .border(1.dp, cs.outlineVariant, RoundedCornerShape(12.dp))
                            .clickable(enabled = b.myTurn && !taken && (!faceUp || miss)) { b.play(Move(i)) }
                            .semantics { contentDescription = if (faceUp) ICONS.getOrElse(icon) { "?" } else "?" },
                        contentAlignment = Alignment.Center,
                    ) {
                        if (faceUp) Text(ICONS.getOrElse(icon) { "?" }, fontSize = 36.sp, modifier = if (taken) Modifier.alpha(0.5f) else Modifier)
                        else Text("?", fontSize = 28.sp, color = cs.onPrimary)
                    }
                }
            }
        }
    }
}
