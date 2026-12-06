package org.offark.app.games.domino

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.random.Random
import kotlinx.serialization.Serializable
import org.jetbrains.compose.resources.stringResource
import org.offark.app.games.Board
import org.offark.app.games.GameDef
import org.offark.app.games.Rules
import org.offark.app.games.isYou
import org.offark.app.games.seatName
import org.offark.app.games.dice.drawPips
import org.offark.app.games.dice.drawTileBody
import org.offark.app.generated.resources.*

/**
 * Dominó, Spanish style, 2–4 players (4 = pairs, partners opposite: seats 0+2 against 1+3). Double-six set,
 * 7 tiles each; with 2–3 players the rest is the boneyard (you draw until you can play), with 4 there is
 * none and you pass. The first round opens with the highest double; later rounds the last winner opens
 * with any tile. A round ends when someone plays all their tiles or nobody can play (blocked: the side
 * with fewest pips wins). The winner scores the pips left in the others' hands; first to [TARGET] wins.
 */
object Domino {
    const val TARGET = 100
    /** Safety net so a game always ends (ties in blocked rounds score nothing). */
    const val MAX_ROUNDS = 40

    /** One tile; on the line it is oriented: [a] faces left, [b] right. a = -1 is a face-down tile. */
    @Serializable
    data class Tile(val a: Int, val b: Int) {
        val hidden: Boolean get() = a < 0
        val pips: Int get() = if (hidden) 0 else a + b
        val double: Boolean get() = a == b
        fun has(n: Int) = a == n || b == n
        fun flip() = Tile(b, a)
        fun same(o: Tile) = (a == o.a && b == o.b) || (a == o.b && b == o.a)
    }

    val BACK = Tile(-1, -1)

    /** The 28 tiles of the double-six set. */
    fun set(): List<Tile> = (0..6).flatMap { a -> (a..6).map { b -> Tile(a, b) } }

    /** How the previous round ended: [winner] seat (-1 = tie), the points won, every hand shown. */
    @Serializable
    data class LastRound(val winner: Int, val points: Int, val blocked: Boolean, val hands: List<List<Tile>>)

    /** What a seat did on its turn, for the others to see: tiles drawn, then the tile played or a pass. */
    @Serializable
    data class Act(val seat: Int, val tile: Tile? = null, val drew: Int = 0, val passed: Boolean = false)

    @Serializable
    data class State(
        val hands: List<List<Tile>>,
        /** Tiles to draw (face down: masked in views). */
        val boneyard: List<Tile> = emptyList(),
        /** The line of play, left to right, each tile oriented. */
        val line: List<Tile> = emptyList(),
        val next: Int = 0,
        /** Passes in a row: everyone passing means the game is blocked. */
        val passes: Int = 0,
        /** Points per side (per seat, or per pair with 4). */
        val scores: List<Int>,
        val round: Int = 1,
        /** The tile that must open this round (the highest double in the first), or null for any. */
        val opening: Tile? = null,
        val starter: Int = 0,
        val last: LastRound? = null,
        val finished: Boolean = false,
        /** The last turns of this round, newest last (one per seat at most). */
        val log: List<Act> = emptyList(),
    ) {
        val n: Int get() = hands.size
        val left: Int get() = line.first().a
        val right: Int get() = line.last().b
    }

    /** Play [tile] at the right end (or the left), or draw, or pass (no tile, no draw). */
    @Serializable
    data class Move(val tile: Tile? = null, val right: Boolean = true, val draw: Boolean = false)

    fun side(seat: Int, n: Int) = if (n == 4) seat % 2 else seat
    fun sides(n: Int) = if (n == 4) 2 else n

    /** The plays [seat] can make now: (tile, at the right end). */
    fun plays(s: State, seat: Int): List<Pair<Tile, Boolean>> {
        val hand = s.hands[seat]
        if (s.line.isEmpty()) {
            val o = s.opening
            return if (o != null) hand.filter { it.same(o) }.map { it to true } else hand.map { it to true }
        }
        val out = mutableListOf<Pair<Tile, Boolean>>()
        for (t in hand) {
            if (t.has(s.right)) out += t to true
            if (t.has(s.left) && !(s.left == s.right && t.has(s.right))) out += t to false
        }
        return out
    }

