package org.offark.app.games.ahorcado

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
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
import org.offark.app.generated.resources.*

/**
 * El ahorcado (hangman), 1 to 4 players. Guess the word letter by letter; 7 wrong letters and it is lost.
 * The words come in the language of the phone that holds the game (the first move, sent by its board),
 * so every phone shows the same word. With several players, a right letter scores one point per time it
 * appears and keeps the turn, a wrong one passes it; completing the word earns a bonus. Most points wins.
 */
object Ahorcado {
    const val MAX_WRONG = 7
    const val BONUS = 3
    const val MASK = '_'

    /**
     * [lang] "" until chosen. [word] as written (accents kept; in a view the letters not found yet are
     * [MASK] until the end). [guessed]: letters tried, normalised. [cat]: category of the word.
     */
    @Serializable
    data class State(
        val players: Int = 1,
        val lang: String = "",
        val word: String = "",
        val cat: Int = 0,
        val guessed: String = "",
        val wrong: Int = 0,
        val scores: List<Int> = emptyList(),
        val next: Int = 0,
    )

    /** Either the word [lang] (first move) or a [letter]. */
    @Serializable
    data class Move(val lang: String = "", val letter: String = "")

    /** The letter to compare: upper case, accents removed; Ñ and Ç stay letters of their own. */
    fun norm(c: Char): Char = when (val u = c.uppercaseChar()) {
        'Á', 'À', 'Â', 'Ä', 'Ã', 'Å' -> 'A'
        'É', 'È', 'Ê', 'Ë' -> 'E'
        'Í', 'Ì', 'Î', 'Ï' -> 'I'
        'Ó', 'Ò', 'Ô', 'Ö', 'Õ' -> 'O'
        'Ú', 'Ù', 'Û', 'Ü' -> 'U'
        'Ý', 'Ÿ' -> 'Y'
        else -> u
    }

    /** The on-screen keyboard for [lang]: A–Z, plus Ñ in Spanish and Ç in French and Portuguese. */
    fun alphabet(lang: String): List<Char> {
        val az = ('A'..'Z').toMutableList()
        when (lang) {
            "es" -> az.add(az.indexOf('N') + 1, 'Ñ')
            "fr", "pt" -> az.add(az.indexOf('C') + 1, 'Ç')
        }
        return az
    }

    fun complete(s: State) = s.word.isNotEmpty() && s.word.all { norm(it) in s.guessed }

    fun wrongLetters(s: State): List<Char> = s.guessed.filter { g -> s.word.none { norm(it) == g } }.toList()

