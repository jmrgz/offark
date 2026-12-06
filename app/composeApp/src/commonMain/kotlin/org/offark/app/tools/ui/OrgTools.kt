package org.offark.app.tools.ui

import androidx.compose.foundation.border
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource
import org.offark.app.data.AppSettings
import org.offark.app.generated.resources.*
import org.offark.app.platform.SecurePlanStore
import org.offark.app.platform.formatDateTime
import org.offark.app.platform.nowMillis
import org.offark.app.platform.shareText
import org.offark.app.platform.todayEpochDay
import org.offark.app.tools.Days
import org.offark.app.tools.Diary
import org.offark.app.tools.DiaryCategory
import org.offark.app.tools.DiaryEntry
import org.offark.app.tools.Pantry
import org.offark.app.tools.PantryCategory
import org.offark.app.tools.PantryItem
import org.offark.app.ui.LocalBrand

// ---------------------------------------------------------------------------
// Pantry (F33): encrypted inventory with expiry dates; "rota esto pronto" list. No notifications:
// the Tools grid shows a badge with the number of items to rotate.
// ---------------------------------------------------------------------------

fun pantryCatName(c: PantryCategory): StringResource = when (c) {
    PantryCategory.WATER -> Res.string.pantry_cat_water
    PantryCategory.CANNED -> Res.string.pantry_cat_canned
    PantryCategory.DRY -> Res.string.pantry_cat_dry
    PantryCategory.FRESH -> Res.string.pantry_cat_fresh
    PantryCategory.MEDICINE -> Res.string.pantry_cat_medicine
    PantryCategory.BATTERIES -> Res.string.pantry_cat_batteries
    PantryCategory.HYGIENE -> Res.string.pantry_cat_hygiene
    PantryCategory.OTHER -> Res.string.pantry_cat_other
}

