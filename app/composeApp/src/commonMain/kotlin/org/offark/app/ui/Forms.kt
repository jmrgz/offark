package org.offark.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.SnapshotStateList
import androidx.compose.runtime.snapshots.SnapshotStateMap
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.stringResource
import org.offark.app.data.FormField
import org.offark.app.data.FormSection
import org.offark.app.data.FormSpec
import org.offark.app.data.PlanStore
import org.offark.app.generated.resources.*
import org.offark.app.maps.MapStore
import org.offark.app.maps.mine.CoordParse
import org.offark.app.maps.ui.MapPick
import org.offark.app.platform.formatDateTime
import org.offark.app.platform.shareText
import org.offark.app.tools.Whiteboard
import org.offark.app.tools.wbOpenLink

/** Outlives screens, so a pending save is not lost when the user navigates away. */
internal val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

private val formJson = Json { ignoreUnknownKeys = true; isLenient = true; coerceInputValues = true }

fun parseFormSpec(json: String): FormSpec? = runCatching { formJson.decodeFromString<FormSpec>(json) }.getOrNull()

/** Editable state of one plan; every edit bumps [version] (debounced autosave). */
class FormState(val id: String, val spec: FormSpec) {
    val values = mutableStateMapOf<String, String>()
    private val lists = mutableStateMapOf<String, SnapshotStateList<SnapshotStateMap<String, String>>>()
    var loaded by mutableStateOf(false)
    var version by mutableIntStateOf(0)
    var savedVersion = 0
    var lastSaved by mutableStateOf<Long?>(null)

    fun list(section: FormSection): SnapshotStateList<SnapshotStateMap<String, String>> =
        lists.getOrPut(section.listKey) { mutableStateListOf() }

    fun set(key: String, v: String) { values[key] = v; version++ }
    fun setItem(section: FormSection, index: Int, key: String, v: String) { list(section)[index][key] = v; version++ }
    fun addItem(section: FormSection) { list(section).add(mutableStateMapOf()); version++ }
    fun removeItem(section: FormSection, index: Int) { list(section).removeAt(index); version++ }

    suspend fun load() {
        val plan = PlanStore.load(id)
        if (plan != null) {
            values.putAll(plan.values)
            plan.lists.forEach { (k, items) ->
                lists[k] = mutableStateListOf<SnapshotStateMap<String, String>>().apply {
                    items.forEach { item -> add(mutableStateMapOf<String, String>().apply { putAll(item) }) }
                }
            }
            lastSaved = plan.updated.takeIf { !plan.isEmpty }
        }
        // a repeatable section always shows at least one empty item to fill in
        spec.sections.filter { it.repeat }.forEach { if (list(it).isEmpty()) list(it).add(mutableStateMapOf()) }
        loaded = true
    }

    fun saveAsync() {
        if (!loaded || version == savedVersion) return
        val v = version
        val valuesCopy = values.toMap()
        val listsCopy = lists.mapValues { (_, items) -> items.map { it.toMap() } }
        appScope.launch {
            val plan = PlanStore.save(id, valuesCopy, listsCopy)
            savedVersion = v
            lastSaved = plan.updated.takeIf { !plan.isEmpty }
        }
    }
}

@Composable
fun FormCard(json: String, ctx: MdContext, modifier: Modifier = Modifier) {
    val spec = remember(json) { parseFormSpec(json) }
    if (spec == null || spec.sections.isEmpty()) { ComingSoonCard(modifier); return }
    val state = remember(ctx.guide.id) { FormState(ctx.guide.id, spec) }
    LaunchedEffect(state) { state.load() }
    LaunchedEffect(state.version) {
        if (state.version > 0) { delay(600); state.saveAsync() }
    }
    DisposableEffect(state) { onDispose { state.saveAsync() } }

    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        PlanStorageNote()
        PlanActions(ctx, spec, state.lastSaved, onSummary = { state.saveAsync(); ctx.onPlanSummary(ctx.guide.id) })
        if (!state.loaded) return@Column
        spec.sections.forEach { section -> SectionCard(section, state) }
        // "Mi plan" also lists the saved whiteboards (sketch maps, signs…), stored in the same encrypted place.
        if (ctx.guide.id == ctx.library.myPlanGuide()?.id) SavedWhiteboardsCard(ctx.lang, ctx.inline.onLink)
    }
}

