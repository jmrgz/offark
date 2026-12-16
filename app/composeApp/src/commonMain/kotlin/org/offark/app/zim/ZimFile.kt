package org.offark.app.zim

/*
 * ZIM file reader ("En tus bibliotecas", docs/BACKLOG.md F44).
 *
 * Clean-room: written ONLY from the public openZIM format specification
 * (https://wiki.openzim.org/wiki/ZIM_file_format): header, MIME type list, path and cluster pointer
 * lists, directory entries, clusters and the X/listing/titleOrdered/v1 title index. No code from
 * libzim, kiwix-js, kiwix-android, java-libkiwix, python-libzim or any other GPL project was read,
 * ported or linked. Licence: Apache-2.0, like the rest of the app.
 *
 * Made for phones that read big files straight from the USB drive (SAF):
 *  - never loads the whole file: positional reads through a small LRU page cache ([PagedReader]);
 *  - uncompressed clusters are read in place, blob by blob;
 *  - compressed clusters (zstd, xz; the decoders come from the platform, [ZimCodecs]) are decoded
 *    once, up to [ZimFile.MAX_CLUSTER] bytes, and kept in a tiny LRU;
 *  - every offset and length read from the file is checked against the file size: a damaged or
 *    hostile file throws [ZimFormatException], it never crashes the app or allocates without bound.
 */

class ZimFormatException(message: String) : Exception(message)

/** Positional random access to a ZIM file (Android: a FileChannel over the file descriptor). Thread-safe. */
interface ZimSource {
    val size: Long
    /** Reads up to [len] bytes at [pos] into [buf]; returns how many (> 0), or -1 at the end of the file. */
    fun readAt(pos: Long, buf: ByteArray, off: Int, len: Int): Int
    fun close() {}
}

/** A sequential byte stream (raw or decoded cluster data). */
interface ZimStream {
    /** Like InputStream.read: count read, or -1 at the end. */
    fun read(buf: ByteArray, off: Int, len: Int): Int
    fun close() {}
}

/** Cluster decoders. [open] returns null for a compression the platform cannot decode. */
fun interface ZimCodecs {
    fun open(compression: Int, input: ZimStream): ZimStream?

    companion object {
        /** Only uncompressed clusters (browser preview, tests). */
        val NONE = ZimCodecs { _, _ -> null }
    }
}

/** Cluster compression ids (low 4 bits of the cluster information byte). */
object ZimCompression {
    const val DEFAULT = 0 // "no compression" in old files
    const val NONE = 1
    const val ZLIB = 2
    const val BZIP2 = 3
    const val XZ = 4
    const val ZSTD = 5
}

class ZimHeader(
    val major: Int,
    val minor: Int,
    val uuid: ByteArray,
    val entryCount: Int,
    val clusterCount: Int,
    val pathPtrPos: Long,
    val titlePtrPos: Long,
    val clusterPtrPos: Long,
    val mimeListPos: Long,
    /** Entry index of the main page, or -1. */
    val mainPage: Int,
    val checksumPos: Long,
) {
    val uuidHex: String get() = uuid.joinToString("") { (it.toInt() and 0xFF).toString(16).padStart(2, '0') }
}

enum class ZimEntryKind { CONTENT, REDIRECT, OTHER }

class ZimEntry(
    val index: Int,
    /** Index into [ZimFile.mimeTypes] (content entries only). */
    val mime: Int,
    val namespace: Char,
    val path: String,
    rawTitle: String,
    val kind: ZimEntryKind,
    val cluster: Int = -1,
    val blob: Int = -1,
    /** Target entry index of a redirect. */
    val redirect: Int = -1,
) {
    /** An empty title means "same as the path". */
    val title: String = rawTitle.ifEmpty { path }
    val isRedirect: Boolean get() = kind == ZimEntryKind.REDIRECT
    override fun toString() = "ZimEntry($index $namespace/$path '$title' $kind)"
}

/** Entry indices sorted by title: X/listing/titleOrdered/v1, or the legacy title pointer list. */
class ZimTitleIndex internal constructor(
    val count: Int,
    /** True when it comes from the v1 listing (front articles only, redirects included). */
    val fromListing: Boolean,
    private val at: (Int) -> Int,
) {
    operator fun get(i: Int): Int {
        if (i !in 0 until count) throw ZimFormatException("title index $i out of range")
        return at(i)
    }
}

internal expect inline fun <T> zimLocked(lock: Any, block: () -> T): T