    /** [tile] placed on the line at one end, turned to match it; null if it does not fit. */
    fun place(line: List<Tile>, tile: Tile, right: Boolean): List<Tile>? {
        if (line.isEmpty()) return listOf(tile)
        return if (right) {
            val r = line.last().b
            when { tile.a == r -> line + tile; tile.b == r -> line + tile.flip(); else -> null }
        } else {
            val l = line.first().a
            when { tile.b == l -> listOf(tile) + line; tile.a == l -> listOf(tile.flip()) + line; else -> null }
        }
    }

    /** [log] with [seat]'s current turn changed by [f] (a turn that drew goes on until it plays or passes). */
    private fun note(s: State, seat: Int, f: (Act) -> Act): List<Act> {
        val open = s.log.lastOrNull()?.takeIf { it.seat == seat && it.tile == null && !it.passed }
        val base = if (open != null) s.log.dropLast(1) else s.log
        return (base + f(open ?: Act(seat))).takeLast(s.n)
    }

    private fun deal(n: Int, rnd: Random, scores: List<Int>, round: Int, starter: Int, last: LastRound?): State {
        val tiles = set().shuffled(rnd)
        val hands = (0 until n).map { tiles.subList(it * 7, it * 7 + 7) }
        val boneyard = if (n == 4) emptyList() else tiles.drop(n * 7)
        if (starter >= 0) return State(hands, boneyard, scores = scores, round = round, next = starter, starter = starter, last = last)
        // First round: the highest double opens (or, if nobody has one, the heaviest tile).
        val all = hands.flatten()
        val open = all.filter { it.double }.maxByOrNull { it.a } ?: all.maxWith(compareBy<Tile>({ it.pips }, { maxOf(it.a, it.b) }))
        val holder = hands.indexOfFirst { h -> h.any { it.same(open) } }
        return State(hands, boneyard, scores = scores, round = round, next = holder, starter = holder, opening = open, last = last)
    }

    /** Points per side of a blocked game and who wins it: the side with the fewest pips, or -1 when tied. */
    fun blockedResult(hands: List<List<Tile>>): Pair<Int, Int> {
        val n = hands.size
        val bySide = (0 until sides(n)).map { sd -> hands.indices.filter { side(it, n) == sd }.sumOf { i -> hands[i].sumOf { it.pips } } }
        val low = bySide.min()
        if (bySide.count { it == low } > 1) return -1 to 0
        val win = bySide.indexOf(low)
        return win to (bySide.sum() - low)
    }

    private fun endRound(s: State, hands: List<List<Tile>>, line: List<Tile>, domino: Int, rnd: Random): State {
        val n = s.n
        val winnerSeat: Int
        val points: Int
        if (domino >= 0) {
            winnerSeat = domino
            points = hands.indices.filter { side(it, n) != side(domino, n) }.sumOf { i -> hands[i].sumOf { it.pips } }
        } else {
            val (winSide, p) = blockedResult(hands)
            points = p
            winnerSeat = if (winSide < 0) -1 else hands.indices.filter { side(it, n) == winSide }.minBy { i -> hands[i].sumOf { it.pips } }
        }
        val scores = s.scores.toMutableList()
        if (winnerSeat >= 0) scores[side(winnerSeat, n)] += points
        val last = LastRound(winnerSeat, points, domino < 0, hands)
        val done = scores.any { it >= TARGET } || s.round >= MAX_ROUNDS
        if (done) return s.copy(hands = hands, line = line, scores = scores, last = last, finished = true, passes = 0)
        val starter = if (winnerSeat >= 0) winnerSeat else (s.starter + 1) % n
        return deal(n, rnd, scores, s.round + 1, starter, last)
    }

