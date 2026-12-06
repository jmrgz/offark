package org.offark.app.messages

import android.content.ActivityNotFoundException
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Paint
import android.provider.DocumentsContract
import android.graphics.Color as AndroidColor
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.core.content.FileProvider
import com.google.zxing.BarcodeFormat
import com.google.zxing.BinaryBitmap
import com.google.zxing.DecodeHintType
import com.google.zxing.RGBLuminanceSource
import com.google.zxing.common.GlobalHistogramBinarizer
import com.google.zxing.common.HybridBinarizer
import com.google.zxing.qrcode.QRCodeReader
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.offark.app.platform.AndroidPlatform
import java.io.File

/** Reads QR codes from images with ZXing core (Apache-2.0). No CAMERA permission is declared. */
@Composable
actual fun rememberQrReader(onResult: (QrScan) -> Unit): QrReader {
    val cb = rememberUpdatedState(onResult)
    val scope = rememberCoroutineScope()
    val ctx = AndroidPlatform.appContext
    val photoUri = remember {
        val f = File(File(ctx.cacheDir, "qr").apply { mkdirs() }, "scan.jpg")
        FileProvider.getUriForFile(ctx, ctx.packageName + ".files", f)
    }
    fun decode(uri: Uri) = scope.launch {
        val text = withContext(Dispatchers.Default) { QrImageDecoder.decode(uri) }
        cb.value(if (text != null) QrScan.Found(text) else QrScan.NotFound)
    }
    val camera = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { ok ->
        if (ok) decode(photoUri) else cb.value(QrScan.Cancelled)
    }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) decode(uri) else cb.value(QrScan.Cancelled)
    }
    return remember {
        QrReader(
            available = true,
            takePhoto = {
                try { camera.launch(photoUri) } catch (_: ActivityNotFoundException) { cb.value(QrScan.NoCamera) }
            },
            pickImage = {
                picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
            },
        )
    }
}

internal object QrImageDecoder {
    fun decode(uri: Uri): String? {
        val cr = AndroidPlatform.appContext.contentResolver
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        // With inJustDecodeBounds the result is always null; only the sizes in [bounds] matter.
        (cr.openInputStream(uri) ?: return null).use { BitmapFactory.decodeStream(it, null, bounds) }
        val longest = maxOf(bounds.outWidth, bounds.outHeight)
        if (longest <= 0) return null
        // Try a moderate size first (fast, and binarisation often works better), then larger.
        for (target in intArrayOf(1600, 2800, 1000)) {
            var sample = 1
            while (longest / (sample * 2) >= target) sample *= 2
            val bmp = cr.openInputStream(uri)?.use {
                BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = sample })
            } ?: continue
            val text = decode(bmp)
            bmp.recycle()
            if (text != null) return text
            if (sample == 1) break
        }
        return null
    }

    fun decode(bmp: Bitmap): String? {
        val px = IntArray(bmp.width * bmp.height)
        bmp.getPixels(px, 0, bmp.width, 0, 0, bmp.width, bmp.height)
        val source = RGBLuminanceSource(bmp.width, bmp.height, px)
        val hints = mapOf(
            DecodeHintType.TRY_HARDER to true,
            DecodeHintType.POSSIBLE_FORMATS to listOf(BarcodeFormat.QR_CODE),
            DecodeHintType.CHARACTER_SET to "UTF-8",
        )
        for (bin in listOf(HybridBinarizer(source), GlobalHistogramBinarizer(source), HybridBinarizer(source.invert()))) {
            val r = runCatching { QRCodeReader().decode(BinaryBitmap(bin), hints) }.getOrNull()
            if (r != null) return r.text
        }
        return null
    }
}

@Composable
actual fun rememberQrImageSaver(onDone: (Boolean) -> Unit): ((qr: QrCode, fileName: String) -> Unit)? {
    val cb = rememberUpdatedState(onDone)
    val scope = rememberCoroutineScope()
    val pending = remember { arrayOfNulls<QrCode>(1) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("image/png")) { uri ->
        val qr = pending[0]
        pending[0] = null
        if (uri == null || qr == null) return@rememberLauncherForActivityResult
        scope.launch {
            val ok = withContext(Dispatchers.IO) {
                runCatching {
                    val bmp = qrBitmap(qr)
                    AndroidPlatform.appContext.contentResolver.openOutputStream(uri)?.use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) } ?: false
                }.getOrDefault(false)
            }
            cb.value(ok)
        }
    }
    return remember { { qr: QrCode, name: String -> pending[0] = qr; launcher.launch(name) } }
}

/** F6b: picks a folder (no storage permission) and writes every QR there as a PNG. */
@Composable
actual fun rememberQrImagesSaver(onDone: (Int) -> Unit): ((images: List<QrImage>) -> Unit)? {
    val cb = rememberUpdatedState(onDone)
    val scope = rememberCoroutineScope()
    val pending = remember { arrayOfNulls<List<QrImage>>(1) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { tree ->
        val images = pending[0]
        pending[0] = null
        if (tree == null || images == null) return@rememberLauncherForActivityResult
        scope.launch {
            val saved = withContext(Dispatchers.IO) {
                val resolver = AndroidPlatform.appContext.contentResolver
                runCatching {
                    val parent = DocumentsContract.buildDocumentUriUsingTree(tree, DocumentsContract.getTreeDocumentId(tree))
                    images.count { img ->
                        runCatching {
                            val doc = DocumentsContract.createDocument(resolver, parent, "image/png", img.fileName) ?: return@runCatching false
                            resolver.openOutputStream(doc)?.use { qrBitmap(img.qr, img.label).compress(Bitmap.CompressFormat.PNG, 100, it) } ?: false
                        }.getOrDefault(false)
                    }
                }.getOrDefault(0)
            }
            cb.value(saved)
        }
    }
    return remember {
        { images: List<QrImage> ->
            pending[0] = images
            try { launcher.launch(null) } catch (_: ActivityNotFoundException) { pending[0] = null; cb.value(0) }
        }
    }
}

/** Black on white, 4-module quiet zone, ~1000 px wide (prints sharply); [label] is printed below. */
internal fun qrBitmap(qr: QrCode, label: String? = null): Bitmap {
    val quiet = 4
    val scale = maxOf(4, 1000 / (qr.size + 2 * quiet))
    val w = (qr.size + 2 * quiet) * scale
    val strip = if (label != null) w / 8 else 0
    val px = IntArray(w * (w + strip)) { -1 }
    for (y in 0 until qr.size) for (x in 0 until qr.size) if (qr[x, y]) {
        for (dy in 0 until scale) {
            val row = ((y + quiet) * scale + dy) * w + (x + quiet) * scale
            for (dx in 0 until scale) px[row + dx] = 0xFF000000.toInt()
        }
    }
    val bmp = Bitmap.createBitmap(px, w, w + strip, Bitmap.Config.ARGB_8888)
    if (label == null) return bmp
    val out = bmp.copy(Bitmap.Config.ARGB_8888, true)
    val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = AndroidColor.BLACK; textSize = strip * 0.6f; textAlign = Paint.Align.CENTER; isFakeBoldText = true
    }
    Canvas(out).drawText(label, w / 2f, w + strip * 0.55f, paint)
    return out
}