class ZimFile private constructor(private val src: ZimSource, private val codecs: ZimCodecs) {
    companion object {
        const val MAGIC = 72173914L
        /** Largest decoded cluster accepted (libzim writers use ~2 MB; old files ~1 MB). */
        const val MAX_CLUSTER = 48 * 1024 * 1024
        /** Longest path or title accepted in a directory entry. */
        const val MAX_STRING = 4096
        private const val MAX_MIME_TYPES = 1024
        private const val CACHE_CLUSTERS = 4
        private const val COPY_PIECE = 1024 * 1024
        private const val CACHE_BYTES = 32L * 1024 * 1024

        /** Opens and checks the header; throws [ZimFormatException] if it is not a usable ZIM file. */
        fun open(src: ZimSource, codecs: ZimCodecs = ZimCodecs.NONE): ZimFile = try {
            ZimFile(src, codecs)
        } catch (e: ZimFormatException) {
            throw e
        } catch (e: Exception) {
            throw ZimFormatException("cannot read: ${e.message ?: e::class.simpleName}")
        }
    }

    private val lock = Any()
    private val io = PagedReader(src)
    val size: Long = src.size
    val header: ZimHeader = readHeader()
    val mimeTypes: List<String> = readMimeTypes()
    /** Readable end of the data (the MD5 checksum follows it). */
    private val dataEnd: Long = header.checksumPos.takeIf { it in 80..size } ?: size

    /**
     * New namespace scheme (v6.1+): all user content in `C`, metadata in `M`, well-known entries in `W`,
     * indexes in `X`. Older files use `A` (articles), `I` (images), `-` (CSS/JS), `M`, `X`.
     */
    val newNamespaces: Boolean = header.major > 6 || (header.major == 6 && header.minor >= 1)
    val articleNamespace: Char get() = if (newNamespaces) 'C' else 'A'

    fun close() {
        runCatching { src.close() }
    }

    // ------------------------------------------------------------------ header and MIME list
    private fun readHeader(): ZimHeader {
        if (size < 80) throw ZimFormatException("file too small")
        val magic = io.u32(0)
        if (magic != MAGIC) throw ZimFormatException("not a ZIM file")
        val major = io.u16(4)
        val minor = io.u16(6)
        if (major !in 5..6) throw ZimFormatException("unsupported ZIM version $major.$minor")
        val entryCount = io.u32(24)
        val clusterCount = io.u32(28)
        if (entryCount > Int.MAX_VALUE || clusterCount > Int.MAX_VALUE) throw ZimFormatException("bad counts")
        val pathPtr = io.u64(32)
        val titlePtr = io.u64(40)
        val clusterPtr = io.u64(48)
        val mimePos = io.u64(56)
        val main = io.u32(64)
        val checksum = io.u64(72)
        if (!fits(pathPtr, entryCount * 8)) throw ZimFormatException("bad path pointer list")
        if (!fits(clusterPtr, clusterCount * 8)) throw ZimFormatException("bad cluster pointer list")
        if (mimePos < 80 || mimePos >= size) throw ZimFormatException("bad MIME list position")
        return ZimHeader(
            major, minor, io.bytes(8, 16), entryCount.toInt(), clusterCount.toInt(), pathPtr, titlePtr,
            clusterPtr, mimePos, if (main < entryCount) main.toInt() else -1, checksum,
        )
    }

    private fun fits(pos: Long, len: Long) = pos >= 0 && len >= 0 && pos <= size && len <= size - pos

    private fun readMimeTypes(): List<String> {
        val out = ArrayList<String>()
        var p = header.mimeListPos
        while (out.size < MAX_MIME_TYPES) {
            val (bytes, next) = io.cString(p, 256)
            if (bytes.isEmpty()) break
            out += bytes.decodeToString()
            p = next
        }
        return out
    }

    fun mimeType(e: ZimEntry): String = mimeTypes.getOrNull(e.mime) ?: "application/octet-stream"

    /** The 16-byte MD5 stored at the end of the file (not verified here), or 16 zeros when absent. */
    fun storedChecksum(): ByteArray = zimLocked(lock) {
        val p = header.checksumPos
        if (p >= 80 && fits(p, 16)) runCatching { io.bytes(p, 16) }.getOrDefault(ByteArray(16)) else ByteArray(16)
    }

    // ------------------------------------------------------------------ directory entries
    fun entry(index: Int): ZimEntry = zimLocked(lock) {
        if (index !in 0 until header.entryCount) throw ZimFormatException("entry $index out of range")
        direntAt(index, io.u64(header.pathPtrPos + 8L * index))
    }

