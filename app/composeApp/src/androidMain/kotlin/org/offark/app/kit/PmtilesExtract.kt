package org.offark.app.kit

import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.zip.GZIPInputStream
import java.util.zip.GZIPOutputStream
import kotlin.math.PI
import kotlin.math.floor
import kotlin.math.ln
import kotlin.math.tan

/*
 * PMTiles v3 (https://github.com/protomaps/PMTiles/blob/main/spec/v3/spec.md) extract on the phone:
 * the same job as `pmtiles extract <planet> out.pmtiles --bbox --maxzoom` (go-pmtiles, BSD-3-Clause;
 * this is an independent implementation of the public spec, following the same steps):
 *   1. read the header and the root directory of the planet build (HTTP range requests);
 *   2. turn the bbox into sorted ranges of tile ids (Hilbert order) for zoom minzoom..maxzoom;
 *   3. walk the root and the leaf directories that intersect those ranges (leaf fetches coalesced);
 *   4. keep the matching tile entries (run-length entries trimmed), re-encode their offsets so the
 *      new tile data is contiguous and clustered, deduplicating repeated tiles (oceans);
 *   5. build the new root + leaf directories (root <= 16 KiB) and the header;
 *   6. stream the tile data with coalesced range requests, in output order, so the file is written
 *      sequentially and can be resumed at any byte: the plan is deterministic for a given build.
 */

/** Byte ranges of a source archive (HTTP or a local file). */
interface RangeSource {
    fun read(offset: Long, length: Int): ByteArray
    /** Exactly [length] bytes from [offset]. */
    fun stream(offset: Long, length: Long): InputStream
}

class HttpRangeSource(private val http: KitHttp, val url: String) : RangeSource {
    /** Bytes requested, gaps included (for the report). */
    @Volatile var transferred = 0L; private set
    @Volatile var requests = 0; private set

    override fun read(offset: Long, length: Int): ByteArray {
        requests++; transferred += length
        return http.range(url, offset, length)
    }

    override fun stream(offset: Long, length: Long): InputStream {
        requests++; transferred += length
        val r = http.open(url, offset, offset + length - 1)
        if (r.code != 206 || r.rangeStart != offset) { r.close(); throw IOException("range not honoured by $url") }
        return object : java.io.FilterInputStream(r.body) {
            override fun close() = r.close()
        }
    }
}

class FileRangeSource(private val file: java.io.File) : RangeSource {
    override fun read(offset: Long, length: Int): ByteArray = RandomAccessFile(file, "r").use { f ->
        ByteArray(length).also { f.seek(offset); f.readFully(it) }
    }

    override fun stream(offset: Long, length: Long): InputStream {
        val f = RandomAccessFile(file, "r")
        f.seek(offset)
        var left = length
        return object : InputStream() {
            override fun read(): Int = if (left <= 0) -1 else f.read().also { if (it >= 0) left-- }
            override fun read(b: ByteArray, off: Int, len: Int): Int {
                if (left <= 0) return -1
                val n = f.read(b, off, minOf(len.toLong(), left).toInt())
                if (n > 0) left -= n
                return n
            }
            override fun close() = f.close()
        }
    }
}

object Pmtiles3 {
    const val HEADER_LEN = 127
    const val ROOT_MAX = 16384
    const val COMPRESSION_NONE = 1
    const val COMPRESSION_GZIP = 2

    class Header(
        var rootOffset: Long, var rootLength: Long,
        var metadataOffset: Long, var metadataLength: Long,
        var leafOffset: Long, var leafLength: Long,
        var tileDataOffset: Long, var tileDataLength: Long,
        var addressedTiles: Long, var tileEntries: Long, var tileContents: Long,
        var clustered: Boolean,
        var internalCompression: Int, var tileCompression: Int, var tileType: Int,
        var minZoom: Int, var maxZoom: Int,
        var minLonE7: Int, var minLatE7: Int, var maxLonE7: Int, var maxLatE7: Int,
        var centerZoom: Int, var centerLonE7: Int, var centerLatE7: Int,
    )

