package org.offark.app.games.parchis

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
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
 * Parchís, traditional Spanish rules, 2–4 players, 4 pieces each. A ring of 68 squares and a home column of
 * 7 per colour, then the centre. A 5 takes a piece out (and must, if it can). Safe squares (seguros) protect;
 * elsewhere landing on another colour's piece sends it home and earns 20 to count with any piece. Getting a
 * piece to the centre earns 10. Two pieces of one colour on a square are a barrier nobody passes, and a 6
 * obliges its owner to open it if they can. A 6 rolls again (it counts 7 once no piece is left at home); a
 * third 6 in a row sends the last piece moved home unless it is already in its home column. The centre
 * needs the exact count. After [MAX_MOVES] moves the most advanced player wins.
 *
 * Ring square `i` (0..67) is the traditional square number `i + 1`, counted counter-clockwise like a real
 * board: yellow leaves from 5 and turns into its home column after 68, blue 22/17, red 39/34, green 56/51.
 * Safe squares: 5, 12, 17, 22, 29, 34, 39, 46, 51, 56, 63, 68.
 */
object Parchis {
    const val RING = 68
    const val NEST = -1
    /** Progress: 0..63 on the ring from the colour's exit, 64..70 its home column, [HOME] the centre. */
    const val LANE = 64
    const val HOME = 71
    const val MAX_MOVES = 3000

    const val ROLL = 0
    const val MOVE = 1

    const val EV_NONE = 0; const val EV_NO_MOVE = 1; const val EV_CAPTURE = 2; const val EV_HOME = 3; const val EV_THREE = 4; const val EV_OUT = 5

    /** The exit square of [color] (traditional 5, 22, 39, 56). */
    fun exitOf(color: Int) = (4 + 17 * color) % RING
    /** The last ring square of [color] before its home column (traditional 68, 17, 34, 51). */
    fun entryOf(color: Int) = (67 + 17 * color) % RING
    /** Exits, entries and the square 7 after each exit (traditional 5, 12, 17, 22...). */
    val SAFE: Set<Int> = (0..3).flatMap { k -> listOf(4 + 17 * k, 11 + 17 * k, 16 + 17 * k).map { it % RING } }.toSet()

    /** The ring square (0..67) of a piece of [color] at [p] (0..63). */
    fun square(color: Int, p: Int) = (exitOf(color) + p) % RING

    @Serializable
    data class State(
        /** Colour (0 yellow, 1 blue, 2 red, 3 green) of each seat. */
        val colors: List<Int>,
        /** Progress of the 4 pieces of each seat ([NEST], 0..[HOME]). */
        val pieces: List<List<Int>>,
        val next: Int = 0,
        val phase: Int = ROLL,
        /** The count to move with in [MOVE]: the roll (7 for a 6 with no piece at home) or a 20/10 prize. */
        val die: Int = 0,
        /** The last face rolled. */
        val face: Int = 0,
        /** [die] comes from the die (a 5 may take a piece out), not a prize. */
        val fromRoll: Boolean = true,
        /** A 6 was rolled: the same player rolls again after moving. */
        val again: Boolean = false,
        val sixes: Int = 0,
        val lastPiece: Int = -1,
        /** Prizes still to count (20 for a capture, 10 for reaching the centre). */
        val bonus: List<Int> = emptyList(),
        val moves: Int = 0,
        val event: Int = EV_NONE,
        val eventSeat: Int = -1,
        val victim: Int = -1,
        val finished: Boolean = false,
    ) {
        val n: Int get() = pieces.size
    }

    /** Roll the die ([piece] < 0) or move [piece] by the current count. */
    @Serializable
    data class Move(val piece: Int = -1)

    private data class At(val seat: Int, val piece: Int)

    /** Pieces on ring square [sq]. */
    private fun on(s: State, sq: Int): List<At> {
        val out = mutableListOf<At>()
        for (seat in 0 until s.n) for (i in 0..3) {
            val p = s.pieces[seat][i]
            if (p in 0 until LANE && square(s.colors[seat], p) == sq) out += At(seat, i)
        }
        return out
    }

