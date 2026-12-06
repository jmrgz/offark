package org.offark.app.llm

/*
 * "Respuesta con IA" (F19): the engine as the UI sees it. Android "OffArk + IA" build: llama.cpp through JNI
 * (androidMain LocalLlm, native/llama-android). Normal Android build and browser preview: not available, and
 * the AI buttons are not shown. No network, ever.
 */

/** Why there is no answer (each one has a plain sentence in the UI, strings `llm_err_*`). */
enum class LlmError {
    /** This build or this phone cannot run the engine (normal APK, browser, 32-bit or x86 phone, Android < 9). */
    UNSUPPORTED,
    /** No model on the phone. */
    NO_MODEL,
    /** The phone has too little RAM for any installed model. */
    PHONE_TOO_SMALL,
    /** Not enough free RAM right now: close other apps. */
    LOW_MEMORY,
    /** The phone is too hot: wait and try again. */
    TOO_HOT,
    /** Too slow on this phone (or the phone throttled): stopped. */
    TOO_SLOW,
    /** The model file could not be loaded (damaged, unsupported). */
    LOAD_FAILED,
    /** The text does not fit the model's context (a smaller model was picked for lack of free RAM). */
    TOO_LONG,
    FAILED,
}

sealed interface LlmOutcome {
    /** Finished (or stopped by the user: [stopped]). */
    data class Done(val text: String, val stopped: Boolean, val millis: Long, val pieces: Int) : LlmOutcome
    data class Failed(val error: LlmError, val detail: String = "", val partial: String = "") : LlmOutcome
}

/** What the screen needs to know before offering "Respuesta con IA". */
sealed interface LlmReadiness {
    data object Unsupported : LlmReadiness
    /** No usable model on the phone; [recommended] is the one to get for this phone's RAM (free licence). */
    data class NoModel(val recommended: LlmModelSpec?, val phoneTooSmall: Boolean) : LlmReadiness
    data class Ready(val model: InstalledModel) : LlmReadiness
}

expect object LocalLlm {
    /** The engine is in this build and can run on this phone. */
    val supported: Boolean

    /** Total RAM of the phone, MB (0 = unknown). */
    fun totalRamMb(): Long

    /** GGUF models copied to the phone (Mi kit → "Instalar en el móvil"), identified with the catalogue. */
    suspend fun installed(specs: List<LlmModelSpec>): List<InstalledModel>

    /**
     * Generates an answer for [prompt] with the best installed model for this phone, streaming the text to
     * [onText] (the whole text so far). Cancelling the coroutine, or [stop], stops it and returns what was written.
     */
    suspend fun generate(installed: List<InstalledModel>, prompt: LlmPrompt, onText: (String) -> Unit): LlmOutcome

    /** Stops a running generation (from any thread). */
    fun stop()

    /** Frees the loaded model (hundreds of MB of RAM): when leaving the screen. */
    fun release()
}

/** Incremental UTF-8 decoder: the engine streams raw bytes, and a character may be split between two pieces. */
class Utf8Stream {
    private var pending = ByteArray(0)

    /** Text of [bytes] plus the bytes kept from before; an incomplete character at the end waits for the next call. */
    fun feed(bytes: ByteArray): String {
        val all = if (pending.isEmpty()) bytes else pending + bytes
        val cut = completeLength(all)
        pending = all.copyOfRange(cut, all.size)
        return all.copyOfRange(0, cut).decodeToString()
    }

    /** Whatever is left (an incomplete character becomes U+FFFD). */
    fun finish(): String = pending.decodeToString().also { pending = ByteArray(0) }

    private fun completeLength(b: ByteArray): Int {
        // Look back at most 3 bytes for the start of the last character.
        var i = b.size - 1
        var back = 0
        while (i >= 0 && back < 4) {
            val c = b[i].toInt() and 0xFF
            if (c and 0xC0 != 0x80) {
                val need = when {
                    c < 0x80 -> 1
                    c and 0xE0 == 0xC0 -> 2
                    c and 0xF0 == 0xE0 -> 3
                    c and 0xF8 == 0xF0 -> 4
                    else -> 1 // invalid lead byte: let the decoder replace it
                }
                return if (b.size - i >= need) b.size else i
            }
            i--; back++
        }
        return b.size
    }
}

/**
 * Watches a running generation and says when to give up (the phone is too slow, or throttling because it
 * is hot): no first word after [FIRST_PIECE_MS] (plus [MS_PER_PROMPT_CHAR] for each character of a long
 * prompt: reading a text takes time), fewer than [MIN_PIECES_PER_S] after [GRACE_MS] of writing, or more than
 * [MAX_MS] (plus the same) in total. Pure: the platform feeds it the clock and the counts.
 */
class LlmWatch(private val startMs: Long, promptChars: Int = 0) {
    private val reading = promptChars.coerceAtLeast(0) * MS_PER_PROMPT_CHAR
    private var firstPieceMs = -1L
    private var pieces = 0

    fun onPiece(nowMs: Long) {
        if (firstPieceMs < 0) firstPieceMs = nowMs
        pieces++
    }

    /** True when the answer should be stopped as too slow. */
    fun tooSlow(nowMs: Long): Boolean {
        val total = nowMs - startMs
        if (total > MAX_MS + reading) return true
        if (firstPieceMs < 0) return total > FIRST_PIECE_MS + reading
        val writing = nowMs - firstPieceMs
        return writing > GRACE_MS && pieces * 1000.0 / writing < MIN_PIECES_PER_S
    }

    companion object {
        /** Reading a short prompt (~500 tokens) on a slow phone: up to a minute and a half. */
        const val FIRST_PIECE_MS = 90_000L
        /** A long text on top: ≈ 15 tokens/s of reading on a slow phone, 3 characters per token. */
        const val MS_PER_PROMPT_CHAR = 22L
        const val GRACE_MS = 20_000L
        const val MIN_PIECES_PER_S = 0.8
        const val MAX_MS = 240_000L
    }
}