    private fun direntAt(index: Int, off: Long): ZimEntry {
        if (off < 80 || !fits(off, 12)) throw ZimFormatException("bad directory entry offset")
        val mime = io.u16(off)
        val ns = io.u8(off + 3).toChar()
        val p: Long
        var kind = ZimEntryKind.CONTENT
        var cluster = -1
        var blob = -1
        var redirect = -1
        when (mime) {
            0xFFFF -> { kind = ZimEntryKind.REDIRECT; redirect = io.u32(off + 8).toIntOrMinus(); p = off + 12 }
            0xFFFE, 0xFFFD -> { kind = ZimEntryKind.OTHER; p = off + 8 } // link target / deleted (old files)
            else -> {
                if (!fits(off, 16)) throw ZimFormatException("truncated directory entry")
                cluster = io.u32(off + 8).toIntOrMinus(); blob = io.u32(off + 12).toIntOrMinus(); p = off + 16
            }
        }
        val (path, afterPath) = io.cString(p, MAX_STRING)
        val (title, _) = io.cString(afterPath, MAX_STRING)
        return ZimEntry(index, mime, ns, path.decodeToString(), title.decodeToString(), kind, cluster, blob, redirect)
    }

    private fun Long.toIntOrMinus(): Int = if (this in 0..Int.MAX_VALUE.toLong()) toInt() else -1

    /** Namespace byte and raw path bytes of entry [index] (for the binary search, without decoding). */
    private fun pathKey(index: Int): Pair<Int, ByteArray> {
        val off = io.u64(header.pathPtrPos + 8L * index)
        if (off < 80 || !fits(off, 12)) throw ZimFormatException("bad directory entry offset")
        val mime = io.u16(off)
        val p = off + when (mime) { 0xFFFF -> 12; 0xFFFE, 0xFFFD -> 8; else -> 16 }
        return io.u8(off + 3) to io.cString(p, MAX_STRING).first
    }

    /** Index of the entry [ns]/[path] (binary search on the path pointer list), or -1. */
    fun findIndex(ns: Char, path: String): Int = zimLocked(lock) {
        val key = path.encodeToByteArray()
        val lo = lowerBound(ns, path)
        if (lo < header.entryCount) {
            val (n, p) = pathKey(lo)
            if (n == (ns.code and 0xFF) && p.contentEquals(key)) return@zimLocked lo
        }
        -1
    }

    /** Index of the first entry at or after [ns]/[path] (entries are sorted by path). */
    fun lowerBound(ns: Char, path: String): Int = zimLocked(lock) {
        val key = path.encodeToByteArray()
        val nsb = ns.code and 0xFF
        var lo = 0
        var hi = header.entryCount
        while (lo < hi) {
            val mid = (lo + hi) ushr 1
            val (n, p) = pathKey(mid)
            val c = if (n != nsb) n.compareTo(nsb) else compareBytes(p, key)
            if (c < 0) lo = mid + 1 else hi = mid
        }
        lo
    }

    fun find(ns: Char, path: String): ZimEntry? = findIndex(ns, path).takeIf { it >= 0 }?.let { entry(it) }

    /** Follows redirects (at most 16 hops); null for a loop, a dangling redirect or a non-content entry. */
    fun resolve(e: ZimEntry): ZimEntry? {
        var cur = e
        repeat(16) {
            when (cur.kind) {
                ZimEntryKind.CONTENT -> return cur
                ZimEntryKind.OTHER -> return null
                ZimEntryKind.REDIRECT -> {
                    if (cur.redirect !in 0 until header.entryCount) return null
                    cur = entry(cur.redirect)
                }
            }
        }
        return null
    }

    /** The main page (header, or W/mainPage in new files), resolved. */
    fun mainEntry(): ZimEntry? {
        val e = if (header.mainPage >= 0) entry(header.mainPage) else find('W', "mainPage")
        return e?.let { resolve(it) }
    }

    /** M/<name> as text (Title, Language, Description, Creator, Publisher, Name, Date, Source, License…). */
    fun metadata(name: String): String? = runCatching {
        find('M', name)?.let { resolve(it) }?.let { content(it, 64 * 1024).decodeToString().trim() }
    }.getOrNull()?.takeIf { it.isNotEmpty() }

