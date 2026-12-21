package org.offark.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Card
import androidx.compose.material3.FilterChip
import org.offark.app.data.stepMatcher
import org.offark.app.platform.VoiceStatus
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.foundation.selection.toggleable
import org.offark.app.data.MedicalCardData
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.foundation.Image
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withStyle
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.DrawableResource
import org.offark.app.data.EmergencyNumbers
import org.offark.app.data.PlanStore
import org.offark.app.platform.todayEpochDay
import kotlinx.coroutines.launch
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource
import org.offark.app.data.AppSettings
import org.offark.app.data.Category
import org.offark.app.data.ContentRepository
import org.offark.app.data.Guide
import org.offark.app.data.LanguagePref
import org.offark.app.data.Library
import org.offark.app.data.SearchHit
import org.offark.app.data.ThemePref
import org.offark.app.generated.resources.*
import org.offark.app.markdown.MarkdownParser
import org.offark.app.markdown.MdBlock
import org.offark.app.platform.appVersion

private val ScreenPadding = 16.dp
internal val MaxContentWidth = 760.dp

/** Centers content on wide screens (browser/tablet). */
@Composable
fun Centered(content: @Composable () -> Unit) {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        Box(Modifier.widthIn(max = MaxContentWidth).fillMaxSize()) { content() }
    }
}

// ---------------------------------------------------------------------------
// Category
// ---------------------------------------------------------------------------
@Composable
fun CategoryScreen(library: Library, categoryId: String, nav: AppNav) {
    val onGuide: (String) -> Unit = { nav.openGuide(it) }
    val guides = remember(library, categoryId) { library.guidesIn(categoryId) }
    val tips = remember(library, categoryId) { library.tipsIn(categoryId) }
    Centered {
        LazyColumn(
            contentPadding = PaddingValues(ScreenPadding),
            verticalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier.fillMaxSize(),
        ) {
            items(guides, key = { it.id }) { g -> GuideRow(g, library.lang, onClick = { onGuide(g.id) }) }
            if (tips.isNotEmpty()) {
                item(key = "tips-title") {
                    Text(stringResource(Res.string.tips), style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(top = 12.dp))
                }
                items(tips, key = { "tip-" + it.id }) { TipRow(it) }
            }
        }
    }
}


@Composable
fun GuideRow(g: Guide, lang: String, snippet: String? = null, onClick: () -> Unit) {
    Card(
        onClick = onClick,
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
        modifier = Modifier.fillMaxWidth().heightIn(min = 72.dp),
    ) {
        Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(painterResource(guideTypeIcon(g.type)), contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(28.dp))
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(g.title, style = MaterialTheme.typography.titleMedium)
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (g.readTime > 0) ReadTime(g.readTime, small = true)
                    if (g.lang != lang) LangBadge(g.lang)
                }
                if (snippet != null) Text(
                    snippet, style = MaterialTheme.typography.bodySmall, maxLines = 2,
                    overflow = TextOverflow.Ellipsis, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 4.dp),
                )
            }
            PriorityBadge(g.priority)
        }
    }
}

@Composable
private fun PriorityBadge(p: String) {
    val (bg, fg) = when (p) {
        "P0" -> LocalBrand.current.emergency to LocalBrand.current.onEmergency
        "P1" -> MaterialTheme.colorScheme.tertiaryContainer to MaterialTheme.colorScheme.onTertiaryContainer
        else -> MaterialTheme.colorScheme.surfaceVariant to MaterialTheme.colorScheme.onSurfaceVariant
    }
    Text(
        p, color = fg, fontWeight = FontWeight.Bold, fontSize = 12.sp,
        modifier = Modifier.padding(start = 8.dp).clip(RoundedCornerShape(6.dp)).background(bg).padding(horizontal = 6.dp, vertical = 2.dp),
    )
}

