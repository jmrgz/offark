package org.offark.app.markdown

/**
 * Minimal Markdown block parser for OffArk guides. Supports: ATX headings, paragraphs,
 * bullet/ordered lists (nested, lazy continuation), GFM task items, GFM tables,
 * blockquotes, fenced code (```calculator etc.), standalone images, horizontal rules
 * and HTML comments (stripped). Inline formatting is handled by [InlineParser].
 *
 * F39 "Lectura fácil": a `<!-- picto: <id> -->` comment inside a paragraph or list item is kept as
 * that block's [MdBlock.Paragraph.picto] / [ListItem.picto] (see [StepPicto]); everywhere else it is
 * removed like any other comment.
 */
sealed interface MdBlock {
    data class Heading(val level: Int, val text: String) : MdBlock
    /** [picto]: explicit pictogram from a `<!-- picto: id -->` marker ([StepPicto.NONE] = never show one). */
    data class Paragraph(val text: String, val picto: String? = null) : MdBlock
    data class ListBlock(val ordered: Boolean, val start: Int, val items: List<ListItem>) : MdBlock
    data class Table(val header: List<String>, val aligns: List<Align>, val rows: List<List<String>>) : MdBlock
    data class Quote(val blocks: List<MdBlock>) : MdBlock
    data class Code(val info: String, val text: String) : MdBlock
    data class Image(val alt: String, val src: String) : MdBlock
    data object Rule : MdBlock
}

data class ListItem(
    val text: String,
    val task: Boolean,
    val checked: Boolean,
    val children: List<MdBlock>,
    /** Explicit pictogram from a `<!-- picto: id -->` marker ([StepPicto.NONE] = never show one). */
    val picto: String? = null,
)

enum class Align { START, CENTER, END }

object MarkdownParser {
    private val headingRe = Regex("""^ {0,3}(#{1,6})\s+(.*?)\s*#*\s*$""")
    private val listRe = Regex("""^(\s*)([-*+]|\d{1,9}[.)])\s+(.*)$""")
    private val emptyListRe = Regex("""^(\s*)([-*+]|\d{1,9}[.)])\s*$""")
    private val fenceRe = Regex("""^\s*(```+|~~~+)\s*(\S*).*$""")
    private val ruleRe = Regex("""^ {0,3}([-*_])(\s*\1){2,}\s*$""")
    private val imageRe = Regex("""^\s*!\[([^\]]*)]\(([^)\s]+)(?:\s+"[^"]*")?\)\s*$""")
    private val tableSepRe = Regex("""^\s*\|?\s*:?-{1,}:?\s*(\|\s*:?-{1,}:?\s*)*\|?\s*$""")
    private val taskRe = Regex("""^\[([ xX])]\s+(.*)$""", RegexOption.DOT_MATCHES_ALL)

    fun parse(markdown: String): List<MdBlock> {
        val noComments = StepPicto.encode(markdown).replace("\r\n", "\n").replace('\r', '\n')
            .replace(Regex("<!--[\\s\\S]*?-->"), "")
        return parseLines(noComments.split('\n'))
    }

    private fun indentOf(s: String): Int {
        var n = 0
        for (c in s) { if (c == ' ') n++ else if (c == '\t') n += 4 else break }
        return n
    }

    private fun isBlockStart(line: String): Boolean =
        headingRe.matches(line) || fenceRe.matches(line) || line.trimStart().startsWith(">") ||
            listRe.matches(line) || ruleRe.matches(line) || imageRe.matches(line)

    private fun parseLines(lines: List<String>): List<MdBlock> {
        val out = mutableListOf<MdBlock>()
        var i = 0
        while (i < lines.size) {
            val line = lines[i]
            if (line.isBlank()) { i++; continue }

            fenceRe.matchEntire(line)?.let { m ->
                val fence = m.groupValues[1]
                val info = m.groupValues[2]
                val buf = mutableListOf<String>()
                i++
                while (i < lines.size && !lines[i].trimStart().startsWith(fence)) buf += lines[i++]
                i++ // closing fence
                out += MdBlock.Code(info, buf.joinToString("\n"))
                return@let
            }?.let { continue }

            headingRe.matchEntire(line)?.let { m ->
                out += MdBlock.Heading(m.groupValues[1].length, StepPicto.strip(m.groupValues[2])); i++
            }?.let { continue }

            if (ruleRe.matches(line)) { out += MdBlock.Rule; i++; continue }

            imageRe.matchEntire(line)?.let { m ->
                out += MdBlock.Image(StepPicto.strip(m.groupValues[1]), m.groupValues[2]); i++
            }?.let { continue }

            if (line.trimStart().startsWith(">")) {
                val buf = mutableListOf<String>()
                while (i < lines.size && lines[i].isNotBlank() &&
                    (lines[i].trimStart().startsWith(">") || !isBlockStart(lines[i]))
                ) {
                    buf += lines[i].trimStart().removePrefix(">").let { if (it.startsWith(" ")) it.drop(1) else it }
                    i++
                }
                out += MdBlock.Quote(parseLines(buf))
                continue
            }

            if (line.contains('|') && i + 1 < lines.size && tableSepRe.matches(lines[i + 1]) && lines[i + 1].contains('-')) {
                val header = splitRow(StepPicto.strip(line))
                val aligns = splitRow(lines[i + 1]).map {
                    val t = it.trim()
                    when {
                        t.startsWith(":") && t.endsWith(":") -> Align.CENTER
                        t.endsWith(":") -> Align.END
                        else -> Align.START
                    }
                }
                i += 2
                val rows = mutableListOf<List<String>>()
                while (i < lines.size && lines[i].isNotBlank() && lines[i].contains('|')) rows += splitRow(StepPicto.strip(lines[i++]))
                val cols = header.size
                out += MdBlock.Table(
                    header, List(cols) { aligns.getOrElse(it) { Align.START } },
                    rows.map { r -> List(cols) { r.getOrElse(it) { "" } } },
                )
                continue
            }

            if (listRe.matches(line) || emptyListRe.matches(line)) {
                val (block, next) = parseList(lines, i)
                out += block
                i = next
                continue
            }

            // Paragraph
            val buf = mutableListOf<String>()
            while (i < lines.size && lines[i].isNotBlank() && (buf.isEmpty() || !isBlockStart(lines[i]))) {
                if (buf.isNotEmpty() && i + 1 < lines.size && tableSepRe.matches(lines[i + 1]) && lines[i].contains('|')) break
                buf += lines[i++].trim()
            }
            val (text, picto) = StepPicto.extract(joinParagraph(buf))
            if (text.isNotEmpty()) out += MdBlock.Paragraph(text, picto)
        }
        return out
    }

