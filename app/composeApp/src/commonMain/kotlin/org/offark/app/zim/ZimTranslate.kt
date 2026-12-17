package org.offark.app.zim

import org.offark.app.translate.MtModels
import org.offark.app.translate.TranslateOutcome

/**
 * Translating a library page on the phone (F56), with the offline translator: no network, no JavaScript in
 * the viewer. The page's HTML is split into blocks (paragraphs, headings, list items, table cells), the
 * blocks are translated in batches and the viewer is sent to "<page>?offark-tr=<lang>", which it answers
 * with [rendered]: the page with the translated blocks, a notice at the top ("machine translation · see the
 * original") and, where the translated part ends, a link to translate what follows ("?offark-trmore").
 * Inline markup inside a translated block (links, bold) is lost: the block becomes plain text.
 */
object ZimTranslate {
    const val QUERY = "offark-tr"
    const val MORE = "offark-trmore"
    /** Blocks per batch: the first part of the page shows quickly, the rest on demand. */
    const val BATCH = 40
    /** Anchor at the first block of the last batch: "translate what follows" lands there, not at the top. */
    const val AT = "offark-tr-at"

    /** Labels of the notice and the links, in the app's language (set by the viewer). */
    class Labels(val notice: String, val original: String, val rest: String, val more: String)

    private class Block(val start: Int, val end: Int, val text: String)
    private class Page(val html: String, val blocks: List<Block>, val done: Array<String?>) {
        var batchStart = 0
        val translated: Int get() = done.count { it != null }
        fun next(): Int = done.indexOfFirst { it == null }
    }

    private val pages = LinkedHashMap<String, Page>()
    private fun key(bookId: String, path: String, to: String) = "$bookId|$path|$to"

    /** ISO 639-3 of a ZIM file's "Language" ("eng", "spa,eng") as the translator's two-letter code, if known. */
    fun langOf(zimLanguage: String): String? = ISO3[zimLanguage.substringBefore(',').trim().lowercase()]

    /** Blocks of [path] still to translate into [to] (null: not started). */
    fun remaining(bookId: String, path: String, to: String): Int? = zimLocked(this) {
        pages[key(bookId, path, to)]?.let { it.blocks.size - it.translated }
    }

    /**
     * Translates the next batch of [html] (the page as the viewer shows it) from [from] into [to].
     * [progress]: (done, total) of this batch. Returns null when done, or the translator's outcome on failure.
     */
    suspend fun translateNext(
        bookId: String, path: String, html: String, from: String, to: String,
        translate: suspend (String) -> TranslateOutcome,
        progress: (Int, Int) -> Unit,
    ): TranslateOutcome? {
        val k = key(bookId, path, to)
        val page = zimLocked(this) {
            pages[k]?.takeIf { it.html == html } ?: blocksOf(html).let { Page(html, it, arrayOfNulls(it.size)) }.also {
                pages[k] = it
                while (pages.size > MAX_PAGES) pages.remove(pages.keys.first())
            }
        }
        val first = page.next().takeIf { it >= 0 } ?: return null
        val last = minOf(page.blocks.size, first + BATCH)
        page.batchStart = first
        for (i in first until last) {
            progress(i - first, last - first)
            val out = StringBuilder()
            for (part in chunks(softCase(page.blocks[i].text))) {
                when (val r = translate(part)) {
                    is TranslateOutcome.Done -> { if (out.isNotEmpty()) out.append(' '); out.append(keepDomains(part, r.text.trim())) }
                    else -> return r
                }
            }
            page.done[i] = out.toString()
        }
        progress(last - first, last - first)
        return null
    }

    /** The translated page for the viewer, or null when nothing of it has been translated into [to]. */
    fun rendered(bookId: String, path: String, to: String, labels: Labels): String? {
        val page = zimLocked(this) { pages[key(bookId, path, to)] } ?: return null
        if (page.translated == 0) return null
        val sb = StringBuilder(page.html.length + 2048)
        var at = 0
        var marked = false
        for ((i, b) in page.blocks.withIndex()) {
            val t = page.done[i]
            if (t == null) {
                if (!marked) {
                    // Where the translation stops: say so, with a link to go on
                    sb.append(page.html, at, b.start)
                    at = b.start
                    val tag = page.html.lastIndexOf('<', b.start - 1).coerceAtLeast(0)
                    sb.setLength(sb.length - (b.start - tag))
                    sb.append(moreBox(labels))
                    at = tag
                    marked = true
                }
                continue
            }
            sb.append(page.html, at, b.start)
            if (i == page.batchStart && i > 0) sb.append("<span id=\"$AT\"></span>")
            sb.append(ZimHtml.escape(t))
            at = b.end
        }
        sb.append(page.html, at, page.html.length)
        return withNotice(sb.toString(), labels)
    }

