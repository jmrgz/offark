package org.offark.app.zim

import org.offark.app.data.QaText

/*
 * Full-text search in the ZIM libraries (F44, phase C): from an article's HTML to passages and terms.
 *
 * Own design (no Xapian, no libzim, no kiwix code): the HTML is scanned once with a small tag scanner
 * that keeps paragraphs, list items and headings, and drops scripts, styles, tables, infoboxes, navigation
 * boxes, reference lists and "References / See also"-style sections. Paragraphs are grouped by section
 * into passages of about a hundred words, each with its section heading and that heading's anchor (so
 * "Abrir artículo" can jump to it).
 *
 * Terms reuse the guide search of "Pregunta a OffArk" (QaText: accent folding, stopwords, ES/EN plural
 * and suffix stemming). The index file stores [ZimHtmlText.VERSION] and [ZimTextTerms.VERSION]: when
 * either rule set changes, old indexes are reported as out of date and built again.
 */

/** Analysis language of a library: "es", "en", or "" (other languages: folding only, no stemming). */
object ZimTextLang {
    fun of(zimLanguage: String): String {
        val first = zimLanguage.split(',', ' ', ';').map { it.trim().lowercase() }.firstOrNull { it.isNotEmpty() } ?: return ""
        return when (first) { "spa", "es" -> "es"; "eng", "en" -> "en"; else -> "" }
    }
}

object ZimTextTerms {
    /** Bump when QaText's folding, stopwords or stemming change, or the rules below (indexes become stale). */
    const val VERSION = 1
    const val MAX_TERM = 40

    /** Term for a folded word, or null (stopword, too long, long number). */
    fun term(folded: String, lang: String): String? {
        if (folded.length > MAX_TERM) return null
        if (folded.length > 6 && folded.all { it.isDigit() }) return null
        return when (lang) {
            "es", "en" -> QaText.term(folded, lang)
            else -> folded.takeIf { it.length >= 2 }
        }
    }

    /** Calls [out] with each term of [s], in order. */
    inline fun forEach(s: String, lang: String, out: (String) -> Unit) {
        val sb = StringBuilder()
        var i = 0
        val n = s.length
        while (i < n) {
            if (!s[i].isLetterOrDigit()) { i++; continue }
            sb.setLength(0)
            while (i < n && s[i].isLetterOrDigit()) { sb.append(QaText.fold(s[i])); i++ }
            term(sb.toString(), lang)?.let(out)
        }
    }

    fun terms(s: String, lang: String): List<String> = ArrayList<String>().also { l -> forEach(s, lang) { l += it } }
}

/** One passage of an article: its section heading ("" for the introduction), the heading's anchor and the text. */
class ZimTextPassage(val heading: String, val anchor: String, val text: String) {
    override fun toString() = "[$heading#$anchor] ${text.take(60)}"
}

object ZimHtmlText {
    /**
     * Bump when the extraction changes (passages are addressed by their number in the article).
     * 2: PDF documents are indexed too, and web pages outside the title listing when it lists almost none.
     */
    const val VERSION = 2
    /** Larger articles are cut here (the rest is not indexed). */
    const val MAX_HTML_CHARS = 3_000_000
    const val MAX_PASSAGES = 4000
    private const val TARGET_WORDS = 90
    private const val MAX_WORDS = 130
    private const val MIN_WORDS = 4
    private const val MAX_DEPTH = 1000

