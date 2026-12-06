package org.offark.app.games.quiz

import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.random.Random
import kotlinx.serialization.Serializable
import org.jetbrains.compose.resources.ExperimentalResourceApi
import org.jetbrains.compose.resources.stringResource
import org.offark.app.data.AppSettings
import org.offark.app.games.Board
import org.offark.app.games.GameDef
import org.offark.app.games.GameJson
import org.offark.app.games.LocalGameLink
import org.offark.app.games.Rules
import org.offark.app.games.SeatKind
import org.offark.app.generated.resources.*
import org.offark.app.tools.ui.BigButton
import org.offark.app.ui.LocalBrand

/**
 * Quiz de supervivencia, 1 to 8 players: ten questions taken from OffArk's own guides. Everyone answers
 * the same question at once; when all have answered, the right answer, who got it and why are shown, and
 * anyone moves on. One point per right answer.
 *
 * The state carries only question ids, option order and answers: each phone shows the texts in its own
 * language ([QuizTexts], `files/games/quiz/<lang>.json`). The bank ([QuizBank]) is in Kotlin because the
 * rules are synchronous.
 */
object Quiz {
    const val ROUND = 10
    const val OPTIONS = 4
    /** Not answered yet. */
    const val NONE = -1
    /** Answered, but hidden from this view until the reveal. */
    const val HIDDEN = -2
    /** [Move.pick] for "Siguiente" after the reveal. */
    const val NEXT = -1
    /** Solo: right answers needed to win. */
    const val SOLO_PASS = 6
    /** How often the machine gets it right. */
    const val MACHINE_RIGHT = 0.65

    /**
     * [questions]: bank ids for this game. [orders]: for each question, the original option shown at each
     * position. [answers]: the position each seat chose for the current question ([NONE], or [HIDDEN] in a
     * view). [scores]: right answers per seat. [reveal]: everyone answered, the solution is on show.
     */
    @Serializable
    data class State(
        val players: Int = 1,
        val questions: List<String> = emptyList(),
        val orders: List<List<Int>> = emptyList(),
        val index: Int = 0,
        val answers: List<Int> = emptyList(),
        val scores: List<Int> = emptyList(),
        val reveal: Boolean = false,
        val done: Boolean = false,
    )

    /** [at]: the question it answers, so a late or doubled tap (two phones pressing "Siguiente") does nothing. */
    @Serializable
    data class Move(val at: Int, val pick: Int)

    fun question(s: State): QuizBank.Q? = s.questions.getOrNull(s.index)?.let { QuizBank.byId[it] }

    /** Position of the right option in the current question, as shown. */
    fun rightPosition(s: State): Int {
        val q = question(s) ?: return -1
        return s.orders.getOrNull(s.index)?.indexOf(q.correct) ?: -1
    }

    val rules = object : Rules<State, Move> {
        override val stateSerializer = State.serializer()
        override val moveSerializer = Move.serializer()

        override fun start(players: Int, rnd: Random): State {
            val qs = QuizBank.all.shuffled(rnd).take(ROUND).map { it.id }
            return State(
                players = players,
                questions = qs,
                orders = qs.map { (0 until OPTIONS).shuffled(rnd) },
                answers = List(players) { NONE },
                scores = List(players) { 0 },
            )
        }

        override fun turn(s: State): Set<Int> = when {
            s.done -> emptySet()
            s.reveal -> (0 until s.players).toSet()
            else -> (0 until s.players).filter { s.answers.getOrNull(it) == NONE }.toSet()
        }

        override fun apply(s: State, seat: Int, m: Move, rnd: Random): State? {
            if (s.done || m.at != s.index || seat !in 0 until s.players) return null
            if (s.reveal) {
                if (m.pick != NEXT) return null
                val next = s.index + 1
                return if (next >= s.questions.size) s.copy(reveal = false, done = true)
                else s.copy(index = next, answers = List(s.players) { NONE }, reveal = false)
            }
            if (m.pick !in 0 until OPTIONS || s.answers[seat] != NONE) return null
            val answers = s.answers.toMutableList().also { it[seat] = m.pick }
            if (answers.any { it == NONE }) return s.copy(answers = answers)
            val right = rightPosition(s)
            val scores = s.scores.mapIndexed { i, v -> if (answers[i] == right) v + 1 else v }
            return s.copy(answers = answers, scores = scores, reveal = true)
        }

        override fun winners(s: State): List<Int>? {
            if (!s.done) return null
            if (s.players == 1) return if (s.scores[0] >= SOLO_PASS) listOf(0) else emptyList()
            val best = s.scores.max()
            val top = s.scores.indices.filter { s.scores[it] == best }
            // Everyone level: a draw. Otherwise the best share the win.
            return if (top.size == s.players) emptyList() else top
        }

        override fun view(s: State, seat: Int): State =
            if (s.reveal || s.done) s
            else s.copy(answers = s.answers.mapIndexed { i, a -> if (i != seat && a != NONE) HIDDEN else a })

        override fun ai(s: State, seat: Int, rnd: Random): Move? {
            // After the reveal the people read the explanation: the machine never moves on for them.
            if (s.done || s.reveal || s.answers.getOrNull(seat) != NONE) return null
            val right = rightPosition(s)
            val pick = if (rnd.nextDouble() < MACHINE_RIGHT) right else (0 until OPTIONS).filter { it != right }.random(rnd)
            return Move(s.index, pick)
        }

        override fun anyMove(s: State, seat: Int, rnd: Random): Move? = when {
            s.done -> null
            s.reveal -> Move(s.index, NEXT)
            else -> ai(s, seat, rnd)
        }

        override fun score(s: State, seat: Int): String? =
            s.scores.getOrNull(seat)?.let { if (s.players == 1) "$it/${s.questions.size}" else "$it ✓" }
    }

