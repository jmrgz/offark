package org.offark.app.tools

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow

actual object BeaconRadio {
    actual val supported = false
    actual suspend fun start(message: ByteArray) = BeaconResult.FAILED
    actual fun stop() {}
    actual fun scan(): Flow<BeaconSeen> = emptyFlow()
}

@Composable
actual fun rememberBeaconPermission(onResult: (Boolean) -> Unit): () -> Unit = remember { { onResult(false) } }
