package org.offark.app.qrfile

import android.annotation.SuppressLint
import android.graphics.ImageFormat
import android.hardware.camera2.CameraCaptureSession
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraDevice
import android.hardware.camera2.CameraManager
import android.hardware.camera2.CaptureRequest
import android.media.Image
import android.media.ImageReader
import android.net.Uri
import android.os.Handler
import android.os.HandlerThread
import android.os.SystemClock
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import com.google.zxing.BarcodeFormat
import com.google.zxing.BinaryBitmap
import com.google.zxing.DecodeHintType
import com.google.zxing.PlanarYUVLuminanceSource
import com.google.zxing.ReaderException
import com.google.zxing.common.HybridBinarizer
import com.google.zxing.qrcode.QRCodeReader
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.offark.app.platform.AndroidPlatform
import org.offark.app.sentinel.SentinelPlatform

/**
 * F73 on Android: the back camera at about 1280x720 with continuous focus; every frame that arrives while the
 * last one is being read is dropped (acquireLatestImage), so it reads as fast as the phone can, 10-20 a second.
 * Only the brightness plane is used; nothing is saved.
 */
actual object QrCamera {
    private const val PREVIEW_W = 160
    private const val PREVIEW_MS = 200L

    actual val supported: Boolean get() = SentinelPlatform.hasCamera()

    @SuppressLint("MissingPermission") // the screen asks for the camera first; a SecurityException closes the flow
    actual fun frames(): Flow<QrSeen> = callbackFlow {
        val ctx = AndroidPlatform.appContext
        val cm = ctx.getSystemService(CameraManager::class.java)
        val ids = runCatching { cm?.cameraIdList?.toList() }.getOrNull().orEmpty()
        val id = ids.firstOrNull { runCatching { cm!!.getCameraCharacteristics(it).get(CameraCharacteristics.LENS_FACING) }.getOrNull() == CameraCharacteristics.LENS_FACING_BACK }
            ?: ids.firstOrNull()
        if (cm == null || id == null) { close(); return@callbackFlow }
        val chars = cm.getCameraCharacteristics(id)
        val sizes = chars.get(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP)?.getOutputSizes(ImageFormat.YUV_420_888).orEmpty()
        // About 1280x720: enough modules for a version-15 code at a hand's distance, light enough to read fast
        val size = sizes.filter { it.width in 960..1600 }.minByOrNull { kotlin.math.abs(it.width * it.height - 1280 * 720) }
            ?: sizes.minByOrNull { kotlin.math.abs(it.width * it.height - 1280 * 720) }
        if (size == null) { close(); return@callbackFlow }

        val thread = HandlerThread("OffArkQrCam").apply { start() }
        val handler = Handler(thread.looper)
        val reader = ImageReader.newInstance(size.width, size.height, ImageFormat.YUV_420_888, 2)
        val qr = QRCodeReader()
        val hints = mapOf(DecodeHintType.POSSIBLE_FORMATS to listOf(BarcodeFormat.QR_CODE))
        var luma = ByteArray(0)
        var lastPreview = 0L
        reader.setOnImageAvailableListener({ r ->
            val img = runCatching { r.acquireLatestImage() }.getOrNull() ?: return@setOnImageAvailableListener
            try {
                val w = img.width
                val h = img.height
                if (luma.size != w * h) luma = ByteArray(w * h)
                copyLuma(img, luma)
                val text = try {
                    val src = PlanarYUVLuminanceSource(luma, w, h, 0, 0, w, h, false)
                    qr.decode(BinaryBitmap(HybridBinarizer(src)), hints).text
                } catch (_: ReaderException) {
                    null
                } catch (_: RuntimeException) {
                    null
                } finally { qr.reset() }
                val now = SystemClock.elapsedRealtime()
                val preview = if (now - lastPreview >= PREVIEW_MS) { lastPreview = now; preview(luma, w, h) } else null
                if (text != null || preview != null) trySend(QrSeen(listOfNotNull(text), preview))
            } finally { img.close() }
        }, handler)

        var device: CameraDevice? = null
        var session: CameraCaptureSession? = null
        @Suppress("DEPRECATION")
        val opened = runCatching {
            cm.openCamera(id, object : CameraDevice.StateCallback() {
                override fun onOpened(d: CameraDevice) {
                    device = d
                    runCatching {
                        d.createCaptureSession(listOf(reader.surface), object : CameraCaptureSession.StateCallback() {
                            override fun onConfigured(s: CameraCaptureSession) {
                                session = s
                                runCatching {
                                    val req = d.createCaptureRequest(CameraDevice.TEMPLATE_PREVIEW).apply {
                                        addTarget(reader.surface)
                                        set(CaptureRequest.CONTROL_AF_MODE, CaptureRequest.CONTROL_AF_MODE_CONTINUOUS_PICTURE)
                                    }.build()
                                    s.setRepeatingRequest(req, null, handler)
                                }.onFailure { close() }
                            }
                            override fun onConfigureFailed(s: CameraCaptureSession) { close() }
                        }, handler)
                    }.onFailure { close() }
                }
                override fun onDisconnected(d: CameraDevice) { d.close(); close() }
                override fun onError(d: CameraDevice, error: Int) { d.close(); close() }
            }, handler)
        }.isSuccess
        if (!opened) close()

        awaitClose {
            runCatching { session?.close() }
            runCatching { device?.close() }
            runCatching { reader.close() }
            thread.quitSafely()
        }
    }

    private fun copyLuma(img: Image, out: ByteArray) {
        val plane = img.planes[0]
        val buf = plane.buffer
        val rowStride = plane.rowStride
        val pixelStride = plane.pixelStride
        val w = img.width
        val h = img.height
        if (pixelStride == 1 && rowStride == w) { buf.position(0); buf.get(out, 0, w * h); return }
        val row = ByteArray(rowStride)
        for (y in 0 until h) {
            buf.position(y * rowStride)
            buf.get(row, 0, minOf(rowStride, buf.remaining()))
            if (pixelStride == 1) System.arraycopy(row, 0, out, y * w, w)
            else for (x in 0 until w) out[y * w + x] = row[x * pixelStride]
        }
    }

    /** A small upright copy to aim with. */
    private fun preview(luma: ByteArray, w: Int, h: Int): Preview {
        val pw = PREVIEW_W
        val ph = h * pw / w
        val small = ByteArray(pw * ph) { i -> luma[(i / pw) * h / ph * w + (i % pw) * w / pw] }
        return when (SentinelPlatform.cameraRotation()) {
            90 -> Preview(ph, pw, ByteArray(pw * ph) { i -> val x = i % ph; val y = i / ph; small[(ph - 1 - x) * pw + y] })
            180 -> Preview(pw, ph, ByteArray(pw * ph) { i -> small[pw * ph - 1 - i] })
            270 -> Preview(ph, pw, ByteArray(pw * ph) { i -> val x = i % ph; val y = i / ph; small[x * pw + (pw - 1 - y)] })
            else -> Preview(pw, ph, small)
        }
    }
}

