package org.offark.app.sentinel

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.graphics.ImageFormat
import android.hardware.camera2.CameraCaptureSession
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraDevice
import android.hardware.camera2.CameraManager
import android.hardware.camera2.CaptureRequest
import android.media.Image
import android.media.ImageReader
import android.os.Handler
import android.os.HandlerThread
import android.os.SystemClock
import android.util.Range
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberUpdatedState
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow

@Composable
actual fun rememberCameraPermissionRequest(onResult: (Boolean) -> Unit): () -> Unit {
    val cb = rememberUpdatedState(onResult)
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { cb.value(it) }
    return { launcher.launch(Manifest.permission.CAMERA) }
}

/**
 * The sentinel's camera (F45): Camera2, the back camera at its smallest useful size, no preview. Each frame
 * is shrunk at once to [MotionDetector.W] x [MotionDetector.H] grey levels and the image is closed: nothing
 * is saved or sent, and the frames never leave this phone (only "motion 12 %" does).
 */
internal object SentinelCamera {
    /** Time between frames handed on (~2 a second: enough for a person walking in, light on the battery). */
    private const val FRAME_MS = 500L

    fun hasCamera(ctx: Context): Boolean =
        runCatching { ctx.getSystemService(CameraManager::class.java)?.cameraIdList?.isNotEmpty() == true }.getOrDefault(false)

    /** The back camera's sensor orientation (the same camera [frames] opens). */
    fun rotation(ctx: Context): Int = runCatching {
        val cm = ctx.getSystemService(CameraManager::class.java)!!
        val ids = cm.cameraIdList.toList()
        val id = ids.firstOrNull { cm.getCameraCharacteristics(it).get(CameraCharacteristics.LENS_FACING) == CameraCharacteristics.LENS_FACING_BACK } ?: ids.first()
        cm.getCameraCharacteristics(id).get(CameraCharacteristics.SENSOR_ORIENTATION) ?: 0
    }.getOrDefault(0)

    /**
     * Tiny grey pictures of [w] x [h] every [frameMs]. The sentinel uses the defaults (slowest frame rate: battery);
     * [fast] picks the fastest frame rate instead (reading Morse from a light, F66).
     */
    @SuppressLint("MissingPermission") // checked by the caller (SentinelPlatform.cameraPermission)
    fun frames(ctx: Context, w: Int = MotionDetector.W, h: Int = MotionDetector.H, frameMs: Long = FRAME_MS, fast: Boolean = false): Flow<ByteArray> = callbackFlow {
        val cm = ctx.getSystemService(CameraManager::class.java)
        val ids = runCatching { cm?.cameraIdList?.toList() }.getOrNull().orEmpty()
        val id = ids.firstOrNull { runCatching { cm!!.getCameraCharacteristics(it).get(CameraCharacteristics.LENS_FACING) }.getOrNull() == CameraCharacteristics.LENS_FACING_BACK }
            ?: ids.firstOrNull()
        if (cm == null || id == null) { close(); return@callbackFlow }
        val chars = cm.getCameraCharacteristics(id)
        val sizes = chars.get(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP)?.getOutputSizes(ImageFormat.YUV_420_888).orEmpty()
        // The smallest size at least 160 wide (a 64x48 picture needs no more); else the smallest
        val size = sizes.filter { it.width >= 160 && it.height >= 120 }.minByOrNull { it.width * it.height } ?: sizes.minByOrNull { it.width * it.height }
        if (size == null) { close(); return@callbackFlow }
        // The slowest frame rate the camera offers: less battery, longer exposure in the dark
        val ranges = chars.get(CameraCharacteristics.CONTROL_AE_AVAILABLE_TARGET_FPS_RANGES)
        val fps: Range<Int>? = if (fast) ranges?.maxByOrNull { it.upper * 100 + it.lower } else ranges?.minByOrNull { it.upper * 100 + it.lower }

        val thread = HandlerThread("OffArkSentinelCam").apply { start() }
        val handler = Handler(thread.looper)
        val reader = ImageReader.newInstance(size.width, size.height, ImageFormat.YUV_420_888, 2)
        var lastAt = 0L
        reader.setOnImageAvailableListener({ r ->
            val img = runCatching { r.acquireLatestImage() }.getOrNull() ?: return@setOnImageAvailableListener
            try {
                val now = SystemClock.elapsedRealtime()
                if (now - lastAt >= frameMs) { lastAt = now; trySend(shrink(img, w, h)) }
            } finally { img.close() }
        }, handler)

        var device: CameraDevice? = null
        var session: CameraCaptureSession? = null
        val opened = runCatching {
            cm.openCamera(id, object : CameraDevice.StateCallback() {
                override fun onOpened(d: CameraDevice) {
                    device = d
                    @Suppress("DEPRECATION")
                    runCatching {
                        d.createCaptureSession(listOf(reader.surface), object : CameraCaptureSession.StateCallback() {
                            override fun onConfigured(s: CameraCaptureSession) {
                                session = s
                                runCatching {
                                    val req = d.createCaptureRequest(CameraDevice.TEMPLATE_PREVIEW).apply {
                                        addTarget(reader.surface)
                                        if (fps != null) set(CaptureRequest.CONTROL_AE_TARGET_FPS_RANGE, fps)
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

    /** The Y (brightness) plane averaged into W x H cells. */
    private fun shrink(img: Image, w: Int, h: Int): ByteArray {
        val out = ByteArray(w * h)
        val plane = img.planes[0]
        val buf = plane.buffer
        val row = plane.rowStride
        val px = plane.pixelStride
        val iw = img.width
        val ih = img.height
        for (cy in 0 until h) {
            val y0 = cy * ih / h
            val y1 = maxOf(y0 + 1, (cy + 1) * ih / h)
            for (cx in 0 until w) {
                val x0 = cx * iw / w
                val x1 = maxOf(x0 + 1, (cx + 1) * iw / w)
                var sum = 0
                var count = 0
                // Every other pixel each way: plenty for an average
                var y = y0
                while (y < y1) {
                    var x = x0
                    while (x < x1) {
                        sum += buf.get(y * row + x * px).toInt() and 0xFF
                        count++
                        x += 2
                    }
                    y += 2
                }
                out[cy * w + cx] = (if (count == 0) 0 else sum / count).toByte()
            }
        }
        return out
    }
}
