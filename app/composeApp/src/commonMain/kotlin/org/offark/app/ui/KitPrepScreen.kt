package org.offark.app.ui

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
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
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json
import org.jetbrains.compose.resources.DrawableResource
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.stringResource
import org.offark.app.data.AppSettings
import org.offark.app.data.DriveState
import org.offark.app.data.formatBytes
import org.offark.app.generated.resources.*
import org.offark.app.kit.CatalogItem
import org.offark.app.kit.KitBattery
import org.offark.app.kit.KitCatalog
import org.offark.app.kit.KitCatalogs
import org.offark.app.kit.KitEngine
import org.offark.app.kit.KitFileState
import org.offark.app.kit.KitFileStatus
import org.offark.app.kit.KitFolder
import org.offark.app.kit.KitNetwork
import org.offark.app.kit.KitUnsupported
import org.offark.app.kit.KitPauseReason
import org.offark.app.kit.KitUpdateSummary
import org.offark.app.kit.KitPhase
import org.offark.app.kit.KitPlan
import org.offark.app.kit.KitPlanner
import org.offark.app.kit.KitRequest
import org.offark.app.kit.KitState
import org.offark.app.kit.KitSizes
import org.offark.app.kit.MapDownload
import org.offark.app.llm.LlmModels
import org.offark.app.llm.LocalLlm
import org.offark.app.data.ContentRepository
import org.offark.app.maps.ui.MapNav
import org.offark.app.maps.ui.PlaceSearchField
import org.offark.app.maps.ui.lessDetailText
import org.offark.app.maps.ui.placeSize
import org.offark.app.maps.ui.approxBytes
import org.offark.app.maps.ui.estimateZoneBytes
import org.offark.app.maps.MapSizes
import org.offark.app.maps.Places
import org.offark.app.maps.ui.placeSubtitle
import org.offark.app.maps.ui.rememberPlaces
import org.offark.app.maps.ui.shown
import org.offark.app.maps.ui.toZone
import org.offark.app.kit.KitZone
import org.offark.app.kit.rememberKitFolderPicker
import org.offark.app.kit.rememberNotificationPermissionRequest
import org.offark.app.maps.MapZones
import org.offark.app.platform.KeyValueStore
import org.offark.app.platform.ObserveDriveChanges
import org.offark.app.platform.PlatformBackHandler
import org.offark.app.tools.Device
import org.offark.app.tools.KeepScreenOn
import org.offark.app.tools.ToolsData
import org.offark.app.tools.ui.BigButton
import org.offark.app.tools.ui.NoteCard
import org.offark.app.tools.ui.OnlyAndroidCard
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.roundToLong

/*
 * "Preparar Mi kit" (docs/BACKLOG.md F4b): the screen over the engine in org.offark.app.kit.
 * Wizard: Where (folder, cannot be skipped) -> What (libraries and apps: a pack or none; maps on/off;
 * languages; advanced + third-party content) -> Maps (only when maps are on: world, my area, regions) ->
 * Summary (total, recommended drive, warnings, internet notice) -> prepare() -> READY (exact sizes) ->
 * start() -> progress -> "Kit listo". Maps alone for this phone: MapDownload (Map -> "Descargar mi zona").
 * The engine is a process-wide singleton, so leaving the screen and coming back re-attaches to it;
 * the last request is saved so a run interrupted by closing the app can continue (the .part files
 * are kept and resumed).
 */

/** Wizard choices (kept while the app runs) and the glue between the screen and the engine. */
object KitWizard {
    const val STEPS = 4
    /** Library/app packs; "none" = no libraries or apps (maps only). */
    val profiles = listOf("esencial", "completo", NONE)
    const val NONE = "none"
    val radii = listOf(25, 50, 100, 200)

    var step by mutableStateOf(0)
    var profile by mutableStateOf("esencial")
    var languages by mutableStateOf(defaultLanguages())
    var exclude by mutableStateOf(emptySet<String>())
    var include by mutableStateOf(emptySet<String>())
    /** "Mapas" section: take maps at all (world map + zones); independent of the library pack. */
    var maps by mutableStateOf(true)
    /** The basic world map (z0–6) when [maps] is on. */
    var world by mutableStateOf(true)
    var regions by mutableStateOf(emptySet<String>())
    /** Zones from the world list (any country, region, city, continent or the whole world). */
    var places by mutableStateOf(emptyList<KitZone>())
    var placeQuery by mutableStateOf("")
    var myZone by mutableStateOf(false)
    var radiusKm by mutableStateOf(50)
    var advanced by mutableStateOf(false)
    /** The separate Leisure pack (free books and novels), on top of the chosen pack. */
    var leisure by mutableStateOf(false)
    /**
     * The packs folder is for this phone (its memory or its SD card): only the AI tiers this phone runs are
     * offered. A USB drive is for other phones: every tier, and "all three".
     */
    var onPhone by mutableStateOf(false)
    /** The local AI pack: a tier, AI_NONE or AI_ALL; null = the default ([aiChoice]). */
    var ai by mutableStateOf<String?>(null)
    var keepScreen by mutableStateOf(true)
    /** Start downloading as soon as the plan is READY (continue / retry). */
    private var autoStart = false

    /** Steps actually shown: the Maps step only when maps are wanted. */
    val order: List<Int> get() = if (maps) listOf(0, 1, 2, 3) else listOf(0, 1, 3)
    fun next() { order.getOrNull(order.indexOf(step) + 1)?.let { step = it } }
    fun back() { order.getOrNull(order.indexOf(step) - 1)?.let { step = it } ?: run { if (step > 0) step-- } }

    fun defaultLanguages(): Set<String> = KitRequest.defaultLanguages(AppSettings.effectiveLanguage)

    fun selectProfile(p: String) { profile = p; exclude = emptySet(); include = onDrive }

    /** Libraries and translators already in the packs folder: ticked, so the wizard shows them and keeps them up to date. */
    private var onDrive by mutableStateOf(emptySet<String>())
    private var seededFrom: String? = null

    /** Ticks what the folder's manifest [m] already holds (once per manifest; AI, apps and maps have their own steps). */
    fun seedFromDrive(catalog: KitCatalog, m: org.offark.app.data.DriveManifest?) {
        if (m == null || seededFrom == m.generated) return
        seededFrom = m.generated
        onDrive = m.items.mapNotNull { catalog.item(it.id) }.filter { it.type !in setOf("gguf", "apk", "pmtiles") }.map { it.id }.toSet()
        include = include + onDrive
        exclude = exclude - onDrive
    }

    /** Ticked in "Avanzado": what the plan takes, the Leisure switch and the AI card included. */
    fun selected(catalog: KitCatalog, item: CatalogItem): Boolean = KitRequest.picked(item, profile, languages,
        if ((leisure && KitRequest.LEISURE in item.profiles) || item.id in aiIds(catalog)) include + item.id else include,
        exclude + otherAreas(catalog), catalog)

    /** Regional packs of other regions (plant guides, F68): left out unless ticked by hand. */
    private fun otherAreas(catalog: KitCatalog): Set<String> {
        val country = org.offark.app.platform.systemRegion()
        return catalog.items.filter { !org.offark.app.kit.PlantAreas.fits(it.area, country) && it.id !in include }.map { it.id }.toSet()
    }

    fun toggle(catalog: KitCatalog, item: CatalogItem) {
        if (selected(catalog, item)) { include = include - item.id; if (selected(catalog, item)) exclude = exclude + item.id }
        else { exclude = exclude - item.id; if (!selected(catalog, item)) include = include + item.id }
    }

    // ------------------------------------------------------------------ local AI pack
    /** This phone can run a model that needs [gb] of RAM: it has the engine and enough RAM (Android's figure). */
    fun runsHere(gb: Double): Boolean {
        val ram = LocalLlm.totalRamMb()
        return LocalLlm.supported && ram > 0 && LlmModels.phoneHas(ram, (gb * 1024).toLong())
    }

    /** The biggest tier this phone runs; null when it runs none (then no AI by default). */
    fun recommendedAi(catalog: KitCatalog): String? = KitRequest.recommendedAiTier(catalog, ::runsHere)

    /** The AI card is shown: this phone has the engine, or the packs go to a drive for other phones. */
    val aiShown: Boolean get() = LocalLlm.supported || !onPhone

    /** [choice] can be picked here: on this phone only the tiers it runs; on a drive, any tier and "all three". */
    fun aiAllowed(catalog: KitCatalog, choice: String): Boolean = when (choice) {
        KitRequest.AI_NONE -> true
        KitRequest.AI_ALL -> !onPhone
        else -> !onPhone || KitRequest.aiItems(catalog).firstOrNull { it.tier == choice }?.ramGb?.let(::runsHere) == true
    }

    /** The AI choice in force: the user's if still allowed, else the tier recommended for this phone, else none. */
    fun aiChoice(catalog: KitCatalog): String =
        ai?.takeIf { aiAllowed(catalog, it) } ?: recommendedAi(catalog) ?: KitRequest.AI_NONE

    fun aiIds(catalog: KitCatalog): Set<String> = if (aiShown) KitRequest.aiIds(catalog, aiChoice(catalog)) else emptySet()

    data class Center(val lat: Double, val lon: Double, val from: org.offark.app.maps.ui.MyZoneFrom, val time: Long? = null)

    /** Centre of "Mi zona actual": the newest GPS fix, else the last map view. */
    fun center(): Center? {
        val fix = listOfNotNull(runCatching { Device.lastKnownFix() }.getOrNull(), ToolsData.lastFix).maxByOrNull { it.timeMillis }
        if (fix != null) return Center(fix.lat, fix.lon, org.offark.app.maps.ui.MyZoneFrom.GPS, fix.timeMillis)
        return MapZones.savedCamera()?.let { (lat, lon, _) -> Center(lat, lon, org.offark.app.maps.ui.MyZoneFrom.MAP) }
    }

    /** Adds a zone chosen elsewhere (Map -> "Descargar mapa": too big for the phone) and turns maps on. */
    fun addZone(z: KitZone) {
        maps = true
        if (z.name !in regions) places = places.filter { it.name != z.name } + z
    }

