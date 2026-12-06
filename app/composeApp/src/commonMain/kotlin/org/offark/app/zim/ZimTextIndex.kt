package org.offark.app.zim

import kotlin.math.ln

/*
 * Full-text index of a ZIM library (F44, phase C): our own compact file, read by ranges (never whole).
 *
 * One file, little-endian:
 *   header   128 B   "OFXT", format, extractor/terms versions, language, ZIM binding (UUID, size, stored
 *                    MD5), article and passage counts, sum of passage lengths, CRC-32 of the header
 *   passages 8 B × P entry index u32, passage number in the article u16, weighted length u16
 *   postings         per term: (passage delta, term frequency) as variable-length integers, passages ascending
 *   terms    16 B × T blob offset u32, document frequency u32, postings offset u64 (relative), sorted by UTF-8 bytes
 *   blob             the terms' UTF-8 bytes, back to back
 *   trailer  64 B    "OFXE", term count, section positions and lengths, CRC-32 of the trailer
 * The sections must tile the file exactly: a truncated or patched file is refused, and every value read
 * from it is bounds-checked (a damaged index gives no results, never a crash).
 *
 * Passages are addressed by (entry, number): the text is extracted again from the ZIM when shown
 * (ZimHtmlText is deterministic for a given VERSION), which keeps the index at ~10-16 % of the ZIM size.
 * Ranking: BM25 (k1 1.2, b 0.75) with the guide search's per-word grouping (a word counts once, through
 * its best spelling or synonym) and a small bonus per question word matched.
 */

/** What an index belongs to: the ZIM's UUID, size and stored checksum. */
class ZimTextBinding(val uuid: ByteArray, val zimSize: Long, val checksum: ByteArray) {
    fun matches(o: ZimTextBinding) = uuid.contentEquals(o.uuid) && zimSize == o.zimSize && checksum.contentEquals(o.checksum)

    companion object {
        fun of(zim: ZimFile) = ZimTextBinding(zim.header.uuid.copyOf(), zim.size, zim.storedChecksum())
    }
}

object ZimTextFormat {
    const val FORMAT = 1
    const val HEADER = 128
    const val TRAILER = 64
    const val RECORD = 8
    const val TERM_ENTRY = 16
    val MAGIC = "OFXT".encodeToByteArray()
    val END = "OFXE".encodeToByteArray()
    /** Analysis versions this build writes and reads. */
    const val EXTRACTOR = ZimHtmlText.VERSION
    const val TERMS = ZimTextTerms.VERSION
    /** Index file name next to the ZIM: "<file>.zim" -> "<file>.zim.offark-idx". */
    const val SUFFIX = ".offark-idx"
}

class ZimTextInfo(
    val lang: String,
    val binding: ZimTextBinding,
    val articles: Int,
    val passages: Int,
    val sumLengths: Long,
    val terms: Int,
    val fileSize: Long,
)

sealed interface ZimTextOpen {
    class Ready(val index: ZimTextIndex) : ZimTextOpen
    /** A valid index, but for another file or older rules: build again. */
    data class Stale(val reason: String) : ZimTextOpen
    data class Damaged(val reason: String) : ZimTextOpen
}

/** One scored passage. */
class ZimTextHit(val passage: Int, val entry: Int, val number: Int, val score: Double, val matched: Int)

class ZimTextIndex private constructor(private val src: ZimSource, val info: ZimTextInfo, private val pos: Positions) {
    private class Positions(val postings: Long, val postingsLen: Long, val termIdx: Long, val blob: Long, val blobLen: Long)

    private val lock = Any()
    private val io = PagedReader(src, 16 * 1024, 64)
    private val avgLen = if (info.passages == 0) 1.0 else maxOf(1.0, info.sumLengths.toDouble() / info.passages)
    /** Passage lengths in memory for indexes up to [DENSE_LENGTHS] passages (2 bytes each). */
    private val lengths: CharArray? by lazy {
        if (info.passages > DENSE_LENGTHS) null else zimLocked(lock) {
            val out = CharArray(info.passages)
            val chunk = 4096
            var p = 0
            while (p < info.passages) {
                val n = minOf(chunk, info.passages - p)
                val b = io.bytes(ZimTextFormat.HEADER + p.toLong() * ZimTextFormat.RECORD, n * ZimTextFormat.RECORD)
                for (k in 0 until n) out[p + k] = ((b[k * 8 + 6].toInt() and 0xFF) or ((b[k * 8 + 7].toInt() and 0xFF) shl 8)).toChar()
                p += n
            }
            out
        }
    }

    fun close() = runCatching { src.close() }

