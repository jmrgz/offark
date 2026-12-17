package org.offark.app.zim

import kotlin.math.abs
import kotlin.math.hypot

/*
 * Text of the PDF documents inside a ZIM (F44 phase C). Many Kiwix libraries are not web pages at all:
 * the "zimgit-*" collections (knots, water, food preparation, post-disaster, USDA canning…) are made
 * with nautilus and hold a handful of PDF books plus one JavaScript page that lists them. Their real
 * content is the PDFs, so the full-text index reads them too.
 *
 * Own small reader written from the public PDF specification (ISO 32000), no third-party code: it scans
 * the file for objects ("n g obj", also inside object streams) instead of trusting the cross-reference
 * table (old and broken files work too), walks the page tree, decodes content streams (Flate, LZW,
 * ASCIIHex, ASCII85) and turns the text operators into lines, using the font's ToUnicode map, its
 * encoding (WinAnsi, MacRoman, Standard, /Differences with glyph names) and its widths to place the
 * spaces. Image-only (scanned) pages simply give no text. Never throws; everything is bounded.
 */

/**
 * Size of the picture of one PDF page in the page view (Android: ZimPdfPages.android.kt). The page is
 * drawn as wide as the screen, but never wider than [MAX_WIDTH] nor with more than [MAX_PIXELS] pixels
 * (4 bytes each: at most 12 MB per page; a very long page is drawn narrower).
 */
object ZimPdfRaster {
    const val MAX_WIDTH = 1440
    const val MAX_PIXELS = 3_000_000
    /** Largest PDF copied out of a ZIM to be drawn (scanned books are big; text reading stops at [ZimPdfText.MAX_PDF]). */
    const val MAX_PDF = 512L * 1024 * 1024

    /** (width, height) in pixels for a page of [pageW] x [pageH] points shown [screenW] pixels wide. */
    fun size(pageW: Int, pageH: Int, screenW: Int): Pair<Int, Int> {
        val pw = pageW.coerceAtLeast(1).toDouble()
        val ph = pageH.coerceAtLeast(1).toDouble()
        var w = screenW.coerceIn(1, MAX_WIDTH).toDouble()
        if (w * (w * ph / pw) > MAX_PIXELS) w = kotlin.math.sqrt(MAX_PIXELS * pw / ph)
        val outW = w.toInt().coerceAtLeast(1)
        val outH = (outW * ph / pw).toInt().coerceIn(1, MAX_PIXELS)
        return outW to outH
    }
}

/** Text of one page (1-based number). */
class ZimPdfPage(val number: Int, val text: String)

object ZimPdfText {
    /** Largest PDF read (bigger ones are skipped). The Air Force's SERE handbook is 47 MB. */
    const val MAX_PDF = 64 * 1024 * 1024
    private const val MAX_STREAM = 16 * 1024 * 1024
    private const val MAX_DECODED_TOTAL = 96L * 1024 * 1024
    private const val MAX_PAGES = 3000
    private const val MAX_OBJECTS = 2_000_000
    private const val MAX_FORM_DEPTH = 4
    private const val MAX_STEPS = 5_000_000

    fun isPdf(mime: String): Boolean = mime.substringBefore(';').trim().equals("application/pdf", true)

    /** Pages with text, in order (pages without text are left out). Never throws. */
    fun pages(pdf: ByteArray): List<ZimPdfPage> = runCatching { tidy(Doc(pdf).pages()) }.getOrElse { emptyList() }

    /** [pages] as read, before [tidy] (tests). */
    internal fun rawPages(pdf: ByteArray): List<ZimPdfPage> = runCatching { Doc(pdf).pages() }.getOrElse { emptyList() }

    /**
     * Makes the text read like a book, not like a printed sheet: the running heads and page numbers repeated
     * at the top or bottom of the pages go, words split at the end of a line by a scanned book ("pro¬ tecting")
     * are joined, and a sentence cut by a page or a column ends in one paragraph. Never adds text.
     */
    internal fun tidy(pages: List<ZimPdfPage>): List<ZimPdfPage> {
        val blocks = pages.map { p -> p.text.split("\n\n").map { joinSplitWords(it).trim() }.filter { it.isNotEmpty() }.toMutableList() }
        // Running heads and feet: short blocks among the first or last two of a page, the same on several pages
        // once their numbers are left out ("FM 5-125", "2-4 Knots, Splices…", "4 Listo.gov", "n6 CAMPING AND WOODCRAFT")
        val edgeCount = HashMap<String, Int>()
        for (b in blocks) edges(b).mapTo(HashSet()) { runningKey(b[it]) }.forEach { edgeCount[it] = (edgeCount[it] ?: 0) + 1 }
        val repeated = if (pages.size >= 4) edgeCount.filter { (k, n) -> n >= 3 && n * 20 >= pages.size || k.isEmpty() && n >= 2 }.keys else emptySet()
        // A lone word ("NOTE", "WARNING") is a heading of the text unless a page number goes with it ("FM 5-125")
        // A finished sentence is text, not a running head
        fun running(t: String) = t.length <= 90 && (t.trimEnd().lastOrNull() ?: ' ') !in ".!?:" && runningKey(t).let { k -> k in repeated && (' ' in k || t.any { it.isDigit() }) }
        for (b in blocks) edges(b).sortedDescending().forEach { i -> if (running(b[i])) b.removeAt(i) }
        // A sentence cut by a column or a page: the next block starts in lower case and this one did not end
        for (b in blocks) {
            var i = 1
            while (i < b.size) if (continues(b[i - 1], b[i])) { b[i - 1] = b[i - 1] + " " + b[i]; b.removeAt(i) } else i++
        }
        for (k in 1 until blocks.size) {
            val prev = blocks[k - 1]; val cur = blocks[k]
            if (prev.isNotEmpty() && cur.isNotEmpty() && pages[k].number == pages[k - 1].number + 1 && continues(prev.last(), cur.first())) {
                prev[prev.size - 1] = prev.last() + " " + cur.removeAt(0)
            }
        }
        return pages.indices.mapNotNull { k -> blocks[k].takeIf { it.isNotEmpty() }?.let { ZimPdfPage(pages[k].number, it.joinToString("\n\n")) } }
    }

    private fun edges(b: List<String>): List<Int> = (listOf(0, 1, b.size - 2, b.size - 1)).filter { it in b.indices }.distinct()

    /** A block without its numbers (and words with digits, like a scanned "n6"), in lower case. */
    private fun runningKey(t: String): String =
        t.split(' ').filter { w -> w.none { it.isDigit() } }.joinToString(" ").lowercase().trim(' ', '.', '-', '|', '·')

    private val splitWord = Regex("(\\p{L})[¬\u00AD]\\s*(\\p{Ll})")
    private fun joinSplitWords(t: String): String = if ('¬' in t || '\u00AD' in t) t.replace(splitWord, "$1$2") else t

    private fun continues(a: String, b: String): Boolean {
        val end = a.trimEnd().lastOrNull() ?: return false
        val start = b.firstOrNull() ?: return false
        return start.isLowerCase() && end !in ".!?:;)]\"”»…" && !a.trimEnd().endsWith("-") && !listItem.containsMatchIn(b)
    }

    /** "a. Evaluate…", "b) …", "(1) …", "iv. …": an item of a list starts a block of its own. */
    private val listItem = Regex("^(?:[a-z]{1,4}[.)]|\\(\\w{1,4}\\))\\s")

    /** Passages of a PDF: section heading "p. N", anchor "page-N" (the viewer's page view has these ids). */
    fun passages(pdf: ByteArray): List<ZimTextPassage> = passages(pages(pdf))

    /** Passages of already extracted [pages] (see [ZimPdfCache]). */
    fun passages(pages: List<ZimPdfPage>): List<ZimTextPassage> =
        ZimHtmlText.fromParagraphs(pages.map { Triple("p. ${it.number}", anchor(it.number), it.text) })

    fun anchor(page: Int) = "page-$page"

    /**
     * A plain HTML page with the text of the PDF, one section per page. [pagesLink] (href, label): a link
     * under the title to the pages as images (where the platform can draw them).
     */
    fun html(title: String, pdf: ByteArray, emptyMessage: String, pagesLink: Pair<String, String>? = null): String =
        html(title, pages(pdf), emptyMessage, pagesLink)

