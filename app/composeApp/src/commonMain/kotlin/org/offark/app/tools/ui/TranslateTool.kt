package org.offark.app.tools.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlinx.coroutines.launch
import org.offark.app.ui.getString
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.stringResource
import org.offark.app.data.AppSettings
import org.offark.app.data.DriveItem
import org.offark.app.data.DriveState
import org.offark.app.data.PhraseLanguage
import org.offark.app.data.Phrases
import org.offark.app.data.formatBytes
import org.offark.app.generated.resources.*
import org.offark.app.platform.CopyOutcome
import org.offark.app.platform.KeyValueStore
import org.offark.app.platform.Speech
import org.offark.app.platform.SpeechListener
import org.offark.app.platform.UsbDrive
import org.offark.app.platform.VoiceStatus
import org.offark.app.tools.Device
import org.offark.app.tools.KeepScreenOn
import org.offark.app.translate.MtDirection
import org.offark.app.translate.MtKit
import org.offark.app.translate.MtKitPair
import org.offark.app.translate.MtModels
import org.offark.app.translate.TranslateOutcome
import org.offark.app.translate.Translator

/*
 * Herramientas → Traducir (F22, docs/DISENO_TRADUCCION.md): text in, translation out, fully offline.
 * Only installed pairs can be chosen; pairs in Mi kit can be installed from here (copied to the phone).
 * Deep link: tool:traducir[?text=…&from=es&to=en].
 */

private const val KEY_PAIR = "translate.pair"