    fun parseHeader(b: ByteArray): Header {
        if (b.size < HEADER_LEN || String(b, 0, 7, Charsets.US_ASCII) != "PMTiles") throw IOException("not a PMTiles archive")
        if (b[7].toInt() != 3) throw IOException("PMTiles version ${b[7]} (only v3)")
        val bb = ByteBuffer.wrap(b).order(ByteOrder.LITTLE_ENDIAN)
        return Header(
            bb.getLong(8), bb.getLong(16), bb.getLong(24), bb.getLong(32), bb.getLong(40), bb.getLong(48),
            bb.getLong(56), bb.getLong(64), bb.getLong(72), bb.getLong(80), bb.getLong(88),
            b[96].toInt() == 1, b[97].toInt() and 0xff, b[98].toInt() and 0xff, b[99].toInt() and 0xff,
            b[100].toInt() and 0xff, b[101].toInt() and 0xff,
            bb.getInt(102), bb.getInt(106), bb.getInt(110), bb.getInt(114),
            b[118].toInt() and 0xff, bb.getInt(119), bb.getInt(123),
        )
    }

    fun serializeHeader(h: Header): ByteArray {
        val bb = ByteBuffer.allocate(HEADER_LEN).order(ByteOrder.LITTLE_ENDIAN)
        bb.put("PMTiles".toByteArray(Charsets.US_ASCII)); bb.put(3)
        for (v in longArrayOf(h.rootOffset, h.rootLength, h.metadataOffset, h.metadataLength, h.leafOffset, h.leafLength,
            h.tileDataOffset, h.tileDataLength, h.addressedTiles, h.tileEntries, h.tileContents)) bb.putLong(v)
        bb.put((if (h.clustered) 1 else 0).toByte()); bb.put(h.internalCompression.toByte()); bb.put(h.tileCompression.toByte())
        bb.put(h.tileType.toByte()); bb.put(h.minZoom.toByte()); bb.put(h.maxZoom.toByte())
        bb.putInt(h.minLonE7); bb.putInt(h.minLatE7); bb.putInt(h.maxLonE7); bb.putInt(h.maxLatE7)
        bb.put(h.centerZoom.toByte()); bb.putInt(h.centerLonE7); bb.putInt(h.centerLatE7)
        return bb.array()
    }

    /** Number of tiles in zooms 0..z-1: the first tile id of zoom z. */
    fun baseId(z: Int): Long = ((1L shl (2 * z)) - 1) / 3

    fun zxyToId(z: Int, x: Long, y: Long): Long {
        val n = 1L shl z
        require(z in 0..26 && x in 0 until n && y in 0 until n) { "bad tile $z/$x/$y" }
        var xx = x; var yy = y; var d = 0L
        var s = n / 2
        while (s > 0) {
            val rx = if (xx and s > 0) 1L else 0L
            val ry = if (yy and s > 0) 1L else 0L
            d += s * s * ((3 * rx) xor ry)
            if (ry == 0L) {
                if (rx == 1L) { xx = s - 1 - xx; yy = s - 1 - yy }
                val t = xx; xx = yy; yy = t
            }
            s /= 2
        }
        return baseId(z) + d
    }

    /** Inverse of [zxyToId]: (z, x, y). */
    fun idToZxy(id: Long): Triple<Int, Long, Long> {
        var z = 0
        while (baseId(z + 1) <= id) z++
        val pos = id - baseId(z)
        val n = 1L shl z
        var t = pos; var x = 0L; var y = 0L; var s = 1L
        while (s < n) {
            val rx = (t shr 1) and 1L
            val ry = (t xor rx) and 1L
            if (ry == 0L) {
                if (rx == 1L) { x = s - 1 - x; y = s - 1 - y }
                val tmp = x; x = y; y = tmp
            }
            x += s * rx; y += s * ry
            t = t shr 2; s *= 2
        }
        return Triple(z, x, y)
    }