    /** [html] of already extracted [ps]. */
    fun html(title: String, ps: List<ZimPdfPage>, emptyMessage: String, pagesLink: Pair<String, String>? = null): String {
        val sb = StringBuilder()
        sb.append("<!DOCTYPE html><html><head><meta charset=\"utf-8\"><title>").append(ZimHtml.escape(title)).append("</title></head><body>")
        sb.append("<h1>").append(ZimHtml.escape(title)).append("</h1>")
        if (pagesLink != null) {
            sb.append("<p><a id=\"offark-pdf-pages\" href=\"").append(ZimHtml.escape(pagesLink.first)).append("\">")
                .append(ZimHtml.escape(pagesLink.second)).append("</a></p>")
        }
        if (ps.isEmpty()) sb.append("<p>").append(ZimHtml.escape(emptyMessage)).append("</p>")
        for (p in ps) {
            sb.append("<h2 id=\"").append(anchor(p.number)).append("\">p. ").append(p.number).append("</h2>")
            for (para in p.text.split("\n\n")) if (para.isNotBlank()) sb.append("<p>").append(ZimHtml.escape(para)).append("</p>")
        }
        sb.append("</body></html>")
        return sb.toString()
    }

    // ------------------------------------------------------------------ objects
    private sealed interface Obj
    private class Num(val v: Double) : Obj { val i: Int get() = v.toInt() }
    private class Str(val b: ByteArray) : Obj
    private class Name(val n: String) : Obj
    private class Arr(val items: List<Obj>) : Obj
    private class Dict(val map: Map<String, Obj>) : Obj { operator fun get(k: String) = map[k] }
    private class Ref(val num: Int, val gen: Int) : Obj
    private class Op(val op: String) : Obj
    private object Null : Obj
    private class Bool(val v: Boolean) : Obj
    /** A stream object: its dictionary and raw (still encoded) data range. */
    private class Stream(val dict: Dict, val data: ByteArray, val start: Int, val end: Int) : Obj

    private fun isWs(c: Int) = c == 0 || c == 9 || c == 10 || c == 12 || c == 13 || c == 32
    private fun isDelim(c: Int) = c == '('.code || c == ')'.code || c == '<'.code || c == '>'.code || c == '['.code ||
        c == ']'.code || c == '{'.code || c == '}'.code || c == '/'.code || c == '%'.code

    /** Tokenizer/parser over a byte range (file objects or content streams). */
    private class Lexer(val b: ByteArray, var p: Int, val end: Int = b.size) {
        fun skipWs() {
            while (p < end) {
                val c = b[p].toInt() and 0xFF
                if (isWs(c)) p++
                else if (c == '%'.code) { while (p < end && b[p].toInt() != 10 && b[p].toInt() != 13) p++ }
                else return
            }
        }

        /** Next object; arrays and dictionaries nested; "n g R" references only when [refs]. Null at the end. */
        fun next(refs: Boolean, depth: Int = 0): Obj? {
            skipWs()
            if (p >= end) return null
            val c = b[p].toInt() and 0xFF
            when {
                c == '/'.code -> return Name(name())
                c == '('.code -> return Str(literal())
                c == '<'.code -> {
                    if (p + 1 < end && b[p + 1].toInt() == '<'.code) {
                        p += 2
                        val m = LinkedHashMap<String, Obj>()
                        while (true) {
                            skipWs()
                            if (p >= end) break
                            if (b[p].toInt() == '>'.code) { p += if (p + 1 < end && b[p + 1].toInt() == '>'.code) 2 else 1; break }
                            val k = next(refs, depth + 1) ?: break
                            if (k !is Name) continue
                            val v = next(refs, depth + 1) ?: break
                            if (depth < 64) m[k.n] = v
                        }
                        return Dict(m)
                    }
                    return Str(hex())
                }
                c == '['.code -> {
                    p++
                    val l = ArrayList<Obj>()
                    while (true) {
                        skipWs()
                        if (p >= end) break
                        if (b[p].toInt() == ']'.code) { p++; break }
                        val o = next(refs, depth + 1) ?: break
                        if (l.size < 1_000_000) l += o
                    }
                    return Arr(l)
                }
                c == ']'.code || c == '>'.code || c == ')'.code || c == '{'.code || c == '}'.code -> { p++; return Op(c.toChar().toString()) }
                c == '+'.code || c == '-'.code || c == '.'.code || c in '0'.code..'9'.code -> {
                    val n = number()
                    if (refs && n.v >= 0 && n.v == n.v.toInt().toDouble()) {
                        val save = p
                        skipWs()
                        val g = if (p < end && (b[p].toInt() and 0xFF) in '0'.code..'9'.code) intToken() else -1
                        if (g >= 0) {
                            skipWs()
                            if (p < end && b[p].toInt() == 'R'.code && (p + 1 >= end || isWs(b[p + 1].toInt() and 0xFF) || isDelim(b[p + 1].toInt() and 0xFF))) {
                                p++
                                return Ref(n.i, g)
                            }
                        }
                        p = save
                    }
                    return n
                }
                else -> {
                    val s = p
                    while (p < end) { val x = b[p].toInt() and 0xFF; if (isWs(x) || isDelim(x)) break; p++ }
                    if (p == s) { p++; return Op("?") }
                    val w = b.decodeToString(s, p)
                    return when (w) { "true" -> Bool(true); "false" -> Bool(false); "null" -> Null; else -> Op(w) }
                }
            }
        }

        private fun intToken(): Int {
            var v = 0L
            val s = p
            while (p < end && (b[p].toInt() and 0xFF) in '0'.code..'9'.code && p - s < 10) { v = v * 10 + (b[p] - '0'.code.toByte()); p++ }
            return if (v > Int.MAX_VALUE) -1 else v.toInt()
        }

        /** Lenient number: "-.5", "12.", also broken ones like "105.-219" (read as 105). */
        private fun number(): Num {
            var neg = false
            if (b[p].toInt() == '-'.code || b[p].toInt() == '+'.code) { neg = b[p].toInt() == '-'.code; p++ }
            while (p < end && (b[p].toInt() == '-'.code || b[p].toInt() == '+'.code)) p++
            var v = 0.0
            var frac = 0.0
            var scale = 1.0
            var dot = false
            while (p < end) {
                val c = b[p].toInt()
                if (c in '0'.code..'9'.code) { if (dot) { scale /= 10; frac += (c - '0'.code) * scale } else v = v * 10 + (c - '0'.code); p++ }
                else if (c == '.'.code && !dot) { dot = true; p++ }
                else break
            }
            // Skip the rest of a malformed token.
            while (p < end) { val x = b[p].toInt() and 0xFF; if (isWs(x) || isDelim(x) || x == '['.code) break; p++ }
            val r = v + frac
            return Num(if (neg) -r else r)
        }

        private fun name(): String {
            p++
            val sb = StringBuilder()
            while (p < end) {
                val c = b[p].toInt() and 0xFF
                if (isWs(c) || isDelim(c)) break
                if (c == '#'.code && p + 2 < end) {
                    val h = hexVal(b[p + 1].toInt()) * 16 + hexVal(b[p + 2].toInt())
                    if (h >= 0) { sb.append(h.toChar()); p += 3; continue }
                }
                sb.append(c.toChar()); p++
            }
            return sb.toString()
        }

        private fun literal(): ByteArray {
            p++
            val out = ByteBuf8Plain()
            var depth = 1
            while (p < end) {
                val c = b[p].toInt() and 0xFF
                p++
                when (c) {
                    '('.code -> { depth++; out.add(c) }
                    ')'.code -> { depth--; if (depth == 0) return out.bytes(); out.add(c) }
                    '\\'.code -> {
                        if (p >= end) break
                        val e = b[p].toInt() and 0xFF
                        p++
                        when (e) {
                            'n'.code -> out.add(10); 'r'.code -> out.add(13); 't'.code -> out.add(9)
                            'b'.code -> out.add(8); 'f'.code -> out.add(12)
                            13 -> { if (p < end && b[p].toInt() == 10) p++ }
                            10 -> {}
                            in '0'.code..'7'.code -> {
                                var v = e - '0'.code
                                var k = 1
                                while (k < 3 && p < end && (b[p].toInt() and 0xFF) in '0'.code..'7'.code) { v = v * 8 + (b[p] - '0'.code.toByte()); p++; k++ }
                                out.add(v and 0xFF)
                            }
                            else -> out.add(e)
                        }
                    }
                    else -> out.add(c)
                }
            }
            return out.bytes()
        }

