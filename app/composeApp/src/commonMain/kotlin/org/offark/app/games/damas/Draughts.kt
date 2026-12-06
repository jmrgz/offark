package org.offark.app.games.damas

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import kotlin.random.Random
import kotlinx.serialization.Serializable
import org.jetbrains.compose.resources.stringResource
import org.offark.app.games.Board
import org.offark.app.games.GameDef
import org.offark.app.games.Rules
import org.offark.app.generated.resources.*

/**
 * Damas (Spanish draughts): men move and capture diagonally forward only, kings ("damas") fly any
 * distance, capturing is mandatory and the sequence that takes the most pieces must be played.
 */
object Draughts {
    /** Played on the dark squares: (row + column) odd. Row 0 is the bottom, seat 0's side. */
    fun playable(sq: Int) = ((sq shr 3) + (sq and 7)) % 2 == 1

    val START: String = CharArray(64) { i -> if (!playable(i)) '.' else if (i < 24) 'w' else if (i >= 40) 'b' else '.' }.concatToString()

    /** Plies with no capture before the game is a draw (40 moves each). */
    const val QUIET_LIMIT = 80

    /**
     * [cells]: 64 chars, row 0 (seat 0's back row) first; 'w'/'W' man/king of seat 0 (light pieces, who
     * start), 'b'/'B' of seat 1. [quiet]: plies since the last capture. [last]: the path last played.
     */
    @Serializable
    data class State(val cells: String = START, val next: Int = 0, val quiet: Int = 0, val last: List<Int>? = null)

    /** The full path of the piece: from, every landing square, to. */
    @Serializable
    data class Move(val path: List<Int>)

    private fun own(c: Char, seat: Int) = if (seat == 0) c == 'w' || c == 'W' else c == 'b' || c == 'B'
    private fun enemy(c: Char, seat: Int) = c != '.' && !own(c, seat)

    class Legal(val paths: List<List<Int>>, val captures: Int)

    /** The legal moves of [seat]: if anything can be captured, only the sequences that capture the most. */
    fun legal(cells: CharArray, seat: Int): Legal {
        val fwd = if (seat == 0) 1 else -1
        val caps = ArrayList<List<Int>>()
        var best = 0
        for (sq in 0 until 64) {
            val c = cells[sq]
            if (!own(c, seat)) continue
            val king = c.isUpperCase()
            cells[sq] = '.' // the piece leaves its square: it may cross it again
            fun dfs(at: Int, path: List<Int>, taken: Set<Int>) {
                var more = false
                val r = at shr 3
                val f = at and 7
                if (!king) {
                    for (df in intArrayOf(-1, 1)) {
                        val mr = r + fwd; val mf = f + df; val lr = r + 2 * fwd; val lf = f + 2 * df
                        if (lr !in 0..7 || lf !in 0..7) continue
                        val mid = mr * 8 + mf; val land = lr * 8 + lf
                        if (enemy(cells[mid], seat) && mid !in taken && cells[land] == '.') {
                            more = true
                            dfs(land, path + land, taken + mid)
                        }
                    }
                } else {
                    for ((dr, df) in DIAG) {
                        var rr = r + dr; var ff = f + df
                        while (rr in 0..7 && ff in 0..7 && cells[rr * 8 + ff] == '.') { rr += dr; ff += df }
                        if (rr !in 0..7 || ff !in 0..7) continue
                        val mid = rr * 8 + ff
                        if (!enemy(cells[mid], seat) || mid in taken) continue
                        rr += dr; ff += df
                        while (rr in 0..7 && ff in 0..7 && cells[rr * 8 + ff] == '.') {
                            more = true
                            dfs(rr * 8 + ff, path + (rr * 8 + ff), taken + mid)
                            rr += dr; ff += df
                        }
                    }
                }
                if (!more && taken.isNotEmpty()) {
                    if (taken.size > best) { best = taken.size; caps.clear() }
                    if (taken.size == best) caps += path
                }
            }
            dfs(sq, listOf(sq), emptySet())
            cells[sq] = c
        }
        if (best > 0) {
            // Spanish rule of quality: among the captures that take the most, those that take the most kings.
            val all = caps.distinct()
            val kings = all.map { p -> taken(cells, p).count { cells[it].isUpperCase() } }
            val most = kings.max()
            return Legal(all.filterIndexed { i, _ -> kings[i] == most }, best)
        }
        val steps = ArrayList<List<Int>>()
        for (sq in 0 until 64) {
            val c = cells[sq]
            if (!own(c, seat)) continue
            val r = sq shr 3
            val f = sq and 7
            if (c.isUpperCase()) {
                for ((dr, df) in DIAG) {
                    var rr = r + dr; var ff = f + df
                    while (rr in 0..7 && ff in 0..7 && cells[rr * 8 + ff] == '.') { steps += listOf(sq, rr * 8 + ff); rr += dr; ff += df }
                }
            } else {
                for (df in intArrayOf(-1, 1)) {
                    val rr = r + fwd; val ff = f + df
                    if (rr in 0..7 && ff in 0..7 && cells[rr * 8 + ff] == '.') steps += listOf(sq, rr * 8 + ff)
                }
            }
        }
        return Legal(steps, 0)
    }

