package org.offark.app.markdown

/**
 * Turns parsed guide Markdown into plain sentences for text-to-speech ("Escuchar"):
 * no Markdown symbols, no emoji/pictographs, no code blocks (calculators, forms, decisions),
 * no images. One chunk per heading / paragraph / list item / table row; long ones are split
 * at sentence boundaries so pause/resume and speed changes restart near the current point.
 */
object SpeechText {
    private const val MAX_CHUNK = 600

    fun chunks(blocks: List<MdBlock>): List<String> {
        val out = mutableListOf<String>()
        fun add(raw: String) {
            val p = plain(raw)
            if (p.isBlank() || p.none { it.isLetterOrDigit() }) return
            split(sentence(p)).forEach { out += it }
        }
        fun walk(b: MdBlock) {
            when (b) {
                is MdBlock.Heading -> add(b.text)
                is MdBlock.Paragraph -> add(b.text)
                is MdBlock.ListBlock -> b.items.forEach { item -> add(item.text); item.children.forEach(::walk) }
                is MdBlock.Table -> b.rows.forEach { row ->
                    add(row.mapIndexed { i, cell ->
                        val h = b.header.getOrNull(i)?.let(::plain).orEmpty()
                        val c = plain(cell)
                        if (h.isNotBlank() && c.isNotBlank() && i > 0) "$h: $c" else c
                    }.filter { it.isNotBlank() }.joinToString(", "))
                }
                is MdBlock.Quote -> b.blocks.forEach(::walk)
                is MdBlock.Code, is MdBlock.Image, MdBlock.Rule -> Unit
            }
        }
        blocks.forEach(::walk)
        return out
    }

    /** One guide step (paragraph or list item) as a single sentence to speak; empty if nothing to say. */
    fun forStep(md: String): String {
        val p = plain(md)
        return if (p.isBlank() || p.none { it.isLetterOrDigit() }) "" else sentence(p)
    }

    private val image = Regex("""!\[[^\]]*]\([^)]*\)""")
    private val link = Regex("""\[([^\]]*)]\([^)]*\)""")
    private val autolink = Regex("""<(https?://[^>]+)>""")
    private val html = Regex("""<[^>]+>""")
    private val escape = Regex("""\\([\\`*_{}\[\]()#+\-.!|~<>])""")
    private val strong = Regex("""(\*\*|__|~~)""")
    private val emphasis = Regex("""(?<![\p{L}\p{N}])[*_](?=\S)|(?<=\S)[*_](?![\p{L}\p{N}])""")
    private val spaces = Regex("""\s+""")

    /** Inline Markdown -> plain text for speech. */
    fun plain(md: String): String {
        var s = md
        s = image.replace(s, "")
        s = link.replace(s) { it.groupValues[1] }
        s = autolink.replace(s, "")
        s = html.replace(s, " ")
        s = s.replace("`", "")
        s = strong.replace(s, "")
        s = emphasis.replace(s, "")
        s = escape.replace(s) { it.groupValues[1] }
        s = stripSymbols(s)
        s = s.replace(Regex("""^[\s>#*+\-–•]+"""), "")
        return spaces.replace(s, " ").trim()
    }

    /** Removes emoji, pictographs, dingbats and arrows (TTS would read their names aloud). */
    fun stripSymbols(s: String): String {
        val sb = StringBuilder(s.length)
        var i = 0
        while (i < s.length) {
            val c = s[i]
            val cp: Int
            val len: Int
            if (c.isHighSurrogate() && i + 1 < s.length && s[i + 1].isLowSurrogate()) {
                cp = ((c.code - 0xD800) shl 10) + (s[i + 1].code - 0xDC00) + 0x10000; len = 2
            } else { cp = c.code; len = 1 }
            val drop = cp in 0x2190..0x21FF || cp in 0x2300..0x23FF || cp in 0x2460..0x24FF ||
                cp in 0x25A0..0x27BF || cp in 0x2900..0x297F || cp in 0x2B00..0x2BFF ||
                cp in 0x1F000..0x1FAFF || cp == 0xFE0F || cp == 0xFE0E || cp == 0x200D || cp == 0x20E3
            if (!drop) sb.append(s, i, i + len)
            i += len
        }
        return sb.toString()
    }

    /** Ends with punctuation so the voice pauses between headings / list items. */
    private fun sentence(s: String): String =
        if (s.last() in ".!?:;…。！？؟।") s else "$s."

    private fun split(s: String): List<String> {
        if (s.length <= MAX_CHUNK) return listOf(s)
        val parts = mutableListOf<String>()
        val cur = StringBuilder()
        Regex("""[^.!?…]+[.!?…]*\s*""").findAll(s).forEach { m ->
            if (cur.length + m.value.length > MAX_CHUNK && cur.isNotEmpty()) { parts += cur.toString().trim(); cur.clear() }
            var piece = m.value
            while (piece.length > MAX_CHUNK) { parts += piece.take(MAX_CHUNK).trim(); piece = piece.drop(MAX_CHUNK) }
            cur.append(piece)
        }
        if (cur.isNotBlank()) parts += cur.toString().trim()
        return parts
    }
}
