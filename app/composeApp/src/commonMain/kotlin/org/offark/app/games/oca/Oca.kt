package org.offark.app.games.oca

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.random.Random
import kotlinx.serialization.Serializable
import org.jetbrains.compose.resources.stringResource
import org.offark.app.games.Board
import org.offark.app.games.GameDef
import org.offark.app.games.Rules
import org.offark.app.games.isYou
import org.offark.app.games.seatName
import org.offark.app.games.dice.DieFace
import org.offark.app.generated.resources.*

/**
 * El juego de la oca, 2–6 players, one die. 63 squares and a start (0) on a spiral board; the garden (63) needs the exact
 * roll, the rest bounces back. Geese send you to the next goose and you roll again; bridges (6↔12) and dice
 * (26↔53) too. Inn 19: lose a turn. Well 31: wait until someone else falls in. Maze 42: back to 30. Jail
 * 52: lose two turns. Death 58: back to the start. After [MAX_ROLLS] rolls the most advanced player wins.
 */
object Oca {
    const val GOAL = 63
    const val MAX_ROLLS = 1500
    val OCAS = listOf(5, 9, 14, 18, 23, 27, 32, 36, 41, 45, 50, 54, 59)
    const val POSADA = 19; const val POZO = 31; const val LABERINTO = 42; const val CARCEL = 52; const val MUERTE = 58

    // What happened on the last roll.
    const val EV_NONE = 0; const val EV_OCA = 1; const val EV_PUENTE = 2; const val EV_POSADA = 3; const val EV_POZO = 4
    const val EV_LABERINTO = 5; const val EV_DADOS = 6; const val EV_CARCEL = 7; const val EV_MUERTE = 8; const val EV_WIN = 9

    @Serializable
    data class State(
        val pos: List<Int>,
        /** Turns each seat still loses (inn, jail). */
        val skip: List<Int>,
        /** The seat waiting in the well, or -1. */
        val well: Int = -1,
        val next: Int = 0,
        val lastSeat: Int = -1,
        val lastRoll: Int = 0,
        /** Where the roll landed before the square sent the piece on (shown when they differ). */
        val landed: Int = 0,
        val event: Int = EV_NONE,
        val bounced: Boolean = false,
        /** The seat that got out of the well thanks to the last roll, or -1. */
        val freed: Int = -1,
        val again: Boolean = false,
        val rolls: Int = 0,
        val finished: Boolean = false,
    ) {
        val n: Int get() = pos.size
    }

    /** One roll of the die (the only move). */
    @Serializable
    data class Move(val roll: Boolean = true)

    /** Where landing on [sq] sends you, the event, and whether you roll again. */
    fun jump(sq: Int): Triple<Int, Int, Boolean> = when {
        sq == GOAL -> Triple(GOAL, EV_WIN, false)
        sq == 59 -> Triple(GOAL, EV_WIN, false)
        sq in OCAS -> Triple(OCAS.first { it > sq }, EV_OCA, true)
        sq == 6 -> Triple(12, EV_PUENTE, true)
        sq == 12 -> Triple(6, EV_PUENTE, true)
        sq == 26 -> Triple(53, EV_DADOS, true)
        sq == 53 -> Triple(26, EV_DADOS, true)
        sq == POSADA -> Triple(sq, EV_POSADA, false)
        sq == POZO -> Triple(sq, EV_POZO, false)
        sq == LABERINTO -> Triple(30, EV_LABERINTO, false)
        sq == CARCEL -> Triple(sq, EV_CARCEL, false)
        sq == MUERTE -> Triple(0, EV_MUERTE, false)
        else -> Triple(sq, EV_NONE, false)
    }

    /** The square reached from [from] with [roll]: past 63 it bounces back. Second: it bounced. */
    fun advance(from: Int, roll: Int): Pair<Int, Boolean> {
        val t = from + roll
        return if (t > GOAL) (2 * GOAL - t) to true else t to false
    }

