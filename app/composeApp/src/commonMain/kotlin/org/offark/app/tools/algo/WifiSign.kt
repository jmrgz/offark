package org.offark.app.tools.algo

/**
 * F71: a short notice shown as the name of a Wi-Fi network («SOS 2 heridos portal 3»), so any phone
 * nearby reads it in its Wi-Fi list without installing anything.
 *
 * A normal app cannot name the phone's hotspot, but it can name a Wi-Fi Direct group, and those appear
 * in Wi-Fi lists like any other network. Android only accepts names that start with `DIRECT-` and two
 * letters or digits, and a Wi-Fi name has at most 32 bytes: 25 are left for the notice. Accents are
 * dropped (they take two bytes and some phones show them garbled).
 */
object WifiSign {
    const val MAX_BYTES = 32
    private const val PREFIX = "DIRECT-"
    /** Used when the notice does not start with two letters or digits. */
    private const val FILLER = "OA "

    /** Plain ASCII, one line, no doubled spaces. */
    fun clean(text: String): String {
        val sb = StringBuilder()
        for (c in text) {
            val plain = ACCENTS[c] ?: c.toString()
            for (p in plain) {
                when {
                    p == '\n' || p == '\r' || p == '\t' -> sb.append(' ')
                    p.code in 0x20..0x7E -> sb.append(p)
                    // anything else (emoji, other alphabets) is left out
                }
            }
        }
        return sb.toString().replace(Regex(" {2,}"), " ").trimStart()
    }

    /** The Wi-Fi name for [text], cut to fit; empty when there is nothing to show. */
    fun networkName(text: String): String {
        val body = clean(text).trimEnd()
        if (body.isEmpty()) return ""
        val head = if (body.length >= 2 && body[0].isAsciiAlnum() && body[1].isAsciiAlnum()) "" else FILLER
        return (PREFIX + head + body).take(MAX_BYTES).trimEnd() // ASCII only: one byte per character
    }

    /** How many more characters of notice fit. */
    fun left(text: String): Int {
        val body = clean(text)
        val head = if (body.isEmpty() || (body.length >= 2 && body[0].isAsciiAlnum() && body[1].isAsciiAlnum())) 0 else FILLER.length
        return MAX_BYTES - PREFIX.length - head - body.length
    }

    /** What people will read in their Wi-Fi list (the name without `DIRECT-`). */
    fun shown(name: String): String = name.removePrefix(PREFIX).removePrefix(FILLER)

    private fun Char.isAsciiAlnum() = this in 'A'..'Z' || this in 'a'..'z' || this in '0'..'9'

    private val ACCENTS: Map<Char, String> = buildMap {
        fun put(from: String, to: String) = from.forEach { put(it, to) }
        put("áàâäãå", "a"); put("ÁÀÂÄÃÅ", "A"); put("éèêë", "e"); put("ÉÈÊË", "E")
        put("íìîï", "i"); put("ÍÌÎÏ", "I"); put("óòôöõ", "o"); put("ÓÒÔÖÕ", "O")
        put("úùûü", "u"); put("ÚÙÛÜ", "U"); put("ñ", "n"); put("Ñ", "N"); put("çć", "c"); put("ÇĆ", "C")
        put("ýÿ", "y"); put("Ý", "Y"); put("ß", "ss"); put("æ", "ae"); put("Æ", "AE"); put("œ", "oe"); put("Œ", "OE")
        put("ºª°", ""); put("¡¿", ""); put("«»“”„", "\""); put("‘’´`", "'"); put("–—", "-"); put("…", "...")
    }
}
