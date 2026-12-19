package org.offark.app.ui

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.produceState
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.DrawableResource
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.stringResource
import org.offark.app.data.AppSettings
import org.offark.app.data.DriveItem
import org.offark.app.data.DriveManifest
import org.offark.app.data.DriveSection
import org.offark.app.data.DriveState
import org.offark.app.data.DriveStatus
import org.offark.app.data.Guide
import org.offark.app.data.VerifyResult
import org.offark.app.data.formatBytes
import org.offark.app.generated.resources.*
import org.offark.app.platform.CopyOutcome
import org.offark.app.platform.ObserveDriveChanges
import org.offark.app.platform.OpenOutcome
import org.offark.app.platform.UsbDrive
import org.offark.app.platform.RemoveOutcome
import org.offark.app.platform.UsbHardware
import org.offark.app.platform.rememberDriveFolderPicker
import org.offark.app.tools.ui.BigButton
import org.offark.app.tools.ui.NoteCard
import org.offark.app.tools.ui.OnlyAndroidCard

/** Friendly names of the apps we hand files to. */
internal fun appName(pkg: String): String = when {
    pkg.startsWith("org.kiwix") -> "Kiwix"
    pkg.startsWith("net.osmand") -> "OsmAnd"
    pkg == "app.organicmaps" -> "Organic Maps"
    pkg.startsWith("org.briarproject") -> "Briar"
    else -> pkg
}

/** ZIM libraries are read inside OffArk (zim/ui/ZimUi.kt), never handed to another app. */
private fun opensInOffArk(item: DriveItem) = item.type == "zim" && org.offark.app.zim.ZimPlatform.supported

/** The other app an item is opened with, for its subtitle; null when OffArk opens it itself. */
private fun externalApp(item: DriveItem): String? =
    if (opensInOffArk(item) || item.type in OWN_TYPES) null else item.openWith.firstOrNull()?.let(::appName)

/** Used by OffArk itself, whatever app an older drive's manifest lists (e.g. PocketPal for AI models). */
private val OWN_TYPES = setOf("gguf", "zim", "pmtiles", "mt")

private fun sectionTitle(s: DriveSection): StringResource = when (s) {
    DriveSection.LIBRARIES -> Res.string.usb_section_libraries
    DriveSection.TRANSLATE -> Res.string.packs_translate
    DriveSection.MAPS -> Res.string.usb_section_maps
    DriveSection.AI -> Res.string.usb_section_ai
    DriveSection.APPS -> Res.string.usb_section_apps
    DriveSection.DOCS -> Res.string.usb_section_docs
    DriveSection.OTHER -> Res.string.usb_section_other
}

private fun itemIcon(item: DriveItem): DrawableResource = when (item.type) {
    "zim" -> Res.drawable.ic_book
    "obf", "pmtiles" -> Res.drawable.ic_map
    "gpx", "kml" -> Res.drawable.ic_route
    "gguf" -> Res.drawable.ic_bot
    "apk" -> Res.drawable.ic_package
    "mt" -> Res.drawable.tool_translate
    else -> Res.drawable.ic_file
}

/** The map zone copied from this pack item, if it is in the app's map (maps are copied, never read from the packs). */
private fun mapZoneOf(item: DriveItem): org.offark.app.maps.MapZone? =
    if (item.type != "pmtiles") null
    else org.offark.app.maps.MapZone.idFor(item.fileName).let { id ->
        (org.offark.app.maps.MapZones.zones + org.offark.app.maps.MapZones.relief).firstOrNull { it.id == id }
    }

/** On the phone: a copy of all its files, or (maps) its zone in the app's map. Works without the packs. */
private fun onPhone(group: List<DriveItem>): Boolean =
    group.all { UsbDrive.hasLocalCopy(it) } || mapZoneOf(group.first()) != null

/** What a section says under its title: read from the packs, or copied to the phone (owner, 19 dec 2026). */
private fun sectionNote(s: DriveSection): StringResource? = when (s) {
    DriveSection.LIBRARIES -> Res.string.pk_note_libraries
    DriveSection.TRANSLATE -> Res.string.pk_note_translate
    DriveSection.MAPS -> Res.string.pk_note_maps
    DriveSection.AI -> Res.string.pk_note_ai
    else -> null
}

/** Many packs of one kind show as one card that opens: every translator pair, every region of the plants guide. */
private enum class Bundle(val title: StringResource, val count: StringResource, val icon: DrawableResource) {
    TRANSLATE(Res.string.pk_bundle_translate, Res.string.pk_bundle_count_translate, Res.drawable.tool_translate),
    PLANTS(Res.string.pk_bundle_plants, Res.string.pk_bundle_count_plants, Res.drawable.ic_book),
}

/**
 * Inside a bundle its name is already said: "Plantas y setas peligrosas · Europa" -> "Europa",
 * "Traductor árabe ↔ inglés" -> "Árabe ↔ inglés", "Spanish ↔ English translator" -> "Spanish ↔ English".
 */