    /** Entry index, passage number and length of passage [p]. */
    fun record(p: Int): Triple<Int, Int, Int> = zimLocked(lock) {
        if (p !in 0 until info.passages) throw ZimFormatException("passage $p out of range")
        val b = io.bytes(ZimTextFormat.HEADER + p.toLong() * ZimTextFormat.RECORD, ZimTextFormat.RECORD)
        Triple(le32(b, 0).toInt(), le16(b, 4), le16(b, 6))
    }

    private fun lengthOf(p: Int): Int = lengths?.get(p)?.code
        ?: io.u16(ZimTextFormat.HEADER + p.toLong() * ZimTextFormat.RECORD + 6)

    // ------------------------------------------------------------------ dictionary
    private fun termBytes(i: Int): ByteArray {
        val e = pos.termIdx + i.toLong() * ZimTextFormat.TERM_ENTRY
        val a = io.u32(e)
        val b = if (i + 1 < info.terms) io.u32(e + ZimTextFormat.TERM_ENTRY) else pos.blobLen
        if (a > b || b > pos.blobLen || b - a > 4 * ZimTextTerms.MAX_TERM) throw ZimFormatException("bad term entry")
        return io.bytes(pos.blob + a, (b - a).toInt())
    }

    /** Document frequency, postings position and length of [term], or null. */
    private fun lookup(term: String): Triple<Int, Long, Long>? {
        val key = term.encodeToByteArray()
        var lo = 0
        var hi = info.terms
        while (lo < hi) {
            val mid = (lo + hi) ushr 1
            if (compareBytes(termBytes(mid), key) < 0) lo = mid + 1 else hi = mid
        }
        if (lo >= info.terms || !termBytes(lo).contentEquals(key)) return null
        val e = pos.termIdx + lo.toLong() * ZimTextFormat.TERM_ENTRY
        val df = io.u32(e + 4)
        val off = io.u64(e + 8)
        val next = if (lo + 1 < info.terms) io.u64(e + ZimTextFormat.TERM_ENTRY + 8) else pos.postingsLen
        if (df <= 0 || df > info.passages || off < 0 || next < off || next > pos.postingsLen) throw ZimFormatException("bad postings entry")
        return Triple(df.toInt(), pos.postings + off, next - off)
    }

    /** Document frequency of [term] (0 when absent). */
    fun df(term: String): Int = zimLocked(lock) { lookup(term)?.first ?: 0 }

    // ------------------------------------------------------------------ search
    /**
     * Best passages for the question words [words] (each: term -> weight; a word scores once, through
     * its best term). Throws [ZimFormatException] if the index turns out to be damaged.
     */
    fun search(words: List<Map<String, Double>>, limit: Int = 50): List<ZimTextHit> = zimLocked(lock) {
        if (words.isEmpty() || info.passages == 0) return@zimLocked emptyList()
        val k1 = 1.2
        val b = 0.75
        val total = IntDoubleMap()
        val matched = IntDoubleMap()
        for (w in words) {
            val best = IntDoubleMap()
            var direct: IntDoubleMap? = null
            for ((t, weight) in w) {
                val (df, at, len) = lookup(t) ?: continue
                if (len > MAX_POSTINGS_BYTES) continue
                val idf = ln(1.0 + (info.passages - df + 0.5) / (df + 0.5))
                val data = io.bytes(at, len.toInt())
                var p = 0
                var pid = 0
                var count = 0
                while (p < data.size) {
                    var v = 0L; var s = 0
                    while (true) {
                        if (p >= data.size || s > 28) throw ZimFormatException("bad postings")
                        val x = data[p++].toInt() and 0xFF
                        v = v or ((x and 0x7F).toLong() shl s); s += 7
                        if (x < 0x80) break
                    }
                    var f = 0; s = 0
                    while (true) {
                        if (p >= data.size || s > 28) throw ZimFormatException("bad postings")
                        val x = data[p++].toInt() and 0xFF
                        f = f or ((x and 0x7F) shl s); s += 7
                        if (x < 0x80) break
                    }
                    val next = pid + v
                    if ((count > 0 && v == 0L) || next >= info.passages || f <= 0) throw ZimFormatException("bad postings")
                    pid = next.toInt()
                    count++
                    val dl = lengthOf(pid)
                    val sc = weight * idf * (f * (k1 + 1)) / (f + k1 * (1 - b + b * dl / avgLen))
                    if (sc > best.get(pid)) best.put(pid, sc)
                    if (weight >= 1.0) (direct ?: IntDoubleMap().also { direct = it }).put(pid, 1.0)
                }
                if (count != df) throw ZimFormatException("postings count mismatch")
            }
            best.forEach { pid, sc -> total.add(pid, sc) }
            direct?.forEach { pid, _ -> matched.add(pid, 1.0) }
        }
        val n = total.size
        if (n == 0) return@zimLocked emptyList()
        val ids = IntArray(n)
        val scores = DoubleArray(n)
        var k = 0
        total.forEach { pid, sc ->
            val m = matched.get(pid)
            ids[k] = pid; scores[k] = sc * (1.0 + 0.15 * m); k++
        }
        val order = (0 until n).sortedByDescending { scores[it] }.take(limit)
        order.map { i ->
            val (entry, number, _) = record(ids[i])
            ZimTextHit(ids[i], entry, number, scores[i], matched.get(ids[i]).toInt())
        }
    }

