package org.offark.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.stringResource
import org.offark.app.data.DriveState
import org.offark.app.generated.resources.*
import org.offark.app.llm.AiDoc
import org.offark.app.llm.LlmBlock
import org.offark.app.llm.LlmCheck
import org.offark.app.llm.LlmPromptBuilder
import org.offark.app.llm.LocalLlm
import org.offark.app.tools.ui.BigButton
import org.offark.app.tools.ui.NoteCard

/*
 * "Preguntar o resumir con IA" (30 nov 2026), from a guide or a library article that is open: the phone's model
 * answers a question from that text alone, or summarises it. A page that does not fit the model is asked about
 * one section at a time (the person picks it). Numbers in the answer that are not in the text hide the answer;
 * health questions are never answered (the text itself is there to read).
 */

/** The small button that opens the sheet: only where the engine runs. */
@Composable
fun AiTextButton(onClick: () -> Unit, modifier: Modifier = Modifier) {
    if (!LocalLlm.supported) return
    OutlinedButton(onClick = onClick, modifier = modifier.heightIn(min = 48.dp)) {
        Icon(painterResource(Res.drawable.ic_bot), null, Modifier.size(18.dp))
        Spacer(Modifier.width(8.dp))
        Text(stringResource(Res.string.llm_text_button))
    }
}

/** The sheet for [doc] (null while it is being read; empty when the page has no text). */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AiTextSheet(doc: AiDoc?, onDismiss: () -> Unit, onKit: () -> Unit) {
    val sheet = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheet) {
        Column(
            // Tall from the start: the sheet does not grow when a long article's sections arrive after loading.
            Modifier.fillMaxWidth().fillMaxHeight(0.85f).verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).padding(bottom = 24.dp).navigationBarsPadding(),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(painterResource(Res.drawable.ic_bot), null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(24.dp))
                Spacer(Modifier.width(8.dp))
                Text(stringResource(Res.string.llm_text_title), style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
            }
            val models by rememberAiModels()
            val m = models
            when {
                doc == null || m == null -> CircularProgressIndicator(Modifier.align(Alignment.CenterHorizontally))
                doc.isEmpty -> Text(stringResource(Res.string.llm_text_empty), style = MaterialTheme.typography.bodyMedium)
                LlmPromptBuilder.blockText(doc) -> NoteCard(stringResource(Res.string.llm_text_risky), warning = true)
                else -> if (!AiNotReady(m, onKit)) AiTextBody(doc, m)
            }
        }
    }
}

