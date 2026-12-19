package org.offark.app.zim.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.stringResource
import org.offark.app.data.AppSettings
import org.offark.app.generated.resources.*
import org.offark.app.ui.AppTheme
import org.offark.app.ui.LocalAppTheme
import org.offark.app.zim.LibraryHit
import org.offark.app.zim.ZimBook
import org.offark.app.zim.ZimHtml
import org.offark.app.zim.ZimLibrary
import org.offark.app.zim.ZimPageStyle
import org.offark.app.zim.ZimPlatform
import org.offark.app.zim.ZimPassage
import org.offark.app.zim.ZimTextJobStatus
import org.offark.app.zim.ZimTextJobs
import org.offark.app.zim.ZimTextPlatform
import org.offark.app.zim.ZimTextSearch
import org.offark.app.zim.ZimTextStatus
import org.offark.app.zim.ZimUrls
import org.offark.app.data.DriveItem
import org.offark.app.data.formatBytes
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.height
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.TextButton
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import kotlin.math.roundToInt

/*
 * "En tus bibliotecas" (F44): article titles and, for libraries with a full-text index (phase C),
 * passages inside the articles, under the guide results of Search and "Pregunta a OffArk" (always
 * after the guides); the build offer and consent dialog; and the in-app article viewer.
 */

/**
 * Article titles of the libraries matching [query], then passages inside their articles (full text),
 * then an offer to prepare full-text search for a library in the app language that lacks it.
 * Nothing at all when there is nothing to show.
 */
@Composable
fun LibraryTitleHits(query: String, onOpen: (bookId: String, path: String) -> Unit, modifier: Modifier = Modifier) {
    if (!ZimPlatform.supported) return
    val lang = AppSettings.effectiveLanguage
    var hits by remember { mutableStateOf<List<LibraryHit>>(emptyList()) }
    var passages by remember { mutableStateOf<List<ZimPassage>>(emptyList()) }
    var offer by remember { mutableStateOf<ZimBook?>(null) }
    var consent by remember { mutableStateOf<ZimBook?>(null) }
    val version = ZimLibrary.version
    val textVersion = ZimTextSearch.version
    LaunchedEffect(query, version, textVersion, lang) {
        if (query.trim().length < 2) { hits = emptyList(); passages = emptyList(); offer = null; return@LaunchedEffect }
        delay(200)
        hits = runCatching { ZimLibrary.search(query, lang) }.getOrDefault(emptyList())
        passages = runCatching { ZimTextSearch.search(query, lang) }.getOrDefault(emptyList())
        offer = if (!ZimTextPlatform.supported) null else runCatching {
            ZimLibrary.books().firstOrNull { b ->
                b.matchesLanguage(lang) && ZimTextSearch.status(b) != ZimTextStatus.READY && ZimTextJobs.states[b.id]?.status.let {
                    it == null || it == ZimTextJobStatus.FAILED || it == ZimTextJobStatus.NO_SPACE
                }
            }
        }.getOrNull()
    }
    consent?.let { b -> ZimTextConsentDialog(b) { consent = null } }
    if (hits.isEmpty() && passages.isEmpty() && offer == null) return
    Column(modifier.fillMaxWidth().padding(top = 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(stringResource(Res.string.zim_section), style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
            Text(
                stringResource(Res.string.zim_section_note),
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        hits.forEach { h -> LibraryHitRow(h) { onOpen(h.bookId, h.path) } }
        if (passages.isNotEmpty()) {
            Column(Modifier.padding(top = 4.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(stringResource(Res.string.zim_text_results), style = MaterialTheme.typography.titleSmall)
                Text(stringResource(Res.string.zim_text_note), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            // Health libraries: the app's health warning, once, above their passages.
            if (passages.any { it.medical }) HealthWarningRow()
            passages.forEach { p -> LibraryPassageCard(p) { onOpen(p.bookId, p.path) } }
        }
        offer?.let { b ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    stringResource(Res.string.zim_text_offer, b.title), style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f),
                )
                TextButton(onClick = { consent = b }) { Text(stringResource(Res.string.zim_text_prepare)) }
            }
        }
    }
}

@Composable
internal fun HealthWarningRow() {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp))
            .background(MaterialTheme.colorScheme.tertiaryContainer)
            .border(1.dp, MaterialTheme.colorScheme.tertiary, RoundedCornerShape(10.dp))
            .padding(10.dp),
        verticalAlignment = Alignment.Top,
    ) {
        Icon(painterResource(Res.drawable.ic_alert), null, tint = MaterialTheme.colorScheme.onTertiaryContainer, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(8.dp))
        Text(
            stringResource(Res.string.health_warning), style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onTertiaryContainer,
        )
    }
}