    companion object {
        const val DENSE_LENGTHS = 4_000_000
        private const val MAX_POSTINGS_BYTES = 64L * 1024 * 1024

        /** Opens [src] for [expected]. The source is closed unless the result is [ZimTextOpen.Ready]. */
        fun open(src: ZimSource, expected: ZimTextBinding?): ZimTextOpen {
            val r = try {
                read(src, expected)
            } catch (e: ZimFormatException) {
                ZimTextOpen.Damaged(e.message ?: "damaged")
            } catch (e: Exception) {
                ZimTextOpen.Damaged(e.message ?: e::class.simpleName ?: "damaged")
            }
            if (r !is ZimTextOpen.Ready) runCatching { src.close() }
            return r
        }

        private fun read(src: ZimSource, expected: ZimTextBinding?): ZimTextOpen {
            val size = src.size
            if (size < ZimTextFormat.HEADER + ZimTextFormat.TRAILER) return ZimTextOpen.Damaged("too small")
            val io = PagedReader(src, 4096, 4)
            val h = io.bytes(0, ZimTextFormat.HEADER)
            if (!h.copyOfRange(0, 4).contentEquals(ZimTextFormat.MAGIC)) return ZimTextOpen.Damaged("not an index")
            if (Crc32.of(h, 0, 124) != le32(h, 124)) return ZimTextOpen.Damaged("header checksum")
            val format = le32(h, 4).toInt()
            val extractor = le16(h, 8)
            val terms = le16(h, 10)
            val lang = h.copyOfRange(12, 16).decodeToString().trimEnd('\u0000')
            val binding = ZimTextBinding(h.copyOfRange(16, 32), le64(h, 32), h.copyOfRange(40, 56))
            val articles = le32(h, 56)
            val passages = le32(h, 60)
            val sum = le64(h, 64)
            if (format != ZimTextFormat.FORMAT) return ZimTextOpen.Stale("format $format")
            if (extractor != ZimTextFormat.EXTRACTOR || terms != ZimTextFormat.TERMS) return ZimTextOpen.Stale("rules $extractor/$terms")
            if (expected != null && !binding.matches(expected)) return ZimTextOpen.Stale("other ZIM file")
            val t = io.bytes(size - ZimTextFormat.TRAILER, ZimTextFormat.TRAILER)
            if (!t.copyOfRange(0, 4).contentEquals(ZimTextFormat.END)) return ZimTextOpen.Damaged("no trailer")
            if (Crc32.of(t, 0, 60) != le32(t, 60)) return ZimTextOpen.Damaged("trailer checksum")
            val termCount = le32(t, 4)
            val p = Positions(le64(t, 8), le64(t, 16), le64(t, 24), le64(t, 32), le64(t, 40))
            if (passages > Int.MAX_VALUE || termCount > Int.MAX_VALUE || articles > Int.MAX_VALUE || sum < 0) return ZimTextOpen.Damaged("bad counts")
            val ok = p.postings == ZimTextFormat.HEADER + passages * ZimTextFormat.RECORD &&
                p.postingsLen >= 0 && p.termIdx == p.postings + p.postingsLen &&
                p.blob == p.termIdx + termCount * ZimTextFormat.TERM_ENTRY && p.blobLen >= 0 &&
                p.blob + p.blobLen == size - ZimTextFormat.TRAILER
            if (!ok) return ZimTextOpen.Damaged("sections do not fit")
            val info = ZimTextInfo(lang, binding, articles.toInt(), passages.toInt(), sum, termCount.toInt(), size)
            return ZimTextOpen.Ready(ZimTextIndex(src, info, p))
        }

        fun header(lang: String, binding: ZimTextBinding, articles: Int, passages: Int, sumLengths: Long): ByteArray {
            val h = ByteArray(ZimTextFormat.HEADER)
            ZimTextFormat.MAGIC.copyInto(h, 0)
            put32(h, 4, ZimTextFormat.FORMAT.toLong())
            put16(h, 8, ZimTextFormat.EXTRACTOR); put16(h, 10, ZimTextFormat.TERMS)
            lang.encodeToByteArray().take(4).toByteArray().copyInto(h, 12)
            binding.uuid.copyInto(h, 16, 0, 16)
            put64(h, 32, binding.zimSize)
            binding.checksum.copyInto(h, 40, 0, 16)
            put32(h, 56, articles.toLong()); put32(h, 60, passages.toLong()); put64(h, 64, sumLengths)
            put32(h, 124, Crc32.of(h, 0, 124))
            return h
        }

        fun trailer(terms: Int, postings: Long, postingsLen: Long, termIdx: Long, blob: Long, blobLen: Long): ByteArray {
            val t = ByteArray(ZimTextFormat.TRAILER)
            ZimTextFormat.END.copyInto(t, 0)
            put32(t, 4, terms.toLong()); put64(t, 8, postings); put64(t, 16, postingsLen)
            put64(t, 24, termIdx); put64(t, 32, blob); put64(t, 40, blobLen)
            put32(t, 60, Crc32.of(t, 0, 60))
            return t
        }

        internal fun le16(b: ByteArray, at: Int) = (b[at].toInt() and 0xFF) or ((b[at + 1].toInt() and 0xFF) shl 8)
        internal fun le32(b: ByteArray, at: Int): Long { var v = 0L; for (i in 3 downTo 0) v = (v shl 8) or (b[at + i].toLong() and 0xFF); return v }
        internal fun le64(b: ByteArray, at: Int): Long { var v = 0L; for (i in 7 downTo 0) v = (v shl 8) or (b[at + i].toLong() and 0xFF); return v }
        internal fun put16(b: ByteArray, at: Int, v: Int) { b[at] = v.toByte(); b[at + 1] = (v shr 8).toByte() }
        internal fun put32(b: ByteArray, at: Int, v: Long) { for (i in 0 until 4) b[at + i] = (v shr (8 * i)).toByte() }
        internal fun put64(b: ByteArray, at: Int, v: Long) { for (i in 0 until 8) b[at + i] = (v shr (8 * i)).toByte() }
    }
}