/** Fixed warning on first-aid / health guides. */
@Composable
fun HealthWarningBanner() {
    Row(
        Modifier.fillMaxWidth().padding(top = 4.dp).clip(RoundedCornerShape(10.dp))
            .background(MaterialTheme.colorScheme.tertiaryContainer)
            .border(1.dp, MaterialTheme.colorScheme.tertiary, RoundedCornerShape(10.dp))
            .padding(12.dp),
        verticalAlignment = Alignment.Top,
    ) {
        Icon(painterResource(Res.drawable.ic_alert), contentDescription = null, tint = MaterialTheme.colorScheme.onTertiaryContainer, modifier = Modifier.size(22.dp))
        Spacer(Modifier.width(10.dp))
        Text(
            stringResource(Res.string.health_warning),
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onTertiaryContainer,
        )
    }
}

@Composable
private fun LangBadge(lang: String) {
    Text(
        lang.uppercase(), fontSize = 11.sp, fontWeight = FontWeight.Bold,
        color = MaterialTheme.colorScheme.onPrimaryContainer,
        modifier = Modifier.clip(RoundedCornerShape(6.dp)).background(MaterialTheme.colorScheme.primaryContainer)
            .padding(horizontal = 6.dp, vertical = 2.dp),
    )
}

// ---------------------------------------------------------------------------
// Guide
// ---------------------------------------------------------------------------
@Composable
fun GuideScreen(library: Library, guideId: String, nav: AppNav) {
    val onGuide: (String) -> Unit = { nav.openGuide(it) }
    val guide = library.guide(guideId)
    if (guide == null) {
        Text(stringResource(Res.string.not_found), modifier = Modifier.padding(ScreenPadding)); return
    }
    LaunchedEffect(guide.id) { org.offark.app.data.ReadingHistory.opened(guide) } // Home v3 "Seguir leyendo"
    val body by produceState<String?>(null, guide.path) { value = ContentRepository.body(guide) }
    val blocks = remember(body) {
        body?.let { b ->
            val parsed = MarkdownParser.parse(b)
            // The front-matter title is shown in the header: drop a leading H1 that repeats it.
            if (parsed.firstOrNull() is MdBlock.Heading && (parsed.first() as MdBlock.Heading).level == 1) parsed.drop(1) else parsed
        }
    }
    val inline = rememberInlineParser { href ->
        if (org.offark.app.tools.ui.ToolLink.isTool(href)) nav.openTool(href)
        else library.resolveLink(guide, href)?.let { onGuide(it.id) }
    }
    val tasks = remember(blocks) { blocks?.let { collectTasks(it) } ?: emptyList() }
    // F39: read aloud (offline TTS). Chunks = title + headings/paragraphs/list items, no Markdown symbols.
    val speech = remember(blocks) { blocks?.let { listOf(guide.title + ".") + org.offark.app.markdown.SpeechText.chunks(it) } ?: emptyList() }
    val reader = rememberReadAloud(speech, guide.lang)
    val voice = rememberVoiceStatus(guide.lang)
    val langName = stringResource(langNameRes(guide.lang))
    // F39 "Lectura fácil": steps as cards with a pictogram (OpenMoji) and tap-to-listen.
    val easyOn = AppSettings.easyRead
    val board by produceState(org.offark.app.data.Pictograms.board, Unit) { value = org.offark.app.data.Pictograms.load() }
    val matcher = remember(board, guide.lang) { board?.stepMatcher(guide.lang) }
    val stepSpeaker = rememberStepSpeaker(reader, guide.lang)
    LaunchedEffect(reader.state) { if (reader.state == ReadAloud.State.PLAYING) stepSpeaker.forget() }
    LaunchedEffect(easyOn) { if (!easyOn) stepSpeaker.stop() }
    val easy = remember(easyOn, matcher, voice, board, stepSpeaker) {
        if (!easyOn) null
        else EasyRead(matcher, stepSpeaker.takeIf { voice == VoiceStatus.READY }) { id -> board?.byId(id)?.textIn(guide.lang) }
    }
    val autoAllowed = remember(blocks, matcher) { if (blocks != null && matcher != null) matcher.autoAllowed(blocks) else null }
    val ctx = remember(guide, inline, easy) { MdContext(guide, library.lang, inline, library, onGuide, { nav.openPlanSummary(it) }, easy) }
    var aiOpen by remember(guide.id) { mutableStateOf(false) }
    if (aiOpen) {
        val doc = remember(blocks) { blocks?.let { org.offark.app.llm.LlmDocs.fromMarkdown(guide.title, library.lang, it) } }
        AiTextSheet(doc, onDismiss = { aiOpen = false }, onKit = { aiOpen = false; nav.openUsb() })
    }

    // Back from "Elegir en el mapa" (or any other screen) the guide opens where it was, not at the top (M2a)
    val listState = androidx.compose.foundation.lazy.rememberLazyListState()
    LaunchedEffect(guide.id, blocks != null) {
        if (blocks != null) GuideScroll.take(guide.id)?.let { (i, o) -> listState.scrollToItem(i, o) }
    }
    DisposableEffect(guide.id) { onDispose { GuideScroll.keep(guide.id, listState.firstVisibleItemIndex, listState.firstVisibleItemScrollOffset) } }
    Centered {
      Box(Modifier.fillMaxSize()) {
       GuideTextScale {
        LazyColumn(
            state = listState,
            contentPadding = PaddingValues(start = ScreenPadding, end = ScreenPadding, top = 8.dp, bottom = if (reader.state != ReadAloud.State.IDLE) 150.dp else 32.dp),
            verticalArrangement = Arrangement.spacedBy(if (easyOn) 20.dp else 12.dp),
            modifier = Modifier.fillMaxSize(),
        ) {
            item(key = "header") {
                GuideHeader(guide, library)
                if (blocks != null) Column(Modifier.padding(top = 8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    if (speech.size > 1) ListenButton(reader, voice, langName, org.offark.app.tools.Device.isAndroid)
                    EasyReadChip(easyOn)
                    // "Preguntar o resumir con IA" on this guide; never on health, water, food or pet guides (a wrong word or dose there is serious).
                    if (!org.offark.app.data.QaIndex.isMedical(guide) && guide.category !in org.offark.app.llm.LlmPromptBuilder.NO_AI_CATEGORIES) AiTextButton(onClick = { aiOpen = true })
                }
            }
            if (tasks.isNotEmpty()) item(key = "progress") { ChecklistProgress(guide, tasks.map { it.text }) }
            if (blocks == null) item { Text(stringResource(Res.string.loading)) }
            else items(blocks.size) { i -> MdBlockView(blocks[i], ctx, auto = autoAllowed?.getOrNull(i) ?: true) }
            if (easyOn && blocks != null) item(key = "picto-credit") {
                Text(
                    stringResource(Res.string.easy_read_credit),
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (guide.usb.isNotEmpty()) item(key = "usb") { UsbFooter(guide) { nav.openUsb() } }
            if (guide.sources.isNotEmpty()) item(key = "sources") { SourcesFooter(guide) }
            item(key = "report") { ReportErrorFooter(guide) }
        }
       }
        ReadAloudBar(reader, Modifier.align(Alignment.BottomCenter))
      }
    }
}

/**
 * F39 "Texto grande": the guide body uses the in-app text size (Settings) multiplied by the system's
 * font scale, so it works even if the system size was never changed. Only text (sp) grows; the
 * read-aloud bar and the app chrome keep the system size.
 */
@Composable
fun GuideTextScale(content: @Composable () -> Unit) {
    val scale = AppSettings.textScale
    if (scale == 1f) { content(); return }
    val d = LocalDensity.current
    CompositionLocalProvider(LocalDensity provides Density(d.density, d.fontScale * scale), content = content)
}

/** Quick on/off for "Lectura fácil" in the guide (same setting as Ajustes). */
@Composable
private fun EasyReadChip(on: Boolean) {
    FilterChip(
        selected = on,
        onClick = { AppSettings.updateEasyRead(!on) },
        label = { Text(stringResource(Res.string.easy_read_toggle), style = MaterialTheme.typography.labelLarge) },
        leadingIcon = { Icon(painterResource(Res.drawable.tool_pictos), null, modifier = Modifier.size(20.dp)) },
        modifier = Modifier.heightIn(min = 48.dp),
    )
}

@Composable
private fun GuideHeader(guide: Guide, library: Library) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(guide.title, style = MaterialTheme.typography.headlineMedium, color = MaterialTheme.colorScheme.onSurface)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            if (guide.readTime > 0) ReadTime(guide.readTime, small = false)
        }
        if (guide.showsHealthWarning) HealthWarningBanner()
        if (guide.lang != library.lang) Text(
            stringResource(Res.string.only_english),
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary,
        )
    }
}

