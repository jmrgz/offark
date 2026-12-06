package org.offark.app.tools.algo

/** One step of a Morse signal: light/tone [on] or off for [units] time units. */
data class Pulse(val on: Boolean, val units: Int)

/**
 * International Morse (ITU-R M.1677-1) timing: dot 1 unit, dash 3, gap inside a letter 1,
 * between letters 3, between words 7. "SOS" is sent as one prosign (...---... with no letter gaps).
 */
object Morse {
    private val TABLE: Map<Char, String> = mapOf(
        'A' to ".-", 'B' to "-...", 'C' to "-.-.", 'D' to "-..", 'E' to ".", 'F' to "..-.", 'G' to "--.",
        'H' to "....", 'I' to "..", 'J' to ".---", 'K' to "-.-", 'L' to ".-..", 'M' to "--", 'N' to "-.",
        'O' to "---", 'P' to ".--.", 'Q' to "--.-", 'R' to ".-.", 'S' to "...", 'T' to "-", 'U' to "..-",
        'V' to "...-", 'W' to ".--", 'X' to "-..-", 'Y' to "-.--", 'Z' to "--..", 'Ñ' to "--.--",
        '0' to "-----", '1' to ".----", '2' to "..---", '3' to "...--", '4' to "....-", '5' to ".....",
        '6' to "-....", '7' to "--...", '8' to "---..", '9' to "----.",
        '.' to ".-.-.-", ',' to "--..--", '?' to "..--..", '/' to "-..-.", '-' to "-....-", '=' to "-...-",
        '+' to ".-.-.", '@' to ".--.-.", '!' to "-.-.--", '(' to "-.--.", ')' to "-.--.-", ':' to "---...",
    )
    private val ACCENTS = mapOf(
        'Á' to 'A', 'É' to 'E', 'Í' to 'I', 'Ó' to 'O', 'Ú' to 'U', 'Ü' to 'U', 'À' to 'A', 'È' to 'E', 'Ç' to 'C',
    )

    const val SOS_CODE = "...---..."

    private fun norm(c: Char): Char { val u = c.uppercaseChar(); return ACCENTS[u] ?: u }

    private fun words(text: String) = text.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }

    private fun letters(word: String): List<String> =
        if (word.equals("SOS", ignoreCase = true)) listOf(SOS_CODE) else word.mapNotNull { TABLE[norm(it)] }

    /** Dots/dashes, letters separated by spaces, words by " / ". Unknown characters are dropped. */
    fun toCode(text: String): String =
        words(text).map { letters(it) }.filter { it.isNotEmpty() }.joinToString(" / ") { it.joinToString(" ") }

    /** Timed pulses for [text]; ends with a word gap so a loop pauses between repeats. */
    fun encode(text: String): List<Pulse> {
        val out = mutableListOf<Pulse>()
        val ws = words(text).map { letters(it) }.filter { it.isNotEmpty() }
        ws.forEachIndexed { wi, ls ->
            ls.forEachIndexed { li, code ->
                code.forEachIndexed { si, sym ->
                    out += Pulse(true, if (sym == '-') 3 else 1)
                    if (si < code.lastIndex) out += Pulse(false, 1)
                }
                if (li < ls.lastIndex) out += Pulse(false, 3)
            }
            out += Pulse(false, 7)
        }
        return out
    }

    fun totalUnits(pulses: List<Pulse>) = pulses.sumOf { it.units }
}
