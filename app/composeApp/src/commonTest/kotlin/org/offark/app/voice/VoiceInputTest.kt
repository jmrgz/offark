package org.offark.app.voice

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** F21 "Preguntar hablando": the microphone's state machine and the plain error mapping. */
class VoiceInputTest {
    private fun run(vararg events: VoiceEvent, from: VoiceState = VoiceState.Idle): List<VoiceTransition> {
        var s = from
        return events.map { e -> VoiceMachine.next(s, e).also { s = it.state } }
    }

    @Test
    fun permissionGrantedListensAndDeliversText() {
        val t = run(
            VoiceEvent.MicTapped(MicAccess.GRANTED),
            VoiceEvent.Partial("cómo hago"),
            VoiceEvent.Partial("  cómo hago   potable "),
            VoiceEvent.Final(listOf("  ", "¿Cómo hago potable el agua?", "como hago potable el agua")),
        )
        assertEquals(VoiceTransition(VoiceState.Listening(), VoiceEffect.START), t[0])
        assertEquals(VoiceState.Listening("cómo hago potable"), t[2].state)
        assertEquals(VoiceState.Result("¿Cómo hago potable el agua?"), t[3].state)
        assertNull(t[3].effect)
    }

    @Test
    fun firstTapExplainsThenAsksOnce() {
        val t = run(
            VoiceEvent.MicTapped(MicAccess.ASK),
            VoiceEvent.MicTapped(MicAccess.ASK), // a second tap while the note is open changes nothing
            VoiceEvent.ExplainAccepted,
            VoiceEvent.PermissionResult(granted = true, canAskAgain = true),
        )
        assertEquals(VoiceTransition(VoiceState.Explaining), t[0])
        assertEquals(VoiceTransition(VoiceState.Explaining), t[1])
        assertEquals(VoiceTransition(VoiceState.AskingPermission, VoiceEffect.REQUEST_PERMISSION), t[2])
        assertEquals(VoiceTransition(VoiceState.Listening(), VoiceEffect.START), t[3])
    }

    @Test
    fun notNowDoesNotAsk() {
        val t = run(VoiceEvent.MicTapped(MicAccess.ASK), VoiceEvent.ExplainDismissed)
        assertEquals(VoiceTransition(VoiceState.Idle), t[1])
    }

    @Test
    fun deniedAndBlocked() {
        val denied = run(VoiceEvent.MicTapped(MicAccess.ASK), VoiceEvent.ExplainAccepted, VoiceEvent.PermissionResult(false, canAskAgain = true))
        assertEquals(VoiceState.Error(VoiceError.PERMISSION_DENIED), denied.last().state)
        val blocked = run(VoiceEvent.MicTapped(MicAccess.ASK), VoiceEvent.ExplainAccepted, VoiceEvent.PermissionResult(false, canAskAgain = false))
        assertEquals(VoiceState.Error(VoiceError.PERMISSION_BLOCKED), blocked.last().state)
        // Already blocked: no dialog at all, straight to "open the settings".
        assertEquals(VoiceTransition(VoiceState.Error(VoiceError.PERMISSION_BLOCKED)), run(VoiceEvent.MicTapped(MicAccess.BLOCKED)).single())
        // From an error, a new tap with permission starts listening.
        assertEquals(VoiceEffect.START, run(VoiceEvent.MicTapped(MicAccess.GRANTED), from = VoiceState.Error(VoiceError.PERMISSION_DENIED)).single().effect)
    }

    @Test
    fun tapWhileListeningStopsOnce() {
        val t = run(VoiceEvent.MicTapped(MicAccess.GRANTED), VoiceEvent.MicTapped(MicAccess.GRANTED), VoiceEvent.MicTapped(MicAccess.GRANTED))
        assertEquals(VoiceTransition(VoiceState.Listening(stopping = true), VoiceEffect.STOP), t[1])
        assertEquals(VoiceTransition(VoiceState.Listening(stopping = true)), t[2])
    }

    @Test
    fun stopKeepsPartialWordsWhenNoFinalText() {
        val t = run(
            VoiceEvent.MicTapped(MicAccess.GRANTED), VoiceEvent.Partial("sangra mucho"),
            VoiceEvent.MicTapped(MicAccess.GRANTED), VoiceEvent.Failed(VoiceError.NOT_UNDERSTOOD),
        )
        assertEquals(VoiceState.Result("sangra mucho"), t.last().state)
        val empty = run(VoiceEvent.MicTapped(MicAccess.GRANTED), VoiceEvent.Partial("norte"), VoiceEvent.Final(emptyList()))
        assertEquals(VoiceState.Result("norte"), empty.last().state)
        val nothing = run(VoiceEvent.MicTapped(MicAccess.GRANTED), VoiceEvent.Final(listOf("", " ")))
        assertEquals(VoiceState.Error(VoiceError.NOT_UNDERSTOOD), nothing.last().state)
    }

