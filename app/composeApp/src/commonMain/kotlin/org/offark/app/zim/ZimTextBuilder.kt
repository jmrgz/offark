package org.offark.app.zim

/*
 * Builds the full-text index of a ZIM library (format: ZimTextIndex.kt). Same code on the phone
 * (background service) and on the PC (ZimTextIndexCli, Gradle task zimTextIndex).
 *
 *  - Articles are read in CLUSTER order: each compressed cluster is decoded once and the file is read
 *    almost sequentially (fast from a USB drive too).
 *  - Bounded memory: postings are kept in RAM up to [ZimTextBuilder.memoryBudget], then written as a
 *    sorted segment; at the end the segments are merged into the final file (k-way merge, streamed).
 *  - Restartable: after each segment a small checkpoint ("state") records how far it got. Cancelling
 *    writes a segment and a checkpoint first; after a crash or a kill, at most the work since the last
 *    segment is lost. The final file appears (renamed) only when complete.
 */

/** A folder for the build: segments, checkpoint and the finished index. */
interface ZimTextDir {
    fun list(): List<String>
    fun exists(name: String): Boolean
    fun size(name: String): Long
    fun delete(name: String)
    /** Replaces [to] if it exists. */
    fun rename(from: String, to: String): Boolean
    fun truncate(name: String, size: Long)
    fun read(name: String): ZimSource?
    fun write(name: String, append: Boolean = false): ZimTextOut
}

/** Sequential writer; [close] flushes and syncs. */
interface ZimTextOut {
    fun write(b: ByteArray, off: Int = 0, len: Int = b.size)
    fun close()
}

enum class ZimTextPhase { LISTING, READING, MERGING, DONE }

class ZimTextProgress(val phase: ZimTextPhase, val done: Long, val total: Long) {
    val fraction: Float get() = if (total <= 0) 0f else (done.toDouble() / total).toFloat().coerceIn(0f, 1f)
    /** Whole build: listing ~1 %, reading articles ~89 %, merging ~10 %. */
    val overall: Float get() = when (phase) {
        ZimTextPhase.LISTING -> 0.01f * fraction
        ZimTextPhase.READING -> 0.01f + 0.89f * fraction
        ZimTextPhase.MERGING -> 0.90f + 0.10f * fraction
        ZimTextPhase.DONE -> 1f
    }
}

sealed interface ZimTextBuildResult {
    class Done(val info: ZimTextInfo, val resumed: Boolean) : ZimTextBuildResult
    /** Stopped on request; the checkpoint lets the next build continue. */
    class Cancelled(val articlesDone: Int, val articlesTotal: Int) : ZimTextBuildResult
    data class Failed(val reason: String) : ZimTextBuildResult
}

/** Checkpoint of an unfinished build (also shown as "half done" in the app). */
class ZimTextCheckpoint(
    val binding: ZimTextBinding,
    val lang: String,
    val articlesTotal: Int,
    val articlesDone: Int,
    val passages: Int,
    val sumLengths: Long,
    val segments: Int,
) {
    fun encode(): ByteArray {
        val b = ByteArray(96)
        "OFXS".encodeToByteArray().copyInto(b, 0)
        ZimTextIndex.put32(b, 4, ZimTextFormat.FORMAT.toLong())
        ZimTextIndex.put16(b, 8, ZimTextFormat.EXTRACTOR); ZimTextIndex.put16(b, 10, ZimTextFormat.TERMS)
        lang.encodeToByteArray().take(4).toByteArray().copyInto(b, 12)
        binding.uuid.copyInto(b, 16, 0, 16)
        ZimTextIndex.put64(b, 32, binding.zimSize)
        binding.checksum.copyInto(b, 40, 0, 16)
        ZimTextIndex.put32(b, 56, articlesTotal.toLong()); ZimTextIndex.put32(b, 60, articlesDone.toLong())
        ZimTextIndex.put32(b, 64, passages.toLong()); ZimTextIndex.put64(b, 68, sumLengths)
        ZimTextIndex.put32(b, 76, segments.toLong())
        ZimTextIndex.put32(b, 92, Crc32.of(b, 0, 92))
        return b
    }

    val fraction: Float get() = if (articlesTotal <= 0) 0f else articlesDone.toFloat() / articlesTotal

    companion object {
        const val FILE = "state"

        fun decode(b: ByteArray): ZimTextCheckpoint? {
            if (b.size != 96 || b.copyOfRange(0, 4).decodeToString() != "OFXS") return null
            if (Crc32.of(b, 0, 92) != ZimTextIndex.le32(b, 92)) return null
            if (ZimTextIndex.le32(b, 4) != ZimTextFormat.FORMAT.toLong() || ZimTextIndex.le16(b, 8) != ZimTextFormat.EXTRACTOR ||
                ZimTextIndex.le16(b, 10) != ZimTextFormat.TERMS
            ) return null
            val c = ZimTextCheckpoint(
                ZimTextBinding(b.copyOfRange(16, 32), ZimTextIndex.le64(b, 32), b.copyOfRange(40, 56)),
                b.copyOfRange(12, 16).decodeToString().trimEnd('\u0000'),
                ZimTextIndex.le32(b, 56).toInt(), ZimTextIndex.le32(b, 60).toInt(), ZimTextIndex.le32(b, 64).toInt(),
                ZimTextIndex.le64(b, 68), ZimTextIndex.le32(b, 76).toInt(),
            )
            if (c.articlesTotal < 0 || c.articlesDone !in 0..c.articlesTotal || c.passages < 0 || c.segments < 0 || c.segments > 100_000 || c.sumLengths < 0) return null
            return c
        }

        /** The checkpoint in [dir], if any and readable. */
        fun read(dir: ZimTextDir): ZimTextCheckpoint? = runCatching {
            val src = dir.read(FILE) ?: return null
            try {
                if (src.size != 96L) return null
                val b = ByteArray(96)
                var done = 0
                while (done < 96) { val r = src.readAt(done.toLong(), b, done, 96 - done); if (r <= 0) return null; done += r }
                decode(b)
            } finally { src.close() }
        }.getOrNull()
    }
}

