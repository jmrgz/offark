package org.offark.app.maps.ui

import org.offark.app.ui.ErrorNote
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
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
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.stringResource
import org.offark.app.data.AppSettings
import org.offark.app.data.formatBytes
import org.offark.app.generated.resources.*
import org.offark.app.kit.KitCatalog
import org.offark.app.kit.KitCatalogs
import org.offark.app.kit.KitCopy
import org.offark.app.kit.KitEngine
import org.offark.app.kit.KitFileStatus
import org.offark.app.kit.KitFolder
import org.offark.app.kit.KitPauseReason
import org.offark.app.kit.KitPhase
import org.offark.app.kit.KitState
import org.offark.app.kit.KitZone
import org.offark.app.kit.MAP_DOWNLOAD_COPYING
import org.offark.app.kit.MapDownload
import org.offark.app.kit.rememberKitFolderPicker
import org.offark.app.data.DriveState
import org.offark.app.maps.INTERNAL_VOLUME
import org.offark.app.maps.MapSizes
import org.offark.app.maps.MapStore
import org.offark.app.maps.MapVolume
import org.offark.app.maps.PlaceKind
import org.offark.app.ui.KitWizard
import org.offark.app.maps.MapZones
import org.offark.app.platform.UsbDrive
import org.offark.app.tools.Device
import org.offark.app.tools.KeepScreenOn
import org.offark.app.tools.ToolsData
import org.offark.app.tools.ui.BigButton
import org.offark.app.tools.ui.NoteCard
import org.offark.app.tools.ui.OnlyAndroidCard
import org.offark.app.tools.ui.ToolColumn
import org.offark.app.ui.LocalBrand

/*
 * `tool:mapa?v=descargar[&lat=…&lon=…]` (owner feedback, 18 nov 2026): download "Mi zona actual" or a
 * ready-made area straight into the phone's map storage, with no kit folder. The download itself is
 * org.offark.app.kit.MapDownload (the only network code, like "Preparar Mi kit"); the map never connects.
 */

/** Choices kept while the app runs. */
private object MapDownloadChoice {
    val radii = listOf(25, 50, 100, 200)
    var radiusKm by mutableStateOf(50)
    /** World list place id (org.offark.app.maps.Places), or null for "Mi zona actual". */
    var place by mutableStateOf<String?>(null)
    var query by mutableStateOf("")
    var alsoToKit by mutableStateOf(false)
    /** Also the zone's relief (F5: hill shading and contour lines). */
    var relief by mutableStateOf(false)
}

private data class Center(val lat: Double, val lon: Double, val from: MyZoneFrom, val time: Long? = null)

/** A point given by the Map (banner), else the newest GPS fix, else the last map view. */
private fun centerOf(lat: Double?, lon: Double?): Center? {
    if (lat != null && lon != null) return Center(lat, lon, MyZoneFrom.POINT)
    val fix = listOfNotNull(runCatching { Device.lastKnownFix() }.getOrNull(), ToolsData.lastFix).maxByOrNull { it.timeMillis }
    if (fix != null) return Center(fix.lat, fix.lon, MyZoneFrom.GPS, fix.timeMillis)
    return MapZones.savedCamera()?.let { (la, lo, _) -> Center(la, lo, MyZoneFrom.MAP) }
}

@Composable
internal fun MapDownloadScreen(lat: Double?, lon: Double?) {
    val s by MapDownload.state.collectAsState()
    val catalog by produceState<KitCatalog?>(null) { value = runCatching { KitCatalogs.bundled() }.getOrNull() }
    if (s.keepScreenOn) KeepScreenOn()
    val c = catalog
    when {
        c == null -> ToolColumn { LinearProgressIndicator(Modifier.fillMaxWidth()) }
        s.phase == KitPhase.IDLE -> ChooseView(c, lat, lon)
        else -> RunView(s)
    }
}

/** Free space kept on top of a zone (index, search, the rest of the phone). */
private const val MARGIN = 50L * 1024 * 1024

