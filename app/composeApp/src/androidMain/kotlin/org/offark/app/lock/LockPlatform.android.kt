package org.offark.app.lock

import android.content.Context
import android.hardware.biometrics.BiometricManager
import android.hardware.biometrics.BiometricPrompt
import android.os.Build
import android.os.CancellationSignal
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import org.offark.app.platform.AndroidPlatform

actual object BiometricUnlock {
    private const val AUTH = BiometricManager.Authenticators.BIOMETRIC_WEAK

    actual fun available(): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return false
        val bm = AndroidPlatform.appContext.getSystemService(BiometricManager::class.java) ?: return false
        return bm.canAuthenticate(AUTH) == BiometricManager.BIOMETRIC_SUCCESS
    }

    @Composable
    actual fun rememberPrompt(title: String, negative: String, onSuccess: () -> Unit): (() -> Unit)? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return null
        val ctx = LocalContext.current
        return remember(ctx, title, negative) { { show(ctx, title, negative, onSuccess) } }
    }

    private fun show(ctx: Context, title: String, negative: String, onSuccess: () -> Unit) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R || !available()) return
        val executor = ctx.mainExecutor
        val prompt = BiometricPrompt.Builder(ctx)
            .setTitle(title)
            .setAllowedAuthenticators(AUTH)
            .setNegativeButton(negative, executor) { _, _ -> }
            .build()
        runCatching {
            prompt.authenticate(CancellationSignal(), executor, object : BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult?) = onSuccess()
            })
        }
    }
}
