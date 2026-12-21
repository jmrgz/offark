package org.offark.app.tools

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow

actual object BleScanner {
    actual val supported = false
    actual fun scan(): Flow<BleAdvert> = emptyFlow()
    actual fun enabled() = false
    actual fun locationOffBlocksScan() = false
}