/** A passage inside a library article: same look as a guide passage, with "Abrir artículo". */
@Composable
internal fun LibraryPassageCard(p: ZimPassage, onOpen: () -> Unit) {
    Card(
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(
                stringResource(Res.string.zim_text_where, p.title, p.book.title),
                style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary,
                maxLines = 2, overflow = TextOverflow.Ellipsis,
            )
            if (p.heading.isNotBlank()) Text(p.heading, style = MaterialTheme.typography.titleMedium)
            Text(highlighted(p.excerpt, p.highlights), style = MaterialTheme.typography.bodyLarge)
            OutlinedButton(onClick = onOpen, modifier = Modifier.heightIn(min = 48.dp)) {
                Icon(painterResource(Res.drawable.ic_book), null, Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text(stringResource(Res.string.zim_text_open))
            }
        }
    }
}

private fun highlighted(text: String, marks: List<IntRange>): AnnotatedString = buildAnnotatedString {
    append(text)
    for (r in marks) if (r.first >= 0 && r.last < text.length) addStyle(SpanStyle(fontWeight = FontWeight.Bold), r.first, r.last + 1)
}

/** Consent before building a library's full-text index: time, battery, space; "only while charging". */
@Composable
fun ZimTextConsentDialog(book: ZimBook, onDismiss: () -> Unit) {
    val lang = AppSettings.effectiveLanguage
    var chargingOnly by remember { mutableStateOf(true) }
    val size = book.location.size
    val need = ZimTextJobs.estimateSpace(size)
    val free = remember { ZimTextPlatform.freeBytes() }
    val start = { ZimTextJobs.request(book, chargingOnly); onDismiss() }
    // The progress notification (with Pause) needs POST_NOTIFICATIONS on Android 13+: asked here, like
    // Mi kit and Recibir; if it is denied the build runs the same, only without the notification.
    val notifNeeded = remember { org.offark.app.kit.KitEngine.notificationPermissionNeeded() != null }
    val askNotif = org.offark.app.kit.rememberNotificationPermissionRequest { start() }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(Res.string.zim_text_dialog_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    stringResource(
                        Res.string.zim_text_dialog_text, book.title, formatBytes((size * ZimTextJobs.INDEX_FRACTION).toLong(), lang),
                        ZimTextJobs.estimateMinutes(size), ZimTextJobs.estimateBatteryPercent(size),
                    ),
                )
                if (free in 0 until need) Text(
                    stringResource(Res.string.zim_text_dialog_space, formatBytes(need, lang)),
                    color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium,
                )
                Row(
                    Modifier.fillMaxWidth().heightIn(min = 48.dp).clickable { chargingOnly = !chargingOnly },
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Checkbox(checked = chargingOnly, onCheckedChange = null, modifier = Modifier.padding(end = 8.dp))
                    Text(stringResource(Res.string.zim_text_only_charging))
                }
                Text(stringResource(Res.string.zim_text_dialog_auto), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        },
        confirmButton = {
            TextButton(onClick = { if (notifNeeded) askNotif() else start() }) { Text(stringResource(Res.string.zim_text_prepare)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(Res.string.zim_text_not_now)) } },
    )
}

/**
 * Full-text search state of a library on its Mi kit card: ready, preparing (with progress and Pause),
 * waiting to carry on by itself (charger, battery, USB drive, Android's limit; Pause stops that), paused
 * or half done (Continue), or not prepared (Prepare). If the file is not open, only a build waiting for its USB drive.
 */
