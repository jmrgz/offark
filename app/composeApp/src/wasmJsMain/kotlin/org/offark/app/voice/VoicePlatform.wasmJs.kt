package org.offark.app.voice

import androidx.compose.runtime.Composable

/*
 * Browser preview: no voice input. The Web Speech recognizer of most browsers sends the audio to an
 * online service, so it is not used; the mic button is hidden (supported = false).
 */
actual object VoiceRecognizer {
    actual val supported: Boolean = false
    actual fun hasPermission(): Boolean = false
    actual fun systemLanguageTag(): String? = null
    actual fun start(languageTag: String, listener: VoiceListener) { listener.onError(VoiceError.NO_RECOGNIZER) }
    actual fun stop() {}
    actual fun cancel() {}
    actual fun openVoiceSettings(): Boolean = false
    actual fun openAppSettings(): Boolean = false
}

@Composable
actual fun rememberMicPermissionRequest(onResult: (granted: Boolean, canAskAgain: Boolean) -> Unit): () -> Unit = { onResult(false, false) }
