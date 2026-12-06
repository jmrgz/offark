package org.offark.app.voice

import androidx.compose.runtime.Composable

/** Callbacks from [VoiceRecognizer.start]; always on the main/UI thread. */
interface VoiceListener {
    fun onPartial(text: String)
    /** Final candidates, best first (may be empty). */
    fun onResults(candidates: List<String>)
    fun onError(error: VoiceError)
    /** Listening was cut by the platform (app sent to the background). */
    fun onInterrupted() {}
}

/**
 * The phone's own speech recognizer (F21), asked for offline recognition.
 * Android: android.speech.SpeechRecognizer. On Android 13+ the on-device recognizer when the phone
 * has one; otherwise the default recognizer with EXTRA_PREFER_OFFLINE. The audio is handled by the
 * system service: OffArk never records, stores or sends it (no network code here).
 * Browser preview: not supported (the mic button is hidden).
 */
expect object VoiceRecognizer {
    /** False where there is no microphone feature at all (the UI hides the button). */
    val supported: Boolean
    fun hasPermission(): Boolean
    /** The phone's own language tag (e.g. "es-MX"), not the app's override; null if unknown. */
    fun systemLanguageTag(): String?
    /** Starts listening in [languageTag]. Replaces anything already listening; stops read-aloud. */
    fun start(languageTag: String, listener: VoiceListener)
    /** Stop listening and deliver what was heard. */
    fun stop()
    /** Stop and forget (no more callbacks). */
    fun cancel()
    /** Opens the system voice input settings (offline speech pack). False if not possible. */
    fun openVoiceSettings(): Boolean
    /** Opens OffArk's page in the system settings (to allow the microphone). False if not possible. */
    fun openAppSettings(): Boolean
}

/**
 * Returns a function that shows the system microphone dialog (RECORD_AUDIO). [onResult] gets whether it
 * was granted and whether Android will ask again (false = "don't ask again").
 */
@Composable
expect fun rememberMicPermissionRequest(onResult: (granted: Boolean, canAskAgain: Boolean) -> Unit): () -> Unit