    fun decompress(b: ByteArray, compression: Int): ByteArray = when (compression) {
        0, COMPRESSION_NONE -> b
        COMPRESSION_GZIP -> GZIPInputStream(b.inputStream()).use { it.readBytes() }
        else -> throw IOException("PMTiles internal compression $compression not supported (gzip only)")
    }

    fun compress(b: ByteArray, compression: Int): ByteArray = when (compression) {
        0, COMPRESSION_NONE -> b
        COMPRESSION_GZIP -> ByteArrayOutputStream(b.size / 2 + 64).also { o -> GZIPOutputStream(o).use { it.write(b) } }.toByteArray()
        else -> throw IOException("PMTiles internal compression $compression not supported (gzip only)")
    }

    private fun putVarint(o: ByteArrayOutputStream, v0: Long) {
        var v = v0
        while (v and 0x7fL.inv() != 0L) { o.write(((v and 0x7f) or 0x80).toInt()); v = v ushr 7 }
        o.write(v.toInt())
    }

    private class VarintReader(val b: ByteArray) {
        var p = 0
        fun next(): Long {
            var r = 0L; var shift = 0
            while (true) {
                if (p >= b.size) throw IOException("truncated PMTiles directory")
                val c = b[p++].toInt() and 0xff
                r = r or ((c and 0x7f).toLong() shl shift)
                if (c and 0x80 == 0) return r
                shift += 7
                if (shift > 63) throw IOException("bad varint in PMTiles directory")
            }
        }
    }

    /** Decodes an (uncompressed) directory. */
    fun decodeDirectory(b: ByteArray): Entries {
        val r = VarintReader(b)
        val n = r.next().toInt()
        val e = Entries(n)
        var last = 0L
        for (i in 0 until n) { last += r.next(); e.ids[i] = last }
        for (i in 0 until n) e.runs[i] = r.next().toInt()
        for (i in 0 until n) e.lengths[i] = r.next().toInt()
        for (i in 0 until n) {
            val v = r.next()
            e.offsets[i] = if (v == 0L && i > 0) e.offsets[i - 1] + e.lengths[i - 1] else v - 1
        }
        e.size = n
        return e
    }

    fun encodeDirectory(e: Entries, from: Int = 0, to: Int = e.size): ByteArray {
        val o = ByteArrayOutputStream((to - from) * 6 + 8)
        putVarint(o, (to - from).toLong())
        var last = 0L
        for (i in from until to) { putVarint(o, e.ids[i] - last); last = e.ids[i] }
        for (i in from until to) putVarint(o, e.runs[i].toLong())
        for (i in from until to) putVarint(o, e.lengths[i].toLong())
        for (i in from until to) {
            if (i > from && e.offsets[i] == e.offsets[i - 1] + e.lengths[i - 1]) putVarint(o, 0)
            else putVarint(o, e.offsets[i] + 1)
        }
        return o.toByteArray()
    }

    /** Root + leaf directories like go-pmtiles' BuildDirectories (root fits in [rootMax] bytes). */
    fun buildDirectories(e: Entries, compression: Int, rootMax: Int = ROOT_MAX - HEADER_LEN): Pair<ByteArray, ByteArray> {
        if (e.size < 16384) {
            val root = compress(encodeDirectory(e), compression)
            if (root.size <= rootMax) return root to ByteArray(0)
        }
        var leafSize = maxOf(4096f, e.size / 3500f)
        while (true) {
            val leaves = ByteArrayOutputStream()
            val rootEntries = Entries(e.size / leafSize.toInt() + 1)
            var i = 0
            while (i < e.size) {
                val end = minOf(i + leafSize.toInt(), e.size)
                val leaf = compress(encodeDirectory(e, i, end), compression)
                rootEntries.add(e.ids[i], leaves.size().toLong(), leaf.size, 0)
                leaves.write(leaf)
                i = end
            }
            val root = compress(encodeDirectory(rootEntries), compression)
            if (root.size <= rootMax) return root to leaves.toByteArray()
            leafSize *= 1.2f
        }
    }