    fun togglePlace(z: KitZone) {
        places = if (places.any { it.name == z.name }) places.filter { it.name != z.name } else places + z
    }

    /** Square of [radiusKm] around [c], with its size estimated from the measured world list once it is loaded. */
    fun zoneAround(c: Center, title: String): KitZone? = KitZone.around(c.lat, c.lon, radiusKm, title)
        ?.let { z -> z.copy(sizeHint = Places.loaded?.let { MapSizes.estimateZone(it, z.bbox) }) }

    fun request(catalog: KitCatalog, center: Center?, myZoneTitle: String): KitRequest {
        val zones = if (!maps) emptyList() else
            regions.mapNotNull { n -> catalog.region(n)?.let { KitZone(it.name, catalog.regionTitle(it.name, AppSettings.effectiveLanguage) ?: it.title, it.bbox, it.maxzoom) } } +
                places.filter { p -> p.name !in regions } +
                listOfNotNull(if (myZone && center != null) zoneAround(center, myZoneTitle) else null)
        val leisureIds = if (leisure) KitRequest.leisureItems(catalog).map { it.id }.toSet() else emptySet()
        // The world map follows the "Mapas" section, whatever the pack says.
        return KitRequest.of(catalog, profile, languages, zones, wantWorld = maps && world, exclude + otherAreas(catalog), include + leisureIds + aiIds(catalog))
    }

    // ------------------------------------------------------------------ engine glue
    private val scope = MainScope()
    private const val KEY = "kit.request"
    private val json = Json { ignoreUnknownKeys = true }

    /** A preparation was started and has not finished (app closed meanwhile): offer to continue it. */
    var hasSaved by mutableStateOf(KeyValueStore.get(KEY) != null); private set

    private fun saved(): KitRequest? = KeyValueStore.get(KEY)?.let { runCatching { json.decodeFromString(KitRequest.serializer(), it).normalized() }.getOrNull() }
    private fun clearSaved() { KeyValueStore.put(KEY, null); hasSaved = false }

    fun prepare(r: KitRequest, start: Boolean = false) {
        KeyValueStore.put(KEY, json.encodeToString(KitRequest.serializer(), r)); hasSaved = true
        autoStart = start
        scope.launch { KitEngine.prepare(r) }
    }

    /** Continue the saved preparation: resolve again (finished files are PRESENT, parts resume) and start. */
    fun continueSaved() { saved()?.let { prepare(it, start = true) } ?: clearSaved() }

    /** Again with the same request: what is there is skipped, what failed is fetched again. */
    fun retry() {
        val r = KitEngine.state.value.request ?: saved() ?: return
        KitEngine.reset()
        prepare(r, start = true)
    }

    /** Back to the wizard (READY or FAILED), keeping the choices. */
    fun change() { KitEngine.reset(); clearSaved(); step = STEPS - 1 }

    fun cancel() { KitEngine.cancel(); clearSaved(); step = STEPS - 1 }

    /** After "Kit listo": back to an idle engine; the wizard starts again from the first step next time. */
    fun finish() { KitEngine.reset(); clearSaved(); step = 0 }

    private var lastPhase = KitPhase.IDLE

    /** App-wide observer (App.kt): auto-start, and the Home/Mi kit status once a kit is written. */
    suspend fun onState(s: KitState) {
        val before = lastPhase
        lastPhase = s.phase
        if (s.phase == KitPhase.READY && autoStart) { autoStart = false; KitEngine.start() }
        if (s.phase == KitPhase.FAILED) autoStart = false
        if (s.phase == KitPhase.FINISHED && before != KitPhase.FINISHED) {
            KeyValueStore.put(KEY, null); hasSaved = false
            DriveState.refresh()
        }
    }
}

// ---------------------------------------------------------------------------
// Entry points: Mi kit tab and Home
// ---------------------------------------------------------------------------

/** "Preparar Mi kit" card on the Mi kit tab: big button, or the run in progress. */
@Composable
internal fun KitPrepEntry(hasKit: Boolean, onOpen: () -> Unit) {
    val s by KitEngine.state.collectAsState()
    // A finished run has done its job: the card is back to normal and opens a fresh wizard.
    if (s.phase != KitPhase.IDLE && s.phase != KitPhase.FINISHED) { KitRunLine(s, onOpen); return }
    val open = { if (s.phase == KitPhase.FINISHED) KitWizard.finish(); onOpen() }
    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer)) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(painterResource(Res.drawable.ic_download), null, tint = MaterialTheme.colorScheme.onPrimaryContainer, modifier = Modifier.size(32.dp))
                Spacer(Modifier.width(12.dp))
                Text(
                    stringResource(Res.string.kitui_title),
                    style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.onPrimaryContainer,
                )
            }
            Text(
                stringResource(if (hasKit) Res.string.kitui_entry_update_text else Res.string.kitui_entry_text),
                style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onPrimaryContainer,
            )
            if (KitWizard.hasSaved && KitEngine.supported) {
                NoteCard(stringResource(Res.string.kitui_saved_text), title = stringResource(Res.string.kitui_saved_title)) {
                    TextButton(onClick = { KitWizard.continueSaved(); open() }) { Text(stringResource(Res.string.kitui_continue)) }
                }
            }
            // It opens the wizard, it does not download yet (tester feedback, 30 nov 2026: "Descargar packs" on the
            // button looked like the download would start at once).
            BigButton(
                stringResource(if (hasKit) Res.string.kitui_choose_update else Res.string.kitui_choose), onClick = open,
                modifier = Modifier.fillMaxWidth(),
            )
            Text(
                stringResource(Res.string.kitui_choose_hint),
                style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onPrimaryContainer,
            )
        }
    }
}

/** One line while a kit is being prepared (Home and Mi kit): "Preparando Mi kit · 45 %". */
@Composable
internal fun KitRunLine(s: KitState, onClick: () -> Unit) {
    val pct = if (s.totalBytes > 0) "${(s.doneBytes * 100 / s.totalBytes).coerceIn(0, 100)} %" else "…"
    val text = when (s.phase) {
        KitPhase.PAUSED -> stringResource(Res.string.kitui_paused_line, pct)
        KitPhase.READY -> stringResource(Res.string.kitui_ready_line)
        KitPhase.FINISHED -> stringResource(Res.string.kitui_done_title)
        KitPhase.FAILED -> stringResource(Res.string.kitui_failed_title)
        else -> stringResource(Res.string.kitui_running_line, pct)
    }
    Card(
        onClick = onClick, shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer),
        modifier = Modifier.fillMaxWidth().heightIn(min = 64.dp),
    ) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    painterResource(if (s.phase == KitPhase.FINISHED) Res.drawable.ic_check_circle else Res.drawable.ic_download), null,
                    tint = MaterialTheme.colorScheme.onSecondaryContainer, modifier = Modifier.size(24.dp),
                )
                Spacer(Modifier.width(10.dp))
                Text(text, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSecondaryContainer, modifier = Modifier.weight(1f))
                Text(stringResource(Res.string.kitui_see), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSecondaryContainer)
                Icon(painterResource(Res.drawable.ic_chevron), null, tint = MaterialTheme.colorScheme.onSecondaryContainer)
            }
            if (s.phase == KitPhase.RUNNING || s.phase == KitPhase.PAUSED) Bar(if (s.totalBytes > 0) s.doneBytes.toFloat() / s.totalBytes else 0f)
            if (s.phase == KitPhase.RESOLVING) LinearProgressIndicator(Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(3.dp)))
        }
    }
}

// ---------------------------------------------------------------------------
// The screen
// ---------------------------------------------------------------------------
@Composable
fun KitPrepScreen(onOpenKit: () -> Unit) {
    val s by KitEngine.state.collectAsState()
    val catalog by produceState<KitCatalog?>(null) { value = runCatching { KitCatalogs.bundled() }.getOrNull() }
    if (s.keepScreenOn && KitWizard.keepScreen) KeepScreenOn()
    Centered {
        val c = catalog
        androidx.compose.runtime.CompositionLocalProvider(LocalKitCatalog provides c) {
            when {
                c == null -> LinearProgressIndicator(Modifier.fillMaxWidth().padding(16.dp))
                s.phase == KitPhase.IDLE -> Wizard(c)
                else -> RunView(s, onOpenKit)
            }
        }
    }
}

/** The bundled catalogue, for the visible titles of planned files (the engine keeps the catalogue ones). */
private val LocalKitCatalog = androidx.compose.runtime.staticCompositionLocalOf<KitCatalog?> { null }

/**
 * A file or task title in the app language: the catalogue title swapped for its translation (item_title),
 * and the relief tag of each zone translated.
 */
@Composable
private fun shownTitle(catalogId: String, title: String): String {
    if (catalogId == org.offark.app.kit.KitManifest.RELIEF_ITEM && title.endsWith(KitPlanner.RELIEF_TAG))
        return stringResource(Res.string.kitui_relief_of, title.removeSuffix(KitPlanner.RELIEF_TAG))
    return LocalKitCatalog.current?.taskTitle(catalogId, title, AppSettings.effectiveLanguage) ?: title
}

@Composable
private fun rememberNetwork(): KitNetwork {
    val n by produceState(KitEngine.network()) { while (true) { delay(2000); value = KitEngine.network() } }
    return n
}

@Composable
private fun rememberBattery(): KitBattery? {
    val b by produceState(KitEngine.battery()) { while (true) { delay(5000); value = KitEngine.battery() } }
    return b
}

/** Scrolling content + a fixed bottom bar with the actions (thumb reach). */
@Composable
private fun Paged(bottom: @Composable () -> Unit, content: @Composable () -> Unit) {
    Column(Modifier.fillMaxSize()) {
        Column(
            Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) { content() }
        Surface(color = MaterialTheme.colorScheme.surfaceContainer, modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.padding(horizontal = 16.dp, vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) { bottom() }
        }
    }
}

