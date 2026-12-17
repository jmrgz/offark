package org.offark.app.ui

import org.offark.app.tools.Device
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsTopHeight
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.material3.TextButton
import androidx.compose.material3.AlertDialog
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.min
import androidx.compose.ui.unit.sp
import org.jetbrains.compose.resources.DrawableResource
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource
import org.offark.app.data.AppSettings
import org.offark.app.data.DriveManifest
import org.offark.app.data.DriveState
import org.offark.app.data.Guide
import org.offark.app.data.GuideBlock
import org.offark.app.data.GuideBlocks
import org.offark.app.data.Kit
import org.offark.app.data.KitState
import org.offark.app.data.Library
import org.offark.app.data.MedicalCardData
import org.offark.app.data.PlanStore
import org.offark.app.data.ReadingHistory
import org.offark.app.data.Readiness
import org.offark.app.data.ReadyStep
import org.offark.app.data.ThemePref
import org.offark.app.data.formatBytes
import org.offark.app.generated.resources.*
import org.offark.app.kit.KitEngine
import org.offark.app.kit.KitPhase
import org.offark.app.maps.BUILTIN_WORLD_MAXZOOM
import org.offark.app.maps.MapFlavor
import org.offark.app.maps.MapPreview
import org.offark.app.maps.MapStore
import org.offark.app.maps.MapStyle
import org.offark.app.maps.MapZone
import org.offark.app.maps.MapZones
import org.offark.app.maps.OverlayColors
import org.offark.app.maps.StyleZone
import org.offark.app.platform.formatDateTime
import org.offark.app.platform.todayEpochDay
import org.offark.app.tools.algo.Coords
import org.offark.app.tools.ui.ToolId
import kotlin.math.ln
import org.offark.app.kit.KitState as KitRunState

private val Pad = 16.dp
private val Gap = 12.dp

/** Tools of the Home row, in order, with their short label and accent. "Más" (all tools) goes last. */
private data class HomeTool(val id: ToolId, val label: StringResource, val hue: Hue)

private val HomeTools: List<HomeTool> = listOf(
    HomeTool(ToolId.FLASHLIGHT, Res.string.home_tool_flashlight, Hues.amber),
    HomeTool(ToolId.SIGNALS, Res.string.home_tool_sos, Hues.red),
    HomeTool(ToolId.CPR, Res.string.home_tool_cpr, Hues.red),
    HomeTool(ToolId.COMPASS, Res.string.home_tool_compass, Hues.teal),
    HomeTool(ToolId.GPS, Res.string.home_tool_gps, Hues.blue),
    HomeTool(ToolId.WHISTLE, Res.string.home_tool_whistle, Hues.violet),
    HomeTool(ToolId.WHITEBOARD, Res.string.home_tool_whiteboard, Hues.slate),
    HomeTool(ToolId.TIMERS, Res.string.home_tool_timer, Hues.green),
    HomeTool(ToolId.PHRASES, Res.string.home_tool_phrases, Hues.berry),
    HomeTool(ToolId.PICTOS, Res.string.home_tool_pictos, Hues.terracotta),
)

/** Name of a guide block (data/GuideBlocks.kt) — string resources in values/home.xml (+ values-es). */
fun blockName(id: String): StringResource = when (id) {
    "emergencias" -> Res.string.block_emergencias
    "salud" -> Res.string.block_salud
    "agua_comida" -> Res.string.block_agua_comida
    "refugio" -> Res.string.block_refugio
    "comunicar" -> Res.string.block_comunicar
    "largo_plazo" -> Res.string.block_largo_plazo
    else -> Res.string.block_prepararse
}

private fun blockOfCategory(category: String): GuideBlock =
    GuideBlocks.all.firstOrNull { category in it.categories } ?: GuideBlocks.all.last()