        private fun hex(): ByteArray {
            p++
            val out = ByteBuf8Plain()
            var hi = -1
            while (p < end) {
                val c = b[p].toInt() and 0xFF
                p++
                if (c == '>'.code) break
                val v = hexVal(c)
                if (v < 0) continue
                if (hi < 0) hi = v else { out.add(hi * 16 + v); hi = -1 }
            }
            if (hi >= 0) out.add(hi * 16)
            return out.bytes()
        }
    }

    private fun hexVal(c: Int) = when (c) {
        in '0'.code..'9'.code -> c - '0'.code
        in 'a'.code..'f'.code -> c - 'a'.code + 10
        in 'A'.code..'F'.code -> c - 'A'.code + 10
        else -> -1
    }

    private class ByteBuf8Plain(cap: Int = 64) {
        private var b = ByteArray(maxOf(16, cap))
        var size = 0; private set
        fun add(v: Int) { if (size == b.size) b = b.copyOf(b.size * 2); b[size++] = v.toByte() }
        fun add(src: ByteArray, off: Int, len: Int) {
            if (size + len > b.size) b = b.copyOf(maxOf(b.size * 2, size + len))
            src.copyInto(b, size, off, off + len); size += len
        }
        fun bytes(): ByteArray = b.copyOf(size)
        fun raw(): ByteArray = b
    }

    // ------------------------------------------------------------------ document
    private class Doc(val b: ByteArray) {
        /** Object number -> file offset just after "obj" (direct objects; later definitions win). */
        private val offsets = HashMap<Int, Int>()
        /** Object number -> (object stream number, index) for compressed objects. */
        private val compressed = HashMap<Int, Pair<Int, Int>>()
        private val cache = HashMap<Int, Obj>()
        private val objStreams = HashMap<Int, List<Pair<Int, Obj>>>()
        private val trailers = ArrayList<Dict>()
        var decodedTotal = 0L

        init {
            scan()
            if (b.size <= MAX_PDF) loadObjectStreams()
        }

        /** Finds every "n g obj" in the file. */
        private fun scan() {
            var i = 0
            val n = b.size
            while (i < n && offsets.size < MAX_OBJECTS) {
                val k = indexOf(OBJ, i)
                if (k < 0) break
                i = k + 3
                // "obj" must stand alone, preceded by "<num> <gen> ".
                if (k + 3 < n && !(isWs(b[k + 3].toInt() and 0xFF) || isDelim(b[k + 3].toInt() and 0xFF))) continue
                var p = k - 1
                if (p < 0 || !isWs(b[p].toInt() and 0xFF)) continue
                while (p >= 0 && isWs(b[p].toInt() and 0xFF)) p--
                val genEnd = p + 1
                while (p >= 0 && b[p].toInt() in '0'.code..'9'.code) p--
                if (p + 1 == genEnd) continue
                if (p < 0 || !isWs(b[p].toInt() and 0xFF)) continue
                while (p >= 0 && isWs(b[p].toInt() and 0xFF)) p--
                val numEnd = p + 1
                while (p >= 0 && b[p].toInt() in '0'.code..'9'.code) p--
                if (p + 1 == numEnd || numEnd - (p + 1) > 9) continue
                val num = b.decodeToString(p + 1, numEnd).toIntOrNull() ?: continue
                offsets[num] = k + 3
            }
            // Trailers (classic files) for /Root and /Info.
            var t = 0
            while (true) {
                val k = indexOf(TRAILER, t)
                if (k < 0) break
                t = k + 7
                val d = runCatching { Lexer(b, t).next(true) }.getOrNull()
                if (d is Dict) trailers += d
            }
        }

        private fun indexOf(what: ByteArray, from: Int): Int {
            val n = b.size - what.size
            var i = from
            val f = what[0]
            while (i <= n) {
                if (b[i] == f) {
                    var ok = true
                    for (j in 1 until what.size) if (b[i + j] != what[j]) { ok = false; break }
                    if (ok) return i
                }
                i++
            }
            return -1
        }

        private fun loadObjectStreams() {
            for ((num, _) in offsets.toList()) {
                val o = direct(num)
                if (o is Stream) {
                    val type = (o.dict["Type"] as? Name)?.n
                    if (type == "XRef") trailers += o.dict
                    if (type == "ObjStm") {
                        val list = parseObjStm(num, o) ?: continue
                        for ((idx, pair) in list.withIndex()) if (pair.first !in offsets) compressed[pair.first] = num to idx
                    }
                }
            }
        }

        private fun parseObjStm(num: Int, s: Stream): List<Pair<Int, Obj>>? = objStreams.getOrPut(num) {
            val data = decode(s) ?: return null
            val n = (resolve(s.dict["N"]) as? Num)?.i ?: return null
            val first = (resolve(s.dict["First"]) as? Num)?.i ?: return null
            if (first !in 0..data.size) return null
            val head = Lexer(data, 0, first)
            val pairs = ArrayList<Pair<Int, Int>>()
            for (k in 0 until minOf(n, 100_000)) {
                val a = head.next(false) as? Num ?: break
                val o = head.next(false) as? Num ?: break
                pairs += a.i to o.i
            }
            pairs.map { (objNum, off) ->
                val at = first + off
                objNum to (if (at in 0 until data.size) (runCatching { Lexer(data, at).next(true) }.getOrNull() ?: Null) else Null)
            }
        }

        /** The object [num] as stored directly in the file (with its stream), or null. */
        private fun direct(num: Int): Obj? {
            cache[num]?.let { return it }
            val off = offsets[num] ?: return null
            val lx = Lexer(b, off)
            val o = runCatching { lx.next(true) }.getOrNull() ?: return null
            var result: Obj = o
            if (o is Dict) {
                val save = lx.p
                lx.skipWs()
                if (lx.p + 6 <= b.size && b.decodeToString(lx.p, lx.p + 6) == "stream") {
                    var s = lx.p + 6
                    if (s < b.size && b[s].toInt() == 13) s++
                    if (s < b.size && b[s].toInt() == 10) s++
                    val len = (resolveLength(o["Length"], num))
                    var e = if (len != null && len >= 0 && s + len <= b.size) s + len else -1
                    // Check the declared length against "endstream"; fall back to searching for it.
                    if (e >= 0) {
                        var q = e
                        while (q < b.size && isWs(b[q].toInt() and 0xFF)) q++
                        if (!(q + 9 <= b.size && b.decodeToString(q, q + 9) == "endstream")) e = -1
                    }
                    if (e < 0) {
                        val k = indexOf(ENDSTREAM, s)
                        e = if (k < 0) b.size else k
                        while (e > s && (b[e - 1].toInt() == 10 || b[e - 1].toInt() == 13)) e--
                    }
                    result = Stream(o, b, s, e)
                } else lx.p = save
            }
            cache[num] = result
            return result
        }

        private fun resolveLength(o: Obj?, self: Int): Int? = when (o) {
            is Num -> o.i
            is Ref -> if (o.num == self) null else (direct(o.num) as? Num)?.i
            else -> null
        }

        fun obj(num: Int): Obj? {
            direct(num)?.let { return it }
            val (sNum, idx) = compressed[num] ?: return null
            val s = direct(sNum) as? Stream ?: return null
            return parseObjStm(sNum, s)?.getOrNull(idx)?.second
        }

        fun resolve(o: Obj?, depth: Int = 0): Obj? = if (o is Ref && depth < 16) resolve(obj(o.num), depth + 1) else o

        fun dict(o: Obj?): Dict? = when (val r = resolve(o)) { is Dict -> r; is Stream -> r.dict; else -> null }

