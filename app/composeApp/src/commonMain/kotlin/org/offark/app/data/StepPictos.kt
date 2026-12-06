package org.offark.app.data

import kotlinx.serialization.Serializable
import org.offark.app.markdown.MdBlock
import org.offark.app.markdown.SpeechText
import org.offark.app.markdown.StepPicto

/**
 * F39 "Lectura fácil": rules in data/pictogramas.json (`guide_steps`) that pick one pictogram per guide step
 * from its words. They are deliberately conservative: a wrong picture is worse than none.
 *
 * - [keywords]: pictogram id -> language -> keywords. A keyword is one or more lower-case words, written with
 *   their accents ("bebé" is not "bebe"); a trailing `*` on a word matches any ending ("sangr*").
 * - [ignore]: phrases whose words never count ("boca arriba" is not about the mouth, "de pie" not about feet).
 * - [negations]: a step that starts with one of these words gets no automatic pictogram ("No uses hielo"
 *   must not show ice), and inside a step every word from a negation to the end of its clause (the next
 *   , ; : . ! ? ( ) or dash) is skipped too ("Tápale y no le des nada de beber" shows no water). Steps
 *   under a "don't" heading ("⚠️ No", "⚠️ Nunca", "⚠️ Don't") get none either ([autoAllowed]).
 * - [skip]: steps that start with these phrases get no automatic pictogram ("Más información en Mi kit").
 */
@Serializable
data class StepPictoRules(
    val negations: Map<String, List<String>> = emptyMap(),
    val skip: Map<String, List<String>> = emptyMap(),
    val ignore: Map<String, List<String>> = emptyMap(),
    val keywords: Map<String, Map<String, List<String>>> = emptyMap(),
)

/**
 * Chooses the pictogram of a step in [lang]. The keyword that starts earliest in the step wins (the action
 * or the thing the step is about usually comes first); on a tie the longer phrase, then the order in the file.
 * Only ids in [known] (pictograms that exist) are ever returned.
 */
class StepPictoMatcher(rules: StepPictoRules, lang: String, private val known: Set<String>) {
    /** French and Portuguese elide with an apostrophe ("l'eau", "n'utilisez", "d'água"): it splits words there. */
    private val elision = lang in ELIDING

    private fun tok(s: String, clauses: Boolean = false) = tokens(s, clauses, elision)

    private class Keyword(val id: String, val words: List<String>, val order: Int)

    private val keywords: List<Keyword> = buildList {
        var order = 0
        for ((id, byLang) in rules.keywords) {
            if (id !in known) continue
            for (k in byLang[lang].orEmpty()) {
                val words = tok(k)
                if (words.isNotEmpty()) add(Keyword(id, words, order++))
            }
        }
    }
    private val negations: Set<String> = rules.negations[lang].orEmpty().flatMap { tok(it) }.toSet()
    private val ignore: List<List<String>> = rules.ignore[lang].orEmpty().map { tok(it) }.filter { it.isNotEmpty() }
    private val skip: List<List<String>> = rules.skip[lang].orEmpty().map { tok(it) }.filter { it.isNotEmpty() }

    /**
     * Pictogram for a step whose Markdown text is [markdown] and whose explicit marker is [explicit]:
     * the marker wins (`none` = no pictogram, an unknown id = no pictogram), else the automatic choice.
     */
    fun forStep(markdown: String, explicit: String?, auto: Boolean = true): String? = when {
        explicit == StepPicto.NONE -> null
        explicit != null -> explicit.takeIf { it in known }
        auto -> match(SpeechText.plain(markdown))
        else -> null
    }

    /** Words of a step (clause breaks as ""), the ones inside an [ignore] phrase, the ones in a negated clause. */
    private class Parsed(val toks: List<String>, val ignored: BooleanArray, val negated: BooleanArray)

    private fun parse(text: String): Parsed {
        // Clause breaks are kept as "" tokens: no keyword or phrase matches across one, and a negation stops there.
        val toks = tok(text, clauses = true).dropWhile { it.isEmpty() }
        val ignored = BooleanArray(toks.size)
        for (phrase in ignore) for (i in toks.indices) {
            if (matchesAt(phrase, toks, i, null)) for (j in i until i + phrase.size) ignored[j] = true
        }
        val negated = BooleanArray(toks.size)
        var inNegation = false
        for (i in toks.indices) {
            if (toks[i].isEmpty()) inNegation = false else if (toks[i] in negations) inNegation = true
            negated[i] = inNegation
        }
        return Parsed(toks, ignored, negated)
    }

    /** How a step's plain [text] mentions pictogram [id]'s keywords (for checks of hand-set markers). */
    enum class Mention { NONE, FREE, ONLY_NEGATED }