    // ------------------------------------------------------------------ HTML

    private const val MAX_PAGES = 20
    private val BLOCK = Regex(
        "<(p|li|h[1-6]|dd|dt|td|th|figcaption|caption|blockquote|summary)(\\s[^>]*)?>(.*?)</\\1\\s*>",
        setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL),
    )
    private val NESTED = Regex("<(p|li|ul|ol|table|div|h[1-6]|dl|blockquote|section)[\\s>]", RegexOption.IGNORE_CASE)
    private val HIDDEN = Regex("<(script|style)[^>]*>.*?</\\1\\s*>", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
    private val SKIP = Regex("<(sup|script|style)[^>]*>.*?</\\1\\s*>", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
    private val TAG = Regex("<[^>]+>")
    private val SPACES = Regex("\\s+")
    private val ENTITY = Regex("&(#x[0-9a-fA-F]+|#\\d+|amp|lt|gt|quot|apos|nbsp|#39);")
    private val LETTER = Regex("\\p{L}.*\\p{L}", RegexOption.DOT_MATCHES_ALL)

    /** The translatable blocks of [html]: innermost text blocks with at least two letters, in page order. */
    internal fun blocksOfForTest(html: String): List<String> = blocksOf(html).map { it.text }

    private fun blocksOf(html: String): List<Block> {
        // Scripts and styles blanked out (same length, so positions hold): nothing inside them is a block
        val masked = HIDDEN.replace(html) { m -> " ".repeat(m.value.length) }
        val body = Regex("<body[^>]*>", RegexOption.IGNORE_CASE).find(masked)?.range?.last ?: 0
        val out = mutableListOf<Block>()
        var from = body
        while (true) {
            val m = BLOCK.find(masked, from) ?: break
            val inner = m.groups[3]!!
            // A block holding other blocks (a list item with its own list): look inside it instead
            if (NESTED.containsMatchIn(inner.value)) { from = m.range.first + 1; continue }
            from = m.range.last + 1
            if ("id=\"offark-" in inner.value) continue
            val text = decode(TAG.replace(SKIP.replace(html.substring(inner.range.first, inner.range.last + 1), ""), " ")).replace(SPACES, " ").trim()
            if (LETTER.containsMatchIn(text)) out += Block(inner.range.first, inner.range.last + 1, text)
        }
        return out
    }

    private fun decode(s: String): String = ENTITY.replace(s) { m ->
        when (val e = m.groupValues[1]) {
            "amp" -> "&"; "lt" -> "<"; "gt" -> ">"; "quot" -> "\""; "apos", "#39" -> "'"; "nbsp" -> " "
            else -> runCatching {
                val cp = if (e.startsWith("#x")) e.substring(2).toInt(16) else e.substring(1).toInt()
                if (cp in 0..0xFFFF) cp.toChar().toString() else m.value
            }.getOrDefault(m.value)
        }
    }

    /**
     * Headings in ALL CAPS or Title Case Like This read as names to the models ("Practical Poultry Raising" came
     * out as "Prácc práctica Avicultura Raising"): such short lines go in sentence case.
     */
    internal fun softCase(text: String): String {
        if (text.length > 160) return text
        val words = text.split(' ').filter { w -> w.any { it.isLetter() } }
        if (words.size < 2) return text
        val caps = words.all { w -> w.filter { it.isLetter() }.all { it.isUpperCase() } }
        val title = words.count { w -> w.first { it.isLetter() }.isUpperCase() } >= words.size - 1 && words.size >= 3
        if (!caps && !title) return text
        val low = text.lowercase()
        return low.replaceFirstChar { it.uppercase() }
    }

    private val DOMAIN = Regex(
        "(?<![\\p{L}\\d@.-])(?:[\\p{L}\\d-]+\\.)+(gov|mil|com|org|net|edu|int|info|io|es|fr|pt|br|mx|ar|uk|us|eu|ca)(?![\\p{L}\\d-])",
        RegexOption.IGNORE_CASE,
    )

    /**
     * Web addresses are names: the models translate them ("Ready.gov" came out as "Listo.gov"). Where the
     * translation has as many addresses ending the same way as the original, each gets back its original form.
     */
    internal fun keepDomains(source: String, translated: String): String {
        val wanted = DOMAIN.findAll(source).groupBy({ it.groupValues[1].lowercase() }, { it.value })
        if (wanted.isEmpty()) return translated
        val got = DOMAIN.findAll(translated).groupBy { it.groupValues[1].lowercase() }.mapValues { it.value.size }
        val seen = mutableMapOf<String, Int>()
        return DOMAIN.replace(translated) { m ->
            val tld = m.groupValues[1].lowercase()
            val originals = wanted[tld]
            val n = seen.getOrElse(tld) { 0 }.also { seen[tld] = it + 1 }
            if (originals != null && originals.size == got[tld]) originals[n] else m.value
        }
    }

    /** [text] in pieces the translator takes (at most [MtModels.MAX_CHARS]), cut between sentences. */
    internal fun chunks(text: String): List<String> {
        val max = MtModels.MAX_CHARS - 100
        if (text.length <= max) return listOf(text)
        val out = mutableListOf<String>()
        var rest = text
        while (rest.length > max) {
            val cut = rest.lastIndexOf(". ", max).takeIf { it > max / 3 }?.plus(1) ?: rest.lastIndexOf(' ', max).takeIf { it > 0 } ?: max
            out += rest.substring(0, cut).trim()
            rest = rest.substring(cut).trim()
        }
        if (rest.isNotEmpty()) out += rest
        return out
    }

    /** Teal of the app: reads on light and dark pages alike, with white text. */
    private const val ACCENT = "#1f7a8c"

    // A real button, not a link inside the text: it must stand out from the page (the owner, 17 dec)
    private fun moreBox(l: Labels): String =
        "<div id=\"offark-tr-more\" style=\"margin:1.5em 0;padding:1em;border:2px solid $ACCENT;border-radius:12px;" +
            "background:${ACCENT}1f;font-family:sans-serif;text-align:center\">" +
            "<div style=\"margin-bottom:.7em\">" + ZimHtml.escape(l.rest) + "</div>" +
            "<a href=\"?$MORE\" style=\"display:block;padding:.8em 1em;border-radius:10px;background:$ACCENT;color:#fff;" +
            "text-decoration:none;font-weight:bold;font-size:1.1em\">⇄ " + ZimHtml.escape(l.more) + "</a></div>"

    private fun withNotice(html: String, l: Labels): String {
        val box = "<div id=\"offark-tr-notice\" style=\"margin:.5em 0 1em;padding:.6em .9em;border-radius:8px;" +
            "background:${ACCENT}1f;border:1px solid ${ACCENT}66;font-size:.9em;font-family:sans-serif\">" + ZimHtml.escape(l.notice) +
            " <a href=\"?\" style=\"display:inline-block;margin-left:.3em;padding:.25em .7em;border-radius:6px;border:1px solid $ACCENT;" +
            "color:inherit;text-decoration:none;font-weight:bold\">" + ZimHtml.escape(l.original) + "</a></div>"
        val body = Regex("<body[^>]*>", RegexOption.IGNORE_CASE).find(html)
        return if (body != null) html.substring(0, body.range.last + 1) + box + html.substring(body.range.last + 1) else box + html
    }

    private val ISO3 = mapOf(
        "eng" to "en", "spa" to "es", "fra" to "fr", "por" to "pt", "deu" to "de", "ita" to "it", "nld" to "nl",
        "pol" to "pl", "ukr" to "uk", "rus" to "ru", "ara" to "ar", "tur" to "tr", "ces" to "cs", "ron" to "ro",
        "bul" to "bg", "ell" to "el", "hun" to "hu", "fin" to "fi", "swe" to "sv", "dan" to "da", "nob" to "nb",
        "est" to "et", "slk" to "sk", "slv" to "sl", "hrv" to "hr", "srp" to "sr", "cat" to "ca", "fas" to "fa",
        "heb" to "he", "hin" to "hi", "ind" to "id", "jpn" to "ja", "kor" to "ko", "zho" to "zh", "vie" to "vi",
        "en" to "en", "es" to "es", "fr" to "fr", "pt" to "pt",
    )
}
