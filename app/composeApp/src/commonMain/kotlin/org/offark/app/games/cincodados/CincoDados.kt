package org.offark.app.games.cincodados

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlin.random.Random
import kotlinx.serialization.Serializable
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource
import org.offark.app.games.Board
import org.offark.app.games.GameDef
import org.offark.app.games.Rules
import org.offark.app.games.isYou
import org.offark.app.games.seatName
import org.offark.app.games.dice.DieFace
import org.offark.app.generated.resources.*

/**
 * Cinco dados: the traditional poker-dice family game, 1–6 players. Each turn up to 3 rolls of 5 dice,
 * keeping any between rolls, then the result is written in one free box of the score sheet (0 if it does not
 * fit). 13 boxes, so 13 rounds; 63 or more in the 1–6 boxes gives a bonus of 35. Highest total wins.
 */
object CincoDados {
    const val CATS = 13
    const val ROLLS = 3
    const val BONUS_AT = 63
    const val BONUS = 35
    const val TRIO = 6; const val POKER = 7; const val FULL = 8; const val SHORT = 9; const val LONG = 10; const val FIVE = 11; const val CHANCE = 12

    @Serializable
    data class State(
        /** Score sheet per seat: [CATS] boxes, -1 = still free. */
        val sheet: List<List<Int>>,
        /** The 5 dice, 0 before the first roll of a turn. */
        val dice: List<Int> = List(5) { 0 },
        /** Dice kept on the last roll (shown highlighted). */
        val held: List<Boolean> = List(5) { false },
        val rolls: Int = 0,
        val next: Int = 0,
        /** The last box written: by whom, which, how many points (-1 = none yet). */
        val lastSeat: Int = -1,
        val lastCat: Int = -1,
        val lastPoints: Int = 0,
    ) {
        val n: Int get() = sheet.size
        val over: Boolean get() = sheet.all { s -> s.all { it >= 0 } }
    }

    /** Roll, keeping the dice marked in [keep] (ignored on the first roll), or write the dice in box [cat]. */
    @Serializable
    data class Move(val keep: List<Boolean> = emptyList(), val cat: Int = -1)

    /** Points of [dice] in box [cat]. */
    fun scoreFor(cat: Int, dice: List<Int>): Int {
        val counts = IntArray(7).also { c -> dice.forEach { c[it]++ } }
        val max = counts.max()
        val sum = dice.sum()
        val faces = dice.toSet()
        fun run(vararg f: Int) = f.all { it in faces }
        return when (cat) {
            in 0..5 -> counts[cat + 1] * (cat + 1)
            TRIO -> if (max >= 3) sum else 0
            POKER -> if (max >= 4) sum else 0
            FULL -> if (counts.filter { it > 0 }.sorted() == listOf(2, 3)) 25 else 0
            SHORT -> if (run(1, 2, 3, 4) || run(2, 3, 4, 5) || run(3, 4, 5, 6)) 30 else 0
            LONG -> if (run(1, 2, 3, 4, 5) || run(2, 3, 4, 5, 6)) 40 else 0
            FIVE -> if (max == 5) 50 else 0
            CHANCE -> sum
            else -> 0
        }
    }

    fun upper(sheet: List<Int>): Int = (0..5).sumOf { sheet[it].coerceAtLeast(0) }
    fun bonus(sheet: List<Int>): Int = if (upper(sheet) >= BONUS_AT) BONUS else 0
    fun total(sheet: List<Int>): Int = sheet.sumOf { it.coerceAtLeast(0) } + bonus(sheet)
    fun round(s: State): Int = (s.sheet.minOf { sh -> sh.count { it >= 0 } } + 1).coerceAtMost(CATS)

    /** What an average box is worth: the machine compares against it. */
    private val PAR = listOf(3, 6, 9, 12, 15, 18, 17, 10, 15, 18, 15, 8, 21)

    /** How good [dice] are for the free boxes of [sheet] (best box, compared with its par). */
    private fun value(dice: List<Int>, sheet: List<Int>): Double =
        (0 until CATS).filter { sheet[it] < 0 }.maxOf { c ->
            val p = scoreFor(c, dice)
            // Upper boxes help the bonus when they reach three of a kind.
            val extra = if (c <= 5 && p >= (c + 1) * 3) 4 else 0
            (p - PAR[c] + extra).toDouble()
        }

    private fun bestCat(dice: List<Int>, sheet: List<Int>): Int =
        (0 until CATS).filter { sheet[it] < 0 }.maxBy { c ->
            val p = scoreFor(c, dice)
            p - PAR[c] + (if (c <= 5 && p >= (c + 1) * 3) 4 else 0)
        }

