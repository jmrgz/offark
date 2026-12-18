package org.offark.app.tools.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.decodeToImageBitmap
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.stringResource
import org.offark.app.data.AppSettings
import org.offark.app.generated.resources.*
import org.offark.app.platform.SecurePlanStore
import org.offark.app.platform.formatDateTime
import org.offark.app.tools.DocCategory
import org.offark.app.tools.DocMeta
import org.offark.app.tools.DocVault
import org.offark.app.tools.Documents
import org.offark.app.tools.NoScreenshots
import org.offark.app.tools.rememberDocPicker

/** F63: photos of important papers, encrypted on the phone. A list, a form to add one, and the pages of one. */
@Composable
fun DocumentsTool() {
    NoScreenshots()
    val vault = Documents.vault
    LaunchedEffect(Unit) { vault.load() }
    var adding by remember { mutableStateOf(false) }
    var openId by remember { mutableStateOf<String?>(null) }
    val open = openId?.let { id -> vault.items.firstOrNull { it.id == id } }
    when {
        adding -> AddDocument(onDone = { adding = false })
        open != null -> DocumentPages(open, onBack = { openId = null })
        else -> DocumentList(onAdd = { adding = true }, onOpen = { openId = it.id })
    }
}

@Composable
private fun DocumentList(onAdd: () -> Unit, onOpen: (DocMeta) -> Unit) {
    val vault = Documents.vault
    val lang = AppSettings.effectiveLanguage
    val names = DocCategory.entries.associateWith { stringResource(docCatName(it)) }
    var query by remember { mutableStateOf("") }
    ToolColumn {
        Text(stringResource(Res.string.docs_intro), style = MaterialTheme.typography.bodyLarge)
        BigButton(stringResource(Res.string.docs_add), onClick = onAdd, modifier = Modifier.fillMaxWidth())
        if (!vault.loaded) { CircularProgressIndicator(); return@ToolColumn }
        val items = vault.items
        if (items.isEmpty()) NoteCard(stringResource(Res.string.docs_empty))
        else {
            if (items.size > 4) OutlinedTextField(query, { query = it.take(40) }, singleLine = true,
                label = { Text(stringResource(Res.string.docs_search)) }, modifier = Modifier.fillMaxWidth())
            val shown = DocVault.search(items, query) { names.getValue(it) }
            for ((cat, list) in shown.groupBy { DocCategory.of(it.category) }.entries.sortedBy { it.key.ordinal }) {
                SectionTitle(names.getValue(cat))
                list.forEach { d ->
                    Card(
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
                        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable { onOpen(d) },
                    ) {
                        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            PageThumb(d.id, 0, 64)
                            Column(Modifier.weight(1f)) {
                                Text(d.title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                                Text(stringResource(Res.string.docs_pages_date, d.pages, formatDateTime(d.added, lang)),
                                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                if (d.note.isNotBlank()) Text(d.note, style = MaterialTheme.typography.bodyMedium, maxLines = 2)
                            }
                        }
                    }
                }
            }
        }
        HorizontalDivider()
        Text(stringResource(if (SecurePlanStore.encrypted) Res.string.docs_private else Res.string.form_web_banner),
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun AddDocument(onDone: () -> Unit) {
    val scope = rememberCoroutineScope()
    var cat by remember { mutableStateOf(DocCategory.ID) }
    var title by remember { mutableStateOf("") }
    var note by remember { mutableStateOf("") }
    val pages = remember { mutableStateListOf<ByteArray>() }
    var failed by remember { mutableStateOf(false) }
    var saving by remember { mutableStateOf(false) }
    val picker = rememberDocPicker(
        onPages = { failed = false; pages.addAll(it.take(DocVault.MAX_PAGES - pages.size)) },
        onFailed = { failed = true },
    )
    ToolColumn {
        SectionTitle(stringResource(Res.string.docs_add))
        ChoiceChips(DocCategory.entries.map { it to stringResource(docCatName(it)) }, cat, { cat = it })
        OutlinedTextField(title, { title = it.take(DocVault.MAX_TITLE) }, singleLine = true, modifier = Modifier.fillMaxWidth(),
            label = { Text(stringResource(Res.string.docs_title)) }, placeholder = { Text(stringResource(Res.string.docs_title_hint)) })
        OutlinedTextField(note, { note = it.take(DocVault.MAX_NOTE) }, minLines = 2, modifier = Modifier.fillMaxWidth(),
            label = { Text(stringResource(Res.string.docs_note)) }, placeholder = { Text(stringResource(Res.string.docs_note_hint)) })
        Text(stringResource(Res.string.docs_pages_n, pages.size), style = MaterialTheme.typography.titleSmall)
        if (pages.isNotEmpty()) Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            pages.forEachIndexed { i, bytes ->
                Box(contentAlignment = Alignment.TopEnd) {
                    BytesImage(bytes, Modifier.size(96.dp))
                    TextButton(onClick = { pages.removeAt(i) }) { Text("✕") }
                }
            }
        }
        if (picker.available) Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = picker.takePhoto, enabled = pages.size < DocVault.MAX_PAGES, modifier = Modifier.weight(1f).heightIn(min = 56.dp)) {
                Icon(painterResource(Res.drawable.ic_camera), null, modifier = Modifier.size(18.dp)); Text("  " + stringResource(Res.string.docs_photo))
            }
            OutlinedButton(onClick = picker.pickImages, enabled = pages.size < DocVault.MAX_PAGES, modifier = Modifier.weight(1f).heightIn(min = 56.dp)) {
                Text(stringResource(Res.string.docs_gallery))
            }
        } else NoteCard(stringResource(Res.string.form_web_banner))
        if (failed) Text(stringResource(Res.string.docs_failed), color = MaterialTheme.colorScheme.error)
        Text(stringResource(Res.string.docs_tip), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(
                onClick = {
                    saving = true
                    scope.launch {
                        Documents.vault.add(title, cat, pages.toList(), note)
                        saving = false; onDone()
                    }
                },
                enabled = !saving && title.isNotBlank() && pages.isNotEmpty(), modifier = Modifier.heightIn(min = 56.dp),
            ) { Text(stringResource(Res.string.docs_save)) }
            TextButton(onClick = onDone, modifier = Modifier.heightIn(min = 56.dp)) { Text(stringResource(Res.string.cancel)) }
        }
    }
}

@Composable
private fun DocumentPages(d: DocMeta, onBack: () -> Unit) {
    val scope = rememberCoroutineScope()
    val lang = AppSettings.effectiveLanguage
    var confirm by remember { mutableStateOf(false) }
    ToolColumn {
        TextButton(onClick = onBack) { Text("← " + stringResource(Res.string.docs_all)) }
        Text(d.title, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
        Text(stringResource(docCatName(DocCategory.of(d.category))) + " · " + stringResource(Res.string.docs_pages_date, d.pages, formatDateTime(d.added, lang)),
            style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (d.note.isNotBlank()) Text(d.note, style = MaterialTheme.typography.bodyLarge)
        for (n in 0 until d.pages) PageImage(d.id, n)
        OutlinedButton(onClick = { confirm = true }) { Text(stringResource(Res.string.docs_delete)) }
    }
    if (confirm) AlertDialog(
        onDismissRequest = { confirm = false },
        text = { Text(stringResource(Res.string.docs_delete_q, d.title), style = MaterialTheme.typography.bodyLarge) },
        confirmButton = { Button(onClick = { confirm = false; scope.launch { Documents.vault.delete(d.id); onBack() } }) { Text(stringResource(Res.string.delete)) } },
        dismissButton = { TextButton(onClick = { confirm = false }) { Text(stringResource(Res.string.cancel)) } },
    )
}

/** Reads and decrypts one page off the main thread. */
@Composable
private fun rememberPage(id: String, n: Int): ImageBitmap? = produceState<ImageBitmap?>(null, id, n) {
    value = withContext(Dispatchers.Default) { Documents.vault.page(id, n)?.let { runCatching { it.decodeToImageBitmap() }.getOrNull() } }
}.value

@Composable
private fun PageImage(id: String, n: Int) {
    val img = rememberPage(id, n)
    if (img == null) Box(Modifier.fillMaxWidth().heightIn(min = 120.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
    else Image(img, null, contentScale = ContentScale.FillWidth, modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)))
}

@Composable
private fun PageThumb(id: String, n: Int, sizeDp: Int) {
    val img = rememberPage(id, n)
    Box(Modifier.size(sizeDp.dp).clip(RoundedCornerShape(8.dp))) {
        if (img != null) Image(img, null, contentScale = ContentScale.Crop, modifier = Modifier.size(sizeDp.dp))
    }
}

@Composable
private fun BytesImage(bytes: ByteArray, modifier: Modifier) {
    val img = remember(bytes) { runCatching { bytes.decodeToImageBitmap() }.getOrNull() }
    if (img != null) Image(img, null, contentScale = ContentScale.Crop, modifier = modifier.clip(RoundedCornerShape(8.dp)))
}

private fun docCatName(c: DocCategory): StringResource = when (c) {
    DocCategory.ID -> Res.string.docs_cat_id
    DocCategory.HEALTH -> Res.string.docs_cat_health
    DocCategory.INSURANCE -> Res.string.docs_cat_insurance
    DocCategory.PROPERTY -> Res.string.docs_cat_property
    DocCategory.MONEY -> Res.string.docs_cat_money
    DocCategory.FAMILY -> Res.string.docs_cat_family
    DocCategory.OTHER -> Res.string.docs_cat_other
}