    private fun barrier(occ: List<At>) = occ.size >= 2 && occ.all { it.seat == occ[0].seat }

    /** Can [piece] of [seat] move [v]? */
    fun canMove(s: State, seat: Int, piece: Int, v: Int, fromRoll: Boolean): Boolean {
        val color = s.colors[seat]
        val p = s.pieces[seat][piece]
        if (p == HOME) return false
        if (p == NEST) {
            if (!fromRoll || v != 5) return false
            val occ = on(s, exitOf(color))
            return !(occ.size >= 2 && occ.all { it.seat == seat })
        }
        val t = p + v
        if (t > HOME) return false
        for (q in p + 1..t) {
            if (q < LANE) {
                val occ = on(s, square(color, q))
                if (barrier(occ)) return false
                if (q == t && occ.size >= 2) return false
            } else if (q < HOME) {
                if (s.pieces[seat].count { it == q } >= 2) return false
            }
        }
        return true
    }

    /**
     * Pieces [seat] may move with [v]. With a 5 from the die, taking a piece out comes first; with a 6 from
     * the die (counting 6 or 7), opening one of your barriers on the ring comes first. Both only if possible.
     */
    fun movable(s: State, seat: Int, v: Int = s.die, fromRoll: Boolean = s.fromRoll): List<Int> {
        val all = (0..3).filter { canMove(s, seat, it, v, fromRoll) }
        val out = all.filter { s.pieces[seat][it] == NEST }
        if (out.isNotEmpty()) return out
        if (fromRoll && s.face == 6) {
            val mine = s.pieces[seat]
            val open = all.filter { i -> mine[i] in 0 until LANE && mine.count { it == mine[i] } >= 2 }
            if (open.isNotEmpty()) return open
        }
        return all
    }

    /** The pieces after [piece] of [seat] moves [v]: (pieces, captured seat or -1, reached the centre). */
    private fun step(s: State, seat: Int, piece: Int, v: Int): Triple<List<List<Int>>, Int, Boolean> {
        val color = s.colors[seat]
        val pieces = s.pieces.map { it.toMutableList() }
        val p = pieces[seat][piece]
        var victim = -1
        if (p == NEST) {
            pieces[seat][piece] = 0
            val occ = on(s, exitOf(color))
            // Two pieces on your exit and one is another colour: coming out takes it.
            if (occ.size >= 2) occ.lastOrNull { it.seat != seat }?.let { pieces[it.seat][it.piece] = NEST; victim = it.seat }
            return Triple(pieces, victim, false)
        }
        val t = p + v
        pieces[seat][piece] = t
        if (t < LANE) {
            val sq = square(color, t)
            val occ = on(s, sq)
            if (occ.size == 1 && occ[0].seat != seat && sq !in SAFE) {
                pieces[occ[0].seat][occ[0].piece] = NEST
                victim = occ[0].seat
            }
        }
        return Triple(pieces, victim, t == HOME)
    }

    private fun endTurn(s: State, seat: Int): State =
        if (s.again) s.copy(phase = ROLL, next = seat) else s.copy(phase = ROLL, next = (seat + 1) % s.n, sixes = 0, lastPiece = -1, again = false)

