package org.offark.app.messages.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.stringResource

import org.offark.app.generated.resources.*
import org.offark.app.messages.Ingest
import org.offark.app.messages.Messages
import org.offark.app.messages.PartialItem
import org.offark.app.messages.QrCode
import org.offark.app.messages.QrImage
import org.offark.app.messages.rememberQrImagesSaver
import org.offark.app.tools.ui.NoteCard

/*
 * F6b: long messages in several QR codes (messages/QrParts.kt, docs/DISENO_MESH.md §15).
 * Sender: the parts one by one, big, with previous/next and an optional automatic change.
 * Receiver: progress dialog after each part and the "half-read" list on the Messages home.
 */

/** Seconds between parts when they change by themselves. */
private const val AUTO_SECONDS = 5

/** The QR codes of a long message, one at a time. [links] has 2 or more `lxmpart://` links. */
@Composable
internal fun QrPartsPager(links: List<String>, fileBase: String) {
    val n = links.size
    var index by remember(links) { mutableIntStateOf(0) }
    var auto by remember { mutableStateOf(false) }
    if (auto) LaunchedEffect(index, n) {
        delay(AUTO_SECONDS * 1000L)
        index = (index + 1) % n
    }
    val label = stringResource(Res.string.msg_qr_n_of, index + 1, n)
    Text(
        label, style = MaterialTheme.typography.headlineMedium.copy(fontSize = 30.sp), fontWeight = FontWeight.Bold,
        color = MaterialTheme.colorScheme.primary, modifier = Modifier.fillMaxWidth(),
        textAlign = androidx.compose.ui.text.style.TextAlign.Center,
    )
    QrBox(links[index])
    LinearProgressIndicator(progress = { (index + 1f) / n }, modifier = Modifier.fillMaxWidth())
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
        OutlinedButton(
            onClick = { index = (index - 1 + n) % n }, modifier = Modifier.weight(1f).heightIn(min = 56.dp),
        ) {
            Icon(painterResource(Res.drawable.ic_chevron), null, Modifier.size(20.dp).rotate(180f)); Spacer(Modifier.width(6.dp))
            Text(stringResource(Res.string.msg_prev))
        }
        Button(onClick = { index = (index + 1) % n }, modifier = Modifier.weight(1f).heightIn(min = 56.dp)) {
            Text(stringResource(Res.string.msg_next)); Spacer(Modifier.width(6.dp))
            Icon(painterResource(Res.drawable.ic_chevron), null, Modifier.size(20.dp))
        }
    }
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
        Text(stringResource(Res.string.msg_auto_advance, AUTO_SECONDS), style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
        Switch(checked = auto, onCheckedChange = { auto = it })
    }
    NoteCard(stringResource(Res.string.msg_parts_help, n), icon = Res.drawable.ic_qr)
    SaveAllButton(links, fileBase)
}

@Composable
private fun SaveAllButton(links: List<String>, fileBase: String) {
    var note by remember { mutableStateOf<String?>(null) }
    val failed = stringResource(Res.string.msg_save_failed)
    val savedLabel = Res.string.msg_saved_n
    var savedCount by remember { mutableStateOf<Int?>(null) }
    val saver = rememberQrImagesSaver { count -> savedCount = count; note = if (count == 0) failed else null }
    if (saver == null) return
    val n = links.size
    val labels = (1..n).map { stringResource(Res.string.msg_qr_n_of, it, n) }
    OutlinedButton(
        onClick = {
            val images = links.mapIndexedNotNull { i, link ->
                (QrCode.encode(link, QrCode.Ecc.M, 25) ?: QrCode.encode(link, QrCode.Ecc.L))
                    ?.let { QrImage(it, "$fileBase-${i + 1}-de-$n.png", labels[i]) }
            }
            saver(images)
        },
        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
    ) {
        Icon(painterResource(Res.drawable.ic_download), null, Modifier.size(20.dp)); Spacer(Modifier.width(8.dp))
        Text(stringResource(Res.string.msg_save_all, n))
    }
    val c = savedCount
    val text = note ?: if (c != null && c > 0) stringResource(savedLabel, c) else null
    text?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.primary) }
}

