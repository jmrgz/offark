package org.offark.app.share

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.stringResource
import org.offark.app.data.AppSettings
import org.offark.app.data.formatBytes
import org.offark.app.generated.resources.*
import org.offark.app.kit.KitEngine
import org.offark.app.kit.rememberNotificationPermissionRequest
import org.offark.app.messages.QrScan
import org.offark.app.messages.rememberQrReader
import org.offark.app.tools.ui.NoteCard

/**
 * "Recibir de otro móvil" (F36): the address (typed, or read from a photo of the sender's QR), the list
 * of what the other phone offers (nothing ticked), and the downloads with progress. Downloads keep going
 * with the screen off, in another app or after leaving this screen (Android: a foreground service with a
 * notification); coming back shows where they are. "Pausar" (or "Parar" in the notification) keeps the
 * partial files, so "Descargar" again carries on.
 */
@Composable
internal fun ReceivePanel() {
    val st = ReceiveModel.status
    val lang = AppSettings.effectiveLanguage
    var address by remember { mutableStateOf(st.address) }
    var ticked by remember { mutableStateOf(emptySet<String>()) }
    var qrNote by remember { mutableStateOf<String?>(null) }
    val noQr = stringResource(Res.string.recv_qr_none)
    val reader = rememberQrReader { scan ->
        when (scan) {
            is QrScan.Found -> { address = scan.text.trim(); qrNote = null; ticked = emptySet(); LocalReceive.connect(address) }
            QrScan.NotFound -> qrNote = noQr
            else -> {}
        }
    }
    // The progress notification needs POST_NOTIFICATIONS on Android 13+: asked once, before the first
    // download; if it is denied the download runs the same, only without the notification.
    var askedFor by remember { mutableStateOf(emptySet<String>()) }
    val askNotif = rememberNotificationPermissionRequest { LocalReceive.download(askedFor) }
    val startDownload: (Set<String>) -> Unit = { ids ->
        if (!notificationAsked && KitEngine.notificationPermissionNeeded() != null) {
            notificationAsked = true; askedFor = ids; askNotif()
        } else LocalReceive.download(ids)
    }

    Text(stringResource(Res.string.recv_title), style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)

    if (st.phase != ReceivePhase.LISTED) {
        Text(stringResource(Res.string.recv_intro), style = MaterialTheme.typography.bodyLarge)
        OutlinedTextField(
            value = address, onValueChange = { address = it.take(100) }, singleLine = true,
            label = { Text(stringResource(Res.string.recv_address)) },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Go),
            keyboardActions = KeyboardActions(onGo = { LocalReceive.connect(address) }),
            modifier = Modifier.fillMaxWidth(),
        )
        Button(
            onClick = { ticked = emptySet(); LocalReceive.connect(address) },
            enabled = address.isNotBlank() && st.phase != ReceivePhase.CONNECTING,
            modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp),
        ) { Text(stringResource(if (st.phase == ReceivePhase.CONNECTING) Res.string.recv_connecting else Res.string.recv_connect)) }
        if (reader.available) Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            OutlinedButton(onClick = reader.takePhoto, modifier = Modifier.weight(1f).heightIn(min = 48.dp)) {
                Icon(painterResource(Res.drawable.ic_camera), null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text(stringResource(Res.string.recv_scan))
            }
            OutlinedButton(onClick = reader.pickImage, modifier = Modifier.weight(1f).heightIn(min = 48.dp)) {
                Icon(painterResource(Res.drawable.ic_image), null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text(stringResource(Res.string.recv_pick))
            }
        }
        qrNote?.let { NoteCard(it, warning = true) }
        if (st.phase == ReceivePhase.FAILED) st.error?.let { NoteCard(stringResource(errorText(it)), warning = true) }
        return
    }

    // What the other phone offers
    Text(
        if (st.offer.isEmpty()) stringResource(Res.string.recv_offer_empty) else stringResource(Res.string.recv_offer, st.offer.size),
        style = MaterialTheme.typography.bodyLarge,
    )
    Text(st.address, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedButton(onClick = { LocalReceive.connect(st.address) }, enabled = !st.running, modifier = Modifier.heightIn(min = 48.dp)) {
            Icon(painterResource(Res.drawable.ic_refresh), null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(6.dp))
            Text(stringResource(Res.string.recv_reload))
        }
        OutlinedButton(onClick = { ticked = emptySet(); LocalReceive.reset() }, enabled = !st.running, modifier = Modifier.heightIn(min = 48.dp)) {
            Text(stringResource(Res.string.recv_other))
        }
    }
    val hasMaps = st.offer.any { it.type == "pmtiles" && !SharePolicy.isPersonal(it) }
    val hasFiles = st.offer.any { it.type != "pmtiles" && !SharePolicy.isPersonal(it) }
    if (st.offer.any { SharePolicy.isPersonal(it) }) NoteCard(stringResource(Res.string.recv_mine_note, st.senderName))
    if (hasMaps) Text(stringResource(if (st.mapsOnCard) Res.string.recv_dest_maps_card else Res.string.recv_dest_maps), style = MaterialTheme.typography.bodySmall)
    if (hasFiles) Text(
        st.kitName?.let { stringResource(Res.string.recv_dest_kit, it) } ?: stringResource(Res.string.recv_dest_downloads),
        style = MaterialTheme.typography.bodySmall,
    )

    for (item in st.offer) {
        val s = st.items[item.id]
        val done = s?.status == ReceiveItemStatus.DONE
        Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer), modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.padding(horizontal = 8.dp, vertical = 4.dp)) {
                CheckItem(
                    item.title.ifBlank { item.file }, "${itemLabel(item)} · ${formatBytes(item.size, lang)}" + destination(item, st),
                    checked = done || item.id in ticked || (st.running && item.id in st.batch && s != null && s.status in ACTIVE),
                    enabled = !done && !st.running,
                    extra = { if (s != null) ItemProgress(item, s, lang) },
                ) { on -> ticked = if (on) ticked + item.id else ticked - item.id }
            }
        }
    }

    val pending = st.offer.filter { it.id in ticked && st.items[it.id]?.status != ReceiveItemStatus.DONE }
    if (st.running) {
        OutlinedButton(onClick = { LocalReceive.pause() }, modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp)) {
            Icon(painterResource(Res.drawable.ic_pause), null, modifier = Modifier.size(20.dp))
            Spacer(Modifier.width(8.dp))
            Text(stringResource(Res.string.recv_pause))
        }
    } else if (st.offer.isNotEmpty()) {
        Button(
            onClick = { startDownload(pending.map { it.id }.toSet()) }, enabled = pending.isNotEmpty(),
            modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp),
        ) {
            Icon(painterResource(Res.drawable.ic_download), null, modifier = Modifier.size(20.dp))
            Spacer(Modifier.width(8.dp))
            Text(stringResource(Res.string.recv_download, formatBytes(pending.sumOf { it.size }, lang)))
        }
    }
    Text(stringResource(Res.string.recv_resume_note), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    if (st.offer.any { it.type == "apk" }) Text(stringResource(Res.string.recv_apk_note), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

/** Items of the running round (after the screen is opened again the ticks are gone, these stay ticked). */
private val ACTIVE = setOf(ReceiveItemStatus.WAITING, ReceiveItemStatus.DOWNLOADING, ReceiveItemStatus.VERIFYING)

/** The notification permission is asked at most once per app session. */
private var notificationAsked = false

@Composable
private fun ItemProgress(item: ShareItem, s: ReceiveItemState, lang: String) {
    val of = formatBytes(item.size, lang)
    val frac = if (item.size > 0) (s.doneBytes.toFloat() / item.size).coerceIn(0f, 1f) else 0f
    val (text, bar) = when (s.status) {
        ReceiveItemStatus.WAITING -> stringResource(Res.string.recv_waiting) to false
        ReceiveItemStatus.DOWNLOADING -> stringResource(Res.string.recv_downloading, formatBytes(s.doneBytes, lang), of) to true
        ReceiveItemStatus.VERIFYING -> stringResource(Res.string.recv_verifying) to true
        ReceiveItemStatus.PAUSED -> stringResource(Res.string.recv_paused, formatBytes(s.doneBytes, lang), of) to true
        ReceiveItemStatus.DONE -> (
            if (s.place == ReceivePlace.MY_MAP) stringResource(Res.string.recv_done_my_map, s.routes, s.points)
            else stringResource(
                when (s.place) {
                    ReceivePlace.MAPS, ReceivePlace.MAPS_CARD -> Res.string.recv_done_maps
                    ReceivePlace.KIT -> Res.string.recv_done_kit
                    else -> Res.string.recv_done_downloads
                }
            )
            ) to false
        ReceiveItemStatus.FAILED -> stringResource(errorText(s.error ?: ReceiveError.WRITE)) to false
    }
    if (bar) LinearProgressIndicator(progress = { frac }, modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp))
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(
            text, style = MaterialTheme.typography.bodySmall,
            color = when (s.status) {
                ReceiveItemStatus.FAILED -> MaterialTheme.colorScheme.error
                ReceiveItemStatus.DONE -> MaterialTheme.colorScheme.primary
                else -> MaterialTheme.colorScheme.onSurfaceVariant
            },
        )
    }
}