    val rules = object : Rules<State, Move> {
        override val stateSerializer = State.serializer()
        override val moveSerializer = Move.serializer()

        override fun start(players: Int, rnd: Random): State {
            val n = players.coerceIn(2, 4)
            return deal(n, rnd, List(sides(n)) { 0 }, 1, -1, null)
        }

        override fun turn(s: State) = if (s.finished) emptySet() else setOf(s.next)

        override fun apply(s: State, seat: Int, m: Move, rnd: Random): State? {
            if (s.finished || seat != s.next) return null
            val can = plays(s, seat)
            val tile = m.tile
            if (tile == null) {
                if (can.isNotEmpty()) return null
                if (m.draw) {
                    if (s.boneyard.isEmpty()) return null
                    val hands = s.hands.toMutableList().also { it[seat] = it[seat] + s.boneyard.first() }
                    return s.copy(hands = hands, boneyard = s.boneyard.drop(1), log = note(s, seat) { it.copy(drew = it.drew + 1) })
                }
                if (s.boneyard.isNotEmpty()) return null
                val passes = s.passes + 1
                if (passes >= s.n) return endRound(s, s.hands, s.line, -1, rnd)
                return s.copy(passes = passes, next = (seat + 1) % s.n, log = note(s, seat) { it.copy(passed = true) })
            }
            val mine = s.hands[seat].firstOrNull { it.same(tile) } ?: return null
            if (can.none { it.first == mine && (s.line.isEmpty() || it.second == m.right) }) return null
            val line = place(s.line, mine, m.right || s.line.isEmpty()) ?: return null
            val hands = s.hands.toMutableList().also { it[seat] = it[seat] - mine }
            if (hands[seat].isEmpty()) return endRound(s, hands, line, seat, rnd)
            return s.copy(
                hands = hands, line = line, passes = 0, next = (seat + 1) % s.n, opening = null,
                log = note(s, seat) { it.copy(tile = mine) },
            )
        }

        override fun winners(s: State): List<Int>? {
            if (!s.finished) return null
            val best = s.scores.max()
            val top = s.scores.indices.filter { s.scores[it] == best }
            if (top.size == s.scores.size) return emptyList()
            return (0 until s.n).filter { side(it, s.n) in top }
        }

        override fun view(s: State, seat: Int): State = if (s.finished) s else s.copy(
            hands = s.hands.mapIndexed { i, h -> if (i == seat) h else List(h.size) { BACK } },
            boneyard = List(s.boneyard.size) { BACK },
        )

        override fun ai(s: State, seat: Int, rnd: Random): Move? {
            if (s.finished || seat != s.next) return null
            val can = plays(s, seat)
            if (can.isEmpty()) return if (s.boneyard.isNotEmpty()) Move(draw = true) else Move()
            val hand = s.hands[seat]
            // Doubles and heavy tiles first; keep ends we can follow later.
            val best = can.maxBy { (t, right) ->
                val line = place(s.line, t, right)!!
                val ends = listOf(line.first().a, line.last().b)
                val rest = hand - t
                val follow = ends.sumOf { e -> rest.count { it.has(e) } }
                (if (t.double) 12 else 0) + t.pips * 2 + follow * 3 + rnd.nextInt(3)
            }
            return Move(best.first, best.second)
        }

        override fun score(s: State, seat: Int): String = s.scores[side(seat, s.n)].toString()
    }

    val def = GameDef(
        id = "domino", emoji = "🔲", title = Res.string.game_domino, subtitle = Res.string.game_domino_sub,
        rules = rules, players = 2..4, hidden = true, help = Res.string.game_domino_help,
    ) { b -> BoardUi(b) }

    // ------------------------------------------------------------------ board

