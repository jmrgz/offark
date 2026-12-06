package org.offark.app.games.cajas

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import kotlin.math.hypot
import kotlin.random.Random
import kotlinx.serialization.Serializable
import org.jetbrains.compose.resources.stringResource
import org.offark.app.games.Board
import org.offark.app.games.GameDef
import org.offark.app.games.Rules
import org.offark.app.games.seatName
import org.offark.app.generated.resources.*

/**
 * Puntos y cajas (dots and boxes), 2 to 4 players on a grid of 5×5 boxes. In turn, draw a line between
 * two neighbouring dots. Closing the fourth side of a box takes it and you draw again. Most boxes wins.
 */
object Cajas {
    const val R = 5
    const val C = 5
    /** Horizontal lines first (row 0..R, column 0..C-1), then vertical ones (row 0..R-1, column 0..C). */
    const val H = (R + 1) * C
    const val LINES = H + R * (C + 1)

    /** [lines]: '.' free, '1' drawn. [boxes]: '.' or the owner's seat digit. [last]: the last line drawn. */
    @Serializable
    data class State(
        val lines: String = ".".repeat(LINES),
        val boxes: String = ".".repeat(R * C),
        val next: Int = 0,
        val players: Int = 2,
        val last: Int = -1,
    )

    @Serializable
    data class Move(val line: Int)

    fun hLine(r: Int, c: Int) = r * C + c
    fun vLine(r: Int, c: Int) = H + r * (C + 1) + c
    fun sides(box: Int): List<Int> { val r = box / C; val c = box % C; return listOf(hLine(r, c), hLine(r + 1, c), vLine(r, c), vLine(r, c + 1)) }

    /** The one or two boxes next to [line]. */
    fun boxesOf(line: Int): List<Int> = if (line < H) {
        val r = line / C; val c = line % C
        listOfNotNull(if (r > 0) (r - 1) * C + c else null, if (r < R) r * C + c else null)
    } else {
        val k = line - H; val r = k / (C + 1); val c = k % (C + 1)
        listOfNotNull(if (c > 0) r * C + c - 1 else null, if (c < C) r * C + c else null)
    }

    private fun drawn(lines: CharArray, box: Int) = sides(box).count { lines[it] != '.' }

    fun boxCount(s: State, seat: Int) = s.boxes.count { it == '0' + seat }

    val rules = object : Rules<State, Move> {
        override val stateSerializer = State.serializer()
        override val moveSerializer = Move.serializer()
        override fun start(players: Int, rnd: Random) = State(players = players)
        override fun turn(s: State) = if (winners(s) == null) setOf(s.next) else emptySet()
        override fun apply(s: State, seat: Int, m: Move, rnd: Random): State? {
            if (seat != s.next || m.line !in 0 until LINES || s.lines[m.line] != '.') return null
            val lines = s.lines.toCharArray().also { it[m.line] = '1' }
            val boxes = s.boxes.toCharArray()
            var took = false
            for (b in boxesOf(m.line)) if (boxes[b] == '.' && drawn(lines, b) == 4) { boxes[b] = '0' + seat; took = true }
            return s.copy(
                lines = lines.concatToString(), boxes = boxes.concatToString(), last = m.line,
                next = if (took) seat else (seat + 1) % s.players,
            )
        }
        override fun winners(s: State): List<Int>? {
            if ('.' in s.boxes) return null
            val counts = (0 until s.players).map { boxCount(s, it) }
            val best = counts.max()
            val top = counts.indices.filter { counts[it] == best }
            return if (top.size == s.players) emptyList() else top
        }
        override fun ai(s: State, seat: Int, rnd: Random): Move? {
            val lines = s.lines.toCharArray()
            val free = lines.indices.filter { lines[it] == '.' }
            if (free.isEmpty()) return null
            // 1. Take a box when one is there.
            free.filter { l -> boxesOf(l).any { drawn(lines, it) == 3 } }.takeIf { it.isNotEmpty() }?.let { return Move(it.random(rnd)) }
            // 2. A line that gives no box away (no box left with three sides).
            free.filter { l -> boxesOf(l).all { drawn(lines, it) < 2 } }.takeIf { it.isNotEmpty() }?.let { return Move(it.random(rnd)) }
            // 3. Endgame: give away as few boxes as possible.
            val cost = free.associateWith { l -> givenAway(lines.copyOf().also { it[l] = '1' }) }
            val least = cost.values.min()
            return Move(free.filter { cost[it] == least }.random(rnd))
        }
        override fun score(s: State, seat: Int): String = "${boxCount(s, seat)}"
    }

