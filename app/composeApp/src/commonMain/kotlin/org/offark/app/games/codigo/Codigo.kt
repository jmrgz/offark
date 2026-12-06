package org.offark.app.games.codigo

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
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
import org.jetbrains.compose.resources.stringResource
import org.offark.app.games.Board
import org.offark.app.games.GameDef
import org.offark.app.games.Rules
import org.offark.app.games.SeatKind
import org.offark.app.generated.resources.*

/**
 * Código secreto: break a code of 4 pegs from 6 colours (repeats allowed) in 10 tries. After each try you
 * learn how many pegs are the right colour in the right place (black) and how many are the right colour
 * in the wrong place (white). With 1 player the phone makes the code; with 2 each makes a code for the
 * other and both try in turn: whoever breaks it in fewer tries wins.
 */
object Codigo {
    const val PEGS = 4
    const val COLORS = 6
    const val TRIES = 10
    const val HIDDEN = "????"
    /** The colours, as circles that read the same in light and dark themes. */
    val DOTS = listOf("🔴", "🔵", "🟢", "🟡", "🟣", "🟠")

    /** The same colours, drawn: the pegs do not depend on the phone's emoji font. */
    val PEG_COLORS = listOf(
        Color(0xFFE53935), Color(0xFF1E88E5), Color(0xFF43A047), Color(0xFFFDD835), Color(0xFF8E24AA), Color(0xFFFB8C00),
    )

    /** A try: the guess [g] (digits 0..5) and its [b]lack and [w]hite pegs. */
    @Serializable
    data class Try(val g: String, val b: Int, val w: Int)

    /**
     * [codes]: the code each seat has to break ("" not made yet; [HIDDEN] in a view). With 2 players the
     * other seat makes it. [tries]: each seat's tries.
     */
    @Serializable
    data class State(
        val players: Int = 1,
        val codes: List<String>,
        val tries: List<List<Try>>,
        val next: Int = 0,
    )

    /** A code: the one made for the other player while setting up, a guess afterwards. */
    @Serializable
    data class Move(val code: String)

    fun isCode(c: String) = c.length == PEGS && c.all { it in '0' until '0' + COLORS }

    /** Black and white pegs for [guess] against [secret]. */
    fun feedback(secret: String, guess: String): Pair<Int, Int> {
        var black = 0
        val s = IntArray(COLORS); val g = IntArray(COLORS)
        for (i in 0 until PEGS) {
            if (secret[i] == guess[i]) black++
            else { s[secret[i] - '0']++; g[guess[i] - '0']++ }
        }
        return black to (0 until COLORS).sumOf { minOf(s[it], g[it]) }
    }

    fun randomCode(rnd: Random) = (1..PEGS).map { '0' + rnd.nextInt(COLORS) }.joinToString("")

    private val ALL: List<String> by lazy {
        (0 until 1296).map { n -> (0 until PEGS).map { k -> '0' + (n / pow6(k)) % COLORS }.joinToString("") }
    }
    private fun pow6(k: Int): Int { var p = 1; repeat(k) { p *= COLORS }; return p }

    fun solved(s: State, seat: Int) = s.tries[seat].any { it.b == PEGS }
    fun done(s: State, seat: Int) = solved(s, seat) || s.tries[seat].size >= TRIES
    private fun settingUp(s: State) = s.codes.any { it.isEmpty() }

