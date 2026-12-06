package org.offark.app.markdown

/**
 * F39 "Lectura fácil": explicit pictogram for one guide step, written in the Markdown as an HTML comment
 *
 *     1. Aprieta fuerte con la mano sobre la herida. <!-- picto: bleeding -->
 *     2. Anota la hora. <!-- picto: none -->
 *
 * An HTML comment is invisible on GitHub, in the web catalogue, in the printed PDFs and in the normal guide
 * view (all of them drop comments), so the marker needs no other renderer change. `<id>` is a pictogram id
 * of data/pictogramas.json; `none` means "never show a pictogram here" (stops the automatic choice).
 * Put it anywhere in the paragraph or list item it belongs to (usually at the end of its first line).
 *
 * [MarkdownParser] turns the comments into private-use markers before it strips the other comments,
 * then [extract]s them into [MdBlock.Paragraph.picto] / [ListItem.picto].
 */
object StepPicto {
    const val NONE = "none"

    private const val START = ''
    private const val END = ''
    private val commentRe = Regex("""<!--\s*picto\s*:\s*([A-Za-z0-9_]+)\s*-->""")
    private val markRe = Regex("""$START([a-z0-9_]+)$END""")
    private val spaces = Regex("""[ \t]{2,}""")

    /** Replaces every `<!-- picto: id -->` comment with an internal marker that survives comment stripping. */
    fun encode(markdown: String): String =
        if (!markdown.contains("picto")) markdown
        else commentRe.replace(markdown) { "$START${it.groupValues[1].lowercase()}$END" }

    /** Text without markers + the first marker's id (null if none). */
    fun extract(text: String): Pair<String, String?> {
        if (text.indexOf(START) < 0) return text to null
        val id = markRe.find(text)?.groupValues?.get(1)
        return strip(text) to id
    }

    /** Text without markers (headings, table cells, image alt). */
    fun strip(text: String): String =
        if (text.indexOf(START) < 0) text
        else spaces.replace(markRe.replace(text, ""), " ").trim()

    /** The explicit ids written in a guide's Markdown, in order (used by tests and tools). */
    fun explicitIds(markdown: String): List<String> =
        commentRe.findAll(markdown).map { it.groupValues[1].lowercase() }.toList()
}
