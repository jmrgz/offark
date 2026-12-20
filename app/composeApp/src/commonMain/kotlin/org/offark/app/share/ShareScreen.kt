package org.offark.app.share

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.DrawableResource
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.stringResource
import org.offark.app.data.AppSettings
import org.offark.app.data.formatBytes
import org.offark.app.generated.resources.*
import org.offark.app.messages.ui.QrBox
import org.offark.app.tools.KeepScreenOn
import org.offark.app.tools.ui.NoteCard
import org.offark.app.tools.ui.OnlyAndroidCard
import org.offark.app.ui.Centered

/** "Compartir OffArk" (F36), opened from Mi kit and from Settings → About. */
@Composable
fun ShareAppScreen() {
    val scope = rememberCoroutineScope()
    val lang = AppSettings.effectiveLanguage
    val info by produceState<ApkInfo?>(null) { value = AppShare.apkInfo() }
    var note by remember { mutableStateOf<String?>(null) }
    var showInstructionsQr by remember { mutableStateOf(false) }
    val savedMsg = stringResource(Res.string.share_saved)
    val failedMsg = stringResource(Res.string.share_failed)
    val saver = AppShare.rememberApkSaver { ok -> note = when (ok) { true -> savedMsg; false -> failedMsg; null -> null } }
    val chooser = stringResource(Res.string.share_chooser)
    // Back on this screen while files are still arriving (in the background): straight to Recibir.
    var receive by remember { mutableStateOf(ReceiveModel.status.running) }

    Centered {
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(painterResource(Res.drawable.ic_share), null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(32.dp))
                Spacer(Modifier.width(10.dp))
                Text(stringResource(Res.string.share_title), style = MaterialTheme.typography.headlineSmall)
            }
            if (AppShare.supported && LocalReceive.supported) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    TabButton(stringResource(Res.string.share_tab_send), Res.drawable.ic_send, !receive, Modifier.weight(1f)) { receive = false }
                    TabButton(stringResource(Res.string.share_tab_receive), Res.drawable.ic_download, receive, Modifier.weight(1f)) { receive = true }
                }
            }
            if (receive) {
                ReceivePanel()
                return@Column
            }
            Text(stringResource(Res.string.share_intro), style = MaterialTheme.typography.bodyLarge)

            if (!AppShare.supported) {
                OnlyAndroidCard(stringResource(Res.string.share_web_note))
            } else when (info?.status) {
                null -> {}
                ApkStatus.UNAVAILABLE -> NoteCard(stringResource(Res.string.share_no_apk), warning = true)
                ApkStatus.SPLIT -> NoteCard(stringResource(Res.string.share_split), warning = true, title = stringResource(Res.string.share_split_title))
                ApkStatus.READY -> {
                    val i = info!!
                    Text(
                        stringResource(Res.string.share_file, i.fileName, formatMb(i.sizeBytes)),
                        style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    // 1. The file through the share sheet
                    Way(Res.drawable.ic_send, stringResource(Res.string.share_send_title), stringResource(Res.string.share_send_text)) {
                        Button(
                            onClick = { scope.launch { if (!AppShare.shareApk(chooser)) note = failedMsg } },
                            modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp),
                        ) {
                            Icon(painterResource(Res.drawable.ic_share), null, modifier = Modifier.size(20.dp))
                            Spacer(Modifier.width(8.dp))
                            Text(stringResource(Res.string.share_send))
                        }
                    }
                    // 2. Into Mi kit (USB drive / microSD)
                    if (saver != null) Way(Res.drawable.ic_drive, stringResource(Res.string.share_kit_title), stringResource(Res.string.share_kit_text)) {
                        OutlinedButton(onClick = { saver(i.fileName) }, modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp)) {
                            Icon(painterResource(Res.drawable.ic_save), null, modifier = Modifier.size(20.dp))
                            Spacer(Modifier.width(8.dp))
                            Text(stringResource(Res.string.share_kit))
                        }
                    }
                    note?.let { Text(it, color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.bodyMedium) }
                }
            }
            // 3. Local Wi-Fi page: the app (if it can be shared) and the content the user ticks
            if (AppShare.supported && LocalShare.supported && info != null) WifiWay()

            // Instructions for the person receiving it
            Text(stringResource(Res.string.share_receiver_title), style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
            Step(1, Res.drawable.ic_download, stringResource(Res.string.share_step1))
            Step(2, Res.drawable.ic_folder, stringResource(Res.string.share_step2))
            Step(3, Res.drawable.ic_shield_check, stringResource(Res.string.share_step3))
            Step(4, Res.drawable.ic_check_circle, stringResource(Res.string.share_step4))
            Text(stringResource(Res.string.share_receiver_note), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            TextButton(onClick = { showInstructionsQr = !showInstructionsQr }, modifier = Modifier.heightIn(min = 48.dp)) {
                Icon(painterResource(Res.drawable.ic_qr), null, modifier = Modifier.size(20.dp))
                Spacer(Modifier.width(8.dp))
                Text(stringResource(if (showInstructionsQr) Res.string.share_qr_hide else Res.string.share_qr_show))
            }
            if (showInstructionsQr) {
                val text = receiverInstructions(lang, info?.fileName?.takeIf { it.isNotEmpty() } ?: apkFileName("x"))
                QrBox(text, Modifier.widthIn(max = 320.dp))
                Text(stringResource(Res.string.share_qr_text), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

@Composable
private fun WifiWay() {
    val st = LocalShareModel.status
    val askPermission = LocalShare.rememberHotspotPermission { granted -> if (granted) LocalShare.startHotspot() }
    DisposableEffect(Unit) {
        LocalShare.loadContent()
        onDispose { LocalShare.stop() }
    }
    Way(Res.drawable.ic_wifi, stringResource(Res.string.share_wifi_title), stringResource(Res.string.share_wifi_text2)) {
        ContentChooser(st)
        if (!st.serving && !st.hotspotStarting) {
            Button(onClick = askPermission, modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp)) {
                Icon(painterResource(Res.drawable.ic_wifi), null, modifier = Modifier.size(20.dp))
                Spacer(Modifier.width(8.dp))
                Text(stringResource(Res.string.share_wifi_hotspot))
            }
            Text(stringResource(Res.string.share_wifi_hotspot_note), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            OutlinedButton(onClick = { LocalShare.startServer() }, modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp)) {
                Text(stringResource(Res.string.share_wifi_same))
            }
            Text(stringResource(Res.string.share_wifi_same_note), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (st.hotspotStarting) Text(stringResource(Res.string.share_wifi_starting), style = MaterialTheme.typography.bodyMedium)
        st.problem?.let { NoteCard(stringResource(problemText(it)), warning = true) }
        if (st.serving || st.hotspot != null) {
            KeepScreenOn()
            st.hotspot?.let { h ->
                Text(stringResource(Res.string.share_wifi_join), style = MaterialTheme.typography.titleSmall)
                SelectionContainer {
                    Column {
                        Text(stringResource(Res.string.share_wifi_name, h.ssid), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                        h.passphrase?.let { Text(stringResource(Res.string.share_wifi_pass, it), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold) }
                    }
                }
                QrBox(wifiQr(h.ssid, h.passphrase), Modifier.widthIn(max = 260.dp))
            }
            val url = st.urls.firstOrNull()
            if (url != null) {
                Text(stringResource(Res.string.share_wifi_open), style = MaterialTheme.typography.titleSmall)
                SelectionContainer { Text(url, style = MaterialTheme.typography.headlineSmall, color = MaterialTheme.colorScheme.primary, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth()) }
                QrBox(url, Modifier.widthIn(max = 260.dp))
                st.urls.drop(1).forEach { Text(stringResource(Res.string.share_wifi_other, it), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                if (st.librariesOn) SelectionContainer {
                    Text(stringResource(Res.string.share_libraries_url, url + "l/"), style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Bold)
                }
                if (st.communityOn) {
                    SelectionContainer {
                        Text(stringResource(Res.string.share_community_url, url + "c/"), style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Bold)
                    }
                    // The sharing phone takes part too, in its own browser.
                    val uri = androidx.compose.ui.platform.LocalUriHandler.current
                    OutlinedButton(onClick = { runCatching { uri.openUri(url + "c/") } }, modifier = Modifier.heightIn(min = 48.dp)) {
                        Text(stringResource(Res.string.share_community_open))
                    }
                }
                Text(stringResource(Res.string.share_wifi_offark_tip), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(stringResource(Res.string.share_wifi_downloads, st.downloads), style = MaterialTheme.typography.bodyMedium)
                Text(stringResource(Res.string.share_wifi_keep_open), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = { LocalShare.refresh() }, modifier = Modifier.heightIn(min = 48.dp)) {
                    Icon(painterResource(Res.drawable.ic_refresh), null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(stringResource(Res.string.share_wifi_refresh))
                }
                OutlinedButton(onClick = { LocalShare.stop() }, modifier = Modifier.heightIn(min = 48.dp)) {
                    Icon(painterResource(Res.drawable.ic_stop), null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(stringResource(Res.string.share_wifi_stop))
                }
            }
        }
    }
}

/** Texts of the libraries' web pages (F62), in this phone's language: the reader's footers and the list. */
@Composable
private fun rememberZimWebLabels(): org.offark.app.zim.ZimWebLabels {
    val lang = AppSettings.effectiveLanguage
    val wikipedia = stringResource(Res.string.zim_wikipedia_footer, "%TITLE%")
    val library = stringResource(Res.string.zim_library_footer, "%BOOK%", "%DATE%")
    val source = stringResource(Res.string.zim_source_footer, "%WHO%")
    val license = stringResource(Res.string.zim_license_footer, "%LIC%")
    val notFound = stringResource(Res.string.zim_not_found_page)
    val pdfNoText = stringResource(Res.string.zim_pdf_no_text)
    val homeIntro = stringResource(Res.string.zim_home_intro, "%N%")
    val homeOther = stringResource(Res.string.zim_home_other_format)
    val pdfOpen = stringResource(Res.string.web_libs_pdf_open)
    val title = stringResource(Res.string.web_libs_title)
    val intro = stringResource(Res.string.web_libs_intro)
    val search = stringResource(Res.string.web_libs_search)
    val searchButton = stringResource(Res.string.web_libs_search_button)
    val none = stringResource(Res.string.web_libs_no_results)
    val back = stringResource(Res.string.web_libs_back)
    return remember(lang, wikipedia, library, title) {
        org.offark.app.zim.ZimWebLabels(lang, wikipedia, library, source, license, notFound, pdfNoText, homeIntro, homeOther, pdfOpen,
            title, intro, search, searchButton, none, back)
    }
}

private fun problemText(p: ShareProblem) = when (p) {
    ShareProblem.NO_APK -> Res.string.share_no_apk
    ShareProblem.SPLIT_APK -> Res.string.share_split
    ShareProblem.PORT -> Res.string.share_err_port
    ShareProblem.NO_NETWORK -> Res.string.share_err_no_network
    ShareProblem.HOTSPOT_UNSUPPORTED -> Res.string.share_err_hotspot_unsupported
    ShareProblem.HOTSPOT_INCOMPATIBLE -> Res.string.share_err_hotspot_incompatible
    ShareProblem.HOTSPOT_FAILED -> Res.string.share_err_hotspot_failed
    ShareProblem.PERMISSION -> Res.string.share_err_permission
}

@Composable
private fun TabButton(label: String, icon: DrawableResource, selected: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val content: @Composable RowScope.() -> Unit = {
        Icon(painterResource(icon), null, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(8.dp))
        Text(label)
    }
    if (selected) Button(onClick = onClick, modifier = modifier.heightIn(min = 48.dp), content = content)
    else OutlinedButton(onClick = onClick, modifier = modifier.heightIn(min = 48.dp), content = content)
}

/** "Qué compartir": the app (ticked) and, unticked, the map zones of this phone, the files of Mi kit and "Mis cosas". */
@Composable
private fun ContentChooser(st: LocalShareStatus) {
    val lang = AppSettings.effectiveLanguage
    Text(stringResource(Res.string.share_what_title), style = MaterialTheme.typography.titleSmall)
    Text(stringResource(Res.string.share_what_note), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    st.app?.let { a ->
        CheckItem(stringResource(Res.string.share_what_app), "${stringResource(Res.string.share_type_apk)} · ${formatBytes(a.size, lang)}", st.appOn) {
            LocalShare.choose(it, st.chosen)
        }
    }
    if (!st.contentLoaded) {
        Text(stringResource(Res.string.share_what_loading), style = MaterialTheme.typography.bodySmall)
        return
    }
    val maps = st.content.filter { it.kind == SharePolicy.KIND_MAP }
    val kit = st.content.filter { it.kind == SharePolicy.KIND_KIT }
    ChooserGroup(stringResource(Res.string.share_what_maps), maps, st, if (maps.isEmpty()) stringResource(Res.string.share_what_maps_none) else null)
    ChooserGroup(
        stringResource(Res.string.share_what_kit, st.kitName ?: "—"), kit, st,
        when { st.kitName == null -> stringResource(Res.string.share_what_kit_none); kit.isEmpty() -> stringResource(Res.string.share_what_kit_empty); else -> null },
    )
    MineSection(st)
    if (st.libraryCount > 0) {
        val labels = rememberZimWebLabels()
        CheckItem(stringResource(Res.string.share_libraries), stringResource(Res.string.share_libraries_sub, st.libraryCount), st.librariesOn) {
            LocalShare.shareLibraries(if (it) labels else null)
        }
    }
    // F80: the community board and boards, read and written from any browser on this Wi-Fi.
    CheckItem(stringResource(Res.string.share_community), stringResource(Res.string.share_community_sub), st.communityOn) {
        LocalShare.shareCommunity(it, lang)
    }
    if (st.communityOn) {
        Text(stringResource(Res.string.share_community_key, st.communityKey), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        Text(stringResource(Res.string.share_community_key_note, st.communityChannels, st.communityBoards), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        TextButton(onClick = { LocalShare.newCommunityKey() }) { Text(stringResource(Res.string.share_community_new_key)) }
        CommunityCopies()
    }
    val offered = SharePolicy.offered(st.app, st.appOn, st.content, st.chosen, st.mine + st.files)
    if (offered.isEmpty() && !st.librariesOn && !st.communityOn) NoteCard(stringResource(Res.string.share_what_nothing), warning = true)
    else Text(stringResource(Res.string.share_what_total, formatBytes(offered.sumOf { it.size }, lang)), style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Bold)
}

@Composable
private fun ChooserGroup(title: String, items: List<ShareItem>, st: LocalShareStatus, empty: String?) {
    val lang = AppSettings.effectiveLanguage
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
        Text(title, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary, modifier = Modifier.weight(1f))
        if (items.size > 1) {
            val all = items.all { it.id in st.chosen }
            TextButton(onClick = {
                val ids = items.map { it.id }.toSet()
                LocalShare.choose(st.appOn, if (all) st.chosen - ids else st.chosen + ids)
            }, modifier = Modifier.heightIn(min = 48.dp)) { Text(stringResource(if (all) Res.string.share_what_none else Res.string.share_what_all)) }
        }
    }
    if (empty != null) Text(empty, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    for (it in items) {
        CheckItem(
            it.title.ifBlank { it.file }, "${typeLabel(it.type)} · ${formatBytes(it.size, lang)}", it.id in st.chosen,
            extra = {
                if (it.id in st.restricted) {
                    Text(stringResource(Res.string.share_license_restricted), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            },
        ) { on ->
            LocalShare.choose(st.appOn, if (on) st.chosen + it.id else st.chosen - it.id)
        }
    }
}

@Composable
internal fun CheckItem(
    title: String, sub: String, checked: Boolean, enabled: Boolean = true,
    extra: @Composable () -> Unit = {}, onChange: (Boolean) -> Unit,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp).clip(MaterialTheme.shapes.small)
            .toggleable(value = checked, enabled = enabled, role = Role.Checkbox, onValueChange = onChange),
    ) {
        Checkbox(checked = checked, onCheckedChange = null, enabled = enabled)
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            Text(sub, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            extra()
        }
    }
}

@Composable
internal fun typeLabel(type: String): String = stringResource(
    when (type) {
        "pmtiles" -> Res.string.share_type_pmtiles
        "zim" -> Res.string.share_type_zim
        "apk" -> Res.string.share_type_apk
        "obf" -> Res.string.share_type_obf
        SharePolicy.TYPE_GPX -> Res.string.share_type_gpx
        SharePolicy.TYPE_FILE -> Res.string.share_type_file
        else -> Res.string.share_type_gguf
    }
)

@Composable
private fun Way(icon: DrawableResource, title: String, text: String, content: @Composable () -> Unit) {
    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer), modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(painterResource(icon), null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(28.dp))
                Spacer(Modifier.width(10.dp))
                Text(title, style = MaterialTheme.typography.titleMedium)
            }
            Text(text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            content()
        }
    }
}

@Composable
private fun Step(n: Int, icon: DrawableResource, text: String) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
        Text(
            "$n", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onPrimaryContainer,
            modifier = Modifier.clip(CircleShape).background(MaterialTheme.colorScheme.primaryContainer).padding(horizontal = 11.dp, vertical = 3.dp),
        )
        Spacer(Modifier.width(10.dp))
        Icon(painterResource(icon), null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(28.dp))
        Spacer(Modifier.width(10.dp))
        Text(text, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
    }
}

private fun formatMb(bytes: Long): String = "${((bytes + 50_000) / 100_000) / 10.0} MB"


/** Row on the Mi kit tab that opens "Compartir OffArk". */
@Composable
fun ShareAppEntry(onClick: () -> Unit) {
    Card(
        onClick = onClick,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
        modifier = Modifier.fillMaxWidth().heightIn(min = 64.dp),
    ) {
        Row(Modifier.padding(horizontal = 16.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(painterResource(Res.drawable.ic_share), null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(28.dp))
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text(stringResource(Res.string.share_entry), style = MaterialTheme.typography.titleMedium)
                Text(stringResource(Res.string.share_entry_sub), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Icon(painterResource(Res.drawable.ic_chevron), null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(20.dp))
        }
    }
}

/** F80: save the community to a file, or restore one (replaces what there is, after asking). */
@Composable
private fun CommunityCopies() {
    var message by remember { mutableStateOf<String?>(null) }
    var confirm by remember { mutableStateOf(false) }
    val saved = stringResource(Res.string.share_community_saved)
    val restored = stringResource(Res.string.share_community_restored)
    val failed = stringResource(Res.string.share_community_copy_failed)
    val export = LocalShare.rememberCommunityExport { ok -> message = if (ok) saved else failed }
    val import = LocalShare.rememberCommunityImport { ok -> message = if (ok) restored else failed }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedButton(onClick = { message = null; export() }, modifier = Modifier.heightIn(min = 48.dp)) { Text(stringResource(Res.string.share_community_save)) }
        OutlinedButton(onClick = { message = null; confirm = true }, modifier = Modifier.heightIn(min = 48.dp)) { Text(stringResource(Res.string.share_community_restore)) }
    }
    Text(stringResource(Res.string.share_community_copy_note), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    message?.let { Text(it, style = MaterialTheme.typography.bodyMedium) }
    if (confirm) androidx.compose.material3.AlertDialog(
        onDismissRequest = { confirm = false },
        title = { Text(stringResource(Res.string.share_community_restore)) },
        text = { Text(stringResource(Res.string.share_community_restore_text)) },
        confirmButton = { TextButton(onClick = { confirm = false; import() }) { Text(stringResource(Res.string.share_community_restore)) } },
        dismissButton = { TextButton(onClick = { confirm = false }) { Text(stringResource(Res.string.share_community_cancel)) } },
    )
}