    /** One tile, drawn: two halves with pips. [vertical]: the [a] half on top. */
    @Composable
    fun TileFace(
        t: Tile, vertical: Boolean, long: Dp, highlight: Boolean = false, dim: Boolean = false,
        onClick: (() -> Unit)? = null,
    ) {
        val cs = MaterialTheme.colorScheme
        val short = long / 2
        val w = if (vertical) short else long
        val h = if (vertical) long else short
        val fill = when { t.hidden -> cs.secondary; highlight -> cs.primaryContainer; dim -> cs.surfaceContainer; else -> cs.surfaceContainerHighest }
        val edge = if (highlight) cs.primary else cs.outline
        val pip = if (dim) cs.onSurfaceVariant else if (highlight) cs.onPrimaryContainer else cs.onSurface
        var m = Modifier.size(w, h).clip(RoundedCornerShape(6.dp))
        if (onClick != null) m = m.clickable(onClick = onClick)
        Canvas(m.semantics { contentDescription = if (t.hidden) "?" else "${t.a}|${t.b}" }) {
            val sw = size.width; val sh = size.height
            drawTileBody(Offset.Zero, sw, sh, fill, edge)
            if (t.hidden) return@Canvas
            val side = minOf(sw, sh)
            if (vertical) {
                drawLine(edge, Offset(sw * 0.15f, sh / 2), Offset(sw * 0.85f, sh / 2), strokeWidth = side * 0.04f)
                drawPips(t.a, Offset(0f, 0f), side, pip)
                drawPips(t.b, Offset(0f, sh / 2), side, pip)
            } else {
                drawLine(edge, Offset(sw / 2, sh * 0.15f), Offset(sw / 2, sh * 0.85f), strokeWidth = side * 0.04f)
                drawPips(t.a, Offset(0f, 0f), side, pip)
                drawPips(t.b, Offset(sw / 2, 0f), side, pip)
            }
        }
    }

