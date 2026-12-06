package org.offark.app.ui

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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.stringResource
import org.offark.app.data.ContentRepository
import org.offark.app.data.CountryNumbers
import org.offark.app.data.EmergencyNumbers
import org.offark.app.data.Guide
import org.offark.app.data.Library
import org.offark.app.data.PlanStore
import org.offark.app.data.StoredPlan
import org.offark.app.data.Tip
import org.offark.app.generated.resources.*
import org.offark.app.markdown.MarkdownParser
import org.offark.app.markdown.MdBlock
import org.offark.app.platform.formatDateTime
import org.offark.app.platform.shareText

/**
 * Navigation actions available to screens. Adding a destination (e.g. the coming Tools tab)
 * means adding a method here and a [org.offark.app.Screen] / [org.offark.app.Tab] entry.
 */
interface AppNav {
    fun openCategory(id: String)
    fun openGuide(id: String)
    fun openTips(category: String?)
    fun openEmergencyNumbers()
    fun openPlanSummary(guideId: String)
    /** Guide deep link `tool:<slug>[?k=v]` (see tools/ui/ToolsUi.kt ToolLink). */
    fun openTool(href: String)
    /** The Pendrive tab (from the "More on the USB drive" card of guides). */
    fun openUsb()
    /** "Ficha médica" (ICE card) built from the Mi plan health + contacts forms. */
    fun openMedicalCard()
    /** Search screen (Home v2: the big field at the top of Home and the search icon of guide screens). */
    fun openSearch()
    /** "Pregunta a OffArk" (F18): Home's "Preguntar", the Tools card, the Search switch and `tool:preguntar`. */
    fun openAsk() {}
    /** "Charlar con la IA": from "Pregunta a OffArk" and the AI row of Home's packs. */
    fun openAiChat() {}
    /** Settings (Home v2: the gear in the Home header; no longer a bottom tab). */
    fun openSettings()
    /** One of the 7 guide blocks of Home (data/GuideBlocks.kt): its categories. */
    fun openBlock(id: String)
    /** "Preparar Mi kit" (F4b): the wizard, or the run in progress. */
    fun openKitPrep() = openUsb()
    /** The Map tab (Home v3: the mini map card). */
    fun openMap() {}
    /** "Compartir OffArk" (F36): from Mi kit, Settings → About and `tool:kit?v=compartir`. */
    fun openShareApp() {}
    /** "Proteger mis datos" (F38): PIN, panic PIN, auto-lock. */
    fun openProtect() {}
}

private val Pad = 16.dp

/** The family plan template shown on Home ("Mi plan"). */
fun Library.myPlanGuide(): Guide? =
    guide("mi_plan-plan-familiar") ?: guides.firstOrNull { it.category == "mi_plan" && it.type == "template" }

// ---------------------------------------------------------------------------
// Tips
// ---------------------------------------------------------------------------
@Composable
fun TipRow(tip: Tip) {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(MaterialTheme.colorScheme.surfaceContainer)
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(12.dp)).padding(14.dp),
        verticalAlignment = Alignment.Top,
    ) {
        Icon(painterResource(Res.drawable.ic_tip), null, tint = LocalBrand.current.accentText, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(10.dp))
        Text(tip.text, style = MaterialTheme.typography.bodyMedium)
    }
}

// ---------------------------------------------------------------------------
// Tips screen
// ---------------------------------------------------------------------------
@Composable
fun TipsScreen(library: Library, initialCategory: String?) {
    var filter by remember(initialCategory) { mutableStateOf(initialCategory) }
    val cats = remember(library) { library.categories.filter { c -> library.tips.any { it.category == c.id } } }
    val shown = remember(library, filter) { if (filter == null) library.tips else library.tipsIn(filter!!) }
    Centered {
        Column(Modifier.fillMaxSize()) {
            Row(
                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = Pad, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                FilterChip(selected = filter == null, onClick = { filter = null }, label = { Text(stringResource(Res.string.filter_all)) })
                cats.forEach { c ->
                    FilterChip(
                        selected = filter == c.id, onClick = { filter = c.id },
                        label = { Text(c.name) },
                        leadingIcon = { Icon(painterResource(categoryIcon(c.id)), null, modifier = Modifier.size(18.dp)) },
                    )
                }
            }
            LazyColumn(
                contentPadding = PaddingValues(start = Pad, end = Pad, bottom = Pad),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                items(shown, key = { it.id + it.category }) { TipRow(it) }
            }
        }
    }
}

