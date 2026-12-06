package org.offark.app.llm

import org.offark.app.markdown.MdBlock
import org.offark.app.markdown.SpeechText

/** Texts for "Preguntar o resumir con IA": a guide's Markdown as plain sections (headings of level 2 and below). */
object LlmDocs {
    /**
     * [blocks] of a guide as an [AiDoc]: a new section at each heading of level 2 or more (level 1 is the title);
     * paragraphs, lists and tables as plain text (no Markdown, links or emoji), one line each.
     */
    fun fromMarkdown(title: String, lang: String, blocks: List<MdBlock>): AiDoc {
        val sections = ArrayList<AiSection>()
        var heading = ""
        val text = StringBuilder()
        fun flush() {
            if (text.isNotBlank() || heading.isNotBlank()) sections += AiSection(heading, text.toString().trim())
            text.clear()
        }
        for (b in blocks) {
            if (b is MdBlock.Heading && b.level >= 2) {
                flush()
                heading = SpeechText.plain(b.text)
                continue
            }
            val lines = when (b) {
                is MdBlock.ListBlock -> b.items.mapIndexed { i, item ->
                    val mark = if (b.ordered) "${b.start + i}. " else "- "
                    mark + SpeechText.chunks(listOf(MdBlock.ListBlock(b.ordered, b.start + i, listOf(item)))).joinToString(" ")
                }
                else -> listOf(SpeechText.chunks(listOf(b)).joinToString(" "))
            }
            lines.filter { it.isNotBlank() }.forEach { text.append(it).append('\n') }
        }
        flush()
        return AiDoc(title, lang, sections.filter { it.text.isNotBlank() })
    }

    /**
     * [sections] with consecutive ones of the same heading joined (a library splits a long section into several
     * passages of the same heading), and empty ones left out.
     */
    fun merged(sections: List<AiSection>): List<AiSection> {
        val out = ArrayList<AiSection>()
        for (s in sections) {
            if (s.text.isBlank()) continue
            val last = out.lastOrNull()
            if (last != null && last.heading == s.heading) out[out.lastIndex] = AiSection(last.heading, last.text + "\n" + s.text)
            else out += s
        }
        return out
    }
}