    val def = GameDef(
        id = "quiz", emoji = "🧠", title = Res.string.game_quiz, subtitle = Res.string.game_quiz_sub,
        rules = rules, players = 1..8, help = Res.string.game_quiz_help,
    ) { b -> BoardUi(b) }

    /** Category of a guide -> emoji shown with the question. */
    val CATEGORY_EMOJI = mapOf(
        "agua" to "💧", "primeros_auxilios" to "🩹", "salud" to "🩺", "fuego_energia" to "🔥", "refugio" to "⛺",
        "nudos" to "🪢", "higiene" to "🧼", "orientacion" to "🧭", "naturaleza" to "🌲", "senales" to "📻",
        "emergencia" to "🚨", "comida" to "🥫", "preparacion" to "🎒", "evacuacion" to "🚗",
        "huerto_animales" to "🌱", "mascotas" to "🐾", "vulnerables" to "🤝",
    )

    @Composable
    private fun BoardUi(b: Board<State, Move>) {
        val s = b.view
        val lang = AppSettings.effectiveLanguage
        val texts by produceState<Map<String, QuizTexts.Text>?>(QuizTexts.cached(lang), lang) { value = QuizTexts.load(lang) }
        val q = question(s)
        val t = texts?.get(s.questions.getOrNull(s.index))
        Column(Modifier.fillMaxWidth().widthIn(max = 520.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            when {
                s.done -> Summary(b)
                q == null || t == null -> Text("…")
                else -> Playing(b, q, t)
            }
        }
    }

    @Composable
    private fun Playing(b: Board<State, Move>, q: QuizBank.Q, t: QuizTexts.Text) {
        val s = b.view
        val cs = MaterialTheme.colorScheme
        run {
            val total = s.questions.size
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(CATEGORY_EMOJI[q.category] ?: "❓", fontSize = 36.sp)
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(stringResource(Res.string.game_quiz_progress, s.index + 1, total), style = MaterialTheme.typography.labelLarge, color = cs.primary)
                    LinearProgressIndicator(progress = { (s.index + 1f) / total }, modifier = Modifier.fillMaxWidth())
                }
            }
            Text(t.q, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
            val order = s.orders[s.index]
            val right = rightPosition(s)
            val mine = s.answers.getOrNull(b.me) ?: NONE
            val locals = b.seats.count { it.kind == SeatKind.LOCAL }
            if (!s.reveal && b.myTurn && locals > 1) {
                Text(stringResource(Res.string.game_quiz_choose, b.seats.getOrNull(b.me)?.name ?: ""), style = MaterialTheme.typography.titleMedium, color = cs.primary)
            }
            val success = LocalBrand.current.success
            for (pos in 0 until OPTIONS) {
                val label = t.o.getOrElse(order[pos]) { "?" }
                val (bg, fg) = when {
                    s.reveal && pos == right -> success to Color.White
                    s.reveal && pos == mine -> cs.errorContainer to cs.onErrorContainer
                    !s.reveal && pos == mine -> cs.secondaryContainer to cs.onSecondaryContainer
                    else -> cs.surfaceContainerHigh to cs.onSurface
                }
                val mark = when {
                    s.reveal && pos == right -> "✓  "
                    s.reveal && pos == mine -> "✗  "
                    else -> ""
                }
                Box(
                    Modifier.fillMaxWidth().heightIn(min = 56.dp).clip(RoundedCornerShape(14.dp)).background(bg)
                        .border(1.dp, cs.outlineVariant, RoundedCornerShape(14.dp))
                        .clickable(enabled = b.myTurn && !s.reveal && mine == NONE) { b.play(Move(s.index, pos)) }
                        .semantics { contentDescription = label }
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    contentAlignment = Alignment.CenterStart,
                ) { Text(mark + label, color = fg, style = MaterialTheme.typography.titleMedium) }
            }
            if (s.reveal) Reveal(b, t, q, label = t.o.getOrElse(order.getOrElse(right) { 0 }) { "?" })
        }
    }