        /** Decoded stream data, or null (image filters, unknown filters, too big). */
        fun decode(s: Stream): ByteArray? {
            if (s.end - s.start > MAX_STREAM) return null
            var data = s.data.copyOfRange(s.start, s.end)
            val filters = when (val f = resolve(s.dict["Filter"])) {
                is Name -> listOf(f.n)
                is Arr -> f.items.mapNotNull { (resolve(it) as? Name)?.n }
                else -> emptyList()
            }
            val parms = when (val p = resolve(s.dict["DecodeParms"])) {
                is Arr -> p.items.map { dict(it) }
                is Dict -> listOf(p)
                else -> emptyList()
            }
            for ((i, f) in filters.withIndex()) {
                val parm = parms.getOrNull(i)
                data = when (f) {
                    "FlateDecode", "Fl" -> PdfInflate.zlib(data, MAX_STREAM)
                    "LZWDecode", "LZW" -> lzw(data, (resolve(parm?.get("EarlyChange")) as? Num)?.i ?: 1)
                    "ASCIIHexDecode", "AHx" -> asciiHex(data)
                    "ASCII85Decode", "A85" -> ascii85(data)
                    else -> return null
                } ?: return null
                val pred = (resolve(parm?.get("Predictor")) as? Num)?.i ?: 1
                if (pred >= 10) data = pngPredictor(data, (resolve(parm?.get("Columns")) as? Num)?.i ?: 1,
                    (resolve(parm?.get("Colors")) as? Num)?.i ?: 1, (resolve(parm?.get("BitsPerComponent")) as? Num)?.i ?: 8) ?: return null
            }
            decodedTotal += data.size
            if (decodedTotal > MAX_DECODED_TOTAL) throw IllegalStateException("too much data")
            return data
        }

        private fun catalog(): Dict? {
            for (t in trailers.asReversed()) dict(t["Root"])?.let { if ((it["Type"] as? Name)?.n != "XRef") return it }
            for (num in offsets.keys.sorted()) {
                val d = dict(obj(num)) ?: continue
                if ((d["Type"] as? Name)?.n == "Catalog") return d
            }
            for (num in compressed.keys.sorted()) {
                val d = dict(obj(num)) ?: continue
                if ((d["Type"] as? Name)?.n == "Catalog") return d
            }
            return null
        }

        /** Page dictionaries in order, each with its (possibly inherited) resources. */
        private fun pageList(): List<Pair<Dict, Dict?>> {
            val out = ArrayList<Pair<Dict, Dict?>>()
            val seen = HashSet<Int>()
            fun walk(o: Obj?, inherited: Dict?, depth: Int) {
                if (depth > 64 || out.size >= MAX_PAGES) return
                if (o is Ref && !seen.add(o.num)) return
                val d = dict(o) ?: return
                val res = dict(d["Resources"]) ?: inherited
                val kids = resolve(d["Kids"]) as? Arr
                val type = (d["Type"] as? Name)?.n
                if (kids != null && type != "Page") for (k in kids.items) walk(k, res, depth + 1)
                else if (type == "Page" || d["Contents"] != null) out += d to res
            }
            walk(catalog()?.get("Pages"), null, 0)
            if (out.isNotEmpty()) return out
            // No usable page tree: every page object in number order.
            for (num in (offsets.keys + compressed.keys).sorted()) {
                if (out.size >= MAX_PAGES) break
                val d = dict(obj(num)) ?: continue
                if ((d["Type"] as? Name)?.n == "Page") out += d to dict(d["Resources"])
            }
            return out
        }

        fun pages(): List<ZimPdfPage> {
            if (b.size > MAX_PDF) return emptyList()
            val out = ArrayList<ZimPdfPage>()
            val fonts = HashMap<Any, Font>()
            for ((number, pr) in pageList().withIndex()) {
                val (page, res) = pr
                val streams = when (val c = resolve(page["Contents"])) {
                    is Stream -> listOf(c)
                    is Arr -> c.items.mapNotNull { resolve(it) as? Stream }
                    else -> emptyList()
                }
                // The streams of one page are one content stream split in parts.
                val parts = streams.mapNotNull { runCatching { decode(it) }.getOrNull() }
                if (parts.isEmpty()) continue
                val all = ByteBuf8Plain(parts.sumOf { it.size + 1 })
                for (p in parts) { all.add(p, 0, p.size); all.add(10) }
                val text = TextOut()
                runCatching { Interp(this, fonts, text).run(all.raw(), all.size, res, 0) }
                val t = text.finish()
                if (t.isNotEmpty() && looksLikeText(t)) out += ZimPdfPage(number + 1, t)
                if (decodedTotal > MAX_DECODED_TOTAL) break
            }
            return out
        }

        companion object {
            val OBJ = "obj".encodeToByteArray()
            val TRAILER = "trailer".encodeToByteArray()
            val ENDSTREAM = "endstream".encodeToByteArray()
        }
    }

    /** Mostly letters: pages of a font without a usable encoding come out as symbols and are dropped. */
    private fun looksLikeText(t: String): Boolean {
        var letters = 0
        var other = 0
        for (c in t) if (c.isLetter()) letters++ else if (!c.isWhitespace() && !c.isDigit()) other++
        return letters >= 3 && letters >= 2 * other
    }

    /** PDF text string: UTF-16BE with BOM, or PDFDocEncoding (Latin-1 is close enough). */
    private fun textString(b: ByteArray): String =
        if (b.size >= 2 && b[0] == 0xFE.toByte() && b[1] == 0xFF.toByte()) buildString {
            var i = 2
            while (i + 1 < b.size) { append((((b[i].toInt() and 0xFF) shl 8) or (b[i + 1].toInt() and 0xFF)).toChar()); i += 2 }
        } else buildString { for (x in b) append((x.toInt() and 0xFF).toChar()) }

    // ------------------------------------------------------------------ fonts
    private class Font(
        /** Code -> text from ToUnicode, keyed by (length shl 32) | code. */
        val cmap: Map<Long, String>?,
        val codeLengths: IntArray,
        /** One-byte encoding (simple fonts) or null (composite fonts). */
        val encoding: Array<String?>?,
        val widths: (Int) -> Double,
    ) {
        /** Calls [out] with each code's text (may be empty) and width in text space units (1/1000 em). */
        fun decode(s: ByteArray, out: (String, Double, Boolean) -> Unit) {
            var i = 0
            while (i < s.size) {
                var done = false
                if (cmap != null) {
                    for (len in codeLengths) {
                        if (i + len > s.size) continue
                        var code = 0L
                        for (k in 0 until len) code = (code shl 8) or (s[i + k].toLong() and 0xFF)
                        val t = cmap[(len.toLong() shl 32) or code]
                        if (t != null) { out(t, widths(code.toInt()), len == 1 && code == 32L); i += len; done = true; break }
                    }
                }
                if (done) continue
                if (encoding != null) {
                    val code = s[i].toInt() and 0xFF
                    out(encoding[code] ?: "", widths(code), code == 32)
                    i++
                } else {
                    val len = codeLengths.firstOrNull() ?: 2
                    var code = 0
                    for (k in 0 until len) code = (code shl 8) or (s.getOrElse(i + k) { 0 }.toInt() and 0xFF)
                    out("", widths(code), false)
                    i += len
                }
            }
        }
    }

