package org.offark.app.lock

import androidx.compose.runtime.Composable

actual object BiometricUnlock {
    actual fun available(): Boolean = false

    @Composable
    actual fun rememberPrompt(title: String, negative: String, onSuccess: () -> Unit): (() -> Unit)? = null
}
