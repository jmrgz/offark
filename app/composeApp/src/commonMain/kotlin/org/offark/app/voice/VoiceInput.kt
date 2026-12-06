package org.offark.app.voice

/*
 * "Preguntar hablando" (F21): the pure part of the microphone button, shared by Pregunta a OffArk
 * and Buscar. The recognizer itself is the phone's (VoicePlatform.kt); OffArk never touches the audio.
 *
 *   Idle ──tap──▶ (no permission yet) Explaining ──Continuar──▶ AskingPermission ──granted──▶ Listening
 *     │                                                                         └─denied──▶ Error
 *     └──tap (permission granted)──▶ Listening ──results──▶ Result (text goes to the field)
 *                                       │ └──partial──▶ Listening(partial)
 *                                       └──error──▶ Error (plain message + what to do)
 */

/** Whether OffArk may use the microphone, as known before tapping. */
enum class MicAccess {
    GRANTED,
    /** Not granted yet: explain why, then show the system dialog. */
    ASK,
    /** Denied with "don't ask again": only the app's system settings can change it. */
    BLOCKED,
}

/** What went wrong, in terms the user can act on. */
enum class VoiceError {
    /** The user said no to the microphone (it can be asked again). */
    PERMISSION_DENIED,
    /** The microphone is blocked for OffArk in the system settings. */
    PERMISSION_BLOCKED,
    /** The phone has no speech recognition service at all. */
    NO_RECOGNIZER,
    /** There is no offline voice pack for the language (and no connection to use the online one). */
    NO_OFFLINE_PACK,
    /** Nothing was said (silence). */
    NOT_HEARD,
    /** Something was said but not understood. */
    NOT_UNDERSTOOD,
    /** The microphone or the recognizer is being used by something else. */
    MIC_BUSY,
    OTHER,
}

/** What the error panel offers. */
enum class VoiceFix {
    /** Tap the microphone again. */
    TRY_AGAIN,
    /** Tap the microphone again: Android will ask for permission again. */
    ALLOW_MIC,
    /** Open OffArk's page in the system settings (Permissions → Microphone). */
    APP_SETTINGS,
    /** Download the offline voice pack in the system settings. */
    VOICE_PACK,
}

sealed interface VoiceState {
    data object Idle : VoiceState
    /** The "why OffArk needs the microphone" note, before the system dialog. */
    data object Explaining : VoiceState
    data object AskingPermission : VoiceState
    /** [stopping]: the user tapped Stop; waiting for the recognizer's last words. */
    data class Listening(val partial: String = "", val stopping: Boolean = false) : VoiceState
    data class Result(val text: String) : VoiceState
    data class Error(val error: VoiceError) : VoiceState
}

sealed interface VoiceEvent {
    data class MicTapped(val access: MicAccess) : VoiceEvent
    data object ExplainAccepted : VoiceEvent
    data object ExplainDismissed : VoiceEvent
    data class PermissionResult(val granted: Boolean, val canAskAgain: Boolean) : VoiceEvent
    data class Partial(val text: String) : VoiceEvent
    /** The recognizer's final candidates, best first. */
    data class Final(val candidates: List<String>) : VoiceEvent
    data class Failed(val error: VoiceError) : VoiceEvent
    /** Leave the screen, close the panel, or cancel listening. */
    data object Cancel : VoiceEvent
}

/** Platform work a transition asks for. */
enum class VoiceEffect { REQUEST_PERMISSION, START, STOP, CANCEL }

data class VoiceTransition(val state: VoiceState, val effect: VoiceEffect? = null)

object VoiceMachine {
    fun next(state: VoiceState, event: VoiceEvent): VoiceTransition = when (event) {
        is VoiceEvent.MicTapped -> when (state) {
            // The mic button doubles as "stop" while listening.
            is VoiceState.Listening ->
                if (state.stopping) VoiceTransition(state) else VoiceTransition(state.copy(stopping = true), VoiceEffect.STOP)
            VoiceState.Explaining, VoiceState.AskingPermission -> VoiceTransition(state)
            else -> when (event.access) {
                MicAccess.GRANTED -> VoiceTransition(VoiceState.Listening(), VoiceEffect.START)
                MicAccess.ASK -> VoiceTransition(VoiceState.Explaining)
                MicAccess.BLOCKED -> VoiceTransition(VoiceState.Error(VoiceError.PERMISSION_BLOCKED))
            }
        }
        VoiceEvent.ExplainAccepted ->
            if (state == VoiceState.Explaining) VoiceTransition(VoiceState.AskingPermission, VoiceEffect.REQUEST_PERMISSION) else VoiceTransition(state)
        VoiceEvent.ExplainDismissed ->
            if (state == VoiceState.Explaining) VoiceTransition(VoiceState.Idle) else VoiceTransition(state)
        is VoiceEvent.PermissionResult -> when {
            state != VoiceState.AskingPermission -> VoiceTransition(state)
            event.granted -> VoiceTransition(VoiceState.Listening(), VoiceEffect.START)
            event.canAskAgain -> VoiceTransition(VoiceState.Error(VoiceError.PERMISSION_DENIED))
            else -> VoiceTransition(VoiceState.Error(VoiceError.PERMISSION_BLOCKED))
        }
        is VoiceEvent.Partial ->
            if (state is VoiceState.Listening) VoiceTransition(state.copy(partial = cleanText(event.text) ?: state.partial)) else VoiceTransition(state)
        is VoiceEvent.Final -> {
            if (state !is VoiceState.Listening) VoiceTransition(state)
            else {
                // Some recognizers send no final text after Stop but did show partial words: keep those.
                val text = bestCandidate(event.candidates) ?: cleanText(state.partial)
                VoiceTransition(if (text != null) VoiceState.Result(text) else VoiceState.Error(VoiceError.NOT_UNDERSTOOD))
            }
        }
        is VoiceEvent.Failed -> when (state) {
            is VoiceState.Listening -> {
                val kept = cleanText(state.partial)
                // Stop pressed after some words and the recognizer then says "nothing matched": use the words.
                if (kept != null && state.stopping && event.error in setOf(VoiceError.NOT_HEARD, VoiceError.NOT_UNDERSTOOD, VoiceError.OTHER))
                    VoiceTransition(VoiceState.Result(kept))
                else VoiceTransition(VoiceState.Error(event.error))
            }
            // Late errors after Cancel / a result are ignored.
            else -> VoiceTransition(state)
        }
        VoiceEvent.Cancel -> when (state) {
            is VoiceState.Listening -> VoiceTransition(VoiceState.Idle, VoiceEffect.CANCEL)
            else -> VoiceTransition(VoiceState.Idle)
        }
    }

