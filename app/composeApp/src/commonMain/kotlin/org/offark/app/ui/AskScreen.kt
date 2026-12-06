package org.offark.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.SuggestionChip
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.stringResource
import org.offark.app.data.Library
import org.offark.app.data.QaAnswer
import org.offark.app.data.QaPassage
import org.offark.app.data.QaRepository
import org.offark.app.data.QaTool
import org.offark.app.generated.resources.*
import org.offark.app.llm.LocalLlm

/*
 * "Pregunta a OffArk" (F18): a question in plain words -> the best passages of the guides
 * (data/Qa.kt), each with its guide, its tools and, for health guides, the guide's warning.
 * Same screen slot as Search: the "Buscar | Preguntar" switch at the top moves between them.
 */

/** `tool:preguntar` (also `tool:ask`, `tool:pregunta`) opens "Pregunta a OffArk" from a guide. */
object AskLink {
    private val slugs = setOf("preguntar", "pregunta", "ask")
    fun matches(href: String): Boolean {
        val h = href.trim()
        if (!h.startsWith("tool:", ignoreCase = true)) return false
        return h.substring(5).removePrefix("//").substringBefore('?').substringBefore('#').lowercase() in slugs
    }
}

/** "Buscar | Preguntar" switch shared by Search and Ask. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SearchModeSwitch(ask: Boolean, onSearch: () -> Unit, onAsk: () -> Unit, modifier: Modifier = Modifier) {
    SingleChoiceSegmentedButtonRow(modifier.fillMaxWidth()) {
        SegmentedButton(
            selected = !ask, onClick = { if (ask) onSearch() },
            shape = SegmentedButtonDefaults.itemShape(0, 2),
            icon = { Icon(painterResource(Res.drawable.ic_search), null, Modifier.size(18.dp)) },
        ) { Text(stringResource(Res.string.ia_mode_search)) }
        SegmentedButton(
            selected = ask, onClick = { if (!ask) onAsk() },
            shape = SegmentedButtonDefaults.itemShape(1, 2),
            icon = { Icon(painterResource(Res.drawable.ic_tip), null, Modifier.size(18.dp)) },
        ) { Text(stringResource(Res.string.ia_mode_ask)) }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AskScreen(
    library: Library,
    query: String,
    onQuery: (String) -> Unit,
    onSearchMode: () -> Unit,
    onGuide: (String) -> Unit,
    onTool: (String) -> Unit,
    onAiChat: () -> Unit,
    onLibraryArticle: (bookId: String, path: String) -> Unit = { _, _ -> },
) {
    var answer by remember { mutableStateOf<QaAnswer?>(null) }
    var showSimilar by remember(query) { mutableStateOf(false) }
    // F21: "Escuchar" on each passage (system TTS) and the microphone (system speech recognizer).
    // The two never overlap: listening stops the voice, and speaking cancels listening.
    var voice: VoiceAsk? = null
    val speaker = rememberPassageSpeaker(library.lang) { voice?.cancel() }
    val ttsStatus = rememberVoiceStatus(library.lang)
    voice = rememberVoiceAsk(onText = onQuery, onListen = { speaker.stop() })
    LaunchedEffect(query, library) {
        speaker.stop()
        if (query.trim().length < 3) { answer = null; return@LaunchedEffect }
        delay(250)
        answer = QaRepository.index(library).ask(query)
    }
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
    Centered {
        LazyColumn(
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier.fillMaxSize(),
        ) {
            item { SearchModeSwitch(ask = true, onSearch = onSearchMode, onAsk = {}) }
            item {
                OutlinedTextField(
                    value = query,
                    onValueChange = onQuery,
                    placeholder = { Text(stringResource(Res.string.ia_hint)) },
                    leadingIcon = { Icon(painterResource(Res.drawable.ic_tip), null, Modifier.size(22.dp)) },
                    trailingIcon = {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            if (query.isNotEmpty()) IconButton(onClick = { onQuery("") }) {
                                Icon(Icons.Default.Clear, contentDescription = stringResource(Res.string.clear))
                            }
                            voice?.let { MicButton(it) }
                        }
                    },
                    minLines = 1, maxLines = 3,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(onSearch = { runCatching { focus.freeFocus() } }),
                    shape = RoundedCornerShape(24.dp),
                    modifier = Modifier.fillMaxWidth().focusRequester(focus),
                )
            }
            voice?.let { v -> if (v.state is org.offark.app.voice.VoiceState.Listening || v.state is org.offark.app.voice.VoiceState.Error || v.state == org.offark.app.voice.VoiceState.Explaining) item(key = "voice") { VoicePanel(v) } }
            val a = answer
            // The phone's AI no longer answers here (it mixed passages of different guides): a way to its own chat.
            if (LocalLlm.supported) item(key = "ai") { AiChatEntry(onAiChat) }
            val related = a != null && a.passages.any { org.offark.app.data.QaRelevance.covers(query, it, library.lang) }
            when {
                a == null -> item { AskIntro(onQuery) }
                a.isEmpty -> {
                    item { Text(stringResource(Res.string.ia_nothing), color = MaterialTheme.colorScheme.onSurfaceVariant) }
                    item(key = "zim") { org.offark.app.zim.ui.LibraryTitleHits(query, onLibraryArticle) }
                }
                !related && !showSimilar -> {
                    // Passages that only share a word with the question ("pasta" in a health guide): folded away.
                    item(key = "unrelated") {
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(stringResource(Res.string.ia_guides_unrelated), color = MaterialTheme.colorScheme.onSurfaceVariant)
                            TextButton(onClick = { showSimilar = true }) { Text(stringResource(Res.string.ia_show_similar)) }
                        }
                    }
                    item(key = "zim") { org.offark.app.zim.ui.LibraryTitleHits(query, onLibraryArticle) }
                }
                else -> {
                    item {
                        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                stringResource(Res.string.ia_from_guides),
                                style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary,
                            )
                            Text(
                                stringResource(Res.string.ia_from_guides_note),
                                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                    items(a.passages, key = { it.guide.id + "#" + it.heading }) { p ->
                        val spoken = passageSpeech(p, stringResource(Res.string.health_warning))
                        PassageCard(library, p, onGuide = { onGuide(p.guide.id) }, onTool = onTool) {
                            PassageListenButton(speaker, spoken, ttsStatus)
                        }
                    }
                    item(key = "tts-note") { ListenNote(ttsStatus, library.lang) }
                    if (a.tools.isNotEmpty()) item {
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(stringResource(Res.string.ia_related_tools), style = MaterialTheme.typography.titleSmall)
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                a.tools.forEach { t -> ToolChip(t, onTool) }
                            }
                        }
                    }
                    // "En tus bibliotecas" (F44): article titles of the ZIM libraries, below the guide passages.
                    item(key = "zim") { org.offark.app.zim.ui.LibraryTitleHits(query, onLibraryArticle) }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AskIntro(onQuery: (String) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(stringResource(Res.string.ia_intro), style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(stringResource(Res.string.ia_examples), style = MaterialTheme.typography.titleSmall)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(Res.string.ia_example_1, Res.string.ia_example_2, Res.string.ia_example_3, Res.string.ia_example_4).forEach { r ->
                val text = stringResource(r)
                SuggestionChip(onClick = { onQuery(text) }, label = { Text(text) })
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PassageCard(library: Library, p: QaPassage, onGuide: () -> Unit, onTool: (String) -> Unit, listen: @Composable () -> Unit = {}) {
    val category = library.category(p.guide.category)?.name
    Card(
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(
                if (category != null) stringResource(Res.string.ia_section_in, p.guide.title, category) else p.guide.title,
                style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary,
                maxLines = 2, overflow = TextOverflow.Ellipsis,
            )
            Text(p.heading, style = MaterialTheme.typography.titleMedium)
            Text(highlighted(p.excerpt, p.highlights), style = MaterialTheme.typography.bodyLarge)
            if (p.medical) PassageWarning(p.warning)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.Center) {
                OutlinedButton(onClick = onGuide, modifier = Modifier.heightIn(min = 48.dp)) {
                    Icon(painterResource(Res.drawable.ic_guide), null, Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(stringResource(Res.string.ia_open_guide))
                }
                listen()
                p.tools.forEach { t -> ToolChip(t, onTool) }
            }
        }
    }
}

/** Health guides: the app's fixed warning plus the guide's own "⚠️" lines (first three). */
@Composable
private fun PassageWarning(guideWarning: String?) {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp))
            .background(MaterialTheme.colorScheme.tertiaryContainer)
            .border(1.dp, MaterialTheme.colorScheme.tertiary, RoundedCornerShape(10.dp))
            .padding(10.dp),
        verticalAlignment = Alignment.Top,
    ) {
        Icon(painterResource(Res.drawable.ic_alert), null, tint = MaterialTheme.colorScheme.onTertiaryContainer, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(8.dp))
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
                stringResource(Res.string.health_warning),
                style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onTertiaryContainer,
            )
            guideWarning?.lines()?.filter { it.isNotBlank() }?.take(3)?.takeIf { it.isNotEmpty() }?.let { lines ->
                Text(
                    stringResource(Res.string.ia_warning_label) + ": " + lines.joinToString(" · "),
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onTertiaryContainer,
                )
            }
        }
    }
}