@Composable
fun ZimTextIndexPanel(item: DriveItem) {
    if (!ZimTextPlatform.supported) return
    val version = ZimLibrary.version
    val book by produceState<ZimBook?>(null, item.id, version) {
        value = runCatching {
            val all = ZimLibrary.books()
            all.firstOrNull { it.location.item?.id == item.id } ?: all.firstOrNull { it.location.fileName == item.path.substringAfterLast('/') }
        }.getOrNull()
    }
    val b = book
    if (b == null) {
        // The library is on a USB drive that is not plugged in: a saved build waits for it.
        val name = item.path.substringAfterLast('/')
        val waiting = ZimTextJobs.pending().firstOrNull { it.locationKey == "saf:${item.path}" || it.locationKey.endsWith("/$name") }
            ?.takeIf { ZimTextJobs.states[it.bookId]?.status.let { s -> s == null || s == ZimTextJobStatus.WAITING_DRIVE } }
            ?: return
        val pct = (waiting.progress * 100).toInt().coerceIn(0, 100)
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                stringResource(Res.string.zim_text_waiting_drive, pct), style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f),
            )
            TextButton(onClick = { ZimTextJobs.pause(waiting.bookId) }) { Text(stringResource(Res.string.zim_text_pause)) }
        }
        return
    }
    var consent by remember { mutableStateOf(false) }
    if (consent) ZimTextConsentDialog(b) { consent = false }
    @Suppress("UNUSED_VARIABLE") val tv = ZimTextSearch.version // read the status again when it changes
    val job = ZimTextJobs.states[b.id]
    val status = ZimTextSearch.status(b)
    fun pct(f: Float) = (f * 100).toInt().coerceIn(0, 100)
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        when {
            job?.status == ZimTextJobStatus.RUNNING -> {
                Text(stringResource(Res.string.zim_text_running, pct(job.progress)), style = MaterialTheme.typography.bodySmall)
                LinearProgressIndicator(progress = { job.progress }, modifier = Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(3.dp)))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(stringResource(Res.string.zim_text_auto_note), style = MaterialTheme.typography.bodySmall, color = muted, modifier = Modifier.weight(1f))
                    TextButton(onClick = { ZimTextJobs.pause(b.id) }) { Text(stringResource(Res.string.zim_text_pause)) }
                }
            }
            job?.status == ZimTextJobStatus.QUEUED -> Text(stringResource(Res.string.zim_text_queued), style = MaterialTheme.typography.bodySmall, color = muted)
            job != null && job.status in WAITING -> Row(verticalAlignment = Alignment.CenterVertically) {
                val res = when (job.status) {
                    ZimTextJobStatus.WAITING_BATTERY -> Res.string.zim_text_waiting_battery
                    ZimTextJobStatus.WAITING_DRIVE -> Res.string.zim_text_waiting_drive
                    ZimTextJobStatus.WAITING_LATER -> Res.string.zim_text_waiting_later
                    else -> Res.string.zim_text_waiting_charger
                }
                Text(stringResource(res, pct(job.progress)), style = MaterialTheme.typography.bodySmall, color = muted, modifier = Modifier.weight(1f))
                TextButton(onClick = { ZimTextJobs.pause(b.id) }) { Text(stringResource(Res.string.zim_text_pause)) }
            }
            status == ZimTextStatus.READY -> Text(stringResource(Res.string.zim_text_ready), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
            else -> {
                val partial = ZimTextSearch.partial(b) ?: job?.progress?.takeIf { job.status == ZimTextJobStatus.PAUSED }
                val text = when {
                    job?.status == ZimTextJobStatus.NO_SPACE -> stringResource(Res.string.zim_text_no_space)
                    job?.status == ZimTextJobStatus.FAILED -> stringResource(Res.string.zim_text_failed)
                    partial != null && job?.status == ZimTextJobStatus.PAUSED -> stringResource(Res.string.zim_text_paused, pct(partial))
                    partial != null -> stringResource(Res.string.zim_text_partial, pct(partial))
                    status == ZimTextStatus.STALE -> stringResource(Res.string.zim_text_stale)
                    status == ZimTextStatus.DAMAGED -> stringResource(Res.string.zim_text_damaged)
                    else -> stringResource(Res.string.zim_text_none)
                }
                val button = when {
                    partial != null && job?.status != ZimTextJobStatus.FAILED && job?.status != ZimTextJobStatus.NO_SPACE -> stringResource(Res.string.zim_text_continue)
                    status == ZimTextStatus.NONE && job == null -> stringResource(Res.string.zim_text_prepare)
                    else -> stringResource(Res.string.zim_text_again)
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(text, style = MaterialTheme.typography.bodySmall, color = muted, modifier = Modifier.weight(1f))
                    Spacer(Modifier.width(8.dp))
                    OutlinedButton(onClick = { consent = true }) { Text(button) }
                }
            }
        }
    }
}

