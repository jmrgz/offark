package org.offark.app.share

import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.ParcelFileDescriptor
import android.provider.OpenableColumns
import android.provider.Settings
import android.system.Os
import org.offark.app.kit.share.ShareSource
import java.io.ByteArrayInputStream
import java.io.IOException
import java.io.InputStream

/**
 * "Mis cosas" sources on Android (F36 extension), built ONLY from what the user ticked or picked:
 *  - the GPX of my routes and points ([MyThings.build], already in memory),
 *  - files picked with the system picker (ACTION_OPEN_DOCUMENT): read through the temporary grant of
 *    that pick (no lasting permission, no storage permission), streamed from any offset for Range.
 * A picked file is refused when its address is one of our own providers or points into app storage,
 * or when the file it really opens is inside OffArk's private folders ([ShareForbidden]): that is where
 * the PIN, keys, messages, settings live. This file never reads those stores.
 */
object PickedFiles {
    fun gpxSource(g: MineGpx): ShareSource {
        val bytes = g.bytes
        return ShareSource(g.item, "application/gpx+xml") { offset ->
            ByteArrayInputStream(bytes, offset.coerceIn(0, bytes.size.toLong()).toInt(), (bytes.size - offset).coerceAtLeast(0).toInt())
        }
    }

    /** Folders of the app's own storage (internal and external), for the real-path check. */
    fun privateRoots(ctx: Context): List<String> = buildList {
        add(ctx.applicationInfo.dataDir)
        ctx.filesDir?.parentFile?.let { add(it.absolutePath) }
        add(ctx.cacheDir.absolutePath)
        add(ctx.noBackupFilesDir.absolutePath)
        if (Build.VERSION.SDK_INT >= 24) add(ctx.dataDir.absolutePath)
        (ctx.getExternalFilesDirs(null).toList() + ctx.externalCacheDirs.toList() + ctx.obbDirs.toList())
            .filterNotNull().forEach { d -> add((d.parentFile ?: d).absolutePath) }
    }.distinct()

    /** Where an open file really is (/proc/self/fd), or null when the provider gives a pipe or socket. */
    private fun realPath(pfd: ParcelFileDescriptor): String? =
        runCatching { Os.readlink("/proc/self/fd/${pfd.fd}") }.getOrNull()?.takeIf { it.startsWith("/") }

    private fun refusedPath(ctx: Context, pfd: ParcelFileDescriptor): Boolean {
        val p = realPath(pfd) ?: return false
        val canonical = runCatching { java.io.File(p).canonicalPath }.getOrDefault(p)
        val roots = privateRoots(ctx)
        return ShareForbidden.isInsideAppStorage(p, ctx.packageName, roots) || ShareForbidden.isInsideAppStorage(canonical, ctx.packageName, roots)
    }

    /**
     * A picked document as an offered file, or null when it must be refused (app storage, unreadable,
     * unknown size). [taken] are the ids already used.
     */
    fun inspect(ctx: Context, uri: Uri, taken: Set<String>): ShareSource? = runCatching {
        if (ShareForbidden.pickedUriRejected(uri.toString(), ctx.packageName)) return null
        val cr = ctx.contentResolver
        var name = ""
        var size = -1L
        cr.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)?.use { c ->
            if (c.moveToFirst()) {
                val ni = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                val si = c.getColumnIndex(OpenableColumns.SIZE)
                if (ni >= 0 && !c.isNull(ni)) name = c.getString(ni).orEmpty()
                if (si >= 0 && !c.isNull(si)) size = c.getLong(si)
            }
        }
        val pfd = cr.openFileDescriptor(uri, "r") ?: return null
        pfd.use {
            if (refusedPath(ctx, it)) return null
            if (size < 0) size = it.statSize
        }
        if (size < 0) return null
        val file = SharePolicy.safeFileName(name)
        val mime = cr.getType(uri)?.lowercase()?.takeIf { Regex("[a-z0-9][a-z0-9.+-]{0,40}/[a-z0-9][a-z0-9.+-]{0,60}").matches(it) } ?: ""
        var id = SharePolicy.slug("mine-file", file.substringBeforeLast('.'))
        var n = 2
        val base = id.take(72).trimEnd('-', '.')
        while (id in taken) id = "$base-${n++}"
        val item = ShareItem(id, SharePolicy.KIND_FILE, SharePolicy.TYPE_FILE, file, file, size, mime = mime)
        if (!SharePolicy.isValid(item)) return null
        ShareSource(item, mime.ifEmpty { "application/octet-stream" }) { offset -> open(ctx, uri, offset) }
    }.getOrNull()

    /** Reads the picked file from [offset] (positioned descriptor, else skipping), checking again where it is. */
    private fun open(ctx: Context, uri: Uri, offset: Long): InputStream {
        val pfd = ctx.contentResolver.openFileDescriptor(uri, "r") ?: throw IOException("gone")
        if (refusedPath(ctx, pfd)) { pfd.close(); throw IOException("refused") }
        val input = ParcelFileDescriptor.AutoCloseInputStream(pfd)
        if (offset == 0L || runCatching { input.channel.position(offset) }.isSuccess) return input
        input.close()
        val stream = ctx.contentResolver.openInputStream(uri) ?: throw IOException("gone")
        var left = offset
        while (left > 0) {
            val n = stream.skip(left)
            if (n <= 0) { if (stream.read() < 0) { stream.close(); throw IOException("short file") } else left-- } else left -= n
        }
        return stream
    }

    /** This phone's name as the user set it (Settings → About), else its model. */
    fun deviceName(ctx: Context): String =
        (if (Build.VERSION.SDK_INT >= 25) runCatching { Settings.Global.getString(ctx.contentResolver, Settings.Global.DEVICE_NAME) }.getOrNull() else null)
            ?.takeIf { it.isNotBlank() } ?: Build.MODEL.orEmpty()
}