// ---------------------------------------------------------------------------
// Home v3 (H2, docs/BACKLOG.md): brand header with search · "Tu preparación" · tools · continue reading ·
// mini map + Mi plan / Ficha médica · 7 coloured guide blocks · tip of the day. Static: no animations.
// ---------------------------------------------------------------------------
@Composable
fun HomeScreen(library: Library, nav: AppNav, onOpenTools: () -> Unit) {
    val blocks = remember(library) { GuideBlocks.all.map { it to GuideBlocks.guideCount(it, library) } }
    val tip = remember(library) { library.tipOfTheDay(todayEpochDay()) }
    val kitRun by KitEngine.state.collectAsState()
    LaunchedEffect(Unit) { if (!MapZones.loaded) MapZones.reload() }
    LaunchedEffect(library) { ReadingHistory.current(library) } // forgets a guide that no longer exists
    val planGuide = remember(library) { library.myPlanGuide() }
    val readiness = Readiness.compute(
        kitReady = Kit.state == KitState.READY,
        filledForms = PlanStore.updated.keys.toSet(),
        planFormId = planGuide?.id,
        zonesInstalled = MapZones.zones.size,
    )
    val lastGuide = ReadingHistory.lastGuide?.let { library.guide(it) }
    val header = headerColors()

    fun openStep(step: ReadyStep) {
        val done = readiness.isDone(step)
        when (step) {
            ReadyStep.KIT -> if (done) nav.openUsb() else nav.openKitPrep()
            ReadyStep.MEDICAL -> if (done) nav.openMedicalCard()
                else library.guide(MedicalCardData.HEALTH_PLAN)?.let { nav.openGuide(it.id) } ?: nav.openMedicalCard()
            ReadyStep.PLAN -> planGuide?.let { nav.openGuide(it.id) }
            ReadyStep.CONTACTS -> library.guide(MedicalCardData.CONTACTS_PLAN)?.let { nav.openGuide(it.id) } ?: nav.openMedicalCard()
            ReadyStep.MAP -> if (done) nav.openMap() else nav.openTool("tool:mapa?v=zonas")
        }
    }

    Column(Modifier.fillMaxSize()) {
        // The status bar sits on the header colour (edge to edge), also while the list scrolls under it.
        Box(Modifier.fillMaxWidth().windowInsetsTopHeight(WindowInsets.statusBars).background(header.bg))
        BoxWithConstraints(Modifier.fillMaxSize()) {
            val inner = min(maxWidth, MaxContentWidth) - Pad * 2
            val cols = ((inner + Gap) / (150.dp + Gap)).toInt().coerceIn(2, 4)
            LazyColumn(
                contentPadding = PaddingValues(bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(20.dp),
                modifier = Modifier.fillMaxSize(),
            ) {
                item(key = "header") {
                    HomeHeader(header, onSettings = { nav.openSettings() }, onSearch = { nav.openSearch() }, onAsk = { nav.openAsk() })
                }
                // Home v4 (21 nov 2026, owner): tools → map → guides → packs; preparation and the rest compact below.
                item(key = "tools") {
                    Section(padded = false) { ToolsRow(onTool = { nav.openTool("tool:" + it.slug) }, onMore = onOpenTools) }
                }
                item(key = "mine") {
                    Section {
                        Row(Modifier.fillMaxWidth().height(184.dp), horizontalArrangement = Arrangement.spacedBy(Gap)) {
                            MiniMapCard(Modifier.weight(1f).fillMaxHeight()) { nav.openMap() }
                            // Home v4: messages beside the map (useful); Mi plan / Ficha médica go to "Tu preparación".
                            org.offark.app.messages.ui.MeshHomeTile(
                                Modifier.weight(1f).fillMaxHeight(),
                                onOpen = { nav.openTool("tool:mensajes") },
                                onActivate = { nav.openTool("tool:mensajes?v=mesh-intro") },
                            )
                        }
                    }
                }
                // The sentinel (owner, 17 dec 2026): its own card under the map and messages (Android: it needs the sensors)
                if (Device.isAndroid) item(key = "sentinel") {
                    Section { org.offark.app.sentinel.ui.SentinelFeatureCard(onClick = { nav.openTool("tool:centinela") }) }
                }
                if (lastGuide != null) item(key = "continue") {
                    Section { ContinueCard(lastGuide, library) { nav.openGuide(lastGuide.id) } }
                }
                item(key = "guides-title") { Section { HomeSectionTitle(stringResource(Res.string.home_guides)) } }
                // Outages (owner, 1 dec 2026): what people search the internet for when the internet is gone.
                // First thing under "Guías", below the map and messages (owner, 1 dec 2026).
                library.guide(OUTAGES_GUIDE)?.let { g ->
                    item(key = "outages") { Section { OutagesCard { nav.openGuide(g.id) } } }
                }
                blocks.chunked(cols).forEachIndexed { i, row ->
                    item(key = "blocks-$i") {
                        Section {
                            Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(Gap)) {
                                row.forEach { (block, count) ->
                                    BlockTile(block, count, library, Modifier.weight(1f).fillMaxHeight()) { nav.openBlock(block.id) }
                                }
                                repeat(cols - row.size) { Spacer(Modifier.weight(1f)) }
                            }
                        }
                    }
                }
                item(key = "packs") {
                    Section {
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Column {
                                HomeSectionTitle(stringResource(Res.string.packs_title))
                                Text(stringResource(Res.string.packs_sub), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            PacksSection(nav)
                        }
                    }
                }
                item(key = "ready") {
                    Section {
                        ReadinessCard(readiness, kitLine = { KitStatusLine(kitRun, nav) }, onStep = ::openStep)
                    }
                }
                if (tip != null) item(key = "tip") {
                    Section { TipCard(tip.text) { nav.openTips(null) } }
                }
            }
        }
    }
}

/** Full-width row whose content is centred and limited to [MaxContentWidth] (tablets, browser preview). */
@Composable
private fun Section(padded: Boolean = true, content: @Composable () -> Unit) {
    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.TopCenter) {
        Box(Modifier.widthIn(max = MaxContentWidth).fillMaxWidth().then(if (padded) Modifier.padding(horizontal = Pad) else Modifier)) {
            content()
        }
    }
}