    private val DIAG = listOf(1 to 1, 1 to -1, -1 to 1, -1 to -1)

    /** Squares of the pieces a path takes. */
    fun taken(cells: CharArray, path: List<Int>): List<Int> {
        val out = ArrayList<Int>()
        for (i in 0 until path.size - 1) {
            val a = path[i]; val b = path[i + 1]
            val dr = if ((b shr 3) > (a shr 3)) 1 else -1
            val df = if ((b and 7) > (a and 7)) 1 else -1
            var r = (a shr 3) + dr; var f = (a and 7) + df
            while (r * 8 + f != b) {
                if (cells[r * 8 + f] != '.' && r * 8 + f != path[0]) out += r * 8 + f
                r += dr; f += df
            }
        }
        return out
    }

    /** Plays [path] on [cells] (already checked as legal); returns the number of pieces taken. */
    private fun play(cells: CharArray, path: List<Int>): Int {
        val from = path.first()
        val to = path.last()
        val piece = cells[from]
        val t = taken(cells, path)
        cells[from] = '.'
        for (x in t) cells[x] = '.'
        val lastRow = if (piece == 'w') 7 else if (piece == 'b') 0 else -1
        cells[to] = if ((to shr 3) == lastRow) piece.uppercaseChar() else piece
        return t.size
    }

    /** Cached: the header and the board ask for it several times per frame. */
    private var legalCache: Pair<State, Legal>? = null

    fun legal(s: State): Legal {
        legalCache?.let { if (it.first == s) return it.second }
        val l = legal(s.cells.toCharArray(), s.next)
        legalCache = s to l
        return l
    }

    val rules = object : Rules<State, Move> {
        override val stateSerializer = State.serializer()
        override val moveSerializer = Move.serializer()
        override fun start(players: Int, rnd: Random) = State()
        override fun turn(s: State) = if (winners(s) == null) setOf(s.next) else emptySet()

        override fun apply(s: State, seat: Int, m: Move, rnd: Random): State? {
            if (seat != s.next || winners(s) != null) return null
            if (m.path !in legal(s).paths) return null
            val cells = s.cells.toCharArray()
            val n = play(cells, m.path)
            return State(cells.concatToString(), 1 - seat, if (n > 0) 0 else s.quiet + 1, m.path)
        }

        override fun winners(s: State): List<Int>? = when {
            legal(s).paths.isEmpty() -> listOf(1 - s.next)
            s.quiet >= QUIET_LIMIT -> emptyList()
            else -> null
        }

        override fun ai(s: State, seat: Int, rnd: Random): Move? {
            if (seat != s.next || winners(s) != null) return null
            return Search(rnd).best(s.cells.toCharArray(), seat)?.let { Move(it) }
        }

        override fun anyMove(s: State, seat: Int, rnd: Random): Move? =
            if (seat != s.next) null else legal(s).paths.randomOrNull(rnd)?.let { Move(it) }

        override fun score(s: State, seat: Int): String {
            val n = s.cells.count { own(it, seat) }
            return (if (seat == 0) "⚪ " else "⚫ ") + n
        }
    }