internal fun shortTitle(title: String): String {
    val t = if (" · " in title) title.substringAfterLast(" · ")
    else title.replace(Regex("(?i)\\b(traductor|translator|traducteur|tradutor)\\b"), "").replace(Regex("\\s+"), " ").trim()
    return t.replaceFirstChar { it.uppercase() }.ifBlank { title }
}

private fun bundleOf(item: DriveItem): Bundle? = when {
    item.type == "mt" -> Bundle.TRANSLATE
    item.type == "zim" && item.id.startsWith("plantas_") -> Bundle.PLANTS
    else -> null
}

/** The cards of a list of groups, with the bundles of two or more groups folded into one card. */
private fun androidx.compose.foundation.lazy.LazyListScope.packCards(groups: List<List<DriveItem>>, keyPrefix: String, open: (DriveItem) -> Unit) {
    val byBundle = groups.groupBy { bundleOf(it.first()) }
    val shown = mutableSetOf<Bundle>()
    groups.forEach { g ->
        val b = bundleOf(g.first())
        val members = b?.let { byBundle[it] }.orEmpty()
        if (b != null && members.size >= 2) {
            if (shown.add(b)) item(key = keyPrefix + "b_" + b.name) { BundleCard(b, members, open) }
        } else item(key = keyPrefix + "i_" + g.first().id) { ItemCard(g.first(), open, g) }
    }
}

@Composable
private fun BundleCard(bundle: Bundle, groups: List<List<DriveItem>>, open: (DriveItem) -> Unit) {
    val lang = AppSettings.effectiveLanguage
    @Suppress("UNUSED_VARIABLE") val v = DriveState.localVersion
    @Suppress("UNUSED_VARIABLE") val z = org.offark.app.maps.MapZones.version
    var expanded by remember { mutableStateOf(false) }
    val local = if (DriveState.status == DriveStatus.DEMO) 0 else groups.count { onPhone(it) }
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
        modifier = Modifier.fillMaxWidth().animateContentSize(),
    ) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(Modifier.fillMaxWidth().clickable { expanded = !expanded }, verticalAlignment = Alignment.CenterVertically) {
                Icon(painterResource(bundle.icon), null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(28.dp))
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(stringResource(bundle.title), style = MaterialTheme.typography.titleMedium)
                    Text(
                        listOfNotNull(
                            stringResource(bundle.count, groups.size),
                            formatBytes(groups.sumOf { g -> g.sumOf { it.size } }, lang),
                            if (local > 0) stringResource(Res.string.pk_bundle_on_phone, local) else null,
                        ).joinToString(" · "),
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Text(if (expanded) "▲" else "▼", color = MaterialTheme.colorScheme.primary)
            }
            if (expanded) groups.forEach { g -> ItemCard(g.first(), open, g, inBundle = true) }
        }
    }
}

// ---------------------------------------------------------------------------
// Opening items: shared by the Mi kit tab and the guide footer
// ---------------------------------------------------------------------------
private sealed interface OpenDialog {
    data class NeedsCopy(val item: DriveItem, val pkg: String) : OpenDialog
    data class NoApp(val item: DriveItem, val apk: DriveItem?, val pkgs: List<String>) : OpenDialog
    data class InstallApk(val apk: DriveItem) : OpenDialog
    data class Launched(val item: DriveItem, val pkg: String) : OpenDialog
    data class Message(val text: String) : OpenDialog
}