    private fun loadFont(doc: Doc, d: Dict): Font {
        val subtype = (doc.resolve(d["Subtype"]) as? Name)?.n
        val composite = subtype == "Type0"
        var cmap: Map<Long, String>? = null
        var lengths = IntArray(0)
        val tu = doc.resolve(d["ToUnicode"]) as? Stream
        if (tu != null) runCatching { doc.decode(tu) }.getOrNull()?.let { data ->
            val (m, l) = parseCMap(data)
            if (m.isNotEmpty()) { cmap = m; lengths = l }
        }
        if (lengths.isEmpty()) lengths = if (composite) intArrayOf(2) else intArrayOf(1)
        val encoding = if (composite) null else simpleEncoding(doc, d)
        val widths: (Int) -> Double
        if (composite) {
            val desc = doc.dict((doc.resolve(d["DescendantFonts"]) as? Arr)?.items?.firstOrNull())
            val dw = (doc.resolve(desc?.get("DW")) as? Num)?.v ?: 1000.0
            val map = HashMap<Int, Double>()
            val w = doc.resolve(desc?.get("W")) as? Arr
            if (w != null) {
                var i = 0
                val items = w.items.map { doc.resolve(it) }
                while (i < items.size && map.size < 70_000) {
                    val first = (items[i] as? Num)?.i ?: break
                    val next = items.getOrNull(i + 1)
                    if (next is Arr) {
                        for ((k, v) in next.items.withIndex()) (doc.resolve(v) as? Num)?.let { map[first + k] = it.v }
                        i += 2
                    } else {
                        val last = (next as? Num)?.i ?: break
                        val v = (items.getOrNull(i + 2) as? Num)?.v ?: break
                        if (last - first in 0..70_000) for (c in first..last) map[c] = v
                        i += 3
                    }
                }
            }
            widths = { c -> map[c] ?: dw }
        } else {
            val first = (doc.resolve(d["FirstChar"]) as? Num)?.i ?: 0
            val ws = (doc.resolve(d["Widths"]) as? Arr)?.items?.map { (doc.resolve(it) as? Num)?.v ?: 0.0 }
            val missing = (doc.resolve(doc.dict(d["FontDescriptor"])?.get("MissingWidth")) as? Num)?.v
            val fallback = missing?.takeIf { it > 0 } ?: 500.0
            widths = if (ws == null) { _ -> fallback } else { c -> ws.getOrNull(c - first)?.takeIf { it > 0 } ?: fallback }
        }
        return Font(cmap, lengths, encoding, widths)
    }

    private fun simpleEncoding(doc: Doc, d: Dict): Array<String?> {
        val enc = doc.resolve(d["Encoding"])
        val baseName = when (enc) {
            is Name -> enc.n
            is Dict -> (doc.resolve(enc["BaseEncoding"]) as? Name)?.n
            else -> null
        }
        val table: Array<String?> = when (baseName) {
            "MacRomanEncoding" -> PdfEncodings.macRoman()
            "StandardEncoding" -> PdfEncodings.standard()
            else -> PdfEncodings.winAnsi()
        }
        val diffs = (enc as? Dict)?.let { doc.resolve(it["Differences"]) as? Arr }
        if (diffs != null) {
            var code = 0
            for (it in diffs.items) when (val o = doc.resolve(it)) {
                is Num -> code = o.i
                is Name -> { if (code in 0..255) table[code] = PdfEncodings.glyph(o.n); code++ }
                else -> {}
            }
        }
        return table
    }

    /** ToUnicode CMap: bfchar / bfrange entries and the code lengths of the codespace ranges. */
    private fun parseCMap(data: ByteArray): Pair<Map<Long, String>, IntArray> {
        val m = HashMap<Long, String>()
        val lengths = HashSet<Int>()
        val lx = Lexer(data, 0)
        var mode = ""
        val pending = ArrayList<Obj>()
        fun utf16(b: ByteArray): String = buildString {
            var i = 0
            while (i + 1 < b.size) { append((((b[i].toInt() and 0xFF) shl 8) or (b[i + 1].toInt() and 0xFF)).toChar()); i += 2 }
            if (b.size % 2 == 1) append((b.last().toInt() and 0xFF).toChar())
        }
        fun code(b: ByteArray): Long { var v = 0L; for (x in b) v = (v shl 8) or (x.toLong() and 0xFF); return v }
        var guard = 0
        while (guard++ < 2_000_000) {
            val o = lx.next(false) ?: break
            if (o is Op) {
                when (o.op) {
                    "begincodespacerange", "beginbfchar", "beginbfrange" -> { mode = o.op; pending.clear() }
                    "endcodespacerange", "endbfchar", "endbfrange" -> mode = ""
                }
                continue
            }
            if (mode.isEmpty()) continue
            pending += o
            when (mode) {
                "begincodespacerange" -> if (pending.size == 2) {
                    (pending[0] as? Str)?.b?.size?.takeIf { it in 1..4 }?.let { lengths += it }
                    pending.clear()
                }
                "beginbfchar" -> if (pending.size == 2) {
                    val src = pending[0] as? Str
                    val dst = pending[1]
                    if (src != null && src.b.size in 1..4) {
                        val t = when (dst) { is Str -> utf16(dst.b); is Name -> PdfEncodings.glyph(dst.n) ?: ""; else -> null }
                        if (t != null) m[(src.b.size.toLong() shl 32) or code(src.b)] = t
                    }
                    pending.clear()
                }
                "beginbfrange" -> if (pending.size == 3) {
                    val lo = pending[0] as? Str
                    val hi = pending[1] as? Str
                    val dst = pending[2]
                    if (lo != null && hi != null && lo.b.size in 1..4) {
                        val a = code(lo.b)
                        val z = code(hi.b)
                        val len = lo.b.size.toLong() shl 32
                        if (z >= a && z - a < 65536) {
                            when (dst) {
                                is Str -> {
                                    val base = utf16(dst.b)
                                    if (base.isNotEmpty()) for (c in a..z) {
                                        val last = base.last() + (c - a).toInt()
                                        m[len or c] = base.dropLast(1) + last
                                    }
                                }
                                is Arr -> for ((k, it) in dst.items.withIndex()) {
                                    if (a + k > z) break
                                    (it as? Str)?.let { s -> m[len or (a + k)] = utf16(s.b) }
                                }
                                else -> {}
                            }
                        }
                    }
                    pending.clear()
                }
            }
        }
        if (lengths.isEmpty()) m.keys.forEach { lengths += (it ushr 32).toInt() }
        return m to lengths.sorted().toIntArray()
    }

    // ------------------------------------------------------------------ content streams
    /** Collects shown text; decides where spaces, line breaks and paragraph breaks go. */
    private class TextOut {
        private val sb = StringBuilder()
        private var pendingSpace = false
        private var pendingLine = 0

        fun space() { pendingSpace = true }
        fun line(paragraph: Boolean) { pendingLine = maxOf(pendingLine, if (paragraph) 2 else 1) }

        fun text(t: String) {
            if (t.isEmpty()) return
            if (sb.isNotEmpty()) {
                if (pendingLine > 0) {
                    // Hyphenated word at the end of a line: join the halves.
                    if (pendingLine == 1 && sb.length >= 2 && sb[sb.length - 1] == '-' && sb[sb.length - 2].isLetter() && t[0].isLowerCase()) sb.setLength(sb.length - 1)
                    else sb.append(if (pendingLine == 2) "\n\n" else "\n")
                } else if (pendingSpace && !sb[sb.length - 1].isWhitespace() && !t[0].isWhitespace()) sb.append(' ')
            }
            pendingSpace = false
            pendingLine = 0
            for (c in t) sb.append(if (c == '\u0000' || c.isISOControl()) ' ' else c)
        }

        /** Lines joined into paragraphs (blank-line separated), whitespace collapsed. */
        fun finish(): String {
            val paras = sb.split("\n\n")
            return paras.mapNotNull { p ->
                p.split('\n').joinToString(" ") { it.trim() }.replace(WS, " ").trim().takeIf { it.isNotEmpty() }
            }.joinToString("\n\n")
        }

        companion object { val WS = Regex("\\s+") }
    }

    private class Interp(val doc: Doc, val fonts: HashMap<Any, Font>, val out: TextOut) {
        // Text state.
        private var font: Font? = null
        private var size = 0.0
        private var charSpace = 0.0
        private var wordSpace = 0.0
        private var hScale = 1.0
        private var leading = 0.0
        private var rise = 0.0
        // Text matrix and line matrix (a b c d e f).
        private val tm = DoubleArray(6)
        private val tlm = DoubleArray(6)
        // Where the last shown text ended (text space after the matrix), and its font height.
        private var endX = 0.0
        private var endY = 0.0
        private var lastHeight = 0.0
        private var started = false
        /** Tokens read on this page, nested forms included (bounds forms that draw themselves many times). */
        private var steps = 0

        private fun setIdentity(m: DoubleArray) { m[0] = 1.0; m[1] = 0.0; m[2] = 0.0; m[3] = 1.0; m[4] = 0.0; m[5] = 0.0 }