@Composable
private fun ChecklistProgress(guide: Guide, items: List<String>) {
    val done = items.count { AppSettings.isChecked(guide.id, it) }
    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer)) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    stringResource(Res.string.checklist_progress, done, items.size),
                    style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f),
                )
                TextButton(onClick = { AppSettings.clearChecks(guide.id) }, enabled = done > 0) {
                    Text(stringResource(Res.string.checklist_reset))
                }
            }
            LinearProgressIndicator(
                progress = { if (items.isEmpty()) 0f else done.toFloat() / items.size },
                modifier = Modifier.fillMaxWidth().height(8.dp).clip(RoundedCornerShape(4.dp)),
                color = MaterialTheme.colorScheme.secondary,
                trackColor = MaterialTheme.colorScheme.surface,
            )
        }
    }
}

/** M9: «Informar de un error en esta guía»: kept on the phone, sent by e-mail when the reader wants. */
@Composable
private fun ReportErrorFooter(guide: Guide) {
    var open by remember { mutableStateOf(false) }
    var text by remember { mutableStateOf("") }
    var pending by remember { mutableStateOf(org.offark.app.data.ErrorReports.all()) }
    var note by remember { mutableStateOf<String?>(null) }
    val uri = androidx.compose.ui.platform.LocalUriHandler.current
    val lang = org.offark.app.data.AppSettings.effectiveLanguage
    val saved = stringResource(Res.string.report_saved)
    val subject = stringResource(Res.string.report_subject)
    val noMail = stringResource(Res.string.report_no_mail)
    Column(verticalArrangement = Arrangement.spacedBy(4.dp), modifier = Modifier.padding(top = 8.dp, bottom = 96.dp)) {
        HorizontalDivider(Modifier.padding(vertical = 8.dp))
        TextButton(onClick = { open = true; note = null }) { Text("⚠️ " + stringResource(Res.string.report_button)) }
        note?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
        if (pending.isNotEmpty()) {
            Text(org.jetbrains.compose.resources.pluralStringResource(Res.plurals.report_pending, pending.size, pending.size), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = {
                    val body = org.offark.app.data.ErrorReports.body(pending, org.offark.app.platform.appVersion) { org.offark.app.platform.formatDateTime(it, lang) }
                    if (runCatching { uri.openUri(org.offark.app.data.ErrorReports.mailto(subject, body)) }.isFailure) note = noMail
                }) { Text(stringResource(Res.string.report_send)) }
                TextButton(onClick = { org.offark.app.data.ErrorReports.clear(); pending = emptyList() }) { Text(stringResource(Res.string.report_clear)) }
            }
        }
    }
    if (open) androidx.compose.material3.AlertDialog(
        onDismissRequest = { open = false },
        title = { Text(stringResource(Res.string.report_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(Res.string.report_hint), style = MaterialTheme.typography.bodyMedium)
                androidx.compose.material3.OutlinedTextField(text, { text = it.take(2_000) }, minLines = 4, modifier = Modifier.fillMaxWidth())
            }
        },
        confirmButton = {
            TextButton(enabled = text.isNotBlank(), onClick = {
                org.offark.app.data.ErrorReports.add(org.offark.app.data.ErrorReport(guide.id, guide.title, guide.lang, text, org.offark.app.platform.nowMillis()))
                pending = org.offark.app.data.ErrorReports.all(); text = ""; open = false; note = saved
            }) { Text(stringResource(Res.string.report_save)) }
        },
        dismissButton = { TextButton(onClick = { open = false }) { Text(stringResource(Res.string.report_cancel)) } },
    )
}