    private val skipTags = setOf(
        "script", "style", "table", "sup", "noscript", "figure", "math", "svg", "nav", "aside", "header", "footer",
        "button", "form", "select", "textarea", "template", "iframe", "object", "audio", "video", "map", "head", "title",
        "canvas", "dialog",
    )
    private val rawTextTags = setOf("script", "style", "textarea", "title", "svg", "math")
    private val skipClasses = setOf(
        "infobox", "navbox", "vertical-navbox", "navbox-inner", "navbar", "reference", "references", "reflist", "refbegin",
        "mw-references-wrap", "mw-editsection", "noprint", "metadata", "ambox", "hatnote", "dablink", "toc", "thumb",
        "gallery", "mbox-small", "sistersitebox", "catlinks", "mw-cite-backlink", "citation", "authority-control",
        "succession-box", "portal", "side-box", "shortdescription", "mw-jump-link", "printfooter", "mw-empty-elt",
        "noexcerpt", "mw-kartographer-maplink", "external", "reference-text", "plainlinks", "rellink", "relarticle",
    )
    private val voidTags = setOf(
        "area", "base", "br", "col", "embed", "hr", "img", "input", "link", "meta", "param", "source", "track", "wbr", "keygen",
    )
    private val blockTags = setOf(
        "p", "li", "dd", "dt", "blockquote", "div", "section", "ul", "ol", "dl", "pre", "tr", "details", "summary",
        "article", "main", "center", "br", "hr", "body", "caption", "figcaption",
    )
    /** Section headings whose text is never indexed (folded, without accents). */
    private val droppedSections = setOf(
        "referencias", "references", "notas", "notes", "notas y referencias", "notes and references", "enlaces externos",
        "external links", "bibliografia", "bibliography", "vease tambien", "see also", "further reading",
        "lecturas adicionales", "lectura adicional", "fuentes", "sources", "citations", "footnotes", "notas al pie",
        "referencias bibliograficas", "otras lecturas", "enlaces", "links", "works cited", "obras citadas", "citas",
    )

    private class Para(val heading: String, val anchor: String, val text: String, val words: Int)

    /** Passages of an article, in order. Never throws on bad HTML. */
    fun passages(htmlIn: String): List<ZimTextPassage> {
        val html = if (htmlIn.length > MAX_HTML_CHARS) htmlIn.substring(0, MAX_HTML_CHARS) else htmlIn
        val paras = ArrayList<Para>()
        val stack = ArrayList<String>()
        val skipFlags = ArrayList<Boolean>()
        var skipDepth = 0
        var heading = ""
        var anchor = ""
        var dropLevel = 0
        var inHeading = 0
        var headingAnchor = ""
        val headingBuf = StringBuilder()
        val buf = StringBuilder()

        fun flush() {
            val t = collapse(buf)
            buf.setLength(0)
            if (t.isEmpty() || dropLevel > 0) return
            paras += Para(heading, anchor, t, countWords(t))
        }

        var i = 0
        val n = html.length
        while (i < n) {
            val c = html[i]
            if (c != '<') {
                val end = html.indexOf('<', i).let { if (it < 0) n else it }
                if (skipDepth == 0) {
                    val target = if (inHeading > 0) headingBuf else buf
                    if (inHeading > 0 || dropLevel == 0) decodeEntities(html, i, end, target)
                }
                i = end
                continue
            }
            // Comments, doctype, processing instructions.
            if (html.startsWith("<!--", i)) { val e = html.indexOf("-->", i + 4); i = if (e < 0) n else e + 3; continue }
            if (i + 1 < n && (html[i + 1] == '!' || html[i + 1] == '?')) { val e = html.indexOf('>', i); i = if (e < 0) n else e + 1; continue }
            val closing = i + 1 < n && html[i + 1] == '/'
            var p = i + (if (closing) 2 else 1)
            val nameStart = p
            while (p < n && (html[p].isLetterOrDigit() || html[p] == '-' || html[p] == ':')) p++
            if (p == nameStart) { // a lone '<' in text
                if (skipDepth == 0 && dropLevel == 0 && inHeading == 0) buf.append('<')
                if (skipDepth == 0 && inHeading > 0) headingBuf.append('<')
                i++; continue
            }
            val name = html.substring(nameStart, p).lowercase()
            // Attributes (only id, class, style and hidden matter).
            var id = ""
            var cls = ""
            var hidden = false
            var selfClosing = false
            while (p < n && html[p] != '>') {
                val ch = html[p]
                if (ch == '/' ) { selfClosing = true; p++; continue }
                if (ch.isWhitespace()) { p++; continue }
                selfClosing = false
                val aStart = p
                while (p < n && !html[p].isWhitespace() && html[p] != '=' && html[p] != '>' && html[p] != '/') p++
                val attr = html.substring(aStart, p).lowercase()
                if (aStart == p) { p++; continue }
                while (p < n && html[p].isWhitespace()) p++
                var value = ""
                if (p < n && html[p] == '=') {
                    p++
                    while (p < n && html[p].isWhitespace()) p++
                    if (p < n && (html[p] == '"' || html[p] == '\'')) {
                        val q = html[p]
                        val e = html.indexOf(q, p + 1).let { if (it < 0) n else it }
                        value = html.substring(p + 1, e)
                        p = minOf(n, e + 1)
                    } else {
                        val vs = p
                        while (p < n && !html[p].isWhitespace() && html[p] != '>') p++
                        value = html.substring(vs, p)
                    }
                }
                when (attr) {
                    "id" -> id = value
                    "class" -> cls = value
                    "hidden" -> hidden = true
                    "style" -> if (value.replace(" ", "").lowercase().contains("display:none")) hidden = true
                    "aria-hidden" -> if (value == "true") hidden = true
                }
            }
            i = if (p < n) p + 1 else n
            val level = if (name.length == 2 && name[0] == 'h' && name[1] in '1'..'6') name[1] - '0' else 0

            if (closing) {
                if (level > 0 && inHeading > 0) {
                    val text = collapse(headingBuf)
                    headingBuf.setLength(0)
                    val lvl = inHeading
                    inHeading = 0
                    if (lvl == 1) { heading = ""; anchor = ""; dropLevel = 0 }
                    else {
                        if (dropLevel > 0 && lvl <= dropLevel) dropLevel = 0
                        if (dropLevel == 0) {
                            if (ZimText.normalize(text) in droppedSections) dropLevel = lvl
                            heading = text
                            anchor = headingAnchor
                        }
                    }
                }
                val at = stack.lastIndexOf(name)
                if (at >= 0) {
                    while (stack.size > at) {
                        stack.removeAt(stack.lastIndex)
                        if (skipFlags.removeAt(skipFlags.lastIndex)) skipDepth--
                    }
                }
                if (name in blockTags && inHeading == 0) flush()
                continue
            }

            // Opening tag.
            if (name in rawTextTags && !selfClosing) {
                val e = indexOfIgnoreCase(html, "</$name", i)
                i = if (e < 0) n else (html.indexOf('>', e).let { if (it < 0) n else it + 1 })
                continue
            }
            val skip = name in skipTags || hidden || (cls.isNotEmpty() && cls.split(' ').any { it in skipClasses }) ||
                id == "toc" || id == "references" || id == "catlinks"
            if (skipDepth == 0 && inHeading > 0 && headingAnchor.isEmpty() && id.isNotEmpty()) headingAnchor = id
            if (level > 0 && skipDepth == 0 && !skip) {
                flush()
                inHeading = level
                headingAnchor = id
                headingBuf.setLength(0)
            } else if (name in blockTags && inHeading == 0) {
                flush()
            } else if (name == "br" && inHeading > 0) {
                headingBuf.append(' ')
            }
            if (name !in voidTags && !selfClosing && stack.size < MAX_DEPTH) {
                stack += name
                skipFlags += skip
                if (skip) skipDepth++
            }
        }
        flush()
        return group(paras)
    }