@Composable
fun TranslateTool(params: Map<String, String> = emptyMap(), onOpenPhrases: () -> Unit = {}, onLink: (String) -> Unit = {}) {
    val appLang = AppSettings.effectiveLanguage
    val book by produceState(Phrases.book, Unit) { value = Phrases.load() }
    fun langOf(code: String): PhraseLanguage = book?.language(code) ?: PhraseLanguage(code, code.uppercase(), if (code == "ar") "rtl" else "ltr")

    if (!Device.isAndroid || !Translator.supported) {
        ToolColumn {
            if (!Device.isAndroid) OnlyAndroidCard(stringResource(Res.string.tr_web_note))
            else NoteCard(stringResource(Res.string.tr_unsupported), warning = true)
            PhrasesLink(onOpenPhrases)
        }
        return
    }

    val scope = rememberCoroutineScope()
    var version by remember { mutableIntStateOf(0) }
    LaunchedEffect(Unit) { DriveState.ensureLoaded() }
    val installed by produceState<List<MtDirection>?>(null, version, DriveState.localVersion) { value = Translator.installed() }
    DisposableEffect(Unit) { onDispose { Translator.release(); Speech.stop() } }

    var pair by remember { mutableStateOf<Pair<String, String>?>(null) }
    var text by remember { mutableStateOf(params["text"] ?: params["texto"] ?: "") }
    var busy by remember { mutableStateOf(false) }
    var outcome by remember { mutableStateOf<TranslateOutcome?>(null) }
    var picker by remember { mutableStateOf<Boolean?>(null) } // true = from, false = to
    var showBig by remember { mutableStateOf(false) }
    var removeAsk by remember { mutableStateOf<Pair<String, String>?>(null) }

    // Languages in the packs (card or USB drive) count as available: the first translation copies what it
    // needs to the phone by itself (tester feedback, 16 dec 2026: "pone que está instalado y me vuelve a pedir instalar").
    val packItems = if (DriveState.live) DriveState.manifest?.items.orEmpty().filter { it.type == "mt" } else emptyList()
    val packDirs = remember(packItems) { MtModels.directions(packItems.map { it.path }) }
    val dirs = installed?.let { i -> MtModels.withPacks(i, packDirs) }
    var copying by remember { mutableStateOf<Float?>(null) }
    var copyError by remember { mutableStateOf<String?>(null) }
    // Choose the pair once the installed models are known (deep link, then the last one used, then the app's language).
    LaunchedEffect(dirs) {
        if (dirs == null) return@LaunchedEffect
        val asked = params["from"]?.let { f -> params["to"]?.let { t -> f.lowercase() to t.lowercase() } }
        val last = KeyValueStore.get(KEY_PAIR)?.split('>')?.takeIf { it.size == 2 }?.let { it[0] to it[1] }
        pair = MtModels.defaultPair(dirs, asked?.takeIf { MtModels.route(dirs, it.first, it.second) != null } ?: pair ?: last, appLang)
    }
    fun choose(p: Pair<String, String>) { pair = p; outcome = null; KeyValueStore.put(KEY_PAIR, "${p.first}>${p.second}") }

    ToolColumn {
        NoteCard(stringResource(Res.string.tr_warning), icon = Res.drawable.ic_alert) { PhrasesLink(onOpenPhrases) }
        if (dirs == null) {
            Box(Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
            return@ToolColumn
        }
        val p = pair
        if (dirs.isEmpty() || p == null) {
            NoteCard(stringResource(Res.string.tr_none_text), title = stringResource(Res.string.tr_none_title), icon = Res.drawable.tool_translate) {
                TextButton(onClick = { onLink("tool:kit?v=preparar") }, modifier = Modifier.heightIn(min = 48.dp)) {
                    Text(stringResource(Res.string.tr_open_kit))
                }
            }
        } else {
            val from = langOf(p.first)
            val to = langOf(p.second)
            LanguagesRow(from, to, onFrom = { picker = true }, onTo = { picker = false },
                onSwap = if (MtModels.route(dirs, p.second, p.first) != null) ({
                    val r = (outcome as? TranslateOutcome.Done)?.text
                    choose(p.second to p.first)
                    if (!r.isNullOrBlank()) text = r
                }) else null)
            OutlinedTextField(
                value = text,
                onValueChange = { text = it; if (outcome != null) outcome = null },
                label = { Text(stringResource(Res.string.tr_input_label)) },
                placeholder = { Text(stringResource(Res.string.tr_input_hint)) },
                textStyle = MaterialTheme.typography.titleMedium,
                minLines = 3,
                modifier = Modifier.fillMaxWidth(),
            )
            if (text.length > MtModels.MAX_CHARS) Text(
                stringResource(Res.string.tr_too_long, MtModels.MAX_CHARS),
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                BigButton(
                    stringResource(if (busy) Res.string.tr_working else Res.string.tr_translate),
                    onClick = {
                        busy = true
                        copyError = null
                        scope.launch {
                            val here = installed.orEmpty().map { it.key }.toSet()
                            val need = MtModels.route(dirs, p.first, p.second).orEmpty().filter { it.key !in here }
                                .flatMap { d -> packItems.filter { MtModels.split(it.path)?.first == d.key } }
                            if (need.isNotEmpty()) {
                                copying = 0f
                                copyError = install(need) { copying = it }
                                copying = null
                                version++
                            }
                            if (copyError == null) outcome = Translator.translate(p.first, p.second, text)
                            busy = false
                        }
                    },
                    icon = Res.drawable.tool_translate,
                    enabled = !busy && text.isNotBlank(),
                    modifier = Modifier.weight(1f),
                )
                if (text.isNotEmpty()) OutlinedButton(onClick = { text = ""; outcome = null }, modifier = Modifier.heightIn(min = 64.dp)) {
                    Text(stringResource(Res.string.tr_clear))
                }
            }
            val c = copying
            if (c != null) {
                LinearProgressIndicator(progress = { c }, modifier = Modifier.fillMaxWidth())
                Text(stringResource(Res.string.tr_first_copy, "${(c * 100).toInt()} %"), style = MaterialTheme.typography.bodySmall)
            } else if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
            copyError?.let { NoteCard(it, warning = true) }
            when (val o = outcome) {
                is TranslateOutcome.Done -> ResultCard(o, to, onShow = { showBig = true })
                TranslateOutcome.NotInstalled -> NoteCard(stringResource(Res.string.tr_not_installed, from.name, to.name), warning = true) {
                    TextButton(onClick = { onLink("tool:kit?v=preparar") }, modifier = Modifier.heightIn(min = 48.dp)) { Text(stringResource(Res.string.tr_open_kit)) }
                }
                TranslateOutcome.Unsupported -> NoteCard(stringResource(Res.string.tr_unsupported), warning = true)
                is TranslateOutcome.Failed -> org.offark.app.ui.ErrorNote(o.reason, lead = stringResource(Res.string.tr_failed), after = stringResource(Res.string.err_try_again))
                null -> Unit
            }
        }

        KitPacks(installed.orEmpty(), ::langOf, onInstalled = { version++ })
        InstalledPairs(installed.orEmpty(), ::langOf, onRemove = { removeAsk = it })
    }

    val p = pair
    val d = dirs
    picker?.let { forFrom ->
        if (p == null || d == null) { picker = null; return@let }
        val options = if (forFrom) MtModels.languages(d).filter { MtModels.targets(d, it).isNotEmpty() } else MtModels.targets(d, p.first)
        LangPickerDialog(
            options.map(::langOf), selected = if (forFrom) p.first else p.second,
            title = stringResource(if (forFrom) Res.string.tr_from else Res.string.tr_to),
            onPick = { code ->
                picker = null
                if (forFrom) {
                    val targets = MtModels.targets(d, code)
                    choose(code to (if (p.second in targets) p.second else if (MtModels.PIVOT in targets) MtModels.PIVOT else targets.first()))
                } else choose(p.first to code)
            },
            onDismiss = { picker = null },
        )
    }
    val o = outcome
    if (showBig && o is TranslateOutcome.Done && p != null) BigTextDialog(o.text, langOf(p.second)) { showBig = false }
    removeAsk?.let { (a, b) ->
        val name = stringResource(Res.string.tr_pair, langOf(a).name, langOf(b).name)
        AlertDialog(
            onDismissRequest = { removeAsk = null },
            text = { Text(stringResource(Res.string.tr_remove_confirm, name)) },
            confirmButton = {
                TextButton(onClick = {
                    removeAsk = null
                    scope.launch { Translator.remove(a, b); outcome = null; version++ }
                }) { Text(stringResource(Res.string.tr_remove)) }
            },
            dismissButton = { TextButton(onClick = { removeAsk = null }) { Text(stringResource(Res.string.tr_cancel)) } },
        )
    }
}

@Composable
private fun PhrasesLink(onClick: () -> Unit) {
    TextButton(onClick = onClick, modifier = Modifier.heightIn(min = 48.dp)) {
        Icon(painterResource(Res.drawable.tool_phrases), null, Modifier.size(18.dp))
        Spacer(Modifier.width(8.dp))
        Text(stringResource(Res.string.tr_to_phrases))
    }
}

@Composable
private fun LanguagesRow(from: PhraseLanguage, to: PhraseLanguage, onFrom: () -> Unit, onTo: () -> Unit, onSwap: (() -> Unit)?) {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(MaterialTheme.colorScheme.surfaceContainer)
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(14.dp)).padding(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        LangBox(stringResource(Res.string.tr_from), from, Modifier.weight(1f), onFrom)
        IconButton(onClick = { onSwap?.invoke() }, enabled = onSwap != null, modifier = Modifier.size(48.dp)) {
            Icon(painterResource(Res.drawable.tool_translate), contentDescription = stringResource(Res.string.tr_swap))
        }
        LangBox(stringResource(Res.string.tr_to), to, Modifier.weight(1f), onTo)
    }
}

