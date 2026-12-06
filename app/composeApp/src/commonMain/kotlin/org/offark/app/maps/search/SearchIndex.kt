package org.offark.app.maps.search

import kotlin.math.roundToInt

/*
 * On-disk index of the place search (docs/BACKLOG.md F4), one file per installed zone plus one for the
 * world map bundled in the app. Built on the phone the first time (SearchIndexBuilder), read in place
 * with small random reads (nothing big is loaded into memory). Map data only: my points are never
 * written here (they are searched in memory, decrypted, see MapSearch).
 *
 * Layout (all integers little-endian; "v" = unsigned LEB128 varint):
 *   segment*            records block, then tokens block, then token table (u32 offsets into tokens)
 *   footer              "OAS1", v kinds, kind strings, v segments, per segment 3×i64 + i32 count,
 *                       v localities, per locality i32 lat·1e6, i32 lon·1e6, string name, string meta
 *   trailer (16 bytes)  i64 footer offset, "OASX", i32 FORMAT
 * Record:  v length, u8 class, v kind, u8 rank, i32 lat·1e6, i32 lon·1e6, string name, string alt
 * Token:   string token (folded), v posting count, v posting bytes, v deltas of record offsets
 * A segment holds up to SEGMENT_RECORDS records of a run of tiles (Hilbert order, so roughly one area):
 * the builder never needs more memory than one segment, whatever the zone size. Strings = v length + UTF-8.
 */
object SearchIndex {
    const val FORMAT = 1
    const val PLACE = 0
    const val POI = 1
    const val ROAD = 2
    const val WATER = 3
    /** Separator of the alternative names ("es:Londres␟en:London"). */
    const val ALT_SEP = '\u001F'
    const val SEGMENT_RECORDS = 120_000
    /** Place kinds (kind_detail) given as the town of a street or a shop. */
    val TOWNS = setOf("city", "town", "village")
    /**
     * Pois left out of the index: bus/tram stops and metro entrances repeat the name of the street or
     * station next to them (thousands per city), and `administrative` points repeat place names.
     */
    val SKIP_POIS = setOf("bus_stop", "stop", "platform", "subway_entrance", "tram_stop", "stop_position", "administrative")
}

/** Sequential output of the index (Android: a buffered file; tests: memory). */
interface ByteSink {
    fun write(b: ByteArray, off: Int = 0, len: Int = b.size)
}

/** Random-access input of the index. */
interface IndexIn {
    val size: Long
    /** Up to [len] bytes from [offset] (fewer only at the end of the file). */
    fun read(offset: Long, len: Int): ByteArray
    fun close() {}
}

class MemoryIndex(val bytes: ByteArray) : IndexIn {
    override val size: Long get() = bytes.size.toLong()
    override fun read(offset: Long, len: Int): ByteArray = bytes.copyOfRange(offset.toInt(), minOf(bytes.size, offset.toInt() + len))
}

internal class Bytes(cap: Int = 1024) {
    var a = ByteArray(cap); var size = 0
    private fun room(n: Int) { if (size + n > a.size) a = a.copyOf(maxOf(a.size * 2, size + n)) }
    fun byte(v: Int) { room(1); a[size++] = v.toByte() }
    fun varint(v0: Long) { var v = v0; while (v and 0x7fL.inv() != 0L) { byte(((v and 0x7f) or 0x80).toInt()); v = v ushr 7 }; byte(v.toInt()) }
    fun int(v: Int) { room(4); for (k in 0 until 4) a[size++] = (v ushr (8 * k)).toByte() }
    fun long(v: Long) { room(8); for (k in 0 until 8) a[size++] = (v ushr (8 * k)).toByte() }
    fun bytes(b: ByteArray) { room(b.size); b.copyInto(a, size); size += b.size }
    fun string(s: String) { val b = s.encodeToByteArray(); varint(b.size.toLong()); bytes(b) }
    fun clear() { size = 0 }
}