    // ------------------------------------------------------------------ clusters and blobs
    /** Bytes of a content entry (redirects are followed). Throws if larger than [maxBytes]. */
    fun content(e: ZimEntry, maxBytes: Int = MAX_CLUSTER): ByteArray = zimLocked(lock) {
        val c = resolve(e) ?: throw ZimFormatException("not a content entry: $e")
        when (val loc = blobLocation(c)) {
            is BlobLocation.InFile -> {
                if (loc.length > maxBytes) throw ZimFormatException("entry too large (${loc.length} bytes)")
                io.bytes(loc.pos, loc.length.toInt())
            }
            is BlobLocation.Decoded -> {
                if (loc.length > maxBytes) throw ZimFormatException("entry too large (${loc.length} bytes)")
                loc.data.copyOfRange(loc.start, loc.start + loc.length)
            }
        }
    }

    /**
     * Copies a content entry (redirects are followed) to [sink] in pieces of at most 1 MiB, so a big
     * file (a scanned PDF of hundreds of MB) never needs one big array. Other readers can use the file
     * between pieces. Returns its length. Throws if larger than [maxBytes].
     */
    fun copyContent(e: ZimEntry, maxBytes: Long, sink: (ByteArray, Int, Int) -> Unit): Long {
        val loc = zimLocked(lock) {
            val c = resolve(e) ?: throw ZimFormatException("not a content entry: $e")
            blobLocation(c)
        }
        return when (loc) {
            is BlobLocation.InFile -> {
                if (loc.length > maxBytes) throw ZimFormatException("entry too large (${loc.length} bytes)")
                var done = 0L
                while (done < loc.length) {
                    val n = minOf(COPY_PIECE.toLong(), loc.length - done).toInt()
                    val piece = zimLocked(lock) { io.bytes(loc.pos + done, n) }
                    sink(piece, 0, n)
                    done += n
                }
                loc.length
            }
            is BlobLocation.Decoded -> {
                if (loc.length > maxBytes) throw ZimFormatException("entry too large (${loc.length} bytes)")
                sink(loc.data, loc.start, loc.length)
                loc.length.toLong()
            }
        }
    }

    private sealed interface BlobLocation {
        class InFile(val pos: Long, val length: Long) : BlobLocation
        class Decoded(val data: ByteArray, val start: Int, val length: Int) : BlobLocation
    }

    private fun clusterOffset(n: Int): Long {
        if (n !in 0 until header.clusterCount) throw ZimFormatException("cluster $n out of range")
        val off = io.u64(header.clusterPtrPos + 8L * n)
        if (off < 80 || off >= dataEnd) throw ZimFormatException("bad cluster offset")
        return off
    }

    private fun clusterEnd(n: Int, off: Long): Long {
        if (n + 1 < header.clusterCount) {
            val next = io.u64(header.clusterPtrPos + 8L * (n + 1))
            if (next in (off + 1)..dataEnd) return next
        }
        return dataEnd
    }

    private fun blobLocation(e: ZimEntry): BlobLocation {
        val off = clusterOffset(e.cluster)
        val end = clusterEnd(e.cluster, off)
        val info = io.u8(off)
        val compression = info and 0x0F
        val w = if (info and 0x10 != 0) 8 else 4
        if (compression == ZimCompression.DEFAULT || compression == ZimCompression.NONE) {
            val base = off + 1
            fun offsetAt(i: Long): Long {
                val p = base + w * i
                if (!fits(p, w.toLong()) || p + w > end) throw ZimFormatException("truncated cluster")
                return if (w == 8) io.u64(p) else io.u32(p)
            }
            val first = offsetAt(0)
            if (first < w || first % w != 0L || first > end - base) throw ZimFormatException("bad cluster offsets")
            val blobs = first / w - 1
            if (e.blob < 0 || e.blob >= blobs) throw ZimFormatException("blob ${e.blob} out of range")
            val a = offsetAt(e.blob.toLong())
            val b = offsetAt(e.blob + 1L)
            if (a < first || b < a || b > end - base) throw ZimFormatException("bad blob range")
            return BlobLocation.InFile(base + a, b - a)
        }
        val d = decodedCluster(e.cluster, compression, w, off, end)
        val blobs = d.offsets.size - 1
        if (e.blob < 0 || e.blob >= blobs) throw ZimFormatException("blob ${e.blob} out of range")
        val a = d.offsets[e.blob]
        return BlobLocation.Decoded(d.data, a, d.offsets[e.blob + 1] - a)
    }

    private class DecodedCluster(val data: ByteArray, val offsets: IntArray)
    private val clusterCache = ArrayList<Pair<Int, DecodedCluster>>()