    /** Passages from (heading, anchor, text) paragraphs given by another extractor (PDF pages). */
    internal fun fromParagraphs(paras: List<Triple<String, String, String>>): List<ZimTextPassage> =
        group(paras.flatMap { (h, a, t) -> t.split("\n\n").map { it.trim() }.filter { it.isNotEmpty() }.map { Para(h, a, it, countWords(it)) } })

    /** Paragraphs -> passages: same section, about [TARGET_WORDS] words; long paragraphs split at sentences. */
    private fun group(paras: List<Para>): List<ZimTextPassage> {
        val out = ArrayList<ZimTextPassage>()
        val cur = StringBuilder()
        var curWords = 0
        var curHeading = ""
        var curAnchor = ""
        fun emit() {
            if (curWords >= MIN_WORDS && out.size < MAX_PASSAGES) out += ZimTextPassage(curHeading, curAnchor, cur.toString())
            cur.setLength(0); curWords = 0
        }
        for (p in paras) {
            val pieces = if (p.words > MAX_WORDS) splitLong(p.text) else listOf(p.text to p.words)
            for ((text, words) in pieces) {
                if (curWords > 0 && (p.heading != curHeading || p.anchor != curAnchor || curWords + words > MAX_WORDS || curWords >= TARGET_WORDS)) emit()
                if (curWords == 0) { curHeading = p.heading; curAnchor = p.anchor }
                if (cur.isNotEmpty()) cur.append('\n')
                cur.append(text)
                curWords += words
            }
        }
        if (curWords > 0) emit()
        return out
    }