@Composable
private fun ToolChip(t: QaTool, onTool: (String) -> Unit) {
    AssistChip(
        onClick = { onTool(t.href) },
        label = { Text(t.label, maxLines = 1, overflow = TextOverflow.Ellipsis) },
        leadingIcon = { Icon(painterResource(Res.drawable.ic_tools), null, Modifier.size(18.dp)) },
        modifier = Modifier.heightIn(min = 48.dp),
    )
}

private fun highlighted(text: String, marks: List<IntRange>): AnnotatedString = buildAnnotatedString {
    append(text)
    for (r in marks) if (r.first >= 0 && r.last < text.length) addStyle(SpanStyle(fontWeight = FontWeight.Bold), r.first, r.last + 1)
}

/** What "Escuchar" reads for a passage: heading, text and, for health guides, the warning. */
internal fun passageSpeech(p: QaPassage, healthWarning: String): String = buildString {
    append(p.heading.trim().trimEnd('.', ':')).append(". ")
    append(p.excerpt.trim())
    if (p.medical) append(" ").append(healthWarning.trim())
}

/** "Charlar con la IA": a plain row under the search field (the answers here always come from the guides). */
@Composable
private fun AiChatEntry(onClick: () -> Unit) {
    TextButton(onClick = onClick, modifier = Modifier.heightIn(min = 48.dp)) {
        Icon(painterResource(Res.drawable.ic_bot), null, Modifier.size(20.dp))
        Spacer(Modifier.width(8.dp))
        Text(stringResource(Res.string.llm_chat_open))
    }
}
