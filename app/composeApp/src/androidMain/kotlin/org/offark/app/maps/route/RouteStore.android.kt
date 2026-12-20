package org.offark.app.maps.route

import org.offark.app.platform.AndroidPlatform
import java.io.File

actual object RouteStore {
    actual val supported: Boolean = true
    private val root: File get() = File(AndroidPlatform.appContext.filesDir, "maps/routes").also { it.mkdirs() }
    private fun dir(zone: String) = File(root, safeName(zone))

    actual fun read(zone: String, name: String): ByteArray? =
        runCatching { File(dir(zone), "$name.rb").takeIf { it.isFile }?.readBytes() }.getOrNull()

    actual fun write(zone: String, name: String, bytes: ByteArray) {
        runCatching {
            val d = dir(zone).also { it.mkdirs() }
            val tmp = File(d, "$name.rb.tmp")
            tmp.writeBytes(bytes)
            val dest = File(d, "$name.rb")
            dest.delete()
            if (!tmp.renameTo(dest)) tmp.delete()
        }
    }

    actual fun meta(zone: String): String? = runCatching { File(dir(zone), "meta").takeIf { it.isFile }?.readText() }.getOrNull()

    actual fun setMeta(zone: String, meta: String) {
        runCatching { dir(zone).also { it.mkdirs() }.resolve("meta").writeText(meta) }
    }

    actual fun delete(zone: String) { runCatching { dir(zone).deleteRecursively() } }

    actual fun zones(): List<String> = root.listFiles().orEmpty().filter { it.isDirectory }.map { it.name }
}