@Composable
private fun Wizard(catalog: KitCatalog) {
    val w = KitWizard
    val scope = rememberCoroutineScope()
    var folder by remember { mutableStateOf<KitFolder?>(null) }
    val reload: () -> Unit = { scope.launch { folder = KitEngine.folder() } }
    LaunchedEffect(Unit) { folder = KitEngine.folder() }
    LaunchedEffect(DriveState.manifest) { w.seedFromDrive(catalog, DriveState.manifest) }
    ObserveDriveChanges(reload)
    val pick = rememberKitFolderPicker { chosen -> if (chosen) { reload(); scope.launch { DriveState.refresh() } } }
    PlatformBackHandler(enabled = w.step > 0) { w.back() }
    if (w.step !in w.order) w.step = w.order.last { it < w.step }

    // Follows a position found now ("Buscar mi posición ahora" saves it as the last fix).
    val center = remember(w.step, ToolsData.lastFix) { w.center() }
    val myZoneTitle = stringResource(Res.string.kitui_myzone_title, w.radiusKm)
    val request = w.request(catalog, center, myZoneTitle)
    val plan = remember(catalog, request) { KitPlanner.plan(catalog, request) }
    val ready = folder as? KitFolder.Ready
    LaunchedEffect(ready?.forThisPhone) { w.onPhone = ready != null && ready.forThisPhone }
    val free = ready?.freeBytes ?: -1L
    val network = rememberNetwork()
    val mapBusy = MapDownload.state.collectAsState().value.active
    val stepNames = listOf(Res.string.kitui_step_where, Res.string.kitui_step_what, Res.string.kitui_step_maps, Res.string.kitui_step_summary)
    // On Android the folder step cannot be skipped: the explanation sits right above the disabled button.
    val needFolder = KitEngine.supported && ready == null
    val nothing = plan.tasks.isEmpty()

    // One scroll position per step: a new step starts at its top.
    androidx.compose.runtime.key(w.step) { Paged(bottom = {
        when {
            needFolder -> Text(stringResource(Res.string.kitui_where_need), style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurface)
            w.step >= 1 && nothing -> Text(stringResource(Res.string.kitui_nothing), style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurface)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
            if (w.step > 0) OutlinedButton(onClick = { w.back() }, modifier = Modifier.heightIn(min = 56.dp)) { Text(stringResource(Res.string.kitui_back)) }
            if (w.step == 0 && needFolder) {
                BigButton(stringResource(Res.string.kitui_choose_folder), onClick = pick, icon = Res.drawable.ic_folder, modifier = Modifier.weight(1f))
            } else if (w.step != 3) {
                BigButton(
                    stringResource(Res.string.kitui_next), onClick = { w.next() },
                    enabled = !needFolder && !(w.step >= 1 && nothing), modifier = Modifier.weight(1f),
                )
            } else {
                BigButton(
                    stringResource(Res.string.kitui_check_and_prepare), onClick = { w.prepare(request) }, icon = Res.drawable.ic_download,
                    enabled = KitEngine.supported && ready != null && network.connected && !nothing && !mapBusy, modifier = Modifier.weight(1f),
                )
            }
        }
    }) {
        if (!KitEngine.supported) OnlyAndroidCard(stringResource(Res.string.kitui_android_only))
        if (w.step == 0 && w.hasSaved && KitEngine.supported) {
            NoteCard(stringResource(Res.string.kitui_saved_text), title = stringResource(Res.string.kitui_saved_title)) {
                TextButton(onClick = { w.continueSaved() }) { Text(stringResource(Res.string.kitui_continue)) }
            }
        }
        StepHeader(w.order.indexOf(w.step), w.order.size, stringResource(stepNames[w.step]))
        if (w.step > 0 && needFolder) NoteCard(stringResource(Res.string.kitui_where_need), warning = true, icon = Res.drawable.ic_folder) {
            TextButton(onClick = pick) { Text(stringResource(Res.string.kitui_choose_folder)) }
        }
        when (w.step) {
            0 -> WhereStep(folder, pick, plan)
            1 -> WhatStep(catalog, request, plan, free)
            2 -> MapsStep(catalog, plan, center)
            else -> SummaryStep(catalog, folder, plan, network, mapBusy)
        }
    } }
}

@Composable
private fun StepHeader(index: Int, total: Int, name: String) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
            stringResource(Res.string.kitui_step, index + 1, total, name),
            style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary,
        )
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            repeat(total) { i ->
                Box(
                    Modifier.weight(1f).height(6.dp).clip(RoundedCornerShape(3.dp))
                        .background(if (i <= index) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant),
                )
            }
        }
    }
}

@Composable
private fun Title(text: String) = Text(text, style = MaterialTheme.typography.headlineSmall)

@Composable
private fun Body(text: String, muted: Boolean = false) = Text(
    text, style = MaterialTheme.typography.bodyLarge,
    color = if (muted) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
)

private const val FAT32_MAX = 4L * 1024 * 1024 * 1024 - 1

/** "8 GB", "1 TB". */
private fun driveLabel(gb: Int): String = if (gb >= 1000) "${gb / 1000} TB" else "$gb GB"

/** "Unos 3,1 GB · cabe en un pendrive de 8 GB". */
@Composable
private fun sizeAndDrive(bytes: Long, approx: Boolean = false): String {
    val lang = AppSettings.effectiveLanguage
    val size = if (approx) "≈ " + formatBytes(bytes, lang) else stringResource(Res.string.kitui_about, formatBytes(bytes, lang))
    val drive = KitSizes.recommendedDriveGb(bytes)?.let { stringResource(Res.string.kitui_drive_fit, driveLabel(it)) }
        ?: stringResource(Res.string.kitui_drive_huge)
    return "$size · $drive"
}

// ------------------------------------------------------------------ 1. Where
@Composable
private fun WhereStep(folder: KitFolder?, pick: () -> Unit, plan: KitPlan) {
    val lang = AppSettings.effectiveLanguage
    Title(stringResource(Res.string.kitui_where_title))
    Body(stringResource(Res.string.kitui_where_text))
    when (folder) {
        null -> LinearProgressIndicator(Modifier.fillMaxWidth())
        is KitFolder.Ready -> {
            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer)) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(painterResource(Res.drawable.ic_drive), null, tint = MaterialTheme.colorScheme.onSecondaryContainer, modifier = Modifier.size(32.dp))
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(folder.name, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSecondaryContainer)
                            Text(
                                stringResource(when {
                                    folder.sdCard -> Res.string.kitui_on_sdcard
                                    folder.removable -> Res.string.kitui_on_removable
                                    else -> Res.string.kitui_on_phone
                                }) +
                                    (if (folder.freeBytes >= 0) " · " + stringResource(Res.string.kitui_folder_free, formatBytes(folder.freeBytes, lang)) else ""),
                                style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSecondaryContainer,
                            )
                        }
                    }
                    if (folder.hasManifest) Text(stringResource(Res.string.kitui_has_kit), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSecondaryContainer)
                    OutlinedButton(onClick = pick, modifier = Modifier.heightIn(min = 48.dp)) {
                        Icon(painterResource(Res.drawable.ic_folder), null, modifier = Modifier.size(18.dp)); Spacer(Modifier.width(6.dp))
                        Text(stringResource(Res.string.kitui_change_folder))
                    }
                }
            }
            if (folder.removable) Fat32Note(plan)
        }
        else -> {
            when (folder) {
                is KitFolder.NeedsWrite -> NoteCard(stringResource(Res.string.kitui_folder_needs_write), warning = true, title = folder.name)
                KitFolder.Unavailable -> if (KitEngine.supported) NoteCard(stringResource(Res.string.kitui_folder_unavailable), warning = true)
                else -> {}
            }
            NoteCard(stringResource(Res.string.kitui_where_tip), icon = Res.drawable.ic_tip)
            BigButton(stringResource(Res.string.kitui_choose_folder), onClick = pick, icon = Res.drawable.ic_folder, enabled = KitEngine.supported, modifier = Modifier.fillMaxWidth())
            // Came for a map only? It does not need a folder at all.
            NoteCard(stringResource(Res.string.kitui_maps_only_text), title = stringResource(Res.string.kitui_maps_only_title), icon = Res.drawable.ic_map) {
                OutlinedButton(onClick = { MapNav.download() }, modifier = Modifier.heightIn(min = 48.dp)) {
                    Icon(painterResource(Res.drawable.ic_download), null, modifier = Modifier.size(18.dp)); Spacer(Modifier.width(6.dp))
                    Text(stringResource(Res.string.kitui_maps_only_button))
                }
            }
        }
    }
}

/** FAT32 cannot hold files over 4 GB: name the big ones (the engine also reports "needs exFAT" if it happens). */
@Composable
private fun Fat32Note(plan: KitPlan) {
    val big = plan.tasks.filter { (it.estimatedBytes ?: 0) > FAT32_MAX }
    if (big.isEmpty()) return
    NoteCard(
        stringResource(Res.string.kitui_fat32_note, big.map { shownTitle(it.catalogId, it.title) }.joinToString(", ")),
        warning = true, title = stringResource(Res.string.kitui_fat32_title),
    )
}

// ------------------------------------------------------------------ 2. What
private fun profileName(p: String): StringResource = when (p) {
    "completo" -> Res.string.kitui_profile_completo
    KitWizard.NONE -> Res.string.kitui_profile_none
    else -> Res.string.kitui_profile_esencial
}

private fun profileText(p: String): StringResource = when (p) {
    "completo" -> Res.string.kitui_profile_completo_text
    KitWizard.NONE -> Res.string.kitui_profile_none_text
    else -> Res.string.kitui_profile_esencial_text
}

