package org.offark.app.kit

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/** Browser preview: downloading is Android only. */
actual object MapDownload {
    actual val supported: Boolean = false
    actual val state: StateFlow<KitState> = MutableStateFlow(KitState())
    actual suspend fun prepare(zone: KitZone, alsoToKit: Boolean, volume: String, map: Boolean, relief: Boolean) {}
    actual fun start() {}
    actual fun pause() {}
    actual fun cancel() {}
    actual fun reset() {}
}