    private fun decodedCluster(n: Int, compression: Int, w: Int, off: Long, end: Long): DecodedCluster {
        val hit = clusterCache.indexOfFirst { it.first == n }
        if (hit >= 0) {
            val c = clusterCache.removeAt(hit)
            clusterCache.add(c)
            return c.second
        }
        val raw = RangeStream(src, off + 1, end)
        val s = codecs.open(compression, raw) ?: throw ZimFormatException("unsupported cluster compression $compression")
        val decoded = try {
            val head = ByteArray(w)
            readExactly(s, head, 0, w)
            val first = le(head, 0, w)
            if (first < w || first % w != 0L || first > MAX_CLUSTER) throw ZimFormatException("bad cluster offsets")
            val table = head.copyOf(first.toInt())
            readExactly(s, table, w, first.toInt() - w)
            val count = (first / w).toInt()
            val offsets = IntArray(count)
            var prev = first
            for (i in 0 until count) {
                val v = le(table, i * w, w)
                if (v < prev || v > MAX_CLUSTER) throw ZimFormatException(if (v > MAX_CLUSTER) "cluster too large" else "bad cluster offsets")
                offsets[i] = v.toInt()
                prev = v
            }
            val total = offsets[count - 1]
            val data = table.copyOf(total)
            readExactly(s, data, table.size, total - table.size)
            DecodedCluster(data, offsets)
        } finally {
            s.close()
        }
        clusterCache.add(n to decoded)
        while (clusterCache.size > CACHE_CLUSTERS || (clusterCache.size > 1 && clusterCache.sumOf { it.second.data.size.toLong() } > CACHE_BYTES)) {
            clusterCache.removeAt(0)
        }
        return decoded
    }

    private fun le(b: ByteArray, at: Int, w: Int): Long {
        var v = 0L
        for (i in w - 1 downTo 0) v = (v shl 8) or (b[at + i].toLong() and 0xFF)
        if (v < 0) throw ZimFormatException("bad offset")
        return v
    }

    private fun readExactly(s: ZimStream, buf: ByteArray, off: Int, len: Int) {
        var done = 0
        var stalls = 0
        while (done < len) {
            val r = s.read(buf, off + done, len - done)
            when {
                r < 0 -> throw ZimFormatException("truncated cluster")
                r == 0 -> if (++stalls > 1000) throw ZimFormatException("decoder stalled")
                else -> done += r
            }
        }
    }

    // ------------------------------------------------------------------ title index
    /** Title-ordered entry list: X/listing/titleOrdered/v1, else the legacy list (header), else null. */
    fun titleIndex(): ZimTitleIndex? = zimLocked(lock) {
        listingV1() ?: legacyTitleIndex()
    }

    private fun listingV1(): ZimTitleIndex? {
        val e = find('X', "listing/titleOrdered/v1")?.let { resolve(it) } ?: return null
        return when (val loc = blobLocation(e)) {
            is BlobLocation.InFile -> {
                val n = (loc.length / 4).coerceAtMost(header.entryCount.toLong()).toInt()
                ZimTitleIndex(n, true) { i -> zimLocked(lock) { io.u32(loc.pos + 4L * i).toIntOrMinus() } }
            }
            is BlobLocation.Decoded -> {
                val n = (loc.length / 4).coerceAtMost(header.entryCount)
                ZimTitleIndex(n, true) { i -> le(loc.data, loc.start + 4 * i, 4).toIntOrMinus() }
            }
        }
    }

    /** Old files: a list of every entry sorted by namespace then title; keep the article namespace. */
    private fun legacyTitleIndex(): ZimTitleIndex? {
        val pos = header.titlePtrPos
        val n = header.entryCount
        if (pos == -1L || pos < 80 || !fits(pos, n * 4L)) return null
        fun idx(i: Int) = io.u32(pos + 4L * i).toIntOrMinus()
        fun nsAt(i: Int): Int = idx(i).takeIf { it in 0 until n }?.let { io.u8(io.u64(header.pathPtrPos + 8L * it) + 3) } ?: -1
        val want = articleNamespace.code
        var lo = 0
        var hi = n
        while (lo < hi) { val m = (lo + hi) ushr 1; if (nsAt(m) < want) lo = m + 1 else hi = m }
        val start = lo
        hi = n
        while (lo < hi) { val m = (lo + hi) ushr 1; if (nsAt(m) <= want) lo = m + 1 else hi = m }
        val count = lo - start
        if (count <= 0) return null
        return ZimTitleIndex(count, false) { i -> zimLocked(lock) { idx(start + i) } }
    }
}

