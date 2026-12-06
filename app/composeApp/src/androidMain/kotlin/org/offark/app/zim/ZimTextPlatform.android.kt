package org.offark.app.zim

import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import android.os.storage.StorageManager
import org.offark.app.data.DriveState
import org.offark.app.platform.AndroidPlatform
import org.offark.app.platform.UsbDrive
import java.io.File
import java.io.FileOutputStream
import java.io.RandomAccessFile

/** A build folder on disk (phone: app storage; PC: any folder). */
class FileZimTextDir(val root: File) : ZimTextDir {
    init { root.mkdirs() }
    private fun f(name: String): File {
        require('/' !in name && '\\' !in name && name != ".." && name.isNotEmpty())
        return File(root, name)
    }
    override fun list(): List<String> = root.list()?.toList().orEmpty()
    override fun exists(name: String) = f(name).isFile
    override fun size(name: String) = f(name).length()
    override fun delete(name: String) { f(name).delete() }
    override fun rename(from: String, to: String): Boolean {
        val t = f(to)
        if (t.exists() && !t.delete()) return false
        return f(from).renameTo(t)
    }
    override fun truncate(name: String, size: Long) {
        if (!f(name).isFile) return
        RandomAccessFile(f(name), "rw").use { if (it.length() > size) it.setLength(size) }
    }
    override fun read(name: String): ZimSource? = f(name).takeIf { it.isFile }?.let { runCatching { ChannelZimSource.of(it) }.getOrNull() }
    override fun write(name: String, append: Boolean): ZimTextOut {
        val out = FileOutputStream(f(name), append)
        return object : ZimTextOut {
            override fun write(b: ByteArray, off: Int, len: Int) = out.write(b, off, len)
            override fun close() {
                try { out.flush(); runCatching { out.fd.sync() } } finally { out.close() }
            }
        }
    }
}

actual object ZimTextPlatform {
    private val ctx get() = AndroidPlatform.appContext

    actual val supported: Boolean = true

    private fun workRoot(book: ZimBook) = File(File(ctx.filesDir, "zim-text"), book.file.header.uuidHex)

    actual fun workDir(book: ZimBook): ZimTextDir? = runCatching { FileZimTextDir(workRoot(book)) }.getOrNull()

    actual fun indexSources(book: ZimBook): List<ZimSource> {
        val loc = book.location
        val out = ArrayList<ZimSource>()
        val suffix = ZimTextFormat.SUFFIX
        fun file(f: File) { if (f.isFile) runCatching { ChannelZimSource.of(f) }.getOrNull()?.let { out += it } }
        fun drive(path: String) { UsbDrive.openDriveFile(path)?.let { pfd -> runCatching { ChannelZimSource.of(pfd) }.onFailure { runCatching { pfd.close() } }.getOrNull()?.let { out += it } } }
        when {
            loc.key.startsWith("file:") -> {
                file(File(loc.key.removePrefix("file:") + suffix))
                // A phone copy of a library whose index was built on the PC and left on the drive.
                val item = loc.item
                if (item != null && DriveState.live) drive(item.path + suffix)
            }
            loc.key.startsWith("saf:") -> if (DriveState.live) drive(loc.key.removePrefix("saf:") + suffix)
        }
        file(File(workRoot(book), ZimTextBuilder.INDEX))
        return out
    }

    actual fun install(book: ZimBook, dir: ZimTextDir) {
        val fd = dir as? FileZimTextDir ?: return
        val built = File(fd.root, ZimTextBuilder.INDEX)
        if (!built.isFile) return
        val loc = book.location
        when {
            loc.key.startsWith("file:") -> {
                val target = File(loc.key.removePrefix("file:") + ZimTextFormat.SUFFIX)
                target.delete()
                if (built.renameTo(target)) fd.root.delete()
            }
            // On the USB drive: next to the library, so that other phones get it too. Kept in the app if that fails.
            loc.key.startsWith("saf:") -> if (UsbDrive.writeDriveFile(loc.key.removePrefix("saf:") + ZimTextFormat.SUFFIX, built)) {
                built.delete()
                fd.root.delete()
            }
        }
    }

    actual fun startService(): Boolean = ZimTextService.start(ctx)

    actual fun isCharging(): Boolean = runCatching {
        val sticky: Intent? = ctx.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val plugged = sticky?.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) ?: 0
        plugged != 0 || ctx.getSystemService(BatteryManager::class.java)?.isCharging == true
    }.getOrDefault(false)

    actual fun freeBytes(): Long = runCatching {
        ctx.getSystemService(StorageManager::class.java).getAllocatableBytes(StorageManager.UUID_DEFAULT)
    }.getOrDefault(-1L)

    /** About a sixth of the app's heap, between 16 and 96 MB. */
    actual fun memoryBudget(): Long = (Runtime.getRuntime().maxMemory() / 6).coerceIn(16L * 1024 * 1024, 96L * 1024 * 1024)

    actual fun batteryPercent(): Int = runCatching {
        val v = ctx.getSystemService(BatteryManager::class.java)?.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY) ?: -1
        if (v in 0..100) v else {
            val sticky = ctx.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
            val level = sticky?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
            val scale = sticky?.getIntExtra(BatteryManager.EXTRA_SCALE, -1) ?: -1
            if (level >= 0 && scale > 0) level * 100 / scale else -1
        }
    }.getOrDefault(-1)

    actual fun foregroundAllowed(): Boolean = ZimTextAutoResume.foregroundAllowed(ctx)

    actual fun scheduleResume(plan: ZimTextResume.JobPlan?) = ZimTextAutoResume.schedule(ctx, plan)
}