    val rules = object : Rules<State, Move> {
        override val stateSerializer = State.serializer()
        override val moveSerializer = Move.serializer()
        override fun start(players: Int, rnd: Random) = State(players = players, scores = List(players) { 0 })
        override fun turn(s: State) = if (winners(s) == null) setOf(s.next) else emptySet()

        override fun apply(s: State, seat: Int, m: Move, rnd: Random): State? {
            if (seat != s.next || winners(s) != null) return null
            if (s.lang.isEmpty()) {
                if (m.lang !in Palabras.LANGS) return null
                val cats = Palabras.of(m.lang)
                val cat = rnd.nextInt(cats.size)
                return s.copy(lang = m.lang, cat = cat, word = cats[cat].random(rnd))
            }
            if (m.letter.length != 1) return null
            val l = norm(m.letter[0])
            if (l !in alphabet(s.lang) || l in s.guessed) return null
            val hits = s.word.count { norm(it) == l }
            val after = s.copy(guessed = s.guessed + l)
            if (hits == 0) return after.copy(wrong = s.wrong + 1, next = (seat + 1) % s.players)
            val gain = hits + if (complete(after)) BONUS else 0
            return after.copy(scores = s.scores.toMutableList().also { it[seat] += gain })
        }

        override fun winners(s: State): List<Int>? {
            if (s.lang.isEmpty() || (!complete(s) && s.wrong < MAX_WRONG)) return null
            if (s.players == 1) return if (complete(s)) listOf(0) else emptyList()
            val best = s.scores.max()
            val top = s.scores.indices.filter { s.scores[it] == best }
            return if (top.size == s.players) emptyList() else top
        }

        /** The letters not found yet stay hidden until the end. */
        override fun view(s: State, seat: Int): State =
            if (winners(s) != null) s else s.copy(word = s.word.map { if (norm(it) in s.guessed) it else MASK }.joinToString(""))

        /**
         * Guesses from what it can see (the masked word): the letter found in most words of the list that
         * fit, and now and then just a common letter, so it can be beaten.
         */
        override fun ai(s: State, seat: Int, rnd: Random): Move? {
            if (seat != s.next || winners(s) != null) return null
            if (s.lang.isEmpty()) return Move(lang = Palabras.LANGS.random(rnd))
            val seen = view(s, seat).word
            val left = alphabet(s.lang).filter { it !in s.guessed }
            if (left.isEmpty()) return null
            val wrong = wrongLetters(s).toSet()
            val fits = Palabras.of(s.lang).flatten().filter { w ->
                w.length == seen.length && w.indices.all { i ->
                    val n = norm(w[i])
                    if (seen[i] == MASK) n !in s.guessed else n == norm(seen[i])
                } && w.none { norm(it) in wrong }
            }
            if (fits.isNotEmpty() && rnd.nextInt(4) != 0) {
                val best = left.maxBy { l -> fits.count { w -> w.any { norm(it) == l } } * 10 + rnd.nextInt(10) }
                return Move(letter = "$best")
            }
            val common = "EAOSRNITLCUDMP".filter { it in left }
            return Move(letter = "${(common.ifEmpty { left.joinToString("") }).random(rnd)}")
        }

        override fun score(s: State, seat: Int): String? = when {
            s.lang.isEmpty() -> null
            s.players == 1 -> "✕ ${s.wrong}/$MAX_WRONG"
            else -> "${s.scores.getOrElse(seat) { 0 }}"
        }
    }

    val def = GameDef(
        id = "ahorcado", emoji = "🔤", title = Res.string.game_ahorcado, subtitle = Res.string.game_ahorcado_sub,
        rules = rules, players = 1..4, help = Res.string.game_ahorcado_help,
    ) { b -> BoardUi(b) }

    private val CATS = listOf(
        Res.string.game_ahorcado_cat_0, Res.string.game_ahorcado_cat_1, Res.string.game_ahorcado_cat_2, Res.string.game_ahorcado_cat_3,
        Res.string.game_ahorcado_cat_4, Res.string.game_ahorcado_cat_5, Res.string.game_ahorcado_cat_6,
    )

