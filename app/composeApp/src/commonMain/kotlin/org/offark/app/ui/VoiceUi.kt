package org.offark.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.stringResource
import org.offark.app.data.AppSettings
import org.offark.app.generated.resources.*
import org.offark.app.platform.KeyValueStore
import org.offark.app.platform.Speech
import org.offark.app.platform.VoiceStatus
import org.offark.app.voice.MicAccess
import org.offark.app.voice.VoiceEffect
import org.offark.app.voice.VoiceError
import org.offark.app.voice.VoiceEvent
import org.offark.app.voice.VoiceFix
import org.offark.app.voice.VoiceListener
import org.offark.app.voice.VoiceMachine
import org.offark.app.voice.VoiceRecognizer
import org.offark.app.voice.VoiceState
import org.offark.app.voice.recognizerLanguage

/*
 * F21 "Preguntar hablando": the microphone button of Pregunta a OffArk and Buscar, its panel
 * (listening / plain error + what to do) and the "Escuchar" button for an answer passage.
 */

/** Drives [VoiceMachine] with the phone's recognizer; the recognized text goes to [onText]. */
class VoiceAsk internal constructor(
    private val onText: (String) -> Unit,
    private val onListen: () -> Unit,
) {
    var state by mutableStateOf<VoiceState>(VoiceState.Idle)
        private set
    internal var requestPermission: () -> Unit = {}

    private val listener = object : VoiceListener {
        override fun onPartial(text: String) = dispatch(VoiceEvent.Partial(text))
        override fun onResults(candidates: List<String>) = dispatch(VoiceEvent.Final(candidates))
        override fun onError(error: VoiceError) = dispatch(VoiceEvent.Failed(error))
        override fun onInterrupted() = dispatch(VoiceEvent.Cancel)
    }

    fun tap() {
        val access = when {
            VoiceRecognizer.hasPermission() -> MicAccess.GRANTED
            KeyValueStore.get(BLOCKED_KEY) == "1" -> MicAccess.BLOCKED
            else -> MicAccess.ASK
        }
        if (access == MicAccess.GRANTED) KeyValueStore.put(BLOCKED_KEY, null)
        dispatch(VoiceEvent.MicTapped(access))
    }

    fun dispatch(event: VoiceEvent) {
        if (event is VoiceEvent.PermissionResult) KeyValueStore.put(BLOCKED_KEY, if (!event.granted && !event.canAskAgain) "1" else null)
        val before = state
        val t = VoiceMachine.next(before, event)
        state = t.state
        when (t.effect) {
            VoiceEffect.REQUEST_PERMISSION -> requestPermission()
            VoiceEffect.START -> {
                onListen()
                VoiceRecognizer.start(recognizerLanguage(AppSettings.effectiveLanguage, VoiceRecognizer.systemLanguageTag()), listener)
            }
            VoiceEffect.STOP -> VoiceRecognizer.stop()
            VoiceEffect.CANCEL -> VoiceRecognizer.cancel()
            null -> Unit
        }
        val s = state
        if (s is VoiceState.Result && s != before) onText(s.text)
    }

    fun cancel() = dispatch(VoiceEvent.Cancel)

    val listening: Boolean get() = state is VoiceState.Listening

    private companion object {
        const val BLOCKED_KEY = "voice.mic.blocked"
    }
}

/** Null where there is no voice input (browser preview): the screens then show no mic at all. */
@Composable
fun rememberVoiceAsk(onText: (String) -> Unit, onListen: () -> Unit = {}): VoiceAsk? {
    if (!VoiceRecognizer.supported) return null
    val text = rememberUpdatedState(onText)
    val listen = rememberUpdatedState(onListen)
    val voice = remember { VoiceAsk({ text.value(it) }, { listen.value() }) }
    voice.requestPermission = rememberMicPermissionRequestFor(voice)
    DisposableEffect(voice) { onDispose { voice.cancel() } }
    return voice
}

@Composable
private fun rememberMicPermissionRequestFor(voice: VoiceAsk): () -> Unit =
    org.offark.app.voice.rememberMicPermissionRequest { granted, again -> voice.dispatch(VoiceEvent.PermissionResult(granted, again)) }

/** Microphone icon for the trailing side of a text field (a stop square while listening). */
@Composable
fun MicButton(voice: VoiceAsk) {
    val listening = voice.listening
    IconButton(onClick = { voice.tap() }) {
        Icon(
            painterResource(if (listening) Res.drawable.ic_stop else Res.drawable.ic_mic),
            contentDescription = stringResource(if (listening) Res.string.voz_mic_stop else Res.string.voz_mic),
            tint = if (listening) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(22.dp),
        )
    }
}