@Composable
private fun SourcesFooter(guide: Guide) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        HorizontalDivider(Modifier.padding(vertical = 8.dp))
        Text(stringResource(Res.string.sources), style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
        guide.sources.forEach {
            Text("• $it", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

// ---------------------------------------------------------------------------
// Search
// ---------------------------------------------------------------------------
@Composable
fun SearchScreen(
    library: Library, query: String, onQuery: (String) -> Unit, onAsk: () -> Unit = {},
    onLibraryArticle: (bookId: String, path: String) -> Unit = { _, _ -> },
    onGuide: (String) -> Unit,
) {
    var hits by remember { mutableStateOf<List<SearchHit>?>(null) }
    LaunchedEffect(query, library) {
        if (query.trim().length < 2) { hits = null; return@LaunchedEffect }
        delay(150)
        hits = ContentRepository.search(library, query)
    }
    val voice = rememberVoiceAsk(onText = onQuery) // F21: ask by voice (null in the browser)
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
    Centered {
        Column(Modifier.fillMaxSize()) {
            SearchModeSwitch(ask = false, onSearch = {}, onAsk = onAsk, modifier = Modifier.padding(start = ScreenPadding, end = ScreenPadding, top = ScreenPadding))
            OutlinedTextField(
                value = query,
                onValueChange = onQuery,
                placeholder = { Text(stringResource(Res.string.search_hint)) },
                leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                trailingIcon = {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (query.isNotEmpty()) IconButton(onClick = { onQuery("") }) {
                            Icon(Icons.Default.Clear, contentDescription = stringResource(Res.string.clear))
                        }
                        voice?.let { MicButton(it) }
                    }
                },
                singleLine = true,
                shape = RoundedCornerShape(28.dp),
                modifier = Modifier.fillMaxWidth().padding(ScreenPadding).focusRequester(focus),
            )
            voice?.let { VoicePanel(it, Modifier.padding(start = ScreenPadding, end = ScreenPadding, bottom = ScreenPadding)) }
            val list = hits
            when {
                list == null -> Text(
                    stringResource(Res.string.search_prompt),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = ScreenPadding),
                )
                list.isEmpty() -> Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = ScreenPadding)) {
                    Text(stringResource(Res.string.search_empty, query.trim()), color = MaterialTheme.colorScheme.onSurfaceVariant)
                    // "En tus bibliotecas" (F44): article titles of the ZIM libraries, below the guides.
                    org.offark.app.zim.ui.LibraryTitleHits(query, onLibraryArticle)
                }
                else -> LazyColumn(
                    contentPadding = PaddingValues(start = ScreenPadding, end = ScreenPadding, bottom = ScreenPadding),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    items(list, key = { it.guide.id }) { h ->
                        GuideRow(h.guide, library.lang, snippet = h.snippet, onClick = { onGuide(h.guide.id) })
                    }
                    item(key = "zim") { org.offark.app.zim.ui.LibraryTitleHits(query, onLibraryArticle) }
                }
            }
        }
    }
}

