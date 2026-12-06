package org.offark.app.tools.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.intl.LocaleList
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource
import org.offark.app.data.AppSettings
import org.offark.app.data.Phrase
import org.offark.app.data.PhraseBook
import org.offark.app.data.PhraseLanguage
import org.offark.app.data.Phrases
import org.offark.app.data.Pictograms
import org.offark.app.generated.resources.*
import org.offark.app.platform.Speech
import org.offark.app.platform.SpeechListener
import org.offark.app.platform.VoiceStatus
import org.offark.app.tools.KeepScreenOn
import org.offark.app.ui.Centered

/** BCP-47 tag used for text shaping/glyph choice (Han variants for zh, etc.). */
internal fun phraseLocaleTag(code: String): String = when (code) {
    "zh" -> "zh-Hans-CN"
    "hi" -> "hi-IN"
    "ar" -> "ar"
    "pt" -> "pt-BR"
    else -> code
}

/** Scripts that Atkinson Hyperlegible (Latin only) does not cover: use the system font (Noto) directly. */
private fun usesSystemFont(code: String) = code in setOf("ar", "uk", "ru", "zh", "hi")

/**
 * Text in a phrase-book language: right-to-left layout for Arabic, the language's locale for shaping,
 * and the system font for non-Latin scripts (Android ships Noto Naskh Arabic, Devanagari, CJK, Cyrillic;
 * the browser preview registers a small Noto subset in main.kt).
 */
@Composable
fun PhraseText(
    text: String,
    lang: PhraseLanguage,
    style: TextStyle,
    modifier: Modifier = Modifier,
    textAlign: TextAlign = TextAlign.Start,
    autoSize: TextAutoSize? = null,
) {
    val dir = if (lang.rtl) LayoutDirection.Rtl else LayoutDirection.Ltr
    val s = style.copy(
        textDirection = if (lang.rtl) TextDirection.Rtl else TextDirection.Ltr,
        localeList = LocaleList(phraseLocaleTag(lang.code)),
        textAlign = textAlign,
        fontFamily = if (usesSystemFont(lang.code)) FontFamily.Default else style.fontFamily,
        color = if (style.color.isSpecified) style.color else MaterialTheme.colorScheme.onSurface,
    )
    CompositionLocalProvider(LocalLayoutDirection provides dir) {
        BasicText(text, modifier = modifier, style = s, autoSize = autoSize)
    }
}

private val androidx.compose.ui.graphics.Color.isSpecified get() = this != androidx.compose.ui.graphics.Color.Unspecified

@Composable
internal fun LanguagesCard(mine: PhraseLanguage, theirs: PhraseLanguage, onMine: () -> Unit, onTheirs: () -> Unit, onSwap: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(MaterialTheme.colorScheme.surfaceContainer)
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(14.dp)).padding(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        LangButton(stringResource(Res.string.phr_mine), mine, Modifier.weight(1f), onMine)
        IconButton(onClick = onSwap, modifier = Modifier.size(48.dp)) {
            Icon(painterResource(Res.drawable.ic_refresh), contentDescription = stringResource(Res.string.phr_swap))
        }
        LangButton(stringResource(Res.string.phr_theirs), theirs, Modifier.weight(1f), onTheirs)
    }
}

@Composable
private fun LangButton(label: String, lang: PhraseLanguage, modifier: Modifier, onClick: () -> Unit) {
    Column(
        modifier.heightIn(min = 64.dp).clip(RoundedCornerShape(10.dp)).clickable(onClick = onClick).padding(horizontal = 10.dp, vertical = 6.dp),
        verticalArrangement = Arrangement.Center,
    ) {
        Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        PhraseText(lang.name, lang, MaterialTheme.typography.titleMedium.copy(fontSize = 20.sp), textAlign = TextAlign.Left)
    }
}