        fun run(data: ByteArray, len: Int, res: Dict?, depth: Int) {
            val lx = Lexer(data, 0, len)
            val ops = ArrayList<Obj>()
            while (steps++ < MAX_STEPS) {
                val o = lx.next(false) ?: break
                if (o !is Op) { if (ops.size < 64) ops += o; continue }
                when (o.op) {
                    "BT" -> { setIdentity(tm); setIdentity(tlm) }
                    "ET" -> {}
                    "Tf" -> {
                        size = (ops.getOrNull(1) as? Num)?.v ?: size
                        val name = (ops.getOrNull(0) as? Name)?.n
                        font = name?.let { fontOf(res, it) }
                    }
                    "Tc" -> charSpace = num(ops, 0) ?: charSpace
                    "Tw" -> wordSpace = num(ops, 0) ?: wordSpace
                    "Tz" -> hScale = (num(ops, 0) ?: 100.0) / 100.0
                    "TL" -> leading = num(ops, 0) ?: leading
                    "Ts" -> rise = num(ops, 0) ?: rise
                    "Td" -> moveLine(num(ops, 0) ?: 0.0, num(ops, 1) ?: 0.0)
                    "TD" -> { val ty = num(ops, 1) ?: 0.0; leading = -ty; moveLine(num(ops, 0) ?: 0.0, ty) }
                    "Tm" -> if (ops.size >= 6) {
                        for (k in 0 until 6) { tm[k] = (ops[k] as? Num)?.v ?: tm[k]; tlm[k] = tm[k] }
                    }
                    "T*" -> moveLine(0.0, -leading)
                    "Tj" -> (ops.getOrNull(0) as? Str)?.let { show(it.b) }
                    "'" -> { moveLine(0.0, -leading); (ops.getOrNull(0) as? Str)?.let { show(it.b) } }
                    "\"" -> {
                        wordSpace = num(ops, 0) ?: wordSpace; charSpace = num(ops, 1) ?: charSpace
                        moveLine(0.0, -leading); (ops.getOrNull(2) as? Str)?.let { show(it.b) }
                    }
                    "TJ" -> (ops.getOrNull(0) as? Arr)?.let { arr ->
                        for (it in arr.items) when (it) {
                            is Str -> show(it.b)
                            is Num -> {
                                val adv = -it.v / 1000.0 * size * hScale
                                advance(adv)
                                if (it.v < -200) out.space()
                            }
                            else -> {}
                        }
                    }
                    "Do" -> if (depth < MAX_FORM_DEPTH) (ops.getOrNull(0) as? Name)?.n?.let { form(res, it, depth) }
                    "BI" -> skipInlineImage(lx, data, len)
                }
                ops.clear()
            }
        }

        private fun num(ops: List<Obj>, i: Int) = (ops.getOrNull(i) as? Num)?.v

        private fun moveLine(tx: Double, ty: Double) {
            // tlm = translate(tx, ty) x tlm
            tlm[4] += tx * tlm[0] + ty * tlm[2]
            tlm[5] += tx * tlm[1] + ty * tlm[3]
            tlm.copyInto(tm)
        }

        private fun advance(tx: Double) {
            tm[4] += tx * tm[0]
            tm[5] += tx * tm[1]
        }

        private fun fontOf(res: Dict?, name: String): Font? {
            val ref = doc.dict(res?.get("Font"))?.get(name) ?: return null
            val key: Any = if (ref is Ref) ref.num else ref
            fonts[key]?.let { return it }
            val d = doc.dict(ref) ?: return null
            val f = runCatching { loadFont(doc, d) }.getOrNull() ?: return null
            if (fonts.size < 10_000) fonts[key] = f
            return f
        }

        private fun show(s: ByteArray) {
            val f = font ?: return
            // Position of this string compared with where the previous one ended.
            val height = abs(size) * hypot(tm[2], tm[3]).coerceAtLeast(1e-6)
            val x = tm[4]
            val y = tm[5]
            if (started) {
                val h = maxOf(height, lastHeight, 1e-6)
                val dy = y - endY
                val dx = x - endX
                if (abs(dy) > 0.5 * h) out.line(abs(dy) > 1.8 * h)
                else if (dx > 0.15 * h || dx < -1.5 * h) out.space()
            }
            f.decode(s) { t, w, isSpace ->
                out.text(t)
                var adv = (w / 1000.0 * size + charSpace + (if (isSpace) wordSpace else 0.0)) * hScale
                if (adv.isNaN()) adv = 0.0
                advance(adv)
            }
            endX = tm[4]
            endY = tm[5]
            lastHeight = height
            started = true
        }

        private fun form(res: Dict?, name: String, depth: Int) {
            val xo = doc.resolve(doc.dict(res?.get("XObject"))?.get(name)) as? Stream ?: return
            if ((doc.resolve(xo.dict["Subtype"]) as? Name)?.n != "Form") return
            val data = runCatching { doc.decode(xo) }.getOrNull() ?: return
            val formRes = doc.dict(xo.dict["Resources"]) ?: res
            val saveTm = tm.copyOf(); val saveTlm = tlm.copyOf(); val saveFont = font; val saveSize = size
            run(data, data.size, formRes, depth + 1)
            saveTm.copyInto(tm); saveTlm.copyInto(tlm); font = saveFont; size = saveSize
        }

        /** BI <dict> ID <binary> EI: jumps over the binary image data. */
        private fun skipInlineImage(lx: Lexer, data: ByteArray, len: Int) {
            var guard = 0
            while (guard++ < 10_000) { val o = lx.next(false) ?: return; if (o is Op && o.op == "ID") break }
            var p = lx.p + 1
            while (p + 2 < len) {
                if (data[p].toInt() == 'E'.code && data[p + 1].toInt() == 'I'.code && isWs(data[p - 1].toInt() and 0xFF) &&
                    (p + 2 >= len || isWs(data[p + 2].toInt() and 0xFF))
                ) { lx.p = p + 2; return }
                p++
            }
            lx.p = len
        }
    }

    // ------------------------------------------------------------------ filters
    private fun asciiHex(d: ByteArray): ByteArray {
        val out = ByteBuf8Plain(d.size / 2 + 1)
        var hi = -1
        for (x in d) {
            val c = x.toInt() and 0xFF
            if (c == '>'.code) break
            val v = hexVal(c)
            if (v < 0) continue
            if (hi < 0) hi = v else { out.add(hi * 16 + v); hi = -1 }
        }
        if (hi >= 0) out.add(hi * 16)
        return out.bytes()
    }

    private fun ascii85(d: ByteArray): ByteArray {
        val out = ByteBuf8Plain(d.size)
        var i = 0
        if (d.size >= 2 && d[0].toInt() == '<'.code && d[1].toInt() == '~'.code) i = 2
        val group = IntArray(5)
        var n = 0
        fun emit(count: Int) {
            var v = 0L
            for (k in 0 until 5) v = v * 85 + group[k]
            for (k in 0 until count) out.add(((v shr (24 - 8 * k)) and 0xFF).toInt())
        }
        while (i < d.size) {
            val c = d[i++].toInt() and 0xFF
            if (c == '~'.code) break
            if (isWs(c)) continue
            if (c == 'z'.code && n == 0) { repeat(4) { out.add(0) }; continue }
            if (c !in 33..117) continue
            group[n++] = c - 33
            if (n == 5) { emit(4); n = 0 }
        }
        if (n > 1) { for (k in n until 5) group[k] = 84; emit(n - 1) }
        return out.bytes()
    }

