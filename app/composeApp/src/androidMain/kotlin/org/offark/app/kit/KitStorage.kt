package org.offark.app.kit

import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream

/**
 * The OffArk/ folder of Mi kit, as the engine sees it. Paths are relative to OffArk/ and '/'-separated.
 * Android: [SafKitStorage] (Storage Access Framework tree; USB, microSD or internal storage).
 * Tests and the JVM integration run: [FileKitStorage].
 */
interface KitStorage {
    /** Shown to the user ("OFFARK/OffArk"). */
    val name: String

    data class Entry(val path: String, val size: Long, val mtimeMs: Long)

    /** Every file under OffArk/, recursively (hidden ones included; the manifest builder filters). */
    fun list(): List<Entry>

    /** Size of [path], or -1 if it does not exist. */
    fun size(path: String): Long

    /**
     * Opens [path] for writing at byte [offset]: creates it (and its folders) if missing and drops
     * anything after [offset] (a partial write from a crash). offset 0 = start again.
     */
    fun openWrite(path: String, offset: Long): OutputStream

    fun openRead(path: String): InputStream

    /** Renames [from] to [to] (same folder), replacing [to]. */
    fun rename(from: String, to: String)

    fun delete(path: String): Boolean

    /** Free bytes on the volume of the kit folder, -1 unknown. */
    fun freeBytes(): Long

    /** A real file system path for reading [path] (for PackageManager.getPackageArchiveInfo), or null. */
    fun readablePath(path: String): String? = null

    fun readText(path: String): String? = if (size(path) < 0) null else openRead(path).use { String(it.readBytes(), Charsets.UTF_8) }

    /** Writes a small text file atomically (.tmp then rename). */
    fun writeText(path: String, text: String) {
        val tmp = "$path.tmp"
        openWrite(tmp, 0).use { it.write(text.toByteArray(Charsets.UTF_8)) }
        rename(tmp, path)
    }
}

/** Plain directory (JVM tests, integration runs on a PC). */
class FileKitStorage(private val root: File) : KitStorage {
    override val name: String get() = root.name

    private fun f(path: String): File {
        require(path.isNotBlank() && !path.startsWith("/") && path.split('/').none { it == ".." || it.isEmpty() }) { "bad path $path" }
        return File(root, path)
    }

    override fun list(): List<KitStorage.Entry> {
        if (!root.isDirectory) return emptyList()
        return root.walkTopDown().filter { it.isFile }.map {
            KitStorage.Entry(it.relativeTo(root).invariantSeparatorsPath, it.length(), it.lastModified())
        }.toList()
    }

    override fun size(path: String): Long = f(path).let { if (it.isFile) it.length() else -1 }

    override fun openWrite(path: String, offset: Long): OutputStream {
        val file = f(path)
        file.parentFile?.mkdirs()
        val out = FileOutputStream(file, true)
        val ch = out.channel
        if (ch.size() > offset) ch.truncate(offset)
        if (ch.size() < offset) { out.close(); throw IOException("cannot resume $path at $offset: only ${file.length()} bytes") }
        ch.position(offset)
        return out
    }

    override fun openRead(path: String): InputStream = f(path).inputStream()

    override fun rename(from: String, to: String) {
        val a = f(from); val b = f(to)
        if (b.exists() && !b.delete()) throw IOException("cannot replace $to")
        if (!a.renameTo(b)) throw IOException("cannot rename $from to $to")
    }

    override fun delete(path: String): Boolean = f(path).delete()

    override fun freeBytes(): Long = root.apply { mkdirs() }.usableSpace

    override fun readablePath(path: String): String? = f(path).absolutePath
}