    // ---------------------------------------------------------------- board
    @Composable
    private fun BoardUi(b: Board<State, Move>) {
        val s = b.view
        val cs = MaterialTheme.colorScheme
        if (s.lang.isEmpty()) {
            // The phone that holds the game sends its own language: everyone gets the same word.
            val lang = stringResource(Res.string.game_ahorcado_lang)
            if (b.myTurn) LaunchedEffect(Unit) { b.play(Move(lang = lang)) }
            Text("…", style = MaterialTheme.typography.titleLarge)
            return
        }
        val over = winners(s)
        Column(Modifier.fillMaxWidth().widthIn(max = 480.dp), verticalArrangement = Arrangement.spacedBy(12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(stringResource(Res.string.game_ahorcado_hint, stringResource(CATS[s.cat.coerceIn(0, CATS.size - 1)])), style = MaterialTheme.typography.titleMedium)
            Gallows(s.wrong)
            Text(stringResource(Res.string.game_ahorcado_wrong, s.wrong, MAX_WRONG), style = MaterialTheme.typography.bodyLarge, color = if (s.wrong >= MAX_WRONG - 2) cs.error else cs.onSurface)
            // The word: one box per letter.
            val boxes = s.word.length.coerceAtLeast(1)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterHorizontally)) {
                for ((i, ch) in s.word.withIndex()) {
                    val missed = over != null && norm(ch) !in s.guessed
                    Box(
                        Modifier.weight(1f, fill = false).widthIn(max = 40.dp).aspectRatio(0.8f).clip(RoundedCornerShape(6.dp))
                            .background(if (ch == MASK) cs.surfaceContainerHighest else if (missed) cs.errorContainer else cs.primaryContainer)
                            .semantics { contentDescription = "${i + 1}: ${if (ch == MASK) "?" else ch}" },
                        contentAlignment = Alignment.Center,
                    ) {
                        if (ch != MASK) Text(
                            "$ch", fontSize = if (boxes > 10) 18.sp else 24.sp, fontWeight = FontWeight.Bold,
                            color = if (missed) cs.onErrorContainer else cs.onPrimaryContainer,
                        )
                    }
                }
            }
            // Keyboard in the language of the word.
            val wrong = wrongLetters(s).toSet()
            for (row in alphabet(s.lang).chunked(7)) Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                for (l in row) {
                    val tried = l in s.guessed
                    val enabled = b.myTurn && !tried && over == null
                    Box(
                        Modifier.weight(1f).heightIn(min = 44.dp).clip(RoundedCornerShape(8.dp))
                            .background(
                                when {
                                    tried && l in wrong -> cs.surfaceContainerLow
                                    tried -> cs.primaryContainer
                                    else -> cs.secondaryContainer
                                },
                            )
                            .clickable(enabled = enabled) { b.play(Move(letter = "$l")) },
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            "$l", fontSize = 20.sp, fontWeight = FontWeight.Bold,
                            color = when {
                                tried && l in wrong -> cs.outline
                                tried -> cs.onPrimaryContainer
                                else -> cs.onSecondaryContainer
                            },
                        )
                    }
                }
                repeat(7 - row.size) { Spacer(Modifier.weight(1f)) }
            }
            if (s.players > 1) Text(stringResource(Res.string.game_ahorcado_tip, BONUS), style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant)
        }
    }

    private fun winners(s: State) = rules.winners(s)

    /** The gallows and as many parts of the figure as wrong letters (head, body, arms, legs, face). */
    @Composable
    private fun Gallows(wrong: Int) {
        val line = MaterialTheme.colorScheme.onSurfaceVariant
        val fig = MaterialTheme.colorScheme.error
        Canvas(Modifier.fillMaxWidth(0.45f).aspectRatio(1f).semantics { contentDescription = "$wrong/$MAX_WRONG" }) {
            val w = size.width; val h = size.height
            val st = w * 0.035f
            fun l(a: Offset, b: Offset, c: androidx.compose.ui.graphics.Color = line) = drawLine(c, a, b, strokeWidth = st, cap = StrokeCap.Round)
            l(Offset(w * 0.1f, h * 0.95f), Offset(w * 0.7f, h * 0.95f))
            l(Offset(w * 0.25f, h * 0.95f), Offset(w * 0.25f, h * 0.05f))
            l(Offset(w * 0.25f, h * 0.05f), Offset(w * 0.65f, h * 0.05f))
            l(Offset(w * 0.65f, h * 0.05f), Offset(w * 0.65f, h * 0.18f))
            val head = Offset(w * 0.65f, h * 0.26f)
            val r = w * 0.08f
            if (wrong >= 1) drawCircle(fig, radius = r, center = head, style = Stroke(st))
            if (wrong >= 2) l(Offset(w * 0.65f, h * 0.34f), Offset(w * 0.65f, h * 0.62f), fig)
            if (wrong >= 3) l(Offset(w * 0.65f, h * 0.40f), Offset(w * 0.52f, h * 0.52f), fig)
            if (wrong >= 4) l(Offset(w * 0.65f, h * 0.40f), Offset(w * 0.78f, h * 0.52f), fig)
            if (wrong >= 5) l(Offset(w * 0.65f, h * 0.62f), Offset(w * 0.54f, h * 0.80f), fig)
            if (wrong >= 6) l(Offset(w * 0.65f, h * 0.62f), Offset(w * 0.76f, h * 0.80f), fig)
            if (wrong >= 7) {
                val e = r * 0.35f
                for (dx in listOf(-0.4f, 0.4f)) {
                    val c = head + Offset(r * dx, -r * 0.15f)
                    l(c + Offset(-e / 2, -e / 2), c + Offset(e / 2, e / 2), fig)
                    l(c + Offset(-e / 2, e / 2), c + Offset(e / 2, -e / 2), fig)
                }
            }
        }
    }
}