@Composable
internal fun ReviewNote(text: String) {
    Row(verticalAlignment = Alignment.Top) {
        Icon(painterResource(Res.drawable.ic_alert), null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(16.dp).padding(top = 2.dp))
        Spacer(Modifier.width(6.dp))
        Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
fun PhrasesTool(onOpenPictograms: () -> Unit = {}, onOpenTranslate: () -> Unit = {}) {
    val appLang = AppSettings.effectiveLanguage
    val book by produceState(Phrases.book, Unit) { value = Phrases.load() }
    val board by produceState(Pictograms.board, Unit) { value = Pictograms.load() }
    val b = book ?: return
    if (b.phrases.isEmpty()) {
        ToolColumn { NoteCard(stringResource(Res.string.en_not_available), warning = true) }
        return
    }
    val mine = b.language(Phrases.mineOr(appLang)) ?: b.languages.first()
    val theirs = b.language(Phrases.theirsOr(appLang, b)) ?: b.languages.last()
    var picker by remember { mutableStateOf<Boolean?>(null) } // true = mine, false = theirs
    var open by remember { mutableStateOf<Phrase?>(null) }
    var query by remember { mutableStateOf("") }
    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()
    val pictoFor: (Phrase) -> String? = { p -> board?.forPhrase(p.pictogram)?.id }

    // Favourites ("Mis frases") first, then the book's categories.
    val favs = Phrases.favourites.mapNotNull { id -> b.phrases.firstOrNull { it.id == id } }
    val cats = b.categories.keys.filter { c -> b.phrases.any { it.category == c } }
    // Index of each section header in the LazyColumn (for the chips).
    val headerIndex = run {
        var i = 2 // languages card + note row
        val m = LinkedHashMap<String, Int>()
        if (favs.isNotEmpty()) { m[FAV_SECTION] = i; i += 1 + favs.size }
        cats.forEach { c ->
            m[c] = i
            val n = b.phrasesIn(c).size
            i += 1 + if (c == "numbers") (n + 3) / 4 else n
        }
        m
    }
    val results = remember(query, b, mine.code, theirs.code) { b.search(query, setOf(mine.code, theirs.code, "en")) }
    val searching = query.isNotBlank()

    Centered {
        Column(Modifier.fillMaxSize()) {
            OutlinedTextField(
                value = query, onValueChange = { query = it },
                singleLine = true,
                placeholder = { Text(stringResource(Res.string.phr_search)) },
                leadingIcon = { Icon(painterResource(Res.drawable.ic_search), null) },
                trailingIcon = {
                    if (searching) IconButton(onClick = { query = "" }, modifier = Modifier.size(48.dp)) {
                        Icon(painterResource(Res.drawable.ic_close), stringResource(Res.string.phr_search_clear))
                    }
                },
                modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 8.dp),
            )
            if (!searching) Row(
                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                headerIndex.keys.forEach { c ->
                    FilterChip(
                        selected = false,
                        onClick = { scope.launch { listState.animateScrollToItem(headerIndex[c] ?: 0) } },
                        label = { Text(if (c == FAV_SECTION) stringResource(Res.string.phr_favourites) else b.categoryName(c, appLang)) },
                        leadingIcon = if (c == FAV_SECTION) ({ Icon(painterResource(Res.drawable.ic_star_filled), null, Modifier.size(18.dp)) }) else null,
                    )
                }
            } else Spacer(Modifier.size(6.dp))
            LazyColumn(
                state = listState,
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxSize(),
            ) {
                item(key = "langs") {
                    LanguagesCard(mine, theirs, onMine = { picker = true }, onTheirs = { picker = false }) {
                        val m = mine.code; Phrases.chooseMine(theirs.code); Phrases.chooseTheirs(m)
                    }
                }
                if (searching) {
                    item(key = "count") {
                        Text(
                            if (results.isEmpty()) stringResource(Res.string.phr_search_none) else pluralStringResource(Res.plurals.phr_search_count, results.size, results.size),
                            style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                        )
                    }
                    items(results, key = { "s-" + it.id }) { p -> PhraseRow(p, mine, theirs, pictoFor(p)) { open = p } }
                    if (results.isEmpty()) item(key = "to-pictos") { PictogramsLink(onOpenPictograms) }
                    return@LazyColumn
                }
                item(key = "note") {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        if (b.needsReview(theirs.code)) ReviewNote(stringResource(Res.string.phr_review_note, theirs.name))
                        Text(stringResource(Res.string.phr_intro), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        PictogramsLink(onOpenPictograms)
                        TranslateLink(onOpenTranslate)
                    }
                }
                if (favs.isNotEmpty()) {
                    item(key = "h-$FAV_SECTION") { SectionHeader(stringResource(Res.string.phr_favourites)) }
                    items(favs, key = { "f-" + it.id }) { p -> PhraseRow(p, mine, theirs, pictoFor(p)) { open = p } }
                }
                cats.forEach { c ->
                    item(key = "h-$c") { SectionHeader(b.categoryName(c, appLang)) }
                    val list = b.phrasesIn(c)
                    if (c == "numbers") {
                        list.chunked(4).forEachIndexed { r, row ->
                            item(key = "n-$r") {
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    row.forEach { p -> NumberTile(p, theirs, Modifier.weight(1f)) { open = p } }
                                    repeat(4 - row.size) { Spacer(Modifier.weight(1f)) }
                                }
                            }
                        }
                    } else {
                        items(list, key = { "p-" + it.id }) { p -> PhraseRow(p, mine, theirs, pictoFor(p)) { open = p } }
                    }
                }
            }
        }
    }

    picker?.let { forMine ->
        LanguagePickerDialog(
            b, selected = if (forMine) mine.code else theirs.code,
            title = stringResource(if (forMine) Res.string.phr_mine else Res.string.phr_theirs),
            onPick = { code -> if (forMine) Phrases.chooseMine(code) else Phrases.chooseTheirs(code); picker = null },
            onDismiss = { picker = null },
        )
    }
    open?.let { p -> PhraseCardDialog(p, mine, theirs, b, pictoFor(p)) { open = null } }
}

