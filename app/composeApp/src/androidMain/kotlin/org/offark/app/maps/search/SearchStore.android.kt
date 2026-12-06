package org.offark.app.maps.search

import org.offark.app.kit.Pmtiles3
import org.offark.app.maps.MapStore
import org.offark.app.maps.MapZone
import org.offark.app.platform.AndroidPlatform
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.RandomAccessFile

actual object SearchStore {
    actual val supported: Boolean = true
    private val dir: File get() = File(AndroidPlatform.appContext.filesDir, "maps/search").also { it.mkdirs() }
    private fun file(name: String) = File(dir, "$name.idx")

    actual fun scan(zone: MapZone): ZoneScan? {
        val f = File(MapStore.tileUrl(zone).removePrefix("pmtiles://file://"))
        if (!f.isFile) return null
        val raf = RandomAccessFile(f, "r")
        return runCatching { PmtilesScan({ off, len -> synchronized(raf) { ByteArray(len).also { raf.seek(off); raf.readFully(it) } } }, { raf.close() }) }
            .onFailure { raf.close() }.getOrNull()
    }

    actual fun worldScan(): Pair<String, ZoneScan>? = runCatching {
        // ~5 MB, stored uncompressed in the APK: read once into memory for the build.
        val bytes = AndroidPlatform.appContext.assets.open("maps/world.pmtiles").use { it.readBytes() }
        "world:${bytes.size}" to PmtilesScan({ off, len -> bytes.copyOfRange(off.toInt(), off.toInt() + len) })
    }.getOrNull()

    actual fun open(name: String): IndexIn? {
        val f = file(name)
        if (!f.isFile) return null
        val raf = RandomAccessFile(f, "r")
        val size = raf.length()
        return object : IndexIn {
            override val size: Long = size
            override fun read(offset: Long, len: Int): ByteArray = synchronized(raf) {
                val n = minOf(len.toLong(), size - offset).toInt().coerceAtLeast(0)
                ByteArray(n).also { raf.seek(offset); raf.readFully(it) }
            }
            override fun close() = synchronized(raf) { raf.close() }
        }
    }

    actual fun write(name: String, block: (ByteSink) -> Unit) {
        val tmp = File(dir, "$name.idx.tmp")
        try {
            BufferedOutputStream(FileOutputStream(tmp), 1 shl 16).use { o ->
                block(object : ByteSink { override fun write(b: ByteArray, off: Int, len: Int) = o.write(b, off, len) })
            }
            val dest = file(name)
            dest.delete()
            if (!tmp.renameTo(dest)) error("rename")
        } finally {
            tmp.delete()
        }
    }

    actual fun delete(name: String) { file(name).delete() }

    private var cleaned = false

    actual fun names(): List<String> {
        val all = dir.listFiles().orEmpty()
        // A build cut by the app being killed: only on the first call of the process, when none can be running.
        if (!cleaned) { all.filter { it.name.endsWith(".idx.tmp") }.forEach { it.delete() }; cleaned = true }
        return all.filter { it.name.endsWith(".idx") }.map { it.name.removeSuffix(".idx") }
    }

    actual fun size(name: String): Long = file(name).length()
}

/**
 * Reads the tiles of one zoom of a PMTiles v3 archive leaf directory by leaf (the same reader as
 * "Lo más cercano" and the kit extract, org.offark.app.kit.Pmtiles3: local data only).
 */
internal class PmtilesScan(private val read: (Long, Int) -> ByteArray, private val onClose: () -> Unit = {}) : ZoneScan {
    private val header = Pmtiles3.parseHeader(read(0, Pmtiles3.HEADER_LEN))
    override val maxZoom: Int = header.maxZoom

    private fun dir(offset: Long, length: Long) =
        Pmtiles3.decodeDirectory(Pmtiles3.decompress(read(offset, length.toInt()), header.internalCompression))

    override fun forEachTile(z: Int, block: (x: Int, y: Int, mvt: ByteArray, done: Float) -> Unit) {
        val lo = Pmtiles3.baseId(z); val hi = Pmtiles3.baseId(z + 1)
        val root = dir(header.rootOffset, header.rootLength)
        // Leaves of the root that hold ids of zoom z; tiles straight in the root count as one more "leaf".
        val leaves = ArrayList<Pair<Long, Int>>()
        var rootTiles = false
        for (i in 0 until root.size) {
            val start = root.ids[i]
            val end = if (i + 1 < root.size) root.ids[i + 1] else Long.MAX_VALUE
            if (root.runs[i] == 0) { if (end > lo && start < hi) leaves += root.offsets[i] to root.lengths[i] }
            else if (start + root.runs[i] > lo && start < hi) rootTiles = true
        }
        val total = leaves.size + (if (rootTiles) 1 else 0)
        var done = 0
        var nextNew = Long.MIN_VALUE
        fun tiles(d: Pmtiles3.Entries, depth: Int) {
            for (i in 0 until d.size) {
                val id = d.ids[i]
                if (d.runs[i] == 0) {
                    val end = if (i + 1 < d.size) d.ids[i + 1] else Long.MAX_VALUE
                    if (depth < 4 && end > lo && id < hi) tiles(dir(header.leafOffset + d.offsets[i], d.lengths[i].toLong()), depth + 1)
                    continue
                }
                if (id + d.runs[i] <= lo || id >= hi) continue
                val off = d.offsets[i]
                // Clustered archives store each distinct tile once, in id order: an offset behind the last new
                // one is a repeat (sea, plain land), never anything with a name.
                if (header.clustered && off < nextNew) continue
                nextNew = maxOf(nextNew, off + d.lengths[i])
                val (_, x, y) = Pmtiles3.idToZxy(maxOf(id, lo))
                val mvt = runCatching { Pmtiles3.decompress(read(header.tileDataOffset + off, d.lengths[i]), header.tileCompression) }.getOrNull() ?: continue
                block(x.toInt(), y.toInt(), mvt, done.toFloat() / total)
            }
        }
        if (rootTiles) { tiles(Pmtiles3.Entries().also { e -> for (i in 0 until root.size) if (root.runs[i] > 0) e.add(root.ids[i], root.offsets[i], root.lengths[i], root.runs[i]) }, 0); done++ }
        for ((off, len) in leaves) { tiles(dir(header.leafOffset + off, len.toLong()), 1); done++ }
    }

    override fun close() = onClose()
}