// ---------------------------------------------------------------------------
// Settings
// ---------------------------------------------------------------------------
@Composable
fun SettingsScreen(onShowDisclaimer: () -> Unit, nav: AppNav) {
    var showCountries by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }
    var showLicenses by remember { mutableStateOf(false) }
    var deleted by remember { mutableStateOf(false) }
    val lang = AppSettings.effectiveLanguage
    Centered {
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(ScreenPadding),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            SectionTitle(stringResource(Res.string.settings_language))
            Column(Modifier.selectableGroup()) {
                RadioRow(stringResource(Res.string.lang_system), AppSettings.language == LanguagePref.SYSTEM) { AppSettings.updateLanguage(LanguagePref.SYSTEM) }
                RadioRow(stringResource(Res.string.lang_es), AppSettings.language == LanguagePref.ES) { AppSettings.updateLanguage(LanguagePref.ES) }
                RadioRow(stringResource(Res.string.lang_en), AppSettings.language == LanguagePref.EN) { AppSettings.updateLanguage(LanguagePref.EN) }
                RadioRow(stringResource(Res.string.lang_fr), AppSettings.language == LanguagePref.FR) { AppSettings.updateLanguage(LanguagePref.FR) }
                RadioRow(stringResource(Res.string.lang_pt), AppSettings.language == LanguagePref.PT) { AppSettings.updateLanguage(LanguagePref.PT) }
            }
            HorizontalDivider()
            SectionTitle(stringResource(Res.string.settings_theme))
            Column(Modifier.selectableGroup()) {
                RadioRow(stringResource(Res.string.theme_system), AppSettings.theme == ThemePref.SYSTEM) { AppSettings.updateTheme(ThemePref.SYSTEM) }
                RadioRow(stringResource(Res.string.theme_light), AppSettings.theme == ThemePref.LIGHT) { AppSettings.updateTheme(ThemePref.LIGHT) }
                RadioRow(stringResource(Res.string.theme_dark), AppSettings.theme == ThemePref.DARK) { AppSettings.updateTheme(ThemePref.DARK) }
                RadioRow(stringResource(Res.string.theme_night), AppSettings.theme == ThemePref.NIGHT) { AppSettings.updateTheme(ThemePref.NIGHT) }
            }
            HorizontalDivider()
            SectionTitle(stringResource(Res.string.settings_text_size))
            Column(Modifier.selectableGroup()) {
                val labels = listOf(Res.string.text_size_normal, Res.string.text_size_large, Res.string.text_size_xlarge)
                AppSettings.textScales.forEachIndexed { i, f ->
                    RadioRow(stringResource(labels[i]), AppSettings.textScale == f) { AppSettings.updateTextScale(f) }
                }
            }
            GuideTextScale {
                Text(
                    stringResource(Res.string.text_size_sample), style = MaterialTheme.typography.bodyLarge,
                    modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(MaterialTheme.colorScheme.surfaceContainer).padding(12.dp),
                )
            }
            Text(stringResource(Res.string.text_size_note), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            HorizontalDivider()
            SectionTitle(stringResource(Res.string.settings_easy_read))
            SwitchRow(stringResource(Res.string.easy_read_switch), AppSettings.easyRead) { AppSettings.updateEasyRead(it) }
            Text(stringResource(Res.string.easy_read_note), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            HorizontalDivider()
            SectionTitle(stringResource(Res.string.country))
            NavRow(
                icon = Res.drawable.ic_globe,
                label = EmergencyNumbers.selected?.name(lang) ?: stringResource(Res.string.country_none),
                onClick = { showCountries = true },
            )
            NavRow(icon = Res.drawable.ic_phone, label = stringResource(Res.string.emergency_numbers), onClick = { nav.openEmergencyNumbers() })
            HorizontalDivider()
            SectionTitle(stringResource(Res.string.ficha_title))
            NavRow(icon = Res.drawable.ic_heart_pulse, label = stringResource(Res.string.ficha_open), onClick = { nav.openMedicalCard() })
            if (PlanStore.encrypted) {
                SwitchRow(
                    stringResource(Res.string.ficha_lockscreen),
                    MedicalCardData.showOnLockScreen,
                ) { MedicalCardData.updateShowOnLockScreen(it) }
                Text(stringResource(Res.string.ficha_lockscreen_text), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(stringResource(Res.string.ficha_lockscreen_tip), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            } else {
                Text(stringResource(Res.string.ficha_web_note), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            HorizontalDivider()
            SectionTitle(stringResource(Res.string.mesh_title))
            org.offark.app.messages.ui.MeshSettingsSection()
            HorizontalDivider()
            SectionTitle(stringResource(Res.string.msg_carry_space))
            val quotaScope = rememberCoroutineScope()
            if (org.offark.app.messages.Messages.available) LaunchedEffect(Unit) {
                if (!org.offark.app.messages.Messages.loaded) org.offark.app.messages.Messages.load()
            }
            Column(Modifier.selectableGroup()) {
                for (mb in org.offark.app.messages.Messages.CARRY_QUOTA_OPTIONS) {
                    RadioRow(
                        stringResource(Res.string.msg_carry_option, mb, groupThousands(mb * 2500, lang)),
                        org.offark.app.messages.Messages.carryQuotaMb == mb,
                    ) { quotaScope.launch { org.offark.app.messages.Messages.updateCarryQuota(mb) } }
                }
            }
            Text(
                stringResource(
                    Res.string.msg_carry_space_text,
                    formatKb(org.offark.app.messages.Messages.carriedBytes),
                    "${org.offark.app.messages.Messages.carryQuotaMb} MB",
                ),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            HorizontalDivider()
            // F38: "Proteger mis datos" + emergency wipe (lock/LockUi.kt)
            org.offark.app.lock.ProtectDataSettings(onOpen = { nav.openProtect() })
            HorizontalDivider()
            SectionTitle(stringResource(Res.string.my_data))
            OutlinedButton(
                onClick = { confirmDelete = true },
                colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error),
                modifier = Modifier.heightIn(min = 48.dp),
            ) {
                Icon(painterResource(Res.drawable.ic_trash), null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text(stringResource(Res.string.delete_data))
            }
            if (deleted) Text(stringResource(Res.string.data_deleted), color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.bodyMedium)
            HorizontalDivider()
            SectionTitle(stringResource(Res.string.about))
            Text(stringResource(Res.string.about_text), style = MaterialTheme.typography.bodyMedium)
            Text(emergencyServicesNote(), style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Bold)
            Text(
                stringResource(Res.string.version, appVersion),
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            OutlinedButton(onClick = onShowDisclaimer, modifier = Modifier.heightIn(min = 48.dp)) {
                Text(stringResource(Res.string.show_disclaimer))
            }
            // F36: give the app to another phone without internet
            NavRow(icon = Res.drawable.ic_share, label = stringResource(Res.string.share_entry), onClick = { nav.openShareApp() })
            HorizontalDivider(Modifier.padding(top = 8.dp))
            // Google Play asks for the privacy policy inside the app too; the summary reads offline.
            SectionTitle(stringResource(Res.string.privacy_title))
            Text(stringResource(Res.string.privacy_text), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            val uri = androidx.compose.ui.platform.LocalUriHandler.current
            val privacyUrl = stringResource(Res.string.privacy_url)
            NavRow(icon = Res.drawable.ic_book, label = stringResource(Res.string.privacy_open), onClick = { runCatching { uri.openUri(privacyUrl) } })
            HorizontalDivider(Modifier.padding(top = 8.dp))
            SectionTitle(stringResource(Res.string.licenses))
            Text(stringResource(Res.string.licenses_text), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            NavRow(icon = Res.drawable.ic_book, label = stringResource(Res.string.licenses_full_open), onClick = { showLicenses = true })
        }
    }
    if (showLicenses) LicensesDialog(onClose = { showLicenses = false })
    if (showCountries) CountryPickerDialog(lang, onDismiss = { showCountries = false })
    if (confirmDelete) AlertDialog(
        onDismissRequest = { confirmDelete = false },
        icon = { Icon(painterResource(Res.drawable.ic_trash), null) },
        title = { Text(stringResource(Res.string.delete_data)) },
        text = { Text(stringResource(Res.string.delete_data_text), style = MaterialTheme.typography.bodyLarge) },
        confirmButton = {
            Button(
                onClick = {
                    confirmDelete = false
                    appScope.launch { PlanStore.deleteAll(); org.offark.app.messages.Messages.forget(); org.offark.app.mesh.MeshPrefs.updateEnabled(false); deleted = true }
                },
                colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error, contentColor = MaterialTheme.colorScheme.onError),
            ) { Text(stringResource(Res.string.delete_confirm)) }
        },
        dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text(stringResource(Res.string.cancel)) } },
    )
}

/** "Use your country's emergency number[: X]" — the only place (with the disclaimer) numbers appear. */
@Composable
fun emergencyServicesNote(): String {
    val n = EmergencyNumbers.selected?.primary
    return if (n != null) stringResource(Res.string.emergency_services_note_country, n) else stringResource(Res.string.emergency_services_note)
}

@Composable
fun NavRow(icon: DrawableResource, label: String, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 56.dp).clip(RoundedCornerShape(10.dp)).clickable(onClick = onClick).padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(painterResource(icon), null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(24.dp))
        Spacer(Modifier.width(14.dp))
        Text(label, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
        Icon(painterResource(Res.drawable.ic_chevron), null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(20.dp))
    }
}

@Composable
private fun SectionTitle(text: String) =
    Text(text, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(top = 8.dp))

@Composable
private fun SwitchRow(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 56.dp).clip(RoundedCornerShape(8.dp))
            .toggleable(value = checked, onValueChange = onChange, role = Role.Switch).padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
        Spacer(Modifier.width(12.dp))
        Switch(checked = checked, onCheckedChange = null)
    }
}

@Composable
private fun RadioRow(label: String, selected: Boolean, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 52.dp).clip(RoundedCornerShape(8.dp))
            .selectable(selected = selected, onClick = onClick, role = Role.RadioButton),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RadioButton(selected = selected, onClick = null, modifier = Modifier.padding(horizontal = 12.dp))
        Text(label, style = MaterialTheme.typography.bodyLarge)
    }
}

