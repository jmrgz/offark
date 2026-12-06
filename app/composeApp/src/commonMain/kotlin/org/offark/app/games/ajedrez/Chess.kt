package org.offark.app.games.ajedrez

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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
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
import androidx.compose.ui.unit.sp
import kotlin.random.Random
import kotlinx.serialization.Serializable
import org.jetbrains.compose.resources.stringResource
import org.offark.app.games.Board
import org.offark.app.games.GameDef
import org.offark.app.games.Rules
import org.offark.app.generated.resources.*

/** Ajedrez: full rules (castling, en passant, promotion, check, mate, draws) and a light machine player. */
object Chess {
    const val START = "RNBQKBNR" + "PPPPPPPP" + "................................" + "pppppppp" + "rnbqkbnr"

    /**
     * [board]: 64 chars, a1 first, h8 last; '.' empty, "PNBRQK" white (seat 0), lowercase black (seat 1).
     * [castle]: the rights left, as in FEN ("KQkq", "" for none). [ep]: square a pawn may be taken on en
     * passant, -1 none. [half]: moves since the last capture or pawn move (50-move rule).
     */
    @Serializable
    data class State(
        val board: String = START,
        val next: Int = 0,
        val castle: String = "KQkq",
        val ep: Int = -1,
        val half: Int = 0,
        val full: Int = 1,
        val last: List<Int>? = null,
    )

    /** [promo]: "q", "r", "b" or "n" when a pawn reaches the last rank. */
    @Serializable
    data class Move(val from: Int, val to: Int, val promo: String? = null)

    enum class End { MATE, STALEMATE, FIFTY, MATERIAL }

    private const val LETTERS = ".PNBRQK"

    internal fun pos(s: State): Pos {
        val b = IntArray(64) { i ->
            val c = s.board[i]
            val t = LETTERS.indexOf(c.uppercaseChar())
            if (t <= 0) 0 else if (c.isUpperCase()) t else -t
        }
        var c = 0
        if ('K' in s.castle) c = c or 1
        if ('Q' in s.castle) c = c or 2
        if ('k' in s.castle) c = c or 4
        if ('q' in s.castle) c = c or 8
        return Pos(b, s.next == 0, c, s.ep, s.half)
    }

    internal fun state(p: Pos, full: Int, last: List<Int>?): State {
        val board = CharArray(64) { i ->
            val v = p.b[i]
            if (v == 0) '.' else if (v > 0) LETTERS[v] else LETTERS[-v].lowercaseChar()
        }.concatToString()
        val castle = buildString {
            if (p.castle and 1 != 0) append('K')
            if (p.castle and 2 != 0) append('Q')
            if (p.castle and 4 != 0) append('k')
            if (p.castle and 8 != 0) append('q')
        }
        return State(board, if (p.white) 0 else 1, castle, p.ep, p.half, full, last)
    }

    private val PROMOS = mapOf("q" to 5, "r" to 4, "b" to 3, "n" to 2)

    internal fun encode(m: Move): Int = m.from or (m.to shl 6) or ((m.promo?.let { PROMOS[it] } ?: 0) shl 12)

    internal fun decode(m: Int): Move {
        val promo = (m shr 12) and 7
        return Move(m and 63, (m shr 6) and 63, if (promo == 0) null else PROMOS.entries.first { it.value == promo }.key)
    }

    fun legalMoves(s: State): List<Move> = pos(s).legal().map(::decode)

    fun inCheck(s: State): Boolean = pos(s).inCheck()

    /** Cached: the header and the board ask for it several times per frame. */
    private var endCache: Pair<State, End?>? = null

    fun end(s: State): End? {
        endCache?.let { if (it.first == s) return it.second }
        val p = pos(s)
        val e = when {
            p.legal().isEmpty() -> if (p.inCheck()) End.MATE else End.STALEMATE
            s.half >= 100 -> End.FIFTY
            p.insufficient() -> End.MATERIAL
            else -> null
        }
        endCache = s to e
        return e
    }

    val rules = object : Rules<State, Move> {
        override val stateSerializer = State.serializer()
        override val moveSerializer = Move.serializer()
        override fun start(players: Int, rnd: Random) = State()
        override fun turn(s: State) = if (end(s) == null) setOf(s.next) else emptySet()

        override fun apply(s: State, seat: Int, m: Move, rnd: Random): State? {
            if (seat != s.next || end(s) != null) return null
            val p = pos(s)
            val code = encode(m)
            if (code !in p.legal()) return null
            p.make(code)
            return state(p, if (seat == 1) s.full + 1 else s.full, listOf(m.from, m.to))
        }

        override fun winners(s: State): List<Int>? = when (end(s)) {
            null -> null
            End.MATE -> listOf(1 - s.next)
            else -> emptyList()
        }

        override fun ai(s: State, seat: Int, rnd: Random): Move? {
            if (seat != s.next || end(s) != null) return null
            return pos(s).choose(rnd)?.let(::decode)
        }

        /** Random legal moves: GamesTest plays many whole games, the search would be too slow there. */
        override fun anyMove(s: State, seat: Int, rnd: Random): Move? =
            if (seat != s.next) null else legalMoves(s).randomOrNull(rnd)

        // Emoji circles, not chess glyphs: those depend on the phone's fonts.
        override fun score(s: State, seat: Int): String = if (seat == 0) "⚪" else "⚫"
    }