private fun groupName(g: KitSizes.Group): StringResource = when (g) {
    KitSizes.Group.HEALTH -> Res.string.kitui_g_health
    KitSizes.Group.WATER_FOOD -> Res.string.kitui_g_water_food
    KitSizes.Group.GROW -> Res.string.kitui_g_grow
    KitSizes.Group.REPAIR -> Res.string.kitui_g_repair
    KitSizes.Group.KIDS -> Res.string.kitui_g_kids
    KitSizes.Group.TRANSLATE -> Res.string.kitui_g_translate
    KitSizes.Group.LEISURE -> Res.string.kitui_g_leisure
    KitSizes.Group.EMERGENCY -> Res.string.kitui_g_emergency
    KitSizes.Group.KNOWLEDGE -> Res.string.kitui_g_knowledge
    KitSizes.Group.APPS -> Res.string.kitui_g_apps
    KitSizes.Group.AI -> Res.string.kitui_g_ai
    KitSizes.Group.MAPS -> Res.string.kitui_g_maps
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun WhatStep(catalog: KitCatalog, request: KitRequest, plan: KitPlan, free: Long) {
    val w = KitWizard
    val lang = AppSettings.effectiveLanguage
    var open by remember { mutableStateOf(emptySet<String>()) }
    val guides by produceState(0, lang) { value = runCatching { ContentRepository.library(lang).guides.size }.getOrDefault(0) }
    Title(stringResource(Res.string.kitui_what_title))
    // What OffArk already has without any kit, so the packs are not mistaken for it.
    NoteCard(stringResource(Res.string.kitui_in_app_text, guides), title = stringResource(Res.string.kitui_in_app_title), icon = Res.drawable.ic_check_circle)

    // ---- Language first: the packs below are counted in it.
    Text(stringResource(Res.string.kitui_languages), style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(top = 4.dp))
    FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        for ((code, label) in listOf("es" to Res.string.kitui_lang_es, "en" to Res.string.kitui_lang_en,
            "fr" to Res.string.kitui_lang_fr, "pt" to Res.string.kitui_lang_pt)) {
            val on = code in w.languages
            FilterChip(
                selected = on,
                onClick = { if (!on) w.languages = w.languages + code else if (w.languages.size > 1) w.languages = w.languages - code },
                label = { Text(stringResource(label), style = MaterialTheme.typography.titleSmall) },
                leadingIcon = if (on) ({ Icon(painterResource(Res.drawable.ic_check_circle), null, modifier = Modifier.size(18.dp)) }) else null,
                modifier = Modifier.heightIn(min = 48.dp),
            )
        }
    }
    Body(stringResource(Res.string.kitui_languages_note), muted = true)
    when {
        lang !in KitRequest.LIBRARY_LANGUAGES && "en" in w.languages -> NoteCard(stringResource(Res.string.kitui_languages_few), icon = Res.drawable.ic_tip)
        lang != "en" && "en" !in w.languages -> Body(stringResource(Res.string.kitui_languages_en_tip), muted = true)
    }

    // ---- Libraries and apps (a pack, or none)
    Text(stringResource(Res.string.kitui_lib_section), style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(top = 4.dp))
    Body(stringResource(Res.string.kitui_lib_section_text), muted = true)
    // A pack that adds nothing over the previous one in these languages is not offered.
    val shownProfiles = remember(catalog, request.languages) {
        val ids = { p: String -> KitPlanner.plan(catalog, KitRequest(p, request.languages)).tasks.map { it.key }.toSet() }
        KitWizard.profiles.filterIndexed { i, p -> p == KitWizard.NONE || i == 0 || ids(p) != ids(KitWizard.profiles[i - 1]) }
    }
    LaunchedEffect(shownProfiles) { if (w.profile !in shownProfiles) w.selectProfile(shownProfiles.last { it != KitWizard.NONE }) }
    for (p in shownProfiles) {
        // The pack alone (no maps: they have their own section), in the chosen languages.
        val items = remember(catalog, request.languages, p) {
            KitPlanner.plan(catalog, KitRequest(p, request.languages)).tasks.filter { it.type != "pmtiles" }
        }
        val est = items.sumOf { it.estimatedBytes ?: 0L }
        val sel = w.profile == p
        Card(
            colors = CardDefaults.cardColors(containerColor = if (sel) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainer),
            modifier = Modifier.fillMaxWidth()
                .border(if (sel) 2.dp else 1.dp, if (sel) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(12.dp))
                .clip(RoundedCornerShape(12.dp))
                .selectable(selected = sel, role = Role.RadioButton) { w.selectProfile(p) },
        ) {
            val fg = if (sel) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface
            Row(Modifier.padding(12.dp), verticalAlignment = Alignment.Top) {
                RadioButton(selected = sel, onClick = null, modifier = Modifier.padding(top = 2.dp, end = 10.dp))
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(stringResource(profileName(p)), style = MaterialTheme.typography.titleMedium, color = fg)
                    Text(stringResource(profileText(p)), style = MaterialTheme.typography.bodyMedium, color = fg)
                    if (items.isNotEmpty()) {
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Chip(sizeAndDrive(est))
                            if (free >= 0) {
                                if (est <= free) Chip(stringResource(Res.string.kitui_fits), good = true)
                                else Chip(stringResource(Res.string.kitui_not_fits, formatBytes(free, lang)), warn = true)
                            }
                        }
                        val expanded = p in open
                        TextButton(onClick = { open = if (expanded) open - p else open + p }, modifier = Modifier.heightIn(min = 48.dp)) {
                            Text(if (expanded) stringResource(Res.string.kitui_hide_items) else stringResource(Res.string.kitui_see_items, items.distinctBy { it.catalogId }.size))
                            Icon(painterResource(Res.drawable.ic_chevron), null, modifier = Modifier.rotate(if (expanded) 270f else 90f))
                        }
                        if (expanded) PackItems(catalog, items.mapNotNull { catalog.item(it.catalogId) }.distinctBy { it.id }, fg)
                    }
                }
            }
        }
    }

    // The English Wikipedia is too big to come on its own with Completo (53 GB): an explicit choice, in sight.
    val englishWikipedia = remember(catalog, request.languages) { KitRequest.englishWikipedia(catalog, request.languages) }
    if (w.profile == "completo" && englishWikipedia.isNotEmpty()) {
        Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)) {
            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(stringResource(Res.string.kitui_enwiki_title), style = MaterialTheme.typography.titleMedium)
                Text(stringResource(Res.string.kitui_enwiki_text), style = MaterialTheme.typography.bodyMedium)
                for (it in englishWikipedia) AdvancedRow(catalog, it)
            }
        }
    }

    // ---- Farming and livestock: its own section, whatever the language and the pack
    // The reader's language first, and our own manuals before the big third-party libraries
    val farming = remember(catalog, lang) { KitRequest.farmingItems(catalog).sortedWith(compareBy({ it.lang != lang }, { it.source != "pinned" })) }
    if (farming.isNotEmpty()) {
        Text(stringResource(Res.string.kitui_g_grow), style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(top = 8.dp))
        Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)) {
            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(stringResource(Res.string.kitui_farming_text), style = MaterialTheme.typography.bodyMedium)
                for (it in farming) AdvancedRow(catalog, it)
            }
        }
    }

    // ---- Leisure: a separate pack of free books and novels, on top of any pack
    val leisureItems = remember(catalog, request.languages) {
        KitRequest.leisureItems(catalog).filter { KitRequest.inLanguages(it, request.languages) }
    }
    if (leisureItems.isNotEmpty()) {
        Text(stringResource(Res.string.kitui_g_leisure), style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(top = 8.dp))
        Card(colors = CardDefaults.cardColors(containerColor = if (w.leisure) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainer)) {
            Row(
                Modifier.fillMaxWidth().heightIn(min = 64.dp).toggleable(value = w.leisure, role = Role.Switch) { w.leisure = it }.padding(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(painterResource(Res.drawable.ic_book), null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(26.dp))
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(stringResource(Res.string.kitui_leisure_title), style = MaterialTheme.typography.titleMedium)
                    Text(stringResource(Res.string.kitui_leisure_text), style = MaterialTheme.typography.bodyMedium)
                    Text(formatBytes(leisureItems.sumOf { it.estimatedBytes ?: 0L }, lang), style = MaterialTheme.typography.labelLarge)
                }
                Switch(checked = w.leisure, onCheckedChange = null)
            }
        }
    }

    // ---- Local AI: a separate, optional pack with one tier per phone size
    AiCard(catalog)

    // ---- Maps (on or off, independent of the pack)
    Text(stringResource(Res.string.kitui_maps_section), style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(top = 8.dp))
    Card(colors = CardDefaults.cardColors(containerColor = if (w.maps) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainer)) {
        Row(
            Modifier.fillMaxWidth().heightIn(min = 64.dp).toggleable(value = w.maps, role = Role.Switch) { w.maps = it }.padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(painterResource(Res.drawable.ic_map), null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(26.dp))
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(stringResource(Res.string.kitui_maps_toggle), style = MaterialTheme.typography.titleMedium)
                Text(stringResource(Res.string.kitui_maps_toggle_text), style = MaterialTheme.typography.bodyMedium)
            }
            Switch(checked = w.maps, onCheckedChange = null)
        }
    }

    // Total so far
    if (plan.tasks.isNotEmpty()) {
        val approx = plan.tasks.any { it.catalogId == "maps_zone" && catalog.region(it.key.substringAfter(':')) == null }
        Text(sizeAndDrive(plan.estimatedBytes, approx), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 4.dp))
    }

    // Advanced: item by item, grouped, with size and licence; third-party content last.
    Row(
        Modifier.fillMaxWidth().heightIn(min = 48.dp).clip(RoundedCornerShape(12.dp))
            .clickable(role = Role.Button) { w.advanced = !w.advanced }.padding(horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(stringResource(Res.string.kitui_advanced), style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary, modifier = Modifier.weight(1f))
        Icon(painterResource(Res.drawable.ic_chevron), null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.rotate(if (w.advanced) 90f else 0f))
    }
    if (w.advanced) AdvancedList(catalog, request)
}

private fun aiName(choice: String): StringResource = when (choice) {
    "basica" -> Res.string.kitui_ai_basica
    "media" -> Res.string.kitui_ai_media
    "avanzada" -> Res.string.kitui_ai_avanzada
    KitRequest.AI_ALL -> Res.string.kitui_ai_all
    else -> Res.string.kitui_ai_none
}

/** "3", "3,6" (decimal comma except in English): RAM figures of the AI card. */
private fun gbText(gb: Double, lang: String): String {
    val tenths = kotlin.math.round(gb * 10).toLong()
    val s = if (tenths % 10 == 0L) "${tenths / 10}" else "${tenths / 10}.${tenths % 10}"
    return if (lang == "en") s else s.replace('.', ',')
}