    val rules = object : Rules<State, Move> {
        override val stateSerializer = State.serializer()
        override val moveSerializer = Move.serializer()

        override fun start(players: Int, rnd: Random) = State(sheet = List(players.coerceIn(1, 6)) { List(CATS) { -1 } })

        override fun turn(s: State) = if (s.over) emptySet() else setOf(s.next)

        override fun apply(s: State, seat: Int, m: Move, rnd: Random): State? {
            if (s.over || seat != s.next) return null
            if (m.cat < 0) {
                if (s.rolls >= ROLLS) return null
                val keep = if (s.rolls == 0 || m.keep.size != 5) List(5) { false } else m.keep
                if (keep.all { it }) return null
                val dice = s.dice.mapIndexed { i, d -> if (keep[i]) d else rnd.nextInt(1, 7) }
                return s.copy(dice = dice, held = keep, rolls = s.rolls + 1)
            }
            if (s.rolls == 0 || m.cat !in 0 until CATS || s.sheet[seat][m.cat] >= 0) return null
            val pts = scoreFor(m.cat, s.dice)
            val sheet = s.sheet.toMutableList().also { it[seat] = it[seat].toMutableList().also { b -> b[m.cat] = pts } }
            return State(sheet = sheet, next = (seat + 1) % s.n, lastSeat = seat, lastCat = m.cat, lastPoints = pts)
        }

        override fun winners(s: State): List<Int>? {
            if (!s.over) return null
            val totals = s.sheet.map(::total)
            val best = totals.max()
            val top = totals.indices.filter { totals[it] == best }
            return if (s.n > 1 && top.size == s.n) emptyList() else top
        }

        override fun ai(s: State, seat: Int, rnd: Random): Move? {
            if (s.over || seat != s.next) return null
            if (s.rolls == 0) return Move()
            val sheet = s.sheet[seat]
            if (s.rolls >= ROLLS) return Move(cat = bestCat(s.dice, sheet))
            val now = value(s.dice, sheet)
            var bestEv = Double.NEGATIVE_INFINITY
            var bestMask = 0
            for (mask in 0 until 31) { // 31 = keep all: that is just scoring now
                var sum = 0.0
                repeat(SAMPLES) {
                    val d = s.dice.mapIndexed { i, v -> if (mask and (1 shl i) != 0) v else rnd.nextInt(1, 7) }
                    sum += value(d, sheet)
                }
                val ev = sum / SAMPLES
                if (ev > bestEv) { bestEv = ev; bestMask = mask }
            }
            // A second roll left is worth a bit more than the one-step estimate.
            val lift = if (s.rolls == 1) 2.0 else 0.0
            if (now >= bestEv + lift) return Move(cat = bestCat(s.dice, sheet))
            return Move(keep = List(5) { bestMask and (1 shl it) != 0 })
        }

        /** Random play for the tests (the machine works too, but this is quicker). */
        override fun anyMove(s: State, seat: Int, rnd: Random): Move? {
            if (s.over || seat != s.next) return null
            if (s.rolls == 0 || (s.rolls < ROLLS && rnd.nextBoolean())) return Move(keep = List(5) { rnd.nextInt(3) == 0 }.let { k -> if (k.all { it }) List(5) { false } else k })
            return Move(cat = (0 until CATS).filter { s.sheet[seat][it] < 0 }.random(rnd))
        }

        override fun score(s: State, seat: Int): String = total(s.sheet[seat]).toString()
    }

    private const val SAMPLES = 40

    val def = GameDef(
        id = "cinco-dados", emoji = "🎲", title = Res.string.game_dados, subtitle = Res.string.game_dados_sub,
        rules = rules, players = 1..6, help = Res.string.game_dados_help,
    ) { b -> BoardUi(b) }

    private val CAT_NAMES: List<StringResource> = listOf(
        Res.string.game_dados_c0, Res.string.game_dados_c1, Res.string.game_dados_c2, Res.string.game_dados_c3,
        Res.string.game_dados_c4, Res.string.game_dados_c5, Res.string.game_dados_c6, Res.string.game_dados_c7,
        Res.string.game_dados_c8, Res.string.game_dados_c9, Res.string.game_dados_c10, Res.string.game_dados_c11,
        Res.string.game_dados_c12,
    )