@Composable
actual fun rememberAnyFilePicker(
    maxBytes: Int,
    onPhoto: ((name: String, size: Long, options: List<PhotoOption>) -> Unit)?,
    onPicked: (name: String, bytes: ByteArray?) -> Unit,
): (() -> Unit)? {
    val cb = rememberUpdatedState(onPicked)
    val photoCb = rememberUpdatedState(onPhoto)
    val scope = rememberCoroutineScope()
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val cr = AndroidPlatform.appContext.contentResolver
            val (name, size) = withContext(Dispatchers.IO) {
                runCatching {
                    cr.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)?.use { c ->
                        if (c.moveToFirst()) (c.getString(0) ?: "archivo") to (if (c.isNull(1)) -1L else c.getLong(1)) else null
                    }
                }.getOrNull() ?: ("archivo" to -1L)
            }
            val bytes = if (size > maxBytes) null else withContext(Dispatchers.IO) {
                runCatching { cr.openInputStream(uri)?.use { readAtMost(it, maxBytes) } }.getOrNull()
            }
            val photo = photoCb.value
            val isImage = runCatching { cr.getType(uri) }.getOrNull()?.startsWith("image/") == true ||
                name.substringAfterLast('.', "").lowercase() in setOf("jpg", "jpeg", "png", "webp", "heic", "heif")
            if (bytes == null && photo != null && isImage) {
                val options = withContext(Dispatchers.Default) { runCatching { shrinkPhoto(uri, maxBytes) }.getOrDefault(emptyList()) }
                if (options.isNotEmpty()) {
                    val real = if (size > 0) size else runCatching { cr.openAssetFileDescriptor(uri, "r")?.use { it.length } }.getOrNull() ?: -1L
                    photo(name.substringBeforeLast('.', name) + ".jpg", real, options)
                    return@launch
                }
            }
            cb.value(name, bytes)
        }
    }
    return { runCatching { launcher.launch(arrayOf("*/*")) } }
}