@Composable
private fun ReadTime(minutes: Int, small: Boolean) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(
            painterResource(Res.drawable.ic_clock), contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(if (small) 14.dp else 18.dp),
        )
        Spacer(Modifier.width(4.dp))
        Text(
            stringResource(Res.string.read_time_min, minutes),
            style = if (small) MaterialTheme.typography.bodySmall else MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/** Brand lockup A: lantern-ark symbol + "OffArk" wordmark + tagline. */
@Composable
fun BrandLockup() {
    val brand = LocalBrand.current
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(bottom = 4.dp)) {
        Image(logoSymbol(brand.logoFlame, brand.logoHull), contentDescription = null, modifier = Modifier.size(44.dp))
        Spacer(Modifier.width(8.dp))
        Text(
            buildAnnotatedString {
                withStyle(SpanStyle(color = MaterialTheme.colorScheme.onSurface)) { append("Off") }
                withStyle(SpanStyle(color = brand.logoHull)) { append("Ark") }
            },
            style = MaterialTheme.typography.headlineMedium, fontSize = 30.sp,
        )
        Spacer(Modifier.width(12.dp))
        Text(
            stringResource(Res.string.tagline),
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(1f),
        )
    }
}

/** 12500 → "12.500" (es) / "12,500" (en). */
private fun groupThousands(n: Int, lang: String): String =
    n.toString().reversed().chunked(3).joinToString(org.offark.app.data.thousandsSeparator(lang)).reversed()

private fun formatKb(bytes: Int): String =
    if (bytes < 1_000_000) "${(bytes + 999) / 1000} KB" else "${bytes / 100_000 / 10.0} MB"

/** Where each guide was left (in memory only, for 30 minutes): reopening it goes back there. */
private object GuideScroll {
    private class At(val index: Int, val offset: Int, val time: Long)
    private val at = HashMap<String, At>()
    fun keep(id: String, index: Int, offset: Int) {
        if (index == 0 && offset == 0) at.remove(id) else at[id] = At(index, offset, org.offark.app.platform.nowMillis())
    }
    fun take(id: String): Pair<Int, Int>? =
        at[id]?.takeIf { org.offark.app.platform.nowMillis() - it.time < 30 * 60_000L }?.let { it.index to it.offset }
}
