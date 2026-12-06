package org.offark.app.maps

import androidx.compose.ui.graphics.ImageBitmap

actual object MapPreview {
    actual val supported: Boolean = false
    actual suspend fun render(style: String, lat: Double, lon: Double, zoom: Double, widthDp: Int, heightDp: Int, key: String): ImageBitmap? = null
    actual fun clear() {}
}