    val rules = object : Rules<State, Move> {
        override val stateSerializer = State.serializer()
        override val moveSerializer = Move.serializer()
        override fun start(players: Int, rnd: Random): State {
            val p = players.coerceIn(1, 2)
            return State(p, codes = if (p == 1) listOf(randomCode(rnd)) else listOf("", ""), tries = List(p) { emptyList() })
        }

        override fun turn(s: State): Set<Int> = when {
            settingUp(s) -> (0 until s.players).filter { s.codes[1 - it].isEmpty() }.toSet()
            winners(s) == null -> setOf(s.next)
            else -> emptySet()
        }

        override fun apply(s: State, seat: Int, m: Move, rnd: Random): State? {
            if (seat !in turn(s) || !isCode(m.code)) return null
            if (settingUp(s)) return s.copy(codes = s.codes.toMutableList().also { it[1 - seat] = m.code })
            val (b, w) = feedback(s.codes[seat], m.code)
            val tries = s.tries.toMutableList().also { it[seat] = it[seat] + Try(m.code, b, w) }
            val after = s.copy(tries = tries)
            val other = (seat + 1) % s.players
            return after.copy(next = if (!done(after, other)) other else seat)
        }

        override fun winners(s: State): List<Int>? {
            if (s.players == 1) return when { solved(s, 0) -> listOf(0); s.tries[0].size >= TRIES -> emptyList(); else -> null }
            if (settingUp(s)) return null
            val n = s.tries.map { it.size }
            for (a in 0..1) {
                val o = 1 - a
                // Broken in n[a] tries; the other has had as many and has not: it cannot do better.
                if (solved(s, a) && !solved(s, o) && (n[o] >= n[a] || done(s, o))) return listOf(a)
            }
            if (!done(s, 0) || !done(s, 1)) return null
            return when {
                solved(s, 0) && solved(s, 1) && n[0] != n[1] -> listOf(if (n[0] < n[1]) 0 else 1)
                else -> emptyList()
            }
        }

        /** A seat never sees the code it has to break (the one it made, yes); all is shown at the end. */
        override fun view(s: State, seat: Int): State {
            if (winners(s) != null) return s
            return s.copy(codes = s.codes.mapIndexed { i, c -> if (c.isEmpty() || (s.players == 2 && seat in 0..1 && i != seat)) c else HIDDEN })
        }

        /** Makes a random code, then guesses a code consistent with every answer so far. */
        override fun ai(s: State, seat: Int, rnd: Random): Move? {
            if (seat !in turn(s)) return null
            if (settingUp(s)) return Move(randomCode(rnd))
            val mine = s.tries[seat]
            if (mine.isEmpty()) return Move(randomCode(rnd))
            val ok = ALL.filter { c -> mine.all { t -> feedback(c, t.g) == (t.b to t.w) } }
            return Move(ok.ifEmpty { ALL }.random(rnd))
        }

        override fun score(s: State, seat: Int): String? =
            if (settingUp(s)) null else "${s.tries[seat].size}/$TRIES" + if (solved(s, seat)) " ✓" else ""
    }

    val def = GameDef(
        id = "codigo-secreto", emoji = "🔐", title = Res.string.game_codigo, subtitle = Res.string.game_codigo_sub,
        rules = rules, players = 1..2, hidden = true, help = Res.string.game_codigo_help,
    ) { b -> BoardUi(b) }

    // ---------------------------------------------------------------- board
    @Composable
    private fun BoardUi(b: Board<State, Move>) {
        val s = b.view
        val me = b.me
        val cs = MaterialTheme.colorScheme
        Column(Modifier.fillMaxWidth().widthIn(max = 480.dp), verticalArrangement = Arrangement.spacedBy(10.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            if (me !in 0 until s.players) {
                for (seat in 0 until s.players) TriesList(s.tries[seat], b.seats.getOrNull(seat)?.name ?: "")
                return@Column
            }
            val other = 1 - me
            if (s.codes.any { it.isEmpty() }) {
                if (s.codes[other].isEmpty() && b.seats.getOrNull(other)?.kind == SeatKind.AI) {
                    // Against the machine you only guess: its code (the one you would make for it) is drawn
                    // at random, and the machine makes yours, so you start guessing straight away.
                    val play = rememberUpdatedState(b.play)
                    LaunchedEffect(b.myTurn) { if (b.myTurn) play.value(Move(randomCode(Random.Default))) }
                } else if (s.codes[other].isEmpty()) {
                    Text(stringResource(Res.string.game_codigo_make, b.seats.getOrNull(other)?.name ?: ""), style = MaterialTheme.typography.titleMedium)
                    Entry(b.myTurn, stringResource(Res.string.game_codigo_save)) { b.play(Move(it)) }
                } else {
                    Text(stringResource(Res.string.game_codigo_wait), style = MaterialTheme.typography.titleMedium, color = cs.onSurfaceVariant)
                }
                return@Column
            }
            if (s.codes[me] != HIDDEN) {
                Text(stringResource(Res.string.game_codigo_secret), style = MaterialTheme.typography.titleMedium)
                Pegs(s.codes[me])
            }
            Text(stringResource(Res.string.game_codigo_legend), style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant)
            TriesList(s.tries[me], if (s.players == 2) stringResource(Res.string.game_codigo_yours) else null)
            if (!done(s, me)) Entry(b.myTurn, stringResource(Res.string.game_codigo_try)) { b.play(Move(it)) }
            if (s.players == 2) {
                Text(stringResource(Res.string.game_codigo_your_code), style = MaterialTheme.typography.titleMedium)
                Pegs(s.codes[other])
                TriesList(s.tries[other], b.seats.getOrNull(other)?.name ?: "")
            }
        }
    }

    @Composable
    private fun Pegs(code: String) {
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            for (ch in code) Peg(ch - '0', 30.dp)
        }
    }