class ZimTextBuilder(
    private val zim: ZimFile,
    /** Analysis language ("es", "en" or ""; see [ZimTextLang]). */
    private val lang: String,
    private val dir: ZimTextDir,
    /** Approximate RAM for postings before a segment is written. */
    val memoryBudget: Long = 48L * 1024 * 1024,
    private val cancelled: () -> Boolean = { false },
    private val progress: (ZimTextProgress) -> Unit = {},
) {
    companion object {
        const val INDEX = "index.bin"
        private const val PASSAGES = "passages.tmp"
        private const val TERM_IDX = "terms.tmp"
        private const val TERM_BLOB = "blob.tmp"
        private const val OUT = "index.tmp"
        private const val NOT_FRONT = 0x80000000L
        private const val TITLE_WEIGHT = 2
        private fun seg(n: Int) = "seg-$n"

        /** Removes every build file of [dir] except a finished index. */
        fun clean(dir: ZimTextDir, keepIndex: Boolean = true) {
            for (f in dir.list()) if (!keepIndex || f != INDEX) dir.delete(f)
        }
    }

    private val binding = ZimTextBinding.of(zim)

    private class TermBuf {
        var data = ByteArray(8)
        var len = 0
        var last = 0
        var df = 0
        fun put(v: Long) {
            var x = v
            while (x >= 0x80) { data[len++] = ((x and 0x7F) or 0x80).toByte(); x = x ushr 7 }
            data[len++] = x.toByte()
        }
    }

    private val postings = HashMap<String, TermBuf>()
    private var memory = 0L
    private var records = ByteBuf8()
    private var passages = 0
    private var sumLengths = 0L
    private var segments = 0

    fun build(): ZimTextBuildResult = try {
        run()
    } catch (e: ZimFormatException) {
        ZimTextBuildResult.Failed(e.message ?: "damaged file")
    } catch (e: Exception) {
        ZimTextBuildResult.Failed(e.message ?: e::class.simpleName ?: "error")
    }

    private fun run(): ZimTextBuildResult {
        // Already built for this very file?
        dir.read(INDEX)?.let { src ->
            when (val r = ZimTextIndex.open(src, binding)) {
                is ZimTextOpen.Ready -> {
                    val info = r.index.info
                    r.index.close()
                    if (info.lang == lang) { clean(dir); progress(ZimTextProgress(ZimTextPhase.DONE, 1, 1)); return ZimTextBuildResult.Done(info, false) }
                }
                else -> {}
            }
            dir.delete(INDEX)
        }
        progress(ZimTextProgress(ZimTextPhase.LISTING, 0, 1))
        val articles = listArticles() ?: return cancelledResult(0, 0)
        val total = articles.size
        var start = 0
        val cp = ZimTextCheckpoint.read(dir)
        val resumed = cp != null && cp.binding.matches(binding) && cp.lang == lang && cp.articlesTotal == total &&
            dir.exists(PASSAGES) && dir.size(PASSAGES) >= cp.passages.toLong() * ZimTextFormat.RECORD &&
            (0 until cp.segments).all { dir.exists(seg(it)) }
        if (resumed && cp != null) {
            start = cp.articlesDone
            passages = cp.passages
            sumLengths = cp.sumLengths
            segments = cp.segments
            dir.truncate(PASSAGES, passages.toLong() * ZimTextFormat.RECORD)
            for (f in dir.list()) if (f.startsWith("seg-") && (f.removePrefix("seg-").toIntOrNull() ?: -1) >= segments) dir.delete(f)
            listOf(OUT, TERM_IDX, TERM_BLOB).forEach { dir.delete(it) }
        } else {
            clean(dir, keepIndex = false)
        }

        val tf = HashMap<String, Int>()
        val articleNs = zim.articleNamespace
        val titles = ZimDocTitles.of(zim)
        for (k in start until total) {
            if (cancelled()) { checkpoint(k, total); return cancelledResult(k, total) }
            if (k % 64 == 0) progress(ZimTextProgress(ZimTextPhase.READING, k.toLong(), total.toLong()))
            val entryIndex = (articles[k] and 0xFFFFFFFFL).toInt()
            val e = runCatching { zim.entry(entryIndex) }.getOrNull()
            if (e != null && e.kind == ZimEntryKind.CONTENT && e.namespace == articleNs) {
                val ps = runCatching { ZimDocText.passages(zim, e) }.getOrNull()
                if (ps != null) indexArticle(entryIndex, ZimDocText.title(zim, e, titles), ps, tf)
            }
            if (memory >= memoryBudget) checkpoint(k + 1, total)
        }
        checkpoint(total, total)
        progress(ZimTextProgress(ZimTextPhase.READING, total.toLong(), total.toLong()))
        return merge(total, resumed)
    }

    private fun cancelledResult(done: Int, total: Int) = ZimTextBuildResult.Cancelled(done, total)

    /**
     * Documents to index, sorted by cluster: (cluster << 32) | entry. Every content entry of the article
     * namespace that is a web page or a PDF. Web pages must also be front articles (the v1 title listing)
     * when the listing has most of them: it leaves out leftovers such as MathML or 404 pages. Files whose
     * listing marks almost no page as an article (nautilus collections list only "home") use all pages.
     */
    private fun listArticles(): LongArray? {
        val n = zim.header.entryCount
        // Front articles from the v1 listing (cheap: only its entry numbers are read).
        val idx = runCatching { zim.titleIndex() }.getOrNull()
        val front: BooleanArray? = if (idx != null && idx.fromListing) {
            val f = BooleanArray(n)
            for (i in 0 until idx.count) {
                val ei = runCatching { idx[i] }.getOrNull() ?: continue
                if (ei in 0 until n) f[ei] = true
            }
            f
        } else null
        val html = zim.mimeTypes.indices.filter { ZimDocText.isHtml(zim.mimeTypes[it]) }.toSet()
        val pdf = zim.mimeTypes.indices.filter { ZimPdfText.isPdf(zim.mimeTypes[it]) }.toSet()
        val ns = zim.articleNamespace
        var pages = LongArray(1 shl 12)
        var nPages = 0
        var webPages = 0
        var frontPages = 0
        for (i in 0 until n) {
            if (i % 4096 == 0) {
                if (cancelled()) return null
                progress(ZimTextProgress(ZimTextPhase.LISTING, i.toLong(), n.toLong()))
            }
            val e = runCatching { zim.entry(i) }.getOrNull() ?: continue
            if (e.kind != ZimEntryKind.CONTENT || e.namespace != ns || e.cluster < 0) continue
            val isPdf = e.mime in pdf
            if (e.mime !in html && !isPdf) continue
            val isFront = isPdf || front == null || front[i]
            if (!isPdf) { webPages++; if (isFront) frontPages++ }
            if (nPages == pages.size) pages = pages.copyOf(pages.size * 2)
            // Bit 31 of the low word marks "not a front article" until the choice below (entry numbers are < 2^31).
            pages[nPages++] = (e.cluster.toLong() shl 32) or i.toLong() or (if (isFront) 0L else NOT_FRONT)
        }
        // Most web pages are front articles: keep only those. Otherwise (a listing of almost nothing) keep all.
        val strict = frontPages * 2 >= webPages
        var w = 0
        for (r in 0 until nPages) {
            val v = pages[r]
            if (strict && (v and NOT_FRONT) != 0L) continue
            pages[w++] = v and NOT_FRONT.inv()
        }
        val list = pages.copyOf(w)
        list.sort()
        return list
    }

    private fun indexArticle(entry: Int, title: String, ps: List<ZimTextPassage>, tf: HashMap<String, Int>) {
        if (ps.isEmpty()) return
        val titleTerms = ZimTextTerms.terms(title, lang)
        for ((number, p) in ps.withIndex()) {
            tf.clear()
            var len = 0
            for (t in titleTerms) { tf[t] = (tf[t] ?: 0) + TITLE_WEIGHT; len += TITLE_WEIGHT }
            ZimTextTerms.forEach(p.heading, lang) { t -> tf[t] = (tf[t] ?: 0) + 1; len++ }
            ZimTextTerms.forEach(p.text, lang) { t -> tf[t] = (tf[t] ?: 0) + 1; len++ }
            if (len == 0) continue
            val pid = passages
            for ((t, f) in tf) {
                var b = postings[t]
                if (b == null) {
                    b = TermBuf()
                    postings[t] = b
                    memory += 120 + 2L * t.length
                }
                if (b.len + 20 > b.data.size) {
                    val grown = b.data.copyOf(maxOf(b.data.size * 2, b.len + 20))
                    memory += grown.size - b.data.size
                    b.data = grown
                }
                b.put((pid - b.last).toLong())
                b.put(f.toLong())
                b.last = pid
                b.df++
            }
            val dl = minOf(len, 0xFFFF)
            records.u32(entry.toLong()); records.u16(minOf(number, 0xFFFF)); records.u16(dl)
            sumLengths += dl
            passages++
            memory += ZimTextFormat.RECORD
        }
    }

    /** Writes the postings in memory as segment [segments], appends the passage records, then the checkpoint. */
    private fun checkpoint(articlesDone: Int, total: Int) {
        if (postings.isNotEmpty()) {
            val sorted = postings.entries.map { it.key.encodeToByteArray() to it.value }.sortedWith { a, b -> compareBytes(a.first, b.first) }
            val out = Buffered(dir.write(seg(segments)))
            for ((key, buf) in sorted) {
                out.varint(key.size.toLong()); out.bytes(key, 0, key.size)
                out.varint(buf.df.toLong()); out.varint(buf.last.toLong()); out.varint(buf.len.toLong())
                out.bytes(buf.data, 0, buf.len)
            }
            out.close()
            segments++
            postings.clear()
            memory = 0
        }
        if (records.size > 0) {
            val o = dir.write(PASSAGES, append = true)
            o.write(records.array(), 0, records.size)
            o.close()
            records = ByteBuf8()
        }
        val cp = ZimTextCheckpoint(binding, lang, total, articlesDone, passages, sumLengths, segments)
        val o = dir.write(ZimTextCheckpoint.FILE + ".tmp")
        o.write(cp.encode())
        o.close()
        dir.rename(ZimTextCheckpoint.FILE + ".tmp", ZimTextCheckpoint.FILE)
    }

    // ------------------------------------------------------------------ merge
    private class SegmentReader(val n: Int, src: ZimSource) {
        private val input = SeqReader(src)
        var term: ByteArray? = null; private set
        var df = 0; private set
        var last = 0; private set
        var data = ByteArray(0); private set

        fun next(): Boolean {
            if (input.atEnd()) { term = null; return false }
            val kl = input.varint().toInt()
            if (kl !in 1..(4 * ZimTextTerms.MAX_TERM)) throw ZimFormatException("bad segment")
            term = input.bytes(kl)
            df = input.varint().toInt()
            last = input.varint().toInt()
            val dl = input.varint()
            if (dl < 0 || dl > Int.MAX_VALUE / 2) throw ZimFormatException("bad segment")
            data = input.bytes(dl.toInt())
            return true
        }

        val consumed: Long get() = input.position
        fun close() { runCatching { input.close() } }
    }

    private fun merge(total: Int, resumed: Boolean): ZimTextBuildResult {
        val segTotal = (0 until segments).sumOf { dir.size(seg(it)) }.coerceAtLeast(1)
        progress(ZimTextProgress(ZimTextPhase.MERGING, 0, segTotal))
        val readers = (0 until segments).map { SegmentReader(it, dir.read(seg(it)) ?: throw ZimFormatException("segment missing")) }
        val heap = ArrayList<SegmentReader>()
        fun less(a: SegmentReader, b: SegmentReader): Boolean {
            val c = compareBytes(a.term!!, b.term!!)
            return if (c != 0) c < 0 else a.n < b.n
        }
        fun push(r: SegmentReader) {
            heap += r
            var i = heap.lastIndex
            while (i > 0) { val p = (i - 1) / 2; if (less(heap[i], heap[p])) { val t = heap[i]; heap[i] = heap[p]; heap[p] = t; i = p } else break }
        }
        fun pop(): SegmentReader {
            val top = heap[0]
            val last = heap.removeAt(heap.lastIndex)
            if (heap.isNotEmpty()) {
                heap[0] = last
                var i = 0
                while (true) {
                    val l = 2 * i + 1; val r = l + 1
                    var m = i
                    if (l < heap.size && less(heap[l], heap[m])) m = l
                    if (r < heap.size && less(heap[r], heap[m])) m = r
                    if (m == i) break
                    val t = heap[i]; heap[i] = heap[m]; heap[m] = t; i = m
                }
            }
            return top
        }
        for (r in readers) if (r.next()) push(r)

        val out = Buffered(dir.write(OUT))
        val termIdx = Buffered(dir.write(TERM_IDX))
        val blob = Buffered(dir.write(TERM_BLOB))
        try {
            out.bytes(ZimTextIndex.header(lang, binding, total, passages, sumLengths), 0, ZimTextFormat.HEADER)
            // Passage records.
            if (passages > 0) {
                val src = dir.read(PASSAGES) ?: throw ZimFormatException("passages missing")
                try {
                    val need = passages.toLong() * ZimTextFormat.RECORD
                    if (src.size < need) throw ZimFormatException("passages truncated")
                    val buf = ByteArray(64 * 1024)
                    var p = 0L
                    while (p < need) {
                        val r = src.readAt(p, buf, 0, minOf(buf.size.toLong(), need - p).toInt())
                        if (r <= 0) throw ZimFormatException("passages truncated")
                        out.bytes(buf, 0, r); p += r
                    }
                } finally { src.close() }
            }
            val postingsPos = out.position
            var terms = 0
            var blobLen = 0L
            val entry = ByteArray(ZimTextFormat.TERM_ENTRY)
            val same = ArrayList<SegmentReader>()
            var lastProgress = 0L
            while (heap.isNotEmpty()) {
                val first = pop()
                same.clear(); same += first
                val key = first.term!!
                while (heap.isNotEmpty() && heap[0].term!!.contentEquals(key)) same += pop()
                // same is in segment order (ties broken by segment number), so passages stay ascending.
                val off = out.position - postingsPos
                var df = 0
                var prevLast = 0
                var started = false
                for (r in same) {
                    val d = r.data
                    // First posting of the chunk: absolute passage number -> delta from the previous chunk.
                    var p = 0; var v = 0L; var s = 0
                    while (true) {
                        if (p >= d.size || s > 28) throw ZimFormatException("bad segment postings")
                        val x = d[p++].toInt() and 0xFF
                        v = v or ((x and 0x7F).toLong() shl s); s += 7
                        if (x < 0x80) break
                    }
                    if (started && v <= prevLast) throw ZimFormatException("segments out of order")
                    out.varint(if (started) v - prevLast else v)
                    out.bytes(d, p, d.size - p)
                    prevLast = r.last
                    started = true
                    df += r.df
                }
                ZimTextIndex.put32(entry, 0, blobLen)
                ZimTextIndex.put32(entry, 4, df.toLong())
                ZimTextIndex.put64(entry, 8, off)
                termIdx.bytes(entry, 0, entry.size)
                blob.bytes(key, 0, key.size)
                blobLen += key.size
                terms++
                for (r in same) if (r.next()) push(r)
                if (terms % 16 == 0 && cancelled()) {
                    out.close(); termIdx.close(); blob.close()
                    listOf(OUT, TERM_IDX, TERM_BLOB).forEach { dir.delete(it) }
                    return ZimTextBuildResult.Cancelled(total, total)
                }
                if (terms % 4096 == 0) {
                    val done = readers.sumOf { it.consumed }
                    if (done - lastProgress > segTotal / 200) { lastProgress = done; progress(ZimTextProgress(ZimTextPhase.MERGING, done, segTotal)) }
                }
            }
            val postingsLen = out.position - postingsPos
            termIdx.close(); blob.close()
            val termIdxPos = out.position
            for (name in listOf(TERM_IDX, TERM_BLOB)) {
                val src = dir.read(name) ?: throw ZimFormatException("$name missing")
                try {
                    val buf = ByteArray(64 * 1024)
                    var p = 0L
                    while (p < src.size) {
                        val r = src.readAt(p, buf, 0, minOf(buf.size.toLong(), src.size - p).toInt())
                        if (r <= 0) throw ZimFormatException("$name truncated")
                        out.bytes(buf, 0, r); p += r
                    }
                } finally { src.close() }
            }
            val blobPos = termIdxPos + terms.toLong() * ZimTextFormat.TERM_ENTRY
            out.bytes(ZimTextIndex.trailer(terms, postingsPos, postingsLen, termIdxPos, blobPos, blobLen), 0, ZimTextFormat.TRAILER)
            out.close()
        } catch (e: Throwable) {
            runCatching { out.close() }; runCatching { termIdx.close() }; runCatching { blob.close() }
            dir.delete(OUT)
            throw e
        } finally {
            readers.forEach { it.close() }
        }
        if (!dir.rename(OUT, INDEX)) throw ZimFormatException("cannot save the index")
        val check = dir.read(INDEX)?.let { ZimTextIndex.open(it, binding) }
        if (check !is ZimTextOpen.Ready) { dir.delete(INDEX); throw ZimFormatException("the new index does not open: $check") }
        val info = check.index.info
        check.index.close()
        clean(dir)
        progress(ZimTextProgress(ZimTextPhase.DONE, 1, 1))
        return ZimTextBuildResult.Done(info, resumed)
    }

    /** Write buffer over a [ZimTextOut] with a position counter. */
    private class Buffered(private val out: ZimTextOut) {
        private val buf = ByteArray(64 * 1024)
        private var n = 0
        var position = 0L; private set
        fun bytes(b: ByteArray, off: Int, len: Int) {
            if (len > buf.size - n) { flush(); if (len > buf.size) { out.write(b, off, len); position += len; return } }
            b.copyInto(buf, n, off, off + len); n += len; position += len
        }
        fun varint(v: Long) {
            var x = v
            while (x >= 0x80) { byte(((x and 0x7F) or 0x80).toInt()); x = x ushr 7 }
            byte(x.toInt())
        }
        private fun byte(v: Int) { if (n == buf.size) flush(); buf[n++] = v.toByte(); position++ }
        private fun flush() { if (n > 0) out.write(buf, 0, n); n = 0 }
        fun close() { flush(); out.close() }
    }

    /** Sequential buffered reads over a [ZimSource]. */
    private class SeqReader(private val src: ZimSource) {
        private val buf = ByteArray(64 * 1024)
        private var n = 0
        private var i = 0
        private var filePos = 0L
        var position = 0L; private set
        private fun fill(): Boolean {
            if (filePos >= src.size) return false
            val r = src.readAt(filePos, buf, 0, minOf(buf.size.toLong(), src.size - filePos).toInt())
            if (r <= 0) return false
            filePos += r; n = r; i = 0
            return true
        }
        fun atEnd(): Boolean = i >= n && !fill()
        fun byte(): Int { if (i >= n && !fill()) throw ZimFormatException("segment truncated"); position++; return buf[i++].toInt() and 0xFF }
        fun varint(): Long {
            var v = 0L; var s = 0
            while (true) {
                if (s > 56) throw ZimFormatException("bad varint")
                val x = byte()
                v = v or ((x and 0x7F).toLong() shl s); s += 7
                if (x < 0x80) return v
            }
        }
        fun bytes(len: Int): ByteArray {
            val out = ByteArray(len)
            var done = 0
            while (done < len) {
                if (i >= n && !fill()) throw ZimFormatException("segment truncated")
                val k = minOf(len - done, n - i)
                buf.copyInto(out, done, i, i + k); i += k; done += k; position += k
            }
            return out
        }
        fun close() = src.close()
    }
}

/** Little-endian growable byte buffer (passage records). */
internal class ByteBuf8 {
    private var b = ByteArray(4096)
    var size = 0; private set
    private fun ensure(k: Int) { if (size + k > b.size) b = b.copyOf(maxOf(b.size * 2, size + k)) }
    fun u16(v: Int) { ensure(2); b[size++] = v.toByte(); b[size++] = (v shr 8).toByte() }
    fun u32(v: Long) { ensure(4); for (k in 0 until 4) b[size++] = (v shr (8 * k)).toByte() }
    fun array(): ByteArray = b
}