@Composable
private fun LangBox(label: String, lang: PhraseLanguage, modifier: Modifier, onClick: () -> Unit) {
    Column(
        modifier.heightIn(min = 64.dp).clip(RoundedCornerShape(10.dp)).clickable(onClick = onClick).padding(horizontal = 10.dp, vertical = 6.dp),
        verticalArrangement = Arrangement.Center,
    ) {
        Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        PhraseText(lang.name, lang, MaterialTheme.typography.titleMedium.copy(fontSize = 20.sp), textAlign = TextAlign.Left)
    }
}

@Composable
private fun ResultCard(o: TranslateOutcome.Done, to: PhraseLanguage, onShow: () -> Unit) {
    val clipboard = LocalClipboardManager.current
    var copied by remember(o) { mutableStateOf(false) }
    var speaking by remember(o) { mutableStateOf(false) }
    val voice by produceState<VoiceStatus?>(null, to.code) { value = if (Speech.supported) Speech.voiceStatus(to.code) else null }
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(MaterialTheme.colorScheme.secondaryContainer)
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(16.dp)).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        PhraseText(
            o.text, to,
            MaterialTheme.typography.headlineSmall.copy(color = MaterialTheme.colorScheme.onSecondaryContainer, lineHeight = 34.sp),
            Modifier.fillMaxWidth().semantics { liveRegion = LiveRegionMode.Polite },
        )
        if (o.viaEnglish) Text(stringResource(Res.string.tr_via_english), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSecondaryContainer)
        Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = { clipboard.setText(AnnotatedString(o.text)); copied = true }, modifier = Modifier.heightIn(min = 48.dp)) {
                Icon(painterResource(Res.drawable.ic_copy), null, Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text(stringResource(if (copied) Res.string.tr_copied else Res.string.tr_copy))
            }
            if (voice == VoiceStatus.READY) TextButton(
                onClick = {
                    if (speaking) { Speech.stop(); speaking = false }
                    else {
                        speaking = true
                        Speech.speak(listOf(o.text), 0, to.code, 0.9f, object : SpeechListener {
                            override fun onChunk(index: Int) {}
                            override fun onDone() { speaking = false }
                            override fun onError() { speaking = false }
                            override fun onInterrupted() { speaking = false }
                        })
                    }
                },
                modifier = Modifier.heightIn(min = 48.dp),
            ) {
                Icon(painterResource(if (speaking) Res.drawable.ic_stop else Res.drawable.ic_volume), null, Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text(stringResource(if (speaking) Res.string.tr_stop else Res.string.tr_speak))
            }
            Spacer(Modifier.weight(1f))
            // Tenths of a second; nothing for a repeat answer (comes from memory, "0.0 s" looked broken).
            val tenths = (o.millis + 50) / 100
            if (tenths > 0) Text(stringResource(Res.string.tr_time, (tenths / 10).toString(), (tenths % 10).toString()), style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSecondaryContainer)
        }
        BigButton(stringResource(Res.string.tr_show), onClick = onShow, icon = Res.drawable.ic_maximize, modifier = Modifier.fillMaxWidth())
    }
}