@Composable
private fun AiTextBody(doc: AiDoc, m: AiModels) {
    val runner = rememberAiRunner()
    val lang = doc.lang
    val budget = m.textBudget
    val bySection = remember(doc, budget) { LlmPromptBuilder.sectionsNeeded(doc, budget) }
    var section by remember(doc) { mutableIntStateOf(0) }
    var question by remember { mutableStateOf("") }
    var medical by remember { mutableStateOf(false) }
    /** The text the model was given, for the number check. */
    var used by remember { mutableStateOf("") }
    val cs = MaterialTheme.colorScheme

    Text(doc.title, style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)

    fun text(): Pair<String, String> =
        if (bySection) doc.sections[section].let { s -> listOf(doc.title, s.heading).filter { it.isNotBlank() }.joinToString(" — ") to s.text }
        else doc.title to doc.fullText()

    fun start(ask: String?) {
        medical = ask != null && LlmPromptBuilder.block(ask, lang) == LlmBlock.MEDICAL
        if (medical) return
        val (title, body) = text()
        used = LlmPromptBuilder.clip(body, budget)
        runner.run(m, LlmPromptBuilder.aboutText(title, body, ask, lang, budget))
    }

    when (val s = runner.state) {
        AiState.Idle -> {
            if (bySection) {
                Text(stringResource(Res.string.llm_text_pick_section), style = MaterialTheme.typography.bodyMedium, color = cs.onSurfaceVariant)
                // A compact menu: a long article has dozens of sections, and the buttons must stay in sight.
                var menu by remember { mutableStateOf(false) }
                Box {
                    OutlinedButton(onClick = { menu = true }, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                        Text(
                            doc.sections[section].heading.ifBlank { doc.title },
                            maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f),
                        )
                        Icon(Icons.Default.ArrowDropDown, contentDescription = null)
                    }
                    DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                        doc.sections.forEachIndexed { i, sec ->
                            DropdownMenuItem(
                                text = { Text(sec.heading.ifBlank { doc.title }, maxLines = 2, overflow = TextOverflow.Ellipsis) },
                                onClick = { section = i; menu = false },
                                modifier = Modifier.heightIn(min = 48.dp),
                            )
                        }
                    }
                }
            } else {
                Text(stringResource(Res.string.llm_text_whole), style = MaterialTheme.typography.bodyMedium, color = cs.onSurfaceVariant)
            }
            if (LlmPromptBuilder.wasCut(text().second, budget)) {
                Text(stringResource(Res.string.llm_text_cut), style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant)
            }
            BigButton(stringResource(Res.string.llm_text_summary), icon = Res.drawable.ic_bot, modifier = Modifier.fillMaxWidth(), onClick = { start(null) })
            OutlinedTextField(
                value = question,
                onValueChange = { if (it.length <= LlmPromptBuilder.MAX_QUESTION_CHARS) question = it },
                placeholder = { Text(stringResource(Res.string.llm_text_hint)) },
                minLines = 1, maxLines = 3,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                keyboardActions = KeyboardActions(onSend = { if (question.isNotBlank()) start(question) }),
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.fillMaxWidth(),
            )
            OutlinedButton(
                onClick = { start(question) }, enabled = question.trim().length >= 3,
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
            ) { Text(stringResource(Res.string.llm_text_ask)) }
            if (medical) NoteCard(stringResource(Res.string.llm_text_medical), warning = true)
            Text(stringResource(Res.string.llm_text_slow), style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant)
        }
        is AiState.Preparing -> {
            val progress = DriveState.copying[s.itemId] ?: 0f
            LinearProgressIndicator(progress = { progress }, modifier = Modifier.fillMaxWidth())
            Text(stringResource(Res.string.llm_preparing, "${(progress * 100).toInt()} %"), style = MaterialTheme.typography.bodySmall)
        }
        is AiState.Running -> {
            LinearProgressIndicator(Modifier.fillMaxWidth())
            if (s.text.isBlank()) Text(stringResource(Res.string.llm_text_reading), style = MaterialTheme.typography.labelMedium, color = cs.onSurfaceVariant)
            else Text(s.text, style = MaterialTheme.typography.bodyLarge)
            AiStopButton(runner)
        }
        is AiState.Done -> {
            val hidden = remember(s, used) { LlmCheck.unsupportedNumbers(s.text, used) }
            when {
                s.text.isBlank() -> NoteCard(stringResource(Res.string.llm_err_failed), warning = true)
                LlmCheck.isRefusal(s.text, lang) -> Text(stringResource(Res.string.llm_text_dont_know), style = MaterialTheme.typography.bodyMedium)
                hidden.isNotEmpty() -> NoteCard(stringResource(Res.string.llm_text_hidden_numbers), warning = true)
                else -> {
                    SelectionContainer { Text(s.text, style = MaterialTheme.typography.bodyLarge) }
                    if (s.stopped) Text(stringResource(Res.string.llm_stopped), style = MaterialTheme.typography.labelMedium, color = cs.onSurfaceVariant)
                }
            }
            Text(stringResource(Res.string.llm_text_note), style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant)
            s.model?.let { AiModelLine(it) }
            TextButton(onClick = { runner.reset() }) { Text(stringResource(Res.string.llm_text_again)) }
        }
        is AiState.Failed -> {
            NoteCard(stringResource(aiErrorText(s.error)), warning = true)
            TextButton(onClick = { runner.reset() }) { Text(stringResource(Res.string.llm_text_again)) }
        }
    }
}