    @Composable
    private fun Reveal(b: Board<State, Move>, t: QuizTexts.Text, q: QuizBank.Q, label: String) {
        val s = b.view
        val right = rightPosition(s)
        val cs = MaterialTheme.colorScheme
        val mine = s.answers.getOrNull(b.me)
        Card(colors = CardDefaults.cardColors(containerColor = cs.surfaceContainer), modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (mine != null && mine >= 0) Text(
                    stringResource(if (mine == right) Res.string.game_quiz_right else Res.string.game_quiz_wrong),
                    style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold,
                    color = if (mine == right) LocalBrand.current.success else cs.error,
                )
                if (mine != right) Text(stringResource(Res.string.game_quiz_answer_was, label), style = MaterialTheme.typography.titleMedium)
                Text(t.why, style = MaterialTheme.typography.bodyLarge)
                val names = s.answers.indices.map { seatName(b, it) }
                if (s.players > 1) Text(
                    s.answers.indices.joinToString("   ") { i -> (if (s.answers[i] == right) "✓ " else "✗ ") + names[i] },
                    style = MaterialTheme.typography.bodyMedium, color = cs.onSurfaceVariant,
                )
                LocalGameLink.current?.let { open ->
                    OutlinedButton(onClick = { open("guide:" + q.guideId) }, modifier = Modifier.heightIn(min = 48.dp)) {
                        Text(stringResource(Res.string.game_quiz_read_guide))
                    }
                }
            }
        }
        val last = s.index + 1 >= s.questions.size
        BigButton(
            stringResource(if (last) Res.string.game_quiz_finish else Res.string.game_quiz_next),
            enabled = b.myTurn, modifier = Modifier.fillMaxWidth(), onClick = { b.play(Move(s.index, NEXT)) },
        )
    }

    @Composable
    private fun Summary(b: Board<State, Move>) {
        val s = b.view
        val total = s.questions.size
        Text("🧠", fontSize = 48.sp, modifier = Modifier.fillMaxWidth().padding(top = 8.dp))
        for (i in s.scores.indices.sortedByDescending { s.scores[it] }) {
            Text(
                stringResource(Res.string.game_quiz_result, seatName(b, i), s.scores[i], total),
                style = MaterialTheme.typography.titleLarge,
            )
        }
    }

    @Composable
    private fun seatName(b: Board<State, Move>, i: Int): String {
        val seat = b.seats.getOrNull(i) ?: return "?"
        val solo = b.seats.count { it.kind == SeatKind.LOCAL } == 1 && seat.kind == SeatKind.LOCAL
        return (if (seat.kind == SeatKind.AI) "🤖 " else "") + if (solo) stringResource(Res.string.games_you) else seat.name
    }
}

/** Question texts per language, `files/games/quiz/<lang>.json`: id -> question, 4 options, why. */
object QuizTexts {
    val LANGS = listOf("es", "en", "fr", "pt")

    @Serializable
    data class Text(val q: String, val o: List<String>, val why: String)

    private val cache = mutableMapOf<String, Map<String, Text>>()

    fun parse(json: String): Map<String, Text> = GameJson.decodeFromString(json)

    fun cached(lang: String): Map<String, Text>? = cache[file(lang)]

    private fun file(lang: String) = if (lang in LANGS) lang else "en"

    @OptIn(ExperimentalResourceApi::class)
    suspend fun load(lang: String): Map<String, Text> {
        val l = file(lang)
        cache[l]?.let { return it }
        val m = runCatching { parse(Res.readBytes("files/games/quiz/$l.json").decodeToString()) }.getOrDefault(emptyMap())
        if (m.isNotEmpty()) cache[l] = m
        return m
    }
}