    @Composable
    private fun BoardUi(b: Board<State, Move>) {
        val v = b.view
        val cs = MaterialTheme.colorScheme
        val you = stringResource(Res.string.games_you)
        fun name(seat: Int) = b.seatName(seat, you)
        var keep by remember(v.next, v.rolls, v.dice) { mutableStateOf(if (v.rolls > 0 && v.held.size == 5) v.held else List(5) { false }) }
        val canKeep = b.myTurn && v.rolls in 1 until ROLLS
        val canScore = b.myTurn && v.rolls > 0
        Column(
            Modifier.fillMaxWidth().widthIn(max = 520.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(stringResource(Res.string.game_dados_round, round(v), CATS), style = MaterialTheme.typography.titleMedium)
            if (v.n == 1) Text(stringResource(Res.string.game_dados_solo), style = MaterialTheme.typography.bodyMedium, color = cs.onSurfaceVariant, textAlign = TextAlign.Center)
            if (v.lastSeat >= 0) Text(
                if (b.isYou(v.lastSeat)) stringResource(Res.string.game_dados_last_you, stringResource(CAT_NAMES[v.lastCat]), v.lastPoints)
                else stringResource(Res.string.game_dados_last, name(v.lastSeat), stringResource(CAT_NAMES[v.lastCat]), v.lastPoints),
                style = MaterialTheme.typography.bodyMedium, color = cs.onSurfaceVariant,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                v.dice.forEachIndexed { i, d ->
                    val held = if (canKeep) keep[i] else v.rolls > 1 && v.held.getOrElse(i) { false }
                    DieFace(d, size = 54.dp, held = held, onClick = if (canKeep) ({ keep = keep.toMutableList().also { it[i] = !it[i] } }) else null)
                }
            }
            if (b.myTurn) {
                Text(
                    stringResource(
                        when {
                            v.rolls == 0 -> Res.string.game_dados_first
                            v.rolls < ROLLS -> Res.string.game_dados_keep_hint
                            else -> Res.string.game_dados_score_hint
                        },
                    ),
                    style = MaterialTheme.typography.titleSmall, color = cs.primary, textAlign = TextAlign.Center,
                )
                Button(
                    onClick = { b.play(Move(keep = keep)) },
                    enabled = v.rolls < ROLLS && !(v.rolls > 0 && keep.all { it }),
                    modifier = Modifier.heightIn(min = 48.dp),
                ) { Text(stringResource(Res.string.game_dados_roll, ROLLS - v.rolls)) }
            }
            Sheet(v, b.me, canScore, ::name) { c -> b.play(Move(cat = c)) }
        }
    }

    @Composable
    private fun Sheet(v: State, me: Int, canScore: Boolean, name: (Int) -> String, onScore: (Int) -> Unit) {
        val cs = MaterialTheme.colorScheme
        val nameW = 112.dp
        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(cs.surfaceContainerLow).padding(6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.widthIn(min = nameW, max = nameW))
                for (p in 0 until v.n) Text(
                    name(p), Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center,
                    style = MaterialTheme.typography.labelMedium, fontWeight = if (p == v.next) FontWeight.Bold else FontWeight.Normal,
                    color = if (p == v.next) cs.primary else cs.onSurface,
                )
            }
            for (c in 0 until CATS) {
                if (c == TRIO) BonusRow(v, nameW)
                Row(Modifier.heightIn(min = 40.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(stringResource(CAT_NAMES[c]), Modifier.widthIn(min = nameW, max = nameW), style = MaterialTheme.typography.bodyMedium)
                    for (p in 0 until v.n) {
                        val got = v.sheet[p][c]
                        val mine = canScore && p == me && p == v.next && got < 0
                        Box(
                            Modifier.weight(1f).heightIn(min = 40.dp).padding(2.dp).clip(RoundedCornerShape(8.dp))
                                .background(if (mine) cs.primaryContainer else cs.surfaceContainerLow)
                                .then(if (mine) Modifier.clickable { onScore(c) } else Modifier),
                            contentAlignment = Alignment.Center,
                        ) {
                            when {
                                got >= 0 -> Text("$got", style = MaterialTheme.typography.bodyMedium)
                                mine -> Text("${scoreFor(c, v.dice)}", color = cs.onPrimaryContainer, fontWeight = FontWeight.Bold)
                                else -> Text("·", color = cs.outline)
                            }
                        }
                    }
                }
            }
            HorizontalDivider()
            Row(Modifier.heightIn(min = 40.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(Res.string.game_dados_total), Modifier.widthIn(min = nameW, max = nameW), fontWeight = FontWeight.Bold)
                for (p in 0 until v.n) Text("${total(v.sheet[p])}", Modifier.weight(1f), textAlign = TextAlign.Center, fontWeight = FontWeight.Bold)
            }
        }
    }

    @Composable
    private fun BonusRow(v: State, nameW: androidx.compose.ui.unit.Dp) {
        val cs = MaterialTheme.colorScheme
        Row(Modifier.heightIn(min = 36.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(Res.string.game_dados_bonus, BONUS_AT), Modifier.widthIn(min = nameW, max = nameW), style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant)
            for (p in 0 until v.n) {
                val sh = v.sheet[p]
                Text(
                    if (bonus(sh) > 0) "+$BONUS" else "${upper(sh)}/$BONUS_AT", Modifier.weight(1f), textAlign = TextAlign.Center,
                    style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant,
                )
            }
        }
    }
}
