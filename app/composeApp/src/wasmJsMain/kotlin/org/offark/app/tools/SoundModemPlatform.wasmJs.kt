package org.offark.app.tools

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow

actual object ModemAudio {
    actual val supported = false
    actual fun micPermission() = false
    actual suspend fun play(samples: ShortArray, rate: Int) {}
    actual fun listen(rate: Int): Flow<ShortArray> = emptyFlow()
}