/** Pairs in Mi kit that are not (completely) on the phone yet, with "Instalar en el móvil". */
@Composable
private fun KitPacks(dirs: List<MtDirection>, langOf: (String) -> PhraseLanguage, onInstalled: () -> Unit) {
    val manifest = DriveState.manifest
    if (!DriveState.live || manifest == null) return
    val items = manifest.items.filter { it.type == "mt" }
    val local = DriveState.localVersion
    val missing = remember(items, local, dirs) {
        MtKit.pairs(items.map { it.path to it.size }).mapNotNull { kp ->
            val its = items.filter { it.path in kp.paths }
            val todo = its.filterNot { UsbDrive.hasLocalCopy(it) }
            if (todo.isEmpty()) null else kp to todo
        }
    }
    if (missing.isEmpty()) return
    val scope = rememberCoroutineScope()
    var progress by remember { mutableStateOf<Pair<String, Float>?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    val lang = AppSettings.effectiveLanguage
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(stringResource(Res.string.tr_kit_title), style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
        Text(stringResource(Res.string.tr_kit_text), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        for ((kp, todo) in missing) {
            val name = stringResource(Res.string.tr_pair, langOf(kp.lang).name, langOf(kp.other).name)
            val bytes = todo.sumOf { it.size }
            val running = progress?.first == kp.lang + kp.other
            Column(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(MaterialTheme.colorScheme.surfaceContainer)
                    .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(12.dp)).padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text(name, style = MaterialTheme.typography.titleMedium)
                if (running) {
                    val f = progress!!.second
                    LinearProgressIndicator(progress = { f }, modifier = Modifier.fillMaxWidth())
                    Text(stringResource(Res.string.tr_installing, "${(f * 100).toInt()} %"), style = MaterialTheme.typography.bodySmall)
                } else OutlinedButton(
                    onClick = {
                        error = null
                        progress = (kp.lang + kp.other) to 0f
                        scope.launch {
                            error = install(todo) { f -> progress = (kp.lang + kp.other) to f }
                            progress = null
                            onInstalled()
                        }
                    },
                    enabled = progress == null,
                    modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp),
                ) { Text(stringResource(Res.string.tr_install, formatBytes(bytes, lang))) }
            }
        }
        error?.let { NoteCard(it, warning = true) }
    }
}

