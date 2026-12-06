package org.offark.app.maps.mine

import androidx.compose.runtime.Composable

/** Browser preview: no recording, no file pickers (the map is "Android only"). */
actual object TrackPlatform {
    actual val supported: Boolean = false
    actual fun start() {}
    actual fun stop() {}
}

@Composable
actual fun rememberGpxPicker(onPicked: (name: String, text: String?) -> Unit): () -> Unit = {}

@Composable
actual fun rememberGpxSaver(onDone: (Boolean) -> Unit): (fileName: String, content: String) -> Unit = { _, _ -> }