/** Opens "Preparar Mi kit" with [zone] already added to its maps. */
private fun prepareKitWith(zone: KitZone) {
    KitWizard.addZone(zone)
    MapNav.openKitPrep?.invoke()
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ChooseView(catalog: KitCatalog, lat: Double?, lon: Double?) {
    val ch = MapDownloadChoice
    val lang = AppSettings.effectiveLanguage
    val scope = rememberCoroutineScope()
    // Follows a position found now ("Buscar mi posición ahora" saves it as the last fix).
    val center = remember(lat, lon, ToolsData.lastFix) { centerOf(lat, lon) }
    val myTitle = stringResource(Res.string.kitui_myzone_title, ch.radiusKm)
    val places = rememberPlaces()
    val volumes by produceState(emptyList<MapVolume>(), MapZones.version) { value = MapStore.volumes() }
    val volume = MapZones.target.takeIf { t -> volumes.any { it.id == t } } ?: INTERNAL_VOLUME
    val free = volumes.firstOrNull { it.id == volume }?.freeBytes ?: -1L
    var folder by remember { mutableStateOf<KitFolder?>(null) }
    LaunchedEffect(Unit) { folder = KitEngine.folder() }
    // Owner feedback (18 nov 2026): the copy to Mi kit is always offered; with no folder yet, ticking it asks for one.
    val pickFolder = rememberKitFolderPicker { chosen ->
        scope.launch {
            folder = KitEngine.folder()
            if (chosen && folder is KitFolder.Ready) ch.alsoToKit = true
            runCatching { DriveState.refresh() }
        }
    }
    val network by produceState(KitEngine.network()) { while (true) { delay(2000); value = KitEngine.network() } }
    val kitBusy = KitEngine.state.collectAsState().value.active
    fun estimateAround(bbox: List<Double>) = estimateZoneBytes(places, catalog, bbox)
    // Honest check on the volume chosen (phone or SD card): sizes are approximate until the download is planned.
    fun fitOf(bytes: Long, measured: Boolean) = MapSizes.fit(bytes, measured, free, MARGIN)

    val selected = ch.place?.let { id -> places?.byId(id) }
    val selSize = selected?.let { placeSize(it, catalog) }
    val zone: KitZone? = when {
        selected != null && selSize != null -> selected.toZone(lang, selSize)
        ch.place != null -> null // the list is still loading
        else -> center?.let { KitZone.around(it.lat, it.lon, ch.radiusKm, myTitle) }
    }
    // Relief (F5): offered for anything up to a big country (not the world or a continent).
    val reliefOk = zone != null && !zone.isWorld && org.offark.app.kit.KitSizes.areaKm2(zone.bbox) <= org.offark.app.kit.KitPlanner.RELIEF_MAX_KM2
    val reliefBytes = if (reliefOk && zone != null) org.offark.app.maps.relief.ReliefData.estimateBytes(zone.bbox) else null
    val mapEstimate = selSize?.bytes ?: zone?.let { estimateAround(it.bbox) }
    val estimate = mapEstimate?.let { it + if (ch.relief) reliefBytes ?: 0 else 0 }
    val fit = estimate?.let { fitOf(it, selSize?.measured ?: false) } ?: MapSizes.Fit.FITS

    ToolColumn {
        if (!MapDownload.supported) OnlyAndroidCard(stringResource(Res.string.kitui_android_only))
        Text(stringResource(Res.string.mapdl_title), style = MaterialTheme.typography.headlineSmall)
        Text(stringResource(Res.string.mapdl_intro), style = MaterialTheme.typography.bodyLarge)
        VolumeChooser(volumes, volume, lang) { MapZones.chooseTarget(it) }
        if (free >= 0) Text(
            stringResource(if (volume == INTERNAL_VOLUME) Res.string.mapdl_free else Res.string.mapdl_free_card, formatBytes(free, lang)),
            style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary,
        )

        // Mi zona actual
        val mineSel = ch.place == null
        ChoiceCard(selected = mineSel && center != null, enabled = center != null, onClick = { ch.place = null }) {
            Text(stringResource(Res.string.mapdl_myzone), style = MaterialTheme.typography.titleMedium)
            MyZoneWhere(center?.lat, center?.lon, center?.from, center?.time)
            if (center != null) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    for (r in MapDownloadChoice.radii) {
                        val est = KitZone.around(center.lat, center.lon, r, "")?.let { estimateAround(it.bbox) }
                        FilterChip(
                            selected = mineSel && ch.radiusKm == r, onClick = { ch.place = null; ch.radiusKm = r },
                            label = { Text(stringResource(Res.string.kitui_km, r) + (est?.let { " · " + approxBytes(it, lang) } ?: "")) },
                            modifier = Modifier.heightIn(min = 48.dp),
                        )
                    }
                }
                if (MapZones.zones.any { it.id == "mi-zona" }) Text(stringResource(Res.string.mapdl_replaces), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }

        // The world list: search, or what is near with nothing typed (owner feedback, 18 nov 2026).
        Text(stringResource(Res.string.mapdl_regions), style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(top = 4.dp))
        PlaceSearchField(ch.query) { ch.query = it }
        if (places == null) LinearProgressIndicator(Modifier.fillMaxWidth())
        else {
            val shown = remember(places, ch.query, center) { places.shown(ch.query, center?.lat, center?.lon) }
            if (ch.query.isBlank()) Text(
                stringResource(if (center != null) Res.string.mapdl_near else Res.string.mapdl_no_center),
                style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            else if (shown.isEmpty()) Text(stringResource(Res.string.mapdl_none_found), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            // The chosen place stays on top while searching for another.
            val list = if (selected != null && selected !in shown) listOf(selected) + shown else shown
            for (p in list) {
                val size = placeSize(p, catalog)
                val f = fitOf(size.bytes, size.measured)
                val ok = f != MapSizes.Fit.NO
                val sel = ch.place == p.id
                ChoiceCard(selected = sel, onClick = { ch.place = p.id }) {
                    Text(p.name(lang), style = MaterialTheme.typography.titleMedium)
                    Text(placeSubtitle(p, places, lang), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(approxBytes(size.bytes, lang), style = MaterialTheme.typography.bodyMedium)
                        Spacer(Modifier.width(10.dp))
                        Text(
                            fitText(f),
                            style = MaterialTheme.typography.labelLarge,
                            color = when (f) {
                                MapSizes.Fit.FITS -> LocalBrand.current.success
                                MapSizes.Fit.MAYBE -> MaterialTheme.colorScheme.tertiary
                                MapSizes.Fit.NO -> MaterialTheme.colorScheme.error
                            },
                        )
                    }
                    lessDetailText(size.maxZoom)?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                    if (sel && !ok) {
                        Text(stringResource(Res.string.mapdl_big_title), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                        Text(
                            stringResource(Res.string.mapdl_big_text, p.name(lang), formatBytes(size.bytes, lang), formatBytes(free.coerceAtLeast(0), lang)),
                            style = MaterialTheme.typography.bodyMedium,
                        )
                        if (p.kind == PlaceKind.WORLD || p.kind == PlaceKind.CONTINENT || p.kind == PlaceKind.COUNTRY)
                            Text(stringResource(Res.string.mapdl_big_world), style = MaterialTheme.typography.bodyMedium)
                        if (MapNav.openKitPrep != null) Button(
                            onClick = { prepareKitWith(p.toZone(lang, size)) },
                            modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp),
                        ) {
                            Icon(painterResource(Res.drawable.ic_drive), null, modifier = Modifier.size(18.dp)); Spacer(Modifier.width(8.dp))
                            Text(stringResource(Res.string.mapdl_to_kit))
                        }
                    }
                }
            }
        }

        if (reliefOk && reliefBytes != null) Row(
            Modifier.fillMaxWidth().heightIn(min = 56.dp).clip(RoundedCornerShape(10.dp))
                .toggleable(value = ch.relief, role = Role.Checkbox) { ch.relief = it }.padding(vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Checkbox(checked = ch.relief, onCheckedChange = null, modifier = Modifier.padding(horizontal = 8.dp))
            Column(Modifier.weight(1f)) {
                Text(stringResource(Res.string.mapdl_relief), style = MaterialTheme.typography.bodyLarge)
                Text(
                    stringResource(Res.string.mapdl_relief_sub, approxBytes(reliefBytes, lang)),
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        val ready = folder as? KitFolder.Ready
        Row(
            Modifier.fillMaxWidth().heightIn(min = 56.dp).clip(RoundedCornerShape(10.dp))
                .toggleable(value = ch.alsoToKit && ready != null, role = Role.Checkbox) { on ->
                    if (on && ready == null) pickFolder() else ch.alsoToKit = on
                }.padding(vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Checkbox(checked = ch.alsoToKit && ready != null, onCheckedChange = null, modifier = Modifier.padding(horizontal = 8.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    if (ready != null) stringResource(Res.string.mapdl_also_kit, ready.name) else stringResource(Res.string.mapdl_also_kit_plain),
                    style = MaterialTheme.typography.bodyLarge,
                )
                Text(
                    stringResource(if (ready != null) Res.string.mapdl_also_kit_sub else Res.string.mapdl_also_kit_pick),
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        if (estimate != null && fit == MapSizes.Fit.MAYBE) NoteCard(stringResource(Res.string.mapdl_maybe_fits, formatBytes(estimate, lang), formatBytes(free, lang)))
        if (estimate != null && fit == MapSizes.Fit.NO) NoteCard(
            stringResource(if (volume == INTERNAL_VOLUME) Res.string.mapdl_not_fits else Res.string.mapdl_not_fits_card, formatBytes(estimate, lang), formatBytes(free, lang)),
            warning = true,
        ) {
            if (volume == INTERNAL_VOLUME) TextButton(onClick = { UsbDrive.requestSpace(estimate + MARGIN) }) { Text(stringResource(Res.string.usb_free_space)) }
            if (MapNav.openKitPrep != null && zone != null) TextButton(onClick = { prepareKitWith(zone) }) { Text(stringResource(Res.string.mapdl_to_kit)) }
        }
        if (kitBusy) NoteCard(stringResource(Res.string.mapdl_busy_kit), warning = true)
        if (MapDownload.supported) {
            if (!network.connected) NoteCard(stringResource(Res.string.kitui_warn_offline_text), warning = true, title = stringResource(Res.string.kitui_warn_offline_title), icon = Res.drawable.ic_wifi)
            else if (network.metered || !network.wifi) MeteredNote()
        }
        BigButton(
            stringResource(Res.string.mapdl_start) + (estimate?.let { " · " + approxBytes(it, lang) } ?: ""),
            onClick = { if (zone != null) scope.launch { MapDownload.prepare(zone, ch.alsoToKit && ready != null, volume, map = true, relief = ch.relief && reliefOk) } },
            icon = Res.drawable.ic_download, modifier = Modifier.fillMaxWidth(),
            enabled = MapDownload.supported && zone != null && network.connected && !kitBusy && fit != MapSizes.Fit.NO,
        )
        NoteCard(stringResource(Res.string.kitui_internet_notice), icon = Res.drawable.ic_globe)
        if (MapNav.openKitPrep != null) NoteCard(stringResource(Res.string.mapdl_kit_text), title = stringResource(Res.string.mapdl_kit_title), icon = Res.drawable.ic_drive) {
            TextButton(onClick = { MapNav.openKitPrep?.invoke() }) { Text(stringResource(Res.string.kitui_title)) }
        }
        Text(OSM_ATTRIBUTION + " · ODbL 1.0 · Protomaps", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (ch.relief && reliefOk) Text(stringResource(Res.string.relief_attrib), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun ChoiceCard(selected: Boolean, onClick: () -> Unit, enabled: Boolean = true, content: @Composable () -> Unit) {
    val cs = MaterialTheme.colorScheme
    Card(
        colors = CardDefaults.cardColors(containerColor = if (selected) cs.primaryContainer else cs.surfaceContainer),
        modifier = Modifier.fillMaxWidth()
            .border(if (selected) 2.dp else 1.dp, if (selected) cs.primary else cs.outlineVariant, RoundedCornerShape(12.dp))
            .clip(RoundedCornerShape(12.dp))
            .selectable(selected = selected, enabled = enabled, role = Role.RadioButton, onClick = onClick),
    ) {
        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.Top) {
            RadioButton(selected = selected, onClick = null, enabled = enabled, modifier = Modifier.padding(top = 2.dp, end = 10.dp))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) { content() }
        }
    }
}

@Composable
private fun MeteredNote() {
    androidx.compose.foundation.layout.Box(Modifier.border(2.dp, LocalBrand.current.emergency, RoundedCornerShape(14.dp))) {
        NoteCard(stringResource(Res.string.kitui_warn_metered_text), warning = true, title = stringResource(Res.string.kitui_warn_metered_title), icon = Res.drawable.ic_wifi)
    }
}

@Composable
private fun RunView(s: KitState) {
    val lang = AppSettings.effectiveLanguage
    val network by produceState(KitEngine.network()) { while (true) { delay(2000); value = KitEngine.network() } }
    val title = s.files.firstOrNull()?.title ?: s.request?.zones?.firstOrNull()?.title.orEmpty()
    var confirm by remember { mutableStateOf(false) }
    var askCancel by remember { mutableStateOf(false) }
    ToolColumn {
        when (s.phase) {
            KitPhase.RESOLVING -> {
                Text(stringResource(Res.string.mapdl_resolving), style = MaterialTheme.typography.headlineSmall)
                Text(title, style = MaterialTheme.typography.titleMedium)
                LinearProgressIndicator(Modifier.fillMaxWidth().height(8.dp).clip(RoundedCornerShape(4.dp)))
                TextButton(onClick = { MapDownload.cancel() }) { Text(stringResource(Res.string.cancel)) }
            }
            KitPhase.READY -> {
                val f = s.files.firstOrNull()
                val noSpace = s.files.any { it.status == KitFileStatus.NO_SPACE }
                val unresolved = s.files.any { it.status == KitFileStatus.UNRESOLVED }
                val left = s.files.filter { it.status == KitFileStatus.PENDING }.sumOf { (it.size - it.done).coerceAtLeast(0) }
                Text(title, style = MaterialTheme.typography.headlineSmall)
                if (f != null && f.size >= 0) Text(stringResource(Res.string.mapdl_ready, formatBytes(f.size, lang)), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                if (s.freeBytes >= 0) Text(stringResource(Res.string.mapdl_free, formatBytes(s.freeBytes, lang)), style = MaterialTheme.typography.bodyLarge)
                if (noSpace) NoteCard(stringResource(Res.string.mapdl_ready_nospace), warning = true)
                if (unresolved) ErrorNote(f?.message, lead = stringResource(Res.string.mapdl_failed), after = stringResource(Res.string.err_try_again))
                if (!network.connected) NoteCard(stringResource(Res.string.kitui_warn_offline_text), warning = true, title = stringResource(Res.string.kitui_warn_offline_title), icon = Res.drawable.ic_wifi)
                else if (network.metered || !network.wifi) MeteredNote()
                BigButton(
                    stringResource(Res.string.kitui_download_now), icon = Res.drawable.ic_download, modifier = Modifier.fillMaxWidth(),
                    enabled = network.connected && !noSpace && !unresolved,
                    onClick = { if (network.metered || !network.wifi) confirm = true else MapDownload.start() },
                )
                TextButton(onClick = { MapDownload.reset() }, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) { Text(stringResource(Res.string.kitui_change_choice)) }
                if (confirm) AlertDialog(
                    onDismissRequest = { confirm = false },
                    icon = { Icon(painterResource(Res.drawable.ic_wifi), null) },
                    title = { Text(stringResource(Res.string.kitui_metered_confirm_title)) },
                    text = { Text(stringResource(Res.string.kitui_metered_confirm_text, formatBytes(left, lang)), style = MaterialTheme.typography.bodyLarge) },
                    confirmButton = { TextButton(onClick = { confirm = false; MapDownload.start() }) { Text(stringResource(Res.string.kitui_download_anyway)) } },
                    dismissButton = { Button(onClick = { confirm = false }) { Text(stringResource(Res.string.kitui_wait)) } },
                )
            }
            KitPhase.RUNNING, KitPhase.PAUSED -> {
                val running = s.phase == KitPhase.RUNNING
                val copying = running && s.message == MAP_DOWNLOAD_COPYING
                Text(stringResource(if (copying) Res.string.mapdl_copying else Res.string.mapdl_progress_title), style = MaterialTheme.typography.headlineSmall)
                Text(title, style = MaterialTheme.typography.titleMedium)
                val frac = if (s.totalBytes > 0) s.doneBytes.toFloat() / s.totalBytes else 0f
                Text("${(frac * 100).toInt()} %", style = MaterialTheme.typography.displaySmall, color = MaterialTheme.colorScheme.primary)
                if (copying) LinearProgressIndicator(Modifier.fillMaxWidth().height(12.dp).clip(RoundedCornerShape(6.dp)))
                else LinearProgressIndicator(progress = { frac.coerceIn(0f, 1f) }, modifier = Modifier.fillMaxWidth().height(12.dp).clip(RoundedCornerShape(6.dp)))
                Text(stringResource(Res.string.kitui_progress_bytes, formatBytes(s.doneBytes, lang), formatBytes(s.totalBytes, lang)), style = MaterialTheme.typography.titleMedium)
                if (running && s.bytesPerSecond > 0) Text(stringResource(Res.string.kitui_rate, formatBytes(s.bytesPerSecond, lang)), style = MaterialTheme.typography.bodyLarge)
                if (!running) when (s.pauseReason) {
                    KitPauseReason.NO_NETWORK -> NoteCard(stringResource(Res.string.kitui_paused_network), warning = true, icon = Res.drawable.ic_wifi)
                    KitPauseReason.TIME_LIMIT -> NoteCard(stringResource(Res.string.kitui_paused_time), warning = true, icon = Res.drawable.ic_clock)
                    KitPauseReason.ERROR -> ErrorNote(s.message, lead = stringResource(Res.string.mapdl_failed), after = stringResource(Res.string.err_try_again))
                    else -> NoteCard(stringResource(Res.string.kitui_paused_user), icon = Res.drawable.ic_pause)
                }
                if (running && network.connected && (network.metered || !network.wifi)) MeteredNote()
                if (running) Text(stringResource(Res.string.kitui_leave_note), style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                if (!copying) {
                    if (running) BigButton(stringResource(Res.string.kitui_pause), onClick = { MapDownload.pause() }, icon = Res.drawable.ic_pause, modifier = Modifier.fillMaxWidth())
                    else BigButton(stringResource(Res.string.kitui_resume), onClick = { MapDownload.start() }, icon = Res.drawable.ic_play, modifier = Modifier.fillMaxWidth())
                    TextButton(onClick = { askCancel = true }, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) { Text(stringResource(Res.string.kitui_cancel)) }
                }
                if (askCancel) AlertDialog(
                    onDismissRequest = { askCancel = false },
                    title = { Text(stringResource(Res.string.kitui_cancel_title)) },
                    text = { Text(stringResource(Res.string.kitui_cancel_text), style = MaterialTheme.typography.bodyLarge) },
                    confirmButton = { TextButton(onClick = { askCancel = false; MapDownload.cancel() }) { Text(stringResource(Res.string.kitui_cancel_yes)) } },
                    dismissButton = { Button(onClick = { askCancel = false }) { Text(stringResource(Res.string.kitui_cancel_no)) } },
                )
            }
            KitPhase.FINISHED -> {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(painterResource(Res.drawable.ic_check_circle), null, tint = LocalBrand.current.success, modifier = Modifier.size(48.dp))
                    Spacer(Modifier.width(12.dp))
                    Text(stringResource(Res.string.mapdl_done_title), style = MaterialTheme.typography.headlineMedium)
                }
                Text(stringResource(Res.string.mapdl_done_text, title), style = MaterialTheme.typography.bodyLarge)
                when (s.kitCopy) {
                    KitCopy.DONE -> NoteCard(stringResource(Res.string.mapdl_kit_done), icon = Res.drawable.ic_drive)
                    KitCopy.NO_FOLDER -> NoteCard(stringResource(Res.string.mapdl_kit_nofolder), warning = true)
                    KitCopy.NO_SPACE -> NoteCard(stringResource(Res.string.mapdl_kit_nospace), warning = true)
                    KitCopy.FAILED -> NoteCard(stringResource(Res.string.mapdl_kit_failed), warning = true)
                    null -> {}
                }
                val bbox = s.request?.zones?.firstOrNull()?.bbox
                BigButton(stringResource(Res.string.mapdl_view), icon = Res.drawable.ic_map, modifier = Modifier.fillMaxWidth(), onClick = {
                    MapDownload.reset()
                    if (bbox != null) MapNav.pendingFit = bbox
                    MapNav.open("tool:mapa")
                })
                OutlinedButton(onClick = { MapDownload.reset() }, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) { Text(stringResource(Res.string.mapdl_other)) }
            }
            KitPhase.FAILED -> {
                Text(stringResource(Res.string.kitui_failed_title), style = MaterialTheme.typography.headlineSmall)
                if (s.pauseReason == KitPauseReason.NO_NETWORK) NoteCard(stringResource(Res.string.kitui_failed_network), warning = true)
                else ErrorNote(s.message, lead = stringResource(Res.string.mapdl_failed), after = stringResource(Res.string.err_try_again))
                BigButton(stringResource(Res.string.kitui_back), onClick = { MapDownload.reset() }, modifier = Modifier.fillMaxWidth())
            }
            KitPhase.IDLE -> {}
        }
    }
}