/** Copies the files to the phone one after the other (checked by SHA-256). Null when done, else the message to show. */
internal suspend fun install(items: List<DriveItem>, progress: (Float) -> Unit): String? {
    val total = items.sumOf { it.size }.coerceAtLeast(1)
    var done = 0L
    for (item in items) {
        val r = runCatching { UsbDrive.copyToPhone(item) { f -> progress(((done + f * item.size) / total).toFloat()) } }
            .getOrElse { CopyOutcome.Failed(it.message ?: "") }
        when (r) {
            CopyOutcome.Done -> done += item.size
            is CopyOutcome.NoSpace -> return getString(Res.string.tr_no_space, formatBytes(r.needed, AppSettings.effectiveLanguage))
            else -> return getString(Res.string.tr_copy_failed)
        }
    }
    progress(1f)
    return null
}

@Composable
private fun InstalledPairs(dirs: List<MtDirection>, langOf: (String) -> PhraseLanguage, onRemove: (Pair<String, String>) -> Unit) {
    if (dirs.isEmpty()) return
    val pairs = dirs.map { MtKit.pairKey(it.from, it.to) }.distinct()
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(stringResource(Res.string.tr_installed_title), style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
        for ((a, b) in pairs) {
            Row(Modifier.fillMaxWidth().heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(Res.string.tr_pair, langOf(a).name, langOf(b).name), style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
                TextButton(onClick = { onRemove(a to b) }, modifier = Modifier.heightIn(min = 48.dp)) {
                    Icon(painterResource(Res.drawable.ic_trash), null, Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(stringResource(Res.string.tr_remove))
                }
            }
        }
    }
}

@Composable
private fun LangPickerDialog(options: List<PhraseLanguage>, selected: String, title: String, onPick: (String) -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            LazyColumn(Modifier.heightIn(max = 460.dp)) {
                items(options, key = { it.code }) { l ->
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
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(Res.string.tr_cancel)) } },
    )
}

/** "Enseñar a la otra persona": the translation full screen, as big as it fits, can be turned upside down. */
@Composable
private fun BigTextDialog(text: String, lang: PhraseLanguage, onClose: () -> Unit) {
    var rotated by remember { mutableStateOf(false) }
    Dialog(onDismissRequest = onClose, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        KeepScreenOn()
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            Column(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    PhraseText(lang.name, lang, MaterialTheme.typography.titleMedium.copy(color = MaterialTheme.colorScheme.primary), Modifier.weight(1f), textAlign = TextAlign.Left)
                    TextButton(onClick = onClose, modifier = Modifier.heightIn(min = 48.dp)) {
                        Icon(painterResource(Res.drawable.ic_close), null, modifier = Modifier.size(20.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(stringResource(Res.string.tr_close))
                    }
                }
                Box(
                    Modifier.weight(1f).fillMaxWidth().graphicsLayer { rotationZ = if (rotated) 180f else 0f }
                        .clip(RoundedCornerShape(20.dp)).background(MaterialTheme.colorScheme.surfaceContainer)
                        .border(2.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(20.dp)).padding(20.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    PhraseText(
                        text, lang,
                        MaterialTheme.typography.displayLarge.copy(fontWeight = FontWeight.Bold),
                        Modifier.fillMaxWidth(),
                        textAlign = TextAlign.Center,
                        autoSize = TextAutoSize.StepBased(minFontSize = 20.sp, maxFontSize = 80.sp, stepSize = 2.sp),
                    )
                }
                OutlinedButton(onClick = { rotated = !rotated }, modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp)) {
                    Icon(painterResource(Res.drawable.ic_refresh), null, modifier = Modifier.size(20.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(stringResource(Res.string.tr_rotate))
                }
            }
        }
    }
}