/**
 * The local AI pack (23 nov 2026, owner): what it does offline, that it is optional, and one choice among
 * Ninguna / Básica / Media / Avanzada (and "las tres" for a drive for other phones), each with its size.
 * On this phone (its memory or SD card) the tiers it cannot run are disabled with the reason; the default is
 * the biggest it runs, or none.
 */
@Composable
private fun AiCard(catalog: KitCatalog) {
    val w = KitWizard
    if (!w.aiShown) return
    val tiers = remember(catalog) { KitRequest.aiItems(catalog) }
    if (tiers.isEmpty()) return
    val lang = AppSettings.effectiveLanguage
    val choice = w.aiChoice(catalog)
    val recommended = w.recommendedAi(catalog)
    val phoneGb = remember { LocalLlm.totalRamMb() / 1024.0 }
    val options = listOf(KitRequest.AI_NONE) + tiers.mapNotNull { it.tier } + if (!w.onPhone) listOf(KitRequest.AI_ALL) else emptyList()
    Text(stringResource(Res.string.kitui_g_ai), style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(top = 8.dp))
    val on = choice != KitRequest.AI_NONE
    Card(colors = CardDefaults.cardColors(containerColor = if (on) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainer)) {
        val fg = if (on) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(verticalAlignment = Alignment.Top) {
                Icon(painterResource(Res.drawable.ic_bot), null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(26.dp))
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(stringResource(Res.string.kitui_ai_title), style = MaterialTheme.typography.titleMedium, color = fg)
                    Text(stringResource(Res.string.kitui_ai_text), style = MaterialTheme.typography.bodyMedium, color = fg)
                }
            }
            if (w.onPhone && recommended == null && phoneGb > 0)
                Text(stringResource(Res.string.kitui_ai_none_fits, gbText(phoneGb, lang)), style = MaterialTheme.typography.bodyMedium, color = fg)
            for (opt in options) {
                val enabled = w.aiAllowed(catalog, opt)
                val sel = choice == opt
                val bytes = KitRequest.aiIds(catalog, opt).sumOf { id -> catalog.item(id)?.let { it.bytes ?: it.estimatedBytes } ?: 0L }
                val item = tiers.firstOrNull { it.tier == opt }
                val color = if (enabled) fg else fg.copy(alpha = 0.5f)
                Row(
                    Modifier.fillMaxWidth().heightIn(min = 56.dp).clip(RoundedCornerShape(10.dp))
                        .selectable(selected = sel, enabled = enabled, role = Role.RadioButton) { w.ai = opt }.padding(vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    RadioButton(selected = sel, onClick = null, enabled = enabled, modifier = Modifier.padding(horizontal = 8.dp))
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(stringResource(aiName(opt)) + if (bytes > 0) " · " + formatBytes(bytes, lang) else "",
                            style = MaterialTheme.typography.titleSmall, color = color)
                        when {
                            item != null -> Text(stringResource(Res.string.kitui_ai_for_ram, catalog.title(item, lang), gbText(item.ramGb ?: 0.0, lang)),
                                style = MaterialTheme.typography.bodySmall, color = color)
                            opt == KitRequest.AI_ALL -> Text(stringResource(Res.string.kitui_ai_all_text), style = MaterialTheme.typography.bodySmall, color = color)
                        }
                        if (!enabled && item != null && phoneGb > 0)
                            Text(stringResource(Res.string.kitui_ai_too_big, gbText(phoneGb, lang), gbText(item.ramGb ?: 0.0, lang)),
                                style = MaterialTheme.typography.bodySmall, color = color)
                        if (opt == recommended) Chip(stringResource(Res.string.kitui_ai_recommended), good = true)
                    }
                }
            }
        }
    }
}

/** The items of a pack, grouped (Salud, Emergencias, Saber, Apps, IA), with a plain description and the size. */
@Composable
private fun PackItems(catalog: KitCatalog, items: List<CatalogItem>, fg: androidx.compose.ui.graphics.Color) {
    val lang = AppSettings.effectiveLanguage
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        for (g in KitSizes.Group.entries) {
            val inGroup = items.filter { KitSizes.groupOf(it) == g }
            if (inGroup.isEmpty()) continue
            Text(stringResource(groupName(g)), style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold, color = fg, modifier = Modifier.padding(top = 4.dp))
            for (it in inGroup) {
                Row(verticalAlignment = Alignment.Top) {
                    Icon(painterResource(typeIcon(it.type)), null, tint = fg, modifier = Modifier.padding(top = 2.dp).size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Column(Modifier.weight(1f)) {
                        Text(catalog.title(it, lang), style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Bold, color = fg)
                        catalog.text(it.id, lang)?.let { d -> Text(d, style = MaterialTheme.typography.bodySmall, color = fg) }
                    }
                    Spacer(Modifier.width(8.dp))
                    Text((it.bytes ?: it.estimatedBytes)?.let { b -> formatBytes(b, lang) } ?: "", style = MaterialTheme.typography.labelMedium, color = fg)
                }
            }
        }
    }
}

private fun groupOf(type: String): StringResource? = when (type) {
    "zim" -> Res.string.kitui_group_libraries
    "apk" -> Res.string.kitui_group_apps
    "gguf" -> Res.string.kitui_group_ai
    "mt" -> Res.string.kitui_group_mt
    else -> null
}

private fun typeIcon(type: String): DrawableResource = when (type) {
    "zim" -> Res.drawable.ic_book
    "pmtiles", "obf" -> Res.drawable.ic_map
    "gguf" -> Res.drawable.ic_bot
    "mt" -> Res.drawable.tool_phrases
    "apk" -> Res.drawable.ic_package
    else -> Res.drawable.ic_file
}

@Composable
private fun AdvancedList(catalog: KitCatalog, request: KitRequest) {
    val langs = request.languages
    // Maps have their own section and step; planned items (F22) cannot be downloaded yet. Translators are
    // offered in every language: they are for talking to people who speak it.
    val shown = catalog.items.filter { !it.perRegion && !it.planned && groupOf(it.type) != null }
        .filter { it.type == "mt" || KitRequest.isFarming(it) || KitRequest.inLanguages(it, langs) }
    // Grouped by need, like the pack cards.
    for (g in KitSizes.Group.entries) {
        val items = shown.filter { !it.thirdParty && KitSizes.groupOf(it) == g }
        if (items.isEmpty()) continue
        Text(stringResource(groupName(g)), style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(top = 4.dp))
        for (it in items) AdvancedRow(catalog, it)
    }
    val third = shown.filter { it.thirdParty }
    if (third.isNotEmpty()) {
        Text(stringResource(Res.string.kitui_third_party_title), style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(top = 8.dp))
        Body(stringResource(Res.string.kitui_third_party_text), muted = true)
        for (it in third) AdvancedRow(catalog, it)
    }
}

@Composable
private fun AdvancedRow(catalog: KitCatalog, it: CatalogItem) {
    val lang = AppSettings.effectiveLanguage
    val note = catalog.licenseText(it, lang)
    val on = KitWizard.selected(catalog, it)
    Row(
        Modifier.fillMaxWidth().heightIn(min = 56.dp).clip(RoundedCornerShape(10.dp))
            .toggleable(value = on, role = Role.Checkbox) { _ -> KitWizard.toggle(catalog, it) }.padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Checkbox(checked = on, onCheckedChange = null, modifier = Modifier.padding(horizontal = 8.dp))
        Column(Modifier.weight(1f)) {
            Text(catalog.title(it, lang), style = MaterialTheme.typography.bodyLarge)
            catalog.text(it.id, lang)?.let { d -> Text(d, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
            val size = (it.bytes ?: it.estimatedBytes)?.let { b -> formatBytes(b, lang) } ?: stringResource(Res.string.kitui_size_unknown)
            val licence = if (it.licenseCheck || it.license.isNullOrBlank()) stringResource(Res.string.kitui_license_unchecked) else it.license
            Text("$size · $licence", style = MaterialTheme.typography.bodySmall,
                color = if (it.licenseCheck) LocalBrand.current.accentText else MaterialTheme.colorScheme.onSurfaceVariant)
            if (note != null) Text(note, style = MaterialTheme.typography.bodySmall, color = LocalBrand.current.accentText)
        }
    }
}

// ------------------------------------------------------------------ 3. Maps
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun MapsStep(catalog: KitCatalog, plan: KitPlan, center: KitWizard.Center?) {
    val w = KitWizard
    val lang = AppSettings.effectiveLanguage
    val places = rememberPlaces()
    Title(stringResource(Res.string.kitui_maps_title))
    Body(stringResource(Res.string.kitui_maps_text))
    val worldItem = catalog.item("maps_world_basic")
    if (worldItem != null) Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)) {
        CheckRow(
            checked = w.world, title = stringResource(Res.string.kitui_world_basic, formatBytes(worldItem.estimatedBytes ?: 0, lang)),
            sub = catalog.text(worldItem.id, lang), icon = Res.drawable.ic_globe,
        ) { w.world = !w.world }
    }

    // My current area
    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)) {
        Column(Modifier.padding(vertical = 6.dp)) {
            CheckRow(
                checked = w.myZone && center != null, enabled = center != null,
                title = stringResource(Res.string.kitui_myzone),
                sub = null,
                icon = Res.drawable.ic_pin,
            ) { w.myZone = !w.myZone }
            org.offark.app.maps.ui.MyZoneWhere(center?.lat, center?.lon, center?.from, center?.time, Modifier.padding(horizontal = 16.dp).padding(bottom = 6.dp))
            if (w.myZone && center != null) {
                Text(stringResource(Res.string.kitui_radius), style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(start = 16.dp, top = 4.dp))
                FlowRow(Modifier.padding(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    for (r in KitWizard.radii) {
                        val est = KitZone.around(center.lat, center.lon, r, "")?.let { estimateZoneBytes(places, catalog, it.bbox) }
                        FilterChip(
                            selected = w.radiusKm == r, onClick = { w.radiusKm = r },
                            label = { Text(stringResource(Res.string.kitui_km, r) + (est?.let { " · " + approxBytes(it, lang) } ?: "")) },
                            modifier = Modifier.heightIn(min = 48.dp),
                        )
                    }
                }
            }
        }
    }

    Text(stringResource(Res.string.kitui_regions), style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(top = 4.dp))
    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)) {
        Column(Modifier.padding(vertical = 6.dp)) {
            for (r in catalog.mapRegions.filter { it.bbox.size == 4 && !(it.bbox[0] <= -179.9 && it.bbox[2] >= 179.9) }) {
                CheckRow(
                    checked = r.name in w.regions, title = catalog.regionTitle(r.name, lang) ?: r.name,
                    sub = r.sizeMb?.let { approxBytes((it * 1_000_000).toLong(), lang) } ?: stringResource(Res.string.kitui_exact_later),
                    icon = Res.drawable.ic_map,
                ) { w.regions = if (r.name in w.regions) w.regions - r.name else w.regions + r.name }
            }
        }
    }
    WorldZones(catalog, center)
    // Relief of the zones (F5): optional, off by default (not in any pack).
    val reliefItem = catalog.item(org.offark.app.kit.KitManifest.RELIEF_ITEM)
    val reliefZones = plan.tasks.mapNotNull { (it.source as? org.offark.app.kit.KitSource.Protomaps)?.zone }
        .filter { !it.isWorld && KitSizes.areaKm2(it.bbox) <= KitPlanner.RELIEF_MAX_KM2 }
    if (reliefItem != null && (reliefZones.isNotEmpty() || w.selected(catalog, reliefItem))) {
        val est = plan.tasks.filter { it.catalogId == reliefItem.id }.sumOf { it.estimatedBytes ?: 0L }
            .takeIf { it > 0 } ?: reliefZones.sumOf { org.offark.app.maps.relief.ReliefData.estimateBytes(it.bbox) }
        Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)) {
            CheckRow(
                checked = w.selected(catalog, reliefItem), title = stringResource(Res.string.kitui_relief),
                sub = stringResource(Res.string.kitui_relief_sub, approxBytes(est, lang)), icon = Res.drawable.ic_mountain,
            ) { w.toggle(catalog, reliefItem) }
        }
    }
    val zones = plan.tasks.filter { it.type == "pmtiles" }
    if (zones.isNotEmpty()) Text(
        sizeAndDrive(zones.sumOf { it.estimatedBytes ?: 0L }, approx = true),
        style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold,
    )
}

