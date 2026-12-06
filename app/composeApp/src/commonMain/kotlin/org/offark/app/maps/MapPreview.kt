package org.offark.app.maps

import androidx.compose.ui.graphics.ImageBitmap

/**
 * Home v3 (H2): a small still image of the map around the user's area, for the Home card.
 * Rendered once off-screen (Android: MapLibre MapSnapshotter over the same offline style as the map tab,
 * no GPS, no network) and cached as one PNG in the app's private storage together with its [key];
 * it is drawn again only when the key changes (other zone set, last map position, theme or size).
 * Browser preview: not supported (Home shows a stylised card instead).
 */
expect object MapPreview {
    val supported: Boolean

    /** The cached image for [key], or a fresh render of [style] centred on [lat]/[lon]; null on failure. */
    suspend fun render(style: String, lat: Double, lon: Double, zoom: Double, widthDp: Int, heightDp: Int, key: String): ImageBitmap?

    /** Deletes the cached image (it shows the last map position: "Borrar mis datos"). */
    fun clear()
}