    /** Directory entries in primitive arrays (a country is ~10^6 entries). */
    class Entries(capacity: Int = 1024) {
        var ids = LongArray(maxOf(capacity, 1)); var offsets = LongArray(maxOf(capacity, 1))
        var lengths = IntArray(maxOf(capacity, 1)); var runs = IntArray(maxOf(capacity, 1))
        var size = 0

        fun add(id: Long, offset: Long, length: Int, run: Int) {
            if (size == ids.size) {
                val n = ids.size * 2
                ids = ids.copyOf(n); offsets = offsets.copyOf(n); lengths = lengths.copyOf(n); runs = runs.copyOf(n)
            }
            ids[size] = id; offsets[size] = offset; lengths[size] = length; runs[size] = run; size++
        }

        /** Entry index containing tile [id] (binary search like the spec's findTile), -1 if none. */
        fun find(id: Long): Int {
            var lo = 0; var hi = size - 1
            while (lo <= hi) {
                val m = (lo + hi) ushr 1
                val c = ids[m].compareTo(id)
                if (c < 0) lo = m + 1 else if (c > 0) hi = m - 1 else return m
            }
            if (hi >= 0) {
                if (runs[hi] == 0) return hi
                if (id - ids[hi] < runs[hi]) return hi
            }
            return -1
        }
    }
}

/** Sorted, disjoint ranges of tile ids [start, end). */
class TileRanges private constructor(private val starts: LongArray, private val ends: LongArray) {
    val count: Long get() = starts.indices.sumOf { ends[it] - starts[it] }
    val size: Int get() = starts.size

    fun contains(id: Long): Boolean {
        val i = indexAtOrBefore(id)
        return i >= 0 && id < ends[i]
    }

    fun intersects(a: Long, b: Long): Boolean {
        val i = indexAtOrBefore(a)
        if (i >= 0 && ends[i] > a) return true
        val j = i + 1
        return j < starts.size && starts[j] < b
    }

    /** Calls [f] with each [s, e) = [a, b) ∩ ranges, in order. */
    inline fun forEachOverlap(a: Long, b: Long, f: (Long, Long) -> Unit) {
        var i = indexAtOrBeforePublic(a).coerceAtLeast(0)
        while (i < sizeInternal && startAt(i) < b) {
            val s = maxOf(a, startAt(i)); val e = minOf(b, endAt(i))
            if (s < e) f(s, e)
            i++
        }
    }

    @PublishedApi internal val sizeInternal get() = starts.size
    @PublishedApi internal fun startAt(i: Int) = starts[i]
    @PublishedApi internal fun endAt(i: Int) = ends[i]
    @PublishedApi internal fun indexAtOrBeforePublic(id: Long) = indexAtOrBefore(id)

    private fun indexAtOrBefore(id: Long): Int {
        var lo = 0; var hi = starts.size - 1; var r = -1
        while (lo <= hi) {
            val m = (lo + hi) ushr 1
            if (starts[m] <= id) { r = m; lo = m + 1 } else hi = m - 1
        }
        return r
    }

