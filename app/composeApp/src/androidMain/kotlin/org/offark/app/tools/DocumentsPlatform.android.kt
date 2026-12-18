package org.offark.app.tools

import android.Manifest
import android.content.ActivityNotFoundException
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.ExifInterface
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.platform.LocalContext
import android.app.Activity
import android.content.ContextWrapper
import android.view.WindowManager
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.offark.app.platform.AndroidPlatform
import java.io.ByteArrayOutputStream
import java.io.File

/**
 * Pages of a document from the camera app or the photo picker, shrunk and turned upright here. The camera's
 * photo goes through cache/docs/ (FileProvider, write grant for that one call) and is deleted at once: only the
 * encrypted copy stays.
 */
@Composable
actual fun rememberDocPicker(onPages: (List<ByteArray>) -> Unit, onFailed: () -> Unit): DocPicker {
    val pages = rememberUpdatedState(onPages)
    val failed = rememberUpdatedState(onFailed)
    val scope = rememberCoroutineScope()
    val ctx = AndroidPlatform.appContext
    val shot = remember { File(File(ctx.cacheDir, "docs").apply { mkdirs() }, "page.jpg") }
    val shotUri = remember { FileProvider.getUriForFile(ctx, ctx.packageName + ".files", shot) }

    fun shrinkAll(uris: List<Uri>, deleteAfter: Boolean) = scope.launch {
        val out = withContext(Dispatchers.Default) { uris.mapNotNull { runCatching { DocImages.shrink(it) }.getOrNull() } }
        if (deleteAfter) shot.delete()
        if (out.isEmpty()) failed.value() else pages.value(out)
    }

    val camera = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { ok ->
        if (ok) shrinkAll(listOf(shotUri), deleteAfter = true) else shot.delete()
    }
    fun launchCamera() {
        try { camera.launch(shotUri) } catch (_: ActivityNotFoundException) { failed.value() } catch (_: SecurityException) { failed.value() }
    }
    // The app declares CAMERA (sentinel), so Android wants it granted before another app may take the photo
    val askCamera = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) launchCamera() else failed.value()
    }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia(DocVault.MAX_PAGES)) { uris ->
        if (uris.isNotEmpty()) shrinkAll(uris, deleteAfter = false)
    }
    return remember {
        DocPicker(
            available = true,
            takePhoto = {
                if (ContextCompat.checkSelfPermission(ctx, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) launchCamera()
                else runCatching { askCamera.launch(Manifest.permission.CAMERA) }.onFailure { failed.value() }
            },
            pickImages = {
                runCatching { picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }.onFailure { failed.value() }
            },
        )
    }
}

internal object DocImages {
    /** The image at [uri] as a JPEG of at most [DOC_MAX_SIDE] px, turned as the camera said (EXIF). */
    fun shrink(uri: Uri): ByteArray? {
        val cr = AndroidPlatform.appContext.contentResolver
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        cr.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) } ?: return null
        val longest = maxOf(bounds.outWidth, bounds.outHeight)
        if (longest <= 0) return null
        var sample = 1
        while (longest / (sample * 2) >= DOC_MAX_SIDE) sample *= 2
        var bmp = cr.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = sample }) } ?: return null
        val big = maxOf(bmp.width, bmp.height)
        if (big > DOC_MAX_SIDE) {
            val f = DOC_MAX_SIDE.toFloat() / big
            bmp = Bitmap.createScaledBitmap(bmp, (bmp.width * f).toInt().coerceAtLeast(1), (bmp.height * f).toInt().coerceAtLeast(1), true)
        }
        val degrees = runCatching {
            cr.openInputStream(uri)?.use { ExifInterface(it).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL) }
        }.getOrNull()?.let { when (it) { ExifInterface.ORIENTATION_ROTATE_90 -> 90; ExifInterface.ORIENTATION_ROTATE_180 -> 180; ExifInterface.ORIENTATION_ROTATE_270 -> 270; else -> 0 } } ?: 0
        if (degrees != 0) bmp = Bitmap.createBitmap(bmp, 0, 0, bmp.width, bmp.height, Matrix().apply { postRotate(degrees.toFloat()) }, true)
        return ByteArrayOutputStream().use { o -> bmp.compress(Bitmap.CompressFormat.JPEG, 85, o); o.toByteArray() }
    }
}

@Composable
actual fun NoScreenshots() {
    val ctx = LocalContext.current
    DisposableEffect(ctx) {
        var c = ctx
        while (c is ContextWrapper && c !is Activity) c = c.baseContext
        val window = (c as? Activity)?.window
        window?.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        onDispose { window?.clearFlags(WindowManager.LayoutParams.FLAG_SECURE) }
    }
}
