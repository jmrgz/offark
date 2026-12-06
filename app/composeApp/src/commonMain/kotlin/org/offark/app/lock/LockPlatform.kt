package org.offark.app.lock

import androidx.compose.runtime.Composable

/**
 * Optional fingerprint/face unlock (F38). Android 11+ only, with the framework
 * `android.hardware.biometrics.BiometricPrompt` (no androidx.biometric dependency; USE_BIOMETRIC is an
 * install-time permission). The PIN always works as well; the panic PIN only through the keypad.
 */
expect object BiometricUnlock {
    /** True when the device has a biometric enrolled that the app can use. */
    fun available(): Boolean

    /** Returns a function that shows the system prompt; [onSuccess] runs only when it succeeds. Null if unavailable. */
    @Composable
    fun rememberPrompt(title: String, negative: String, onSuccess: () -> Unit): (() -> Unit)?
}