/** Saved whiteboards (F31j), each one opens the Pizarra tool on that copy (`tool:pizarra?abrir=<id>`). */
@Composable
private fun SavedWhiteboardsCard(lang: String, onLink: (String) -> Unit) {
    LaunchedEffect(Unit) { Whiteboard.loadIndex() }
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
        shape = RoundedCornerShape(14.dp),
        modifier = Modifier.fillMaxWidth().border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(14.dp)),
    ) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(painterResource(Res.drawable.tool_pizarra), null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(22.dp))
                Spacer(Modifier.width(8.dp))
                Text(stringResource(Res.string.plan_whiteboards), style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
            }
            Text(stringResource(Res.string.plan_whiteboards_note), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (Whiteboard.saved.isEmpty()) Text(stringResource(Res.string.wb_saved_empty), style = MaterialTheme.typography.bodyMedium)
            Whiteboard.saved.forEach { item ->
                Row(
                    Modifier.fillMaxWidth().heightIn(min = 52.dp).clip(RoundedCornerShape(8.dp))
                        .clickable { onLink(wbOpenLink(item.id)) }.padding(horizontal = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(item.name, style = MaterialTheme.typography.bodyLarge, maxLines = 1)
                        Text(formatDateTime(item.timeMillis, lang), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Icon(painterResource(Res.drawable.ic_chevron), null, modifier = Modifier.size(20.dp))
                }
            }
            OutlinedButton(onClick = { onLink("tool:pizarra") }, modifier = Modifier.heightIn(min = 48.dp)) {
                Icon(painterResource(Res.drawable.ic_pencil), null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text(stringResource(Res.string.plan_whiteboards_open))
            }
        }
    }
}

/** Encrypted (Android) or "web preview, no real data" banner. */
@Composable
fun PlanStorageNote() {
    if (PlanStore.encrypted) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(painterResource(Res.drawable.ic_lock), null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(6.dp))
            Text(stringResource(Res.string.form_encrypted), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    } else {
        Row(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(MaterialTheme.colorScheme.tertiaryContainer).padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(painterResource(Res.drawable.ic_alert), null, tint = MaterialTheme.colorScheme.onTertiaryContainer, modifier = Modifier.size(22.dp))
            Spacer(Modifier.width(10.dp))
            Text(
                stringResource(Res.string.form_web_banner), fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onTertiaryContainer, style = MaterialTheme.typography.bodyMedium,
            )
        }
    }
}

@Composable
private fun PlanActions(ctx: MdContext, spec: FormSpec, lastSaved: Long?, onSummary: () -> Unit) {
    var copied by remember { mutableStateOf(false) }
    val yes = stringResource(Res.string.yes)
    val savedLine = lastSaved?.let { stringResource(Res.string.form_saved, formatDateTime(it, ctx.lang)) }
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = onSummary, modifier = Modifier.heightIn(min = 48.dp)) {
                Icon(painterResource(Res.drawable.ic_eye), null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text(stringResource(Res.string.form_summary))
            }
            OutlinedButton(
                onClick = {
                    appScope.launch {
                        val plan = PlanStore.load(ctx.guide.id) ?: return@launch
                        copied = shareText(ctx.guide.title, PlanStore.toText(ctx.guide.title, spec, plan, yes, savedLine))
                    }
                },
                modifier = Modifier.heightIn(min = 48.dp),
            ) {
                Icon(painterResource(Res.drawable.ic_share), null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text(stringResource(Res.string.form_share))
            }
        }
        if (copied) Text(stringResource(Res.string.form_copied), color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.bodySmall)
        if (savedLine != null) Text(savedLine, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
    LaunchedEffect(copied) { if (copied) { delay(2500); copied = false } }
}

@Composable
private fun SectionCard(section: FormSection, state: FormState) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
        shape = RoundedCornerShape(14.dp),
        modifier = Modifier.fillMaxWidth().border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(14.dp)),
    ) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(section.title, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
            if (!section.repeat) {
                section.fields.forEach { f ->
                    FieldInput(f, state.values[f.key] ?: "", MapPick.Target(state.id, f.key), onLeave = state::saveAsync) { state.set(f.key, it) }
                }
            } else {
                val items = state.list(section)
                items.forEachIndexed { i, item ->
                    Column(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp))
                            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(10.dp)).padding(10.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("${i + 1}", style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                            TextButton(onClick = { state.removeItem(section, i) }) {
                                Icon(painterResource(Res.drawable.ic_close), null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(4.dp))
                                Text(stringResource(Res.string.form_remove))
                            }
                        }
                        section.fields.forEach { f ->
                            FieldInput(f, item[f.key] ?: "", MapPick.Target(state.id, section.listKey + "/" + f.key, i), onLeave = state::saveAsync) {
                                state.setItem(section, i, f.key, it)
                            }
                        }
                    }
                }
                OutlinedButton(onClick = { state.addItem(section) }, modifier = Modifier.heightIn(min = 48.dp)) {
                    Icon(painterResource(Res.drawable.ic_plus), null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(stringResource(Res.string.form_add))
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun FieldInput(f: FormField, value: String, pick: MapPick.Target, onLeave: () -> Unit, onChange: (String) -> Unit) {
    when (f.type) {
        "checkbox" -> Row(
            Modifier.fillMaxWidth().heightIn(min = 48.dp).clip(RoundedCornerShape(8.dp))
                .clickable { onChange(if (value == "true") "false" else "true") },
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Checkbox(checked = value == "true", onCheckedChange = { onChange(if (it) "true" else "false") })
            Text(f.label, style = MaterialTheme.typography.bodyLarge)
        }
        else -> {
            var showPicker by remember { mutableStateOf(false) }
            OutlinedTextField(
                value = value,
                onValueChange = onChange,
                label = { Text(f.label) },
                placeholder = when {
                    f.hint != null -> ({ Text(f.hint) })
                    f.type == "location" -> ({ Text(stringResource(Res.string.form_location_hint)) })
                    f.type == "date" -> ({ Text(stringResource(Res.string.date_format)) })
                    else -> null
                },
                singleLine = f.type != "textarea",
                minLines = if (f.type == "textarea") 3 else 1,
                keyboardOptions = KeyboardOptions(
                    keyboardType = when (f.type) {
                        "phone" -> KeyboardType.Phone
                        "number" -> KeyboardType.Decimal
                        else -> KeyboardType.Text
                    }
                ),
                leadingIcon = if (f.type == "location") ({ Icon(painterResource(Res.drawable.ic_pin), null) }) else null,
                trailingIcon = if (f.type == "date") ({
                    IconButton(onClick = { showPicker = true }) {
                        Icon(painterResource(Res.drawable.ic_calendar), stringResource(Res.string.form_pick_date))
                    }
                }) else null,
                modifier = Modifier.fillMaxWidth(),
            )
            if (f.type == "location" && MapStore.supported) LocationMapButtons(value, pick, onLeave, onChange)
            if (showPicker) {
                val pickerState = rememberDatePickerState(initialSelectedDateMillis = isoToUtcMillis(value))
                DatePickerDialog(
                    onDismissRequest = { showPicker = false },
                    confirmButton = {
                        Button(onClick = {
                            pickerState.selectedDateMillis?.let { onChange(utcMillisToIso(it)) }
                            showPicker = false
                        }) { Text(stringResource(Res.string.ok)) }
                    },
                    dismissButton = { TextButton(onClick = { showPicker = false }) { Text(stringResource(Res.string.cancel)) } },
                ) { DatePicker(state = pickerState) }
            }
        }
    }
}

/**
 * Mi plan ↔ map (maps M2a): "Elegir en el mapa" opens the map with a crosshair and writes the chosen
 * coordinates here; "Ver en el mapa" when the field already holds coordinates.
 */
@Composable
private fun LocationMapButtons(value: String, pick: MapPick.Target, onLeave: () -> Unit, onChange: (String) -> Unit) {
    // The form is rebuilt when the user comes back from the map: the chosen place is waiting for this field.
    LaunchedEffect(MapPick.result) { MapPick.take(pick)?.let { r -> onChange(MapPick.format(r.lat, r.lon)) } }
    val hasCoords = remember(value) { CoordParse.parse(value) != null }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        TextButton(onClick = { onLeave(); MapPick.start(pick, value) }) {
            Icon(painterResource(Res.drawable.ic_map), null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(6.dp))
            Text(stringResource(Res.string.form_pick_on_map))
        }
        if (hasCoords) TextButton(onClick = { onLeave(); MapPick.show(value) }) {
            Icon(painterResource(Res.drawable.ic_pin), null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(6.dp))
            Text(stringResource(Res.string.form_show_on_map))
        }
    }
}

// --- ISO dates <-> epoch millis (UTC), without java.time so it also runs in the browser --------
private fun daysFromCivil(y0: Int, m: Int, d: Int): Long {
    val y = if (m <= 2) y0 - 1 else y0
    val era = (if (y >= 0) y else y - 399) / 400
    val yoe = y - era * 400
    val doy = (153 * (m + (if (m > 2) -3 else 9)) + 2) / 5 + d - 1
    val doe = yoe * 365 + yoe / 4 - yoe / 100 + doy
    return era * 146097L + doe - 719468
}

private fun civilFromDays(z0: Long): Triple<Int, Int, Int> {
    val z = z0 + 719468
    val era = (if (z >= 0) z else z - 146096) / 146097
    val doe = (z - era * 146097).toInt()
    val yoe = (doe - doe / 1460 + doe / 36524 - doe / 146096) / 365
    val doy = doe - (365 * yoe + yoe / 4 - yoe / 100)
    val mp = (5 * doy + 2) / 153
    val d = doy - (153 * mp + 2) / 5 + 1
    val m = if (mp < 10) mp + 3 else mp - 9
    val y = yoe + era.toInt() * 400 + (if (m <= 2) 1 else 0)
    return Triple(y, m, d)
}

internal fun isoToUtcMillis(s: String): Long? {
    val m = Regex("""^(\d{4})-(\d{1,2})-(\d{1,2})$""").matchEntire(s.trim()) ?: return null
    val (y, mo, d) = m.destructured
    return daysFromCivil(y.toInt(), mo.toInt(), d.toInt()) * 86_400_000L
}

internal fun utcMillisToIso(ms: Long): String {
    val (y, m, d) = civilFromDays(ms.floorDiv(86_400_000L))
    return "$y-${m.toString().padStart(2, '0')}-${d.toString().padStart(2, '0')}"
}
