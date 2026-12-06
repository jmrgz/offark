package org.offark.app.kit

import androidx.compose.runtime.Composable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/** Browser preview: preparing a kit is Android only ("solo Android"). */
actual object KitEngine {
    actual val supported: Boolean = false
    private val _state = MutableStateFlow(KitState(message = "solo Android"))
    actual val state: StateFlow<KitState> = _state
    actual fun network(): KitNetwork = KitNetwork(connected = false, wifi = false, metered = false)
    actual suspend fun folder(): KitFolder = KitFolder.Unavailable
    actual suspend fun prepare(request: KitRequest) {}
    actual fun start() {}
    actual fun pause() {}
    actual fun cancel() {}
    actual fun reset() {}
    actual fun notificationPermissionNeeded(): String? = null
    actual fun battery(): KitBattery? = null
}

@Composable
actual fun rememberNotificationPermissionRequest(onResult: (Boolean) -> Unit): () -> Unit = { onResult(false) }

@Composable
actual fun rememberKitFolderPicker(onResult: (Boolean) -> Unit): () -> Unit = { onResult(false) }