@Composable
private fun HomeSectionTitle(text: String, modifier: Modifier = Modifier) =
    Text(text, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface, modifier = modifier)

// ---------------------------------------------------------------------------
// Header: logo + wordmark, moon (Noche roja) and gear, slogan, search field
// ---------------------------------------------------------------------------
@Composable
private fun HomeHeader(c: HeaderColors, onSettings: () -> Unit, onSearch: () -> Unit, onAsk: () -> Unit) {
    val night = AppSettings.theme == ThemePref.NIGHT
    val systemDark = isSystemInDarkTheme()
    var showNightInfo by remember { mutableStateOf(false) }
    if (showNightInfo) AlertDialog(
        onDismissRequest = { showNightInfo = false },
        title = { Text(stringResource(Res.string.home_night_info_title)) },
        text = { Text(stringResource(Res.string.home_night_info_text)) },
        confirmButton = { TextButton(onClick = { showNightInfo = false }) { Text(stringResource(Res.string.home_night_info_ok)) } },
    )
    Box(
        Modifier.fillMaxWidth()
            .clip(RoundedCornerShape(bottomStart = 28.dp, bottomEnd = 28.dp))
            .background(c.bg),
    ) {
        Section {
            Column(Modifier.padding(top = 6.dp, bottom = 22.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                    Box(Modifier.size(44.dp).clip(CircleShape).background(c.badge), contentAlignment = Alignment.Center) {
                        Image(logoSymbol(c.flame, c.hull), contentDescription = stringResource(Res.string.home_logo_desc), modifier = Modifier.size(34.dp))
                    }
                    Spacer(Modifier.width(10.dp))
                    Text(
                        buildAnnotatedString {
                            withStyle(SpanStyle(color = c.text)) { append("Off") }
                            withStyle(SpanStyle(color = c.accent)) { append("Ark") }
                        },
                        style = MaterialTheme.typography.headlineMedium, fontSize = 28.sp,
                        modifier = Modifier.weight(1f),
                    )
                    IconButton(
                        onClick = { if (AppSettings.cycleTheme(systemDark) && AppSettings.takeNightExplanation()) showNightInfo = true },
                        colors = IconButtonDefaults.iconButtonColors(
                            containerColor = if (night) c.activeButton else Color.Transparent, contentColor = c.text,
                        ),
                        modifier = Modifier.size(48.dp),
                    ) {
                        Icon(
                            painterResource(Res.drawable.ic_moon),
                            contentDescription = stringResource(Res.string.home_theme_cycle),
                            modifier = Modifier.size(24.dp),
                        )
                    }
                    Spacer(Modifier.width(4.dp))
                    IconButton(
                        onClick = onSettings, modifier = Modifier.size(48.dp),
                        colors = IconButtonDefaults.iconButtonColors(contentColor = c.text),
                    ) {
                        Icon(painterResource(Res.drawable.ic_settings), contentDescription = stringResource(Res.string.tab_settings), modifier = Modifier.size(24.dp))
                    }
                }
                Text(
                    stringResource(Res.string.tagline),
                    style = MaterialTheme.typography.bodyLarge, color = c.muted,
                    modifier = Modifier.padding(start = 2.dp, top = 6.dp, bottom = 16.dp),
                )
                SearchLauncher(c, onSearch, onAsk)
            }
        }
    }
}

/**
 * Looks like a search field; a tap opens the Search screen, which focuses its field at once.
 * The "Preguntar" pill at its end opens "Pregunta a OffArk" (F18) instead.
 */