    companion object {
        private const val MAX_LAT = 85.0511287798066

        fun all(minZ: Int, maxZ: Int) = TileRanges(longArrayOf(Pmtiles3.baseId(minZ)), longArrayOf(Pmtiles3.baseId(maxZ + 1)))

        fun lonToX(lon: Double, z: Int): Long = floor((lon + 180.0) / 360.0 * (1L shl z)).toLong().coerceIn(0, (1L shl z) - 1)

        fun latToY(lat: Double, z: Int): Long {
            val r = lat.coerceIn(-MAX_LAT, MAX_LAT) * PI / 180
            val y = (1.0 - ln(tan(r) + 1 / kotlin.math.cos(r)) / PI) / 2.0
            return floor(y * (1L shl z)).toLong().coerceIn(0, (1L shl z) - 1)
        }

        /**
         * Tiles of zoom [minZ]..[maxZ] that cover the bbox (west, south, east, north). The cover at
         * maxzoom plus all its parents, as go-pmtiles does (a parent cover is the cover at its zoom).
         * Quadtree walk: a tile fully inside contributes one contiguous id range per deeper zoom
         * (Hilbert children of position h at zoom z are 4h..4h+3 at zoom z+1).
         */
        fun bbox(w: Double, s: Double, e: Double, n: Double, minZ: Int, maxZ: Int): TileRanges {
            require(w < e && s < n) { "bad bbox" }
            val x0 = lonToX(w, maxZ); val x1 = lonToX(e, maxZ)
            val y0 = latToY(n, maxZ); val y1 = latToY(s, maxZ)
            val st = ArrayList<LongArray>()
            fun visit(z: Int, x: Long, y: Long) {
                val k = maxZ - z
                val ax = x shl k; val bx = ((x + 1) shl k) - 1
                val ay = y shl k; val by = ((y + 1) shl k) - 1
                if (bx < x0 || ax > x1 || by < y0 || ay > y1) return
                val h = Pmtiles3.zxyToId(z, x, y) - Pmtiles3.baseId(z)
                if (ax >= x0 && bx <= x1 && ay >= y0 && by <= y1) {
                    for (zz in maxOf(z, minZ)..maxZ) {
                        val kk = 2 * (zz - z)
                        st += longArrayOf(Pmtiles3.baseId(zz) + (h shl kk), Pmtiles3.baseId(zz) + ((h + 1) shl kk))
                    }
                    return
                }
                if (z >= minZ) st += longArrayOf(Pmtiles3.baseId(z) + h, Pmtiles3.baseId(z) + h + 1)
                if (z < maxZ) for (dy in 0..1) for (dx in 0..1) visit(z + 1, 2 * x + dx, 2 * y + dy)
            }
            visit(0, 0, 0)
            st.sortBy { it[0] }
            val ss = ArrayList<Long>(); val ee = ArrayList<Long>()
            for (r in st) {
                if (ss.isNotEmpty() && r[0] <= ee.last()) { if (r[1] > ee.last()) ee[ee.lastIndex] = r[1] }
                else { ss += r[0]; ee += r[1] }
            }
            return TileRanges(ss.toLongArray(), ee.toLongArray())
        }
    }
}

class PmtilesTooLargeException(val tiles: Long) : IOException("zone too large: $tiles tiles; use a lower maxzoom or a smaller zone")