    /** Alpha-beta, 4 plies plus forced captures at the leaves. */
    private class Search(val rnd: Random, val depth: Int = 4) {
        fun eval(cells: CharArray, seat: Int): Int {
            var sc = 0
            for (i in 0 until 64) {
                val c = cells[i]
                if (c == '.') continue
                val row = i shr 3
                val v = when (c) {
                    'w' -> 100 + row * 3
                    'b' -> 100 + (7 - row) * 3
                    else -> 320
                }
                sc += if (own(c, seat)) v else -v
            }
            return sc
        }

        fun search(cells: CharArray, seat: Int, d: Int, alpha0: Int, beta: Int, ext: Int): Int {
            val l = legal(cells, seat)
            if (l.paths.isEmpty()) return -WIN - d
            if (d <= 0 && (l.captures == 0 || ext >= 4)) return eval(cells, seat)
            var alpha = alpha0
            for (p in l.paths) {
                val next = cells.copyOf()
                play(next, p)
                val sc = -search(next, 1 - seat, d - 1, -beta, -alpha, if (d <= 0) ext + 1 else ext)
                if (sc > alpha) { alpha = sc; if (alpha >= beta) break }
            }
            return alpha
        }

        fun best(cells: CharArray, seat: Int): List<Int>? {
            val root = legal(cells, seat).paths.shuffled(rnd)
            if (root.size <= 1) return root.firstOrNull()
            val margin = 6
            var best = -INF
            val scored = ArrayList<Pair<List<Int>, Int>>()
            for (p in root) {
                val next = cells.copyOf()
                play(next, p)
                val floor = if (best == -INF) -INF else best - margin - 1
                val sc = -search(next, 1 - seat, depth - 1, -INF, -floor, 0)
                scored += p to sc
                if (sc > best) best = sc
            }
            return scored.filter { it.second >= best - margin }.random(rnd).first
        }

        companion object { const val INF = 1_000_000; const val WIN = 100_000 }
    }

    val def = GameDef(
        id = "damas", emoji = "⚫", title = Res.string.game_damas, subtitle = Res.string.game_damas_sub,
        rules = rules, players = 2..2, help = Res.string.game_damas_help,
    ) { b -> BoardUi(b) }

    // ------------------------------------------------------------------ board
    private val LIGHT_SQ = Color(0xFFEFDDB8)
    private val DARK_SQ = Color(0xFF9C6B43)
    private val LIGHT_PIECE = Color(0xFFF8F4EA)
    private val DARK_PIECE = Color(0xFF262626)

