package org.offark.app.markdown

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withLink
import androidx.compose.ui.text.withStyle

/** Inline Markdown -> AnnotatedString: **bold**, *italic*, `code`, ~~strike~~, [links](href), \escapes. */
class InlineParser(
    private val linkColor: Color,
    private val codeBackground: Color,
    val onLink: (String) -> Unit,
) {
    fun parse(text: String): AnnotatedString = buildAnnotatedString { render(text) }

    private fun AnnotatedString.Builder.render(s: String) {
        var i = 0
        val plain = StringBuilder()
        fun flush() { if (plain.isNotEmpty()) { append(plain.toString()); plain.clear() } }
        while (i < s.length) {
            val c = s[i]
            // escape
            if (c == '\\' && i + 1 < s.length && s[i + 1] in "\\`*_{}[]()#+-.!|~<>") {
                plain.append(s[i + 1]); i += 2; continue
            }
            // hard line break from paragraph joiner
            if (c == '`') {
                val end = s.indexOf('`', i + 1)
                if (end > i) {
                    flush()
                    withStyle(SpanStyle(fontFamily = FontFamily.Monospace, background = codeBackground)) {
                        append(s.substring(i + 1, end))
                    }
                    i = end + 1; continue
                }
            }
            if ((c == '*' || c == '_') && i + 1 < s.length && s[i + 1] == c) {
                val delim = "$c$c"
                val end = s.indexOf(delim, i + 2)
                if (end > i + 2 && canOpen(s, i, 2) ) {
                    flush()
                    withStyle(SpanStyle(fontWeight = FontWeight.Bold)) { render(s.substring(i + 2, end)) }
                    i = end + 2; continue
                }
            }
            if ((c == '*' || c == '_') && canOpen(s, i, 1)) {
                val end = findSingleClose(s, i + 1, c)
                if (end > i + 1) {
                    flush()
                    withStyle(SpanStyle(fontStyle = FontStyle.Italic)) { render(s.substring(i + 1, end)) }
                    i = end + 1; continue
                }
            }
            if (c == '~' && s.startsWith("~~", i)) {
                val end = s.indexOf("~~", i + 2)
                if (end > i + 2) {
                    flush()
                    withStyle(SpanStyle(textDecoration = TextDecoration.LineThrough)) { render(s.substring(i + 2, end)) }
                    i = end + 2; continue
                }
            }
            if (c == '[') {
                val close = findBracketClose(s, i)
                if (close > 0 && close + 1 < s.length && s[close + 1] == '(') {
                    val parenEnd = s.indexOf(')', close + 2)
                    if (parenEnd > 0) {
                        flush()
                        val label = s.substring(i + 1, close)
                        val href = s.substring(close + 2, parenEnd).trim().substringBefore(' ')
                        withLink(
                            LinkAnnotation.Clickable(
                                tag = href,
                                styles = TextLinkStyles(SpanStyle(color = linkColor, textDecoration = TextDecoration.Underline, fontWeight = FontWeight.SemiBold)),
                                linkInteractionListener = { onLink(href) },
                            )
                        ) { render(label) }
                        i = parenEnd + 1; continue
                    }
                }
            }
            // drop inline HTML tags like <br>
            if (c == '<') {
                val end = s.indexOf('>', i)
                if (end > i && Regex("^</?[a-zA-Z][^>]*>$").matches(s.substring(i, end + 1))) {
                    if (s.substring(i, end + 1).lowercase().startsWith("<br")) plain.append('\n')
                    i = end + 1; continue
                }
            }
            plain.append(c)
            i++
        }
        flush()
    }

    private fun canOpen(s: String, i: Int, n: Int): Boolean {
        val next = s.getOrNull(i + n) ?: return false
        if (next.isWhitespace()) return false
        // underscores inside words (snake_case) do not open emphasis
        if (s[i] == '_' && i > 0 && s[i - 1].isLetterOrDigit()) return false
        return true
    }

    private fun findSingleClose(s: String, from: Int, c: Char): Int {
        var k = from
        while (k < s.length) {
            if (s[k] == '\\') { k += 2; continue }
            if (s[k] == c) {
                val doubled = s.getOrNull(k + 1) == c
                if (doubled) { k += 2; continue }
                if (!s[k - 1].isWhitespace() && !(c == '_' && s.getOrNull(k + 1)?.isLetterOrDigit() == true)) return k
            }
            k++
        }
        return -1
    }

    private fun findBracketClose(s: String, open: Int): Int {
        var depth = 0
        for (k in open until s.length) {
            when (s[k]) {
                '[' -> depth++
                ']' -> { depth--; if (depth == 0) return k }
            }
        }
        return -1
    }
}