    /**
     * [Mention.ONLY_NEGATED] when every keyword of [id] in [text] sits in a negated clause ("No le des de beber"
     * for `water`): showing that pictogram would show what the step forbids.
     */
    fun mentions(text: String, id: String): Mention {
        val p = parse(text)
        var free = false
        var neg = false
        for (i in p.toks.indices) for (k in keywords) {
            if (k.id != id || !matchesAt(k.words, p.toks, i, p.ignored)) continue
            if (p.negated[i]) neg = true else free = true
        }
        return when { free -> Mention.FREE; neg -> Mention.ONLY_NEGATED; else -> Mention.NONE }
    }

    /** Automatic choice for plain text, or null when no keyword is clearly there. */
    fun match(text: String): String? {
        val p = parse(text)
        val toks = p.toks
        if (toks.isEmpty() || toks[0] in negations || skip.any { matchesAt(it, toks, 0, null) }) return null
        val blocked = BooleanArray(toks.size) { p.ignored[it] || p.negated[it] }
        var best: Keyword? = null
        var bestPos = Int.MAX_VALUE
        for (i in toks.indices) {
            if (blocked[i] || i > bestPos) continue
            for (k in keywords) {
                if (!matchesAt(k.words, toks, i, blocked)) continue
                val b = best
                val better = b == null || i < bestPos || k.words.size > b.words.size ||
                    (k.words.size == b.words.size && k.order < b.order)
                if (better) { best = k; bestPos = i }
            }
        }
        return best?.id
    }

    /**
     * A heading that introduces things NOT to do: "⚠️ No", "⚠️ Nunca", "⚠️ With snakes, DON'T", or just "No".
     * ("4. No pares hasta que" is not one: no warning sign and more than one word.)
     */
    fun isDontHeading(markdown: String): Boolean {
        val toks = tok(SpeechText.plain(markdown)).filter { t -> t.any { it.isLetter() } }
        if (toks.isEmpty() || toks.none { it in negations }) return false
        return markdown.contains('⚠') || toks.size == 1
    }

    /**
     * For each top-level block: may its steps get an automatic pictogram? False from a [isDontHeading] heading
     * until the next heading of the same or a higher level.
     */
    fun autoAllowed(blocks: List<MdBlock>): BooleanArray {
        val out = BooleanArray(blocks.size) { true }
        var dontLevel = 0 // 0 = not inside a "don't" section
        blocks.forEachIndexed { i, b ->
            if (b is MdBlock.Heading) {
                if (dontLevel != 0 && b.level <= dontLevel) dontLevel = 0
                if (dontLevel == 0 && isDontHeading(b.text)) dontLevel = b.level
            }
            out[i] = dontLevel == 0
        }
        return out
    }

    private fun matchesAt(words: List<String>, toks: List<String>, at: Int, blocked: BooleanArray?): Boolean {
        if (at + words.size > toks.size) return false
        for (w in words.indices) {
            val t = toks[at + w]
            if (blocked != null && blocked[at + w]) return false
            val k = words[w]
            val ok = if (k.endsWith('*')) t.startsWith(k.dropLast(1)) else t == k
            if (!ok) return false
        }
        return true
    }

    companion object {
        private const val CLAUSE_BREAKS = ",;:.!?()[]—–\n"

        /** Languages whose apostrophe joins two words (elision: "l'eau") instead of being part of one ("don't"). */
        val ELIDING = setOf("fr", "pt", "it", "ca")

        /**
         * Lower-case words: letters, digits and apostrophes ("don't" is one word); a trailing `*` is kept.
         * With [clauses], an empty string marks each clause break (a character of [CLAUSE_BREAKS] or a spaced " - ").
         * With [elision], an apostrophe separates words instead ("n'utilisez" -> "n", "utilisez").
         */
        fun tokens(s: String, clauses: Boolean = false, elision: Boolean = false): List<String> {
            val out = mutableListOf<String>()
            val cur = StringBuilder()
            fun flush() {
                val w = cur.toString().trim('\'')
                if (w.isNotEmpty()) out += w
                cur.clear()
            }
            fun brk() {
                flush()
                if (clauses && out.isNotEmpty() && out.last().isNotEmpty()) out += ""
            }
            val low = s.lowercase()
            for ((i, c) in low.withIndex()) {
                when {
                    c.isLetterOrDigit() -> cur.append(c)
                    c == '\'' || c == '’' -> if (elision) flush() else cur.append('\'')
                    c == '*' && cur.isNotEmpty() -> { cur.append('*'); flush() }
                    c in CLAUSE_BREAKS -> brk()
                    c == '-' && low.getOrNull(i - 1) == ' ' && low.getOrNull(i + 1) == ' ' -> brk()
                    else -> flush()
                }
            }
            flush()
            if (out.lastOrNull()?.isEmpty() == true) out.removeAt(out.lastIndex)
            return out
        }
    }
}

/** A board's matcher for [lang] (all pictograms of the board are "known"). */
fun PictogramBoard.stepMatcher(lang: String, known: Set<String> = pictograms.map { it.id }.toSet()): StepPictoMatcher =
    StepPictoMatcher(guideSteps, lang, known)