    /** Joins paragraph lines; a trailing double space or backslash is a hard break. */
    private fun joinParagraph(lines: List<String>): String = buildString {
        lines.forEachIndexed { idx, l ->
            if (idx > 0) append(if (lines[idx - 1].endsWith("\\")) "\n" else " ")
            append(l.removeSuffix("\\"))
        }
    }

    private fun splitRow(line: String): List<String> {
        var s = line.trim()
        if (s.startsWith("|")) s = s.drop(1)
        if (s.endsWith("|") && !s.endsWith("\\|")) s = s.dropLast(1)
        val cells = mutableListOf<String>()
        val cur = StringBuilder()
        var inCode = false
        var k = 0
        while (k < s.length) {
            val c = s[k]
            when {
                c == '\\' && k + 1 < s.length && s[k + 1] == '|' -> { cur.append('|'); k++ }
                c == '`' -> { inCode = !inCode; cur.append(c) }
                c == '|' && !inCode -> { cells += cur.toString().trim(); cur.clear() }
                else -> cur.append(c)
            }
            k++
        }
        cells += cur.toString().trim()
        return cells
    }

    private fun parseList(lines: List<String>, startIdx: Int): Pair<MdBlock, Int> {
        val first = (listRe.matchEntire(lines[startIdx]) ?: emptyListRe.matchEntire(lines[startIdx]))!!
        val baseIndent = indentOf(first.groupValues[1])
        val ordered = first.groupValues[2].first().isDigit()
        val start = if (ordered) first.groupValues[2].dropLast(1).toIntOrNull() ?: 1 else 1
        val items = mutableListOf<ListItem>()
        var i = startIdx
        while (i < lines.size) {
            val m = listRe.matchEntire(lines[i]) ?: emptyListRe.matchEntire(lines[i]) ?: break
            val ind = indentOf(m.groupValues[1])
            if (ind != baseIndent && !(ind in baseIndent - 1..baseIndent + 1)) break
            if (m.groupValues[2].first().isDigit() != ordered) break
            val contentIndent = ind + m.groupValues[2].length + 1
            val textLines = mutableListOf(m.groupValues.getOrElse(3) { "" }.trim())
            val childLines = mutableListOf<String>()
            i++
            var sawBlank = false
            while (i < lines.size) {
                val l = lines[i]
                if (l.isBlank()) {
                    // blank: continue only if next non-blank line is indented under this item
                    var j = i + 1
                    while (j < lines.size && lines[j].isBlank()) j++
                    if (j < lines.size && indentOf(lines[j]) >= contentIndent - 1 && indentOf(lines[j]) > baseIndent) {
                        sawBlank = true; childLines += ""; i++; continue
                    }
                    break
                }
                val li = indentOf(l)
                if (li > baseIndent + 1) {
                    if (childLines.isEmpty() && !sawBlank && !isBlockStart(l)) textLines += l.trim()
                    else childLines += if (l.length >= contentIndent) l.substring(minOf(contentIndent, li)) else l.trimStart()
                    i++
                    continue
                }
                // lazy continuation of the item paragraph
                if (!sawBlank && childLines.isEmpty() && !isBlockStart(l) && !l.contains("|")) {
                    textLines += l.trim(); i++; continue
                }
                break
            }
            val (itemText, picto) = StepPicto.extract(joinParagraph(textLines))
            var text = itemText
            var task = false
            var checked = false
            taskRe.matchEntire(text)?.let { tm ->
                task = true; checked = tm.groupValues[1] != " "; text = tm.groupValues[2]
            }
            if (text == "[ ]" || text == "[x]") { task = true; checked = text == "[x]"; text = "" }
            val children = if (childLines.isEmpty()) emptyList() else parseLines(dedent(childLines))
            items += ListItem(text, task, checked, children, picto)
            // a blank line between items is allowed
            if (i < lines.size && lines[i].isBlank()) {
                var j = i
                while (j < lines.size && lines[j].isBlank()) j++
                val nm = if (j < lines.size) listRe.matchEntire(lines[j]) else null
                if (nm != null && indentOf(nm.groupValues[1]) in baseIndent - 1..baseIndent + 1 &&
                    nm.groupValues[2].first().isDigit() == ordered
                ) i = j else break
            }
        }
        return MdBlock.ListBlock(ordered, start, items) to i
    }

    private fun dedent(lines: List<String>): List<String> {
        val min = lines.filter { it.isNotBlank() }.minOfOrNull { indentOf(it) } ?: 0
        return lines.map { if (it.isBlank()) "" else it.drop(min.coerceAtMost(indentOf(it))) }
    }
}