/** A planned extract: everything needed to write the file, in order, from any byte. */
class PmtilesExtractPlan internal constructor(
    /** Header + root directory + metadata + leaf directories. */
    val prefix: ByteArray,
    /** Merged tile data copies, in output order: absolute source offset, length (output offsets are contiguous). */
    private val partSrc: LongArray,
    private val partLen: LongArray,
    val partCount: Int,
    val tileDataLength: Long,
    val header: Pmtiles3.Header,
    /** Tiles the bbox covers (zoom min..max), and entries/tiles actually present. */
    val regionTiles: Long,
    val sourceRequests: Int,
) {
    val totalSize: Long get() = prefix.size + tileDataLength
    val minZoom: Int get() = header.minZoom
    val maxZoom: Int get() = header.maxZoom

    /**
     * Writes the archive to [out], which is positioned at byte [from] of the output (0 = new file;
     * > 0 = resume after a pause or an error). Tile data is streamed with coalesced range requests
     * (gaps up to [gap] bytes are read and dropped; at most [maxChunk] bytes per request).
     * [progress] receives the output position. Throws on I/O errors: call again from the new position.
     */
    fun write(
        src: RangeSource, out: OutputStream, from: Long,
        gap: Long = 256L * 1024, maxChunk: Long = 64L * 1024 * 1024,
        cancelled: () -> Boolean = { false }, progress: (Long) -> Unit = {},
    ) {
        var pos = from
        if (pos < prefix.size) { out.write(prefix, pos.toInt(), prefix.size - pos.toInt()); pos = prefix.size.toLong(); progress(pos) }
        val base = prefix.size.toLong()
        val buf = ByteArray(256 * 1024)
        var i = 0
        var dst = 0L
        while (i < partCount) {
            // One request: parts i..j-1 (source offsets increasing, small gaps).
            var j = i + 1
            var srcEnd = partSrc[i] + partLen[i]
            while (j < partCount && partSrc[j] >= srcEnd && partSrc[j] - srcEnd <= gap && partSrc[j] + partLen[j] - partSrc[i] <= maxChunk) {
                srcEnd = partSrc[j] + partLen[j]; j++
            }
            var chunkDstEnd = dst
            for (k in i until j) chunkDstEnd += partLen[k]
            if (base + chunkDstEnd <= pos) { dst = chunkDstEnd; i = j; continue }
            src.stream(partSrc[i], srcEnd - partSrc[i]).use { input ->
                var cursor = partSrc[i]
                for (k in i until j) {
                    KitHttp.skipFully(input, partSrc[k] - cursor)
                    var left = partLen[k]
                    var at = base + dst
                    while (left > 0) {
                        if (cancelled()) throw java.util.concurrent.CancellationException("cancelled")
                        val n = input.read(buf, 0, minOf(buf.size.toLong(), left).toInt())
                        if (n < 0) throw IOException("source ended early")
                        // Bytes before `pos` are already in the file (resume): skip them.
                        val skip = (pos - at).coerceIn(0, n.toLong()).toInt()
                        if (n > skip) { out.write(buf, skip, n - skip); pos += n - skip; progress(pos) }
                        at += n; left -= n
                    }
                    cursor = partSrc[k] + partLen[k]
                    dst += partLen[k]
                }
            }
            i = j
        }
        out.flush()
    }

    companion object {
        /**
         * Plans an extract of [src] for [bbox] (west, south, east, north; null = whole world) and
         * zooms [minZoom]..[maxZoom] (clamped to the source). Reads only the header, the root and
         * the leaf directories that intersect the region. [maxTiles] guards phone memory.
         */
        fun plan(
            src: RangeSource, bbox: List<Double>?, minZoom: Int = 0, maxZoom: Int,
            maxTiles: Long = KitSizes.PHONE_MAX_TILES, leafGap: Long = 64L * 1024, cancelled: () -> Boolean = { false },
        ): PmtilesExtractPlan {
            var requests = 0
            fun read(o: Long, l: Int): ByteArray { requests++; return src.read(o, l) }
            val h = Pmtiles3.parseHeader(read(0, Pmtiles3.HEADER_LEN))
            if (!h.clustered) throw IOException("source archive must be clustered")
            val minZ = maxOf(h.minZoom, minZoom)
            val maxZ = minOf(h.maxZoom, maxZoom)
            if (minZ > maxZ) throw IOException("zoom $minZoom-$maxZoom outside the source (${h.minZoom}-${h.maxZoom})")
            val ranges = if (bbox == null) TileRanges.all(minZ, maxZ) else TileRanges.bbox(bbox[0], bbox[1], bbox[2], bbox[3], minZ, maxZ)
            val regionTiles = ranges.count
            if (regionTiles > maxTiles) throw PmtilesTooLargeException(regionTiles)
            val lastTile = Pmtiles3.baseId(maxZ + 1)
            val ic = h.internalCompression

            val tiles = Pmtiles3.Entries(4096)
            fun collect(dir: Pmtiles3.Entries) {
                // Leaves to fetch, coalesced into a few requests.
                val need = ArrayList<Int>()
                for (i in 0 until dir.size) if (dir.runs[i] == 0) {
                    val end = if (i + 1 < dir.size) dir.ids[i + 1] else lastTile
                    if (ranges.intersects(dir.ids[i], end)) need += i
                }
                val leafBytes = HashMap<Int, ByteArray>()
                var a = 0
                while (a < need.size) {
                    if (cancelled()) throw java.util.concurrent.CancellationException("cancelled")
                    var b = a + 1
                    val start = dir.offsets[need[a]]
                    var end = start + dir.lengths[need[a]]
                    while (b < need.size && dir.offsets[need[b]] >= end && dir.offsets[need[b]] - end <= leafGap &&
                        dir.offsets[need[b]] + dir.lengths[need[b]] - start <= 16L * 1024 * 1024) {
                        end = dir.offsets[need[b]] + dir.lengths[need[b]]; b++
                    }
                    val chunk = read(h.leafOffset + start, (end - start).toInt())
                    for (k in a until b) {
                        val o = (dir.offsets[need[k]] - start).toInt()
                        leafBytes[need[k]] = chunk.copyOfRange(o, o + dir.lengths[need[k]])
                    }
                    a = b
                }
                for (i in 0 until dir.size) {
                    if (dir.runs[i] == 0) {
                        val lb = leafBytes.remove(i) ?: continue
                        collect(Pmtiles3.decodeDirectory(Pmtiles3.decompress(lb, ic)))
                    } else {
                        val id = dir.ids[i]
                        ranges.forEachOverlap(id, id + dir.runs[i]) { s, e -> tiles.add(s, dir.offsets[i], dir.lengths[i], (e - s).toInt()) }
                    }
                }
            }
            collect(Pmtiles3.decodeDirectory(Pmtiles3.decompress(read(h.rootOffset, h.rootLength.toInt()), ic)))
            val metadata = if (h.metadataLength > 0) read(h.metadataOffset, h.metadataLength.toInt()) else ByteArray(0)

            // Re-encode offsets: contiguous new tile data in tile id order, repeated tiles stored once.
            // Source offsets seen in increasing order are kept in sorted arrays (binary search); the few
            // out of order (a repeated tile first stored outside the region) in a map.
            var monoSrc = LongArray(1024); var monoDst = LongArray(1024); var mono = 0
            val other = HashMap<Long, Long>()
            var maxSrc = -1L
            val pSrc = ArrayList<Long>(); val pLen = ArrayList<Long>()
            var dstOffset = 0L
            var addressed = 0L
            for (i in 0 until tiles.size) {
                val so = tiles.offsets[i]
                var dst = -1L
                if (so <= maxSrc) {
                    var lo = 0; var hi = mono - 1
                    while (lo <= hi) {
                        val m = (lo + hi) ushr 1
                        if (monoSrc[m] < so) lo = m + 1 else if (monoSrc[m] > so) hi = m - 1 else { dst = monoDst[m]; break }
                    }
                    if (dst < 0) dst = other[so] ?: -1L
                }
                if (dst < 0) {
                    dst = dstOffset
                    if (so > maxSrc) {
                        if (mono == monoSrc.size) { monoSrc = monoSrc.copyOf(mono * 2); monoDst = monoDst.copyOf(mono * 2) }
                        monoSrc[mono] = so; monoDst[mono] = dst; mono++; maxSrc = so
                    } else other[so] = dst
                    val len = tiles.lengths[i].toLong()
                    if (pSrc.isNotEmpty() && pSrc.last() + pLen.last() == so) pLen[pLen.lastIndex] = pLen.last() + len
                    else { pSrc += so; pLen += len }
                    dstOffset += len
                }
                tiles.offsets[i] = dst
                addressed += tiles.runs[i]
            }
            val contents = mono.toLong() + other.size

            val (root, leaves) = Pmtiles3.buildDirectories(tiles, if (ic == 0) Pmtiles3.COMPRESSION_GZIP else ic)
            val out = Pmtiles3.Header(
                rootOffset = Pmtiles3.HEADER_LEN.toLong(), rootLength = root.size.toLong(),
                metadataOffset = Pmtiles3.HEADER_LEN.toLong() + root.size, metadataLength = metadata.size.toLong(),
                leafOffset = Pmtiles3.HEADER_LEN.toLong() + root.size + metadata.size, leafLength = leaves.size.toLong(),
                tileDataOffset = Pmtiles3.HEADER_LEN.toLong() + root.size + metadata.size + leaves.size, tileDataLength = dstOffset,
                addressedTiles = addressed, tileEntries = tiles.size.toLong(), tileContents = contents,
                clustered = true, internalCompression = if (ic == 0) Pmtiles3.COMPRESSION_GZIP else ic,
                tileCompression = h.tileCompression, tileType = h.tileType,
                minZoom = minZ, maxZoom = maxZ,
                minLonE7 = h.minLonE7, minLatE7 = h.minLatE7, maxLonE7 = h.maxLonE7, maxLatE7 = h.maxLatE7,
                centerZoom = h.centerZoom.coerceIn(minZ, maxZ), centerLonE7 = h.centerLonE7, centerLatE7 = h.centerLatE7,
            )
            if (bbox != null) {
                // Like go-pmtiles: bounds = the requested bbox, centre = its middle (Go int32() truncates).
                out.minLonE7 = (bbox[0] * 1e7).toInt(); out.minLatE7 = (bbox[1] * 1e7).toInt()
                out.maxLonE7 = (bbox[2] * 1e7).toInt(); out.maxLatE7 = (bbox[3] * 1e7).toInt()
                out.centerLonE7 = ((bbox[0] + bbox[2]) / 2 * 1e7).toInt(); out.centerLatE7 = ((bbox[1] + bbox[3]) / 2 * 1e7).toInt()
            }
            val prefix = ByteArrayOutputStream(Pmtiles3.HEADER_LEN + root.size + metadata.size + leaves.size).apply {
                write(Pmtiles3.serializeHeader(out)); write(root); write(metadata); write(leaves)
            }.toByteArray()
            // Tile offsets are relative to the source's tile data section: make them absolute for the range requests.
            val absSrc = LongArray(pSrc.size) { h.tileDataOffset + pSrc[it] }
            return PmtilesExtractPlan(prefix, absSrc, pLen.toLongArray(), pSrc.size, dstOffset, out, regionTiles, requests)
        }
    }
}

