package org.offark.app.tools

import android.content.ClipData
import android.content.Intent
import android.graphics.Bitmap
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.core.content.FileProvider
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import org.offark.app.platform.AndroidPlatform
import org.offark.app.platform.nowMillis
import org.offark.app.ui.appScope
import java.io.ByteArrayOutputStream
import java.io.File

actual fun encodePng(image: ImageBitmap): ByteArray? = runCatching {
    val out = ByteArrayOutputStream()
    if (!image.asAndroidBitmap().compress(Bitmap.CompressFormat.PNG, 100, out)) null else out.toByteArray()
}.getOrNull()

private class PendingPng { var bytes: ByteArray? = null }

@Composable
actual fun rememberPngSaver(onResult: (Boolean?) -> Unit): (fileName: String, png: ByteArray) -> Unit {
    val pending = remember { PendingPng() }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("image/png")) { uri ->
        val bytes = pending.bytes
        pending.bytes = null
        if (uri == null || bytes == null) { onResult(null); return@rememberLauncherForActivityResult }
        val ok = runCatching {
            AndroidPlatform.appContext.contentResolver.openOutputStream(uri, "wt")!!.use { it.write(bytes) }
        }.isSuccess
        onResult(ok)
    }
    return remember(launcher) {
        { name: String, png: ByteArray ->
            pending.bytes = png
            runCatching { launcher.launch(name) }.onFailure { pending.bytes = null; onResult(false) }
        }
    }
}

// --- Share sheet (cache/pizarra/, declared in res/xml/file_paths.xml) -----------------------------

/** How long a shared image may stay after the share sheet closed (the receiving app reads it meanwhile). */
private const val SHARED_KEEP_MS = 5 * 60_000L

private fun sharedDir() = File(AndroidPlatform.appContext.cacheDir, "pizarra")

private fun cleanShared(all: Boolean, keep: String? = null) {
    val files = sharedDir().listFiles()?.filter { it.isFile }?.associate { it.name to it.lastModified() } ?: return
    staleSharedFiles(files, nowMillis(), SHARED_KEEP_MS, keep, all).forEach { File(sharedDir(), it).delete() }
}

actual fun cleanSharedPngs(all: Boolean) { runCatching { cleanShared(all) } }

@Composable
actual fun rememberPngSharer(onResult: (Boolean) -> Unit): (fileName: String, png: ByteArray) -> Unit {
    val callback by rememberUpdatedState(onResult)
    val pending = remember { PendingName() }
    // The chooser returns when the user picked an app (or cancelled): the copy is removed a bit later.
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        val name = pending.name ?: return@rememberLauncherForActivityResult
        pending.name = null
        appScope.launch { delay(SHARED_KEEP_MS); runCatching { File(sharedDir(), name).delete() } }
    }
    return remember(launcher) {
        { name: String, png: ByteArray ->
            val ok = runCatching {
                val ctx = AndroidPlatform.appContext
                val dir = sharedDir().apply { mkdirs() }
                cleanShared(all = true)
                val file = File(dir, name)
                file.writeBytes(png)
                val uri = FileProvider.getUriForFile(ctx, ctx.packageName + ".files", file)
                val send = Intent(Intent.ACTION_SEND).apply {
                    type = "image/png"
                    putExtra(Intent.EXTRA_STREAM, uri)
                    clipData = ClipData.newRawUri(name, uri)
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
                pending.name = name
                launcher.launch(Intent.createChooser(send, null).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION))
            }.onFailure { pending.name = null; runCatching { cleanShared(all = true) } }.isSuccess
            callback(ok)
        }
    }
}

private class PendingName { var name: String? = null }