    val rules = object : Rules<State, Move> {
        override val stateSerializer = State.serializer()
        override val moveSerializer = Move.serializer()

        override fun start(players: Int, rnd: Random): State {
            val n = players.coerceIn(2, 4)
            val colors = when (n) { 2 -> listOf(0, 2); 3 -> listOf(0, 1, 2); else -> listOf(0, 1, 2, 3) }
            return State(colors = colors, pieces = List(n) { List(4) { NEST } })
        }

        override fun turn(s: State) = if (s.finished) emptySet() else setOf(s.next)

        override fun apply(s: State, seat: Int, m: Move, rnd: Random): State? {
            if (s.finished || seat != s.next) return null
            val r = if (m.piece < 0) {
                if (s.phase != ROLL) return null
                roll(s, seat, rnd.nextInt(1, 7))
            } else {
                if (s.phase != MOVE || m.piece !in 0..3 || m.piece !in movable(s, seat)) return null
                move(s, seat, m.piece)
            }
            val counted = r.copy(moves = s.moves + 1)
            return if (counted.moves >= MAX_MOVES) counted.copy(finished = true) else counted
        }

        override fun winners(s: State): List<Int>? {
            if (!s.finished) return null
            s.pieces.indexOfFirst { ps -> ps.all { it == HOME } }.takeIf { it >= 0 }?.let { return listOf(it) }
            val adv = s.pieces.map { ps -> ps.sumOf { it + 1 } }
            val best = adv.max()
            val top = adv.indices.filter { adv[it] == best }
            return if (top.size == s.n) emptyList() else top
        }

        override fun ai(s: State, seat: Int, rnd: Random): Move? {
            if (s.finished || seat != s.next) return null
            if (s.phase == ROLL) return Move()
            val opts = movable(s, seat)
            if (opts.isEmpty()) return null
            return Move(opts.maxBy { value(s, seat, it) * 10 + rnd.nextInt(10) })
        }

        override fun score(s: State, seat: Int): String = "${s.pieces[seat].count { it == HOME }}/4"
    }

    /** Roll [face] for [seat] (the rules roll the die; the tests give the face). */
    fun roll(s: State, seat: Int, face: Int): State {
        val sixes = if (face == 6) s.sixes + 1 else 0
        val base = s.copy(face = face, sixes = sixes, event = EV_NONE, eventSeat = seat, victim = -1, bonus = emptyList())
        if (sixes == 3) {
            val pieces = s.pieces.map { it.toMutableList() }
            val lp = s.lastPiece
            if (lp >= 0 && pieces[seat][lp] in 0 until LANE) pieces[seat][lp] = NEST
            return base.copy(pieces = pieces, event = EV_THREE, phase = ROLL, next = (seat + 1) % s.n, sixes = 0, lastPiece = -1, again = false)
        }
        val v = if (face == 6 && s.pieces[seat].none { it == NEST }) 7 else face
        val st = base.copy(die = v, fromRoll = true, again = face == 6)
        if (movable(st, seat).isEmpty()) return endTurn(st.copy(event = EV_NO_MOVE), seat)
        return st.copy(phase = MOVE)
    }

    /** [seat] moves [piece] by the current count; then the prizes, then the next roll. */
    fun move(s: State, seat: Int, piece: Int): State {
        val wasNest = s.pieces[seat][piece] == NEST
        val (pieces, victim, home) = step(s, seat, piece, s.die)
        var bonus = s.bonus
        var ev = if (wasNest) EV_OUT else EV_NONE
        if (victim >= 0) { bonus = bonus + 20; ev = EV_CAPTURE }
        if (home) { bonus = bonus + 10; if (ev != EV_CAPTURE) ev = EV_HOME }
        var st = s.copy(pieces = pieces, lastPiece = piece, event = ev, eventSeat = seat, victim = victim, bonus = bonus)
        if (pieces[seat].all { it == HOME }) return st.copy(finished = true, phase = ROLL)
        while (st.bonus.isNotEmpty()) {
            val b = st.bonus.first()
            val rest = st.bonus.drop(1)
            if (movable(st, seat, b, false).isNotEmpty()) return st.copy(phase = MOVE, die = b, fromRoll = false, bonus = rest)
            st = st.copy(bonus = rest)
        }
        return endTurn(st, seat)
    }