/** Minimal reader (tests and checks): tile bytes by z/x/y, following root and leaf directories. */
class PmtilesReader(private val src: RangeSource) {
    val header: Pmtiles3.Header = Pmtiles3.parseHeader(src.read(0, Pmtiles3.HEADER_LEN))
    private val root = dir(header.rootOffset, header.rootLength)
    /** Leaf directories already read (the map's "nearest places" search reads many tiles of the same leaf). */
    private val leaves = object : LinkedHashMap<Long, Pmtiles3.Entries>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<Long, Pmtiles3.Entries>?) = size > 32
    }

    private fun dir(offset: Long, length: Long) =
        Pmtiles3.decodeDirectory(Pmtiles3.decompress(src.read(offset, length.toInt()), header.internalCompression))

    private fun leaf(offset: Long, length: Long) = synchronized(leaves) { leaves.getOrPut(offset) { dir(offset, length) } }

    /** Raw (still tile-compressed) tile, or null if the archive does not have it. */
    fun tile(z: Int, x: Long, y: Long): ByteArray? {
        val id = Pmtiles3.zxyToId(z, x, y)
        var d = root
        repeat(4) {
            val i = d.find(id)
            if (i < 0) return null
            if (d.runs[i] > 0) return src.read(header.tileDataOffset + d.offsets[i], d.lengths[i])
            d = leaf(header.leafOffset + d.offsets[i], d.lengths[i].toLong())
        }
        return null
    }

    /** All tile entries (leaves expanded), for checks. */
    fun entries(): Pmtiles3.Entries {
        val all = Pmtiles3.Entries()
        fun walk(d: Pmtiles3.Entries) {
            for (i in 0 until d.size) {
                if (d.runs[i] == 0) walk(dir(header.leafOffset + d.offsets[i], d.lengths[i].toLong()))
                else all.add(d.ids[i], d.offsets[i], d.lengths[i], d.runs[i])
            }
        }
        walk(root)
        return all
    }
}