internal class Reader(val b: ByteArray, var i: Int = 0) {
    fun more() = i < b.size
    fun byte(): Int = b[i++].toInt() and 0xff
    fun varint(): Long {
        var r = 0L; var s = 0
        while (true) { val c = byte(); r = r or ((c and 0x7f).toLong() shl s); s += 7; if (c < 0x80) return r; if (s > 63) error("varint") }
    }
    fun int(): Int { var r = 0; for (k in 0 until 4) r = r or (byte() shl (8 * k)); return r }
    fun long(): Long { var r = 0L; for (k in 0 until 8) r = r or (byte().toLong() shl (8 * k)); return r }
    fun string(): String { val l = varint().toInt(); val s = b.decodeToString(i, i + l); i += l; return s }
}

/** A record of the index. [alt]: "es:…␟en:…" (may be empty). */
data class IndexRecord(val cls: Int, val kind: String, val rank: Int, val name: String, val alt: String, val lat: Double, val lon: Double) {
    /** Name in [lang] if the map has it ("Londres" for "London" in Spanish), else the local name. */
    fun displayName(lang: String): String =
        alt.split(SearchIndex.ALT_SEP).firstOrNull { it.startsWith("$lang:") }?.substringAfter(':')?.takeIf { it.isNotBlank() } ?: name
    fun altNames(): List<String> = if (alt.isEmpty()) emptyList() else alt.split(SearchIndex.ALT_SEP).map { it.substringAfter(':') }
}

// ---------------------------------------------------------------------------
// Writer
// ---------------------------------------------------------------------------
class SearchIndexWriter(private val out: ByteSink, private val segmentRecords: Int = SearchIndex.SEGMENT_RECORDS) {
    private class Seg(val records: Long, val tokens: Long, val table: Long, val count: Int)

    private var pos = 0L
    private val segs = ArrayList<Seg>()
    private val kinds = LinkedHashMap<String, Int>()
    private val localities = Bytes()
    private var localityCount = 0
    private val recs = Bytes(1 shl 16)
    private var recCount = 0
    private val postings = HashMap<String, IntArrayList>()
    private val seen = HashSet<String>()
    private val rec = Bytes(128)

    var records = 0L; private set
    var tokens = 0L; private set
    val bytesWritten: Long get() = pos

    private fun emit(b: ByteArray, off: Int = 0, len: Int = b.size) { out.write(b, off, len); pos += len }

    /** Adds a name unless the same one (class, kind, name, area) is already in this segment. */
    internal fun add(n: SearchMvt.Named) {
        val key = SearchText.key(n.name)
        if (key.isEmpty()) return
        // Same name in the same area = the same thing (a street crossing several tiles, a place in a tile buffer).
        val cellZ = when (n.cls) { SearchIndex.PLACE -> 12; SearchIndex.POI -> 19; SearchIndex.ROAD -> 14; else -> 13 }
        val cx = org.offark.app.maps.poi.TileMath.lonToX(n.lon, cellZ); val cy = org.offark.app.maps.poi.TileMath.latToY(n.lat, cellZ)
        if (!seen.add("${n.cls}|${if (n.cls == SearchIndex.ROAD) "" else n.kind}|$key|$cx|$cy")) return
        val kindIdx = kinds.getOrPut(n.kind) { kinds.size }
        rec.clear()
        rec.byte(n.cls); rec.varint(kindIdx.toLong()); rec.byte(n.rank)
        rec.int((n.lat * 1e6).roundToInt()); rec.int((n.lon * 1e6).roundToInt())
        rec.string(n.name); rec.string(n.alt)
        val offset = recs.size
        recs.varint(rec.size.toLong()); recs.bytes(rec.a.copyOf(rec.size))
        val words = LinkedHashSet<String>()
        words += SearchText.indexTokens(n.name)
        if (n.alt.isNotEmpty()) for (a in n.alt.split(SearchIndex.ALT_SEP)) words += SearchText.indexTokens(a.substringAfter(':'))
        for (w in words) postings.getOrPut(w) { IntArrayList(2) }.add(offset)
        if (n.cls == SearchIndex.PLACE && n.kind in SearchIndex.TOWNS) {
            localities.int((n.lat * 1e6).roundToInt()); localities.int((n.lon * 1e6).roundToInt()); localities.string(n.name); localityCount++
        }
        recCount++; records++
        if (recCount >= segmentRecords) flushSegment()
    }