    /** The machine's liking for moving [piece]: captures, the centre, safety and getting out first. */
    private fun value(s: State, seat: Int, piece: Int): Int {
        val color = s.colors[seat]
        val p = s.pieces[seat][piece]
        val (after, victim, home) = step(s, seat, piece, s.die)
        val t = after[seat][piece]
        var v = 0
        if (victim >= 0) v += 100
        if (home) v += 80
        if (p == NEST) v += 60
        if (p < LANE && t >= LANE) v += 40
        if (t in 0 until LANE) {
            val sq = square(color, t)
            if (sq in SAFE) v += 25 else if (danger(s.copy(pieces = after), seat, sq)) v -= 30
        }
        if (p in 0 until LANE) {
            val sq = square(color, p)
            if (sq in SAFE) v -= 10 else if (danger(s, seat, sq)) v += 20
        }
        return v + s.die / 2
    }

    /** Another colour's piece sits 1–7 squares behind [sq] and could land on it. */
    private fun danger(s: State, seat: Int, sq: Int): Boolean {
        for (o in 0 until s.n) if (o != seat) for (q in s.pieces[o]) if (q in 0 until LANE) {
            val d = (sq - square(s.colors[o], q) + RING) % RING
            if (d in 1..7 && q + d < LANE) return true
        }
        return false
    }

    val def = GameDef(
        id = "parchis", emoji = "🔴", title = Res.string.game_parchis, subtitle = Res.string.game_parchis_sub,
        rules = rules, players = 2..4, help = Res.string.game_parchis_help,
    ) { b -> BoardUi(b) }

    // ------------------------------------------------------------------ board

    /** Traditional colours, strong enough on light and dark boards. */
    val COLORS = listOf(Color(0xFFF9A825), Color(0xFF1E88E5), Color(0xFFE53935), Color(0xFF43A047))

    /**
     * A square of the drawing, in board units (the board is 22 x 22): centre and orientation. Ring and home
     * column squares are 2 x 1, the long side across the arm, so two pieces fit side by side.
     */
    data class Sq(val cx: Float, val cy: Float, val wide: Boolean) {
        val w: Float get() = if (wide) 2f else 1f
        val h: Float get() = if (wide) 1f else 2f
    }

    /**
     * The ring squares in order (index = traditional number - 1), counter-clockwise. Arms are 8 units long
     * and 3 columns of 2 wide: two ring columns and the home column in the middle; the centre is 6 x 6 and
     * the nests fill the corners (yellow bottom right, blue top right, red top left, green bottom left).
     */
    val PATH: List<Sq> = buildList {
        for (k in 1..8) add(Sq(13f, 22.5f - k, true)) // 1..8: bottom arm, right column, upwards
        for (k in 1..8) add(Sq(13.5f + k, 13f, false)) // 9..16: right arm, lower row, outwards
        add(Sq(21.5f, 11f, false)) // 17
        for (k in 1..8) add(Sq(22.5f - k, 9f, false)) // 18..25: right arm, upper row, inwards
        for (k in 1..8) add(Sq(13f, 8.5f - k, true)) // 26..33: top arm, right column, upwards
        add(Sq(11f, 0.5f, true)) // 34
        for (k in 1..8) add(Sq(9f, k - 0.5f, true)) // 35..42: top arm, left column, downwards
        for (k in 1..8) add(Sq(8.5f - k, 9f, false)) // 43..50: left arm, upper row, outwards
        add(Sq(0.5f, 11f, false)) // 51
        for (k in 1..8) add(Sq(k - 0.5f, 13f, false)) // 52..59: left arm, lower row, inwards
        for (k in 1..8) add(Sq(9f, 13.5f + k, true)) // 60..67: bottom arm, left column, downwards
        add(Sq(11f, 21.5f, true)) // 68
    }

    /** Square [k] (1..7) of the home column of [color], from its entry towards the centre. */
    fun laneSq(color: Int, k: Int): Sq = when (color) {
        0 -> Sq(11f, 21.5f - k, true)
        1 -> Sq(21.5f - k, 11f, false)
        2 -> Sq(11f, 0.5f + k, true)
        else -> Sq(0.5f + k, 11f, false)
    }

    /** Centre of the nest of [color], in board units. */
    fun nestCenter(color: Int): Pair<Float, Float> = when (color) {
        0 -> 18f to 18f
        1 -> 18f to 4f
        2 -> 4f to 4f
        else -> 4f to 18f
    }

