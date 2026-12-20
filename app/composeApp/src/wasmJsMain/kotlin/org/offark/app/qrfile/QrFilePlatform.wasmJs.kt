package org.offark.app.qrfile

import androidx.compose.runtime.Composable
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow

actual object QrCamera {
    actual val supported = false
    actual fun frames(): Flow<QrSeen> = emptyFlow()
}

@Composable
actual fun rememberAnyFilePicker(
    maxBytes: Int,
    onPhoto: ((name: String, size: Long, options: List<PhotoOption>) -> Unit)?,
    onPicked: (name: String, bytes: ByteArray?) -> Unit,
): (() -> Unit)? = null

@Composable
actual fun rememberAnyFileSaver(onDone: (Boolean) -> Unit): ((name: String, bytes: ByteArray) -> Unit)? = null