    /** Splits a long paragraph at sentence ends into pieces of at most about [TARGET_WORDS] words. */
    private fun splitLong(text: String): List<Pair<String, Int>> {
        val out = ArrayList<Pair<String, Int>>()
        val sb = StringBuilder()
        var words = 0
        var start = 0
        var i = 0
        fun cut(end: Int) {
            val s = text.substring(start, end).trim()
            start = end
            if (s.isEmpty()) return
            val w = countWords(s)
            if (words > 0 && words + w > TARGET_WORDS) { out += sb.toString() to words; sb.setLength(0); words = 0 }
            if (sb.isNotEmpty()) sb.append(' ')
            sb.append(s)
            words += w
        }
        while (i < text.length) {
            val c = text[i]
            if ((c == '.' || c == '!' || c == '?') && i + 1 < text.length && text[i + 1] == ' ') cut(i + 1)
            i++
        }
        cut(text.length)
        if (words > 0) out += sb.toString() to words
        // A run-on text without sentence ends: hard cut every MAX_WORDS words.
        return out.flatMap { (s, w) ->
            if (w <= MAX_WORDS * 2) listOf(s to w)
            else s.split(' ').chunked(TARGET_WORDS).map { it.joinToString(" ") to it.size }
        }
    }

    private fun countWords(s: String): Int {
        var n = 0
        var inWord = false
        for (c in s) {
            if (c.isLetterOrDigit()) { if (!inWord) { n++; inWord = true } } else inWord = false
        }
        return n
    }

    /** Text with whitespace (and no-break spaces) collapsed to single spaces, trimmed. */
    private fun collapse(sb: StringBuilder): String {
        val out = StringBuilder(sb.length)
        var space = false
        for (c in sb) {
            if (c.isWhitespace() || c == ' ' || c == '​') { space = true; continue }
            if (space && out.isNotEmpty()) out.append(' ')
            space = false
            out.append(c)
        }
        return out.toString()
    }

    private fun indexOfIgnoreCase(s: String, what: String, from: Int): Int {
        var i = from
        val last = s.length - what.length
        while (i <= last) {
            if (s.regionMatches(i, what, 0, what.length, ignoreCase = true)) return i
            i = s.indexOf('<', i + 1).let { if (it < 0) return -1 else it }
        }
        return -1
    }

    private val named = mapOf(
        "amp" to "&", "lt" to "<", "gt" to ">", "quot" to "\"", "apos" to "'", "nbsp" to " ", "ndash" to "–",
        "mdash" to "—", "hellip" to "…", "laquo" to "«", "raquo" to "»", "lsquo" to "‘", "rsquo" to "’", "ldquo" to "“",
        "rdquo" to "”", "middot" to "·", "deg" to "°", "times" to "×", "minus" to "−", "shy" to "", "thinsp" to " ",
        "ensp" to " ", "emsp" to " ", "zwj" to "", "zwnj" to "", "iexcl" to "¡", "iquest" to "¿", "ordf" to "ª", "ordm" to "º",
        "aacute" to "á", "eacute" to "é", "iacute" to "í", "oacute" to "ó", "uacute" to "ú", "ntilde" to "ñ", "uuml" to "ü",
        "Aacute" to "Á", "Eacute" to "É", "Iacute" to "Í", "Oacute" to "Ó", "Uacute" to "Ú", "Ntilde" to "Ñ", "Uuml" to "Ü",
        "agrave" to "à", "egrave" to "è", "ograve" to "ò", "ccedil" to "ç", "Ccedil" to "Ç", "auml" to "ä", "ouml" to "ö",
        "micro" to "µ", "plusmn" to "±", "frac12" to "½", "copy" to "©", "reg" to "®", "euro" to "€", "pound" to "£",
    )

