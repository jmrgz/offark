package org.offark.app.zim

import org.offark.app.maps.search.SearchText

/*
 * Title search in a ZIM file ("En tus bibliotecas"): prefix, case- and accent-insensitive.
 *
 * The title index of the file (X/listing/titleOrdered/v1, see ZimFile.kt) is sorted by the raw UTF-8
 * bytes of the titles, so a binary search only finds the exact spelling. Two levels:
 *  1. Right away: binary search for a few spellings of the query ("agua", "Agua", "AGUA"…). Finds
 *     Wikipedia titles, which start with a capital, but not "camion" -> "Camión".
 *  2. A small normalized cache ([ZimTitleCache], built once in the background and kept in the app's
 *     cache folder): every title folded ("Camión" -> "camion") and sorted. Only for files with up to
 *     [ZimTitleCache.MAX_TITLES] titles (the medical encyclopedias, guides…); the big Wikipedias keep
 *     level 1 until full-text search (phase C) arrives.
 * Nautilus collections (zimgit-*: a few PDF books and a JavaScript page) list only "home" in their title
 * index: their documents are searched by the titles of "database.js" (or the file name), by the start of
 * the title and also by the start of any word in it ("knots" -> "Encyclopedia of Knots"), after the
 * title-start matches; and then by the words of their description (some collections title them "Part 3").
 */

object ZimText {
    /** "Ácido_acetil-salicílico" -> "acido acetil salicilico": folded, words separated by one space. */
    fun normalize(s: String): String {
        val f = SearchText.fold(s)
        val sb = StringBuilder(f.length)
        var gap = false
        for (c in f) {
            if (c.isLetterOrDigit()) {
                if (gap && sb.isNotEmpty()) sb.append(' ')
                gap = false
                sb.append(c)
            } else gap = true
        }
        return sb.toString()
    }

    /** Spellings tried on the raw (case-sensitive) index. */
    fun variants(query: String): List<String> {
        val t = query.trim().replace('_', ' ').replace(Regex("\\s+"), " ")
        if (t.isEmpty()) return emptyList()
        fun cap(s: String) = s.take(1).uppercase() + s.drop(1)
        val lower = t.lowercase()
        return listOf(
            t, cap(t), cap(lower), lower, t.uppercase(),
            lower.split(' ').joinToString(" ") { cap(it) },
        ).distinct()
    }
}

class ZimTitleHit(
    /** Entry whose title matched (maybe a redirect). */
    val entry: Int,
    val title: String,
    /** The article it opens (redirects followed). */
    val target: ZimEntry,
    /** Normalized title equals the normalized query. */
    val exact: Boolean,
    /** Only a later word of the title starts with the query (documents of a collection). */
    val inside: Boolean = false,
    /** Only a word of the document's description starts with the query (titles like "Part 3"). */
    val inDescription: Boolean = false,
)

class ZimTitleSearch(private val zim: ZimFile) {
    val index: ZimTitleIndex? = runCatching { zim.titleIndex() }.getOrNull()
    /** Set once the normalized cache is loaded or built. */
    @kotlin.concurrent.Volatile var cache: ZimTitleCache? = null

    val titleCount: Int get() = index?.count ?: 0

    private class DocTitle(val key: String, val title: String, val entry: Int, val descKey: String = "", val description: String = "")

    /** Documents of a nautilus collection (read once, on the first search); empty for other files. */
    private val docs: List<DocTitle> by lazy { loadDocs() }

