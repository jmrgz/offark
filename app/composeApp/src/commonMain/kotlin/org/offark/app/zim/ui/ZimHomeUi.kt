package org.offark.app.zim.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.stringResource
import org.offark.app.data.AppSettings
import org.offark.app.generated.resources.*
import org.offark.app.zim.ZimAz
import org.offark.app.zim.ZimBook
import org.offark.app.zim.ZimBrowse
import org.offark.app.zim.ZimDoc
import org.offark.app.zim.ZimDocTitles
import org.offark.app.zim.ZimLibrary
import org.offark.app.zim.ZimPassage
import org.offark.app.zim.ZimTextPlatform
import org.offark.app.zim.ZimTextSearch
import org.offark.app.zim.ZimTextStatus
import org.offark.app.zim.ZimTitleHit
import org.offark.app.zim.ZimTopic
import org.offark.app.zim.ZimUrls

/*
 * Home of a library (16 dec 2026, tester feedback: "echo en falta buscadores y navegabilidad"): a plain
 * search box that looks only in this library, its front page, its topics and every title from A to Z.
 * No AI and no JavaScript. Collections (Project Gutenberg, zimgit) show their books instead of A–Z.
 */

/** What was typed and where the list was, kept while reading an article and coming back. */
private class HomeState {
    var query by mutableStateOf("")
    val list = LazyListState()
    var topicsOpen by mutableStateOf(false)
    /** Kept so that the list is whole at once when coming back, and stays where it was. */
    var data: HomeData? = null
}

private val states = HashMap<String, HomeState>()

private class HomeData(val docs: List<ZimDoc>, val topics: List<ZimTopic>, val front: String?)

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ZimLibraryHome(book: ZimBook) {
    val st = remember(book.id) { states.getOrPut(book.id) { HomeState() } }
    val scope = rememberCoroutineScope()
    val data by produceState(st.data, book) {
        if (value == null) value = withContext(Dispatchers.Default) {
            val docs = ZimDocTitles.docs(book.file)
            HomeData(docs, if (docs.isEmpty()) runCatching { ZimBrowse.topics(book.file) }.getOrDefault(emptyList()) else emptyList(), ZimBrowse.frontPage(book.file))
        }.also { st.data = it }
    }
    val version = ZimLibrary.version // the title cache has just been built: better order and search
    val az = remember(book, version) { ZimAz.of(book) }
    var hits by remember(book) { mutableStateOf<List<ZimTitleHit>?>(null) }
    var passages by remember(book) { mutableStateOf<List<ZimPassage>>(emptyList()) }
    var consent by remember { mutableStateOf(false) }
    val lang = AppSettings.effectiveLanguage
    val q = st.query.trim()
    LaunchedEffect(q, book, version, ZimTextSearch.version) {
        if (q.length < 2) { hits = null; passages = emptyList(); return@LaunchedEffect }
        delay(200)
        hits = withContext(Dispatchers.Default) { runCatching { book.search.search(q, 60) }.getOrDefault(emptyList()) }
        passages = try { ZimTextSearch.search(q, lang, 10, onlyBook = book.id) } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (_: Exception) { emptyList() }
    }
    if (consent) ZimTextConsentDialog(book) { consent = false }
    fun open(path: String) = ZimNav.open(book.id, path)

    val d = data
    // Back to the top when a search starts: the list may be a million titles down.
    LaunchedEffect(hits != null) { if (hits != null) st.list.scrollToItem(0) }
    Column(Modifier.fillMaxSize()) {
    // Always in sight, outside the list: from the middle of the index there was no way back to it.
    OutlinedTextField(
        value = st.query, onValueChange = { st.query = it }, singleLine = true,
        label = { Text(stringResource(if (d?.docs?.isNotEmpty() == true) Res.string.zim_nav_search_books else Res.string.zim_nav_search)) },
        leadingIcon = { Icon(painterResource(Res.drawable.ic_search), null, Modifier.size(22.dp)) },
        trailingIcon = if (st.query.isEmpty()) null else ({
            IconButton(onClick = { st.query = "" }) { Icon(painterResource(Res.drawable.ic_close), stringResource(Res.string.tr_clear), Modifier.size(20.dp)) }
        }),
        modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 8.dp),
    )
    LazyColumn(state = st.list, contentPadding = PaddingValues(16.dp), modifier = Modifier.fillMaxWidth().weight(1f)) {
        item(key = "about") {
            if (book.description.isNotBlank()) Text(
                book.description, Modifier.padding(bottom = 8.dp), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        val found = hits
        if (found != null) {
            if (found.isEmpty() && passages.isEmpty()) item(key = "none") {
                Text(stringResource(Res.string.zim_nav_none, q), Modifier.padding(vertical = 12.dp), style = MaterialTheme.typography.bodyLarge)
            }
            items(found, key = { "h" + it.entry }) { h ->
                val target = h.target.title
                TitleRow(h.title, if (h.entry != h.target.index && target != h.title) "→ $target" else null) { open(ZimUrls.urlPath(book.file, h.target)) }
            }
            if (passages.isNotEmpty()) {
                item(key = "pt") { Section(stringResource(Res.string.zim_text_results)) }
                if (passages.any { it.medical }) item(key = "pw") { HealthWarningRow() }
                items(passages) { p -> Column(Modifier.padding(vertical = 4.dp)) { LibraryPassageCard(p) { open(p.path) } } }
            }
            // Titles only until the library's text has been prepared: say it and offer it.
            if (ZimTextPlatform.supported && ZimTextSearch.status(book) != ZimTextStatus.READY) item(key = "offer") {
                Row(Modifier.padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(stringResource(Res.string.zim_nav_titles_only), Modifier.weight(1f), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    TextButton(onClick = { consent = true }) { Text(stringResource(Res.string.zim_text_prepare)) }
                }
            }
            return@LazyColumn
        }
        if (d == null) return@LazyColumn
        item(key = "ways") {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                d.front?.let { f -> OutlinedButton(onClick = { open(f) }) { Text(stringResource(Res.string.zim_nav_front)) } }
                OutlinedButton(onClick = {
                    scope.launch { withContext(Dispatchers.Default) { runCatching { ZimBrowse.random(book) }.getOrNull() }?.let(::open) }
                }) { Text(stringResource(Res.string.zim_nav_random)) }
                // Our own libraries (tools/campo) carry each document's licence and attribution on this page
                book.file.find(book.file.articleNamespace, "creditos.html")?.let { c ->
                    OutlinedButton(onClick = { open(ZimUrls.urlPath(book.file, c)) }) { Text(stringResource(Res.string.zim_nav_credits)) }
                }
            }
        }
        if (d.docs.isNotEmpty()) {
            item(key = "dt") { Section(stringResource(Res.string.zim_nav_books, d.docs.size)) }
            items(d.docs) { doc ->
                TitleRow(doc.title, doc.author.ifBlank { doc.description.takeIf { it != doc.title } }) {
                    book.file.find(book.file.articleNamespace, doc.path)?.let { open(ZimUrls.urlPath(book.file, it)) }
                }
            }
            return@LazyColumn
        }
        if (d.topics.isNotEmpty()) {
            item(key = "tt") { Section(stringResource(Res.string.zim_nav_topics)) }
            val few = if (st.topicsOpen) d.topics else d.topics.take(TOPICS_SHOWN)
            items(few, key = { "t" + it.path }) { t -> TitleRow(t.title, null) { open(t.path) } }
            if (few.size < d.topics.size) item(key = "tm") {
                TextButton(onClick = { st.topicsOpen = true }) { Text(stringResource(Res.string.zim_nav_all_topics, d.topics.size)) }
            }
        }
        if (az != null) {
            // Items above the first title: description, ways, topics, the A–Z title and the letters.
            val topics = if (d.topics.isEmpty()) 0 else 1 + (if (st.topicsOpen) d.topics.size else minOf(TOPICS_SHOWN, d.topics.size) + (if (d.topics.size > TOPICS_SHOWN) 1 else 0))
            val before = 2 + topics + 2
            item(key = "at") { Section(stringResource(Res.string.zim_nav_az)) }
            stickyHeader(key = "letters") {
                Row(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.background).horizontalScroll(rememberScrollState())) {
                    for (c in ZimAz.LETTERS) Text(
                        c.toString(), style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.clip(RoundedCornerShape(8.dp)).clickable {
                            scope.launch {
                                val at = withContext(Dispatchers.Default) { az.positionOf(c) }
                                st.list.scrollToItem(before + at, -LETTERS_PX)
                            }
                        }.padding(horizontal = 14.dp, vertical = 12.dp),
                    )
                }
            }
            items(az.count) { i ->
                val e by produceState<org.offark.app.zim.ZimEntry?>(null, az, i) { value = withContext(Dispatchers.Default) { az.entry(i) } }
                TitleRow(e?.title ?: "…", null) { e?.let { open(ZimUrls.urlPath(book.file, it)) } }
            }
        }
    }
    }
}