/** Returns (item) -> Unit that opens an item following docs/DISENO_PENDRIVE.md §4–§5, and renders the dialogs it needs. */
@Composable
private fun rememberOpener(): (DriveItem, String) -> Unit {
    var dialog by remember { mutableStateOf<OpenDialog?>(null) }
    val scope = rememberCoroutineScope()
    val lang = AppSettings.effectiveLanguage

    fun doOpen(item: DriveItem) {
        val pkg = UsbDrive.installedApp(item.openWith)
        when (UsbDrive.open(item)) {
            OpenOutcome.OPENED -> dialog = null
            OpenOutcome.LAUNCHED -> dialog = OpenDialog.Launched(item, pkg ?: item.openWith.firstOrNull().orEmpty())
            OpenOutcome.NO_APP -> dialog = OpenDialog.NoApp(item, DriveState.manifest?.apkFor(item), item.openWith)
            OpenOutcome.NOT_FOUND -> scope.launch { dialog = OpenDialog.Message(getString(Res.string.usb_not_found)) }
        }
    }

    // [doc]: a page or document inside a library ("files/x.pdf"), "" for its home page.
    val open: (DriveItem, String) -> Unit = { item, doc ->
        if (item.type == "pmtiles") {
            // OffArk's own map zones: copy into the app's map (USB -> phone), then show the zone list.
            if (mapZoneOf(item) == null) org.offark.app.maps.MapZones.importFromDrive(item)
            org.offark.app.maps.ui.MapNav.zones()
        } else if (item.type == "mt") {
            // Translation models are not opened by another app: Traducir installs and uses them.
            org.offark.app.maps.ui.MapNav.open("tool:traducir")
        } else if (opensInOffArk(item)) {
            // Libraries open in OffArk's own reader, at their home page or at the document a guide names.
            scope.launch {
                val book = org.offark.app.zim.ZimLibrary.books().firstOrNull { it.location.item?.path == item.path }
                if (book != null) org.offark.app.zim.ui.ZimNav.open(book.id, doc)
                else dialog = OpenDialog.Message(getString(Res.string.usb_not_found))
            }
        } else if (item.type == "gguf") {
            // OffArk's own AI engine uses the model in "Preguntar" (it offers to copy it to the phone).
            org.offark.app.maps.ui.MapNav.open("tool:preguntar")
        } else if (item.type == "apk") {
            if (item.packageName.isNotBlank() && UsbDrive.isInstalled(item.packageName)) UsbDrive.launchApp(item.packageName)
            else dialog = OpenDialog.InstallApk(item)
        } else {
            val pkg = UsbDrive.installedApp(item.openWith)
            // OsmAnd imports maps into its own storage: say so before.
            if (item.needsCopy && pkg != null && item.type != "gguf") dialog = OpenDialog.NeedsCopy(item, pkg) else doOpen(item)
        }
    }

    when (val d = dialog) {
        null -> {}
        is OpenDialog.NeedsCopy -> DriveDialog(
            title = stringResource(Res.string.usb_needs_copy_title, appName(d.pkg)),
            text = stringResource(Res.string.usb_needs_copy_text, appName(d.pkg), formatBytes(d.item.size, lang)),
            confirm = stringResource(Res.string.usb_continue), onConfirm = { doOpen(d.item) },
            onDismiss = { dialog = null },
        )
        is OpenDialog.NoApp -> {
            val name = d.pkgs.firstOrNull()?.let(::appName)
            val text = buildString {
                append(if (name == null) stringResource(Res.string.usb_need_app_any) else "")
                if (d.apk != null) {
                    if (isNotEmpty()) append("\n\n")
                    append(stringResource(Res.string.usb_apk_on_drive, d.apk.fileName)).append("\n\n")
                    append(stringResource(Res.string.usb_install_steps, d.apk.path.substringBeforeLast('/', ""), d.apk.fileName))
                } else if (name != null) append(stringResource(Res.string.usb_no_apk))
            }
            InstallDialog(
                title = if (name != null) stringResource(Res.string.usb_need_app_title, name) else stringResource(Res.string.usb_need_app_any),
                text = text, apk = d.apk, onDismiss = { dialog = null }, onMessage = { dialog = OpenDialog.Message(it) },
            )
        }
        is OpenDialog.InstallApk -> InstallDialog(
            title = stringResource(Res.string.usb_install) + " " + d.apk.displayTitle,
            text = stringResource(Res.string.usb_install_steps, d.apk.path.substringBeforeLast('/', ""), d.apk.fileName),
            apk = d.apk, onDismiss = { dialog = null }, onMessage = { dialog = OpenDialog.Message(it) },
        )
        is OpenDialog.Launched -> DriveDialog(
            title = stringResource(Res.string.usb_launched_title, appName(d.pkg)),
            text = stringResource(Res.string.usb_launched_text, d.item.path),
            onDismiss = { dialog = null },
        )
        is OpenDialog.Message -> DriveDialog(title = null, text = d.text, onDismiss = { dialog = null })
    }
    return open
}

@Composable
private fun InstallDialog(title: String, text: String, apk: DriveItem?, onDismiss: () -> Unit, onMessage: (String) -> Unit) {
    val failed = stringResource(Res.string.usb_files_failed)
    DriveDialog(
        title = title, text = text, onDismiss = onDismiss,
        confirm = if (apk != null) stringResource(Res.string.usb_open_files) else null,
        onConfirm = {
            if (apk != null && !UsbDrive.openFilesApp(apk.path.substringBeforeLast('/', ""))) onMessage(failed)
        },
    )
}

@Composable
private fun DriveDialog(title: String?, text: String, onDismiss: () -> Unit, confirm: String? = null, onConfirm: () -> Unit = {}) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = title?.let { { Text(it) } },
        text = { Text(text, style = MaterialTheme.typography.bodyLarge) },
        confirmButton = {
            if (confirm != null) Button(onClick = { onDismiss(); onConfirm() }) { Text(confirm) }
            else TextButton(onClick = onDismiss) { Text(stringResource(Res.string.usb_close)) }
        },
        dismissButton = if (confirm != null) ({ TextButton(onClick = onDismiss) { Text(stringResource(Res.string.usb_close)) } }) else null,
    )
}

