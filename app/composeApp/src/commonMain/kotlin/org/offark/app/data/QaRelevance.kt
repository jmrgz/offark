package org.offark.app.data

/**
 * Whether a passage found by "Pregunta a OffArk" is really about the question, or only shares a word with it
 * ("pasta" in a health guide about toothpaste): unrelated passages are folded away behind "ver parecidos".
 */
object QaRelevance {
    /** Share of the question's terms a passage must contain to count as being about the question. */
    const val MIN_COVERAGE = 0.5

    /** [passage] holds at least [MIN_COVERAGE] of the question's terms (at least one): it is about the question. */
    fun covers(question: String, passage: QaPassage, lang: String): Boolean {
        val asked = QaText.words(question).mapNotNull { (w, _) -> QaText.term(w, lang)?.let { it to QaText.base(w, lang) } }.toMap()
        if (asked.isEmpty()) return false
        val have = HashMap<String, MutableSet<String>>()
        for ((w, _) in QaText.words(passage.guide.title + "\n" + passage.heading + "\n" + passage.text)) {
            val t = QaText.term(w, lang) ?: continue
            have.getOrPut(t) { HashSet() } += QaText.base(w, lang)
        }
        val hits = asked.count { (t, w) -> have[t]?.any { sameWord(w, it) } == true }
        return hits >= maxOf(1.0, asked.size * MIN_COVERAGE)
    }

    /**
     * Same stem is not enough for short stems ("pasta" and "pastos" both give "past"): the words must also share
     * their first 5 letters, or one must start with the other ("agua"/"aguas").
     */
    private fun sameWord(a: String, b: String): Boolean {
        if (a.startsWith(b) || b.startsWith(a)) return true
        return a.length >= 5 && b.length >= 5 && a.regionMatches(0, b, 0, 5)
    }
}