private const val TOPICS_SHOWN = 8
/** Room for the letters row, which stays on top of the list. */
private const val LETTERS_PX = 130

@Composable
private fun Section(text: String) =
    Text(text, Modifier.padding(top = 16.dp, bottom = 4.dp), style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)

@Composable
private fun TitleRow(title: String, sub: String?, onClick: () -> Unit) {
    Column(Modifier.fillMaxWidth().clickable(onClick = onClick)) {
        Column(Modifier.heightIn(min = 48.dp).padding(vertical = 10.dp), verticalArrangement = Arrangement.Center) {
            Text(title, style = MaterialTheme.typography.bodyLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
            if (!sub.isNullOrBlank()) Text(sub, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
    }
}

/** Over an article: search and index of its library, and the AI as one small button (it used to cover the text). */
@Composable
internal fun ZimReaderBar(book: ZimBook, onAi: (() -> Unit)?, onTranslate: (() -> Unit)? = null, translated: Boolean = false) {
    Row(
        Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surfaceContainer).padding(start = 12.dp, end = 4.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(
            Modifier.weight(1f).heightIn(min = 48.dp).clip(RoundedCornerShape(24.dp)).background(MaterialTheme.colorScheme.surfaceVariant)
                .clickable { ZimNav.home(book.id) }.padding(horizontal = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(painterResource(Res.drawable.ic_search), null, Modifier.size(20.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.width(10.dp))
            Text(
                stringResource(Res.string.zim_nav_bar), style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
        }
        if (onTranslate != null) IconButton(onClick = onTranslate) {
            Icon(
                painterResource(Res.drawable.tool_translate),
                stringResource(if (translated) Res.string.zim_tr_original else Res.string.zim_tr_button), Modifier.size(24.dp),
                tint = if (translated) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.primary,
            )
        }
        if (onAi != null) IconButton(onClick = onAi) {
            Icon(painterResource(Res.drawable.ic_bot), stringResource(Res.string.llm_text_fab), Modifier.size(24.dp), tint = MaterialTheme.colorScheme.primary)
        }
    }
}