private const val LINE = "\n"

/** Zones from the world list (owner feedback, 18 nov 2026): search, or what is near; the chosen ones first. */
@Composable
private fun WorldZones(catalog: KitCatalog, center: KitWizard.Center?) {
    val w = KitWizard
    val lang = AppSettings.effectiveLanguage
    val places = rememberPlaces()
    Text(stringResource(Res.string.kitui_world_zones), style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(top = 4.dp))
    Body(stringResource(Res.string.kitui_world_zones_text), muted = true)
    PlaceSearchField(w.placeQuery) { w.placeQuery = it }
    if (places == null) { LinearProgressIndicator(Modifier.fillMaxWidth()); return }
    val shown = remember(places, w.placeQuery, center) { places.shown(w.placeQuery, center?.lat, center?.lon) }
    val catalogIds = catalog.mapRegions.map { it.name }.toSet()
    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)) {
        Column(Modifier.padding(vertical = 6.dp)) {
            for (z in w.places) {
                val less = z.maxzoom.takeIf { it < 15 }?.let { lessDetailText(it) }
                CheckRow(
                    checked = true, title = z.title.ifBlank { z.name },
                    sub = listOfNotNull(z.sizeHint?.let { approxBytes(it, lang) }, less).joinToString(LINE).ifBlank { null },
                    icon = Res.drawable.ic_map,
                ) { w.togglePlace(z) }
            }
            for (p in shown) {
                if (w.places.any { it.name == p.id }) continue
                // A measured catalogue region is the same choice as in "Zonas preparadas" above.
                val isCatalog = p.id in catalogIds && catalog.region(p.id)?.bbox == p.bbox
                val size = placeSize(p, catalog)
                val less = lessDetailText(size.maxZoom)
                CheckRow(
                    checked = isCatalog && p.id in w.regions, title = p.name(lang),
                    sub = listOfNotNull(placeSubtitle(p, places, lang) + " · " + approxBytes(size.bytes, lang), less).joinToString(LINE),
                    icon = if (p.kind == org.offark.app.maps.PlaceKind.WORLD || p.kind == org.offark.app.maps.PlaceKind.CONTINENT) Res.drawable.ic_globe else Res.drawable.ic_map,
                ) {
                    if (isCatalog) w.regions = if (p.id in w.regions) w.regions - p.id else w.regions + p.id
                    else w.togglePlace(p.toZone(lang, size))
                }
            }
            if (w.placeQuery.isNotBlank() && shown.isEmpty())
                Text(stringResource(Res.string.mapdl_none_found), style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(12.dp))
        }
    }
}

