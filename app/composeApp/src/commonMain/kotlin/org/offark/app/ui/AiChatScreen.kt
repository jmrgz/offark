package org.offark.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.stringResource
import org.offark.app.generated.resources.*
import org.offark.app.llm.ChatTurn
import org.offark.app.llm.LlmBlock
import org.offark.app.llm.LlmError
import org.offark.app.llm.LlmPromptBuilder
import org.offark.app.llm.LocalLlm
import org.offark.app.tools.ui.NoteCard

/*
 * "Charlar con la IA" (30 nov 2026): a chat with the phone's model, from what it knows, on its own screen. A warning
 * that stays at the top says it is very limited; health questions get the guides, never a generated answer.
 * The conversation lives only while the screen is open (nothing is saved).
 */

private enum class ChatKind { ANSWER, MEDICAL, FAILED }

private data class ChatEntry(
    val user: String, val ai: String, val kind: ChatKind = ChatKind.ANSWER, val stopped: Boolean = false, val error: LlmError? = null,
)

@Composable
fun AiChatScreen(lang: String, onKit: () -> Unit, onGuides: () -> Unit) {
    val models by rememberAiModels()
    val runner = rememberAiRunner()
    val entries = remember { mutableStateListOf<ChatEntry>() }
    var pending by remember { mutableStateOf<String?>(null) }
    var input by remember { mutableStateOf("") }
    val list = rememberLazyListState()
    val state = runner.state
    val count = entries.size + (if (pending != null) 1 else 0)
    LaunchedEffect(count, (state as? AiState.Running)?.text?.length) { if (count > 0) list.animateScrollToItem(count) }

    fun send() {
        val m = models ?: return
        val msg = input.trim()
        if (msg.isEmpty() || runner.busy) return
        input = ""
        if (LlmPromptBuilder.block(msg, lang) == LlmBlock.MEDICAL) {
            entries += ChatEntry(msg, "", ChatKind.MEDICAL)
            return
        }
        val history = entries.filter { it.kind == ChatKind.ANSWER && it.ai.isNotBlank() }.map { ChatTurn(it.user, it.ai) }
        pending = msg
        runner.run(m, LlmPromptBuilder.chat(history, msg, lang, m.textBudget)) { end ->
            entries += when (end) {
                is AiState.Done -> if (end.text.isBlank()) ChatEntry(msg, "", ChatKind.FAILED) else ChatEntry(msg, end.text, stopped = end.stopped)
                is AiState.Failed -> ChatEntry(msg, "", ChatKind.FAILED, error = end.error)
                else -> ChatEntry(msg, "", ChatKind.FAILED)
            }
            pending = null
        }
    }

    org.offark.app.platform.ResizeForKeyboard()
    Centered {
        Column(Modifier.fillMaxSize().imePadding()) {
            LazyColumn(
                state = list,
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.weight(1f).fillMaxWidth(),
            ) {
                item(key = "warning") { NoteCard(stringResource(Res.string.llm_chat_warning), warning = true, title = stringResource(Res.string.llm_chat_warning_title)) }
                val m = models
                if (!LocalLlm.supported) item { Text(stringResource(Res.string.llm_err_unsupported)) }
                else if (m != null && m.best == null) item { Column(verticalArrangement = Arrangement.spacedBy(8.dp)) { AiNotReady(m, onKit) } }
                else if (entries.isEmpty() && pending == null) item(key = "intro") {
                    Text(stringResource(Res.string.llm_chat_intro), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                itemsIndexed(entries) { _, e ->
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Bubble(e.user, mine = true)
                        when (e.kind) {
                            ChatKind.ANSWER -> {
                                Bubble(e.ai, mine = false)
                                if (e.stopped) Text(stringResource(Res.string.llm_stopped), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            ChatKind.MEDICAL -> NoteCard(stringResource(Res.string.llm_chat_medical), warning = true) {
                                TextButton(onClick = onGuides) { Text(stringResource(Res.string.llm_chat_go_guides)) }
                            }
                            ChatKind.FAILED -> NoteCard(stringResource(e.error?.let { aiErrorText(it) } ?: Res.string.llm_err_failed), warning = true)
                        }
                    }
                }
                pending?.let { msg ->
                    item(key = "pending") {
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Bubble(msg, mine = true)
                            when (val s = state) {
                                is AiState.Preparing -> {
                                    val progress = org.offark.app.data.DriveState.copying[s.itemId] ?: 0f
                                    LinearProgressIndicator(progress = { progress }, modifier = Modifier.fillMaxWidth())
                                    Text(stringResource(Res.string.llm_preparing, "${(progress * 100).toInt()} %"), style = MaterialTheme.typography.bodySmall)
                                }
                                is AiState.Running -> {
                                    if (s.text.isNotBlank()) Bubble(s.text, mine = false)
                                    LinearProgressIndicator(Modifier.fillMaxWidth())
                                    Text(stringResource(Res.string.llm_writing), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    AiStopButton(runner)
                                }
                                else -> {}
                            }
                        }
                    }
                }
                if (entries.isNotEmpty() && pending == null) item(key = "footer") {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        (runner.state as? AiState.Done)?.model?.let { Box(Modifier.weight(1f)) { AiModelLine(it) } } ?: Box(Modifier.weight(1f))
                        TextButton(onClick = { entries.clear(); runner.reset() }) { Text(stringResource(Res.string.llm_chat_new)) }
                    }
                }
            }
            val ready = LocalLlm.supported && models?.best != null
            Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(
                    value = input,
                    onValueChange = { if (it.length <= LlmPromptBuilder.MAX_QUESTION_CHARS) input = it },
                    placeholder = { Text(stringResource(Res.string.llm_chat_hint)) },
                    enabled = ready,
                    minLines = 1, maxLines = 4,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                    keyboardActions = KeyboardActions(onSend = { send() }),
                    shape = RoundedCornerShape(24.dp),
                    modifier = Modifier.weight(1f),
                )
                FilledIconButton(
                    onClick = { send() },
                    enabled = ready && input.isNotBlank() && !runner.busy,
                    modifier = Modifier.padding(start = 8.dp).size(52.dp),
                ) { Icon(painterResource(Res.drawable.ic_send), contentDescription = stringResource(Res.string.llm_chat_send)) }
            }
        }
    }
}

@Composable
private fun Bubble(text: String, mine: Boolean) {
    val cs = MaterialTheme.colorScheme
    Box(Modifier.fillMaxWidth(), contentAlignment = if (mine) Alignment.CenterEnd else Alignment.CenterStart) {
        SelectionContainer {
            Text(
                text,
                style = MaterialTheme.typography.bodyLarge,
                color = if (mine) cs.onPrimaryContainer else cs.onSurface,
                modifier = Modifier.widthIn(max = 520.dp)
                    .background(if (mine) cs.primaryContainer else cs.surfaceContainerHigh, RoundedCornerShape(16.dp))
                    .padding(horizontal = 14.dp, vertical = 10.dp),
            )
        }
    }
}
