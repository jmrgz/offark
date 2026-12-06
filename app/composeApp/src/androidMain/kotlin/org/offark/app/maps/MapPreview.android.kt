package org.offark.app.maps

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.maplibre.android.camera.CameraPosition
import org.maplibre.android.geometry.LatLng
import org.maplibre.android.maps.Style
import org.maplibre.android.snapshotter.MapSnapshotter
import org.offark.app.platform.AndroidPlatform
import java.io.File
import kotlin.coroutines.resume

actual object MapPreview {
    actual val supported: Boolean = true

    private val dir: File get() = File(AndroidPlatform.appContext.filesDir, "maps").also { it.mkdirs() }
    private val image: File get() = File(dir, "home-preview.png")
    private val keyFile: File get() = File(dir, "home-preview.key")
    private const val TIMEOUT_MS = 15_000L

    actual suspend fun render(style: String, lat: Double, lon: Double, zoom: Double, widthDp: Int, heightDp: Int, key: String): ImageBitmap? {
        cached(key)?.let { return it }
        val ctx = AndroidPlatform.appContext
        val bitmap = withContext(Dispatchers.Main) {
            MapLibreInit.ensure(ctx)
            val options = MapSnapshotter.Options(widthDp, heightDp)
                .withStyleBuilder(Style.Builder().fromJson(style))
                .withCameraPosition(CameraPosition.Builder().target(LatLng(lat, lon)).zoom(zoom).build())
                .withPixelRatio(ctx.resources.displayMetrics.density)
                .withLogo(false)
                .withAttribution(false)
            val snapshotter = MapSnapshotter(ctx, options)
            try {
                withTimeoutOrNull(TIMEOUT_MS) {
                    suspendCancellableCoroutine<Bitmap?> { cont ->
                        cont.invokeOnCancellation { runCatching { snapshotter.cancel() } }
                        snapshotter.start(
                            { snap -> if (cont.isActive) cont.resume(snap.bitmap) },
                            { _ -> if (cont.isActive) cont.resume(null) },
                        )
                    }
                }
            } finally {
                runCatching { snapshotter.cancel() }
            }
        } ?: return null
        withContext(Dispatchers.IO) {
            runCatching {
                val tmp = File(dir, "home-preview.png.tmp")
                tmp.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
                image.delete(); tmp.renameTo(image)
                keyFile.writeText(key)
            }
        }
        return bitmap.asImageBitmap()
    }

    private suspend fun cached(key: String): ImageBitmap? = withContext(Dispatchers.IO) {
        runCatching {
            if (!image.isFile || keyFile.takeIf { it.isFile }?.readText() != key) null
            else BitmapFactory.decodeFile(image.absolutePath)?.asImageBitmap()
        }.getOrNull()
    }

    actual fun clear() {
        runCatching { image.delete(); keyFile.delete() }
    }
}