    private fun loadDocs(): List<DocTitle> = runCatching {
        val listed = ZimDocTitles.docs(zim)
        if (listed.isEmpty()) return@runCatching emptyList()
        val ns = zim.articleNamespace
        val gutenberg = ZimGutenberg.isGutenberg(zim)
        val out = ArrayList<DocTitle>()
        val seen = HashSet<Int>()
        for (d in listed) {
            val e = zim.find(ns, d.path) ?: continue
            // No description (Project Gutenberg): the author, so "galdós" finds Galdós's books.
            val dsc = d.description.takeIf { it.isNotBlank() && it != d.title } ?: if (gutenberg) d.author else ""
            if (seen.add(e.index)) out += DocTitle(ZimText.normalize(d.title), d.title, e.index, ZimText.normalize(dsc), dsc)
        }
        // PDFs the database leaves out: by their file name (small collections only: every entry is read).
        if (zim.header.entryCount <= MAX_SCAN_ENTRIES && !gutenberg) {
            for (i in 0 until zim.header.entryCount) {
                val e = runCatching { zim.entry(i) }.getOrNull() ?: continue
                if (e.kind != ZimEntryKind.CONTENT || e.namespace != ns || i in seen || !ZimPdfText.isPdf(zim.mimeType(e))) continue
                val t = ZimDocText.fileTitle(e.path)
                if (t.isBlank()) continue
                seen += i
                out += DocTitle(ZimText.normalize(t), t, i)
            }
        }
        out
    }.getOrElse { emptyList() }

    fun search(query: String, limit: Int = 10): List<ZimTitleHit> {
        val q = ZimText.normalize(query)
        if (q.isEmpty() || limit <= 0) return emptyList()
        val byTarget = LinkedHashMap<Int, ZimTitleHit>()
        // Documents of a collection first, so that their title wins over the entry's own (a file path).
        for (d in docs) {
            val start = d.key.startsWith(q)
            val inTitle = start || " $q" in " ${d.key}"
            if (!inTitle && (d.descKey.isEmpty() || " $q" !in " ${d.descKey}")) continue
            val e = runCatching { zim.entry(d.entry) }.getOrNull() ?: continue
            val hit = if (inTitle) ZimTitleHit(d.entry, d.title, e, d.key == q, inside = !start)
            // Found by its description: shown with it ("Part 3 · Tomatoes and Tomato Products").
            else ZimTitleHit(d.entry, d.title + " · " + d.description.take(90), e, false, inside = true, inDescription = true)
            val prev = byTarget[e.index]
            if (prev == null || rank(hit) < rank(prev)) byTarget[e.index] = hit
        }
        val idx = index ?: return sorted(byTarget.values, limit)
        val candidates = LinkedHashSet<Int>()
        val c = cache
        if (c != null) candidates += c.prefix(q, limit * 4)
        else for (v in ZimText.variants(query)) {
            if (candidates.size >= limit * 4) break
            scanPrefix(idx, v, q, limit * 4 - candidates.size, candidates)
        }
        // Words inside the title ("bomba de agua" for "agua"), when the titles that start with it are few.
        if (c != null && candidates.size < limit) candidates += c.inside(q, limit * 4)
        for (i in candidates) {
            val e = runCatching { zim.entry(i) }.getOrNull() ?: continue
            val target = runCatching { zim.resolve(e) }.getOrNull() ?: continue
            if (ZimGutenberg.isCover(target.path)) continue // the book itself is already in [docs]
            val nt = ZimText.normalize(e.title)
            val start = nt.startsWith(q)
            if (!start && " $q" !in nt) continue
            val hit = ZimTitleHit(i, e.title, target, nt == q, inside = !start)
            val prev = byTarget[target.index]
            if (prev == null || rank(hit) < rank(prev)) byTarget[target.index] = hit
        }
        return sorted(byTarget.values, limit)
    }

    private fun sorted(hits: Collection<ZimTitleHit>, limit: Int) =
        hits.sortedWith(compareBy<ZimTitleHit>({ rank(it) }, { it.title.length }, { it.title })).take(limit)

    /** 0: exact and the article's own title; 1: exact via a redirect; 2: own title; 3: redirect; 4: a later word; 5: description. */
    private fun rank(h: ZimTitleHit): Int =
        if (h.inDescription) 5 else if (h.inside) 4 else (if (h.exact) 0 else 2) + (if (h.entry == h.target.index) 0 else 1)

    companion object {
        /** Collections up to this many entries are scanned for PDFs missing from their database. */
        const val MAX_SCAN_ENTRIES = 20_000
    }

    private fun titleBytes(entry: Int): ByteArray =
        runCatching { zim.entry(entry).title.encodeToByteArray() }.getOrDefault(ByteArray(0))

