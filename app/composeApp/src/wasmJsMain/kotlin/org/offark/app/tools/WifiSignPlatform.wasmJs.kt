package org.offark.app.tools

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember

actual object WifiSignOut {
    actual val supported = false
    actual suspend fun start(name: String) = WifiSignResult.FAILED
    actual suspend fun isUp(name: String) = false
    actual fun stop() {}
}

@Composable
actual fun rememberWifiSignPermission(onResult: (Boolean) -> Unit): () -> Unit = remember { { onResult(false) } }