// ---------------------------------------------------------------------------
// Mi kit tab (was "Pendrive"): the OffArk folder on a USB drive, a card or the phone storage
// ---------------------------------------------------------------------------
/** Kept while a library is open: coming back does not jump to the top of the list. */
private val packsList = androidx.compose.foundation.lazy.LazyListState()

@Composable
fun UsbScreen(onPrepare: () -> Unit = {}, onShare: (() -> Unit)? = null) {
    val scope = rememberCoroutineScope()
    val refresh: () -> Unit = { scope.launch { DriveState.refresh() } }
    LaunchedEffect(Unit) { DriveState.refresh(); if (!org.offark.app.maps.MapZones.loaded) org.offark.app.maps.MapZones.reload() }
    ObserveDriveChanges(refresh)
    val pick = rememberDriveFolderPicker { chosen -> if (chosen) refresh() }
    val open = rememberOpener()
    val status = DriveState.status
    val manifest = DriveState.manifest
    var hardware by remember { mutableStateOf(UsbHardware.UNKNOWN) }
    LaunchedEffect(status) { hardware = UsbDrive.usbHardware() }
    val localVersion = DriveState.localVersion
    val localItems = remember(manifest, status, localVersion, org.offark.app.maps.MapZones.version) {
        if (status == DriveStatus.UNAVAILABLE) manifest?.items?.filter { UsbDrive.hasLocalCopy(it) || mapZoneOf(it) != null }.orEmpty() else emptyList()
    }

    Centered {
        LazyColumn(
            state = packsList,
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier.fillMaxSize(),
        ) {
            item(key = "head") {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Header()
                    // The kit is optional: say what already works without it, and what it adds.
                    Text(
                        stringResource(Res.string.kit_works_without),
                        style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            // "Preparar Mi kit" (F4b): the main way to fill the kit, also to update or extend it.
            if (status != DriveStatus.LOADING) item(key = "prepare") {
                KitPrepEntry(hasKit = status == DriveStatus.READY || status == DriveStatus.DEMO, onOpen = onPrepare)
            }
            // Everything outside the phone (tester feedback, 16 dec 2026): what a USB drive or a card is good for.
            // Once there are packs it goes after them.
            if (status != DriveStatus.READY) item(key = "outside") {
                NoteCard(stringResource(Res.string.usb_outside_text), title = stringResource(Res.string.usb_outside_title), icon = Res.drawable.ic_drive)
            }
            // F36: "Compartir OffArk" (the app itself, phone to phone or onto the kit)
            if (onShare != null) item(key = "share") { org.offark.app.share.ShareAppEntry(onShare) }
            item(key = "status") {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    when (status) {
                        DriveStatus.LOADING -> LinearProgressIndicator(Modifier.fillMaxWidth())
                        DriveStatus.DEMO -> OnlyAndroidCard(stringResource(Res.string.usb_demo_text))
                        DriveStatus.NOT_CONFIGURED -> {
                            Onboarding(pick)
                            if (hardware == UsbHardware.ATTACHED_NOT_MOUNTED) ExfatCard()
                        }
                        DriveStatus.UNAVAILABLE -> {
                            NoteCard(
                                if (DriveState.detail == "permission") stringResource(Res.string.usb_permission_lost) else stringResource(Res.string.usb_no_drive_text),
                                warning = true, title = stringResource(Res.string.usb_no_drive_title),
                            )
                            if (hardware == UsbHardware.ATTACHED_NOT_MOUNTED) ExfatCard()
                            Actions(refresh, pick, showForget = true)
                        }
                        DriveStatus.NO_MANIFEST -> {
                            NoteCard(stringResource(Res.string.usb_no_manifest_text), warning = true, title = stringResource(Res.string.usb_no_manifest_title)) { MoreInfo("offark-manifest.json not found in the chosen folder") }
                            Actions(refresh, pick, showForget = true)
                        }
                        DriveStatus.INVALID -> {
                            NoteCard(stringResource(Res.string.usb_invalid_text), warning = true, title = stringResource(Res.string.usb_invalid_title)) { MoreInfo(DriveState.detail) }
                            Actions(refresh, pick, showForget = true)
                        }
                        DriveStatus.TOO_NEW -> {
                            NoteCard(stringResource(Res.string.usb_too_new_text), warning = true, title = stringResource(Res.string.usb_too_new_title))
                            Actions(refresh, pick, showForget = true)
                        }
                        DriveStatus.READY -> if (manifest != null) {
                            Summary(manifest)
                            Actions(refresh, pick, showForget = false)
                        }
                    }
                }
            }
            if (manifest != null && (status == DriveStatus.READY || status == DriveStatus.DEMO)) {
                manifest.sections.forEach { (section, items) ->
                    item(key = "s_" + section.name) {
                        Column {
                            SectionTitle(stringResource(sectionTitle(section)))
                            sectionNote(section)?.let {
                                Text(stringResource(it), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                    packCards(manifest.groups(items), "") { open(it, "") }
                }
                if (status == DriveStatus.READY) item(key = "outside") {
                    NoteCard(stringResource(Res.string.usb_outside_text), title = stringResource(Res.string.usb_outside_title), icon = Res.drawable.ic_drive)
                }
                // The whole OffArk folder in the system file manager (owner, 19 dec 2026): moving, copying or deleting
                // anything by hand, without a file explorer of our own (F79).
                if (status == DriveStatus.READY) item(key = "folder") { OpenFolderLink() }
            } else if (localItems.isNotEmpty()) {
                val local = localItems
                run {
                    item(key = "local") {
                        Column {
                            SectionTitle(stringResource(Res.string.usb_offline_copies))
                            Text(stringResource(Res.string.usb_offline_copies_text), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                    packCards(manifest?.groups(local) ?: local.map { listOf(it) }, "l_") { open(it, "") }
                }
            }
        }
    }
}

@Composable
private fun Header() {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(painterResource(Res.drawable.cat_preparacion), null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(32.dp))
        Spacer(Modifier.width(10.dp))
        Text(stringResource(Res.string.usb_title), style = MaterialTheme.typography.headlineSmall)
    }
}

@Composable
private fun Onboarding(pick: () -> Unit) {
    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(painterResource(Res.drawable.ic_drive), null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(40.dp))
                Spacer(Modifier.width(12.dp))
                Text(stringResource(Res.string.usb_choose_title), style = MaterialTheme.typography.titleLarge)
            }
            listOf(Res.string.usb_step1, Res.string.usb_step2, Res.string.usb_step3).forEachIndexed { i, s ->
                Row(verticalAlignment = Alignment.Top) {
                    Text(
                        "${i + 1}", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.clip(RoundedCornerShape(50)).background(MaterialTheme.colorScheme.primaryContainer).padding(horizontal = 10.dp, vertical = 2.dp),
                    )
                    Spacer(Modifier.width(10.dp))
                    Text(stringResource(s), style = MaterialTheme.typography.bodyLarge)
                }
            }
            BigButton(stringResource(Res.string.usb_choose), onClick = pick, icon = Res.drawable.ic_folder, modifier = Modifier.fillMaxWidth())
            Text(stringResource(Res.string.usb_no_permission_note), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun ExfatCard() = NoteCard(stringResource(Res.string.usb_exfat_text), warning = true, title = stringResource(Res.string.usb_not_mounted_title))

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Actions(refresh: () -> Unit, pick: () -> Unit, showForget: Boolean) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        OutlinedButton(onClick = refresh) {
            Icon(painterResource(Res.drawable.ic_refresh), null, modifier = Modifier.size(18.dp)); Spacer(Modifier.width(6.dp))
            Text(stringResource(Res.string.usb_refresh))
        }
        OutlinedButton(onClick = pick) {
            Icon(painterResource(Res.drawable.ic_folder), null, modifier = Modifier.size(18.dp)); Spacer(Modifier.width(6.dp))
            Text(stringResource(Res.string.usb_choose_other))
        }
        if (showForget) TextButton(onClick = { DriveState.forget() }) { Text(stringResource(Res.string.usb_forget)) }
    }
}

@Composable
private fun Summary(m: DriveManifest) {
    val lang = AppSettings.effectiveLanguage
    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer)) {
        Row(Modifier.fillMaxWidth().padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(painterResource(Res.drawable.ic_drive), null, tint = MaterialTheme.colorScheme.onSecondaryContainer, modifier = Modifier.size(32.dp))
            Spacer(Modifier.width(12.dp))
            Column {
                Text(DriveState.folderName, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSecondaryContainer)
                Text(
                    stringResource(Res.string.usb_summary, m.groups().size, formatBytes(m.totalBytes, lang)) +
                        (if (m.profile.isNotBlank() && m.profile != "custom") " · " + stringResource(Res.string.usb_profile, m.profile) else ""),
                    style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSecondaryContainer,
                )
                // What the copies take on the phone (they work without the packs; each card can remove its own).
                @Suppress("UNUSED_VARIABLE") val v = DriveState.localVersion
                @Suppress("UNUSED_VARIABLE") val z = org.offark.app.maps.MapZones.version
                val onPhoneBytes = m.items.sumOf { if (UsbDrive.hasLocalCopy(it)) it.size else mapZoneOf(it)?.size ?: 0L }
                if (onPhoneBytes > 0) Text(
                    stringResource(Res.string.pk_on_phone_total, formatBytes(onPhoneBytes, lang)),
                    style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSecondaryContainer,
                )
            }
        }
    }
}

@Composable
private fun SectionTitle(text: String) {
    Text(text, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(top = 8.dp))
}

@Composable
private fun Chip(text: String, strong: Boolean = false) {
    Text(
        text, style = MaterialTheme.typography.labelMedium,
        color = if (strong) MaterialTheme.colorScheme.onTertiaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.clip(RoundedCornerShape(6.dp))
            .background(if (strong) MaterialTheme.colorScheme.tertiaryContainer else MaterialTheme.colorScheme.surfaceVariant)
            .padding(horizontal = 6.dp, vertical = 2.dp),
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ItemCard(item: DriveItem, open: (DriveItem) -> Unit, group: List<DriveItem> = listOf(item), inBundle: Boolean = false) {
    val lang = AppSettings.effectiveLanguage
    val demo = DriveState.status == DriveStatus.DEMO
    val live = DriveState.live
    @Suppress("UNUSED_VARIABLE") val v = DriveState.localVersion // re-read local copies when they change
    @Suppress("UNUSED_VARIABLE") val z = org.offark.app.maps.MapZones.version // and the map's zones
    val local = !demo && group.all { UsbDrive.hasLocalCopy(it) }
    val zone = if (demo) null else mapZoneOf(item)
    val phone = local || zone != null
    var confirmPhone by remember { mutableStateOf(false) }
    val single = group.size == 1
    val installed = !demo && item.type == "apk" && item.packageName.isNotBlank() && UsbDrive.isInstalled(item.packageName)
    var expanded by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }
    /** Technical text of the last failed copy, behind "Más información". */
    var detail by remember { mutableStateOf<String?>(null) }
    var noSpace by remember { mutableStateOf<Long?>(null) }
    var confirmRemove by remember { mutableStateOf(false) }
    var removing by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val copying = DriveState.copying[item.id]
    val verifying = DriveState.verifying[item.id]
    val catalog by produceState<org.offark.app.kit.KitCatalog?>(null) { value = runCatching { org.offark.app.kit.KitCatalogs.bundled() }.getOrNull() }
    val fullTitle = catalog?.taskTitle(item.id, item.displayTitle, lang) ?: item.displayTitle
    val title = if (inBundle) shortTitle(fullTitle) else fullTitle

    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
        modifier = Modifier.fillMaxWidth().animateContentSize(),
    ) {
        Column(Modifier.clickable { expanded = !expanded }.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(painterResource(itemIcon(item)), null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(28.dp))
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(title, style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    val meta = listOfNotNull(
                        formatBytes(group.sumOf { it.size }, lang),
                        item.lang.takeIf { it.isNotBlank() }?.uppercase(),
                        item.versionName.takeIf { it.isNotBlank() },
                        externalApp(item),
                    ).joinToString(" · ")
                    Text(meta, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Spacer(Modifier.width(8.dp))
                val label = when {
                    item.type == "apk" && installed -> stringResource(Res.string.usb_open_app)
                    item.type == "apk" -> stringResource(Res.string.usb_install)
                    item.type == "pmtiles" -> stringResource(if (zone != null) Res.string.pk_show_map else Res.string.pk_add_map)
                    item.type == "mt" -> stringResource(Res.string.pk_use_translate)
                    item.type == "gguf" -> stringResource(Res.string.pk_use_ai)
                    else -> stringResource(Res.string.usb_open)
                }
                Button(onClick = { open(item) }, enabled = !demo && (live || phone), contentPadding = PaddingValues(horizontal = 14.dp)) {
                    if (item.type != "apk" && item.type !in OWN_TYPES && !opensInOffArk(item)) { Icon(painterResource(Res.drawable.ic_external), null, modifier = Modifier.size(16.dp)); Spacer(Modifier.width(6.dp)) }
                    Text(label)
                }
            }
            // Where it is used from (owner, 19 dec 2026): read from the packs, copied when used, or already on the phone.
            val where = when {
                demo -> null
                phone -> Res.string.pk_on_phone
                item.type == "zim" -> Res.string.pk_from_pack
                item.type == "pmtiles" -> Res.string.pk_map_copy
                item.type == "mt" || item.type == "gguf" -> Res.string.pk_copy_on_use
                else -> null
            }
            if (where != null) Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    stringResource(where), style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f),
                    color = if (phone) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (phone && copying == null) TextButton(onClick = { confirmPhone = true }) { Text(stringResource(Res.string.pk_remove_phone)) }
            }
            // Documents (F79): share and remove in sight, not behind the expanded card.
            if (single && !demo && DriveSection.of(item.type) == DriveSection.DOCS && copying == null && !removing) Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                TextButton(onClick = { if (!UsbDrive.share(item)) scope.launch { message = getString(Res.string.usb_files_failed) } }, enabled = live || local) {
                    Text(stringResource(Res.string.pk_share))
                }
                if (live) TextButton(onClick = { confirmRemove = true }) { Text(stringResource(Res.string.usb_remove), color = MaterialTheme.colorScheme.error) }
            }
            if (item.critical || installed) FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                if (item.critical) Chip(stringResource(Res.string.usb_critical), strong = true)
                if (installed) Chip(stringResource(Res.string.usb_installed))
            }
            if (copying != null) Progress(stringResource(Res.string.usb_copying, (copying * 100).toInt()), copying)
            if (verifying != null) Progress(stringResource(Res.string.usb_verifying, (verifying * 100).toInt()), verifying)
            // F44 phase C: search inside the library's text (prepare, progress, ready).
            if (item.type == "zim" && !demo) org.offark.app.zim.ui.ZimTextIndexPanel(item)
            DriveState.verified[item.id]?.let { r ->
                Text(
                    stringResource(when (r) { VerifyResult.OK -> Res.string.usb_verify_ok; VerifyResult.MISMATCH -> Res.string.usb_verify_bad; VerifyResult.ERROR -> Res.string.usb_verify_error }),
                    style = MaterialTheme.typography.bodyMedium,
                    color = if (r == VerifyResult.OK) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error,
                )
            }
            message?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurface) }
            if (message != null) MoreInfo(detail)
            noSpace?.let { need ->
                TextButton(onClick = { UsbDrive.requestSpace(need) }) { Text(stringResource(Res.string.usb_free_space)) }
            }
            if (expanded) {
                HorizontalDivider()
                Text(stringResource(Res.string.usb_path, "OffArk/" + if (single) item.path else item.path.substringBefore('/') + "/"), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                if (single) item.sha256?.let { Text(stringResource(Res.string.usb_checksum, it.take(16)), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                if (item.license.isNotBlank()) Text(item.license, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                if (demo) Text(stringResource(Res.string.usb_demo_disabled), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.tertiary)
                else FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (single && item.sha256 != null && verifying == null && (live || local)) OutlinedButton(onClick = { DriveState.verify(item) }) {
                        Icon(painterResource(Res.drawable.ic_shield_check), null, modifier = Modifier.size(18.dp)); Spacer(Modifier.width(6.dp))
                        Text(stringResource(Res.string.usb_verify))
                    }
                    if (single && item.critical && !local && live && copying == null) OutlinedButton(onClick = {
                        message = null; noSpace = null; detail = null
                        DriveState.copy(item) { r ->
                            scope.launch {
                                message = when (r) {
                                    CopyOutcome.Done -> getString(Res.string.usb_copied)
                                    CopyOutcome.HashMismatch -> getString(Res.string.usb_copy_hash)
                                    is CopyOutcome.NoSpace -> { noSpace = r.needed; getString(Res.string.usb_no_space, formatBytes(r.needed, lang), formatBytes(r.free, lang)) }
                                    is CopyOutcome.Failed -> {
                                        detail = r.reason
                                        getString(Res.string.usb_copy_failed) +
                                            (UserErrors.kind(r.reason).takeIf { it != ErrorKind.OTHER }?.let { " " + getString(errorKindText(it)) } ?: "")
                                    }
                                }
                            }
                        }
                    }) {
                        Icon(painterResource(Res.drawable.ic_download), null, modifier = Modifier.size(18.dp)); Spacer(Modifier.width(6.dp))
                        Text(stringResource(Res.string.usb_copy))
                    }
                    // "Quitar de mis packs" (owner, 29 nov 2026): only with the folder connected; asks first.
                    if (live && copying == null && verifying == null && !removing) TextButton(onClick = { confirmRemove = true }) {
                        Text(stringResource(Res.string.usb_remove), color = MaterialTheme.colorScheme.error)
                    }
                }
                if (removing) LinearProgressIndicator(Modifier.fillMaxWidth())
            }
        }
    }
    if (confirmPhone) {
        val bytes = zone?.size ?: group.sumOf { it.size }
        DriveDialog(
            title = stringResource(Res.string.pk_remove_phone_title, title),
            text = stringResource(Res.string.pk_remove_phone_text, formatBytes(bytes, lang)) +
                (if (!live) "\n\n" + stringResource(Res.string.pk_remove_phone_away) else ""),
            onDismiss = { confirmPhone = false },
            confirm = stringResource(Res.string.pk_remove_phone),
        ) {
            if (zone != null) org.offark.app.maps.MapZones.delete(zone) else group.forEach { DriveState.deleteCopy(it) }
            message = null
        }
    }
    if (confirmRemove) {
        val group = remember(item, DriveState.manifest) { DriveState.packGroup(item) }
        DriveDialog(
            title = stringResource(Res.string.usb_remove_title, item.displayTitle),
            text = stringResource(Res.string.usb_remove_text, formatBytes(group.sumOf { it.size }, lang)),
            onDismiss = { confirmRemove = false },
            confirm = stringResource(Res.string.usb_remove_confirm),
        ) {
            removing = true; message = null; detail = null
            DriveState.removeFromPacks(group) { r ->
                scope.launch {
                    removing = false
                    message = getString(when (r) {
                        RemoveOutcome.DONE -> Res.string.usb_removed
                        RemoveOutcome.NO_WRITE -> Res.string.usb_remove_no_write
                        RemoveOutcome.FAILED -> Res.string.usb_remove_failed
                    })
                }
            }
        }
    }
}

@Composable
private fun Progress(label: String, value: Float) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(label, style = MaterialTheme.typography.bodySmall)
        LinearProgressIndicator(progress = { value }, modifier = Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(3.dp)))
    }
}