// ---------------------------------------------------------------------------
// Emergency numbers
// ---------------------------------------------------------------------------
@Composable
fun EmergencyNumbersScreen(lang: String) {
    val data = EmergencyNumbers.data
    var showPicker by remember { mutableStateOf(false) }
    Centered {
        LazyColumn(
            contentPadding = PaddingValues(Pad),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier.fillMaxSize(),
        ) {
            if (data == null || data.countries.isEmpty()) {
                item { Text(stringResource(Res.string.en_not_available), style = MaterialTheme.typography.bodyLarge) }
                return@LazyColumn
            }
            val sel = EmergencyNumbers.selected
            item {
                if (sel != null) CountryNumbersCard(sel, lang, big = true)
                else Text(stringResource(Res.string.en_choose), style = MaterialTheme.typography.bodyLarge)
            }
            item {
                OutlinedButton(onClick = { showPicker = true }, modifier = Modifier.heightIn(min = 48.dp)) {
                    Icon(painterResource(Res.drawable.ic_globe), null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(stringResource(Res.string.en_change))
                }
            }
            item { Text(emergencyServicesNote(), style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Bold) }
            data.note(lang)?.let { note -> item { Text(note, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) } }
            item { Text(stringResource(Res.string.en_all), style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(top = 8.dp)) }
            items(data.countries.sortedBy { it.name(lang) }, key = { it.iso2 }) { c -> CountryNumbersCard(c, lang, big = false) }
        }
    }
    if (showPicker) CountryPickerDialog(lang, onDismiss = { showPicker = false })
}

@Composable
private fun CountryNumbersCard(c: CountryNumbers, lang: String, big: Boolean) {
    Card(
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(
            containerColor = if (big) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainer
        ),
        modifier = Modifier.fillMaxWidth().border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(14.dp)),
    ) {
        Column(Modifier.padding(if (big) 18.dp else 12.dp), verticalArrangement = Arrangement.spacedBy(if (big) 10.dp else 4.dp)) {
            Text("${c.name(lang)} (${c.iso2})", style = if (big) MaterialTheme.typography.titleLarge else MaterialTheme.typography.titleSmall)
            Row(horizontalArrangement = Arrangement.spacedBy(if (big) 14.dp else 10.dp)) {
                listOf(
                    Res.string.en_general to c.general, Res.string.en_police to c.police,
                    Res.string.en_ambulance to c.ambulance, Res.string.en_fire to c.fire,
                ).filter { it.second != null }.forEach { (label, num) ->
                    Column {
                        Text(stringResource(label), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(
                            num!!, fontWeight = FontWeight.Bold, fontSize = if (big) 30.sp else 18.sp,
                            color = if (label == Res.string.en_general && LocalAppTheme.current == AppTheme.LIGHT) LocalBrand.current.emergency else MaterialTheme.colorScheme.onSurface,
                        )
                    }
                }
            }
            if (big) {
                c.notes?.takeIf { it.isNotBlank() }?.let { Text(it, style = MaterialTheme.typography.bodyMedium) }
                if (c.source != null) Text(
                    stringResource(Res.string.en_source, c.source, c.checked ?: "?"),
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
fun CountryPickerDialog(lang: String, onDismiss: () -> Unit) {
    var q by remember { mutableStateOf("") }
    val all = EmergencyNumbers.data?.countries.orEmpty().sortedBy { it.name(lang) }
    val norm = { s: String -> ContentRepository.normalize(s) }
    val shown = all.filter { q.isBlank() || norm(it.name(lang)).contains(norm(q)) || it.iso2.equals(q.trim(), true) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(Res.string.country)) },
        text = {
            Column {
                OutlinedTextField(
                    value = q, onValueChange = { q = it }, singleLine = true,
                    placeholder = { Text(stringResource(Res.string.country_search)) },
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.size(8.dp))
                LazyColumn(Modifier.heightIn(max = 380.dp)) {
                    item {
                        CountryOption(stringResource(Res.string.country_none), EmergencyNumbers.selectedIso == null) {
                            EmergencyNumbers.select(null); onDismiss()
                        }
                    }
                    items(shown, key = { it.iso2 }) { c ->
                        CountryOption("${c.name(lang)}  ·  ${c.primary ?: ""}", EmergencyNumbers.selectedIso == c.iso2) {
                            EmergencyNumbers.select(c.iso2); onDismiss()
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(Res.string.cancel)) } },
    )
}

@Composable
private fun CountryOption(label: String, selected: Boolean, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 48.dp).clip(RoundedCornerShape(8.dp)).clickable(onClick = onClick),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RadioButton(selected = selected, onClick = null, modifier = Modifier.padding(horizontal = 8.dp))
        Text(label, style = MaterialTheme.typography.bodyLarge)
    }
}

// ---------------------------------------------------------------------------
// Read-only summary of a filled plan
// ---------------------------------------------------------------------------
@Composable
fun PlanSummaryScreen(library: Library, guideId: String) {
    val guide = library.guide(guideId) ?: return
    val spec by produceState<org.offark.app.data.FormSpec?>(null, guide.path) {
        val blocks = MarkdownParser.parse(ContentRepository.body(guide))
        value = blocks.filterIsInstance<MdBlock.Code>().firstOrNull { it.info == "form" }?.let { parseFormSpec(it.text) }
    }
    var plan by remember { mutableStateOf<StoredPlan?>(null) }
    var loaded by remember { mutableStateOf(false) }
    LaunchedEffect(guideId) { delay(150); plan = PlanStore.load(guideId); loaded = true }
    var copied by remember { mutableStateOf(false) }
    val yes = stringResource(Res.string.yes)
    val lang = library.lang
    val updatedLine = plan?.updated?.takeIf { plan?.isEmpty == false }?.let { stringResource(Res.string.my_plan_updated, formatDateTime(it, lang)) }

    Centered {
        LazyColumn(
            contentPadding = PaddingValues(Pad),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier.fillMaxSize(),
        ) {
            item {
                Text(guide.title, style = MaterialTheme.typography.headlineMedium)
                updatedLine?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant) }
            }
            item { PlanStorageNote() }
            val s = spec
            val p = plan
            if (!loaded || s == null) return@LazyColumn
            if (p == null || p.isEmpty) {
                item { Text(stringResource(Res.string.summary_empty), style = MaterialTheme.typography.bodyLarge) }
                return@LazyColumn
            }
            item {
                OutlinedButton(
                    onClick = { copied = shareText(guide.title, PlanStore.toText(guide.title, s, p, yes, updatedLine)) },
                    modifier = Modifier.heightIn(min = 48.dp),
                ) {
                    Icon(painterResource(Res.drawable.ic_share), null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(stringResource(Res.string.form_share))
                }
                if (copied) Text(stringResource(Res.string.form_copied), color = MaterialTheme.colorScheme.primary)
            }
            s.sections.forEach { section ->
                val rows: List<List<Pair<String, String>>> = if (section.repeat) {
                    p.lists[section.listKey].orEmpty().map { item -> section.fields.mapNotNull { f -> summaryValue(f.type, item[f.key], yes)?.let { f.label to it } } }
                        .filter { it.isNotEmpty() }
                } else {
                    listOf(section.fields.mapNotNull { f -> summaryValue(f.type, p.values[f.key], yes)?.let { f.label to it } }).filter { it.isNotEmpty() }
                }
                if (rows.isNotEmpty()) item(key = "sec-" + section.listKey + section.title) {
                    Card(
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth().border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(14.dp)),
                    ) {
                        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(section.title, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
                            rows.forEachIndexed { i, fields ->
                                if (i > 0) HorizontalDivider()
                                if (section.repeat) Text("${i + 1}", style = MaterialTheme.typography.titleSmall)
                                fields.forEach { (label, v) ->
                                    Column {
                                        Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                        Text(v, style = MaterialTheme.typography.bodyLarge)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
    LaunchedEffect(copied) { if (copied) { delay(2500); copied = false } }
}

private fun summaryValue(type: String, v: String?, yes: String): String? = when {
    v.isNullOrBlank() -> null
    type == "checkbox" -> if (v == "true") yes else null
    else -> v.trim()
}