    /** Appends html[from, to) to [out] with character references decoded. */
    internal fun decodeEntities(html: String, from: Int, to: Int, out: StringBuilder) {
        var i = from
        while (i < to) {
            val c = html[i]
            if (c != '&') { out.append(c); i++; continue }
            val semi = html.indexOf(';', i + 1)
            if (semi < 0 || semi >= to || semi - i > 12) { out.append(c); i++; continue }
            val body = html.substring(i + 1, semi)
            val decoded: String? = if (body.startsWith("#")) {
                val code = if (body.length > 1 && (body[1] == 'x' || body[1] == 'X')) body.substring(2).toIntOrNull(16) else body.substring(1).toIntOrNull()
                code?.takeIf { it in 1..0x10FFFF && it !in 0xD800..0xDFFF }?.let { codePointString(it) }
            } else named[body]
            if (decoded == null) { out.append(c); i++ } else { out.append(decoded); i = semi + 1 }
        }
    }

    private fun codePointString(cp: Int): String =
        if (cp < 0x10000) cp.toChar().toString()
        else {
            val v = cp - 0x10000
            charArrayOf((0xD800 + (v shr 10)).toChar(), (0xDC00 + (v and 0x3FF)).toChar()).concatToString()
        }
}

/** The documents of a library that the full-text index reads: web pages and PDF files. */
object ZimDocText {
    /** Largest web page read. */
    const val MAX_HTML = 8 * 1024 * 1024

    fun isHtml(mime: String): Boolean = mime.substringBefore(';').trim().equals("text/html", true)

    /**
     * Passages of a document entry (HTML article or PDF), in order. Throws if it cannot be read.
     * [cached]: PDF pages come from (and go to) [ZimPdfCache] — searches and the viewer; the index
     * builder reads every document once and passes false.
     */
    fun passages(zim: ZimFile, e: ZimEntry, cached: Boolean = false): List<ZimTextPassage> {
        val mime = zim.mimeType(e)
        return if (ZimPdfText.isPdf(mime)) {
            ZimPdfText.passages(if (cached) pdfPages(zim, e) else ZimPdfText.pages(zim.content(e, ZimPdfText.MAX_PDF)))
        } else ZimHtmlText.passages(ZimHtml.decode(zim.content(e, MAX_HTML), mime))
    }

    /** Text pages of the PDF [e], through [ZimPdfCache]. Throws if the entry cannot be read. */
    fun pdfPages(zim: ZimFile, e: ZimEntry): List<ZimPdfPage> {
        val key = ZimPdfCache.key(zim, e)
        ZimPdfCache.get(key)?.let { return it }
        return ZimPdfText.pages(zim.content(e, ZimPdfText.MAX_PDF)).also { ZimPdfCache.put(key, it) }
    }

    /** Title shown and indexed for an entry: the collection's title for a PDF, else the entry's title. */
    fun title(zim: ZimFile, e: ZimEntry, titles: Map<String, String>): String {
        titles[e.path]?.let { return it }
        if (e.title == e.path && ZimPdfText.isPdf(zim.mimeType(e))) return fileTitle(e.path).ifBlank { e.title }
        return e.title
    }

    /** "files/Knots (1).pdf" -> "Knots (1)". */
    fun fileTitle(path: String): String = path.substringAfterLast('/').substringBeforeLast('.')
}

/**
 * Extracted text pages of the PDFs read lately (search excerpts, the viewer's text page): extracting a
 * big PDF takes 0.1–0.5 s on a PC, and every search hit in it needs the same pages again. Least recently
 * used first out; bounded by [MAX_CHARS] characters of text (~2 bytes each) and [MAX_DOCS] documents.
 */
object ZimPdfCache {
    const val MAX_CHARS = 3_000_000L
    const val MAX_DOCS = 12
    /** Larger documents are not kept (they would push out everything else). */
    const val MAX_DOC_CHARS = 1_500_000L

    private val lock = Any()
    private val map = LinkedHashMap<String, Pair<List<ZimPdfPage>, Long>>()
    private var chars = 0L

    fun key(zim: ZimFile, e: ZimEntry): String = zim.header.uuidHex + ":" + zim.size + ":" + e.index

    fun get(key: String): List<ZimPdfPage>? = zimLocked(lock) {
        val v = map.remove(key) ?: return@zimLocked null
        map[key] = v // most recent last
        v.first
    }