@Composable
private fun SearchLauncher(c: HeaderColors, onClick: () -> Unit, onAsk: () -> Unit) {
    val shape = RoundedCornerShape(28.dp)
    Surface(
        onClick = onClick, shape = shape, color = c.field,
        modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp).border(1.dp, c.fieldBorder, shape),
    ) {
        Row(Modifier.padding(horizontal = 18.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(painterResource(Res.drawable.ic_search), null, tint = c.fieldText, modifier = Modifier.size(24.dp))
            Spacer(Modifier.width(12.dp))
            Text(
                stringResource(Res.string.home_search),
                style = MaterialTheme.typography.bodyLarge, fontSize = 18.sp,
                color = c.fieldText, maxLines = 1, overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            Surface(
                onClick = onAsk, shape = RoundedCornerShape(20.dp), color = c.bg,
                modifier = Modifier.heightIn(min = 40.dp),
            ) {
                Row(Modifier.padding(horizontal = 12.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(painterResource(Res.drawable.ic_tip), null, tint = c.text, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(stringResource(Res.string.ia_home_ask), color = c.text, style = MaterialTheme.typography.labelLarge, maxLines = 1)
                }
            }
        }
    }
}

// ---------------------------------------------------------------------------
// "Tu preparación": n/5 dots + one chip per step; the Mi kit status line at the bottom
// ---------------------------------------------------------------------------
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ReadinessCard(r: Readiness, kitLine: @Composable () -> Unit, onStep: (ReadyStep) -> Unit) {
    val cs = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(20.dp)
    // Home v4: one compact line; the step chips show on tap.
    var expanded by rememberSaveable { mutableStateOf(false) }
    val toggle = stringResource(if (expanded) Res.string.ready_hide_steps else Res.string.ready_show_steps)
    Card(
        shape = shape,
        colors = CardDefaults.cardColors(containerColor = if (r.complete) cs.primaryContainer else cs.surfaceContainer),
        modifier = Modifier.fillMaxWidth().border(1.dp, cs.outlineVariant, shape),
    ) {
        Column(Modifier.padding(horizontal = 16.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.clickable(onClickLabel = toggle, role = Role.Button) { expanded = !expanded },
            ) {
                Box(
                    Modifier.size(44.dp).clip(CircleShape).background(if (r.complete) cs.surfaceContainer else cs.primaryContainer),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(painterResource(Res.drawable.ic_shield_check), null, tint = cs.primary, modifier = Modifier.size(26.dp))
                }
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        stringResource(if (r.complete) Res.string.ready_done_title else Res.string.ready_title),
                        style = MaterialTheme.typography.titleMedium,
                    )
                    val left = r.total - r.count
                    Text(
                        when {
                            r.complete -> stringResource(Res.string.ready_done_text)
                            r.count == 0 -> stringResource(Res.string.ready_hint_start)
                            else -> pluralStringResource(Res.plurals.ready_hint_left, left, left)
                        },
                        style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant,
                    )
                }
                Spacer(Modifier.width(8.dp))
                val desc = stringResource(Res.string.ready_count_desc, r.count, r.total)
                Column(horizontalAlignment = Alignment.End, modifier = Modifier.clearAndSetSemantics { contentDescription = desc }) {
                    Dots(r.count, r.total)
                    Spacer(Modifier.height(4.dp))
                    Text("${r.count}/${r.total}", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold, color = cs.primary)
                }
            }
            // Collapsed: only what is already filled in (Ficha médica, Mi plan) as quick access.
            val shown = if (expanded) ReadyStep.entries
                else ReadyStep.entries.filter { r.isDone(it) && (it == ReadyStep.MEDICAL || it == ReadyStep.PLAN) }
            if (shown.isNotEmpty()) FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                shown.forEach { step -> StepChip(step, r.isDone(step), onTint = r.complete) { onStep(step) } }
            }
            kitLine()
        }
    }
}

@Composable
private fun Dots(done: Int, total: Int) {
    val cs = MaterialTheme.colorScheme
    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        repeat(total) { i ->
            val on = i < done
            Box(
                Modifier.size(10.dp).clip(CircleShape)
                    .background(if (on) cs.primary else Color.Transparent)
                    .border(1.5.dp, if (on) cs.primary else cs.outline, CircleShape),
            )
        }
    }
}

private fun stepLabel(step: ReadyStep): StringResource = when (step) {
    ReadyStep.KIT -> Res.string.ready_kit
    ReadyStep.MEDICAL -> Res.string.ready_medical
    ReadyStep.PLAN -> Res.string.ready_plan
    ReadyStep.CONTACTS -> Res.string.ready_contacts
    ReadyStep.MAP -> Res.string.ready_map
}

@Composable
private fun StepChip(step: ReadyStep, done: Boolean, onTint: Boolean, onClick: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    val label = stringResource(stepLabel(step))
    val desc = stringResource(if (done) Res.string.ready_item_done else Res.string.ready_item_todo, label)
    val shape = RoundedCornerShape(24.dp)
    Row(
        Modifier.heightIn(min = 48.dp).clip(shape)
            // On the "¡Preparado!" card (already tinted) done chips use the plain surface so they stay visible.
            .background(if (done && !onTint) cs.primaryContainer else cs.surfaceContainer)
            .border(1.dp, if (done) (if (onTint) cs.outlineVariant else cs.primaryContainer) else cs.outline, shape)
            .clickable(role = Role.Button, onClick = onClick)
            .clearAndSetSemantics { contentDescription = desc; role = Role.Button }
            .padding(start = 10.dp, end = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            painterResource(if (done) Res.drawable.ic_check_circle else Res.drawable.ic_plus), null,
            tint = cs.primary, modifier = Modifier.size(20.dp),
        )
        Spacer(Modifier.width(6.dp))
        Text(label, style = MaterialTheme.typography.labelLarge, color = cs.onSurface)
    }
}

/**
 * Mi kit status, one quiet line inside "Tu preparación" (replaces Home v2's separate kit card):
 * "Preparando Mi kit · 45 %" / "Mi kit en pausa · 4 %" while a preparation exists, "Kit listo · 1,2 GB · revisado
 * hace 2 meses" once prepared ("Revisa tu kit · …" after [Kit.STALE_MONTHS]). Nothing while not prepared:
 * the pending "Mi kit" chip says it.
 */
