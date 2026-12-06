package org.offark.app.tools.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.min
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.stringResource
import org.offark.app.data.AppSettings
import org.offark.app.data.PhraseBook
import org.offark.app.data.PhraseLanguage
import org.offark.app.data.Phrases
import org.offark.app.data.PictogramBoard
import org.offark.app.data.Pictograms
import org.offark.app.generated.resources.*
import org.offark.app.platform.Speech
import org.offark.app.platform.SpeechListener
import org.offark.app.platform.VoiceStatus
import org.offark.app.tools.KeepScreenOn
import org.offark.app.ui.AppTheme
import org.offark.app.ui.Centered
import org.offark.app.ui.LocalAppTheme
import org.offark.app.ui.NightDiagramFilter

/**
 * A pictogram on its "paper": OpenMoji is drawn for a light background, so it stays on white in the dark
 * theme too (like the guide diagrams); in *Noche roja* it is inverted to red on black.
 */
@Composable
fun PictoImage(id: String, contentDescription: String?, modifier: Modifier = Modifier, padding: Dp = 6.dp) {
    val night = LocalAppTheme.current == AppTheme.NIGHT
    Box(
        modifier.clip(RoundedCornerShape(12.dp)).background(if (night) Color.Black else Color.White).padding(padding),
        contentAlignment = Alignment.Center,
    ) {
        val res = Pictograms.drawable(id)
        if (res != null) Image(
            painterResource(res), contentDescription,
            contentScale = ContentScale.Fit,
            colorFilter = if (night) NightDiagramFilter else null,
            modifier = Modifier.fillMaxSize(),
        )
    }
}

@Composable
fun PictogramsTool(onOpenPhrases: () -> Unit = {}) {
    val appLang = AppSettings.effectiveLanguage
    val book by produceState(Phrases.book, Unit) { value = Phrases.load() }
    val board by produceState(Pictograms.board, Unit) { value = Pictograms.load() }
    val pb = book ?: return
    val b = board ?: return
    if (b.pictograms.isEmpty() || pb.languages.isEmpty()) {
        ToolColumn { NoteCard(stringResource(Res.string.en_not_available), warning = true) }
        return
    }
    // Same "my / their language" pair as the phrase book (shared settings).
    val mine = pb.language(Phrases.mineOr(appLang)) ?: pb.languages.first()
    val theirs = pb.language(Phrases.theirsOr(appLang, pb)) ?: pb.languages.last()
    var picker by remember { mutableStateOf<Boolean?>(null) }
    var building by remember { mutableStateOf(Pictograms.sentence.isNotEmpty()) }
    var open by remember { mutableStateOf<List<String>?>(null) }
    val gridState = rememberLazyGridState()
    val scope = rememberCoroutineScope()
    val cats = b.categories.keys.filter { c -> b.pictograms.any { it.category == c } }
    val headerIndex = remember(b) {
        var i = 2 // languages + intro
        cats.associateWith { c -> val at = i; i += 1 + b.inCategory(c).size; at }
    }

    Centered {
        Column(Modifier.fillMaxSize()) {
            Row(
                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                FilterChip(
                    selected = building,
                    onClick = { building = !building },
                    label = { Text(stringResource(Res.string.picto_build)) },
                    leadingIcon = { Icon(painterResource(Res.drawable.ic_plus), null, Modifier.size(18.dp)) },
                    modifier = Modifier.heightIn(min = 48.dp),
                )
                cats.forEach { c ->
                    FilterChip(
                        selected = false,
                        onClick = { scope.launch { gridState.animateScrollToItem(headerIndex[c] ?: 0) } },
                        label = { Text(b.categoryName(c, appLang)) },
                        modifier = Modifier.heightIn(min = 48.dp),
                    )
                }
            }
            if (building || Pictograms.sentence.isNotEmpty()) SentenceBar(b, theirs, onShow = { open = Pictograms.sentence })
            LazyVerticalGrid(
                columns = GridCells.Adaptive(minSize = 104.dp),
                state = gridState,
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 24.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxSize(),
            ) {
                item(key = "langs", span = { GridItemSpan(maxLineSpan) }) {
                    LanguagesCard(mine, theirs, onMine = { picker = true }, onTheirs = { picker = false }) {
                        val m = mine.code; Phrases.chooseMine(theirs.code); Phrases.chooseTheirs(m)
                    }
                }
                item(key = "intro", span = { GridItemSpan(maxLineSpan) }) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            stringResource(if (building) Res.string.picto_intro_build else Res.string.picto_intro),
                            style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        if (b.needsReview(theirs.code)) ReviewNote(stringResource(Res.string.picto_review_note, theirs.name))
                        TextButton(onClick = onOpenPhrases, modifier = Modifier.heightIn(min = 48.dp)) {
                            Icon(painterResource(Res.drawable.tool_phrases), null, Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text(stringResource(Res.string.picto_to_phrases))
                        }
                    }
                }
                cats.forEach { c ->
                    item(key = "h-$c", span = { GridItemSpan(maxLineSpan) }) {
                        Text(
                            b.categoryName(c, appLang), style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.padding(top = 10.dp).semantics { heading() },
                        )
                    }
                    items(b.inCategory(c), key = { "p-" + it.id }) { p ->
                        PictoTile(p.id, p.textIn(theirs.code), theirs, p.textIn(mine.code).takeIf { mine.code != theirs.code }) {
                            if (building) Pictograms.add(p.id) else open = listOf(p.id)
                        }
                    }
                }
                item(key = "credit", span = { GridItemSpan(maxLineSpan) }) {
                    Text(
                        stringResource(Res.string.picto_credit), style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 12.dp),
                    )
                }
            }
        }
    }

    picker?.let { forMine ->
        LanguagePickerDialog(
            pb, selected = if (forMine) mine.code else theirs.code,
            title = stringResource(if (forMine) Res.string.phr_mine else Res.string.phr_theirs),
            onPick = { code -> if (forMine) Phrases.chooseMine(code) else Phrases.chooseTheirs(code); picker = null },
            onDismiss = { picker = null },
        )
    }
    open?.let { ids -> PictoCardDialog(ids, b, pb, mine, theirs, onAdd = { Pictograms.add(it); building = true }) { open = null } }
}