    /** Binary search for the first title >= [variant], then entries while they start with it. */
    private fun scanPrefix(idx: ZimTitleIndex, variant: String, q: String, max: Int, out: MutableSet<Int>) {
        val key = variant.encodeToByteArray()
        var lo = 0
        var hi = idx.count
        while (lo < hi) {
            val mid = (lo + hi) ushr 1
            if (compareBytes(titleBytes(idx[mid]), key) < 0) lo = mid + 1 else hi = mid
        }
        var added = 0
        var i = lo
        while (i < idx.count && added < max && i < lo + max * 4) {
            val e = idx[i]
            val t = titleBytes(e)
            if (!t.startsWith(key)) break
            if (ZimText.normalize(t.decodeToString()).startsWith(q) && out.add(e)) added++
            i++
        }
    }
}

private fun ByteArray.startsWith(p: ByteArray): Boolean {
    if (size < p.size) return false
    for (i in p.indices) if (this[i] != p[i]) return false
    return true
}

/** Folded titles sorted bytewise, with their entry indices. Serializable to the app's cache folder. */
class ZimTitleCache private constructor(private val entries: IntArray, private val offs: IntArray, private val keys: ByteArray) {
    val count: Int get() = entries.size

    private fun cmp(i: Int, q: ByteArray): Int {
        val a = offs[i]
        val n = offs[i + 1] - a
        for (k in 0 until minOf(n, q.size)) {
            val x = keys[a + k].toInt() and 0xFF
            val y = q[k].toInt() and 0xFF
            if (x != y) return x - y
        }
        return n - q.size
    }

    private fun startsWith(i: Int, q: ByteArray): Boolean {
        val a = offs[i]
        if (offs[i + 1] - a < q.size) return false
        for (k in q.indices) if (keys[a + k] != q[k]) return false
        return true
    }

    /** Entry indices whose folded title starts with [normalizedQuery] (at most [max]). */
    fun prefix(normalizedQuery: String, max: Int): List<Int> {
        val q = normalizedQuery.take(MAX_KEY_CHARS).encodeToByteArray()
        var lo = 0
        var hi = count
        while (lo < hi) { val m = (lo + hi) ushr 1; if (cmp(m, q) < 0) lo = m + 1 else hi = m }
        val out = ArrayList<Int>()
        var i = lo
        while (i < count && out.size < max && startsWith(i, q)) { out += entries[i]; i++ }
        return out
    }

    /** Entry index of the [i]-th title in folded order (A–Z list of the library's home). */
    fun entryAt(i: Int): Int = entries[i]

    /** Position of the first folded title >= [normalized]. */
    fun lowerBound(normalized: String): Int {
        val q = normalized.encodeToByteArray()
        var lo = 0
        var hi = count
        while (lo < hi) { val m = (lo + hi) ushr 1; if (cmp(m, q) < 0) lo = m + 1 else hi = m }
        return lo
    }

    /** Entries with a word, not the first one, starting with [normalizedQuery] ("agua" → "bomba de agua"); at most [max]. */
    fun inside(normalizedQuery: String, max: Int): List<Int> {
        val q = " $normalizedQuery".encodeToByteArray()
        val out = ArrayList<Int>()
        if (q.size < 4) return out // one or two letters: far too many
        var i = 0
        while (i < count && out.size < max) {
            val end = offs[i + 1] - q.size
            var a = offs[i]
            scan@ while (a <= end) {
                if (keys[a] == q[0]) {
                    var k = 1
                    while (k < q.size && keys[a + k] == q[k]) k++
                    if (k == q.size) { out += entries[i]; break@scan }
                }
                a++
            }
            i++
        }
        return out
    }

    fun serialize(): ByteArray {
        val out = ByteArray(16 + 4 * entries.size + 4 * offs.size + keys.size)
        var p = 0
        fun int(v: Int) { for (k in 0 until 4) out[p++] = (v ushr (8 * k)).toByte() }
        MAGIC.encodeToByteArray().copyInto(out, 0); p = 4
        int(VERSION); int(entries.size); int(keys.size)
        entries.forEach { int(it) }
        offs.forEach { int(it) }
        keys.copyInto(out, p)
        return out
    }