private fun errorText(e: ReceiveError) = when (e) {
    ReceiveError.ADDRESS -> Res.string.recv_err_address
    ReceiveError.UNREACHABLE -> Res.string.recv_err_unreachable
    ReceiveError.NOT_OFFARK -> Res.string.recv_err_not_offark
    ReceiveError.TOO_NEW -> Res.string.recv_err_too_new
    ReceiveError.CUT -> Res.string.recv_err_cut
    ReceiveError.HASH -> Res.string.recv_err_hash
    ReceiveError.NO_SPACE -> Res.string.recv_err_no_space
    ReceiveError.NOT_MAP -> Res.string.recv_err_not_map
    ReceiveError.NOT_GPX -> Res.string.recv_err_not_gpx
    ReceiveError.WRITE -> Res.string.recv_err_write
    ReceiveError.GONE -> Res.string.recv_err_gone
}

/** What an offered item is: content type, or "Ruta (GPX)", "Puntos (GPX)", "Archivo · video/mp4" for "Mis cosas". */
@Composable
internal fun itemLabel(item: ShareItem): String = when (item.kind) {
    SharePolicy.KIND_ROUTE -> stringResource(Res.string.share_type_route)
    SharePolicy.KIND_POINTS -> stringResource(Res.string.share_type_points)
    SharePolicy.KIND_FILE -> stringResource(Res.string.share_type_file) + if (item.mime.isNotEmpty()) " · ${item.mime}" else ""
    else -> typeLabel(item.type)
}

/** Where a personal item will go, shown before downloading. */
@Composable
private fun destination(item: ShareItem, st: ReceiveStatus): String = when (item.kind) {
    SharePolicy.KIND_ROUTE, SharePolicy.KIND_POINTS -> "\n" + stringResource(Res.string.recv_dest_my_map, st.senderName)
    SharePolicy.KIND_FILE -> "\n" + stringResource(Res.string.recv_dest_file)
    else -> ""
}