    /** Boxes the next player can take in a row from [lines], taking greedily. */
    private fun givenAway(lines: CharArray): Int {
        var taken = 0
        while (true) {
            val b = (0 until R * C).firstOrNull { drawn(lines, it) == 3 } ?: return taken
            val l = sides(b).first { lines[it] == '.' }
            lines[l] = '1'
            taken += boxesOf(l).count { drawn(lines, it) == 4 }
        }
    }

    val def = GameDef(
        id = "puntos-y-cajas", emoji = "✏️", title = Res.string.game_cajas, subtitle = Res.string.game_cajas_sub,
        rules = rules, players = 2..4, help = Res.string.game_cajas_help,
    ) { b -> BoardUi(b) }

    @Composable
    fun seatColors(): List<Color> {
        val cs = MaterialTheme.colorScheme
        return listOf(cs.primary, cs.tertiary, cs.error, cs.secondary)
    }

    @Composable
    @OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
    private fun BoardUi(b: Board<State, Move>) {
        val s = b.view
        val cs = MaterialTheme.colorScheme
        val colors = seatColors()
        val you = stringResource(Res.string.games_you)
        val current = rememberUpdatedState(b)
        val lineColor = cs.onSurfaceVariant
        val ghost = cs.outlineVariant
        val dot = cs.onSurface
        val lastColor = cs.primary
        Column(Modifier.fillMaxWidth().widthIn(max = 480.dp), verticalArrangement = Arrangement.spacedBy(10.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            // Wraps: four names do not fit in one line on a phone.
            androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                for (i in 0 until s.players) Text(
                    "■ ${b.seatName(i, you)}", color = colors[i % colors.size],
                    style = MaterialTheme.typography.labelLarge, fontWeight = if (i == s.next) FontWeight.Bold else FontWeight.Normal,
                )
            }
            val desc = stringResource(Res.string.game_cajas_sub)
            Canvas(
                Modifier.fillMaxWidth().aspectRatio(1f).semantics { contentDescription = desc }
                    .pointerInput(Unit) {
                        detectTapGestures { p ->
                            val bb = current.value
                            if (!bb.myTurn) return@detectTapGestures
                            val cell = size.width / (C + 1f)
                            val m = cell / 2
                            var best = -1; var bestD = Float.MAX_VALUE
                            for (l in 0 until LINES) {
                                if (bb.view.lines[l] != '.') continue
                                val mid = if (l < H) Offset(m + (l % C + 0.5f) * cell, m + (l / C) * cell)
                                else { val k = l - H; Offset(m + (k % (C + 1)) * cell, m + (k / (C + 1) + 0.5f) * cell) }
                                val d = hypot(mid.x - p.x, mid.y - p.y)
                                if (d < bestD) { bestD = d; best = l }
                            }
                            if (best >= 0 && bestD < cell * 0.55f) bb.play(Move(best))
                        }
                    },
            ) {
                val cell = size.width / (C + 1f)
                val m = cell / 2
                fun dotAt(r: Int, c: Int) = Offset(m + c * cell, m + r * cell)
                for (bx in 0 until R * C) {
                    val o = s.boxes[bx]
                    if (o == '.') continue
                    val r = bx / C; val c = bx % C
                    val inset = cell * 0.1f
                    drawRoundRect(
                        colors[(o - '0') % colors.size].copy(alpha = 0.35f), topLeft = dotAt(r, c) + Offset(inset, inset),
                        size = Size(cell - 2 * inset, cell - 2 * inset), cornerRadius = CornerRadius(cell * 0.12f),
                    )
                }
                val w = cell * 0.08f
                for (l in 0 until LINES) {
                    val (a, z) = if (l < H) dotAt(l / C, l % C) to dotAt(l / C, l % C + 1)
                    else { val k = l - H; dotAt(k / (C + 1), k % (C + 1)) to dotAt(k / (C + 1) + 1, k % (C + 1)) }
                    if (s.lines[l] == '.') drawLine(ghost, a, z, strokeWidth = w * 0.25f, cap = StrokeCap.Round)
                    else drawLine(if (l == s.last) lastColor else lineColor, a, z, strokeWidth = if (l == s.last) w * 1.3f else w, cap = StrokeCap.Round)
                }
                for (r in 0..R) for (c in 0..C) drawCircle(dot, radius = cell * 0.09f, center = dotAt(r, c))
            }
            Text(stringResource(Res.string.game_cajas_tip), style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant)
        }
    }
}