    /** The next seat to roll after [seat], spending lost turns; the one in the well waits. */
    private fun nextSeat(seat: Int, skip: MutableList<Int>, well: Int, n: Int): Int {
        var p = seat
        repeat(n * 4) {
            p = (p + 1) % n
            if (p == well) return@repeat
            if (skip[p] > 0) { skip[p]--; return@repeat }
            return p
        }
        return (seat + 1) % n
    }

    /** One step of the game (the rules apply it with a die; the tests give the roll). */
    fun roll(s: State, seat: Int, d: Int): State {
        val (t, bounced) = advance(s.pos[seat], d)
        val (to, ev, again) = jump(t)
        val pos = s.pos.toMutableList().also { it[seat] = to }
        val skip = s.skip.toMutableList()
        var well = s.well
        var freed = -1
        when (ev) {
            EV_POSADA -> skip[seat] = 1
            EV_CARCEL -> skip[seat] = 2
            EV_POZO -> { if (well >= 0 && well != seat) freed = well; well = seat }
        }
        val rolls = s.rolls + 1
        val base = s.copy(
            pos = pos, skip = skip, well = well, lastSeat = seat, lastRoll = d, landed = t, event = ev, bounced = bounced,
            freed = freed, again = again, rolls = rolls,
        )
        if (ev == EV_WIN || rolls >= MAX_ROLLS) return base.copy(finished = true, again = false)
        val next = if (again) seat else nextSeat(seat, skip, well, s.n)
        return base.copy(next = next, skip = skip)
    }

    val rules = object : Rules<State, Move> {
        override val stateSerializer = State.serializer()
        override val moveSerializer = Move.serializer()

        override fun start(players: Int, rnd: Random): State {
            val n = players.coerceIn(2, 6)
            return State(pos = List(n) { 0 }, skip = List(n) { 0 })
        }

        override fun turn(s: State) = if (s.finished) emptySet() else setOf(s.next)

        override fun apply(s: State, seat: Int, m: Move, rnd: Random): State? {
            if (s.finished || seat != s.next) return null
            return roll(s, seat, rnd.nextInt(1, 7))
        }

        override fun winners(s: State): List<Int>? {
            if (!s.finished) return null
            val best = s.pos.max()
            val top = s.pos.indices.filter { s.pos[it] == best }
            return if (top.size == s.n) emptyList() else top
        }

        override fun ai(s: State, seat: Int, rnd: Random): Move? = if (s.finished || seat != s.next) null else Move()

        override fun score(s: State, seat: Int): String = s.pos[seat].toString()
    }

    val def = GameDef(
        id = "oca", emoji = "🪿", title = Res.string.game_oca, subtitle = Res.string.game_oca_sub,
        rules = rules, players = 2..6, help = Res.string.game_oca_help,
    ) { b -> BoardUi(b) }

    /** Player colours: fixed, with a dark ring so they read on light and dark squares. */
    val COLORS = listOf(
        Color(0xFFE53935), Color(0xFF1E88E5), Color(0xFF43A047), Color(0xFFFFB300), Color(0xFF8E24AA), Color(0xFF00897B),
    )

    fun icon(sq: Int): String = when {
        sq == 0 -> "🏁"
        sq == GOAL -> "🌸"
        sq in OCAS -> "🪿"
        sq == 6 || sq == 12 -> "🌉"
        sq == 26 || sq == 53 -> "🎲"
        sq == POSADA -> "🏨"
        sq == POZO -> "🕳️"
        sq == LABERINTO -> "🌀"
        sq == CARCEL -> "⛓️"
        sq == MUERTE -> "💀"
        else -> ""
    }

    @Composable
    private fun Token(seat: Int, size: androidx.compose.ui.unit.Dp) {
        Box(Modifier.size(size).clip(CircleShape).background(COLORS[seat % COLORS.size]).border(1.5.dp, Color(0xCC000000), CircleShape))
    }

    /** The board is [SIDE] x [SIDE] squares. */
    const val SIDE = 8

