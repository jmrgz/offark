package org.offark.app.platform

/** Whether an OFFLINE voice for a language can be used right now. */
enum class VoiceStatus {
    /** An installed, on-device voice exists. */
    READY,
    /** The engine works but has no installed offline voice for the language (or only a network voice). */
    MISSING,
    /** No text-to-speech engine at all (or it failed to start). */
    NO_ENGINE,
}

/** Callbacks from [Speech.speak]; always called on the main/UI thread. */
interface SpeechListener {
    /** Chunk [index] of the list passed to speak() started. */
    fun onChunk(index: Int)
    /** The last chunk finished (not called after stop()). */
    fun onDone()
    fun onError()
    /** Speech was cut by the platform (app sent to the background). */
    fun onInterrupted() {}
}

/**
 * Text-to-speech, offline only.
 * Android: android.speech.tts.TextToSpeech with an installed voice whose
 * isNetworkConnectionRequired is false (the app has no INTERNET permission anyway; picking an
 * on-device voice also keeps the engine from sending the text to a server).
 * Browser preview: Web Speech API (speechSynthesis), local voices only; hidden if absent.
 * Speech only runs while the app is in the foreground (MainActivity.onStop stops it).
 */
expect object Speech {
    /** False if the platform has no speech API at all (the UI then hides the buttons). */
    val supported: Boolean
    suspend fun voiceStatus(lang: String): VoiceStatus
    /** Speaks chunks[from..] in [lang] at [rate] (1.0 = normal). Replaces anything already speaking. */
    fun speak(chunks: List<String>, from: Int, lang: String, rate: Float, listener: SpeechListener)
    fun stop()
    /** Opens the system text-to-speech settings (to install voices). False if not possible. */
    fun openSettings(): Boolean
}
