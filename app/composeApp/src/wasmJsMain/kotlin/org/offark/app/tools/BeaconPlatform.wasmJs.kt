package org.offark.app.tools

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow

actual object BeaconRadio {
    actual val supported = false
    actual suspend fun start(message: ByteArray) = BeaconResult.FAILED
    actual fun stop() {}
    actual fun scan(): Flow<BeaconSeen> = emptyFlow()
}