    /**
     * Grid cell (row, column; row 0 on top) of each square 0..63: a square spiral like a printed board, from
     * the start in the bottom left corner, counter-clockwise and inwards, to the garden (63) in the middle.
     */
    val SPIRAL: List<Pair<Int, Int>> = buildList {
        var top = 0; var bottom = SIDE - 1; var left = 0; var right = SIDE - 1
        while (top <= bottom && left <= right) {
            for (c in left..right) add(bottom to c)
            bottom--
            for (r in bottom downTo top) add(r to right)
            right--
            if (top <= bottom) { for (c in right downTo left) add(top to c); top++ }
            if (left <= right) { for (r in top..bottom) add(r to left); left++ }
        }
    }

    /** The square drawn at each grid cell ([SPIRAL] inverted). */
    private val GRID: List<List<Int>> = List(SIDE) { r -> List(SIDE) { c -> SPIRAL.indexOf(r to c) } }

    @OptIn(ExperimentalLayoutApi::class)
    @Composable
    private fun BoardUi(b: Board<State, Move>) {
        val v = b.view
        val cs = MaterialTheme.colorScheme
        val you = stringResource(Res.string.games_you)
        fun name(seat: Int) = b.seatName(seat, you)
        Column(
            Modifier.fillMaxWidth().widthIn(max = 480.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            // Who is where.
            FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                for (p in 0 until v.n) Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Token(p, 16.dp)
                    val extra = when {
                        p == v.well -> " 🕳️"
                        v.skip[p] > 0 -> " ⏸${v.skip[p]}"
                        else -> ""
                    }
                    Text(name(p) + extra, style = MaterialTheme.typography.bodyMedium)
                }
            }
            // The board: a spiral from the start (bottom left) to the garden in the middle. Thick walls part
            // the turns of the spiral, so the way from one square to the next is easy to follow.
            val gap = 3.dp
            val wall = cs.onSurfaceVariant
            Box(Modifier.fillMaxWidth().aspectRatio(1f).clip(RoundedCornerShape(12.dp)).background(cs.surfaceContainerLow).padding(gap)) {
                Column(Modifier.matchParentSize(), verticalArrangement = Arrangement.spacedBy(gap)) {
                    for (r in 0 until SIDE) Row(Modifier.weight(1f).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(gap)) {
                        for (c in 0 until SIDE) Cell(GRID[r][c], v)
                    }
                }
                Canvas(Modifier.matchParentSize()) {
                    val g = gap.toPx()
                    val cell = (size.width - (SIDE - 1) * g) / SIDE
                    val stroke = g
                    fun edge(k: Int) = (k + 1) * cell + k * g + g / 2
                    fun start(k: Int) = k * (cell + g)
                    for (r in 0 until SIDE) for (c in 0 until SIDE) {
                        val sq = GRID[r][c]
                        // A wall between neighbours that do not follow each other on the way.
                        if (c + 1 < SIDE && kotlin.math.abs(GRID[r][c + 1] - sq) != 1) {
                            val x = edge(c)
                            drawLine(wall, Offset(x, start(r) - g / 2), Offset(x, start(r) + cell + g / 2), strokeWidth = stroke, cap = StrokeCap.Round)
                        }
                        if (r + 1 < SIDE && kotlin.math.abs(GRID[r + 1][c] - sq) != 1) {
                            val y = edge(r)
                            drawLine(wall, Offset(start(c) - g / 2, y), Offset(start(c) + cell + g / 2, y), strokeWidth = stroke, cap = StrokeCap.Round)
                        }
                    }
                }
            }
            if (v.lastSeat >= 0) Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                DieFace(v.lastRoll, size = 44.dp)
                Column(Modifier.widthIn(max = 380.dp)) {
                    val mine = b.isYou(v.lastSeat)
                    Text(
                        if (mine) stringResource(Res.string.game_oca_rolled_you, v.lastRoll) else stringResource(Res.string.game_oca_rolled, name(v.lastSeat), v.lastRoll),
                        style = MaterialTheme.typography.titleSmall,
                    )
                    if (v.bounced) Text(stringResource(if (mine) Res.string.game_oca_bounce_you else Res.string.game_oca_bounce, v.landed), style = MaterialTheme.typography.bodyMedium)
                    eventText(v.event, mine)?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = cs.primary) }
                    if (v.freed >= 0) Text(
                        if (b.isYou(v.freed)) stringResource(Res.string.game_oca_freed_you) else stringResource(Res.string.game_oca_freed, name(v.freed)),
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    if (v.again && !v.finished) Text(stringResource(if (mine) Res.string.game_oca_again_you else Res.string.game_oca_again), style = MaterialTheme.typography.bodyMedium, color = cs.primary)
                    if (v.finished && v.event != EV_WIN) Text(stringResource(Res.string.game_oca_limit), style = MaterialTheme.typography.bodyMedium)
                }
            }
            if (b.myTurn) Button(onClick = { b.play(Move()) }, modifier = Modifier.heightIn(min = 48.dp)) {
                Text(stringResource(Res.string.game_oca_roll))
            }
        }
    }

    /** What the square did; [mine]: it happened to this phone's player (second person). */
    @Composable
    private fun eventText(ev: Int, mine: Boolean): String? = when (ev) {
        EV_OCA -> stringResource(Res.string.game_oca_ev_oca)
        EV_PUENTE -> stringResource(Res.string.game_oca_ev_puente)
        EV_POSADA -> stringResource(if (mine) Res.string.game_oca_ev_posada_you else Res.string.game_oca_ev_posada)
        EV_POZO -> stringResource(if (mine) Res.string.game_oca_ev_pozo_you else Res.string.game_oca_ev_pozo)
        EV_LABERINTO -> stringResource(if (mine) Res.string.game_oca_ev_laberinto_you else Res.string.game_oca_ev_laberinto)
        EV_DADOS -> stringResource(Res.string.game_oca_ev_dados)
        EV_CARCEL -> stringResource(if (mine) Res.string.game_oca_ev_carcel_you else Res.string.game_oca_ev_carcel)
        EV_MUERTE -> stringResource(Res.string.game_oca_ev_muerte)
        EV_WIN -> stringResource(if (mine) Res.string.game_oca_ev_win_you else Res.string.game_oca_ev_win)
        else -> null
    }

    /** One square: its number top left (always readable), its picture top right, the pieces below. */
    @Composable
    private fun androidx.compose.foundation.layout.RowScope.Cell(sq: Int, v: State) {
        val cs = MaterialTheme.colorScheme
        val (bg, fg) = when {
            sq == 0 || sq == GOAL -> cs.primaryContainer to cs.onPrimaryContainer
            sq in OCAS -> cs.tertiaryContainer to cs.onTertiaryContainer
            sq == MUERTE || sq == POZO || sq == CARCEL || sq == LABERINTO -> cs.errorContainer to cs.onErrorContainer
            icon(sq).isNotEmpty() -> cs.secondaryContainer to cs.onSecondaryContainer
            sq % 2 == 0 -> cs.surfaceContainerHighest to cs.onSurfaceVariant
            else -> cs.surfaceContainerHigh to cs.onSurfaceVariant
        }
        val here = (0 until v.n).filter { v.pos[it] == sq }
        Box(
            Modifier.weight(1f).fillMaxHeight().clip(RoundedCornerShape(5.dp)).background(bg)
                .semantics { contentDescription = "$sq ${icon(sq)}" },
        ) {
            Text(
                "$sq", fontSize = 10.sp, lineHeight = 11.sp, fontWeight = FontWeight.Bold, color = fg,
                modifier = Modifier.align(Alignment.TopStart).padding(start = 2.dp, top = 1.dp),
            )
            val ic = icon(sq)
            if (ic.isNotEmpty()) Text(
                ic, fontSize = 12.sp, lineHeight = 14.sp, textAlign = TextAlign.Center,
                modifier = Modifier.align(Alignment.TopEnd).padding(end = 1.dp),
            )
            if (here.isNotEmpty()) Column(
                Modifier.align(Alignment.BottomCenter).padding(bottom = 2.dp),
                horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(1.dp),
            ) {
                val size = if (here.size > 3) 11.dp else 13.dp
                for (row in here.chunked(3)) Row(horizontalArrangement = Arrangement.spacedBy(1.dp)) { for (p in row) Token(p, size) }
            }
        }
    }
}