    @Composable
    private fun BoardUi(b: Board<State, Move>) {
        val s = b.view
        val legal = remember(s) { legal(s) }
        val over = remember(s) { rules.winners(s) != null }
        var prefix by remember(s) { mutableStateOf<List<Int>>(emptyList()) }
        val canPlay = b.myTurn && !over
        val flipped = b.me == 1
        val cand = if (prefix.isEmpty()) emptyList() else legal.paths.filter { it.size > prefix.size && it.subList(0, prefix.size) == prefix }
        val nextSteps = cand.map { it[prefix.size] }.toSet()
        val finals = cand.map { it.last() }.toSet()
        val movers = legal.paths.map { it.first() }.toSet()
        val primary = MaterialTheme.colorScheme.primary

        fun tap(sq: Int) {
            if (!canPlay) return
            if (sq in nextSteps) {
                val np = prefix + sq
                val c2 = legal.paths.filter { it.size >= np.size && it.subList(0, np.size) == np }
                when {
                    c2.any { it.size == np.size } -> b.play(Move(np))
                    c2.size == 1 -> b.play(Move(c2[0]))
                    else -> prefix = np
                }
                return
            }
            val ending = cand.filter { it.last() == sq }
            if (ending.size == 1) { b.play(Move(ending[0])); return }
            prefix = if (sq in movers && prefix != listOf(sq)) listOf(sq) else emptyList()
        }

        Column(
            Modifier.fillMaxWidth().widthIn(max = 480.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            when {
                over && s.quiet >= QUIET_LIMIT -> Note(stringResource(Res.string.game_damas_quiet_draw))
                over -> {}
                legal.captures > 0 && b.myTurn -> Note(
                    if (legal.captures == 1) stringResource(Res.string.game_damas_must_capture_one)
                    else stringResource(Res.string.game_damas_must_capture, legal.captures),
                    warn = true,
                )
                s.quiet >= QUIET_LIMIT - 10 -> Note(stringResource(Res.string.game_damas_quiet_warn, (QUIET_LIMIT - s.quiet + 1) / 2))
            }
            BoxWithConstraints(Modifier.fillMaxWidth().aspectRatio(1f).border(2.dp, MaterialTheme.colorScheme.outline)) {
                val cell = maxWidth / 8
                Column(Modifier.fillMaxSize()) {
                    for (row in 0..7) Row(Modifier.fillMaxWidth().weight(1f)) {
                        for (col in 0..7) {
                            val r = if (flipped) row else 7 - row
                            val f = if (flipped) 7 - col else col
                            val sq = r * 8 + f
                            val c = s.cells[sq]
                            val dark = playable(sq)
                            Box(
                                Modifier.weight(1f).fillMaxHeight().background(if (dark) DARK_SQ else LIGHT_SQ)
                                    .background(
                                        when {
                                            sq in prefix -> primary.copy(alpha = 0.55f)
                                            s.last?.contains(sq) == true -> primary.copy(alpha = 0.28f)
                                            else -> Color.Transparent
                                        },
                                    )
                                    .clickable(enabled = canPlay && dark) { tap(sq) }
                                    .semantics { contentDescription = "${r + 1},${f + 1}: ${if (c == '.') "-" else c}" },
                                contentAlignment = Alignment.Center,
                            ) {
                                if (c != '.') {
                                    val light = c == 'w' || c == 'W'
                                    val mustMove = canPlay && prefix.isEmpty() && legal.captures > 0 && sq in movers
                                    Box(
                                        Modifier.fillMaxSize().padding(cell * 0.1f)
                                            .background(if (light) LIGHT_PIECE else DARK_PIECE, CircleShape)
                                            .border(if (mustMove) 3.dp else 1.dp, if (mustMove) primary else if (light) Color(0xFF8A7F6A) else Color(0xFF8A8A8A), CircleShape),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        if (c.isUpperCase()) Crown(if (light) DARK_PIECE else LIGHT_PIECE, Modifier.fillMaxSize(0.55f))
                                    }
                                }
                                if (sq in nextSteps) Box(Modifier.size(14.dp).background(primary.copy(alpha = 0.8f), CircleShape))
                                else if (sq in finals) Box(Modifier.size(10.dp).background(primary.copy(alpha = 0.5f), CircleShape))
                            }
                        }
                    }
                }
            }
        }
    }

    /** A crown drawn as a shape: the chess queen glyph depends on the phone's fonts. */
    @Composable
    private fun Crown(color: Color, modifier: Modifier) {
        androidx.compose.foundation.Canvas(modifier) {
            val w = size.width; val h = size.height
            val p = androidx.compose.ui.graphics.Path().apply {
                moveTo(w * 0.12f, h * 0.85f)
                lineTo(w * 0.04f, h * 0.25f)
                lineTo(w * 0.3f, h * 0.55f)
                lineTo(w * 0.5f, h * 0.12f)
                lineTo(w * 0.7f, h * 0.55f)
                lineTo(w * 0.96f, h * 0.25f)
                lineTo(w * 0.88f, h * 0.85f)
                close()
            }
            drawPath(p, color)
        }
    }

    @Composable
    private fun Note(text: String, warn: Boolean = false) {
        Text(
            text, style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center,
            fontWeight = if (warn) FontWeight.Bold else FontWeight.Normal,
            color = if (warn) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface,
        )
    }
}