@Composable
private fun KitStatusLine(run: KitRunState, nav: AppNav) {
    if (run.phase != KitPhase.IDLE && run.phase != KitPhase.FINISHED) {
        val pct = if (run.totalBytes > 0) "${(run.doneBytes * 100 / run.totalBytes).coerceIn(0, 100)} %" else "…"
        val text = when (run.phase) {
            KitPhase.PAUSED -> stringResource(Res.string.kitui_paused_line, pct)
            KitPhase.READY -> stringResource(Res.string.kitui_ready_line)
            KitPhase.FAILED -> stringResource(Res.string.kitui_failed_title)
            else -> stringResource(Res.string.kitui_running_line, pct)
        }
        val progress = if ((run.phase == KitPhase.RUNNING || run.phase == KitPhase.PAUSED) && run.totalBytes > 0)
            run.doneBytes.toFloat() / run.totalBytes else null
        StatusLine(Res.drawable.ic_download, text, MaterialTheme.colorScheme.primary, progress) { nav.openKitPrep() }
        return
    }
    if (Kit.state != KitState.READY) return
    val m: DriveManifest = DriveState.manifest ?: return
    val months = remember(m) { Kit.ageMonths(m.generated, todayEpochDay()) }
    val stale = months != null && months >= Kit.STALE_MONTHS
    val age = when {
        months == null -> null
        months == 0 -> stringResource(Res.string.kit_checked_recent)
        else -> pluralStringResource(Res.plurals.kit_checked_months, months, months)
    }
    val size = formatBytes(m.totalBytes, AppSettings.effectiveLanguage)
    val text = when {
        stale -> stringResource(Res.string.kit_review) + " · " + listOfNotNull(size, age).joinToString(" · ")
        age != null -> stringResource(Res.string.kit_ready, size, age)
        else -> stringResource(Res.string.kit_ready, size, "").removeSuffix(" · ")
    }
    StatusLine(
        if (stale) Res.drawable.ic_alert else Res.drawable.ic_check_circle, text,
        if (stale) LocalBrand.current.accentText else MaterialTheme.colorScheme.primary, null, bold = stale,
    ) { nav.openUsb() }
}

@Composable
private fun StatusLine(icon: DrawableResource, text: String, tint: Color, progress: Float?, bold: Boolean = false, onClick: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(cs.surfaceContainerHigh)
            .clickable(role = Role.Button, onClick = onClick).heightIn(min = 48.dp).padding(horizontal = 12.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(painterResource(icon), null, tint = tint, modifier = Modifier.size(20.dp))
            Spacer(Modifier.width(8.dp))
            Text(
                text, style = MaterialTheme.typography.bodyMedium, fontWeight = if (bold) FontWeight.Bold else null,
                color = if (bold) tint else cs.onSurface, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f),
            )
            Icon(painterResource(Res.drawable.ic_chevron), null, tint = cs.onSurfaceVariant, modifier = Modifier.size(20.dp))
        }
        // Determinate bar only (no endless animation): it moves when the download reports progress.
        if (progress != null) LinearProgressIndicator(
            progress = { progress.coerceIn(0f, 1f) },
            modifier = Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(3.dp)),
            drawStopIndicator = {},
        )
    }
}

// ---------------------------------------------------------------------------
// Tools: coloured rounded tiles, one horizontally scrollable row
// ---------------------------------------------------------------------------
@Composable
private fun ToolsRow(onTool: (ToolId) -> Unit, onMore: () -> Unit) {
    LazyRow(
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        contentPadding = PaddingValues(horizontal = Pad - 4.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        items(HomeTools, key = { it.id.slug }) { t ->
            ToolTile(t.id.icon, stringResource(t.label), t.hue, emergency = t.hue == Hues.red) { onTool(t.id) }
        }
        item(key = "more") { ToolTile(Res.drawable.ic_grid, stringResource(Res.string.home_tools_more), null, false, onMore) }
    }
}

@Composable
private fun ToolTile(icon: DrawableResource, label: String, hue: Hue?, emergency: Boolean, onClick: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    val theme = LocalAppTheme.current
    val (bg, fg) = when {
        hue == null -> cs.surfaceContainerHigh to cs.onSurface
        theme == AppTheme.NIGHT -> if (emergency) LocalBrand.current.emergency to LocalBrand.current.onEmergency else cs.surfaceContainerHigh to cs.primary
        theme == AppTheme.LIGHT -> hue.lightStrong to Color.White
        else -> hue.darkSoft to hue.darkStrong
    }
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier.width(78.dp).clip(RoundedCornerShape(14.dp))
            .clickable(role = Role.Button, onClickLabel = label, onClick = onClick).padding(vertical = 4.dp),
    ) {
        Box(Modifier.size(60.dp).clip(RoundedCornerShape(18.dp)).background(bg), contentAlignment = Alignment.Center) {
            Icon(painterResource(icon), null, tint = fg, modifier = Modifier.size(28.dp))
        }
        Spacer(Modifier.height(6.dp))
        // One word ("Temporizador", or any word with a large font) never breaks in the middle: it
        // stays on one line and shrinks to fit. Labels with spaces may wrap to two lines.
        val oneWord = ' ' !in label.trim()
        val style = MaterialTheme.typography.labelLarge
        Text(
            label, style = style, textAlign = TextAlign.Center,
            maxLines = if (oneWord) 1 else 2, overflow = if (oneWord) TextOverflow.Clip else TextOverflow.Ellipsis,
            autoSize = if (oneWord) TextAutoSize.StepBased(minFontSize = 9.sp, maxFontSize = style.fontSize) else null,
        )
    }
}

