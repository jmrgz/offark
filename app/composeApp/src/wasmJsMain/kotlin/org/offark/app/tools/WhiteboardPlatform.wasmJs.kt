@file:OptIn(ExperimentalWasmJsInterop::class)

package org.offark.app.tools

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asSkiaBitmap
import org.jetbrains.skia.EncodedImageFormat
import org.jetbrains.skia.Image
import kotlin.io.encoding.Base64

actual fun encodePng(image: ImageBitmap): ByteArray? = runCatching {
    Image.makeFromBitmap(image.asSkiaBitmap()).encodeToData(EncodedImageFormat.PNG)?.bytes
}.getOrNull()

private fun jsDownload(name: String, b64: String): Boolean = js(
    """(() => { try {
        const a = document.createElement('a');
        a.href = 'data:image/png;base64,' + b64; a.download = name;
        document.body.appendChild(a); a.click(); a.remove(); return true;
      } catch (e) { return false; } })()"""
)

@Composable
actual fun rememberPngSaver(onResult: (Boolean?) -> Unit): (fileName: String, png: ByteArray) -> Unit {
    val callback by rememberUpdatedState(onResult)
    return remember { { name: String, png: ByteArray -> callback(jsDownload(name, Base64.encode(png))) } }
}

/** The browser has no share sheet here: the image is downloaded, as with "Save as image". */
@Composable
actual fun rememberPngSharer(onResult: (Boolean) -> Unit): (fileName: String, png: ByteArray) -> Unit {
    val callback by rememberUpdatedState(onResult)
    return remember { { name: String, png: ByteArray -> callback(jsDownload(name, Base64.encode(png))) } }
}

actual fun cleanSharedPngs(all: Boolean) {}
