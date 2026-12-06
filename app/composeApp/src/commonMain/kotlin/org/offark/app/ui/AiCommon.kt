package org.offark.app.ui

import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.stringResource
import org.offark.app.data.AppSettings
import org.offark.app.data.DriveItem
import org.offark.app.data.DriveState
import org.offark.app.data.formatBytes
import org.offark.app.generated.resources.*
import org.offark.app.kit.KitCatalogs
import org.offark.app.llm.InstalledModel
import org.offark.app.llm.LlmError
import org.offark.app.llm.LlmModelSpec
import org.offark.app.llm.LlmModels
import org.offark.app.llm.LlmOutcome
import org.offark.app.llm.LlmPrompt
import org.offark.app.llm.LlmPromptBuilder
import org.offark.app.llm.LlmSources
import org.offark.app.llm.LocalLlm
import org.offark.app.platform.CopyOutcome
import kotlin.coroutines.resume
import kotlin.coroutines.suspendCoroutine

/*
 * What "Charlar con la IA" (AiChatScreen.kt) and "Preguntar o resumir con IA" (AiTextSheet.kt) share: the models
 * usable now, running one prompt (copying a model of the packs to the phone when the engine cannot read it
 * where it is), and the plain sentences for errors and for a phone without a model.
 */

/** The catalogue, the models usable now (phone and packs) and the phone's RAM, re-read when they change. */
data class AiModels(val specs: List<LlmModelSpec>, val available: List<InstalledModel>, val totalRamMb: Long) {
    /** The model a prompt will normally use (the best that fits this phone), or null. */
    val best: InstalledModel? get() = LlmModels.ranked(available, totalRamMb).firstOrNull()

    /** Characters of text the [best] model takes next to the instructions and the answer. */
    val textBudget: Int get() = LlmPromptBuilder.textBudgetChars(best?.let { LlmModels.contextTokens(it.spec) } ?: LlmModels.SMALL_CONTEXT)
}

@Composable
fun rememberAiModels(): State<AiModels?> = produceState<AiModels?>(null, DriveState.localVersion, DriveState.status) {
    val specs = LlmModels.fromCatalog(KitCatalogs.bundled())
    value = AiModels(specs, LlmSources.available(specs), LocalLlm.totalRamMb())
}

sealed interface AiState {
    data object Idle : AiState
    /** Copying a model of the packs to the phone (only when the engine could not read it where it is). */
    data class Preparing(val itemId: String) : AiState
    data class Running(val text: String) : AiState
    data class Done(val text: String, val stopped: Boolean, val model: LlmModelSpec?) : AiState
    data class Failed(val error: LlmError) : AiState
}

/** Runs one prompt at a time and keeps its [state]; leaving the screen stops it and frees the model. */
@Stable
class AiRunner internal constructor(private val scope: CoroutineScope) {
    var state by mutableStateOf<AiState>(AiState.Idle)
    private var job: Job? = null
    val busy: Boolean get() = state is AiState.Running || state is AiState.Preparing

    fun run(models: AiModels, prompt: LlmPrompt, onDone: (AiState) -> Unit = {}) {
        job?.cancel()
        state = AiState.Running("")
        job = scope.launch {
            var available = models.available
            val onText: (String) -> Unit = { text -> state = AiState.Running(text) }
            var r = LocalLlm.generate(available, prompt, onText)
            // A model of the packs the engine could not read where it is: copy it to the phone once and retry.
            val item = LlmModels.ranked(available, models.totalRamMb).firstOrNull()?.let { LlmSources.driveItem(it) }
            if (r is LlmOutcome.Failed && r.error == LlmError.LOAD_FAILED && item != null && item.id !in DriveState.copying) {
                state = AiState.Preparing(item.id)
                if (copyToPhone(item)) {
                    available = LlmSources.available(models.specs)
                    state = AiState.Running("")
                    r = LocalLlm.generate(available, prompt, onText)
                }
            }
            val end = when (r) {
                is LlmOutcome.Done -> AiState.Done(r.text.trim(), r.stopped, LlmModels.ranked(available, models.totalRamMb).firstOrNull()?.spec)
                is LlmOutcome.Failed -> AiState.Failed(r.error)
            }
            state = end
            onDone(end)
        }
    }

    fun stop() = LocalLlm.stop()

    fun reset() {
        job?.cancel()
        LocalLlm.stop()
        state = AiState.Idle
    }

    internal fun dispose() {
        job?.cancel()
        LocalLlm.release()
    }
}

@Composable
fun rememberAiRunner(): AiRunner {
    val scope = rememberCoroutineScope()
    val runner = remember { AiRunner(scope) }
    DisposableEffect(runner) { onDispose { runner.dispose() } }
    return runner
}

/** Copies a model of the packs to the phone; true when it is there. */
private suspend fun copyToPhone(item: DriveItem): Boolean =
    suspendCoroutine { c -> DriveState.copy(item) { c.resume(it == CopyOutcome.Done) } }

/** Plain sentence for an engine error (UserErrors.kt style, no technical text). */
fun aiErrorText(e: LlmError): StringResource = when (e) {
    LlmError.UNSUPPORTED -> Res.string.llm_err_unsupported
    LlmError.NO_MODEL -> Res.string.llm_no_model_any
    LlmError.PHONE_TOO_SMALL -> Res.string.llm_phone_small
    LlmError.LOW_MEMORY -> Res.string.llm_err_low_memory
    LlmError.TOO_HOT -> Res.string.llm_err_too_hot
    LlmError.TOO_SLOW -> Res.string.llm_err_too_slow
    LlmError.LOAD_FAILED -> Res.string.llm_err_load
    LlmError.TOO_LONG -> Res.string.llm_err_too_long
    LlmError.FAILED -> Res.string.llm_err_failed
}

/** The "Parar" button of an answer being written. */
@Composable
fun AiStopButton(runner: AiRunner) {
    OutlinedButton(onClick = { runner.stop() }, modifier = Modifier.heightIn(min = 48.dp)) {
        Icon(painterResource(Res.drawable.ic_stop), null, Modifier.size(18.dp))
        Spacer(Modifier.width(6.dp))
        Text(stringResource(Res.string.llm_stop))
    }
}

@Composable
fun AiModelLine(spec: LlmModelSpec) {
    val line = stringResource(Res.string.llm_model, spec.title) +
        if (spec.license.isNotBlank() && !spec.permissive) " · " + stringResource(Res.string.llm_license, spec.license) else ""
    Text(line, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

/** Says why the AI cannot answer on this phone now, and what to do; true when it said so (no usable model). */
@Composable
fun AiNotReady(m: AiModels, onKit: () -> Unit): Boolean {
    when {
        m.available.isEmpty() -> {
            if (LlmSources.inUnpluggedPacks()) {
                Text(stringResource(Res.string.llm_packs_unplugged), style = MaterialTheme.typography.bodyMedium)
                return true
            }
            val recommended = remember(m) { LlmModels.recommend(m.specs, m.totalRamMb) }
            if (recommended == null) {
                Text(stringResource(Res.string.llm_phone_small), style = MaterialTheme.typography.bodyMedium)
                return true
            }
            Text(
                stringResource(Res.string.llm_no_model, recommended.title, formatBytes(recommended.bytes, AppSettings.effectiveLanguage)),
                style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            OutlinedButton(onClick = onKit, modifier = Modifier.heightIn(min = 48.dp)) { Text(stringResource(Res.string.llm_go_kit)) }
            return true
        }
        m.best == null -> {
            Text(stringResource(Res.string.llm_phone_small), style = MaterialTheme.typography.bodyMedium)
            return true
        }
    }
    return false
}