    @OptIn(ExperimentalLayoutApi::class)
    @Composable
    private fun BoardUi(b: Board<State, Move>) {
        val v = b.view
        val cs = MaterialTheme.colorScheme
        val you = stringResource(Res.string.games_you)
        fun name(seat: Int) = b.seatName(seat, you)
        var chosen by remember(v) { mutableStateOf<Tile?>(null) }
        Column(
            Modifier.fillMaxWidth().widthIn(max = 520.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(stringResource(Res.string.game_domino_round, v.round, TARGET), style = MaterialTheme.typography.titleMedium)
            if (v.n == 4 && b.me >= 0) Text(
                stringResource(Res.string.game_domino_partner, name((b.me + 2) % 4)),
                style = MaterialTheme.typography.bodyMedium, color = cs.onSurfaceVariant,
            )
            v.last?.let { last ->
                val txt = when {
                    last.winner < 0 -> stringResource(Res.string.game_domino_last_tie)
                    last.blocked && b.isYou(last.winner) -> stringResource(Res.string.game_domino_last_blocked_you, last.points)
                    last.blocked -> stringResource(Res.string.game_domino_last_blocked, name(last.winner), last.points)
                    b.isYou(last.winner) -> stringResource(Res.string.game_domino_last_win_you, last.points)
                    else -> stringResource(Res.string.game_domino_last_win, name(last.winner), last.points)
                }
                Card(colors = CardDefaults.cardColors(containerColor = cs.secondaryContainer), modifier = Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(txt, color = cs.onSecondaryContainer, style = MaterialTheme.typography.titleSmall)
                        last.hands.forEachIndexed { i, h ->
                            if (h.isNotEmpty()) FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text("${name(i)}:", color = cs.onSecondaryContainer, modifier = Modifier.padding(end = 4.dp))
                                h.forEach { TileFace(it, vertical = false, long = 40.dp) }
                            }
                        }
                    }
                }
            }
            // Other players: how many tiles they hold.
            FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                for (i in 0 until v.n) if (i != b.me) Text(
                    stringResource(Res.string.game_domino_count, name(i), v.hands[i].size),
                    style = MaterialTheme.typography.bodyMedium, color = cs.onSurfaceVariant,
                )
                if (v.n < 4) Text(stringResource(Res.string.game_domino_boneyard, v.boneyard.size), style = MaterialTheme.typography.bodyMedium, color = cs.onSurfaceVariant)
            }
            for (a in v.log) {
                val t = a.tile
                Text(
                    when {
                        t != null && a.drew > 0 -> stringResource(Res.string.game_domino_did_draw_play, name(a.seat), a.drew, t.a, t.b)
                        t != null -> stringResource(Res.string.game_domino_did_play, name(a.seat), t.a, t.b)
                        a.passed && a.drew > 0 -> stringResource(Res.string.game_domino_did_draw_pass, name(a.seat), a.drew)
                        a.passed -> stringResource(Res.string.game_domino_did_pass, name(a.seat))
                        else -> stringResource(Res.string.game_domino_did_draw, name(a.seat), a.drew)
                    },
                    style = MaterialTheme.typography.bodyMedium, color = cs.onSurfaceVariant,
                )
            }
            LineOfPlay(v.line, v.log.lastOrNull { it.tile != null }?.tile)
            if (v.line.isNotEmpty()) Text(stringResource(Res.string.game_domino_ends, v.left, v.right), style = MaterialTheme.typography.titleSmall)
            if (b.me in v.hands.indices && !v.finished) {
                val hand = v.hands[b.me]
                val can = if (b.myTurn) plays(v, b.me) else emptyList()
                val playable = can.map { it.first }.toSet()
                if (b.myTurn) {
                    val hint = when {
                        can.isEmpty() && v.boneyard.isNotEmpty() -> stringResource(Res.string.game_domino_must_draw)
                        can.isEmpty() -> stringResource(Res.string.game_domino_must_pass)
                        v.line.isEmpty() && v.opening != null -> stringResource(Res.string.game_domino_opening, v.opening.a, v.opening.b)
                        else -> stringResource(Res.string.game_domino_tap)
                    }
                    Text(hint, style = MaterialTheme.typography.titleSmall, color = cs.primary, textAlign = TextAlign.Center)
                }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    for (t in hand) {
                        val ok = t in playable
                        TileFace(
                            t, vertical = true, long = 88.dp, highlight = ok && (chosen == null || chosen == t), dim = b.myTurn && !ok,
                            onClick = if (ok) ({
                                val ends = can.filter { it.first == t }
                                if (ends.size == 1) b.play(Move(t, ends[0].second)) else chosen = t
                            }) else null,
                        )
                    }
                }
                val c = chosen
                if (b.myTurn && c != null) {
                    Text(stringResource(Res.string.game_domino_which), style = MaterialTheme.typography.titleSmall)
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Button(onClick = { b.play(Move(c, right = false)) }, modifier = Modifier.heightIn(min = 48.dp)) {
                            Text("◀ " + stringResource(Res.string.game_domino_end, v.left))
                        }
                        Button(onClick = { b.play(Move(c, right = true)) }, modifier = Modifier.heightIn(min = 48.dp)) {
                            Text(stringResource(Res.string.game_domino_end, v.right) + " ▶")
                        }
                    }
                }
                if (b.myTurn && can.isEmpty()) {
                    if (v.boneyard.isNotEmpty()) Button(onClick = { b.play(Move(draw = true)) }, modifier = Modifier.heightIn(min = 48.dp)) {
                        Text(stringResource(Res.string.game_domino_draw))
                    } else OutlinedButton(onClick = { b.play(Move()) }, modifier = Modifier.heightIn(min = 48.dp)) {
                        Text(stringResource(Res.string.game_domino_pass))
                    }
                }
            }
        }
    }

    /** The line of play as a snake: left to right, then right to left, so it fits a phone. */
    @Composable
    private fun LineOfPlay(line: List<Tile>, lastTile: Tile?) {
        val cs = MaterialTheme.colorScheme
        Card(colors = CardDefaults.cardColors(containerColor = cs.surfaceContainerLow), modifier = Modifier.fillMaxWidth()) {
            BoxWithConstraints(Modifier.fillMaxWidth().padding(8.dp)) {
                val long = 60.dp
                val gap = 2.dp
                val per = ((maxWidth + gap) / (long + gap)).toInt().coerceAtLeast(2)
                if (line.isEmpty()) {
                    Text(stringResource(Res.string.game_domino_empty), color = cs.onSurfaceVariant, modifier = Modifier.padding(16.dp))
                } else Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(gap)) {
                    line.chunked(per).forEachIndexed { r, row ->
                        val back = r % 2 == 1
                        Row(
                            Modifier.fillMaxWidth(),
                            horizontalArrangement = if (back) Arrangement.spacedBy(gap, Alignment.End) else Arrangement.spacedBy(gap),
                        ) {
                            val tiles = if (back) row.reversed().map { it.flip() } else row
                            // The tile played last stands out.
                            for (t in tiles) TileFace(t, vertical = false, long = long, highlight = lastTile != null && t.same(lastTile))
                        }
                    }
                }
            }
        }
    }
}