    companion object {
        /** Larger title lists are not cached (memory and build time on cheap phones). */
        const val MAX_TITLES = 800_000
        const val MAX_KEY_CHARS = 60
        private const val MAGIC = "OZTC"
        private const val VERSION = 1

        /** Reads every title of [index] once; null when there are too many or [cancelled] says stop. */
        fun build(zim: ZimFile, index: ZimTitleIndex, cancelled: () -> Boolean = { false }): ZimTitleCache? {
            val n = index.count
            if (n > MAX_TITLES) return null
            val entryOf = IntArray(n)
            val start = IntArray(n + 1)
            var keys = ByteArray(maxOf(1024, n * 24))
            var used = 0
            var count = 0
            for (i in 0 until n) {
                if (i % 4096 == 0 && cancelled()) return null
                val e = runCatching { index[i] }.getOrNull() ?: continue
                val title = runCatching { zim.entry(e).title }.getOrNull() ?: continue
                val k = ZimText.normalize(title).take(MAX_KEY_CHARS).encodeToByteArray()
                if (used + k.size > keys.size) keys = keys.copyOf(maxOf(keys.size * 3 / 2, used + k.size))
                k.copyInto(keys, used)
                entryOf[count] = e
                start[count] = used
                used += k.size
                count++
                start[count] = used
            }
            // Sort positions by key (bottom-up merge sort over an IntArray: no boxing).
            val order = IntArray(count) { it }
            fun less(a: Int, b: Int): Boolean {
                val sa = start[a]; val na = start[a + 1] - sa
                val sb = start[b]; val nb = start[b + 1] - sb
                for (k in 0 until minOf(na, nb)) {
                    val x = keys[sa + k].toInt() and 0xFF
                    val y = keys[sb + k].toInt() and 0xFF
                    if (x != y) return x < y
                }
                return na < nb
            }
            var src = order
            var dst = IntArray(count)
            var width = 1
            while (width < count) {
                var lo = 0
                while (lo < count) {
                    val mid = minOf(lo + width, count)
                    val hi = minOf(lo + 2 * width, count)
                    var a = lo; var b = mid; var o = lo
                    while (a < mid && b < hi) dst[o++] = if (less(src[b], src[a])) src[b++] else src[a++]
                    while (a < mid) dst[o++] = src[a++]
                    while (b < hi) dst[o++] = src[b++]
                    lo = hi
                }
                val t = src; src = dst; dst = t
                width *= 2
            }
            if (cancelled()) return null
            val sortedEntries = IntArray(count)
            val sortedOffs = IntArray(count + 1)
            val sortedKeys = ByteArray(used)
            var p = 0
            for (i in 0 until count) {
                val j = src[i]
                sortedEntries[i] = entryOf[j]
                sortedOffs[i] = p
                val s = start[j]; val len = start[j + 1] - s
                keys.copyInto(sortedKeys, p, s, s + len)
                p += len
            }
            sortedOffs[count] = p
            return ZimTitleCache(sortedEntries, sortedOffs, sortedKeys)
        }

        /** Parses [serialize]'s output; null if it is damaged or from another version. */
        fun parse(b: ByteArray): ZimTitleCache? = runCatching {
            if (b.size < 16 || b.copyOfRange(0, 4).decodeToString() != MAGIC) return null
            var p = 4
            fun int(): Int { var v = 0; for (k in 0 until 4) v = v or ((b[p++].toInt() and 0xFF) shl (8 * k)); return v }
            if (int() != VERSION) return null
            val n = int()
            val k = int()
            if (n < 0 || k < 0 || 16L + 4L * n + 4L * (n + 1) + k != b.size.toLong()) return null
            val entries = IntArray(n) { int() }
            val offs = IntArray(n + 1) { int() }
            for (i in 0 until n) if (offs[i] < 0 || offs[i] > offs[i + 1]) return null
            if (offs[0] != 0 || offs[n] != k) return null
            ZimTitleCache(entries, offs, b.copyOfRange(p, p + k))
        }.getOrNull()
    }
}