@Composable
private fun EncryptedNote() {
    Text(
        stringResource(if (SecurePlanStore.encrypted) Res.string.tp_encrypted else Res.string.form_web_banner),
        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

@Composable
fun PantryTool() {
    val lang = AppSettings.effectiveLanguage
    LaunchedEffect(Unit) { Pantry.list.ensureLoaded() }
    val items = Pantry.list.items
    val today = todayEpochDay()
    var editing by remember { mutableStateOf<PantryItem?>(null) }
    var adding by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf<PantryItem?>(null) }
    var copied by remember { mutableStateOf(false) }
    val soon = Pantry.rotateSoon(items, today)
    val title = stringResource(Res.string.tool_pantry)
    val catNames = PantryCategory.entries.associateWith { stringResource(pantryCatName(it)) }
    val noDate = stringResource(Res.string.pantry_no_date)
    ToolColumn {
        if (!Pantry.list.loaded) return@ToolColumn
        Text(pluralStringResource(Res.plurals.pantry_count, items.size, items.size) + " · " + stringResource(Res.string.pantry_badge, soon.size), style = MaterialTheme.typography.titleMedium)
        BigButton(stringResource(Res.string.pantry_add), onClick = { adding = true }, icon = Res.drawable.ic_plus, modifier = Modifier.fillMaxWidth())
        if (items.isEmpty()) {
            NoteCard(stringResource(Res.string.pantry_empty))
        } else {
            SectionTitle(stringResource(Res.string.pantry_rotate_title))
            if (soon.isEmpty()) Text(stringResource(Res.string.pantry_rotate_none), style = MaterialTheme.typography.bodyLarge)
            else {
                soon.forEach { PantryRow(it, today, lang, catNames, onClick = { editing = it }, onDelete = { confirmDelete = it }) }
                Text(stringResource(Res.string.pantry_rotate_tip), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            val rest = Pantry.sorted(items).filter { it !in soon }
            if (rest.isNotEmpty()) {
                HorizontalDivider()
                SectionTitle(stringResource(Res.string.pantry_all, rest.size))
                rest.forEach { PantryRow(it, today, lang, catNames, onClick = { editing = it }, onDelete = { confirmDelete = it }) }
            }
            OutlinedButton(onClick = { copied = shareText(title, Pantry.toText(title, items, lang, { catNames.getValue(it) }, noDate)) }) {
                Icon(painterResource(Res.drawable.ic_share), null, modifier = Modifier.size(18.dp))
                Text("  " + stringResource(Res.string.form_share))
            }
            if (copied) Text(stringResource(Res.string.form_copied), color = MaterialTheme.colorScheme.primary)
        }
        EncryptedNote()
    }
    if (adding || editing != null) PantryEditDialog(editing, today, lang, catNames, onDismiss = { adding = false; editing = null }) { item ->
        Pantry.list.update { list -> if (list.any { it.id == item.id }) list.map { if (it.id == item.id) item else it } else list + item }
        adding = false; editing = null
    }
    confirmDelete?.let { item ->
        AlertDialog(
            onDismissRequest = { confirmDelete = null },
            text = { Text(stringResource(Res.string.pantry_delete_q, item.name), style = MaterialTheme.typography.bodyLarge) },
            confirmButton = { Button(onClick = { Pantry.list.update { l -> l.filter { it.id != item.id } }; confirmDelete = null }) { Text(stringResource(Res.string.delete)) } },
            dismissButton = { TextButton(onClick = { confirmDelete = null }) { Text(stringResource(Res.string.cancel)) } },
        )
    }
    LaunchedEffect(copied) { if (copied) { delay(2500); copied = false } }
}

@Composable
private fun PantryRow(item: PantryItem, today: Long, lang: String, catNames: Map<PantryCategory, String>, onClick: () -> Unit, onDelete: () -> Unit) {
    val status = Pantry.status(item, today)
    val cs = MaterialTheme.colorScheme
    val (bg, fg) = when (status) {
        Pantry.Status.EXPIRED -> LocalBrand.current.emergency to LocalBrand.current.onEmergency
        Pantry.Status.SOON -> cs.tertiaryContainer to cs.onTertiaryContainer
        else -> cs.surfaceContainer to cs.onSurface
    }
    Card(
        onClick = onClick,
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = bg, contentColor = fg),
        modifier = Modifier.fillMaxWidth().border(1.dp, cs.outlineVariant, RoundedCornerShape(14.dp)),
    ) {
        Row(Modifier.padding(start = 14.dp, top = 10.dp, bottom = 10.dp, end = 4.dp).heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(item.name, style = MaterialTheme.typography.titleMedium)
                Text(
                    listOfNotNull(catNames[item.category], item.qty.takeIf { it.isNotBlank() }).joinToString(" · "),
                    style = MaterialTheme.typography.bodyMedium,
                )
                val e = item.expiry
                Text(
                    when {
                        e == null -> stringResource(Res.string.pantry_no_date)
                        e == today -> stringResource(Res.string.pantry_today)
                        e < today -> pluralStringResource(Res.plurals.pantry_ago_days, (today - e).toInt(), (today - e).toInt())
                        e - today <= Pantry.SOON_DAYS -> pluralStringResource(Res.plurals.pantry_in_days, (e - today).toInt(), (e - today).toInt())
                        else -> Days.format(e, lang)
                    },
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
            IconButton(onClick = onDelete) {
                Icon(painterResource(Res.drawable.ic_trash), stringResource(Res.string.delete), tint = if (status == Pantry.Status.EXPIRED) fg else cs.onSurfaceVariant)
            }
        }
    }
}

@Composable
private fun PantryEditDialog(
    item: PantryItem?, today: Long, lang: String, catNames: Map<PantryCategory, String>,
    onDismiss: () -> Unit, onSave: (PantryItem) -> Unit,
) {
    var name by remember { mutableStateOf(item?.name ?: "") }
    var qty by remember { mutableStateOf(item?.qty ?: "") }
    var cat by remember { mutableStateOf(item?.category ?: PantryCategory.CANNED) }
    var dateText by remember { mutableStateOf(item?.expiry?.let { Days.format(it, lang) } ?: "") }
    val parsed = Days.parse(dateText)
    val dateOk = dateText.isBlank() || parsed != null
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(if (item == null) Res.string.pantry_add else Res.string.pantry_edit)) },
        text = {
            Column(
                Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                OutlinedTextField(name, { name = it.take(60) }, singleLine = true, label = { Text(stringResource(Res.string.pantry_name)) }, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(qty, { qty = it.take(30) }, singleLine = true, label = { Text(stringResource(Res.string.pantry_qty)) }, modifier = Modifier.fillMaxWidth())
                Text(stringResource(Res.string.pantry_category), style = MaterialTheme.typography.titleSmall)
                ChoiceChips(PantryCategory.entries.map { it to catNames.getValue(it) }, cat, { cat = it })
                OutlinedTextField(
                    dateText, { dateText = it.take(10) }, singleLine = true, isError = !dateOk,
                    label = { Text(stringResource(Res.string.pantry_expiry)) },
                    supportingText = { if (!dateOk) Text(stringResource(Res.string.pantry_expiry_bad)) else parsed?.let { Text(Days.format(it, lang)) } },
                    modifier = Modifier.fillMaxWidth(),
                )
                ChoiceChips(
                    listOf(
                        1 to stringResource(Res.string.pantry_m1), 6 to stringResource(Res.string.pantry_m6),
                        12 to stringResource(Res.string.pantry_y1), 24 to stringResource(Res.string.pantry_y2),
                        0 to stringResource(Res.string.pantry_nodate),
                    ),
                    null, { m -> dateText = if (m == 0) "" else Days.format(Days.plusMonths(today, m), lang) },
                )
            }
        },
        confirmButton = {
            Button(
                enabled = name.isNotBlank() && dateOk,
                onClick = {
                    val now = nowMillis()
                    onSave(PantryItem(item?.id ?: now, name.trim(), qty.trim(), cat.name, parsed, item?.added ?: now))
                },
            ) { Text(stringResource(Res.string.pantry_save)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(Res.string.cancel)) } },
    )
}

// ---------------------------------------------------------------------------
// Diary (F34): encrypted, timestamped log; search; share as plain text.
// ---------------------------------------------------------------------------

fun diaryCatName(c: DiaryCategory): StringResource = when (c) {
    DiaryCategory.INCIDENT -> Res.string.diary_cat_incident
    DiaryCategory.SYMPTOM -> Res.string.diary_cat_symptom
    DiaryCategory.MEDICATION -> Res.string.diary_cat_medication
    DiaryCategory.NOTE -> Res.string.diary_cat_note
}

/** `tool:diario?cat=sintoma|incidencia|medicacion|nota&texto=…` */
fun diaryCatOf(s: String?): DiaryCategory? = when (s?.lowercase()) {
    "incidencia", "incident" -> DiaryCategory.INCIDENT
    "sintoma", "síntoma", "symptom" -> DiaryCategory.SYMPTOM
    "medicacion", "medicación", "medication", "med" -> DiaryCategory.MEDICATION
    "nota", "note" -> DiaryCategory.NOTE
    else -> null
}

@Composable
fun DiaryTool(initialCat: String?, initialText: String?) {
    val lang = AppSettings.effectiveLanguage
    LaunchedEffect(Unit) { Diary.list.ensureLoaded() }
    var cat by remember { mutableStateOf(diaryCatOf(initialCat) ?: DiaryCategory.SYMPTOM) }
    var text by remember { mutableStateOf(initialText ?: "") }
    var query by remember { mutableStateOf("") }
    var filter by remember { mutableStateOf<DiaryCategory?>(null) }
    var confirmDelete by remember { mutableStateOf<DiaryEntry?>(null) }
    var copied by remember { mutableStateOf(false) }
    val catNames = DiaryCategory.entries.associateWith { stringResource(diaryCatName(it)) }
    val title = stringResource(Res.string.tool_diary)
    val entries = Diary.list.items
    ToolColumn {
        ChoiceChips(DiaryCategory.entries.map { it to catNames.getValue(it) }, cat, { cat = it })
        OutlinedTextField(
            text, { text = it.take(500) }, minLines = 2,
            label = { Text(stringResource(Res.string.diary_text)) },
            placeholder = { Text(stringResource(Res.string.diary_text_hint)) },
            modifier = Modifier.fillMaxWidth(),
        )
        BigButton(
            stringResource(Res.string.diary_add), enabled = text.isNotBlank(), icon = Res.drawable.ic_clock,
            onClick = {
                val now = nowMillis()
                val e = DiaryEntry(now, now, cat.name, text.trim())
                Diary.list.update { it + e }
                text = ""
            },
            modifier = Modifier.fillMaxWidth(),
        )
        if (!Diary.list.loaded) return@ToolColumn
        HorizontalDivider()
        if (entries.isEmpty()) NoteCard(stringResource(Res.string.diary_empty))
        else {
            OutlinedTextField(
                query, { query = it.take(40) }, singleLine = true,
                label = { Text(stringResource(Res.string.diary_search)) },
                leadingIcon = { Icon(painterResource(Res.drawable.ic_search), null, modifier = Modifier.size(20.dp)) },
                modifier = Modifier.fillMaxWidth(),
            )
            ChoiceChips(listOf<Pair<DiaryCategory?, String>>(null to stringResource(Res.string.diary_all)) + DiaryCategory.entries.map { it to catNames.getValue(it) }, filter, { filter = it })
            val shown = Diary.search(entries, query, filter)
            Text(stringResource(Res.string.diary_count, shown.size), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (shown.isEmpty()) Text(stringResource(Res.string.diary_none_found), style = MaterialTheme.typography.bodyLarge)
            shown.forEach { e -> DiaryRow(e, lang, catNames.getValue(e.category)) { confirmDelete = e } }
            OutlinedButton(onClick = {
                copied = shareText(title, Diary.toText(title, entries, { formatDateTime(it, lang) }, { catNames.getValue(it) }))
            }) {
                Icon(painterResource(Res.drawable.ic_share), null, modifier = Modifier.size(18.dp))
                Text("  " + stringResource(Res.string.form_share))
            }
            if (copied) Text(stringResource(Res.string.form_copied), color = MaterialTheme.colorScheme.primary)
        }
        EncryptedNote()
    }
    confirmDelete?.let { e ->
        AlertDialog(
            onDismissRequest = { confirmDelete = null },
            text = { Text(stringResource(Res.string.diary_delete_q), style = MaterialTheme.typography.bodyLarge) },
            confirmButton = { Button(onClick = { Diary.list.update { l -> l.filter { it.id != e.id } }; confirmDelete = null }) { Text(stringResource(Res.string.delete)) } },
            dismissButton = { TextButton(onClick = { confirmDelete = null }) { Text(stringResource(Res.string.cancel)) } },
        )
    }
    LaunchedEffect(copied) { if (copied) { delay(2500); copied = false } }
}

@Composable
private fun DiaryRow(e: DiaryEntry, lang: String, catName: String, onDelete: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    val accent: Color = when (e.category) {
        DiaryCategory.INCIDENT -> cs.tertiary
        DiaryCategory.SYMPTOM -> cs.error
        DiaryCategory.MEDICATION -> cs.primary
        DiaryCategory.NOTE -> cs.onSurfaceVariant
    }
    Card(
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = cs.surfaceContainer),
        modifier = Modifier.fillMaxWidth().border(1.dp, cs.outlineVariant, RoundedCornerShape(14.dp)),
    ) {
        Row(Modifier.padding(start = 14.dp, top = 10.dp, bottom = 10.dp, end = 4.dp), verticalAlignment = Alignment.Top) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(formatDateTime(e.time, lang) + " · " + catName, style = MaterialTheme.typography.labelLarge, color = accent)
                Text(e.text, style = MaterialTheme.typography.bodyLarge)
            }
            IconButton(onClick = onDelete) {
                Icon(painterResource(Res.drawable.ic_trash), stringResource(Res.string.delete), tint = cs.onSurfaceVariant)
            }
        }
    }
}