/** Result of reading one part: "2 de 4 recibidos", what is missing, and a button for the next photo. */
@Composable
internal fun PartIngestDialog(r: Ingest, onNext: (() -> Unit)?, onDismiss: () -> Unit) {
    val p = r as? Ingest.PartProgress
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(painterResource(if (p != null) Res.drawable.ic_qr else Res.drawable.ic_alert), null, Modifier.size(32.dp)) },
        title = p?.let { { Text(stringResource(Res.string.msg_part_got, it.item.got, it.item.total)) } },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                when (r) {
                    is Ingest.PartProgress -> {
                        LinearProgressIndicator(progress = { r.item.got.toFloat() / r.item.total }, modifier = Modifier.fillMaxWidth())
                        if (r.duplicate) Text(stringResource(Res.string.msg_part_dup), style = MaterialTheme.typography.bodyLarge)
                        Text(stringResource(Res.string.msg_part_missing, r.item.missing.joinToString(", ")), style = MaterialTheme.typography.bodyLarge)
                        r.other?.let { o ->
                            Text(stringResource(Res.string.msg_part_other, o.got, o.total), style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                    Ingest.PartsMismatch -> Text(stringResource(Res.string.msg_parts_mismatch), style = MaterialTheme.typography.bodyLarge)
                    Ingest.PartNewer -> Text(stringResource(Res.string.msg_part_newer), style = MaterialTheme.typography.bodyLarge)
                    else -> Text(stringResource(Res.string.msg_part_damaged), style = MaterialTheme.typography.bodyLarge)
                }
            }
        },
        confirmButton = {
            if (onNext != null && r !is Ingest.PartNewer) Button(onClick = { onDismiss(); onNext() }) {
                Icon(painterResource(Res.drawable.ic_camera), null, Modifier.size(20.dp)); Spacer(Modifier.width(8.dp))
                Text(stringResource(Res.string.msg_part_next))
            } else TextButton(onClick = onDismiss) { Text(stringResource(Res.string.msg_close)) }
        },
        dismissButton = if (onNext != null && r !is Ingest.PartNewer) ({ TextButton(onClick = onDismiss) { Text(stringResource(Res.string.msg_close)) } }) else null,
    )
}

/** Messages home: long messages whose QR codes are still being photographed. */
@Composable
internal fun PartialsCard(onNext: (() -> Unit)?) {
    val items: List<PartialItem> = Messages.partials.sortedByDescending { it.lastAt }
    if (items.isEmpty()) return
    val scope = rememberCoroutineScope()
    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer), modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(stringResource(Res.string.msg_partials), style = MaterialTheme.typography.titleSmall)
            items.forEach { p ->
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(stringResource(Res.string.msg_partial_row, p.got, p.total, p.missing.joinToString(", ")), style = MaterialTheme.typography.bodyLarge)
                        LinearProgressIndicator(progress = { p.got.toFloat() / p.total }, modifier = Modifier.fillMaxWidth())
                    }
                    IconButton(onClick = { scope.launch { Messages.deletePartial(p.id) } }) {
                        Icon(painterResource(Res.drawable.ic_trash), stringResource(Res.string.msg_delete))
                    }
                }
            }
            Text(stringResource(Res.string.msg_partial_help), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (onNext != null) {
                @OptIn(ExperimentalLayoutApi::class)
                FlowRow {
                    Button(onClick = onNext, modifier = Modifier.heightIn(min = 48.dp)) {
                        Icon(painterResource(Res.drawable.ic_camera), null, Modifier.size(20.dp)); Spacer(Modifier.width(8.dp))
                        Text(stringResource(Res.string.msg_part_next))
                    }
                }
            }
        }
    }
}