/** Long sides offered for a photo too big to send: small and quick first. */
private val PHOTO_SIDES = intArrayOf(640, 1024, 1600)

/**
 * The photo at [uri] as JPEGs with the long side at each of [PHOTO_SIDES] (never larger than the original), upright
 * (EXIF orientation applied) and with no metadata at all (a fresh JPEG carries no location). Only those that fit [max].
 */
private fun shrinkPhoto(uri: Uri, max: Int): List<PhotoOption> {
    val cr = AndroidPlatform.appContext.contentResolver
    val bounds = android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds = true }
    cr.openInputStream(uri)?.use { android.graphics.BitmapFactory.decodeStream(it, null, bounds) }
    val w = bounds.outWidth; val h = bounds.outHeight
    if (w <= 0 || h <= 0) return emptyList()
    val long = maxOf(w, h)
    val biggest = PHOTO_SIDES.last().coerceAtMost(long)
    var sample = 1
    while (long / (sample * 2) >= biggest) sample *= 2
    val src = cr.openInputStream(uri)?.use {
        android.graphics.BitmapFactory.decodeStream(it, null, android.graphics.BitmapFactory.Options().apply { inSampleSize = sample })
    } ?: return emptyList()
    val rotation = runCatching {
        cr.openInputStream(uri)?.use {
            when (android.media.ExifInterface(it).getAttributeInt(android.media.ExifInterface.TAG_ORIENTATION, 1)) {
                6 -> 90; 3 -> 180; 8 -> 270; else -> 0
            }
        }
    }.getOrNull() ?: 0
    val out = ArrayList<PhotoOption>()
    try {
        for (side in PHOTO_SIDES.map { it.coerceAtMost(long) }.distinct()) {
            val scale = side.toFloat() / maxOf(src.width, src.height)
            val m = android.graphics.Matrix().apply { if (scale < 1f) postScale(scale, scale); if (rotation != 0) postRotate(rotation.toFloat()) }
            val bmp = android.graphics.Bitmap.createBitmap(src, 0, 0, src.width, src.height, m, true)
            try {
                var q = 82
                while (q >= 50) {
                    val buf = java.io.ByteArrayOutputStream()
                    bmp.compress(android.graphics.Bitmap.CompressFormat.JPEG, q, buf)
                    if (buf.size() <= max) { out += PhotoOption(side, buf.toByteArray()); break }
                    q -= 12
                }
            } finally { if (bmp !== src) bmp.recycle() }
        }
    } finally { src.recycle() }
    return out
}

/** The whole stream if it is at most [max] bytes, else null (the size the system gives can be missing or wrong). */
private fun readAtMost(input: java.io.InputStream, max: Int): ByteArray? {
    val out = java.io.ByteArrayOutputStream()
    val buf = ByteArray(16 * 1024)
    while (true) {
        val n = input.read(buf)
        if (n < 0) return out.toByteArray()
        out.write(buf, 0, n)
        if (out.size() > max) return null
    }
}

@Composable
actual fun rememberAnyFileSaver(onDone: (Boolean) -> Unit): ((name: String, bytes: ByteArray) -> Unit)? {
    val cb = rememberUpdatedState(onDone)
    val scope = rememberCoroutineScope()
    val pending = remember { mutableStateOf<ByteArray?>(null) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) { uri: Uri? ->
        val bytes = pending.value
        pending.value = null
        if (uri == null || bytes == null) { if (uri != null) cb.value(false); return@rememberLauncherForActivityResult }
        scope.launch {
            val ok = withContext(Dispatchers.IO) {
                runCatching { AndroidPlatform.appContext.contentResolver.openOutputStream(uri)?.use { it.write(bytes); true } ?: false }.getOrDefault(false)
            }
            cb.value(ok)
        }
    }
    return { name, bytes -> pending.value = bytes; runCatching { launcher.launch(name) }.onFailure { pending.value = null; cb.value(false) } }
}