    /** Corners of the centre triangle of [color], which points from its home column to the middle. */
    private fun triangle(color: Int): List<Pair<Float, Float>> = when (color) {
        0 -> listOf(8f to 14f, 14f to 14f)
        1 -> listOf(14f to 8f, 14f to 14f)
        2 -> listOf(8f to 8f, 14f to 8f)
        else -> listOf(8f to 8f, 8f to 14f)
    } + (11f to 11f)

    /** The board is [BOARD] x [BOARD] units; a ring square is 2 x 1. */
    const val BOARD = 22f
    private const val R_SQ = 0.49f
    private const val R_NEST = 0.8f
    private const val R_HOME = 0.42f

    private data class Drawn(val seat: Int, val piece: Int, val x: Float, val y: Float, val r: Float)

    /** Where every piece is drawn: two on one square sit side by side along its long side, both whole. */
    private fun layout(v: State): List<Drawn> {
        val out = mutableListOf<Drawn>()
        val onSquares = linkedMapOf<Sq, MutableList<Pair<Int, Int>>>()
        for (seat in 0 until v.n) for (i in 0..3) {
            val color = v.colors[seat]
            val p = v.pieces[seat][i]
            when {
                p == NEST -> nestCenter(color).let { (x, y) ->
                    out += Drawn(seat, i, x + if (i % 2 == 0) -1.5f else 1.5f, y + if (i < 2) -1.5f else 1.5f, R_NEST)
                }
                p == HOME -> {
                    val side = (i - 1.5f) * 0.95f
                    val (x, y) = when (color) {
                        0 -> (11f + side) to 13.1f
                        1 -> 13.1f to (11f + side)
                        2 -> (11f + side) to 8.9f
                        else -> 8.9f to (11f + side)
                    }
                    out += Drawn(seat, i, x, y, R_HOME)
                }
                else -> onSquares.getOrPut(if (p >= LANE) laneSq(color, p - LANE + 1) else PATH[square(color, p)]) { mutableListOf() } += seat to i
            }
        }
        for ((sq, list) in onSquares) list.forEachIndexed { k, (seat, i) ->
            val off = if (list.size > 1) (k - (list.size - 1) / 2f) * minOf(1f, 2f / list.size) else 0f
            out += if (sq.wide) Drawn(seat, i, sq.cx + off, sq.cy, R_SQ) else Drawn(seat, i, sq.cx, sq.cy + off, R_SQ)
        }
        return out
    }

    @Composable
    private fun colorName(c: Int): String = stringResource(
        when (c) { 0 -> Res.string.game_parchis_c0; 1 -> Res.string.game_parchis_c1; 2 -> Res.string.game_parchis_c2; else -> Res.string.game_parchis_c3 },
    )