// ---------------------------------------------------------------------------
// Continue reading
// ---------------------------------------------------------------------------
@Composable
private fun ContinueCard(guide: Guide, library: Library, onClick: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    val hue = blockHue(blockOfCategory(guide.category).id).colors()
    val shape = RoundedCornerShape(20.dp)
    Card(
        onClick = onClick, shape = shape,
        colors = CardDefaults.cardColors(containerColor = cs.surfaceContainer),
        modifier = Modifier.fillMaxWidth().heightIn(min = 72.dp).border(1.dp, cs.outlineVariant, shape),
    ) {
        Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(48.dp).clip(RoundedCornerShape(14.dp)).background(hue.soft), contentAlignment = Alignment.Center) {
                Icon(painterResource(Res.drawable.ic_book), null, tint = hue.strong, modifier = Modifier.size(26.dp))
            }
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text(stringResource(Res.string.home_continue), style = MaterialTheme.typography.labelMedium, color = cs.onSurfaceVariant)
                Text(guide.title, style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                library.category(guide.category)?.let {
                    Text(it.name, style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
            Icon(painterResource(Res.drawable.ic_chevron), null, tint = cs.onSurfaceVariant)
        }
    }
}

// ---------------------------------------------------------------------------
// Mini map: a still image of the user's area (cached; never turns GPS on) or a stylised card
// ---------------------------------------------------------------------------
private data class PreviewTarget(val lat: Double, val lon: Double, val zoom: Double, val zoneTitle: String?, val marker: Boolean)

/** Last map position (zoomed out a little), else the smallest installed zone; null when there is neither. */
private fun previewTarget(widthDp: Int): PreviewTarget? {
    val local = MapZone.drawOrder(MapZones.zones).filter { !it.world && it.bbox.size == 4 }
    MapZones.savedCamera()?.let { (lat, lon, z) ->
        val zone = local.lastOrNull { lon >= it.bbox[0] && lon <= it.bbox[2] && lat >= it.bbox[1] && lat <= it.bbox[3] }
        // Never deeper than the data there: without a detailed zone, the world map (z0-5) would look empty.
        val worldMax = MapZones.visible.filter { it.world }.maxOfOrNull { it.maxZoom } ?: BUILTIN_WORLD_MAXZOOM
        val dataMax = (zone?.maxZoom?.takeIf { it > 0 } ?: worldMax) + 0.5
        return PreviewTarget(lat, lon, (z - 1.5).coerceIn(1.0, minOf(14.0, dataMax)), zone?.title, marker = true)
    }
    val zone = local.lastOrNull() ?: return null
    val b = zone.bbox
    val dLon = (b[2] - b[0]).coerceAtLeast(0.001)
    val z = (ln(360.0 * widthDp / (dLon * 512.0)) / ln(2.0)).coerceIn(1.0, 14.0)
    return PreviewTarget((b[1] + b[3]) / 2, (b[0] + b[2]) / 2, z, zone.title, marker = false)
}

/** The hub of the outage guides (power, water, internet, payments; now or warned before). */
private const val OUTAGES_GUIDE = "emergencia-cortes-de-servicios"

@Composable
private fun OutagesCard(onClick: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(20.dp)
    Card(
        onClick = onClick, shape = shape,
        colors = CardDefaults.cardColors(containerColor = cs.tertiaryContainer),
        modifier = Modifier.fillMaxWidth(),
    ) {
        // Icons on their own line, text full width below: beside them it wrapped into a tall card.
        Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                // Each icon on a dark disc: the yellow ones (⚡, 💳) vanished on the yellow card.
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    for (e in listOf("⚡", "💧", "📶", "💳")) {
                        Box(Modifier.size(36.dp).background(cs.surface, androidx.compose.foundation.shape.CircleShape), contentAlignment = Alignment.Center) {
                            Text(e, style = MaterialTheme.typography.titleMedium)
                        }
                    }
                }
                Text(stringResource(Res.string.home_outages_title), style = MaterialTheme.typography.titleMedium, color = cs.onTertiaryContainer)
                Text(stringResource(Res.string.home_outages_sub), style = MaterialTheme.typography.bodyMedium, color = cs.onTertiaryContainer)
            }
            Icon(painterResource(Res.drawable.ic_chevron), null, tint = cs.onTertiaryContainer)
        }
    }
}

