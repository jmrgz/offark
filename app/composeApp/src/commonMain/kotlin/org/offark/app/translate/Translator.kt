package org.offark.app.translate

sealed interface TranslateOutcome {
    data class Done(val text: String, val millis: Long, val viaEnglish: Boolean) : TranslateOutcome
    /** No installed model for this pair (not even through English). */
    data object NotInstalled : TranslateOutcome
    /** This build or this phone cannot run the engine (browser preview, 32-bit or x86 phone). */
    data object Unsupported : TranslateOutcome
    data class Failed(val reason: String) : TranslateOutcome
}

/**
 * The translation engine (see Translate.kt). Android: liboffark_translate.so (bergamot-translator through
 * JNI, arm64-v8a only). Browser preview: not available. No network, ever: models are files on the phone.
 * Models are loaded on the first translation and kept until [release] (leaving the tool).
 */
expect object Translator {
    /** The engine is in this build and runs on this device. */
    val supported: Boolean

    /** Directions installed on the phone. */
    suspend fun installed(): List<MtDirection>

    /** Translates [text] (trimmed, at most [MtModels.MAX_CHARS]) from [from] to [to], through English if needed. */
    suspend fun translate(from: String, to: String, text: String): TranslateOutcome

    /** Frees the loaded models (they take ~40-80 MB of RAM). */
    fun release()

    /** Deletes the installed files of the pair [a] <-> [b] from the phone. */
    suspend fun remove(a: String, b: String)
}