@Composable
private fun CheckRow(checked: Boolean, title: String, sub: String?, icon: DrawableResource? = null, enabled: Boolean = true, onToggle: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 56.dp).toggleable(value = checked, enabled = enabled, role = Role.Checkbox) { onToggle() }
            .padding(horizontal = 4.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Checkbox(checked = checked, onCheckedChange = null, enabled = enabled, modifier = Modifier.padding(horizontal = 8.dp))
        if (icon != null) { Icon(painterResource(icon), null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(22.dp)); Spacer(Modifier.width(10.dp)) }
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            if (sub != null) Text(sub, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

// ------------------------------------------------------------------ 4. Summary
@Composable
private fun SummaryStep(catalog: KitCatalog, folder: KitFolder?, plan: KitPlan, network: KitNetwork, mapBusy: Boolean) {
    val lang = AppSettings.effectiveLanguage
    val ready = folder as? KitFolder.Ready
    val battery = rememberBattery()
    var notifNeeded by remember { mutableStateOf(KitEngine.notificationPermissionNeeded() != null) }
    val askNotif = rememberNotificationPermissionRequest { notifNeeded = KitEngine.notificationPermissionNeeded() != null }
    Title(stringResource(Res.string.kitui_summary_title))

    val zones = plan.tasks.filter { it.catalogId == "maps_zone" }
    val approx = zones.any { catalog.region(it.key.substringAfter(':')) == null }
    val langs = KitWizard.languages.sorted().joinToString(" + ") { it.uppercase() }
    val libs = plan.tasks.count { it.type != "pmtiles" }
    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            SummaryRow(Res.drawable.ic_drive, stringResource(Res.string.kitui_sum_folder),
                (ready?.name ?: "—") + (ready?.takeIf { it.freeBytes >= 0 }?.let { " · " + stringResource(Res.string.kitui_folder_free, formatBytes(it.freeBytes, lang)) } ?: ""))
            SummaryRow(Res.drawable.ic_package, stringResource(Res.string.kitui_sum_libraries),
                stringResource(profileName(KitWizard.profile)) + (if (libs > 0) " · " + langs + " · " + stringResource(Res.string.kitui_sum_files, libs) else ""))
            SummaryRow(Res.drawable.ic_map, stringResource(Res.string.kitui_sum_zones),
                if (plan.tasks.none { it.type == "pmtiles" }) stringResource(Res.string.kitui_profile_none)
                else zones.joinToString(", ") { it.title }.ifBlank { stringResource(Res.string.kitui_sum_zones_none) })
            val size = formatBytes(plan.estimatedBytes, lang)
            // Before the check the plan does not know what the folder already holds: with packs there, show the
            // whole kit as such and say that only what is missing will be fetched.
            val hasPacks = ready?.hasManifest == true
            SummaryRow(Res.drawable.ic_download, stringResource(if (hasPacks) Res.string.kitui_sum_size_total else Res.string.kitui_sum_size),
                if (approx) stringResource(Res.string.kitui_sum_approx, size) else size, strong = true)
            if (hasPacks) Text(stringResource(Res.string.kitui_sum_size_have), style = MaterialTheme.typography.bodyMedium)
            SummaryRow(Res.drawable.ic_drive, stringResource(Res.string.kitui_sum_drive),
                KitSizes.recommendedDriveGb(plan.estimatedBytes)?.let { stringResource(Res.string.kitui_drive_fit, driveLabel(it)) }
                    ?: stringResource(Res.string.kitui_drive_huge))
            if (ready != null && ready.freeBytes >= 0) {
                if (plan.estimatedBytes <= ready.freeBytes) Chip(stringResource(Res.string.kitui_fits), good = true)
                else Chip(stringResource(Res.string.kitui_not_fits, formatBytes(ready.freeBytes, lang)), warn = true)
            }
            Text(stringResource(Res.string.kitui_sum_time), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }

    if (KitEngine.supported) {
        if (mapBusy) NoteCard(stringResource(Res.string.kitui_busy_map), warning = true)
        if (!network.connected) NoteCard(stringResource(Res.string.kitui_warn_offline_text), warning = true, title = stringResource(Res.string.kitui_warn_offline_title), icon = Res.drawable.ic_wifi)
        else if (network.metered || !network.wifi) MeteredWarning()
        // Charger hint only when it matters: battery under 80 % or a big download (> 2 GB).
        if (battery != null && !battery.charging && (battery.percent < 80 || plan.estimatedBytes > 2_000_000_000L)) NoteCard(
            stringResource(Res.string.kitui_warn_battery_text, "${battery.percent} %"), warning = battery.percent < 50,
            title = stringResource(Res.string.kitui_warn_battery_title), icon = Res.drawable.ic_battery_charging,
        )
        if (notifNeeded) NoteCard(stringResource(Res.string.kitui_notif_text), title = stringResource(Res.string.kitui_notif_title), icon = Res.drawable.ic_bell) {
            OutlinedButton(onClick = askNotif, modifier = Modifier.heightIn(min = 48.dp)) { Text(stringResource(Res.string.kitui_notif_allow)) }
        }
        if (ready?.removable == true) Fat32Note(plan)
    }
    InternetNotice()
}

@Composable
private fun MeteredWarning() {
    // Strong (emergency-coloured border) but not blocking: the user may continue.
    Box(Modifier.border(2.dp, LocalBrand.current.emergency, RoundedCornerShape(14.dp))) {
        NoteCard(stringResource(Res.string.kitui_warn_metered_text), warning = true, title = stringResource(Res.string.kitui_warn_metered_title), icon = Res.drawable.ic_wifi)
    }
}

@Composable
private fun InternetNotice() = NoteCard(stringResource(Res.string.kitui_internet_notice), icon = Res.drawable.ic_globe)

@Composable
private fun SummaryRow(icon: DrawableResource, label: String, value: String, strong: Boolean = false) {
    Row(verticalAlignment = Alignment.Top) {
        Icon(painterResource(icon), null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(22.dp))
        Spacer(Modifier.width(10.dp))
        Column {
            Text(label, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(value, style = if (strong) MaterialTheme.typography.titleLarge else MaterialTheme.typography.bodyLarge,
                fontWeight = if (strong) FontWeight.Bold else null)
        }
    }
}

// ---------------------------------------------------------------------------
// Run: resolving, ready, progress, done, failed
// ---------------------------------------------------------------------------
@Composable
private fun RunView(s: KitState, onOpenKit: () -> Unit) {
    when (s.phase) {
        KitPhase.RESOLVING -> Paged(bottom = { CancelButton() }) {
            Title(stringResource(Res.string.kitui_resolving))
            // Which one and how many (owner, 19 dec 2026: minutes on an indeterminate bar looked frozen).
            val checked = s.files.count { it.path.isNotEmpty() || it.status != KitFileStatus.PENDING }
            val current = s.files.firstOrNull { it.checking }
            if (s.files.isNotEmpty()) {
                Text(
                    stringResource(Res.string.kitui_resolving_count, minOf(checked + 1, s.files.size), s.files.size) +
                        (current?.let { " · " + shownTitle(it.catalogId, it.title) } ?: ""),
                    style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2, overflow = TextOverflow.Ellipsis,
                )
                LinearProgressIndicator(progress = { checked.toFloat() / s.files.size }, modifier = Modifier.fillMaxWidth().height(8.dp).clip(RoundedCornerShape(4.dp)))
            } else LinearProgressIndicator(Modifier.fillMaxWidth().height(8.dp).clip(RoundedCornerShape(4.dp)))
            InternetNotice()
            FileList(s, finished = false)
        }
        KitPhase.READY -> ReadyView(s)
        KitPhase.RUNNING, KitPhase.PAUSED -> ProgressView(s)
        KitPhase.FINISHED -> DoneView(s, onOpenKit)
        KitPhase.FAILED -> FailedView(s)
        KitPhase.IDLE -> {}
    }
}

private fun KitFileState.left(): Long = if (size >= 0) (size - done).coerceAtLeast(0) else 0

@Composable
private fun ReadyView(s: KitState) {
    val lang = AppSettings.effectiveLanguage
    val network = rememberNetwork()
    var confirm by remember { mutableStateOf(false) }
    val pending = s.files.filter { it.status == KitFileStatus.PENDING || it.status == KitFileStatus.FAILED }
    val toDownload = pending.sumOf { it.left() }
    val present = s.files.count { it.status == KitFileStatus.PRESENT }
    val noSpace = s.files.count { it.status == KitFileStatus.NO_SPACE }
    // The kit already has things: only what changed is fetched ("Actualizar kit", F37).
    val summary = KitUpdateSummary.of(s.files)
    val go = { if (network.metered || !network.wifi) confirm = true else KitEngine.start() }
    Paged(bottom = {
        BigButton(
            when {
                pending.isEmpty() -> stringResource(Res.string.kitui_finish)
                summary.isUpdate -> stringResource(Res.string.kitui_update_now, formatBytes(toDownload, lang))
                else -> stringResource(Res.string.kitui_download_now)
            }, onClick = go,
            icon = Res.drawable.ic_download, enabled = network.connected || pending.isEmpty(), modifier = Modifier.fillMaxWidth(),
        )
        TextButton(onClick = { KitWizard.change() }, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) { Text(stringResource(Res.string.kitui_change_choice)) }
    }) {
        Title(stringResource(Res.string.kitui_ready_title))
        Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer), modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                val fg = MaterialTheme.colorScheme.onSecondaryContainer
                if (pending.isEmpty()) Text(stringResource(Res.string.kitui_ready_nothing), style = MaterialTheme.typography.titleMedium, color = fg)
                else Text(stringResource(Res.string.kitui_ready_download, formatBytes(toDownload, lang)), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, color = fg)
                if (present > 0) Text(stringResource(Res.string.kitui_ready_present, present), style = MaterialTheme.typography.bodyLarge, color = fg)
                if (summary.isUpdate && summary.added > 0) Text(stringResource(Res.string.kitui_ready_added, summary.added), style = MaterialTheme.typography.bodyLarge, color = fg)
                if (summary.updates > 0) Text(stringResource(Res.string.kitui_ready_updates, summary.updates), style = MaterialTheme.typography.bodyLarge, color = fg)
                if (s.freeBytes >= 0) Text(stringResource(Res.string.kitui_ready_free, formatBytes(s.freeBytes, lang)), style = MaterialTheme.typography.bodyLarge, color = fg)
            }
        }
        if (noSpace > 0) NoteCard(stringResource(Res.string.kitui_ready_nospace, noSpace), warning = true)
        if (!network.connected) NoteCard(stringResource(Res.string.kitui_warn_offline_text), warning = true, title = stringResource(Res.string.kitui_warn_offline_title), icon = Res.drawable.ic_wifi)
        else if (network.metered || !network.wifi) MeteredWarning()
        FileList(s, finished = false)
    }
    if (confirm) AlertDialog(
        onDismissRequest = { confirm = false },
        icon = { Icon(painterResource(Res.drawable.ic_wifi), null) },
        title = { Text(stringResource(Res.string.kitui_metered_confirm_title)) },
        text = { Text(stringResource(Res.string.kitui_metered_confirm_text, formatBytes(toDownload, lang)), style = MaterialTheme.typography.bodyLarge) },
        confirmButton = { TextButton(onClick = { confirm = false; KitEngine.start() }) { Text(stringResource(Res.string.kitui_download_anyway)) } },
        dismissButton = { Button(onClick = { confirm = false }) { Text(stringResource(Res.string.kitui_wait)) } },
    )
}

@Composable
private fun etaText(seconds: Long): String = when {
    seconds < 60 -> stringResource(Res.string.kitui_eta_less)
    seconds < 3600 -> stringResource(Res.string.kitui_eta_minutes, ((seconds + 59) / 60).toInt())
    else -> stringResource(Res.string.kitui_eta_hours, (seconds / 3600).toInt(), ((seconds % 3600) / 60).toInt())
}