    @Test
    fun errorsWhileListeningShowAndLateOnesAreIgnored() {
        val t = run(VoiceEvent.MicTapped(MicAccess.GRANTED), VoiceEvent.Failed(VoiceError.NO_OFFLINE_PACK))
        assertEquals(VoiceState.Error(VoiceError.NO_OFFLINE_PACK), t.last().state)
        // Cancel while listening stops the recognizer; anything it sends afterwards is ignored.
        val c = run(
            VoiceEvent.MicTapped(MicAccess.GRANTED), VoiceEvent.Cancel,
            VoiceEvent.Failed(VoiceError.OTHER), VoiceEvent.Final(listOf("hola")), VoiceEvent.Partial("x"),
        )
        assertEquals(VoiceTransition(VoiceState.Idle, VoiceEffect.CANCEL), c[1])
        assertTrue(c.drop(2).all { it == VoiceTransition(VoiceState.Idle) })
        // Closing an error panel.
        assertEquals(VoiceTransition(VoiceState.Idle), run(VoiceEvent.Cancel, from = VoiceState.Error(VoiceError.MIC_BUSY)).single())
        // A permission answer that arrives when nothing asked is ignored.
        assertEquals(VoiceTransition(VoiceState.Idle), run(VoiceEvent.PermissionResult(true, true)).single())
    }

    @Test
    fun everyErrorHasAPlainFix() {
        assertEquals(VoiceFix.VOICE_PACK, VoiceMachine.fix(VoiceError.NO_OFFLINE_PACK))
        assertEquals(VoiceFix.VOICE_PACK, VoiceMachine.fix(VoiceError.NO_RECOGNIZER))
        assertEquals(VoiceFix.APP_SETTINGS, VoiceMachine.fix(VoiceError.PERMISSION_BLOCKED))
        assertEquals(VoiceFix.ALLOW_MIC, VoiceMachine.fix(VoiceError.PERMISSION_DENIED))
        listOf(VoiceError.NOT_HEARD, VoiceError.NOT_UNDERSTOOD, VoiceError.MIC_BUSY, VoiceError.OTHER)
            .forEach { assertEquals(VoiceFix.TRY_AGAIN, VoiceMachine.fix(it), it.name) }
    }

    @Test
    fun androidErrorCodes() {
        val e = AndroidRecognizerErrors
        // Asked for offline: a network/server error means "no offline pack".
        listOf(e.NETWORK, e.NETWORK_TIMEOUT, e.SERVER, e.SERVER_DISCONNECTED, e.LANGUAGE_NOT_SUPPORTED, e.LANGUAGE_UNAVAILABLE)
            .forEach { assertEquals(VoiceError.NO_OFFLINE_PACK, e.toVoiceError(it), "code $it") }
        assertEquals(VoiceError.NOT_HEARD, e.toVoiceError(e.SPEECH_TIMEOUT))
        assertEquals(VoiceError.NOT_UNDERSTOOD, e.toVoiceError(e.NO_MATCH))
        assertEquals(VoiceError.MIC_BUSY, e.toVoiceError(e.AUDIO))
        assertEquals(VoiceError.MIC_BUSY, e.toVoiceError(e.RECOGNIZER_BUSY))
        assertEquals(VoiceError.PERMISSION_DENIED, e.toVoiceError(e.INSUFFICIENT_PERMISSIONS))
        assertEquals(VoiceError.OTHER, e.toVoiceError(e.CLIENT))
        assertEquals(VoiceError.OTHER, e.toVoiceError(999))
        assertTrue(e.retryWithSystemRecognizer(e.LANGUAGE_UNAVAILABLE, onDevice = true))
        assertFalse(e.retryWithSystemRecognizer(e.LANGUAGE_UNAVAILABLE, onDevice = false))
        assertFalse(e.retryWithSystemRecognizer(e.NO_MATCH, onDevice = true))
    }

    @Test
    fun languageFollowsTheApp() {
        assertEquals("es-MX", recognizerLanguage("es", "es-MX"))
        assertEquals("es-ES", recognizerLanguage("es", "en-GB")) // app in Spanish on an English phone
        assertEquals("en-GB", recognizerLanguage("en", "en_GB"))
        assertEquals("en-US", recognizerLanguage("en", "es-ES"))
        assertEquals("es-ES", recognizerLanguage("es", null))
        assertEquals("es-419", recognizerLanguage("es", "es-419")) // Latin American Spanish
        assertEquals("es-ES", recognizerLanguage("es", "es-Latn")) // script, no region
        assertEquals("fr-FR", recognizerLanguage("fr", "de-DE"))
        assertEquals("fr-CA", recognizerLanguage("fr", "fr-CA"))
        assertEquals("pt-BR", recognizerLanguage("pt", "es-ES"))
        assertEquals("pt-PT", recognizerLanguage("pt", "pt-PT"))
    }
}