    private fun flushSegment() {
        if (recCount == 0) return
        val recordsAt = pos
        emit(recs.a, 0, recs.size)
        val tokensAt = pos
        val sorted = postings.keys.sorted()
        val table = Bytes(sorted.size * 4)
        val buf = Bytes(1 shl 16)
        var rel = 0L
        for (t in sorted) {
            val list = postings.getValue(t)
            buf.clear()
            buf.string(t)
            val deltas = Bytes(list.size * 2 + 4)
            var last = 0
            for (k in 0 until list.size) { deltas.varint((list.a[k] - last).toLong()); last = list.a[k] }
            buf.varint(list.size.toLong()); buf.varint(deltas.size.toLong()); buf.bytes(deltas.a.copyOf(deltas.size))
            table.int(rel.toInt())
            emit(buf.a, 0, buf.size)
            rel += buf.size
        }
        val tableAt = pos
        emit(table.a, 0, table.size)
        segs += Seg(recordsAt, tokensAt, tableAt, sorted.size)
        tokens += sorted.size
        recs.clear(); recCount = 0; postings.clear(); seen.clear()
    }

    /** Writes the last segment, the footer and the trailer. [meta] says what the index was built from. */
    fun finish(meta: String) {
        flushSegment()
        val footerAt = pos
        val f = Bytes()
        f.bytes("OAS1".encodeToByteArray())
        f.varint(kinds.size.toLong()); for (k in kinds.keys) f.string(k)
        f.varint(segs.size.toLong())
        for (s in segs) { f.long(s.records); f.long(s.tokens); f.long(s.table); f.int(s.count) }
        f.varint(localityCount.toLong()); f.bytes(localities.a.copyOf(localities.size))
        f.string(meta)
        f.long(footerAt); f.bytes("OASX".encodeToByteArray()); f.int(SearchIndex.FORMAT)
        emit(f.a, 0, f.size)
    }
}

// ---------------------------------------------------------------------------
// Reader
// ---------------------------------------------------------------------------
class SearchIndexReader(private val src: IndexIn) {
    private class Seg(val records: Long, val tokens: Long, val table: Long, val count: Int)

    private val kinds: List<String>
    private val segs: List<Seg>
    val meta: String
    /** Towns and cities of the zone (for "Calle Mayor · Alcalá de Henares"). */
    private val locLat: IntArray
    private val locLon: IntArray
    private val locName: Array<String>

    init {
        require(src.size >= 16) { "not a search index" }
        val t = Reader(src.read(src.size - 16, 16))
        val footerAt = t.long()
        require(t.b.decodeToString(8, 12) == "OASX") { "not a search index" }
        t.i = 12
        require(t.int() == SearchIndex.FORMAT) { "old search index" }
        val f = Reader(src.read(footerAt, (src.size - 16 - footerAt).toInt()))
        require(f.b.decodeToString(0, 4) == "OAS1"); f.i = 4
        kinds = List(f.varint().toInt()) { f.string() }
        segs = List(f.varint().toInt()) { Seg(f.long(), f.long(), f.long(), f.int()) }
        val n = f.varint().toInt()
        locLat = IntArray(n); locLon = IntArray(n)
        locName = Array(n) { i -> locLat[i] = f.int(); locLon[i] = f.int(); f.string() }
        meta = f.string()
    }

    fun close() = src.close()

    private class Tok(val text: String, val count: Int, val postingAt: Long, val postingLen: Int)

    private fun token(s: Seg, i: Int): Tok {
        val rel = Reader(src.read(s.table + 4L * i, 4)).int().toLong() and 0xffffffffL
        val at = s.tokens + rel
        var b = src.read(at, 64)
        var r = Reader(b)
        val len = r.varint().toInt()
        if (r.i + len + 20 > b.size && b.size == 64) { b = src.read(at, r.i + len + 20); r = Reader(b) ; r.varint() }
        val text = b.decodeToString(r.i, r.i + len); r.i += len
        val count = r.varint().toInt(); val plen = r.varint().toInt()
        return Tok(text, count, at + r.i, plen)
    }

