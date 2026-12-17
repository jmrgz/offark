package org.offark.app.zim.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.offark.app.ui.getString
import org.jetbrains.compose.resources.stringResource
import org.offark.app.data.AppSettings
import org.offark.app.data.DriveState
import org.offark.app.generated.resources.*
import org.offark.app.tools.ui.install
import org.offark.app.translate.MtModels
import org.offark.app.translate.TranslateOutcome
import org.offark.app.translate.Translator
import org.offark.app.zim.ZimBook
import org.offark.app.zim.ZimDocTitles
import org.offark.app.zim.ZimPageStyle
import org.offark.app.zim.ZimResponse
import org.offark.app.zim.ZimServer
import org.offark.app.zim.ZimTranslate
import org.offark.app.zim.ZimUrls

/** "Translate this page" in the library viewer (F56): state, the work and its progress line. */
class ZimTranslation internal constructor(
    private val book: ZimBook,
    private val style: ZimPageStyle,
    private val scope: CoroutineScope,
    /** The library's language (ISO 639-1); null when unknown or several ("mul"). */
    private val bookFrom: String?,
    /** The app's language. */
    private val to: String,
    val labels: ZimTranslate.Labels,
) {
    /** A library in several languages ("mul", our survival library): each document's own, from its "database.js". */
    private val docLangs: Map<String, String> by lazy {
        if (bookFrom != null) emptyMap()
        else runCatching { ZimDocTitles.docs(book.file) }.getOrDefault(emptyList())
            .mapNotNull { d -> ZimTranslate.langOf(d.lang)?.let { d.path to it } }.toMap()
    }

    /** (from, to) for this page; null when it is not offered for translation (already in the app's language, unknown…). */
    fun offerFor(page: String): Pair<String, String>? {
        if (!Translator.supported) return null
        val clean = page.substringBefore('#').substringBefore('?')
        val from = bookFrom ?: docLangs.entries.firstOrNull { clean == it.key || clean.endsWith("/" + it.key) }?.value ?: return null
        return if (from != to) from to to else null
    }

    /** The page on screen is the translated one. */
    var shown by mutableStateOf(false)
    /** (counter, url) for the viewer to load. */
    var navigate by mutableStateOf<Pair<Int, String>?>(null)
        private set
    private var progress by mutableStateOf<Pair<Int, Int>?>(null)
    private var copying by mutableStateOf<Float?>(null)
    private var message by mutableStateOf<String?>(null)
    private var job: Job? = null
    internal var used = false

    private fun go(url: String) { navigate = ((navigate?.first ?: 0) + 1) to url }

    /** The bar's button: translate the page, or back to the original when it is the translated one. */
    fun toggle(page: String) {
        val (_, to) = offerFor(page) ?: return
        if (shown) { go(ZimUrls.url(book.id, page)); return }
        if ((ZimTranslate.remaining(book.id, page, to) ?: -1) >= 0 && job?.isActive != true) {
            // Already (partly) translated: show it at once
            if (ZimTranslate.rendered(book.id, page, to, labels) != null) { go(translatedUrl(page, to)); return }
        }
        run(page)
    }

    /** The page's "translate what follows" link. */
    fun more(page: String) = run(page, landAtNew = true)

    private fun translatedUrl(page: String, to: String) = ZimUrls.url(book.id, page) + "?" + ZimTranslate.QUERY + "=" + to

    private fun run(page: String, landAtNew: Boolean = false) {
        val (from, to) = offerFor(page) ?: return
        if (job?.isActive == true) return
        message = null
        used = true
        job = scope.launch {
            // The translator's models: on the phone, or copied from the packs the first time (as the Translate tool does)
            val installed = Translator.installed()
            val packItems = if (DriveState.live) DriveState.manifest?.items.orEmpty().filter { it.type == "mt" } else emptyList()
            val dirs = MtModels.withPacks(installed, MtModels.directions(packItems.map { it.path }))
            val route = MtModels.route(dirs, from, to)
            if (route == null) { message = getString(Res.string.zim_tr_missing, from.uppercase(), to.uppercase()); return@launch }
            val here = installed.map { it.key }.toSet()
            val need = route.filter { it.key !in here }.flatMap { d -> packItems.filter { MtModels.split(it.path)?.first == d.key } }
            if (need.isNotEmpty()) {
                copying = 0f
                val err = install(need) { copying = it }
                copying = null
                if (err != null) { message = err; return@launch }
            }
            // The page exactly as the viewer shows it, then the next batch of its blocks
            val raw = ZimUrls.url(book.id, page).substringAfter(".invalid").ifEmpty { "/" }
            val html = withContext(Dispatchers.Default) {
                (runCatching { ZimServer.serve(book.id, book.file, raw, true, style) }.getOrNull() as? ZimResponse.Content)
                    ?.takeIf { it.mime == "text/html" }?.bytes?.decodeToString()
            }
            if (html == null) { message = getString(Res.string.zim_tr_failed); return@launch }
            progress = 0 to 1
            val r = ZimTranslate.translateNext(book.id, page, html, from, to, { Translator.translate(from, to, it) }) { d, t -> progress = d to t }
            progress = null
            when (r) {
                // "&v=": a url differing only in its #anchor would just scroll the old page, not load the new one
                null -> go(translatedUrl(page, to) + if (landAtNew) "&v=${(navigate?.first ?: 0) + 1}#" + ZimTranslate.AT else "")
                TranslateOutcome.NotInstalled -> message = getString(Res.string.zim_tr_missing, from.uppercase(), to.uppercase())
                else -> message = getString(Res.string.zim_tr_failed)
            }
        }
    }

    /** Progress or problem, under the bar. */
    @Composable
    fun Status() {
        val c = copying
        val p = progress
        val m = message
        if (c == null && p == null && m == null) return
        Column(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp)) {
            when {
                c != null -> {
                    LinearProgressIndicator(progress = { c }, modifier = Modifier.fillMaxWidth())
                    Text(stringResource(Res.string.zim_tr_copying), style = MaterialTheme.typography.bodySmall)
                }
                p != null -> {
                    LinearProgressIndicator(progress = { if (p.second == 0) 0f else p.first.toFloat() / p.second }, modifier = Modifier.fillMaxWidth())
                    Text(stringResource(Res.string.zim_tr_working, p.first, p.second), style = MaterialTheme.typography.bodySmall)
                }
                m != null -> Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(m, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error, modifier = Modifier.weight(1f))
                    TextButton(onClick = { message = null }) { Text(stringResource(Res.string.ok)) }
                }
            }
        }
    }
}

@Composable
internal fun rememberZimTranslation(book: ZimBook, style: ZimPageStyle): ZimTranslation {
    val scope = rememberCoroutineScope()
    val to = AppSettings.effectiveLanguage
    val labels = ZimTranslate.Labels(
        stringResource(Res.string.zim_tr_notice), stringResource(Res.string.zim_tr_original),
        stringResource(Res.string.zim_tr_rest), stringResource(Res.string.zim_tr_more),
    )
    val t = remember(book, style, to, labels.notice) {
        ZimTranslation(book, style, scope, ZimTranslate.langOf(book.language), to, labels)
    }
    // The models take 40–80 MB of RAM: freed when leaving the page
    DisposableEffect(t) { onDispose { if (t.used) Translator.release() } }
    return t
}