    val def = GameDef(
        id = "ajedrez", emoji = "♟️", title = Res.string.game_ajedrez, subtitle = Res.string.game_ajedrez_sub,
        rules = rules, players = 2..2, help = Res.string.game_ajedrez_help,
    ) { b -> BoardUi(b) }

    // ------------------------------------------------------------------ board
    private val LIGHT = Color(0xFFEFDDB8)
    private val DARK = Color(0xFFB58863)

    @Composable
    private fun BoardUi(b: Board<State, Move>) {
        val s = b.view
        val legal = remember(s) { legalMoves(s) }
        val end = remember(s) { end(s) }
        val check = remember(s) { end == null && inCheck(s) }
        var sel by remember(s) { mutableStateOf<Int?>(null) }
        var promoAt by remember(s) { mutableStateOf<Pair<Int, Int>?>(null) }
        val flipped = b.me == 1
        val canPlay = b.myTurn && end == null
        val targets = sel?.let { f -> legal.filter { it.from == f }.map { it.to }.toSet() } ?: emptySet()
        val kingInCheck = if (check) s.board.indexOf(if (s.next == 0) 'K' else 'k') else -1
        val primary = MaterialTheme.colorScheme.primary

        fun tap(sq: Int) {
            if (!canPlay) return
            val from = sel
            if (from != null && sq in targets) {
                val ms = legal.filter { it.from == from && it.to == sq }
                if (ms.size > 1) promoAt = from to sq else b.play(ms.first())
                return
            }
            promoAt = null
            sel = if (sq != from && legal.any { it.from == sq }) sq else null
        }

        Column(
            Modifier.fillMaxWidth().widthIn(max = 480.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            val status = when (end) {
                End.MATE -> stringResource(Res.string.game_ajedrez_mate)
                End.STALEMATE -> stringResource(Res.string.game_ajedrez_stalemate)
                End.FIFTY -> stringResource(Res.string.game_ajedrez_fifty)
                End.MATERIAL -> stringResource(Res.string.game_ajedrez_material)
                null -> if (check) stringResource(Res.string.game_ajedrez_check) else null
            }
            if (status != null) Text(
                status, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center,
                color = if (end == null) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface,
            )
            BoxWithConstraints(Modifier.fillMaxWidth().aspectRatio(1f).border(2.dp, MaterialTheme.colorScheme.outline)) {
                val label = with(LocalDensity.current) { (maxWidth / 8 * 0.2f).toSp() }
                val inset = maxWidth / 8 * 0.06f
                Column(Modifier.fillMaxSize()) {
                    for (row in 0..7) Row(Modifier.fillMaxWidth().weight(1f)) {
                        for (col in 0..7) {
                            val rank = if (flipped) row else 7 - row
                            val file = if (flipped) 7 - col else col
                            val sq = rank * 8 + file
                            val c = s.board[sq]
                            val base = if ((rank + file) % 2 == 0) DARK else LIGHT
                            Box(
                                Modifier.weight(1f).fillMaxHeight().background(base)
                                    .background(
                                        when {
                                            sq == sel -> primary.copy(alpha = 0.55f)
                                            sq == kingInCheck -> MaterialTheme.colorScheme.error.copy(alpha = 0.6f)
                                            s.last?.contains(sq) == true -> primary.copy(alpha = 0.28f)
                                            else -> Color.Transparent
                                        },
                                    )
                                    .clickable(enabled = canPlay) { tap(sq) }
                                    .semantics { contentDescription = "${"abcdefgh"[file]}${rank + 1}: ${if (c == '.') "-" else c}" },
                                contentAlignment = Alignment.Center,
                            ) {
                                if (c != '.') ChessPieces.Piece(c, Modifier.fillMaxSize().padding(inset))
                                // Coordinates on the edge squares, as on a real board.
                                val ink = if (base == DARK) LIGHT else DARK
                                if (col == 0) Text("${rank + 1}", fontSize = label, color = ink, modifier = Modifier.align(Alignment.TopStart).padding(start = 2.dp))
                                if (row == 7) Text("${"abcdefgh"[file]}", fontSize = label, color = ink, modifier = Modifier.align(Alignment.BottomEnd).padding(end = 2.dp))
                                if (sq in targets) {
                                    if (c == '.') Box(Modifier.size(14.dp).background(primary.copy(alpha = 0.7f), CircleShape))
                                    else Box(Modifier.fillMaxSize().border(3.dp, primary, CircleShape))
                                }
                            }
                        }
                    }
                }
            }
            promoAt?.let { (from, to) ->
                Text(stringResource(Res.string.game_ajedrez_promote), style = MaterialTheme.typography.titleMedium)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    val names = listOf(
                        "q" to Res.string.game_ajedrez_queen, "r" to Res.string.game_ajedrez_rook,
                        "b" to Res.string.game_ajedrez_bishop, "n" to Res.string.game_ajedrez_knight,
                    )
                    for ((p, name) in names) {
                        val label = stringResource(name)
                        val white = s.next == 0
                        Box(
                            Modifier.size(56.dp).clip(RoundedCornerShape(10.dp)).background(LIGHT)
                                .border(2.dp, primary, RoundedCornerShape(10.dp))
                                .clickable { b.play(Move(from, to, p)) }.padding(6.dp)
                                .semantics { contentDescription = label },
                        ) { ChessPieces.Piece(if (white) p.uppercase()[0] else p[0], Modifier.fillMaxSize()) }
                    }
                }
            }
        }
    }
}