// ---------------------------------------------------------------------------
// "More on the USB drive" card at the end of guides
// ---------------------------------------------------------------------------
@Composable
internal fun UsbFooter(guide: Guide, onSetup: () -> Unit) {
    LaunchedEffect(Unit) { DriveState.ensureLoaded() }
    val open = rememberOpener()
    val status = DriveState.status
    val manifest = DriveState.manifest
    val demo = status == DriveStatus.DEMO
    @Suppress("UNUSED_VARIABLE") val v = DriveState.localVersion
    val lang = AppSettings.effectiveLanguage
    val catalog by produceState<org.offark.app.kit.KitCatalog?>(null) { value = runCatching { org.offark.app.kit.KitCatalogs.bundled() }.getOrNull() }
    // What the packs have, plus what a pack offers in this language; never removed or third-party libraries
    // (old guide references), which no pack can give.
    val rows = guide.usb.mapNotNull { u ->
        val item = manifest?.find(u.kind, u.library)
        val offered = catalog?.suggestion(u.kind, u.library, lang)
        if (item != null || offered != null) Triple(u, item, offered) else null
    }.distinctBy { (u, item, offered) -> if (item != null) item.id + "#" + u.doc else offered?.id ?: u.library } // one offer per library not on the drive
        .take(3) // a short card: the guide lists the most useful first
    // Titles of the documents the guide names, read from the libraries the packs have ("files/x.pdf" -> title).
    val docTitles by produceState(emptyMap<String, String>(), rows) {
        val wanted = rows.filter { it.first.doc.isNotEmpty() && it.second != null }
        if (wanted.isEmpty()) return@produceState
        value = runCatching {
            val books = org.offark.app.zim.ZimLibrary.books()
            wanted.mapNotNull { (u, item, _) ->
                val book = books.firstOrNull { it.location.item?.path == item?.path } ?: return@mapNotNull null
                org.offark.app.zim.ZimDocTitles.docs(book.file).firstOrNull { it.path == u.doc }?.let { u.ref to it.title }
            }.toMap()
        }.getOrDefault(emptyMap())
    }
    if (rows.isEmpty()) return

    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
        modifier = Modifier.fillMaxWidth().padding(top = 12.dp),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(UsbIcon, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.width(8.dp))
                Text(stringResource(Res.string.more_on_usb), style = MaterialTheme.typography.titleMedium)
            }
            rows.forEach { (u, item, offered) ->
                val canOpen = item != null && !demo && (DriveState.live || UsbDrive.hasLocalCopy(item))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        val library = item?.displayTitle ?: offered?.let { catalog?.title(it, lang) } ?: u.library
                        val title = docTitles[u.ref] ?: library
                        Text(title, style = MaterialTheme.typography.bodyLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        val sub = when {
                            item != null && docTitles[u.ref] != null -> library
                            item != null -> formatBytes(item.size, lang) + (externalApp(item)?.let { " · $it" } ?: "")
                            manifest != null -> stringResource(Res.string.usb_not_on_drive)
                            else -> offered?.estimatedBytes?.let { formatBytes(it, lang) } ?: ""
                        }
                        if (sub.isNotBlank()) Text(sub, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    if (item != null) {
                        Spacer(Modifier.width(8.dp))
                        OutlinedButton(onClick = { open(item, u.doc) }, enabled = canOpen) { Text(stringResource(Res.string.usb_open)) }
                    }
                }
            }
            when (status) {
                DriveStatus.DEMO -> Text(stringResource(Res.string.usb_demo_disabled), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                DriveStatus.NOT_CONFIGURED, DriveStatus.NO_MANIFEST, DriveStatus.INVALID, DriveStatus.TOO_NEW ->
                    TextButton(onClick = onSetup, contentPadding = PaddingValues(0.dp)) { Text(stringResource(Res.string.usb_setup_drive)) }
                DriveStatus.UNAVAILABLE ->
                    TextButton(onClick = onSetup, contentPadding = PaddingValues(0.dp)) { Text(stringResource(Res.string.usb_connect_drive)) }
                else -> {}
            }
        }
    }
}

/** "Open the OffArk folder in Files": the system file manager on the kit's folder; a message if there is none. */
@Composable
private fun OpenFolderLink() {
    var failed by remember { mutableStateOf(false) }
    TextButton(onClick = { failed = !UsbDrive.openFilesApp("") }, modifier = Modifier.fillMaxWidth()) {
        Icon(painterResource(Res.drawable.ic_drive), null, Modifier.size(18.dp))
        Spacer(Modifier.width(8.dp))
        Text(stringResource(Res.string.pk_open_folder))
    }
    if (failed) DriveDialog(title = null, text = stringResource(Res.string.usb_files_failed), onDismiss = { failed = false })
}