    @Composable
    private fun TriesList(tries: List<Try>, title: String?) {
        val cs = MaterialTheme.colorScheme
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            if (title != null) Text(title, style = MaterialTheme.typography.titleMedium)
            if (tries.isEmpty()) Text("—", color = cs.onSurfaceVariant)
            tries.forEachIndexed { i, t ->
                Row(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).background(if (t.b == PEGS) cs.primaryContainer else cs.surfaceContainerHigh)
                        .padding(horizontal = 10.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text("${i + 1}.", modifier = Modifier.widthIn(min = 28.dp), color = cs.onSurfaceVariant)
                    for (ch in t.g) Peg(ch - '0', 24.dp)
                    Text(
                        "●".repeat(t.b) + "○".repeat(t.w) + if (t.b + t.w == 0) "–" else "",
                        modifier = Modifier.weight(1f).semantics { contentDescription = "${t.b} / ${t.w}" },
                        fontSize = 18.sp, fontWeight = FontWeight.Bold, color = cs.onSurface,
                        textAlign = androidx.compose.ui.text.style.TextAlign.End,
                    )
                }
            }
        }
    }

    /** One peg: a coloured disc with a dark ring; an unknown one (a hidden code) is an empty ring. */
    @Composable
    private fun Peg(i: Int, size: Dp, label: String = DOTS.getOrElse(i) { "?" }) {
        val known = i in PEG_COLORS.indices
        Box(
            Modifier.size(size).clip(CircleShape)
                .background(if (known) PEG_COLORS[i] else MaterialTheme.colorScheme.surfaceContainerHighest)
                .border(1.5.dp, if (known) Color(0x99000000) else MaterialTheme.colorScheme.outline, CircleShape)
                .semantics { contentDescription = label },
        )
    }

    /** Four slots and the six colours: tap a colour to fill the next slot, tap a slot to empty it. */
    @Composable
    private fun Entry(enabled: Boolean, action: String, onDone: (String) -> Unit) {
        var slots by remember { mutableStateOf(List(PEGS) { -1 }) }
        val cs = MaterialTheme.colorScheme
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                for (k in 0 until PEGS) Box(
                    Modifier.weight(1f).heightIn(min = 52.dp).clip(RoundedCornerShape(10.dp)).background(cs.surfaceContainerHighest)
                        .border(1.dp, cs.outlineVariant, RoundedCornerShape(10.dp))
                        .clickable(enabled = enabled && slots[k] >= 0) { slots = slots.toMutableList().also { it[k] = -1 } },
                    contentAlignment = Alignment.Center,
                ) { if (slots[k] >= 0) Peg(slots[k], 32.dp) else Text("·", fontSize = 28.sp, color = cs.onSurfaceVariant) }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                DOTS.forEachIndexed { i, d ->
                    Box(
                        Modifier.weight(1f).aspectRatio(1f).widthIn(min = 40.dp).clip(CircleShape).background(cs.surfaceContainer)
                            .clickable(enabled = enabled && -1 in slots) { val k = slots.indexOf(-1); slots = slots.toMutableList().also { it[k] = i } },
                        contentAlignment = Alignment.Center,
                    ) { Peg(i, 34.dp, d) }
                }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = { slots = List(PEGS) { -1 } }, enabled = enabled, modifier = Modifier.weight(1f).heightIn(min = 48.dp)) {
                    Text(stringResource(Res.string.game_codigo_clear))
                }
                FilledTonalButton(
                    onClick = { onDone(slots.joinToString("") { "$it" }); slots = List(PEGS) { -1 } },
                    enabled = enabled && -1 !in slots, modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                ) { Text(action) }
            }
        }
    }
}
