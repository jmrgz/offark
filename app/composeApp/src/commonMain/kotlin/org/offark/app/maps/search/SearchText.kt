package org.offark.app.maps.search

/*
 * Text rules of the offline place search (docs/BACKLOG.md F4): case- and accent-insensitive, so
 * "alcala" finds "Alcalá", "espana" finds "España" and "LA PAZ" finds "La Paz". Pure Kotlin (no
 * java.text.Normalizer), the same on Android, in the browser and in the tests.
 */
object SearchText {
    private val folds: Map<Char, String> = buildMap {
        fun put(chars: String, to: String) { for (c in chars) this[c] = to }
        put("ÀÁÂÃÄÅàáâãäåĀāĂăĄąǍǎȀȁȂȃ", "a")
        put("ÆæǼǽ", "ae")
        put("ÇçĆćĈĉĊċČč", "c")
        put("ĎďĐđÐð", "d")
        put("ÈÉÊËèéêëĒēĔĕĖėĘęĚěȄȅȆȇ", "e")
        put("ĜĝĞğĠġĢģ", "g")
        put("ĤĥĦħ", "h")
        put("ÌÍÎÏìíîïĨĩĪīĬĭĮįİıǏǐ", "i")
        put("Ĳĳ", "ij")
        put("Ĵĵ", "j")
        put("Ķķĸ", "k")
        put("ĹĺĻļĽľĿŀŁł", "l")
        put("ÑñŃńŅņŇňŉŊŋ", "n")
        put("ÒÓÔÕÖØòóôõöøŌōŎŏŐőǑǒ", "o")
        put("Œœ", "oe")
        put("ŔŕŖŗŘř", "r")
        put("ŚśŜŝŞşŠšȘș", "s")
        put("ß", "ss")
        put("ŢţŤťŦŧȚț", "t")
        put("Þþ", "th")
        put("ÙÚÛÜùúûüŨũŪūŬŭŮůŰűŲųǓǔ", "u")
        put("Ŵŵ", "w")
        put("ÝýÿŶŷŸ", "y")
        put("ŹźŻżŽž", "z")
        put("ªº", "")
    }

    /** Lower case, without accents; other scripts are only lower-cased. */
    fun fold(s: String): String {
        val sb = StringBuilder(s.length)
        for (ch in s) {
            val f = folds[ch]
            if (f != null) sb.append(f) else sb.append(ch.lowercaseChar())
        }
        return sb.toString()
    }

    private fun isWordChar(c: Char) = c.isLetterOrDigit()

    /** Folded words: "Hospital Universitario La Paz" -> [hospital, universitario, la, paz]; "l'Hospitalet" -> [l, hospitalet]. */
    fun tokens(s: String): List<String> {
        val f = fold(s)
        val out = ArrayList<String>(4)
        var start = -1
        for (i in f.indices) {
            if (isWordChar(f[i])) { if (start < 0) start = i }
            else if (start >= 0) { out += f.substring(start, i); start = -1 }
        }
        if (start >= 0) out += f.substring(start)
        return out
    }

    /** Folded name with single spaces between words (for "exact" and "starts with" checks). */
    fun key(s: String): String = tokens(s).joinToString(" ")

    /**
     * Words not worth an index entry: they appear in most Spanish/English names, so a lookup by them would
     * read half the index. A query still checks them against the names (after a rarer word found the candidates).
     */
    val stopwords: Set<String> = setOf(
        "de", "del", "la", "las", "el", "los", "lo", "y", "e", "o", "u", "a", "al", "en", "d", "l", "s",
        "the", "of", "and", "at", "an", "da", "do", "das", "dos", "di", "le", "les", "du", "des", "et",
    )

    /** Words that go into the index for a name (no stopwords, no duplicates). */
    fun indexTokens(s: String): Set<String> = tokens(s).filterTo(LinkedHashSet()) { it !in stopwords }
}