private val WAITING = setOf(
    ZimTextJobStatus.WAITING_CHARGER, ZimTextJobStatus.WAITING_BATTERY, ZimTextJobStatus.WAITING_DRIVE, ZimTextJobStatus.WAITING_LATER,
)

@Composable
private fun LibraryHitRow(h: LibraryHit, onClick: () -> Unit) {
    Card(
        onClick = onClick,
        shape = RoundedCornerShape(12.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
    ) {
        Row(Modifier.padding(horizontal = 14.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(painterResource(Res.drawable.ic_book), null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(22.dp))
            Spacer(Modifier.width(12.dp))
            Column {
                Text(h.hit.title, style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
                val target = h.hit.target.title
                if (h.hit.entry != h.hit.target.index && target != h.hit.title) {
                    Text("→ $target", style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                Text(
                    stringResource(Res.string.zim_in_library, h.book.title),
                    style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

/** Lets the top bar's back arrow go back inside the article viewer first. */
object ZimViewerBack {
    var handler: (() -> Boolean)? = null
    fun goBack(): Boolean = handler?.invoke() == true
}

/** Opens a library's article viewer from outside the search (Mi kit, guide footers); set by App. */
object ZimNav {
    /** (bookId, path): an empty path is the library's home page. */
    var open: (String, String) -> Unit = { _, _ -> }
    /** The library's home, going back to it when it is already behind this article. */
    var home: (String) -> Unit = { open(it, "") }
    /** Packs (the AI sheet's "Ir a Packs" when the phone has no model). */
    var kit: () -> Unit = {}
}

/** Top bar title of the viewer: the library's title. */
fun zimBookTitle(bookId: String): String? = ZimLibrary.book(bookId)?.title

/** The article viewer: the library's own HTML, CSS and images, offline, in the app's theme and text size. */
@Composable
fun ZimArticleScreen(bookId: String, path: String) {
    val state by produceState<Pair<Boolean, ZimBook?>>(false to null, bookId) {
        ZimLibrary.books()
        value = true to ZimLibrary.book(bookId)
    }
    val (loaded, book) = state
    // No article asked for: its front page in the reader's language if it has one per language (ZimLanguageHome),
    // otherwise the library's home (search, topics, A–Z), ZimHomeUi.kt.
    val lang = org.offark.app.data.AppSettings.effectiveLanguage
    val langHome by produceState<String?>(null, book, lang) {
        value = if (book == null || path.isNotEmpty()) "" else kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) { org.offark.app.zim.ZimLanguageHome.of(book, lang) } ?: ""
    }
    if (path.isEmpty() && book != null && ZimPlatform.supported) {
        val home = langHome
        if (home == null) { Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }; return }
        if (home.isNotEmpty()) return ZimArticleScreen(bookId, home)
        return ZimLibraryHome(book)
    }
    if (!ZimPlatform.supported || (loaded && book == null)) {
        Box(Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
            Text(
                stringResource(if (ZimPlatform.supported) Res.string.zim_not_available else Res.string.zim_browser_only),
                style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        return
    }
    if (book == null) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
        return
    }
    val colors = MaterialTheme.colorScheme
    val theme = LocalAppTheme.current
    val css = themeCss(theme, colors.background, colors.onBackground, colors.primary, colors.outlineVariant)
    val wikipedia = stringResource(Res.string.zim_wikipedia_footer, "%TITLE%")
    val library = stringResource(Res.string.zim_library_footer, book.title, book.date.ifBlank { "?" })
    val source = if (book.creator.isNotBlank() || book.publisher.isNotBlank())
        stringResource(Res.string.zim_source_footer, listOf(book.creator, book.publisher).filter { it.isNotBlank() }.distinct().joinToString(", ")) else ""
    val license = if (book.license.isNotBlank()) stringResource(Res.string.zim_license_footer, book.license) else ""
    val notFound = "<html><head><meta charset=\"utf-8\"></head><body style=\"font-family:sans-serif;padding:1em\"><p>" +
        ZimHtml.escape(stringResource(Res.string.zim_not_found_page)) + "</p></body></html>"
    val pdfNoText = stringResource(Res.string.zim_pdf_no_text)
    val homeIntro = stringResource(Res.string.zim_home_intro, "%N%")
    val homeOther = stringResource(Res.string.zim_home_other_format)
    val pdfPages = if (ZimPlatform.pdfPages) stringResource(Res.string.zim_pdf_view_pages) else ""
    val style = remember(css, wikipedia, library, source, license, notFound, pdfNoText, homeIntro, homeOther, pdfPages, book) {
        ZimPageStyle(css, { title ->
            ZimHtml.footer(
                if (book.isWikipedia) listOf(wikipedia.replace("%TITLE%", title), library)
                else listOf(source, license, library),
            )
        }, notFound, pdfNoText, homeIntro, homeOther, pdfPages, READER_HOME_CSS)
    }
    val zoom = (100 * AppSettings.textScale * LocalDensity.current.fontScale).roundToInt().coerceIn(50, 300)
    // Full-text results open at their section ("path#anchor").
    val (articlePath, anchor) = remember(book, path) { ZimUrls.splitAnchor(book.file, path) }
    // The page on screen (links change it), for "Preguntar o resumir con IA".
    var page by remember(book, articlePath) { mutableStateOf(articlePath) }
    var aiOpen by remember(book) { mutableStateOf(false) }
    // Translating the page on the phone (F56): from the library's language into the app's
    val tr = rememberZimTranslation(book, style)
    Column(Modifier.fillMaxSize()) {
        ZimReaderBar(book, onAi = if (org.offark.app.llm.LocalLlm.supported) ({ aiOpen = true }) else null,
            onTranslate = tr.offerFor(page)?.let { { tr.toggle(page) } }, translated = tr.shown)
        tr.Status()
        ZimWebView(
            book = book,
            url = ZimUrls.url(book.id, articlePath, anchor),
            style = style,
            textZoom = zoom,
            background = colors.background,
            externalLinkMessage = stringResource(Res.string.zim_external_link),
            modifier = Modifier.weight(1f).fillMaxWidth(),
            onPage = { page = it },
            navigate = tr.navigate,
            trLabels = tr.labels,
            onTranslateMore = { tr.more(page) },
            onTranslated = { tr.shown = it },
        )
    }
    if (aiOpen) {
        val lang = AppSettings.effectiveLanguage
        val doc by produceState<org.offark.app.llm.AiDoc?>(null, book, page) {
            value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) { zimAiDoc(book, page, lang) }
        }
        org.offark.app.ui.AiTextSheet(doc, onDismiss = { aiOpen = false }, onKit = { aiOpen = false; ZimNav.kit() })
    }
}

/** The article at [path] of [book] as a text for the AI, by sections; empty when it has no text (or cannot be read). */
internal fun zimAiDoc(book: ZimBook, path: String, lang: String): org.offark.app.llm.AiDoc {
    val entry = ZimUrls.lookup(book.file, path)?.let { book.file.resolve(it) }
    val passages = entry?.let { e -> runCatching { org.offark.app.zim.ZimDocText.passages(book.file, e, cached = true) }.getOrNull() }.orEmpty()
    val title = entry?.let { org.offark.app.zim.ZimDocText.title(book.file, it, emptyMap()) } ?: path.substringAfterLast('/')
    return org.offark.app.llm.AiDoc(title, lang, org.offark.app.llm.LlmDocs.merged(passages.map { org.offark.app.llm.AiSection(it.heading.trim(), it.text.trim()) }))
}

/** Platform view (Android: a web view that answers every request locally). */
@Composable
expect fun ZimWebView(
    book: ZimBook,
    url: String,
    style: ZimPageStyle,
    textZoom: Int,
    background: Color,
    externalLinkMessage: String,
    modifier: Modifier,
    /** The decoded path of each page shown (no leading '/', no anchor), for "Preguntar o resumir con IA". */
    onPage: (String) -> Unit = {},
    /** (counter, url): load this url when the counter changes (the translated or the original page). */
    navigate: Pair<Int, String>? = null,
    /** Notice and links of a translated page (ZimTranslate); null: translation not offered. */
    trLabels: org.offark.app.zim.ZimTranslate.Labels? = null,
    /** The page's "translate what follows" link. */
    onTranslateMore: () -> Unit = {},
    /** Whether the page shown is the translated one. */
    onTranslated: (Boolean) -> Unit = {},
)

private fun Color.css(): String = "#" + (toArgb() and 0xFFFFFF).toString(16).padStart(6, '0')

/**
 * Pages made for a computer screen, on a phone (tester feedback, 16 dec 2026: Vikidia): fixed widths and
 * floats are dropped, tables scroll sideways inside the page and rows of boxes wrap. Project Gutenberg's
 * header (filters that need JavaScript) is hidden.
 */
internal const val READER_CSS =
    "img{max-width:100%;height:auto}" +
        ".pure-skin-gutenberg header,.pure-skin-gutenberg .l10nselector,#spinner,.zim_epub,.site-header--link img{display:none!important}" +
        // Ready.gov, on any screen: the curtain of its menu (it needs JavaScript) and boxes wider than the page.
        ".usa-overlay{display:none!important}.usa-section,.dialog-off-canvas-main-canvas{overflow-x:clip}.skip-link{display:none!important}" +
        "@media(max-width:720px){" +
        "html,body{max-width:100%;overflow-wrap:break-word}" +
        ".mw-body,#content,#bodyContent{margin-left:0!important;margin-right:0!important;border:0!important}" +
        ".mw-body{padding:12px!important}" +
        ".mw-parser-output div,.mw-parser-output p,.mw-parser-output section,.mw-parser-output figure{max-width:100%!important;box-sizing:border-box}" +
        ".mw-parser-output table{display:block;width:auto!important;min-width:0!important;max-width:100%!important;overflow-x:auto;float:none!important;margin-left:0!important;margin-right:0!important}" +
        ".mw-parser-output [style*=\"display: flex\"],.mw-parser-output [style*=\"display:flex\"]{flex-wrap:wrap}" +
        ".mw-parser-output [class^=\"portal-boton\"]{width:50%!important;border-radius:0!important}" +
        "pre{white-space:pre-wrap;overflow-wrap:anywhere}" +
        // Wikis: photo galleries, notices, fact boxes and formulas with a fixed width.
        ".gallery{padding-left:0!important}.gallerybox,.gallerybox .thumb{max-width:100%!important;box-sizing:border-box}" +
        ".gallerybox .thumb{height:auto!important}" +
        ".mw-parser-output figure.noresize{display:block;overflow-x:auto}" +
        ".mbox__content,.mbox__content__wrapper{display:block!important}.mbox__content *{overflow-wrap:anywhere!important;word-break:break-word}" +
        ".mw-parser-output .infobox{width:100%!important;overflow-wrap:anywhere}" +
        ".mw-parser-output .infobox>tbody{display:table;width:100%}.mw-parser-output .infobox img{max-width:min(100%,65vw)}" +
        // Place names on a small map keep their letters together.
        ".mw-parser-output .infobox [style*=\"absolute\"],.mw-parser-output .infobox [style*=\"absolute\"] *{overflow-wrap:normal!important}" +
        // Photos go over the text, not beside it: the column that was left was a few letters wide.
        ".mw-parser-output figure[typeof~=\"mw:File/Thumb\"],.mw-parser-output .thumb.tright,.mw-parser-output .thumb.tleft,.mw-parser-output .floatright,.mw-parser-output .floatleft" +
        "{float:none!important;margin:8px auto!important}" +
        ".navbox tbody,.navbox tr,.navbox th,.navbox td{display:block!important;width:auto!important;white-space:normal!important;text-align:left!important}" +
        "math{max-width:100%;overflow-x:auto;overflow-y:hidden}" +
        // Tables of data still scroll on their own when they do not fit, but fit more often.
        ".mw-parser-output .wikitable{font-size:.85em!important}" +
        ".mw-parser-output .wikitable th,.mw-parser-output .wikitable td{padding:3px 4px!important}" +
        ".mw-parser-output th,.mw-parser-output td{white-space:normal!important;hyphens:auto}" +
        // A table with a single row only places boxes side by side: one under another.
        ".mw-parser-output table:not(.wikitable):not(:has(>tbody>tr+tr))>tbody,.mw-parser-output table:not(.wikitable):not(:has(>tbody>tr+tr))>tbody>tr," +
        ".mw-parser-output table:not(.wikitable):not(:has(>tbody>tr+tr))>tbody>tr>td{display:block;width:auto!important}" +
        // Appropedia's and iFixit's home pages.
        ".grid-3{grid-template-columns:minmax(0,1fr)!important}.main-page-project{width:auto!important;max-width:100%!important}" +
        "div.homepage-top h1{width:auto!important;max-width:100%;padding-left:12px;padding-right:12px;font-size:28px!important}" +
        // Project Gutenberg's books: verses that never wrap, page numbers in the margin, thick rules.
        ".poem,.poem *{white-space:normal!important}.poem{margin-left:8%!important}.pagenum{display:none!important}" +
        "body{width:auto!important;min-width:0!important}[class~=\"g0\"],[class~=\"g1\"],[class~=\"g2\"],[class~=\"g3\"],[class~=\"g4\"],.chapter>h2{margin-right:0!important}" +
        ".tit,.aftit{overflow-x:clip}p.box{width:auto!important;max-width:100%!important;margin-left:0!important;margin-right:0!important;box-sizing:border-box}" +
        "[class^=\"versos\"]{margin-left:0!important;margin-right:0!important}" +
        "body>div,body>p,body>pre,.pg_body_wrapper div,.pg_body_wrapper p{max-width:100%!important;box-sizing:border-box}" +
        "hr,img{max-width:100%;box-sizing:border-box}" +
        ".figure,[class^=\"fig\"]{max-width:100%!important}" +
        "body>table,.pg_body_wrapper table,.transnote table,.tnotes table,.transcriberNote table,.indice table,.tei table{display:block;max-width:100%!important;overflow-x:auto}" +
        "}"

/**
 * Home pages of the libraries: their tables only place boxes side by side (Wikibooks), so on a phone
 * the boxes go one under another.
 */
internal const val READER_HOME_CSS =
    "@media(max-width:720px){" +
        ".mw-parser-output table,.mw-parser-output tbody,.mw-parser-output tr,.mw-parser-output td,.mw-parser-output th" +
        "{display:block!important;width:auto!important;height:auto!important;box-sizing:border-box}" +
        ".mw-parser-output p,.mw-parser-output div{min-width:0!important;max-width:100%!important}" +
        ".mw-parser-output [style*=\"nowrap\"],.mw-parser-output .nowrap{white-space:normal!important}.mw-parser-output a.external{overflow-wrap:anywhere}" +
        ".mw-ui-button{max-width:100%;white-space:normal!important;box-sizing:border-box}" +
        "}"

/** Light: the library's own look. Dark and night (red on black): forced colours, dimmed images. */
internal fun themeCss(theme: AppTheme, bg: Color, fg: Color, link: Color, outline: Color): String {
    if (theme == AppTheme.LIGHT) return READER_CSS
    val img = if (theme == AppTheme.NIGHT) "img{filter:grayscale(1) sepia(1) hue-rotate(-50deg) saturate(3) brightness(.5)}"
    else "img{opacity:.85}"
    return READER_CSS +
        "html,body{background:${bg.css()}!important;color:${fg.css()}!important}" +
        "*{background-color:transparent!important;background-image:none!important;color:inherit!important;border-color:${outline.css()}!important;box-shadow:none!important;text-shadow:none!important}" +
        "a,a *{color:${link.css()}!important}" +
        // Stack Exchange: votes and dates carry their own dark letters.
        "[class*=\"fc-\"]:not(a){color:${fg.css()}!important}" +
        // Titles over a photo (iFixit's categories): light letters on a white photo could not be read.
        ".categoryListCell h5.title,.blurbListCell h5.title,.featured-category-title{background-color:${bg.css()}!important}" +
        ".featured-category-item{position:relative}.featured-category-title{position:absolute!important;top:auto!important;bottom:0!important;left:0!important;right:0!important;" +
        "width:auto!important;height:auto!important;margin:0!important;padding:6px 4px!important;line-height:1.2!important;transform:none!important}" + img
}