    /** First usable candidate, trimmed; null if there is none. */
    fun bestCandidate(candidates: List<String>): String? = candidates.firstNotNullOfOrNull { cleanText(it) }

    /** Collapses spaces; null if nothing is left. */
    fun cleanText(text: String): String? = text.replace(Regex("\\s+"), " ").trim().takeIf { it.isNotEmpty() }

    /** What the error panel offers for [error]. */
    fun fix(error: VoiceError): VoiceFix = when (error) {
        VoiceError.PERMISSION_DENIED -> VoiceFix.ALLOW_MIC
        VoiceError.PERMISSION_BLOCKED -> VoiceFix.APP_SETTINGS
        VoiceError.NO_RECOGNIZER, VoiceError.NO_OFFLINE_PACK -> VoiceFix.VOICE_PACK
        VoiceError.NOT_HEARD, VoiceError.NOT_UNDERSTOOD, VoiceError.MIC_BUSY, VoiceError.OTHER -> VoiceFix.TRY_AGAIN
    }
}

/** android.speech.SpeechRecognizer error codes, mapped to what the user can do about them (pure, tested). */
object AndroidRecognizerErrors {
    const val NETWORK_TIMEOUT = 1
    const val NETWORK = 2
    const val AUDIO = 3
    const val SERVER = 4
    const val CLIENT = 5
    const val SPEECH_TIMEOUT = 6
    const val NO_MATCH = 7
    const val RECOGNIZER_BUSY = 8
    const val INSUFFICIENT_PERMISSIONS = 9
    const val TOO_MANY_REQUESTS = 10
    const val SERVER_DISCONNECTED = 11
    const val LANGUAGE_NOT_SUPPORTED = 12
    const val LANGUAGE_UNAVAILABLE = 13
    const val CANNOT_CHECK_SUPPORT = 14
    const val CANNOT_LISTEN_TO_DOWNLOAD_EVENTS = 15

    fun toVoiceError(code: Int): VoiceError = when (code) {
        // We always ask for offline recognition: a network/server error means the offline pack was missing.
        NETWORK_TIMEOUT, NETWORK, SERVER, SERVER_DISCONNECTED, LANGUAGE_NOT_SUPPORTED, LANGUAGE_UNAVAILABLE -> VoiceError.NO_OFFLINE_PACK
        AUDIO, RECOGNIZER_BUSY -> VoiceError.MIC_BUSY
        SPEECH_TIMEOUT -> VoiceError.NOT_HEARD
        NO_MATCH -> VoiceError.NOT_UNDERSTOOD
        INSUFFICIENT_PERMISSIONS -> VoiceError.PERMISSION_DENIED
        else -> VoiceError.OTHER
    }

    /**
     * The on-device recognizer (Android 13+) has no pack for the language: try once more with the
     * phone's normal recognizer (asked to prefer offline), which may have its own offline pack.
     */
    fun retryWithSystemRecognizer(code: Int, onDevice: Boolean): Boolean =
        onDevice && code in setOf(LANGUAGE_NOT_SUPPORTED, LANGUAGE_UNAVAILABLE, CANNOT_CHECK_SUPPORT, SERVER, SERVER_DISCONNECTED)
}

/**
 * Language tag for the recognizer: the app language, with the phone's region when it is the same
 * language (es-MX, en-IN…), else a usual default region.
 */
fun recognizerLanguage(appLang: String, systemTag: String?): String {
    val lang = appLang.lowercase().ifBlank { "en" }
    val parts = systemTag?.replace('_', '-')?.split('-').orEmpty()
    val sysLang = parts.firstOrNull()?.lowercase()
    val region = parts.drop(1).firstOrNull { (it.length == 2 && it.all(Char::isLetter)) || (it.length == 3 && it.all(Char::isDigit)) }?.uppercase()
    if (sysLang == lang && region != null) return "$lang-$region"
    return when (lang) {
        "es" -> "es-ES"
        "en" -> "en-US"
        "fr" -> "fr-FR"
        "pt" -> "pt-BR"
        else -> lang
    }
}