    private fun lzw(d: ByteArray, early: Int): ByteArray {
        val out = ByteBuf8Plain(d.size * 3)
        val prefix = IntArray(4096)
        val suffix = ByteArray(4096)
        val length = IntArray(4096)
        for (k in 0 until 256) { suffix[k] = k.toByte(); length[k] = 1; prefix[k] = -1 }
        var next = 258
        var bits = 9
        var prev = -1
        var buf = 0L
        var have = 0
        var i = 0
        val tmp = ByteArray(4096)
        fun write(code: Int): Byte {
            var c = code
            val n = length[c]
            var k = n - 1
            while (k >= 0 && c >= 0) { tmp[k--] = suffix[c]; c = prefix[c] }
            out.add(tmp, 0, n)
            return tmp[0]
        }
        while (true) {
            while (have < bits && i < d.size) { buf = (buf shl 8) or (d[i++].toLong() and 0xFF); have += 8 }
            if (have < bits) break
            val code = ((buf shr (have - bits)) and ((1L shl bits) - 1)).toInt()
            have -= bits
            if (code == 256) { next = 258; bits = 9; prev = -1; continue }
            if (code == 257) break
            if (prev < 0) { if (code > 255) break; write(code); prev = code; continue }
            if (code < next) {
                val first = write(code)
                if (next < 4096) { prefix[next] = prev; suffix[next] = first; length[next] = length[prev] + 1; next++ }
            } else if (code == next && next < 4096) {
                // The KwKwK case: previous string + its own first byte.
                var c = prev
                while (prefix[c] >= 0) c = prefix[c]
                prefix[next] = prev; suffix[next] = suffix[c]; length[next] = length[prev] + 1; next++
                write(code)
            } else break
            prev = code
            if (out.size > MAX_STREAM) break
            if (next + early >= (1 shl bits) && bits < 12) bits++
        }
        return out.bytes()
    }

    /** PNG row predictors (cross-reference and object streams sometimes use them). */
    private fun pngPredictor(d: ByteArray, columns: Int, colors: Int, bpc: Int): ByteArray? {
        val bpp = maxOf(1, (colors * bpc + 7) / 8)
        val row = (columns * colors * bpc + 7) / 8
        if (row <= 0 || row > 1 shl 20) return null
        val out = ByteBuf8Plain(d.size)
        var prev = ByteArray(row)
        var i = 0
        while (i < d.size) {
            val type = d[i++].toInt() and 0xFF
            val cur = ByteArray(row)
            val n = minOf(row, d.size - i)
            d.copyInto(cur, 0, i, i + n)
            i += row
            for (k in 0 until row) {
                val left = if (k >= bpp) cur[k - bpp].toInt() and 0xFF else 0
                val up = prev[k].toInt() and 0xFF
                val ul = if (k >= bpp) prev[k - bpp].toInt() and 0xFF else 0
                val x = cur[k].toInt() and 0xFF
                cur[k] = when (type) {
                    1 -> x + left
                    2 -> x + up
                    3 -> x + (left + up) / 2
                    4 -> {
                        val p = left + up - ul
                        val pa = abs(p - left); val pb = abs(p - up); val pc = abs(p - ul)
                        x + if (pa <= pb && pa <= pc) left else if (pb <= pc) up else ul
                    }
                    else -> x
                }.toByte()
            }
            out.add(cur, 0, n)
            prev = cur
        }
        return out.bytes()
    }
}

/** DEFLATE (RFC 1951) with an optional zlib header (RFC 1950). Truncated or damaged data: what was decoded so far. */
internal object PdfInflate {
    private val LBASE = intArrayOf(3, 4, 5, 6, 7, 8, 9, 10, 11, 13, 15, 17, 19, 23, 27, 31, 35, 43, 51, 59, 67, 83, 99, 115, 131, 163, 195, 227, 258)
    private val LEXT = intArrayOf(0, 0, 0, 0, 0, 0, 0, 0, 1, 1, 1, 1, 2, 2, 2, 2, 3, 3, 3, 3, 4, 4, 4, 4, 5, 5, 5, 5, 0)
    private val DBASE = intArrayOf(1, 2, 3, 4, 5, 7, 9, 13, 17, 25, 33, 49, 65, 97, 129, 193, 257, 385, 513, 769, 1025, 1537, 2049, 3073, 4097, 6145, 8193, 12289, 16385, 24577)
    private val DEXT = intArrayOf(0, 0, 0, 0, 1, 1, 2, 2, 3, 3, 4, 4, 5, 5, 6, 6, 7, 7, 8, 8, 9, 9, 10, 10, 11, 11, 12, 12, 13, 13)
    private val ORDER = intArrayOf(16, 17, 18, 0, 8, 7, 9, 6, 10, 5, 11, 4, 12, 3, 13, 2, 14, 1, 15)

    /** Canonical Huffman code: number of codes per length and the symbols in code order. */
    private class Huff(lengths: IntArray, n: Int) {
        val count = IntArray(16)
        val symbol = IntArray(n)
        init {
            for (k in 0 until n) count[lengths[k]]++
            count[0] = 0
            val offs = IntArray(16)
            for (k in 1 until 16) offs[k] = offs[k - 1] + count[k - 1]
            for (k in 0 until n) if (lengths[k] != 0) symbol[offs[lengths[k]]++] = k
        }
    }

    private val fixedLit: Huff by lazy {
        val l = IntArray(288)
        for (k in 0 until 144) l[k] = 8
        for (k in 144 until 256) l[k] = 9
        for (k in 256 until 280) l[k] = 7
        for (k in 280 until 288) l[k] = 8
        Huff(l, 288)
    }
    private val fixedDist: Huff by lazy { Huff(IntArray(30) { 5 }, 30) }

    fun zlib(d: ByteArray, max: Int): ByteArray {
        // zlib header: CM 8 and (CMF*256 + FLG) % 31 == 0; some PDFs store raw deflate data.
        val start = if (d.size >= 2 && (d[0].toInt() and 0x0F) == 8 && (((d[0].toInt() and 0xFF) shl 8) or (d[1].toInt() and 0xFF)) % 31 == 0) 2 else 0
        return Run(d, start, max).inflate()
    }

    private class Run(val d: ByteArray, var p: Int, val max: Int) {
        var out = ByteArray(maxOf(1024, minOf(max, d.size * 4)))
        var n = 0
        var buf = 0
        var cnt = 0

        fun need(k: Int): Int {
            var v = buf
            while (cnt < k) {
                if (p >= d.size) throw IndexOutOfBoundsException("end of data")
                v = v or ((d[p++].toInt() and 0xFF) shl cnt); cnt += 8
            }
            buf = v ushr k
            cnt -= k
            return v and ((1 shl k) - 1)
        }

        fun decode(h: Huff): Int {
            var code = 0; var first = 0; var index = 0
            for (len in 1 until 16) {
                code = code or need(1)
                val c = h.count[len]
                if (code - c < first) return h.symbol[index + (code - first)]
                index += c; first += c; first = first shl 1; code = code shl 1
            }
            throw IllegalStateException("bad code")
        }

        fun put(b: Int) {
            if (n == out.size) {
                if (out.size >= max) throw IllegalStateException("too big")
                out = out.copyOf(minOf(max, out.size * 2))
            }
            out[n++] = b.toByte()
        }

        fun inflate(): ByteArray {
            try {
                var last = 0
                while (last == 0) {
                    last = need(1)
                    when (need(2)) {
                        0 -> {
                            buf = 0; cnt = 0
                            if (p + 4 > d.size) break
                            val len = (d[p].toInt() and 0xFF) or ((d[p + 1].toInt() and 0xFF) shl 8)
                            p += 4
                            for (k in 0 until len) { if (p >= d.size) break; put(d[p++].toInt()) }
                        }
                        1 -> codes(fixedLit, fixedDist)
                        2 -> dynamic()
                        else -> break
                    }
                }
            } catch (e: Exception) {
                // Truncated or damaged: keep what was decoded.
            }
            return out.copyOf(n)
        }

        private fun dynamic() {
            val nlen = need(5) + 257
            val ndist = need(5) + 1
            val ncode = need(4) + 4
            if (nlen > 286 || ndist > 30) throw IllegalStateException("bad counts")
            val lengths = IntArray(19)
            for (k in 0 until ncode) lengths[ORDER[k]] = need(3)
            val lencode = Huff(lengths, 19)
            val all = IntArray(nlen + ndist)
            var k = 0
            while (k < nlen + ndist) {
                val sym = decode(lencode)
                if (sym < 16) { all[k++] = sym; continue }
                var len = 0
                val rep = when (sym) {
                    16 -> { if (k == 0) throw IllegalStateException("repeat"); len = all[k - 1]; 3 + need(2) }
                    17 -> 3 + need(3)
                    else -> 11 + need(7)
                }
                if (k + rep > nlen + ndist) throw IllegalStateException("too many lengths")
                repeat(rep) { all[k++] = len }
            }
            codes(Huff(all.copyOfRange(0, nlen), nlen), Huff(all.copyOfRange(nlen, nlen + ndist), ndist))
        }