    @OptIn(ExperimentalLayoutApi::class)
    @Composable
    private fun BoardUi(b: Board<State, Move>) {
        val v = b.view
        val cs = MaterialTheme.colorScheme
        val you = stringResource(Res.string.games_you)
        fun name(seat: Int) = b.seatName(seat, you)
        val canPick = b.myTurn && v.phase == MOVE
        val pick = if (canPick) movable(v, b.me) else emptyList()
        val measurer = rememberTextMeasurer()
        Column(
            Modifier.fillMaxWidth().widthIn(max = 480.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            // Who plays which colour: one compact row (the header already shows names and scores).
            FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                for (p in 0 until v.n) {
                    val desc = "${name(p)} (${colorName(v.colors[p])})"
                    Row(
                        Modifier.semantics(mergeDescendants = true) { contentDescription = desc },
                        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Box(Modifier.size(12.dp).clip(CircleShape).background(COLORS[v.colors[p]]).border(1.dp, Color(0xCC000000), CircleShape))
                        Text(name(p), style = MaterialTheme.typography.labelMedium, maxLines = 1, fontWeight = if (p == v.next) FontWeight.Bold else FontWeight.Normal)
                    }
                }
            }
            // The die, what happened and what to do, above the board so nobody has to scroll each turn.
            Row(
                Modifier.fillMaxWidth().heightIn(min = 48.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                if (v.face > 0) DieFace(v.face, size = 40.dp)
                Column(Modifier.weight(1f)) {
                    val mine = b.isYou(v.eventSeat)
                    if (v.face > 0 && v.eventSeat >= 0) Text(
                        if (mine) stringResource(Res.string.game_parchis_rolled_you, v.face) else stringResource(Res.string.game_parchis_rolled, name(v.eventSeat), v.face),
                        style = MaterialTheme.typography.titleSmall, maxLines = 1,
                    )
                    val ev = when (v.event) {
                        EV_NO_MOVE -> stringResource(if (mine) Res.string.game_parchis_no_move_you else Res.string.game_parchis_no_move)
                        EV_CAPTURE -> when {
                            mine -> stringResource(Res.string.game_parchis_capture_you, name(v.victim))
                            b.isYou(v.victim) -> stringResource(Res.string.game_parchis_captured_you, name(v.eventSeat))
                            else -> stringResource(Res.string.game_parchis_capture, name(v.eventSeat), name(v.victim))
                        }
                        EV_HOME -> if (mine) stringResource(Res.string.game_parchis_home_you) else stringResource(Res.string.game_parchis_home, name(v.eventSeat))
                        EV_THREE -> stringResource(Res.string.game_parchis_three)
                        EV_OUT -> if (mine) stringResource(Res.string.game_parchis_out_you) else stringResource(Res.string.game_parchis_out, name(v.eventSeat))
                        else -> null
                    }
                    if (ev != null) Text(ev, style = MaterialTheme.typography.bodySmall, color = cs.primary)
                    if (v.finished && v.pieces.none { ps -> ps.all { it == HOME } }) Text(stringResource(Res.string.game_parchis_limit), style = MaterialTheme.typography.bodySmall)
                    val hint = when {
                        canPick -> if (v.fromRoll) stringResource(Res.string.game_parchis_move, v.die) else stringResource(Res.string.game_parchis_bonus, v.die)
                        b.myTurn && v.phase == ROLL && v.again && v.face == 6 -> stringResource(Res.string.game_parchis_again)
                        else -> null
                    }
                    if (hint != null) Text(hint, style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.Bold, color = cs.primary)
                }
                if (b.myTurn && v.phase == ROLL) {
                    Button(onClick = { b.play(Move()) }, modifier = Modifier.heightIn(min = 48.dp)) { Text(stringResource(Res.string.game_parchis_roll)) }
                }
                if (canPick) Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    // The pieces that can move (tapping them on the board works too).
                    for (i in pick) {
                        val label = stringResource(Res.string.game_parchis_piece, i + 1)
                        Box(
                            Modifier.size(42.dp).clip(CircleShape).background(COLORS[v.colors[b.me]])
                                .border(3.dp, cs.primary, CircleShape)
                                .clickable { b.play(Move(i)) }
                                .semantics { contentDescription = label },
                            contentAlignment = Alignment.Center,
                        ) { Text("${i + 1}", color = Color.Black, fontWeight = FontWeight.Bold, fontSize = 17.sp) }
                    }
                }
            }
            val board = cs.surfaceContainerLow
            val cell = cs.surface
            val line = cs.outline
            val safeFill = cs.outlineVariant
            val safeMark = cs.onSurface
            val glow = cs.primary
            Canvas(
                Modifier.fillMaxWidth().aspectRatio(1f).semantics { contentDescription = "parchís" }
                    .pointerInput(v, pick, b.myTurn) {
                        detectTapGestures { o ->
                            if (pick.isEmpty()) return@detectTapGestures
                            val u = size.width / BOARD
                            // The nearest piece you can move; two on one square are a unit apart, so both are reachable.
                            val hit = layout(v).filter { it.seat == b.me && it.piece in pick }
                                .minByOrNull { (it.x * u - o.x).let { d -> d * d } + (it.y * u - o.y).let { d -> d * d } }
                            if (hit != null) {
                                val dx = hit.x * u - o.x; val dy = hit.y * u - o.y
                                val reach = (hit.r + 1.6f) * u
                                if (dx * dx + dy * dy < reach * reach) b.play(Move(hit.piece))
                            }
                        }
                    },
            ) {
                val u = size.width / BOARD
                val thin = u * 0.05f
                fun rect(q: Sq) = Offset((q.cx - q.w / 2) * u, (q.cy - q.h / 2) * u) to Size(q.w * u, q.h * u)
                fun mark(q: Sq, col: Color) {
                    // A seguro: a ring with a dot in the middle of the square, as on printed boards.
                    drawCircle(col, u * 0.32f, Offset(q.cx * u, q.cy * u), style = Stroke(u * 0.1f))
                    drawCircle(col, u * 0.1f, Offset(q.cx * u, q.cy * u))
                }
                drawRect(board)
                // Nests in the corners, 8 x 8.
                for (c in 0..3) {
                    val (cx, cy) = nestCenter(c)
                    val tl = Offset((cx - 3.7f) * u, (cy - 3.7f) * u)
                    val sz = Size(7.4f * u, 7.4f * u)
                    drawRoundRect(COLORS[c].copy(alpha = 0.4f), tl, sz, CornerRadius(u))
                    drawRoundRect(COLORS[c], tl, sz, CornerRadius(u), style = Stroke(u * 0.15f))
                    drawCircle(cell, 3.1f * u, Offset(cx * u, cy * u))
                    drawCircle(COLORS[c], 3.1f * u, Offset(cx * u, cy * u), style = Stroke(u * 0.12f))
                }
                // The ring: plain squares, seguros, and the exits in their colour.
                PATH.forEachIndexed { sq, q ->
                    val exitColor = (0..3).firstOrNull { exitOf(it) == sq }
                    val (tl, sz) = rect(q)
                    drawRect(
                        when {
                            exitColor != null -> COLORS[exitColor]
                            sq in SAFE -> safeFill
                            else -> cell
                        },
                        tl, sz,
                    )
                    drawRect(line, tl, sz, style = Stroke(thin))
                    if (exitColor != null) mark(q, Color(0xCC000000)) else if (sq in SAFE) mark(q, safeMark)
                }
                // Home columns and the centre.
                for (c in 0..3) for (k in 1..7) {
                    val (tl, sz) = rect(laneSq(c, k))
                    drawRect(cell, tl, sz)
                    drawRect(COLORS[c].copy(alpha = 0.55f), tl, sz)
                    drawRect(line, tl, sz, style = Stroke(thin))
                }
                for (c in 0..3) {
                    val pts = triangle(c)
                    val path = Path().apply {
                        moveTo(pts[0].first * u, pts[0].second * u)
                        for (pt in pts.drop(1)) lineTo(pt.first * u, pt.second * u)
                        close()
                    }
                    drawPath(path, COLORS[c].copy(alpha = 0.8f))
                    drawPath(path, line, style = Stroke(thin))
                }
                // Pieces.
                val drawn = layout(v)
                // Glows first, so a lit piece never covers the one beside it.
                for (d in drawn) if (d.seat == b.me && d.piece in pick) drawCircle(glow, u * (d.r + 0.16f), Offset(d.x * u, d.y * u))
                for (d in drawn) {
                    val center = Offset(d.x * u, d.y * u)
                    val col = COLORS[v.colors[d.seat]]
                    val r = u * d.r
                    drawCircle(col, r, center)
                    drawCircle(Color(0xCC000000), r, center, style = Stroke(u * 0.06f))
                    if (d.r >= R_SQ) {
                        val txt = measurer.measure("${d.piece + 1}", TextStyle(fontSize = (r * 1.3f).toSp(), fontWeight = FontWeight.Bold, color = Color.Black))
                        drawText(txt, topLeft = Offset(center.x - txt.size.width / 2f, center.y - txt.size.height / 2f))
                    }
                }
            }
        }
    }
}
