package org.offark.app.zim

import android.os.ParcelFileDescriptor
import com.github.luben.zstd.ZstdInputStreamNoFinalizer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.offark.app.data.DriveState
import org.offark.app.platform.AndroidPlatform
import org.offark.app.platform.UsbDrive
import org.tukaani.xz.XZInputStream
import java.io.Closeable
import java.io.File
import java.io.FileInputStream
import java.io.InputStream
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.channels.FileChannel
import java.util.zip.InflaterInputStream

/** Positional reads on a FileChannel (thread-safe; no mmap: SAF/USB files are read by ranges). */
class ChannelZimSource(private val channel: FileChannel, private val owner: Closeable? = null) : ZimSource {
    override val size: Long = channel.size()
    override fun readAt(pos: Long, buf: ByteArray, off: Int, len: Int): Int = channel.read(ByteBuffer.wrap(buf, off, len), pos)
    override fun close() {
        runCatching { channel.close() }
        runCatching { owner?.close() }
    }

    companion object {
        fun of(file: File): ChannelZimSource = RandomAccessFile(file, "r").let { ChannelZimSource(it.channel, it) }
        fun of(pfd: ParcelFileDescriptor): ChannelZimSource = ChannelZimSource(FileInputStream(pfd.fileDescriptor).channel, pfd)
    }
}

/**
 * Cluster decoders: zstd (zstd-jni, BSD-2-Clause; current files), xz (xz-java, 0BSD; files before
 * ~2021) and zlib (java.util.zip; very old files). bzip2 is not supported.
 */
object AndroidZimCodecs : ZimCodecs {
    /** xz dictionary memory limit (KiB): ZIM writers use at most a few tens of MB. */
    private const val XZ_MEMORY_KIB = 128 * 1024

    override fun open(compression: Int, input: ZimStream): ZimStream? {
        val raw = object : InputStream() {
            override fun read(): Int {
                val b = ByteArray(1)
                while (true) { val n = input.read(b, 0, 1); if (n < 0) return -1; if (n == 1) return b[0].toInt() and 0xFF }
            }
            override fun read(b: ByteArray, off: Int, len: Int): Int = if (len == 0) 0 else input.read(b, off, len)
        }
        val decoded: InputStream = when (compression) {
            ZimCompression.ZSTD -> ZstdInputStreamNoFinalizer(raw)
            ZimCompression.XZ -> XZInputStream(raw, XZ_MEMORY_KIB)
            ZimCompression.ZLIB -> InflaterInputStream(raw)
            else -> return null
        }
        return object : ZimStream {
            override fun read(buf: ByteArray, off: Int, len: Int): Int = decoded.read(buf, off, len)
            override fun close() { runCatching { decoded.close() } }
        }
    }
}

actual object ZimPlatform {
    private val ctx get() = AndroidPlatform.appContext

    actual val supported: Boolean = true
    actual val codecs: ZimCodecs = AndroidZimCodecs

    actual suspend fun locate(): List<ZimLocation> = withContext(Dispatchers.IO) {
        val out = LinkedHashMap<String, ZimLocation>()
        val items = DriveState.manifest?.items.orEmpty().filter { it.type == "zim" }
        // 1. Copies on the phone first (faster than the USB drive).
        val phoneFiles = File(ctx.filesDir, "drive").takeIf { it.isDirectory }?.walkTopDown()?.maxDepth(4)
            ?.filter { it.isFile }?.toList().orEmpty()
        phoneFiles.filter { it.name.endsWith(".zim", true) }.forEach { f ->
            val item = items.firstOrNull { UsbDrive.localCopy(it)?.absolutePath == f.absolutePath }
            out["file:" + f.absolutePath] = ZimLocation("file:" + f.absolutePath, f.name, f.length(), item)
        }
        // Split files ("name.zimaa", "name.zimab"…): one library per folder and name.
        phoneFiles.filter { ZimSplit.baseOf(it.name) != null }.groupBy { it.parentFile }.forEach { (dir, fs) ->
            for (g in ZimSplit.group(fs.map { it.name to it.length() })) {
                val whole = File(dir, g.name).absolutePath
                if ("file:$whole" in out) continue
                out["file:$whole"] = ZimLocation("file:$whole", g.name, g.size, null, g.parts.map { File(dir, it).absolutePath })
            }
        }
        // 2. The Mi kit folder: the catalogue's libraries and any other .zim in OffArk/zim/.
        if (DriveState.live) {
            val paths = LinkedHashMap<String, Long>()
            items.forEach { paths[it.path] = it.size }
            val folder = UsbDrive.listDriveFolder("zim")
            folder.filter { it.first.endsWith(".zim", true) }.forEach { (n, s) -> paths.getOrPut("zim/$n") { s } }
            for ((path, size) in paths) {
                val item = items.firstOrNull { it.path == path }
                if (item != null && UsbDrive.localCopy(item) != null) continue
                out["saf:$path"] = ZimLocation("saf:$path", path.substringAfterLast('/'), size, item)
            }
            for (g in ZimSplit.group(folder)) {
                if ("saf:zim/${g.name}" in out || out.values.any { it.fileName == g.name }) continue
                out["saf:zim/${g.name}"] = ZimLocation("saf:zim/${g.name}", g.name, g.size, null, g.parts.map { "zim/$it" })
            }
        }
        out.values.toList()
    }

    actual fun open(location: ZimLocation): ZimSource? = runCatching {
        if (location.parts.isNotEmpty()) return@runCatching openParts(location)
        when {
            location.key.startsWith("file:") -> ChannelZimSource.of(File(location.key.removePrefix("file:")))
            location.key.startsWith("saf:") -> UsbDrive.openDriveFile(location.key.removePrefix("saf:"))?.let { ChannelZimSource.of(it) }
            else -> null
        }
    }.getOrNull()

    /** The pieces of a split file as one source (null if any piece cannot be opened). */
    private fun openParts(location: ZimLocation): ZimSource? {
        val opened = ArrayList<ZimSource>()
        for (p in location.parts) {
            val s = runCatching {
                when {
                    location.key.startsWith("file:") -> ChannelZimSource.of(File(p))
                    location.key.startsWith("saf:") -> UsbDrive.openDriveFile(p)?.let { ChannelZimSource.of(it) }
                    else -> null
                }
            }.getOrNull()
            if (s == null) { opened.forEach { runCatching { it.close() } }; return null }
            opened += s
        }
        return ZimSplitSource(opened)
    }

    private fun cacheDir() = File(ctx.cacheDir, "zim").apply { mkdirs() }

    actual fun readCache(name: String): ByteArray? =
        File(cacheDir(), name).takeIf { it.isFile && it.length() < 256L * 1024 * 1024 }?.readBytes()

    actual fun writeCache(name: String, data: ByteArray) {
        val dir = cacheDir()
        val tmp = File(dir, "$name.tmp")
        tmp.writeBytes(data)
        tmp.renameTo(File(dir, name))
    }

    /** android.graphics.pdf.PdfRenderer (system, no extra library): ZimPdfPages.android.kt. */
    actual val pdfPages: Boolean = true
}