        private fun codes(lit: Huff, dist: Huff) {
            while (true) {
                val sym = decode(lit)
                if (sym < 256) { put(sym); continue }
                if (sym == 256) return
                val s = sym - 257
                if (s >= 29) throw IllegalStateException("bad length")
                val len = LBASE[s] + need(LEXT[s])
                val ds = decode(dist)
                if (ds >= 30) throw IllegalStateException("bad distance")
                val dd = DBASE[ds] + need(DEXT[ds])
                if (dd > n) throw IllegalStateException("distance too far")
                for (k in 0 until len) put(out[n - dd].toInt())
            }
        }
    }
}

/** Single-byte encodings and glyph names (from the PDF specification's tables). */
internal object PdfEncodings {
    private val CP1252_80 = intArrayOf(
        0x20AC, 0, 0x201A, 0x0192, 0x201E, 0x2026, 0x2020, 0x2021, 0x02C6, 0x2030, 0x0160, 0x2039, 0x0152, 0, 0x017D, 0,
        0, 0x2018, 0x2019, 0x201C, 0x201D, 0x2022, 0x2013, 0x2014, 0x02DC, 0x2122, 0x0161, 0x203A, 0x0153, 0, 0x017E, 0x0178,
    )
    private const val MAC_HIGH =
        "ÄÅÇÉÑÖÜáàâäãåçéèêëíìîïñóòôöõúùûü†°¢£§•¶ß®©™´¨≠ÆØ∞±≤≥¥µ∂∑∏π∫ªºΩæø¿¡¬√ƒ≈∆«»… ÀÃÕŒœ–—“”‘’÷◊ÿŸ⁄€‹›ﬁﬂ‡·‚„‰ÂÊÁËÈÍÎÏÌÓÔÒÚÛÙıˆ˜¯˘˙˚¸˝˛ˇ"

    fun winAnsi(): Array<String?> = Array(256) { c ->
        when {
            c < 32 -> null
            c < 127 -> c.toChar().toString()
            c in 0x80..0x9F -> CP1252_80[c - 0x80].takeIf { it != 0 }?.toChar()?.toString()
            c >= 0xA0 -> c.toChar().toString()
            else -> null
        }
    }

    fun macRoman(): Array<String?> = Array(256) { c ->
        when {
            c < 32 -> null
            c < 127 -> c.toChar().toString()
            c >= 0x80 -> MAC_HIGH.getOrNull(c - 0x80)?.toString()
            else -> null
        }
    }

    fun standard(): Array<String?> = winAnsi().also {
        it[0x27] = "’"; it[0x60] = "‘"; it[0xAE] = "ﬁ"; it[0xAF] = "ﬂ"
    }

    private val LATIN1_A0 = listOf(
        "space", "exclamdown", "cent", "sterling", "currency", "yen", "brokenbar", "section", "dieresis", "copyright",
        "ordfeminine", "guillemotleft", "logicalnot", "hyphen", "registered", "macron", "degree", "plusminus", "twosuperior",
        "threesuperior", "acute", "mu", "paragraph", "periodcentered", "cedilla", "onesuperior", "ordmasculine",
        "guillemotright", "onequarter", "onehalf", "threequarters", "questiondown",
        "Agrave", "Aacute", "Acircumflex", "Atilde", "Adieresis", "Aring", "AE", "Ccedilla", "Egrave", "Eacute",
        "Ecircumflex", "Edieresis", "Igrave", "Iacute", "Icircumflex", "Idieresis", "Eth", "Ntilde", "Ograve", "Oacute",
        "Ocircumflex", "Otilde", "Odieresis", "multiply", "Oslash", "Ugrave", "Uacute", "Ucircumflex", "Udieresis", "Yacute",
        "Thorn", "germandbls", "agrave", "aacute", "acircumflex", "atilde", "adieresis", "aring", "ae", "ccedilla", "egrave",
        "eacute", "ecircumflex", "edieresis", "igrave", "iacute", "icircumflex", "idieresis", "eth", "ntilde", "ograve",
        "oacute", "ocircumflex", "otilde", "odieresis", "divide", "oslash", "ugrave", "uacute", "ucircumflex", "udieresis",
        "yacute", "thorn", "ydieresis",
    )
    private val ASCII_NAMES = listOf(
        "space", "exclam", "quotedbl", "numbersign", "dollar", "percent", "ampersand", "quotesingle", "parenleft",
        "parenright", "asterisk", "plus", "comma", "hyphen", "period", "slash", "zero", "one", "two", "three", "four",
        "five", "six", "seven", "eight", "nine", "colon", "semicolon", "less", "equal", "greater", "question", "at",
    )
    private val names: Map<String, String> by lazy {
        val m = HashMap<String, String>()
        for ((k, n) in ASCII_NAMES.withIndex()) m[n] = (0x20 + k).toChar().toString()
        for ((k, n) in LATIN1_A0.withIndex()) if (n !in m) m[n] = (0xA0 + k).toChar().toString()
        m["space"] = " "; m["hyphen"] = "-"; m["nbspace"] = " "; m["sfthyphen"] = ""
        val extra = mapOf(
            "bracketleft" to "[", "backslash" to "\\", "bracketright" to "]", "asciicircum" to "^", "underscore" to "_",
            "grave" to "`", "quoteleft" to "‘", "quoteright" to "’", "braceleft" to "{", "bar" to "|", "braceright" to "}",
            "asciitilde" to "~", "endash" to "–", "emdash" to "—", "quotedblleft" to "“", "quotedblright" to "”",
            "quotedblbase" to "„", "quotesinglbase" to "‚", "bullet" to "•", "ellipsis" to "…", "fi" to "fi", "fl" to "fl",
            "ff" to "ff", "ffi" to "ffi", "ffl" to "ffl", "dagger" to "†", "daggerdbl" to "‡", "trademark" to "™",
            "minus" to "−", "perthousand" to "‰", "guilsinglleft" to "‹", "guilsinglright" to "›", "OE" to "Œ", "oe" to "œ",
            "Scaron" to "Š", "scaron" to "š", "Zcaron" to "Ž", "zcaron" to "ž", "Ydieresis" to "Ÿ", "dotlessi" to "ı",
            "florin" to "ƒ", "Euro" to "€", "fraction" to "⁄", "circumflex" to "ˆ", "tilde" to "˜", "middot" to "·",
            "Lslash" to "Ł", "lslash" to "ł", "quotedbl" to "\"", "mu" to "µ", "Omega" to "Ω", "pi" to "π",
            "approxequal" to "≈", "notequal" to "≠", "lessequal" to "≤", "greaterequal" to "≥", "infinity" to "∞",
        )
        m.putAll(extra)
        m
    }

    /** Text of a glyph name: "a", "eacute", "uni00E9", "u1F600", "f_i", "a.sc"; null if unknown. */
    fun glyph(name: String): String? {
        val base = name.substringBefore('.')
        if (base.isEmpty()) return null
        if ('_' in base) {
            val parts = base.split('_').map { glyph(it) ?: return null }
            return parts.joinToString("")
        }
        if (base.length == 1) return base
        names[base]?.let { return it }
        if (base.startsWith("uni") && base.length >= 7 && (base.length - 3) % 4 == 0) {
            val sb = StringBuilder()
            for (k in 3 until base.length step 4) sb.append((base.substring(k, k + 4).toIntOrNull(16) ?: return null).toChar())
            return sb.toString()
        }
        if (base.startsWith("u") && base.length in 5..7) {
            val cp = base.substring(1).toIntOrNull(16) ?: return null
            if (cp in 0..0xFFFF && cp !in 0xD800..0xDFFF) return cp.toChar().toString()
            if (cp in 0x10000..0x10FFFF) { val v = cp - 0x10000; return charArrayOf((0xD800 + (v shr 10)).toChar(), (0xDC00 + (v and 0x3FF)).toChar()).concatToString() }
        }
        return null
    }
}