private const val FAV_SECTION = "__fav"

@Composable
private fun SectionHeader(text: String) {
    Text(
        text, style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(top = 10.dp).semantics { heading() },
    )
}

@Composable
private fun PictogramsLink(onClick: () -> Unit) {
    TextButton(onClick = onClick, modifier = Modifier.heightIn(min = 48.dp)) {
        Icon(painterResource(Res.drawable.tool_pictos), null, Modifier.size(18.dp))
        Spacer(Modifier.width(8.dp))
        Text(stringResource(Res.string.phr_to_pictos))
    }
}

/** Link to Traducir (F22) for texts that are not in the phrase book. */
@Composable
private fun TranslateLink(onClick: () -> Unit) {
    TextButton(onClick = onClick, modifier = Modifier.heightIn(min = 48.dp)) {
        Icon(painterResource(Res.drawable.tool_translate), null, Modifier.size(18.dp))
        Spacer(Modifier.width(8.dp))
        Text(stringResource(Res.string.phr_to_translate))
    }
}

@Composable
private fun PhraseRow(p: Phrase, mine: PhraseLanguage, theirs: PhraseLanguage, picto: String?, onClick: () -> Unit) {
    val fav = Phrases.isFavourite(p.id)
    Row(
        Modifier.fillMaxWidth().heightIn(min = 64.dp).clip(RoundedCornerShape(12.dp))
            .background(MaterialTheme.colorScheme.surfaceContainer)
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(12.dp))
            .clickable(onClick = onClick).padding(start = 10.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (picto != null) {
            PictoImage(picto, null, Modifier.size(48.dp), padding = 3.dp)
            Spacer(Modifier.width(10.dp))
        } else Spacer(Modifier.width(4.dp))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            PhraseText(p.textIn(theirs.code), theirs, MaterialTheme.typography.titleLarge.copy(fontSize = 22.sp, lineHeight = 30.sp), Modifier.fillMaxWidth())
            if (mine.code != theirs.code) PhraseText(
                p.textIn(mine.code), mine,
                MaterialTheme.typography.bodyMedium.copy(color = MaterialTheme.colorScheme.onSurfaceVariant), Modifier.fillMaxWidth(),
            )
        }
        IconButton(onClick = { Phrases.toggleFavourite(p.id) }, modifier = Modifier.size(48.dp)) {
            Icon(
                painterResource(if (fav) Res.drawable.ic_star_filled else Res.drawable.ic_star),
                stringResource(if (fav) Res.string.phr_fav_remove else Res.string.phr_fav_add),
                tint = if (fav) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun NumberTile(p: Phrase, theirs: PhraseLanguage, modifier: Modifier, onClick: () -> Unit) {
    Column(
        modifier.heightIn(min = 88.dp).clip(RoundedCornerShape(12.dp)).background(MaterialTheme.colorScheme.surfaceContainer)
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(12.dp))
            .clickable(onClick = onClick).padding(6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Text(p.digit ?: "", fontSize = 32.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
        PhraseText(p.textIn(theirs.code), theirs, MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
    }
}

@Composable
internal fun LanguagePickerDialog(b: PhraseBook, selected: String, title: String, onPick: (String) -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            LazyColumn(Modifier.heightIn(max = 460.dp)) {
                items(b.languages, key = { it.code }) { l ->
                    Row(
                        Modifier.fillMaxWidth().heightIn(min = 52.dp).clip(RoundedCornerShape(8.dp)).clickable { onPick(l.code) },
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RadioButton(selected = l.code == selected, onClick = null, modifier = Modifier.padding(horizontal = 8.dp))
                        PhraseText(l.name, l, MaterialTheme.typography.bodyLarge, Modifier.weight(1f), textAlign = TextAlign.Left)
                        Text(l.code.uppercase(), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(horizontal = 8.dp))
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(Res.string.cancel)) } },
    )
}

/** Full-screen card: the phrase big in THEIR language, mine small below, read aloud if a voice exists. */
@Composable
private fun PhraseCardDialog(p: Phrase, mine: PhraseLanguage, theirs: PhraseLanguage, b: PhraseBook, picto: String?, onClose: () -> Unit) {
    var rotated by remember { mutableStateOf(false) }
    var speaking by remember { mutableStateOf(false) }
    val voice by produceState<VoiceStatus?>(null, theirs.code) { value = if (Speech.supported) Speech.voiceStatus(theirs.code) else null }
    DisposableEffect(p.id) { onDispose { Speech.stop() } }
    Dialog(onDismissRequest = onClose, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        KeepScreenOn()
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            Column(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    PhraseText(theirs.name, theirs, MaterialTheme.typography.titleMedium.copy(color = MaterialTheme.colorScheme.primary), Modifier.weight(1f), textAlign = TextAlign.Left)
                    TextButton(onClick = onClose, modifier = Modifier.heightIn(min = 48.dp)) {
                        Icon(painterResource(Res.drawable.ic_close), null, modifier = Modifier.size(20.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(stringResource(Res.string.phr_close))
                    }
                }
                Column(
                    Modifier.weight(1f).fillMaxWidth().graphicsLayer { rotationZ = if (rotated) 180f else 0f }
                        .clip(RoundedCornerShape(20.dp)).background(MaterialTheme.colorScheme.surfaceContainer)
                        .border(2.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(20.dp)).padding(20.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                ) {
                    if (picto != null) PictoImage(picto, null, Modifier.size(112.dp), padding = 8.dp)
                    if (p.digit != null) Text(p.digit, fontSize = 120.sp, lineHeight = 130.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                    Box(Modifier.weight(1f, fill = false).fillMaxWidth(), contentAlignment = Alignment.Center) {
                        PhraseText(
                            p.textIn(theirs.code), theirs,
                            MaterialTheme.typography.displayLarge.copy(fontWeight = FontWeight.Bold, lineHeight = 1.25.em()),
                            Modifier.fillMaxWidth().semantics { liveRegion = LiveRegionMode.Polite },
                            textAlign = TextAlign.Center,
                            autoSize = TextAutoSize.StepBased(minFontSize = 22.sp, maxFontSize = if (p.digit != null) 56.sp else 88.sp, stepSize = 2.sp),
                        )
                    }
                }
                if (mine.code != theirs.code) PhraseText(
                    p.textIn(mine.code), mine,
                    MaterialTheme.typography.titleMedium.copy(color = MaterialTheme.colorScheme.onSurfaceVariant),
                    Modifier.fillMaxWidth(), textAlign = TextAlign.Center,
                )
                if (p.needsReview(theirs.code)) Text(
                    stringResource(Res.string.phr_review_short), style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth(),
                )
                when (voice) {
                    VoiceStatus.READY -> BigButton(
                        stringResource(if (speaking) Res.string.phr_stop else Res.string.phr_speak),
                        onClick = {
                            if (speaking) { Speech.stop(); speaking = false }
                            else {
                                speaking = true
                                Speech.speak(listOf(p.textIn(theirs.code)), 0, theirs.code, 0.85f, object : SpeechListener {
                                    override fun onChunk(index: Int) {}
                                    override fun onDone() { speaking = false }
                                    override fun onError() { speaking = false }
                                    override fun onInterrupted() { speaking = false }
                                })
                            }
                        },
                        icon = if (speaking) Res.drawable.ic_stop else Res.drawable.ic_volume,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    VoiceStatus.MISSING, VoiceStatus.NO_ENGINE -> NoteCard(
                        stringResource(if (voice == VoiceStatus.NO_ENGINE) Res.string.phr_no_engine else Res.string.phr_no_voice, theirs.name),
                        icon = Res.drawable.ic_volume,
                    ) {
                        if (org.offark.app.tools.Device.isAndroid) TextButton(onClick = { Speech.openSettings() }, modifier = Modifier.heightIn(min = 48.dp)) {
                            Text(stringResource(Res.string.tts_settings))
                        }
                    }
                    null -> Unit
                }
                OutlinedButton(onClick = { rotated = !rotated }, modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp)) {
                    Icon(painterResource(Res.drawable.ic_refresh), null, modifier = Modifier.size(20.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(stringResource(Res.string.phr_rotate))
                }
            }
        }
    }
}

private fun Double.em() = androidx.compose.ui.unit.TextUnit(this.toFloat(), androidx.compose.ui.unit.TextUnitType.Em)