    fun put(key: String, pages: List<ZimPdfPage>) {
        val size = pages.sumOf { it.text.length.toLong() } + 64
        if (size > MAX_DOC_CHARS) return
        zimLocked(lock) {
            map.remove(key)?.let { chars -= it.second }
            map[key] = pages to size
            chars += size
            val it = map.entries.iterator()
            while ((chars > MAX_CHARS || map.size > MAX_DOCS) && it.hasNext()) {
                val old = it.next()
                if (old.key == key) break
                chars -= old.value.second
                it.remove()
            }
        }
    }

    /** Characters held now (tests). */
    val size: Long get() = zimLocked(lock) { chars }
    val count: Int get() = zimLocked(lock) { map.size }

    fun clear() = zimLocked(lock) { map.clear(); chars = 0 }
}

/** A document of a nautilus collection, as its "database.js" describes it. */
class ZimDoc(
    /** Entry path ("files/Knots (1).pdf"). */
    val path: String,
    val title: String,
    val description: String,
    val author: String,
    /** Its language when the collection has several ("lg": "es"); empty otherwise. */
    val lang: String = "",
)

/**
 * Titles of the files of a nautilus collection (zimgit-* libraries): its "database.js" lists each document
 * as {'ti': title, 'dsc': description, 'aut': author, 'fp': ['file.pdf']} and the files live under "files/".
 */
object ZimDocTitles {
    private val record = Regex("\\{[^{}]*\\}")
    private fun field(name: String) = Regex("[\"']$name[\"']\\s*:\\s*(?:\\[\\s*)?(\"(?:\\\\.|[^\"\\\\])*\"|'(?:\\\\.|[^'\\\\])*')")
    private val title = field("ti")
    private val description = field("dsc")
    private val author = field("aut")
    private val file = field("fp")
    private val language = field("lg")

    private val lock = Any()
    /** Last files read (ZimFile key -> documents): a few, they are small. */
    private val cache = LinkedHashMap<String, List<ZimDoc>>()

    /** Entry path -> title; empty for other libraries. Never throws. */
    fun of(zim: ZimFile): Map<String, String> = docs(zim).associate { it.path to it.title }

    /** The collection's documents in the order of "database.js"; empty for other libraries. Never throws. */
    fun docs(zim: ZimFile): List<ZimDoc> {
        val key = zim.header.uuidHex + ":" + zim.size
        zimLocked(lock) { cache[key] }?.let { return it }
        val docs = runCatching {
            val db = zim.find(zim.articleNamespace, "database.js")?.let { zim.resolve(it) }
            if (db == null) ZimGutenberg.docs(zim) else parseDocs(zim.content(db, 4 * 1024 * 1024).decodeToString())
        }.getOrElse { emptyList() }
        zimLocked(lock) {
            cache[key] = docs
            if (cache.size > 8) cache.remove(cache.keys.first())
        }
        return docs
    }

    internal fun parse(js: String): Map<String, String> = parseDocs(js).associate { it.path to it.title }

    internal fun parseDocs(js: String): List<ZimDoc> {
        val out = ArrayList<ZimDoc>()
        val seen = HashSet<String>()
        for (m in record.findAll(js)) {
            if (out.size >= 100_000) break
            val r = m.value
            fun get(f: Regex) = f.find(r)?.groupValues?.get(1)?.let(::unquote)?.trim().orEmpty()
            val t = get(title)
            val f = get(file)
            if (t.isEmpty() || f.isEmpty() || !seen.add(f)) continue
            out += ZimDoc("files/$f", t, get(description), get(author), get(language))
        }
        return out
    }

    private fun unquote(q: String): String {
        val body = q.substring(1, q.length - 1)
        val sb = StringBuilder(body.length)
        var i = 0
        while (i < body.length) {
            val c = body[i]
            if (c == '\\' && i + 1 < body.length) {
                val n = body[i + 1]
                if (n == 'u' && i + 5 < body.length) {
                    val v = body.substring(i + 2, i + 6).toIntOrNull(16)
                    if (v != null) { sb.append(v.toChar()); i += 6; continue }
                }
                sb.append(when (n) { 'n' -> ' '; 't' -> ' '; else -> n }); i += 2; continue
            }
            sb.append(c); i++
        }
        return sb.toString()
    }
}