/** CRC-32 (IEEE 802.3), table-driven. */
object Crc32 {
    private val table = LongArray(256) { n ->
        var c = n.toLong()
        repeat(8) { c = if (c and 1L != 0L) 0xEDB88320L xor (c ushr 1) else c ushr 1 }
        c
    }

    fun update(crc: Long, b: ByteArray, off: Int, len: Int): Long {
        var c = crc xor 0xFFFFFFFFL
        for (i in off until off + len) c = table[((c xor b[i].toLong()) and 0xFF).toInt()] xor (c ushr 8)
        return c xor 0xFFFFFFFFL
    }

    fun of(b: ByteArray, off: Int, len: Int): Long = update(0L, b, off, len)
}

/** Open-addressing int -> double map (no boxing; the accumulators of a query). */
internal class IntDoubleMap(initial: Int = 64) {
    private var keys = IntArray(cap(initial)) { -1 }
    private var values = DoubleArray(keys.size)
    var size = 0; private set

    private fun cap(n: Int): Int { var c = 16; while (c < n * 2) c = c shl 1; return c }

    private fun slot(k: Int): Int {
        val mask = keys.size - 1
        var i = (k * -0x61c88647) ushr 7 and mask
        while (keys[i] != -1 && keys[i] != k) i = (i + 1) and mask
        return i
    }

    fun get(k: Int): Double { val i = slot(k); return if (keys[i] == k) values[i] else 0.0 }

    fun put(k: Int, v: Double) {
        val i = slot(k)
        if (keys[i] != k) { keys[i] = k; size++; values[i] = v; if (size * 2 > keys.size) grow() } else values[i] = v
    }

    fun add(k: Int, v: Double) {
        val i = slot(k)
        if (keys[i] != k) { keys[i] = k; size++; values[i] = v; if (size * 2 > keys.size) grow() } else values[i] += v
    }

    private fun grow() {
        val ok = keys; val ov = values
        keys = IntArray(ok.size * 2) { -1 }; values = DoubleArray(keys.size); size = 0
        for (i in ok.indices) if (ok[i] != -1) put(ok[i], ov[i])
    }

    inline fun forEach(f: (Int, Double) -> Unit) {
        for (i in keysArray().indices) { val k = keysArray()[i]; if (k != -1) f(k, valuesArray()[i]) }
    }

    @PublishedApi internal fun keysArray() = keys
    @PublishedApi internal fun valuesArray() = values
}