    /** First token index >= [t] in [s]. */
    private fun lowerBound(s: Seg, t: String): Int {
        var lo = 0; var hi = s.count
        while (lo < hi) { val mid = (lo + hi) ushr 1; if (token(s, mid).text < t) lo = mid + 1 else hi = mid }
        return lo
    }

    /** Tokens of [s] equal to [t], or starting with it when [prefix]; at most [maxTokens]. */
    private fun range(s: Seg, t: String, prefix: Boolean, maxTokens: Int = 400): List<Tok> {
        val out = ArrayList<Tok>()
        var i = lowerBound(s, t)
        while (i < s.count && out.size < maxTokens) {
            val k = token(s, i)
            if (if (prefix) !k.text.startsWith(t) else k.text != t) break
            out += k; i++
        }
        return out
    }

    private fun postings(s: Seg, toks: List<Tok>, cap: Int): IntArray {
        val all = IntArrayList()
        for (k in toks) {
            val r = Reader(src.read(k.postingAt, k.postingLen))
            var last = 0
            repeat(k.count) { last += r.varint().toInt(); all.add(last) }
            if (all.size >= cap) break
        }
        val a = all.toArray(); a.sort()
        return a
    }

    fun record(s: Int, offset: Int): IndexRecord = record(segs[s], offset)

    private fun record(s: Seg, offset: Int): IndexRecord {
        val at = s.records + offset
        var b = src.read(at, 96)
        var r = Reader(b)
        val len = r.varint().toInt()
        if (r.i + len > b.size) { b = src.read(at, r.i + len); r = Reader(b); r.varint() }
        val cls = r.byte(); val kind = kinds.getOrElse(r.varint().toInt()) { "" }; val rank = r.byte()
        val lat = r.int() / 1e6; val lon = r.int() / 1e6
        return IndexRecord(cls, kind, rank, r.string(), r.string(), lat, lon)
    }

    /**
     * Records whose names contain every word of [words] (folded; each may be the start of a word). The
     * rarest word picks the candidates (at most [cap] per segment), the others are checked on the names.
     */
    fun find(words: List<String>, cap: Int = 4000): List<IndexRecord> {
        if (words.isEmpty()) return emptyList()
        // Candidates come from a word of 3+ letters when there is one (a shorter one, still being typed, is only
        // checked on the names); stopwords are not in the index.
        val content = words.filter { it !in SearchText.stopwords }
        val lookup = content.filter { it.length >= 3 }.ifEmpty { content.filter { it.length >= 2 } }.ifEmpty { return emptyList() }
        val out = ArrayList<IndexRecord>()
        for (s in segs) {
            var best: List<Tok>? = null
            var bestCount = Long.MAX_VALUE
            for (w in lookup) {
                val toks = range(s, w, prefix = true)
                val c = toks.sumOf { it.count.toLong() }
                if (c < bestCount) { best = toks; bestCount = c }
                if (c == 0L) break
            }
            val cand = best ?: continue
            if (bestCount == 0L) continue
            for (off in postings(s, cand, cap)) {
                val r = record(s, off)
                if (matches(r, words)) out += r
            }
        }
        return out
    }

    /** Nearest town or city within [maxM] metres of a point, or null. */
    fun locality(lat: Double, lon: Double, maxM: Double = 8_000.0): String? {
        var best = -1; var bestD = maxM * maxM
        val kx = 111_320.0 * kotlin.math.cos(lat * kotlin.math.PI / 180)
        for (i in locLat.indices) {
            val dy = (locLat[i] / 1e6 - lat) * 110_540.0; val dx = (locLon[i] / 1e6 - lon) * kx
            val d = dx * dx + dy * dy
            if (d < bestD) { bestD = d; best = i }
        }
        return if (best >= 0) locName[best] else null
    }

    companion object {
        /** Every query word is the start of some word of the name or of one of its alternative names. */
        fun matches(r: IndexRecord, words: List<String>): Boolean {
            val nameWords = SearchText.tokens(r.name) + r.altNames().flatMap { SearchText.tokens(it) }
            return words.all { w -> nameWords.any { it.startsWith(w) } }
        }
    }
}