@Composable
private fun MiniMapCard(modifier: Modifier, onClick: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    val desc = stringResource(Res.string.home_map_desc)
    val shape = RoundedCornerShape(20.dp)
    Card(
        onClick = onClick, shape = shape,
        colors = CardDefaults.cardColors(containerColor = cs.surfaceContainer),
        modifier = modifier.border(1.dp, cs.outlineVariant, shape).semantics { contentDescription = desc },
    ) {
        BoxWithConstraints(Modifier.fillMaxSize()) {
            // Size rounded to 8 dp so small layout changes do not invalidate the cached image.
            val w = (maxWidth.value / 8).toInt() * 8
            val h = (maxHeight.value / 8).toInt() * 8
            // The last camera is encrypted (maps M2b): wait until it is loaded, so the preview is not drawn twice.
            val locLoaded = org.offark.app.tools.SecureLocation.loaded
            val target = remember(MapZones.zones, w, locLoaded, org.offark.app.tools.SecureLocation.camera) { if (locLoaded) previewTarget(w) else null }
            val image = rememberMapPreview(target, w, h)
            if (image != null) {
                Image(image, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                if (target?.marker == true) PositionMarker(Modifier.align(Alignment.Center))
            } else {
                StylisedMap(Modifier.fillMaxSize())
            }
            val title = target?.zoneTitle ?: stringResource(if (target != null) Res.string.home_map_last else Res.string.home_map_title)
            val sub = target?.let { Coords.fixed(it.lat, 3) + ", " + Coords.fixed(it.lon, 3) }
                ?: stringResource(if (MapZones.zones.isEmpty()) Res.string.home_map_none else Res.string.home_map_open)
            Column(
                Modifier.align(Alignment.BottomStart).fillMaxWidth()
                    .background(cs.surfaceContainer.copy(alpha = 0.94f)).padding(horizontal = 12.dp, vertical = 8.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(painterResource(Res.drawable.ic_map), null, tint = cs.primary, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(title, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                Text(sub, style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

/** The cached preview, re-rendered only when the zones, the position, the theme, the language or the size change. */
@Composable
private fun rememberMapPreview(target: PreviewTarget?, w: Int, h: Int): ImageBitmap? {
    if (!MapPreview.supported || target == null || w < 64 || h < 64) return null
    val theme = LocalAppTheme.current
    val lang = AppSettings.effectiveLanguage
    val flavor = when (theme) { AppTheme.LIGHT -> MapFlavor.LIGHT; AppTheme.DARK -> MapFlavor.DARK; AppTheme.NIGHT -> MapFlavor.NIGHT }
    val visible = MapZones.visible
    val key = buildString {
        append(flavor.file).append('|').append(lang).append('|').append(w).append('x').append(h).append('|')
        append(Coords.fixed(target.lat, 4)).append(',').append(Coords.fixed(target.lon, 4)).append(',').append(Coords.fixed(target.zoom, 1))
        visible.forEach { append('|').append(it.id).append(':').append(it.installed) }
    }
    val image by produceState<ImageBitmap?>(null, key) {
        val template = MapStore.styleTemplate(flavor) ?: return@produceState
        val builtin = MapStore.builtinWorldUrl
        val zs = visible.map { StyleZone(it.id, MapStore.tileUrl(it), it.world) }
        val all = if (builtin != null && visible.none { it.world }) listOf(StyleZone("world", builtin, true)) + zs else zs
        val none = OverlayColors("#000000", "#000000", "#000000", "#000000", "#000000")
        val style = MapStyle.build(template, all, lang, none)
        value = runCatching { MapPreview.render(style, target.lat, target.lon, target.zoom, w, h, key) }.getOrNull()
    }
    return image
}

@Composable
private fun PositionMarker(modifier: Modifier) {
    val cs = MaterialTheme.colorScheme
    Box(modifier.size(16.dp).clip(CircleShape).background(cs.surface).padding(3.dp)) {
        Box(Modifier.fillMaxSize().clip(CircleShape).background(cs.primary))
    }
}

/** Drawn placeholder (browser preview, no map yet, or while the image is prepared): a few roads and contour lines. */
@Composable
private fun StylisedMap(modifier: Modifier) {
    val hue = Hues.teal.colors()
    val line = hue.strong.copy(alpha = 0.28f)
    val road = hue.strong.copy(alpha = 0.45f)
    Box(modifier.background(hue.soft)) {
        Canvas(Modifier.fillMaxSize()) {
            val w = size.width; val h = size.height
            for (i in 1..3) {
                drawCircle(line, radius = w * 0.16f * i, center = Offset(w * 0.78f, h * 0.18f), style = Stroke(width = 2.dp.toPx()))
            }
            drawLine(road, Offset(0f, h * 0.62f), Offset(w, h * 0.30f), strokeWidth = 5.dp.toPx(), cap = StrokeCap.Round)
            drawLine(road, Offset(w * 0.30f, 0f), Offset(w * 0.46f, h), strokeWidth = 3.dp.toPx(), cap = StrokeCap.Round)
        }
        Icon(
            painterResource(Res.drawable.ic_map), null, tint = hue.strong,
            modifier = Modifier.align(Alignment.Center).padding(bottom = 44.dp).size(40.dp),
        )
    }
}

// ---------------------------------------------------------------------------
// Mi plan + Ficha médica (compact, next to the map)
// ---------------------------------------------------------------------------
// ---------------------------------------------------------------------------
// Guide blocks: own colour + illustration
// ---------------------------------------------------------------------------
@Composable
private fun BlockTile(block: GuideBlock, count: Int, library: Library, modifier: Modifier, onClick: () -> Unit) {
    val active = count > 0
    val cs = MaterialTheme.colorScheme
    val c = blockHue(block.id).colors()
    val night = LocalAppTheme.current == AppTheme.NIGHT
    val cats = remember(block, library) { GuideBlocks.categoriesOf(block, library).joinToString(" · ") { it.name } }
    val shape = RoundedCornerShape(20.dp)
    Card(
        onClick = onClick, enabled = active, shape = shape,
        colors = CardDefaults.cardColors(containerColor = c.soft, disabledContainerColor = c.soft),
        modifier = modifier.heightIn(min = 160.dp)
            .then(if (night) Modifier.border(1.dp, cs.outlineVariant, shape) else Modifier)
            .alpha(if (active) 1f else 0.5f),
    ) {
        Column(Modifier.padding(14.dp)) {
            Row(verticalAlignment = Alignment.Top) {
                // Noche roja: no large bright discs (night vision); a dark disc with the red line drawing.
                Box(Modifier.size(56.dp).clip(CircleShape).background(if (night) cs.surfaceContainerHigh else c.strong), contentAlignment = Alignment.Center) {
                    Icon(painterResource(blockIllustration(block.id)), null, tint = if (night) c.strong else c.onStrong, modifier = Modifier.size(36.dp))
                }
                Spacer(Modifier.weight(1f))
                Text(
                    if (active) pluralStringResource(Res.plurals.guides_count, count, count) else stringResource(Res.string.coming_soon),
                    style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold, color = c.strong,
                )
            }
            Spacer(Modifier.height(10.dp))
            Text(stringResource(blockName(block.id)), style = MaterialTheme.typography.titleMedium, lineHeight = 22.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Spacer(Modifier.height(2.dp))
            Text(cats, style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant, maxLines = 3, overflow = TextOverflow.Ellipsis)
        }
    }
}

/** Tip of the day: a small card at the bottom; a tap opens all tips. */
@Composable
private fun TipCard(text: String, onClick: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    val accent = LocalBrand.current.accentText
    val shape = RoundedCornerShape(20.dp)
    Card(
        onClick = onClick, shape = shape,
        colors = CardDefaults.cardColors(containerColor = cs.surfaceContainer),
        modifier = Modifier.fillMaxWidth().border(1.dp, cs.outlineVariant, shape),
    ) {
        Row(Modifier.padding(14.dp), verticalAlignment = Alignment.Top) {
            Icon(painterResource(Res.drawable.ic_tip), null, tint = accent, modifier = Modifier.size(22.dp))
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text(stringResource(Res.string.home_tip_title), style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold, color = accent)
                Spacer(Modifier.height(2.dp))
                Text(text, style = MaterialTheme.typography.bodyMedium, maxLines = 3, overflow = TextOverflow.Ellipsis)
            }
            Icon(painterResource(Res.drawable.ic_chevron), null, tint = cs.onSurfaceVariant, modifier = Modifier.align(Alignment.CenterVertically))
        }
    }
}

// ---------------------------------------------------------------------------
// Block screen: the categories of one block (with guide counts) → the category screen
// ---------------------------------------------------------------------------
@Composable
fun BlockScreen(library: Library, blockId: String, nav: AppNav) {
    val block = GuideBlocks.byId(blockId) ?: return
    val cats = remember(library, block) { GuideBlocks.categoriesOf(block, library).map { it to library.guidesIn(it.id).size } }
    val c = blockHue(block.id).colors()
    Centered {
        LazyColumn(
            contentPadding = PaddingValues(Pad),
            verticalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier.fillMaxSize(),
        ) {
            items(cats, key = { it.first.id }) { (cat, count) ->
                val active = count > 0
                Card(
                    onClick = { nav.openCategory(cat.id) },
                    enabled = active,
                    shape = RoundedCornerShape(14.dp),
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.surfaceContainer,
                        disabledContainerColor = MaterialTheme.colorScheme.surfaceContainer,
                    ),
                    modifier = Modifier.fillMaxWidth().heightIn(min = 72.dp)
                        .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(14.dp))
                        .alpha(if (active) 1f else 0.5f),
                ) {
                    Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(44.dp).clip(RoundedCornerShape(12.dp)).background(c.soft), contentAlignment = Alignment.Center) {
                            Icon(painterResource(categoryIcon(cat.id)), null, tint = c.strong, modifier = Modifier.size(26.dp))
                        }
                        Spacer(Modifier.width(14.dp))
                        Column(Modifier.weight(1f)) {
                            Text(cat.name, style = MaterialTheme.typography.titleMedium)
                            Text(
                                if (active) pluralStringResource(Res.plurals.guides_count, count, count) else stringResource(Res.string.coming_soon),
                                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Icon(painterResource(Res.drawable.ic_chevron), null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
    }
}