@Composable
private fun ProgressView(s: KitState) {
    val lang = AppSettings.effectiveLanguage
    val network = rememberNetwork()
    val running = s.phase == KitPhase.RUNNING
    Paged(bottom = {
        if (running) BigButton(stringResource(Res.string.kitui_pause), onClick = { KitEngine.pause() }, icon = Res.drawable.ic_pause, modifier = Modifier.fillMaxWidth())
        else BigButton(stringResource(Res.string.kitui_resume), onClick = { KitEngine.start() }, icon = Res.drawable.ic_play, modifier = Modifier.fillMaxWidth())
        CancelButton()
    }) {
        Title(stringResource(Res.string.kitui_progress_title))
        val frac = if (s.totalBytes > 0) s.doneBytes.toFloat() / s.totalBytes else 0f
        Text("${(frac * 100).toInt()} %", style = MaterialTheme.typography.displaySmall, color = MaterialTheme.colorScheme.primary)
        Bar(frac, big = true)
        Text(stringResource(Res.string.kitui_progress_bytes, formatBytes(s.doneBytes, lang), formatBytes(s.totalBytes, lang)), style = MaterialTheme.typography.titleMedium)
        if (running && s.bytesPerSecond > 0) Text(
            s.etaSeconds?.let { stringResource(Res.string.kitui_rate_eta, formatBytes(s.bytesPerSecond, lang), etaText(it)) }
                ?: stringResource(Res.string.kitui_rate, formatBytes(s.bytesPerSecond, lang)),
            style = MaterialTheme.typography.bodyLarge,
        )
        s.files.firstOrNull { it.status == KitFileStatus.DOWNLOADING || it.status == KitFileStatus.VERIFYING }?.let {
            if (running) Text(stringResource(Res.string.kitui_now, shownTitle(it.catalogId, it.title)), style = MaterialTheme.typography.bodyLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
        if (!running) when (s.pauseReason) {
            KitPauseReason.NO_NETWORK -> NoteCard(stringResource(Res.string.kitui_paused_network), warning = true, icon = Res.drawable.ic_wifi)
            KitPauseReason.TIME_LIMIT -> NoteCard(stringResource(Res.string.kitui_paused_time), warning = true, icon = Res.drawable.ic_clock)
            KitPauseReason.ERROR -> ErrorNote(s.message, after = stringResource(Res.string.kitui_paused_error))
            else -> NoteCard(stringResource(Res.string.kitui_paused_user), icon = Res.drawable.ic_pause)
        }
        if (running && network.connected && (network.metered || !network.wifi)) MeteredWarning()
        if (running) Body(stringResource(Res.string.kitui_leave_note), muted = true)
        Row(
            Modifier.fillMaxWidth().heightIn(min = 48.dp).clip(RoundedCornerShape(10.dp))
                .toggleable(value = KitWizard.keepScreen, role = Role.Switch) { KitWizard.keepScreen = it }.padding(horizontal = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(stringResource(Res.string.kitui_keep_screen), style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
            Switch(checked = KitWizard.keepScreen, onCheckedChange = null)
        }
        FileList(s, finished = false)
    }
}

@Composable
private fun CancelButton() {
    var ask by remember { mutableStateOf(false) }
    TextButton(onClick = { ask = true }, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
        Icon(painterResource(Res.drawable.ic_stop), null, modifier = Modifier.size(18.dp)); Spacer(Modifier.width(6.dp))
        Text(stringResource(Res.string.kitui_cancel))
    }
    if (ask) AlertDialog(
        onDismissRequest = { ask = false },
        title = { Text(stringResource(Res.string.kitui_cancel_title)) },
        text = { Text(stringResource(Res.string.kitui_cancel_text), style = MaterialTheme.typography.bodyLarge) },
        confirmButton = { TextButton(onClick = { ask = false; KitWizard.cancel() }) { Text(stringResource(Res.string.kitui_cancel_yes)) } },
        dismissButton = { Button(onClick = { ask = false }) { Text(stringResource(Res.string.kitui_cancel_no)) } },
    )
}

@Composable
private fun DoneView(s: KitState, onOpenKit: () -> Unit) {
    val folderName by produceState("") { value = (KitEngine.folder() as? KitFolder.Ready)?.name ?: DriveState.folderName }
    val done = s.files.count { it.status == KitFileStatus.DONE }
    val present = s.files.count { it.status == KitFileStatus.PRESENT }
    val problems = s.files.count { it.status in setOf(KitFileStatus.FAILED, KitFileStatus.UNRESOLVED, KitFileStatus.NO_SPACE) }
    val retriable = s.files.any { it.status == KitFileStatus.FAILED || it.status == KitFileStatus.UNRESOLVED }
    Paged(bottom = {
        BigButton(stringResource(Res.string.kitui_open_kit), onClick = { KitWizard.finish(); onOpenKit() }, icon = Res.drawable.ic_drive, modifier = Modifier.fillMaxWidth())
        if (retriable) OutlinedButton(onClick = { KitWizard.retry() }, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
            Icon(painterResource(Res.drawable.ic_refresh), null, modifier = Modifier.size(18.dp)); Spacer(Modifier.width(6.dp))
            Text(stringResource(Res.string.kitui_retry_failed))
        }
    }) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(painterResource(Res.drawable.ic_check_circle), null, tint = LocalBrand.current.success, modifier = Modifier.size(48.dp))
            Spacer(Modifier.width(12.dp))
            Text(stringResource(Res.string.kitui_done_title), style = MaterialTheme.typography.headlineMedium)
        }
        Body(stringResource(Res.string.kitui_done_text, done, present, folderName.ifBlank { "OffArk" }))
        if (problems > 0) NoteCard(stringResource(Res.string.kitui_done_problems, problems), warning = true)
        NoteCard(stringResource(Res.string.kitui_done_manifest), icon = Res.drawable.ic_checklist)
        // "missing for profile" follows from the user's own choice (languages, unticked items): not worth a warning here.
        val warnings = s.warnings.filterNot { it.startsWith("missing for profile") || "needs exFAT" in it } // the file is already stored: it did fit
        if (warnings.isNotEmpty()) Text(warnings.joinToString("\n") { "· $it" }, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        FileList(s, finished = true)
    }
}

@Composable
private fun FailedView(s: KitState) {
    val plain = when {
        s.pauseReason == KitPauseReason.NO_NETWORK -> stringResource(Res.string.kitui_failed_network)
        "write access" in s.message -> stringResource(Res.string.kitui_failed_folder)
        else -> null
    }
    Paged(bottom = {
        BigButton(stringResource(Res.string.kitui_retry), onClick = { KitWizard.retry() }, icon = Res.drawable.ic_refresh, modifier = Modifier.fillMaxWidth())
        TextButton(onClick = { KitWizard.change() }, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) { Text(stringResource(Res.string.kitui_back)) }
    }) {
        Title(stringResource(Res.string.kitui_failed_title))
        ErrorNote(s.message, plain = plain, after = if (plain == null) stringResource(Res.string.kitui_failed_other) else null)
    }
}

// ------------------------------------------------------------------ file list
@Composable
private fun FileList(s: KitState, finished: Boolean) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp), modifier = Modifier.animateContentSize()) {
        HorizontalDivider()
        for (f in s.files) FileRow(f, finished, running = s.phase == KitPhase.RUNNING || s.phase == KitPhase.RESOLVING)
        for (u in s.unsupported) Row(Modifier.fillMaxWidth().heightIn(min = 56.dp).padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(painterResource(Res.drawable.ic_map), null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(24.dp))
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(shownTitle(u.catalogId, u.title), style = MaterialTheme.typography.bodyLarge)
                Text(
                    stringResource(
                        when {
                            u.catalogId.contains("osmand") || u.reason == KitUnsupported.OBF -> Res.string.kitui_unsupported_obf
                            u.reason == KitUnsupported.NOT_YET -> Res.string.kitui_unsupported_not_yet
                            else -> Res.string.kitui_unsupported_no_source
                        },
                    ),
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Chip(stringResource(Res.string.kitui_st_unsupported))
        }
    }
}

private fun statusText(st: KitFileStatus): StringResource = when (st) {
    KitFileStatus.PENDING -> Res.string.kitui_st_pending
    KitFileStatus.PRESENT -> Res.string.kitui_st_present
    KitFileStatus.DOWNLOADING -> Res.string.kitui_st_downloading
    KitFileStatus.VERIFYING -> Res.string.kitui_st_verifying
    KitFileStatus.DONE -> Res.string.kitui_st_done
    KitFileStatus.NO_SPACE -> Res.string.kitui_st_nospace
    KitFileStatus.UNRESOLVED -> Res.string.kitui_st_unresolved
    KitFileStatus.FAILED -> Res.string.kitui_st_failed
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun FileRow(f: KitFileState, finished: Boolean, running: Boolean) {
    val lang = AppSettings.effectiveLanguage
    val inFlight = f.status == KitFileStatus.DOWNLOADING || f.status == KitFileStatus.VERIFYING
    Column(Modifier.fillMaxWidth().heightIn(min = 56.dp).padding(vertical = 6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(painterResource(typeIcon(f.type)), null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(24.dp))
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(shownTitle(f.catalogId, f.title), style = MaterialTheme.typography.bodyLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
                val size = when {
                    inFlight && f.size > 0 -> "${formatBytes(f.done, lang)} / ${formatBytes(f.size, lang)}"
                    f.size >= 0 -> formatBytes(f.size, lang)
                    else -> null
                }
                val meta = listOfNotNull(size, f.version.takeIf { it.isNotBlank() },
                    if (f.license == null) stringResource(Res.string.kitui_license_unchecked) else null).joinToString(" · ")
                if (meta.isNotBlank()) Text(meta, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Spacer(Modifier.width(8.dp))
            val good = f.status == KitFileStatus.DONE || f.status == KitFileStatus.PRESENT
            val bad = f.status == KitFileStatus.FAILED || f.status == KitFileStatus.NO_SPACE || f.status == KitFileStatus.UNRESOLVED
            Chip(
                when {
                    inFlight && !running -> stringResource(Res.string.kitui_st_paused)
                    f.checking -> stringResource(Res.string.kitui_st_checking)
                    f.status == KitFileStatus.PENDING && f.update -> stringResource(Res.string.kitui_st_update)
                    else -> stringResource(statusText(f.status))
                }, good = good, warn = bad,
            )
        }
        if (inFlight && f.size > 0) Bar(f.done.toFloat() / f.size)
        if (f.status == KitFileStatus.DONE && (f.verified || f.signerVerified)) FlowRow(Modifier.padding(start = 36.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            if (f.verified) Tag(stringResource(Res.string.kitui_verified))
            if (f.signerVerified) Tag(stringResource(Res.string.kitui_signer_verified))
        }
        // Said plainly (F37): where it came from when it was not the main source, copies thrown away, no checksum.
        val notes = listOfNotNull(
            f.source.takeIf { it.isNotBlank() && (inFlight || f.status == KitFileStatus.DONE) }?.let { stringResource(Res.string.kitui_from_mirror, it) },
            f.rejected.takeIf { it > 0 }?.let { stringResource(Res.string.kitui_rejected, it) },
            stringResource(Res.string.kitui_unverified).takeIf {
                f.status == KitFileStatus.DONE && !f.verified && !f.signerVerified && f.type != "pmtiles" && f.catalogId != "offark_apk"
            },
        )
        if (notes.isNotEmpty()) Text(notes.joinToString(" · "), style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(start = 36.dp))
        if (f.status == KitFileStatus.FAILED || f.status == KitFileStatus.UNRESOLVED) {
            val msg = when {
                "exFAT" in f.message -> stringResource(Res.string.kitui_err_exfat)
                f.message.startsWith("SHA-256") -> stringResource(Res.string.kitui_err_hash)
                f.message.startsWith("signature") -> stringResource(Res.string.kitui_err_signer)
                UserErrors.kind(f.message) != ErrorKind.OTHER -> stringResource(Res.string.kitui_err_generic) + " " + plainError(f.message)
                else -> stringResource(Res.string.kitui_err_generic)
            }
            Row(Modifier.padding(start = 36.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(msg, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error)
                    MoreInfo(f.message)
                }
                if (finished) TextButton(onClick = { KitWizard.retry() }, modifier = Modifier.heightIn(min = 48.dp)) { Text(stringResource(Res.string.kitui_retry)) }
            }
        }
    }
}

@Composable
private fun Bar(value: Float, big: Boolean = false) {
    LinearProgressIndicator(
        progress = { value.coerceIn(0f, 1f) },
        modifier = Modifier.fillMaxWidth().height(if (big) 12.dp else 6.dp).clip(RoundedCornerShape(6.dp)),
    )
}

@Composable
private fun Chip(text: String, good: Boolean = false, warn: Boolean = false) {
    val cs = MaterialTheme.colorScheme
    val (bg, fg) = when {
        warn -> cs.tertiaryContainer to cs.onTertiaryContainer
        good -> cs.primaryContainer to cs.onPrimaryContainer
        else -> cs.surfaceVariant to cs.onSurfaceVariant
    }
    Text(
        text, style = MaterialTheme.typography.labelMedium, color = fg,
        modifier = Modifier.clip(RoundedCornerShape(6.dp)).background(bg).padding(horizontal = 8.dp, vertical = 3.dp),
    )
}

@Composable
private fun Tag(text: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(painterResource(Res.drawable.ic_shield_check), null, tint = LocalBrand.current.success, modifier = Modifier.size(16.dp))
        Spacer(Modifier.width(4.dp))
        Text(text, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