@Composable
private fun PictoTile(id: String, word: String, theirs: PhraseLanguage, mineWord: String?, onClick: () -> Unit) {
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(MaterialTheme.colorScheme.surfaceContainer)
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(14.dp))
            .clickable(role = Role.Button, onClick = onClick).padding(6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        PictoImage(id, null, Modifier.fillMaxWidth().aspectRatio(1f))
        PhraseText(word, theirs, MaterialTheme.typography.titleSmall.copy(fontSize = 16.sp, lineHeight = 20.sp), Modifier.fillMaxWidth(), textAlign = TextAlign.Center)
        if (mineWord != null) Text(
            mineWord, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center, maxLines = 2, modifier = Modifier.fillMaxWidth(),
        )
    }
}

/** The sentence being built: small pictograms in order + show / delete last / clear. */
@Composable
private fun SentenceBar(b: PictogramBoard, theirs: PhraseLanguage, onShow: () -> Unit) {
    val ids = Pictograms.sentence
    val dir = LocalLayoutDirection.current
    Column(
        Modifier.padding(horizontal = 16.dp, vertical = 4.dp).fillMaxWidth().clip(RoundedCornerShape(14.dp))
            .background(MaterialTheme.colorScheme.secondaryContainer).padding(8.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        if (ids.isEmpty()) Text(
            stringResource(Res.string.picto_sentence_empty), style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSecondaryContainer, modifier = Modifier.padding(4.dp),
        ) else CompositionLocalProvider(LocalLayoutDirection provides if (theirs.rtl) LayoutDirection.Rtl else dir) { Row(
            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).semantics { liveRegion = LiveRegionMode.Polite; stateDescription = b.sentence(ids, theirs.code) },
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            ids.forEach { id ->
                Column(Modifier.width(64.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    PictoImage(id, null, Modifier.size(56.dp), padding = 4.dp)
                    PhraseText(b.byId(id)?.textIn(theirs.code) ?: id, theirs, MaterialTheme.typography.labelMedium.copy(color = MaterialTheme.colorScheme.onSecondaryContainer), textAlign = TextAlign.Center)
                }
            }
        } }
        Row(verticalAlignment = Alignment.CenterVertically) {
            OutlinedButton(onClick = onShow, enabled = ids.isNotEmpty(), modifier = Modifier.weight(1f).heightIn(min = 48.dp)) {
                Icon(painterResource(Res.drawable.ic_maximize), null, Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text(stringResource(Res.string.picto_show))
            }
            IconButton(onClick = { Pictograms.removeLast() }, enabled = ids.isNotEmpty(), modifier = Modifier.size(48.dp)) {
                Icon(painterResource(Res.drawable.ic_delete_left), stringResource(Res.string.picto_delete_last))
            }
            IconButton(onClick = { Pictograms.clear() }, enabled = ids.isNotEmpty(), modifier = Modifier.size(48.dp)) {
                Icon(painterResource(Res.drawable.ic_trash), stringResource(Res.string.picto_clear))
            }
        }
    }
}

/** Columns that make the pictograms of a sentence as big as possible in [w] x [h] (each with a word below). */
internal fun pictoColumns(n: Int, w: Float, h: Float, label: Float): Int {
    if (n <= 1) return 1
    var best = 1
    var bestSize = 0f
    for (cols in 1..n) {
        val rows = (n + cols - 1) / cols
        val size = minOf(w / cols, (h - rows * label) / rows)
        if (size > bestSize + 0.5f) { best = cols; bestSize = size }
    }
    return best
}

/** Full screen: one pictogram (or the sentence) big, the word(s) in THEIR language, mine below, voice, rotate. */
@Composable
private fun PictoCardDialog(
    ids: List<String>, b: PictogramBoard, pb: PhraseBook, mine: PhraseLanguage, theirs: PhraseLanguage,
    onAdd: (String) -> Unit, onClose: () -> Unit,
) {
    var rotated by remember { mutableStateOf(false) }
    var speaking by remember { mutableStateOf(false) }
    val voice by produceState<VoiceStatus?>(null, theirs.code) { value = if (Speech.supported) Speech.voiceStatus(theirs.code) else null }
    DisposableEffect(ids) { onDispose { Speech.stop() } }
    val text = b.sentence(ids, theirs.code)
    val mineText = b.sentence(ids, mine.code)
    Dialog(onDismissRequest = onClose, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        KeepScreenOn()
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            Column(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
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
                        .border(2.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(20.dp)).padding(14.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    if (ids.size == 1) {
                        PictoImage(ids[0], text, Modifier.weight(1f).aspectRatio(1f, matchHeightConstraintsFirst = true), padding = 12.dp)
                        PhraseText(
                            text, theirs, MaterialTheme.typography.displayLarge.copy(fontWeight = FontWeight.Bold),
                            Modifier.fillMaxWidth().heightIn(max = 140.dp).semantics { liveRegion = LiveRegionMode.Polite },
                            textAlign = TextAlign.Center,
                            autoSize = TextAutoSize.StepBased(minFontSize = 22.sp, maxFontSize = 72.sp, stepSize = 2.sp),
                        )
                    } else {
                        SentencePictos(ids, b, theirs, Modifier.weight(1f).fillMaxWidth())
                        PhraseText(
                            text, theirs, MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.Bold),
                            Modifier.fillMaxWidth().semantics { liveRegion = LiveRegionMode.Polite }, textAlign = TextAlign.Center,
                        )
                    }
                }
                if (mine.code != theirs.code) PhraseText(
                    mineText, mine, MaterialTheme.typography.titleMedium.copy(color = MaterialTheme.colorScheme.onSurfaceVariant),
                    Modifier.fillMaxWidth(), textAlign = TextAlign.Center,
                )
                if (b.needsReview(theirs.code)) Text(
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
                                Speech.speak(listOf(text), 0, theirs.code, 0.85f, object : SpeechListener {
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
                    VoiceStatus.MISSING, VoiceStatus.NO_ENGINE -> Text(
                        stringResource(if (voice == VoiceStatus.NO_ENGINE) Res.string.phr_no_engine else Res.string.phr_no_voice, theirs.name),
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    null -> Unit
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (ids.size == 1) OutlinedButton(
                        onClick = { onAdd(ids[0]); onClose() },
                        enabled = Pictograms.sentence.size < Pictograms.MAX_SENTENCE,
                        modifier = Modifier.weight(1f).heightIn(min = 52.dp),
                    ) {
                        Icon(painterResource(Res.drawable.ic_plus), null, modifier = Modifier.size(20.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(stringResource(Res.string.picto_add), maxLines = 2)
                    }
                    OutlinedButton(onClick = { rotated = !rotated }, modifier = Modifier.weight(1f).heightIn(min = 52.dp)) {
                        Icon(painterResource(Res.drawable.ic_refresh), null, modifier = Modifier.size(20.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(stringResource(Res.string.phr_rotate), maxLines = 2)
                    }
                }
            }
        }
    }
}

@Composable
private fun SentencePictos(ids: List<String>, b: PictogramBoard, theirs: PhraseLanguage, modifier: Modifier) {
    BoxWithConstraints(modifier, contentAlignment = Alignment.Center) {
        val label = 30.dp
        val cols = pictoColumns(ids.size, maxWidth.value, maxHeight.value, label.value)
        val rows = (ids.size + cols - 1) / cols
        val size = min(maxWidth / cols, (maxHeight - label * rows) / rows) - 8.dp
        // Pictures follow the reading direction of THEIR language (right to left for Arabic).
        CompositionLocalProvider(LocalLayoutDirection provides if (theirs.rtl) LayoutDirection.Rtl else LayoutDirection.Ltr) {
        Column(verticalArrangement = Arrangement.spacedBy(4.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            ids.chunked(cols).forEach { row ->
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    row.forEach { id ->
                        Column(Modifier.width(size.coerceAtLeast(40.dp)), horizontalAlignment = Alignment.CenterHorizontally) {
                            PictoImage(id, null, Modifier.size(size.coerceAtLeast(40.dp)))
                            PhraseText(b.byId(id)?.textIn(theirs.code) ?: id, theirs, MaterialTheme.typography.titleSmall, textAlign = TextAlign.Center)
                        }
                    }
                }
            }
        }
        }
    }
}