/** Listening card, plain error card and the "why the microphone" note. Nothing when idle. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun VoicePanel(voice: VoiceAsk, modifier: Modifier = Modifier) {
    when (val s = voice.state) {
        VoiceState.Explaining -> AlertDialog(
            onDismissRequest = { voice.dispatch(VoiceEvent.ExplainDismissed) },
            icon = { Icon(painterResource(Res.drawable.ic_mic), null) },
            title = { Text(stringResource(Res.string.voz_explain_title)) },
            text = { Text(stringResource(Res.string.voz_explain_text)) },
            confirmButton = { Button(onClick = { voice.dispatch(VoiceEvent.ExplainAccepted) }) { Text(stringResource(Res.string.voz_explain_ok)) } },
            dismissButton = { TextButton(onClick = { voice.dispatch(VoiceEvent.ExplainDismissed) }) { Text(stringResource(Res.string.voz_explain_no)) } },
        )
        is VoiceState.Listening -> Card(
            shape = RoundedCornerShape(14.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
            modifier = modifier.fillMaxWidth(),
        ) {
            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(painterResource(Res.drawable.ic_mic), null, tint = MaterialTheme.colorScheme.onPrimaryContainer, modifier = Modifier.size(24.dp))
                    Spacer(Modifier.width(10.dp))
                    Text(
                        stringResource(if (s.stopping) Res.string.voz_listening_stopping else Res.string.voz_listening),
                        style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onPrimaryContainer,
                    )
                }
                LinearProgressIndicator(Modifier.fillMaxWidth())
                if (s.partial.isNotBlank()) Text("«${s.partial}»", style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onPrimaryContainer)
                else Text(stringResource(Res.string.voz_listening_note), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onPrimaryContainer)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = { voice.tap() }, enabled = !s.stopping, modifier = Modifier.heightIn(min = 48.dp)) {
                        Icon(painterResource(Res.drawable.ic_stop), null, Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(stringResource(Res.string.voz_stop))
                    }
                    TextButton(onClick = { voice.cancel() }, modifier = Modifier.heightIn(min = 48.dp)) { Text(stringResource(Res.string.voz_cancel)) }
                }
            }
        }
        is VoiceState.Error -> VoiceErrorCard(voice, s.error, modifier)
        else -> Unit
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun VoiceErrorCard(voice: VoiceAsk, error: VoiceError, modifier: Modifier) {
    val langName = stringResource(langNameRes(AppSettings.effectiveLanguage))
    val message = when (error) {
        VoiceError.PERMISSION_DENIED -> stringResource(Res.string.voz_err_denied)
        VoiceError.PERMISSION_BLOCKED -> stringResource(Res.string.voz_err_blocked)
        VoiceError.NO_RECOGNIZER -> stringResource(Res.string.voz_err_no_recognizer)
        VoiceError.NO_OFFLINE_PACK -> stringResource(Res.string.voz_err_no_pack, langName)
        VoiceError.NOT_HEARD -> stringResource(Res.string.voz_err_not_heard)
        VoiceError.NOT_UNDERSTOOD -> stringResource(Res.string.voz_err_not_understood)
        VoiceError.MIC_BUSY -> stringResource(Res.string.voz_err_busy)
        VoiceError.OTHER -> stringResource(Res.string.voz_err_other)
    }
    Card(
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
        modifier = modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.Top) {
                Icon(painterResource(Res.drawable.ic_mic), null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(20.dp))
                Spacer(Modifier.width(10.dp))
                Text(message, style = MaterialTheme.typography.bodyMedium)
            }
            if (error == VoiceError.NO_OFFLINE_PACK) Text(
                stringResource(Res.string.voz_err_no_pack_how, langName),
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                when (VoiceMachine.fix(error)) {
                    VoiceFix.TRY_AGAIN, VoiceFix.ALLOW_MIC ->
                        OutlinedButton(onClick = { voice.tap() }, modifier = Modifier.heightIn(min = 48.dp)) {
                            Icon(painterResource(Res.drawable.ic_mic), null, Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(stringResource(Res.string.voz_try_again))
                        }
                    VoiceFix.APP_SETTINGS -> OutlinedButton(onClick = { VoiceRecognizer.openAppSettings() }, modifier = Modifier.heightIn(min = 48.dp)) {
                        Text(stringResource(Res.string.voz_open_app_settings))
                    }
                    VoiceFix.VOICE_PACK -> OutlinedButton(onClick = { VoiceRecognizer.openVoiceSettings() }, modifier = Modifier.heightIn(min = 48.dp)) {
                        Text(stringResource(Res.string.voz_open_voice_settings))
                    }
                }
                TextButton(onClick = { voice.cancel() }, modifier = Modifier.heightIn(min = 48.dp)) { Text(stringResource(Res.string.voz_close)) }
            }
        }
    }
}

/** Reads one answer passage aloud (system TTS, offline voices only); shared by all cards of a screen. */
@Composable
fun rememberPassageSpeaker(lang: String, beforeSpeak: () -> Unit = {}): StepSpeaker {
    val before = rememberUpdatedState(beforeSpeak)
    val speaker = remember(lang) { StepSpeaker(lang, { ReadAloud.savedRate() }) { before.value() } }
    DisposableEffect(speaker) { onDispose { speaker.stop() } }
    return speaker
}

/** "Escuchar / Parar" for one passage; only when an offline voice is installed (see [ListenNote]). */
@Composable
fun PassageListenButton(speaker: StepSpeaker, text: String, status: VoiceStatus?) {
    if (status != VoiceStatus.READY || text.isBlank()) return
    val speaking = speaker.speaking == text
    OutlinedButton(onClick = { speaker.toggle(text) }, modifier = Modifier.heightIn(min = 48.dp)) {
        Icon(painterResource(if (speaking) Res.drawable.ic_stop else Res.drawable.ic_volume), null, Modifier.size(18.dp))
        Spacer(Modifier.width(6.dp))
        Text(stringResource(if (speaking) Res.string.voz_read_stop else Res.string.voz_read_aloud))
    }
}

/** One line under the results when the phone has no offline voice for [lang] (Android only). */
@Composable
fun ListenNote(status: VoiceStatus?, lang: String) {
    if (!org.offark.app.tools.Device.isAndroid) return
    if (status != VoiceStatus.MISSING && status != VoiceStatus.NO_ENGINE) return
    val langName = stringResource(langNameRes(lang))
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
        Icon(painterResource(Res.drawable.ic_volume), null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(6.dp))
        Text(
            if (status == VoiceStatus.NO_ENGINE) stringResource(Res.string.phr_no_engine) else stringResource(Res.string.listen_no_voice, langName),
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f),
        )
        TextButton(onClick = { Speech.openSettings() }, modifier = Modifier.heightIn(min = 48.dp)) { Text(stringResource(Res.string.tts_settings)) }
    }
}