/** Unsigned lexicographic byte comparison (the order of the ZIM pointer lists). */
internal fun compareBytes(a: ByteArray, b: ByteArray): Int {
    val n = minOf(a.size, b.size)
    for (i in 0 until n) {
        val x = a[i].toInt() and 0xFF
        val y = b[i].toInt() and 0xFF
        if (x != y) return x - y
    }
    return a.size - b.size
}

/** Bytes [start, end) of the source as a stream (compressed cluster input). */
private class RangeStream(private val src: ZimSource, start: Long, private val end: Long) : ZimStream {
    private var pos = start
    override fun read(buf: ByteArray, off: Int, len: Int): Int {
        if (pos >= end) return -1
        val n = minOf(len.toLong(), end - pos).toInt()
        val r = src.readAt(pos, buf, off, n)
        if (r > 0) pos += r
        return if (r == 0) -1 else r
    }
}

/** Little-endian reads through an LRU page cache (positional reads only; never the whole file). */
internal class PagedReader(private val src: ZimSource, private val pageSize: Int = 32 * 1024, private val maxPages: Int = 48) {
    private val size = src.size
    private val pages = LinkedHashMap<Long, ByteArray>()

    private fun page(n: Long): ByteArray {
        pages.remove(n)?.let { pages[n] = it; return it }
        val start = n * pageSize
        if (start >= size || start < 0) throw ZimFormatException("read past the end of the file")
        val len = minOf(pageSize.toLong(), size - start).toInt()
        val b = ByteArray(len)
        readFully(start, b, 0, len)
        if (pages.size >= maxPages) pages.remove(pages.keys.first())
        pages[n] = b
        return b
    }

    fun readFully(pos: Long, buf: ByteArray, off: Int, len: Int) {
        var done = 0
        while (done < len) {
            val r = src.readAt(pos + done, buf, off + done, len - done)
            if (r <= 0) throw ZimFormatException("unexpected end of file")
            done += r
        }
    }

    fun bytes(pos: Long, len: Int): ByteArray {
        if (pos < 0 || len < 0 || pos > size - len) throw ZimFormatException("read out of bounds")
        val out = ByteArray(len)
        if (len > pageSize * 2) { readFully(pos, out, 0, len); return out }
        var done = 0
        while (done < len) {
            val p = pos + done
            val pg = page(p / pageSize)
            val inPage = (p % pageSize).toInt()
            val n = minOf(len - done, pg.size - inPage)
            if (n <= 0) throw ZimFormatException("read out of bounds")
            pg.copyInto(out, done, inPage, inPage + n)
            done += n
        }
        return out
    }

    fun u8(pos: Long): Int {
        if (pos < 0 || pos >= size) throw ZimFormatException("read out of bounds")
        val pg = page(pos / pageSize)
        return pg[(pos % pageSize).toInt()].toInt() and 0xFF
    }

    private fun le(pos: Long, w: Int): Long {
        val b = bytes(pos, w)
        var v = 0L
        for (i in w - 1 downTo 0) v = (v shl 8) or (b[i].toLong() and 0xFF)
        return v
    }

    fun u16(pos: Long): Int = le(pos, 2).toInt()
    fun u32(pos: Long): Long = le(pos, 4)
    /** Values above Long.MAX_VALUE (e.g. 0xFFFF…FF "absent") come back as -1. */
    fun u64(pos: Long): Long = le(pos, 8).let { if (it < 0) -1 else it }

    /** Zero-terminated string at [pos] (at most [max] bytes) and the position after its terminator. */
    fun cString(pos: Long, max: Int): Pair<ByteArray, Long> {
        var out = ByteArray(64)
        var n = 0
        var p = pos
        while (true) {
            if (p < 0 || p >= size) throw ZimFormatException("unterminated string")
            val pg = page(p / pageSize)
            val from = (p % pageSize).toInt()
            var i = from
            while (i < pg.size && pg[i] != 0.toByte()) i++
            val chunk = i - from
            if (n + chunk > max) throw ZimFormatException("string too long")
            if (n + chunk > out.size) out = out.copyOf(maxOf(out.size * 2, n + chunk))
            pg.copyInto(out, n, from, i)
            n += chunk
            if (i < pg.size) return out.copyOf(n) to (p + chunk + 1)
            p += chunk
        }
    }
}
