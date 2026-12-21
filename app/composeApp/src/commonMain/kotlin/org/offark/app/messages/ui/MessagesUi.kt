package org.offark.app.messages.ui

import androidx.compose.foundation.Canvas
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
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.flow.filterIsInstance
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import org.jetbrains.compose.resources.DrawableResource
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.stringResource
import org.offark.app.data.AppSettings
import org.offark.app.generated.resources.*
import org.offark.app.messages.CarriedItem
import org.offark.app.messages.Contact
import org.offark.app.messages.InboxItem
import org.offark.app.messages.IncomingLinks
import org.offark.app.messages.Ingest
import org.offark.app.messages.Lxmf
import org.offark.app.messages.Messages
import org.offark.app.messages.MsgKind
import org.offark.app.messages.QrCode
import org.offark.app.messages.QrParts
import org.offark.app.messages.QrScan
import org.offark.app.messages.SentItem
import org.offark.app.messages.hexToBytes
import org.offark.app.messages.rememberQrImageSaver
import org.offark.app.messages.rememberQrReader
import org.offark.app.messages.toHex
import org.offark.app.platform.formatDateTime
import org.offark.app.platform.formatTime
import org.offark.app.platform.nowMillis
import org.offark.app.platform.shareText
import org.offark.app.tools.Device
import org.offark.app.tools.GeoFix
import org.offark.app.tools.GpsEvent
import org.offark.app.tools.KeepScreenOn
import org.offark.app.tools.LocationPermission
import org.offark.app.tools.MaxBrightness
import org.offark.app.tools.ToolsData
import org.offark.app.tools.algo.Coords
import org.offark.app.tools.rememberLocationPermissionRequest
import org.offark.app.tools.ui.BigButton
import org.offark.app.tools.ui.NoteCard
import org.offark.app.tools.ui.OnlyAndroidCard
import org.offark.app.tools.ui.ToolColumn
import org.offark.app.tools.ui.ago
import org.offark.app.ui.AppTheme
import org.offark.app.ui.LocalAppTheme
import org.offark.app.ui.LocalBrand
import org.offark.app.ui.NavRow

/*
 * Messages (F6-F7, docs/DISENO_COMUNICACION.md §3). Opened as the tool `tool:mensajes`; each view is a
 * separate back-stack entry (`tool:mensajes?v=contacts`, `?v=qr&sent=<id>`, …) so the app's Back
 * arrow and the system back gesture work as everywhere else.
 */

/** Set by AppRoot: push / pop screens on the app's back stack. */
object MessagesNav {
    var open: (String) -> Unit = {}
    var back: () -> Unit = {}
    fun view(v: String, vararg params: Pair<String, String>) =
        open("tool:mensajes?v=$v" + params.joinToString("") { "&${it.first}=${it.second}" })
}

@Composable
fun MessagesTool(params: Map<String, String>) {
    if (!Messages.available) { WebPreview(); return }
    LaunchedEffect(Unit) { if (!Messages.loaded) Messages.load() }
    if (!Messages.loaded) {
        Box(Modifier.fillMaxWidth().padding(48.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
        return
    }
    // DM2: the first time Messages opens, explain the mesh and offer to switch it on (once).
    if (params["v"] == null && org.offark.app.mesh.MeshPlatform.supported && !org.offark.app.mesh.MeshPrefs.asked) LaunchedEffect(Unit) {
        org.offark.app.mesh.MeshPrefs.markAsked()
        MessagesNav.view("mesh-intro")
    }
    when (params["v"]) {
        "mesh-intro" -> MeshIntroView()
        "mesh-battery" -> MeshBatteryView()
        "mesh" -> MeshView()
        "mesh-test" -> MeshTestView()
        "mesh-diag" -> MeshDiagView()
        "mycontact" -> MyContactView()
        "contacts" -> ContactsView()
        "compose" -> ComposeView(MsgKind.of(params["k"]), params["to"], params["pt"])
        "qr" -> QrViewScreen(params["sent"], params["carried"])
        "msg" -> MessageView(params["id"] ?: "")
        "carried" -> CarriedView()
        "sent" -> SentView()
        else -> HomeView()
    }
}

// ---------------------------------------------------------------------------
// Reading QR codes / text: shared by Home and Contacts
// ---------------------------------------------------------------------------

private class Reading(val reader: org.offark.app.messages.QrReader, val paste: () -> Unit, val live: (() -> Unit)?) {
    /** The best way to read the next code: the live camera where there is one, else a photo. */
    val next: (() -> Unit)? get() = live ?: reader.takePhoto.takeIf { reader.available }
}

/** Reader launchers + the result dialogs (new message, carried, new contact, errors). */
@Composable
private fun rememberReading(): Reading {
    val scope = rememberCoroutineScope()
    var result by remember { mutableStateOf<Ingest?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var pasting by remember { mutableStateOf(false) }
    var scanning by remember { mutableStateOf(false) }
    val camDenied = stringResource(Res.string.msg_live_denied)
    val askCamera = org.offark.app.sentinel.rememberCameraPermissionRequest { ok -> if (ok) scanning = true else error = camDenied }
    val noQr = stringResource(Res.string.msg_result_noqr)
    val noCamera = stringResource(Res.string.msg_result_nocamera)
    val handle: (String) -> Unit = { text -> scope.launch { result = Messages.ingest(text) } }
    val reader = rememberQrReader { scan ->
        when (scan) {
            is QrScan.Found -> handle(scan.text)
            QrScan.NotFound -> error = noQr
            QrScan.NoCamera -> error = noCamera
            QrScan.Cancelled -> {}
        }
    }
    // lxm:// / lxma:// links that opened the app
    val pending = IncomingLinks.pending
    LaunchedEffect(pending) { if (pending != null) { IncomingLinks.pending = null; handle(pending) } }

    val live: (() -> Unit)? = if (org.offark.app.qrfile.QrCamera.supported) {
        { if (org.offark.app.sentinel.SentinelPlatform.cameraPermission()) scanning = true else askCamera() }
    } else null
    if (scanning) LiveQrScanDialog(onText = { scanning = false; handle(it) }, onClose = { scanning = false })
    val next = live ?: reader.takePhoto.takeIf { reader.available }
    result?.let { r ->
        if (r is Ingest.PartProgress || r is Ingest.PartsMismatch || r is Ingest.PartDamaged || r is Ingest.PartNewer) {
            PartIngestDialog(r, onNext = next) { result = null }
        } else IngestDialog(r) { result = null }
    }
    error?.let { e ->
        AlertDialog(
            onDismissRequest = { error = null },
            text = { Text(e, style = MaterialTheme.typography.bodyLarge) },
            confirmButton = { TextButton(onClick = { error = null }) { Text(stringResource(Res.string.msg_close)) } },
        )
    }
    if (pasting) PasteDialog(onDismiss = { pasting = false }) { pasting = false; handle(it) }
    return remember(reader) { Reading(reader, paste = { pasting = true }, live = live) }
}

@Composable
private fun ReadButtons(reading: Reading) {
    @OptIn(ExperimentalLayoutApi::class)
    reading.live?.let { scan ->
        Button(onClick = scan, modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp)) {
            Icon(painterResource(Res.drawable.ic_qr), null, Modifier.size(22.dp)); Spacer(Modifier.width(8.dp))
            Text(stringResource(Res.string.msg_live_scan), style = MaterialTheme.typography.titleMedium)
        }
    }
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedButton(onClick = reading.reader.takePhoto, modifier = Modifier.heightIn(min = 48.dp)) {
            Icon(painterResource(Res.drawable.ic_camera), null, Modifier.size(20.dp)); Spacer(Modifier.width(8.dp))
            Text(stringResource(Res.string.msg_take_photo))
        }
        OutlinedButton(onClick = reading.reader.pickImage, modifier = Modifier.heightIn(min = 48.dp)) {
            Icon(painterResource(Res.drawable.ic_image), null, Modifier.size(20.dp)); Spacer(Modifier.width(8.dp))
            Text(stringResource(Res.string.msg_pick_image))
        }
        OutlinedButton(onClick = reading.paste, modifier = Modifier.heightIn(min = 48.dp)) {
            Icon(painterResource(Res.drawable.ic_paste), null, Modifier.size(20.dp)); Spacer(Modifier.width(8.dp))
            Text(stringResource(Res.string.msg_paste))
        }
    }
}

@Composable
private fun PasteDialog(onDismiss: () -> Unit, onRead: (String) -> Unit) {
    @Suppress("DEPRECATION")
    val clipboard = LocalClipboardManager.current
    var text by remember { mutableStateOf(clipboard.getText()?.text?.takeIf { it.contains("://") } ?: "") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(Res.string.msg_paste)) },
        text = {
            OutlinedTextField(
                value = text, onValueChange = { text = it },
                placeholder = { Text(stringResource(Res.string.msg_paste_hint)) },
                minLines = 3, maxLines = 6, modifier = Modifier.fillMaxWidth(),
            )
        },
        confirmButton = { Button(onClick = { onRead(text) }, enabled = text.isNotBlank()) { Text(stringResource(Res.string.msg_read)) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(Res.string.cancel)) } },
    )
}

@Composable
private fun IngestDialog(r: Ingest, onDismiss: () -> Unit) {
    if (r is Ingest.ContactLink) { AddContactDialog(r.publicKey, onDismiss); return }
    if (r is Ingest.Point) { ScannedPointDialog(r.point, onDismiss); return }
    val text = when (r) {
        is Ingest.NewMessage -> stringResource(Res.string.msg_result_new, senderName(r.item.from))
        is Ingest.Duplicate -> stringResource(Res.string.msg_result_dup)
        is Ingest.Carried -> if (r.fresh) stringResource(Res.string.msg_result_carried, recipientName(r.item.dest))
            else stringResource(Res.string.msg_result_carried_dup)
        Ingest.CarriedFull -> stringResource(Res.string.msg_result_full)
        Ingest.Corrupt -> stringResource(Res.string.msg_result_corrupt)
        else -> stringResource(Res.string.msg_result_none)
    }
    val openId = (r as? Ingest.NewMessage)?.item?.id ?: (r as? Ingest.Duplicate)?.item?.id
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = {
            val ic = when (r) {
                is Ingest.NewMessage -> Res.drawable.ic_inbox
                is Ingest.Carried -> Res.drawable.ic_package
                else -> Res.drawable.ic_alert
            }
            Icon(painterResource(ic), null, Modifier.size(32.dp))
        },
        text = { Text(text, style = MaterialTheme.typography.bodyLarge) },
        confirmButton = {
            if (openId != null) Button(onClick = { onDismiss(); MessagesNav.view("msg", "id" to openId) }) { Text(stringResource(Res.string.msg_read)) }
            else TextButton(onClick = onDismiss) { Text(stringResource(Res.string.msg_close)) }
        },
        dismissButton = if (openId != null) ({ TextButton(onClick = onDismiss) { Text(stringResource(Res.string.msg_close)) } }) else null,
    )
}

/** M2c: a scanned point's QR (a `geo:` link): add it to «Mis puntos» or see it on the map. */
@Composable
private fun ScannedPointDialog(p: org.offark.app.messages.SharedPoint, onDismiss: () -> Unit) {
    val scope = rememberCoroutineScope()
    var added by remember { mutableStateOf(false) }
    val unnamed = stringResource(Res.string.pt_qr_unnamed)
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(painterResource(Res.drawable.ic_pin), null, Modifier.size(32.dp)) },
        title = { Text(p.name.ifBlank { unnamed }) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(Coords.toDecimal(p.lat, p.lon), style = MaterialTheme.typography.titleMedium, fontFamily = FontFamily.Monospace)
                if (added) Text(stringResource(Res.string.pt_added), color = MaterialTheme.colorScheme.primary)
            }
        },
        confirmButton = {
            Button(enabled = !added, onClick = { scope.launch { addSharedPoint(p.copy(name = p.name.ifBlank { unnamed })); added = true } }) { Text(stringResource(Res.string.pt_add)) }
        },
        dismissButton = {
            Row {
                TextButton(onClick = { onDismiss(); openMapAt(p.lat, p.lon) }) { Text(stringResource(Res.string.pt_on_map)) }
                TextButton(onClick = onDismiss) { Text(stringResource(Res.string.msg_close)) }
            }
        },
    )
}

@Composable
internal fun AddContactDialog(publicKey: ByteArray, onDismiss: () -> Unit) {
    val scope = rememberCoroutineScope()
    val me = Messages.identity
    val addr = Lxmf.deliveryAddress(publicKey).toHex()
    val existing = Messages.contact(addr)
    var name by remember { mutableStateOf(existing?.name ?: "") }
    val self = me != null && me.publicKey.contentEquals(publicKey)
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(painterResource(Res.drawable.ic_user_plus), null, Modifier.size(32.dp)) },
        title = { Text(stringResource(if (self) Res.string.msg_my_qr else Res.string.msg_contact_found)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (self) {
                    Text(stringResource(Res.string.msg_result_self), style = MaterialTheme.typography.bodyLarge)
                } else {
                    if (existing != null) Text(stringResource(Res.string.msg_contact_exists, existing.name), style = MaterialTheme.typography.bodyMedium)
                    Text(stringResource(Res.string.msg_contact_check), style = MaterialTheme.typography.bodyLarge)
                    Fingerprint(publicKey)
                    Text(Lxmf.prettyAddress(hexToBytes(addr)!!), fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                    OutlinedTextField(
                        value = name, onValueChange = { name = it.take(40) }, singleLine = true,
                        label = { Text(stringResource(Res.string.msg_contact_name)) }, modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        },
        confirmButton = {
            if (self) TextButton(onClick = onDismiss) { Text(stringResource(Res.string.msg_close)) }
            else Button(onClick = { scope.launch { Messages.addContact(publicKey, name); onDismiss() } }, enabled = name.isNotBlank()) {
                Text(stringResource(Res.string.msg_save))
            }
        },
        dismissButton = if (self) null else ({ TextButton(onClick = onDismiss) { Text(stringResource(Res.string.cancel)) } }),
    )
}

@Composable
internal fun Fingerprint(publicKey: ByteArray) {
    val fp = Lxmf.fingerprint(publicKey)
    Text(
        fp, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold, fontSize = 34.sp, letterSpacing = 2.sp,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.semantics { contentDescription = fp.toCharArray().joinToString(" ") },
    )
}

@Composable
private fun senderName(address: String): String = Messages.contact(address)?.name ?: stringResource(Res.string.msg_address_short, address.take(8))

@Composable
private fun recipientName(address: String): String = senderName(address)

// ---------------------------------------------------------------------------
// Home: actions, reader, inbox, links to the other views
// ---------------------------------------------------------------------------

@Composable
private fun HomeView() {
    val reading = rememberReading()
    val lang = AppSettings.effectiveLanguage
    // Owner, 21 nov 2026: the public board first (useful from minute one, no contacts needed);
    // private messages, "Estoy bien" / SOS to contacts and QR below.
    val board = remember(Messages.board.toList(), Messages.boardHidden.toList()) { org.offark.app.messages.Tablon.entries() }
    ToolColumn {
        MeshStatusLine()
        if (MeshNotes.justSent) NoteCard(stringResource(Res.string.mesh_sent_note), icon = Res.drawable.ic_send) {
            TextButton(onClick = { MeshNotes.justSent = false; MessagesNav.view("sent") }) { Text(stringResource(Res.string.msg_sent)) }
        }

        Section("📢 " + stringResource(Res.string.msg_board_title) + if (board.isNotEmpty()) " (${board.size})" else "")
        BoardPeopleButtons()
        if (board.isEmpty()) Text(stringResource(Res.string.msg_board_empty), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        // Dangers first, then the newest.
        board.sortedByDescending { it.notice.category == org.offark.app.mesh.BoardCategory.DANGER }.take(3).forEach { e -> NoticeCard(e, highlighted = false) }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            Button(onClick = { MessagesNav.open("tool:tablon?v=new") }, enabled = org.offark.app.messages.Tablon.canPost, modifier = Modifier.weight(1f).heightIn(min = 52.dp)) {
                Icon(painterResource(Res.drawable.ic_plus), null, Modifier.size(18.dp)); Spacer(Modifier.width(6.dp))
                Text(stringResource(Res.string.tb_new), textAlign = androidx.compose.ui.text.style.TextAlign.Center)
            }
            OutlinedButton(onClick = { MessagesNav.open("tool:tablon") }, modifier = Modifier.weight(1f).heightIn(min = 52.dp)) {
                Text(stringResource(Res.string.msg_board_all), textAlign = androidx.compose.ui.text.style.TextAlign.Center)
            }
        }

        HorizontalDivider(Modifier.padding(top = 8.dp))
        Section("✉️ " + stringResource(Res.string.msg_private))
        Text(stringResource(Res.string.msg_intro), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        OutlinedButton(onClick = { startCompose(MsgKind.TEXT) }, modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp)) {
            Icon(painterResource(Res.drawable.ic_send), null, Modifier.size(20.dp)); Spacer(Modifier.width(8.dp))
            Text(stringResource(Res.string.msg_write), style = MaterialTheme.typography.titleMedium)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            OutlinedButton(onClick = { startCompose(MsgKind.OK) }, modifier = Modifier.weight(1f).heightIn(min = 48.dp)) {
                Icon(painterResource(Res.drawable.ic_check_circle), null, Modifier.size(18.dp)); Spacer(Modifier.width(6.dp))
                Text(stringResource(Res.string.msg_ok_button), textAlign = androidx.compose.ui.text.style.TextAlign.Center)
            }
            OutlinedButton(onClick = { startCompose(MsgKind.SOS) }, modifier = Modifier.weight(1f).heightIn(min = 48.dp)) {
                Icon(painterResource(Res.drawable.ic_pin), null, Modifier.size(18.dp), tint = MaterialTheme.colorScheme.error); Spacer(Modifier.width(6.dp))
                Text(stringResource(Res.string.msg_sos_button), textAlign = androidx.compose.ui.text.style.TextAlign.Center, color = MaterialTheme.colorScheme.error)
            }
        }

        Section(stringResource(Res.string.msg_inbox) + if (Messages.unread > 0) " · " + stringResource(Res.string.msg_unread, Messages.unread) else "")
        if (Messages.inbox.isEmpty()) {
            Text(stringResource(Res.string.msg_inbox_empty), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        } else {
            Messages.inbox.forEach { m -> InboxRow(m, lang) { MessagesNav.view("msg", "id" to m.id) } }
        }

        HorizontalDivider()
        RnsNearbySection()
        HorizontalDivider()
        NavRow(Res.drawable.ic_users, stringResource(Res.string.msg_contacts) + " (${Messages.contacts.size})") { MessagesNav.view("contacts") }
        NavRow(Res.drawable.ic_qr, stringResource(Res.string.msg_my_qr)) { MessagesNav.view("mycontact") }
        NavRow(Res.drawable.ic_send, stringResource(Res.string.msg_sent) + " (${Messages.sent.size})") { MessagesNav.view("sent") }
        NavRow(Res.drawable.ic_package, stringResource(Res.string.msg_carried) + " (${Messages.carried.size})") { MessagesNav.view("carried") }

        // Plan B (docs/DISENO_MESH.md): messages and contacts by QR code, without the mesh.
        Section(stringResource(Res.string.mesh_send_qr))
        Text(stringResource(Res.string.msg_read_qr), style = MaterialTheme.typography.bodyMedium)
        PartialsCard(onNext = reading.next)
        ReadButtons(reading)
        Text(stringResource(Res.string.msg_camera_tip), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(stringResource(Res.string.msg_metadata_note), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

private fun startCompose(kind: MsgKind) {
    val only = Messages.contacts.singleOrNull()
    if (only != null) MessagesNav.view("compose", "k" to kind.code, "to" to only.address)
    else MessagesNav.view("compose", "k" to kind.code)
}

@Composable
private fun Section(text: String) =
    Text(text, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(top = 6.dp))

@Composable
private fun InboxRow(m: InboxItem, lang: String, onClick: () -> Unit) {
    val kind = MsgKind.of(m.kind)
    val sos = kind == MsgKind.SOS
    val brand = LocalBrand.current
    val night = LocalAppTheme.current == AppTheme.NIGHT
    Card(
        onClick = onClick,
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
        modifier = Modifier.fillMaxWidth().border(
            if (sos) 2.dp else 1.dp,
            if (sos && !night) brand.emergency else MaterialTheme.colorScheme.outlineVariant,
            RoundedCornerShape(14.dp),
        ),
    ) {
        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(painterResource(kindIcon(kind)), null, Modifier.size(28.dp),
                tint = if (sos && !night) brand.emergency else MaterialTheme.colorScheme.primary)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    Messages.senderContact(m)?.name ?: if (m.verified == false) "⚠ " + stringResource(Res.string.msg_address_short, m.from.take(8)) else senderName(m.from),
                    style = MaterialTheme.typography.titleSmall, fontWeight = if (m.read) FontWeight.Normal else FontWeight.Bold,
                )
                Text(m.text, maxLines = 2, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyMedium)
                Text(formatDateTime(m.sentAt, lang), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            if (!m.read) Box(Modifier.size(10.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primary))
        }
    }
}

private fun kindIcon(k: MsgKind): DrawableResource = when (k) {
    MsgKind.OK -> Res.drawable.ic_check_circle
    MsgKind.SOS -> Res.drawable.ic_pin
    MsgKind.TEXT -> Res.drawable.tool_messages
    MsgKind.POINT -> Res.drawable.ic_map
    MsgKind.SENTINEL -> Res.drawable.tool_sentinel
}

// ---------------------------------------------------------------------------
// My contact QR
// ---------------------------------------------------------------------------

@Composable
private fun MyContactView() {
    val me = Messages.identity ?: return
    val link = remember(me) { Lxmf.contactUri(me.publicKey) }
    MaxBrightness()
    KeepScreenOn()
    ToolColumn {
        Text(stringResource(Res.string.msg_my_qr), style = MaterialTheme.typography.headlineSmall)
        QrBox(link)
        Text(stringResource(Res.string.msg_fingerprint), style = MaterialTheme.typography.titleSmall)
        Fingerprint(me.publicKey)
        Text(stringResource(Res.string.msg_my_address), style = MaterialTheme.typography.titleSmall)
        Text(Lxmf.prettyAddress(me.address), fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.bodyLarge)
        Text(stringResource(Res.string.msg_my_qr_help), style = MaterialTheme.typography.bodyMedium)
        CopyShareRow(link, title = stringResource(Res.string.msg_my_qr), copyLabel = stringResource(Res.string.msg_copy_link))
    }
}

// ---------------------------------------------------------------------------
// Contacts
// ---------------------------------------------------------------------------

@Composable
private fun ContactsView() {
    val reading = rememberReading()
    val scope = rememberCoroutineScope()
    var deleting by remember { mutableStateOf<Contact?>(null) }
    ToolColumn {
        Text(stringResource(Res.string.msg_contacts), style = MaterialTheme.typography.headlineSmall)
        Section(stringResource(Res.string.msg_add_contact))
        ReadButtons(reading)
        NavRow(Res.drawable.ic_qr, stringResource(Res.string.msg_my_qr)) { MessagesNav.view("mycontact") }
        HorizontalDivider()
        if (Messages.contacts.isEmpty()) Text(stringResource(Res.string.msg_no_contacts), style = MaterialTheme.typography.bodyMedium)
        Messages.contacts.forEach { c ->
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(MaterialTheme.colorScheme.surfaceContainer).padding(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text(c.name, style = MaterialTheme.typography.titleMedium)
                    Text(Lxmf.fingerprint(hexToBytes(c.publicKey)!!), fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.bodyMedium)
                    Text(c.address.chunked(8).joinToString(" "), fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                IconButton(onClick = { MessagesNav.view("compose", "k" to MsgKind.TEXT.code, "to" to c.address) }) {
                    Icon(painterResource(Res.drawable.ic_send), stringResource(Res.string.msg_write))
                }
                IconButton(onClick = { deleting = c }) { Icon(painterResource(Res.drawable.ic_trash), stringResource(Res.string.msg_delete)) }
            }
        }
    }
    deleting?.let { c ->
        ConfirmDelete(c.name, onDismiss = { deleting = null }) { scope.launch { Messages.removeContact(c.address) }; deleting = null }
    }
}

@Composable
private fun ConfirmDelete(what: String, onDismiss: () -> Unit, onConfirm: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(Res.string.msg_delete) + "?") },
        text = { Text(what, maxLines = 4, overflow = TextOverflow.Ellipsis) },
        confirmButton = { Button(onClick = onConfirm) { Text(stringResource(Res.string.msg_delete)) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(Res.string.cancel)) } },
    )
}

// ---------------------------------------------------------------------------
// Compose: text, "I'm OK", SOS with position
// ---------------------------------------------------------------------------

@Composable
private fun ComposeView(kind: MsgKind, initialTo: String?, pointId: String? = null) {
    val scope = rememberCoroutineScope()
    val lang = AppSettings.effectiveLanguage
    // Sharing one of my points (F5b / M2c): the point travels as a structured field + readable text.
    if (kind == MsgKind.POINT) LaunchedEffect(Unit) { org.offark.app.maps.mine.MyMap.ensureLoaded() }
    val point = if (kind == MsgKind.POINT) pointId?.let { org.offark.app.maps.mine.MyMap.point(it) } else null
    val pointText = point?.let { p ->
        val typeLabel = stringResource(org.offark.app.maps.ui.typeRes(p.kind))
        val stockLine = if (p.kind.provision) stringResource(Res.string.my_stock_line, stringResource(org.offark.app.maps.ui.stockRes(p.stockStatus))) else null
        val confirmedLine = if (p.confirmed > 0) stringResource(Res.string.my_confirmed_on, formatDateTime(p.confirmed, lang)) else null
        org.offark.app.maps.mine.PointShare.text(p, typeLabel, stockLine, confirmedLine)
    }
    var to by remember { mutableStateOf(initialTo?.let { Messages.contact(it) }) }
    var text by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    val sos = kind == MsgKind.SOS
    val fix = if (sos) rememberSosFix() else null

    ToolColumn {
        Text(
            stringResource(when (kind) {
                MsgKind.OK -> Res.string.msg_ok_button; MsgKind.SOS -> Res.string.msg_sos_button
                MsgKind.POINT -> Res.string.pt_share_contact; else -> Res.string.msg_write
            }),
            style = MaterialTheme.typography.headlineSmall,
        )
        if (kind == MsgKind.POINT) {
            if (point == null) { NoteCard(stringResource(Res.string.pt_none), warning = true); return@ToolColumn }
            Text(pointText ?: "", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp))
                .background(MaterialTheme.colorScheme.surfaceContainer).padding(12.dp))
        }
        if (Messages.contacts.isEmpty()) {
            NoteCard(stringResource(Res.string.msg_need_contact), warning = true)
            NavRow(Res.drawable.ic_user_plus, stringResource(Res.string.msg_add_contact)) { MessagesNav.view("contacts") }
            return@ToolColumn
        }
        Section(stringResource(Res.string.msg_choose_contact))
        Messages.contacts.forEach { c ->
            Row(
                Modifier.fillMaxWidth().heightIn(min = 48.dp).clip(RoundedCornerShape(10.dp)).clickable { to = c }.padding(horizontal = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                RadioButton(selected = to?.address == c.address, onClick = { to = c })
                Text(c.name, style = MaterialTheme.typography.bodyLarge)
            }
        }

        if (sos) SosPosition(fix!!, lang)
        if (kind != MsgKind.OK) {
            OutlinedTextField(
                value = text, onValueChange = { text = it },
                label = { Text(stringResource(if (kind == MsgKind.POINT) Res.string.pt_compose_hint else Res.string.msg_text_hint)) },
                minLines = if (sos || kind == MsgKind.POINT) 2 else 5, modifier = Modifier.fillMaxWidth(),
            )
        }
        val okText = stringResource(Res.string.msg_ok_text)
        val sosText = stringResource(Res.string.msg_sos_text)
        val noPos = stringResource(Res.string.msg_sos_no_position)
        val position = fix?.best
        val posText = position?.let {
            stringResource(Res.string.msg_sos_position, Coords.toDecimal(it.lat, it.lon), (it.accuracyM ?: 0.0).toLong().toString(), formatTime(it.timeMillis, lang))
        } ?: noPos
        val body = when (kind) {
            MsgKind.OK -> okText
            MsgKind.SOS -> listOf(sosText, posText, text.trim()).filter { it.isNotEmpty() }.joinToString("\n")
            MsgKind.TEXT, MsgKind.SENTINEL -> text.trim()
            MsgKind.POINT -> listOf(text.trim(), pointText ?: "").filter { it.isNotEmpty() }.joinToString("\n\n")
        }
        val est = Messages.estimateBytes(body, position != null) + if (point != null) 60 + point.name.length + point.note.length else 0
        if (kind == MsgKind.TEXT || kind == MsgKind.POINT) {
            Text(stringResource(Res.string.msg_size, est), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (!QrParts.fits(est)) NoteCard(stringResource(Res.string.msg_too_big, QrParts.MAX_PARTS), warning = true)
            else if (est > Lxmf.PAPER_MAX) NoteCard(stringResource(Res.string.msg_multi_note, QrParts.count(est)), icon = Res.drawable.ic_qr)
            else if (est > 1000) NoteCard(stringResource(Res.string.msg_dense))
        }
        // F6b: longer than one QR -> several QR codes, OffArk-only, and not by the mesh.
        val long = est > Lxmf.PAPER_MAX
        val canSend = to != null && body.isNotBlank() && QrParts.fits(est) && !busy
        // With the mesh on, the message just goes into Sent and travels by itself; the QR stays as plan B.
        fun send(viaQr: Boolean) {
            val c = to ?: return
            busy = true
            scope.launch {
                val loc = position?.let { Messages.Location(it.lat, it.lon, it.accuracyM, it.altitudeM, it.timeMillis) }
                val shared = point?.let { org.offark.app.messages.SharedPoint(it.name, it.kind.key, it.lat, it.lon, it.stock, it.confirmed, it.note) }
                val item = runCatching { Messages.compose(c, kind, body, if (sos) loc else null, shared) }.getOrNull()
                busy = false
                if (item == null) return@launch
                MessagesNav.back()
                if (viaQr) MessagesNav.view("qr", "sent" to item.id) else MeshNotes.justSent = true
            }
        }
        val meshOn = org.offark.app.mesh.MeshPrefs.enabled && org.offark.app.mesh.MeshPlatform.supported
        if (meshOn && !long) {
            BigButton(stringResource(Res.string.mesh_send), onClick = { send(viaQr = false) }, enabled = canSend,
                emergency = sos, icon = Res.drawable.ic_send, modifier = Modifier.fillMaxWidth())
            OutlinedButton(onClick = { send(viaQr = true) }, enabled = canSend, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                Icon(painterResource(Res.drawable.ic_qr), null, Modifier.size(20.dp)); Spacer(Modifier.width(8.dp))
                Text(stringResource(Res.string.mesh_send_qr))
            }
        } else {
            BigButton(stringResource(Res.string.msg_make_qr), onClick = { send(viaQr = true) }, enabled = canSend,
                emergency = sos, icon = Res.drawable.ic_qr, modifier = Modifier.fillMaxWidth())
            if (org.offark.app.mesh.MeshPlatform.supported && !meshOn) TextButton(onClick = { MessagesNav.view("mesh-intro") }, modifier = Modifier.heightIn(min = 48.dp)) {
                Text(stringResource(Res.string.mesh_off_hint) + " " + stringResource(Res.string.mesh_activate))
            }
        }
    }
}

/** Live GPS for an SOS: best fix so far, falling back to the last known one. */
private class SosFix {
    var live by mutableStateOf<GeoFix?>(null)
    var last by mutableStateOf<GeoFix?>(null)
    var perm by mutableStateOf(LocationPermission.NONE)
    var searching by mutableStateOf(false)
    val best: GeoFix? get() = live ?: last
    var request: () -> Unit = {}
}

@Composable
private fun rememberSosFix(): SosFix {
    val s = remember { SosFix().apply { perm = Device.locationPermission(); last = newest(Device.lastKnownFix(), ToolsData.lastFix) } }
    s.request = rememberLocationPermissionRequest { s.perm = it }
    if (Device.isAndroid && s.perm != LocationPermission.NONE) LaunchedEffect(s.perm) {
        s.searching = true
        s.last = newest(Device.lastKnownFix(), ToolsData.lastFix)
        withTimeoutOrNull(120_000) {
            Device.gps().filterIsInstance<GpsEvent.Fix>().collect { e ->
                s.live = e.fix
                ToolsData.saveFix(e.fix)
            }
        }
        s.searching = false
    }
    return s
}

private fun newest(a: GeoFix?, b: GeoFix?): GeoFix? = listOfNotNull(a, b).maxByOrNull { it.timeMillis }

@Composable
private fun SosPosition(fix: SosFix, lang: String) {
    Section(stringResource(Res.string.msg_position))
    when {
        fix.perm == LocationPermission.NONE -> {
            NoteCard(stringResource(Res.string.msg_sos_permission), icon = Res.drawable.tool_gps)
            OutlinedButton(onClick = fix.request, modifier = Modifier.heightIn(min = 48.dp)) { Text(stringResource(Res.string.gps_perm_button)) }
        }
        else -> {
            val now = org.offark.app.tools.ui.rememberNow()
            val live = fix.live
            val last = fix.last
            if (live != null) {
                Text(Coords.toDecimal(live.lat, live.lon) + (live.accuracyM?.let { " (±${it.toLong()} m)" } ?: ""), style = MaterialTheme.typography.titleMedium)
            } else {
                if (last != null) Text(
                    Coords.toDecimal(last.lat, last.lon) + " · " + stringResource(Res.string.msg_sos_last, ago(now - last.timeMillis)),
                    style = MaterialTheme.typography.bodyLarge,
                )
                if (fix.searching) Row(verticalAlignment = Alignment.CenterVertically) {
                    CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                    Spacer(Modifier.width(10.dp))
                    Text(stringResource(Res.string.msg_sos_locating))
                } else if (last == null) Text(stringResource(Res.string.msg_sos_no_position))
            }
        }
    }
}

// ---------------------------------------------------------------------------
// Full-screen QR of a sent or carried message
// ---------------------------------------------------------------------------

@Composable
private fun QrViewScreen(sentId: String?, carriedId: String?) {
    val lang = AppSettings.effectiveLanguage
    val sent = sentId?.let { id -> Messages.sent.firstOrNull { it.id == id } }
    val carried = carriedId?.let { id -> Messages.carried.firstOrNull { it.tid == id } }
    val uri = sent?.uri ?: carried?.uri ?: return
    val to = sent?.to ?: carried?.dest ?: ""
    MaxBrightness()
    KeepScreenOn()
    val title = stringResource(Res.string.msg_qr_for, recipientName(to))
    // F6b: one standard lxm:// QR, or several lxmpart:// ones for a long message.
    val links = remember(uri) { QrParts.linksForUri(uri) }
    val fileBase = "offark-" + (sentId ?: carriedId!!).take(12)
    ToolColumn {
        Text(title, style = MaterialTheme.typography.headlineSmall)
        if (links.size > 1) QrPartsPager(links, fileBase) else QrBox(uri)
        val bytes = Lxmf.parseUri(uri)?.size ?: 0
        Text(
            stringResource(Res.string.msg_size, bytes) + " · " +
                stringResource(Res.string.msg_expires, formatDateTime(sent?.expires ?: carried!!.expires, lang)),
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (sent != null) Text(sent.text, style = MaterialTheme.typography.bodyLarge)
        if (sent != null) HandedCard(sent)
        if (links.size == 1) Text(stringResource(Res.string.msg_qr_help), style = MaterialTheme.typography.bodyMedium)
        CopyShareRow(uri, title = title, copyLabel = stringResource(Res.string.msg_copy_text), fileName = if (links.size == 1) "$fileBase.png" else null)
    }
}

@Composable
private fun handedStatus(s: SentItem): String = when (s.handed) {
    0 -> stringResource(Res.string.msg_status_created)
    1 -> stringResource(Res.string.msg_status_handed_one)
    else -> stringResource(Res.string.msg_status_handed_many, s.handed)
}

/** Propagation status (F6g, v1): the sender taps a button when someone scans the QR. */
@Composable
private fun HandedCard(s: SentItem) {
    val scope = rememberCoroutineScope()
    var justMarked by remember(s.id) { mutableStateOf(false) }
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(handedStatus(s), style = MaterialTheme.typography.titleSmall)
            Text(
                stringResource(if (justMarked) Res.string.msg_handed_thanks else Res.string.msg_handed_help),
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Button(
                onClick = { justMarked = true; scope.launch { Messages.markHanded(s.id) } },
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
            ) {
                Icon(painterResource(Res.drawable.ic_check_circle), null)
                Text("  " + stringResource(Res.string.msg_handed_button))
            }
        }
    }
}

/** The QR code itself: black on white whatever the theme, with the standard quiet zone. */
@Composable
fun QrBox(text: String, modifier: Modifier = Modifier) {
    val qr = remember(text) { QrCode.encode(text, QrCode.Ecc.M, maxVersion = 25) ?: QrCode.encode(text, QrCode.Ecc.L) }
    if (qr == null) return
    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        Canvas(
            modifier.widthIn(max = 520.dp).fillMaxWidth().aspectRatio(1f).background(Color.White)
                .semantics { contentDescription = "QR" },
        ) {
            val quiet = 4
            val n = qr.size + 2 * quiet
            val cell = size.width / n
            for (y in 0 until qr.size) for (x in 0 until qr.size) if (qr[x, y]) {
                drawRect(Color.Black, Offset((x + quiet) * cell, (y + quiet) * cell), Size(cell + 0.5f, cell + 0.5f))
            }
        }
    }
}

@Composable
private fun CopyShareRow(text: String, title: String, copyLabel: String, fileName: String? = null) {
    @Suppress("DEPRECATION")
    val clipboard = LocalClipboardManager.current
    var note by remember { mutableStateOf<String?>(null) }
    val copied = stringResource(Res.string.msg_copied)
    val saved = stringResource(Res.string.msg_saved)
    val failed = stringResource(Res.string.msg_save_failed)
    val saver = rememberQrImageSaver { ok -> note = if (ok) saved else failed }
    @OptIn(ExperimentalLayoutApi::class)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedButton(onClick = { clipboard.setText(AnnotatedString(text)); note = copied }, modifier = Modifier.heightIn(min = 48.dp)) {
            Icon(painterResource(Res.drawable.ic_copy), null, Modifier.size(20.dp)); Spacer(Modifier.width(8.dp)); Text(copyLabel)
        }
        if (saver != null && fileName != null) OutlinedButton(
            onClick = { (QrCode.encode(text, QrCode.Ecc.M, 25) ?: QrCode.encode(text, QrCode.Ecc.L))?.let { saver(it, fileName) } },
            modifier = Modifier.heightIn(min = 48.dp),
        ) {
            Icon(painterResource(Res.drawable.ic_download), null, Modifier.size(20.dp)); Spacer(Modifier.width(8.dp))
            Text(stringResource(Res.string.msg_save_image))
        }
        OutlinedButton(onClick = { if (shareText(title, text)) note = copied }, modifier = Modifier.heightIn(min = 48.dp)) {
            Icon(painterResource(Res.drawable.ic_share), null, Modifier.size(20.dp)); Spacer(Modifier.width(8.dp))
            Text(stringResource(Res.string.msg_share))
        }
    }
    note?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.primary) }
}

// ---------------------------------------------------------------------------
// One received message
// ---------------------------------------------------------------------------

@Composable
private fun MessageView(id: String) {
    val m = Messages.inbox.firstOrNull { it.id == id } ?: return
    val scope = rememberCoroutineScope()
    val lang = AppSettings.effectiveLanguage
    var deleting by remember { mutableStateOf(false) }
    var addSender by remember { mutableStateOf(false) }
    var pointAdded by remember { mutableStateOf(false) }
    LaunchedEffect(id) { Messages.markRead(id) }
    val kind = MsgKind.of(m.kind)
    val brand = LocalBrand.current
    val night = LocalAppTheme.current == AppTheme.NIGHT
    ToolColumn {
        if (kind != MsgKind.TEXT) {
            val sos = kind == MsgKind.SOS
            Text(
                stringResource(if (sos) Res.string.msg_kind_sos else if (kind == MsgKind.POINT) Res.string.pt_kind else Res.string.msg_kind_ok),
                color = if (sos && !night) brand.onEmergency else MaterialTheme.colorScheme.onPrimaryContainer,
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.clip(RoundedCornerShape(8.dp))
                    .background(if (sos && !night) brand.emergency else MaterialTheme.colorScheme.primaryContainer)
                    .padding(horizontal = 12.dp, vertical = 4.dp),
            )
        }
        val c = Messages.senderContact(m)
        Text(
            if (c != null) stringResource(Res.string.msg_from, c.name) else stringResource(Res.string.msg_from_unknown, m.from.chunked(8).joinToString(" ")),
            style = MaterialTheme.typography.headlineSmall,
        )
        when (m.verified) {
            true -> Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(painterResource(Res.drawable.ic_shield_check), null, Modifier.size(20.dp), tint = brand.success)
                Spacer(Modifier.width(6.dp))
                Text(stringResource(Res.string.msg_verified), style = MaterialTheme.typography.bodyMedium)
            }
            false -> NoteCard(stringResource(Res.string.msg_bad_signature), warning = true)
            null -> NoteCard(stringResource(Res.string.msg_unverified))
        }
        // F6e: reply, or add an unknown sender whose message carried their key.
        if (c != null) {
            Button(onClick = { MessagesNav.view("compose", "k" to MsgKind.TEXT.code, "to" to c.address) }, modifier = Modifier.heightIn(min = 48.dp)) {
                Icon(painterResource(Res.drawable.ic_send), null, Modifier.size(20.dp)); Spacer(Modifier.width(8.dp))
                Text(stringResource(Res.string.msg_reply))
            }
        } else {
            val key = m.senderKey?.let { hexToBytes(it) }?.takeIf { it.size == 64 }
            if (key != null) {
                NoteCard(stringResource(Res.string.msg_sender_card), icon = Res.drawable.ic_user_plus)
                Fingerprint(key)
                Button(onClick = { addSender = true }, modifier = Modifier.heightIn(min = 48.dp)) {
                    Icon(painterResource(Res.drawable.ic_user_plus), null, Modifier.size(20.dp)); Spacer(Modifier.width(8.dp))
                    Text(stringResource(Res.string.msg_add_sender))
                }
                if (addSender) AddContactDialog(key) { addSender = false }
            } else NoteCard(stringResource(Res.string.msg_sender_nocard))
        }
        Text(
            stringResource(Res.string.msg_sent_at, formatDateTime(m.sentAt, lang)) + " · " + stringResource(Res.string.msg_received, formatDateTime(m.receivedAt, lang)),
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (m.title.isNotBlank()) Text(m.title, style = MaterialTheme.typography.titleMedium)
        Text(m.text, style = MaterialTheme.typography.bodyLarge, fontSize = 20.sp, lineHeight = 28.sp)
        if (m.lat != null && m.lon != null) {
            Section(stringResource(Res.string.msg_position))
            Text(Coords.toDecimal(m.lat, m.lon) + (m.accuracyM?.takeIf { it > 0 }?.let { " (±${it.toLong()} m)" } ?: ""),
                style = MaterialTheme.typography.titleMedium, fontFamily = FontFamily.Monospace)
            Button(onClick = { ToolsData.mark(m.lat, m.lon); MessagesNav.open("tool:gps") }, modifier = Modifier.heightIn(min = 48.dp)) {
                Icon(painterResource(Res.drawable.tool_gps), null, Modifier.size(20.dp)); Spacer(Modifier.width(8.dp))
                Text(stringResource(Res.string.msg_open_gps))
            }
        }
        m.point?.let { p ->
            Section(stringResource(Res.string.pt_kind))
            Text(p.name, style = MaterialTheme.typography.titleMedium)
            Text(Coords.toDecimal(p.lat, p.lon), style = MaterialTheme.typography.bodyMedium, fontFamily = FontFamily.Monospace)
            if (pointAdded) Text(stringResource(Res.string.pt_added), color = MaterialTheme.colorScheme.primary)
            @OptIn(ExperimentalLayoutApi::class)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = { scope.launch { addSharedPoint(p); pointAdded = true } }, enabled = !pointAdded, modifier = Modifier.heightIn(min = 48.dp)) {
                    Icon(painterResource(Res.drawable.ic_pin), null, Modifier.size(20.dp)); Spacer(Modifier.width(8.dp))
                    Text(stringResource(Res.string.pt_add))
                }
                OutlinedButton(onClick = { openMapAt(p.lat, p.lon) }, modifier = Modifier.heightIn(min = 48.dp)) {
                    Icon(painterResource(Res.drawable.ic_map), null, Modifier.size(20.dp)); Spacer(Modifier.width(8.dp))
                    Text(stringResource(Res.string.pt_on_map))
                }
            }
        }
        HorizontalDivider()
        TextButton(onClick = { deleting = true }) { Text(stringResource(Res.string.msg_delete)) }
    }
    if (deleting) ConfirmDelete(m.text, onDismiss = { deleting = false }) {
        deleting = false
        scope.launch { Messages.deleteInbox(m.id); MessagesNav.back() }
    }
}

// ---------------------------------------------------------------------------
// Carried for others / sent
// ---------------------------------------------------------------------------

@Composable
private fun CarriedView() {
    val scope = rememberCoroutineScope()
    val lang = AppSettings.effectiveLanguage
    ToolColumn {
        Text(stringResource(Res.string.msg_carried), style = MaterialTheme.typography.headlineSmall)
        NoteCard(stringResource(Res.string.msg_carried_help), icon = Res.drawable.ic_package)
        if (Messages.carried.isEmpty()) Text(stringResource(Res.string.msg_none), color = MaterialTheme.colorScheme.onSurfaceVariant)
        val testDest = remember { org.offark.app.mesh.MeshTestKit.identity.address.toHex() }
        Messages.carried.forEach { c: CarriedItem ->
            ItemRow(
                title = if (c.dest == testDest) stringResource(Res.string.mesh_diag_tests) else stringResource(Res.string.msg_for, recipientName(c.dest)),
                subtitle = stringResource(Res.string.msg_expires, formatDateTime(c.expires, lang)),
                onQr = { MessagesNav.view("qr", "carried" to c.tid) },
                onDelete = { scope.launch { Messages.deleteCarried(c.tid) } },
            )
        }
    }
}

@Composable
private fun SentView() {
    val scope = rememberCoroutineScope()
    val lang = AppSettings.effectiveLanguage
    val now = nowMillis()
    ToolColumn {
        Text(stringResource(Res.string.msg_sent), style = MaterialTheme.typography.headlineSmall)
        if (Messages.sent.isEmpty()) Text(stringResource(Res.string.msg_none), color = MaterialTheme.colorScheme.onSurfaceVariant)
        Messages.sent.forEach { s ->
            ItemRow(
                title = stringResource(Res.string.msg_for, recipientName(s.to)) + " · " + s.text.lineSequence().first(),
                subtitle = formatDateTime(s.sentAt, lang) + " · " +
                    if (s.expires < now) stringResource(Res.string.msg_expired) else stringResource(Res.string.msg_expires, formatDateTime(s.expires, lang)),
                onQr = { MessagesNav.view("qr", "sent" to s.id) },
                onDelete = { scope.launch { Messages.deleteSent(s.id) } },
                extra = {
                    val parts = remember(s.uri) { Lxmf.parseUri(s.uri)?.size?.let(QrParts::count) ?: 1 }
                    if (parts > 1) Text(stringResource(Res.string.msg_parts_only, parts), style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                    else MeshProgressRow(s)
                },
            )
        }
    }
}

@Composable
private fun ItemRow(title: String, subtitle: String, onQr: () -> Unit, onDelete: () -> Unit, extra: @Composable () -> Unit = {}) {
    var deleting by remember { mutableStateOf(false) }
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(MaterialTheme.colorScheme.surfaceContainer)
            .clickable(onClick = onQr).padding(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            extra()
        }
        IconButton(onClick = onQr) { Icon(painterResource(Res.drawable.ic_qr), stringResource(Res.string.msg_show_qr)) }
        IconButton(onClick = { deleting = true }) { Icon(painterResource(Res.drawable.ic_trash), stringResource(Res.string.msg_delete)) }
    }
    if (deleting) ConfirmDelete(title, onDismiss = { deleting = false }) { deleting = false; onDelete() }
}

// ---------------------------------------------------------------------------
// Home card and browser preview
// ---------------------------------------------------------------------------

/** "Mensajes · red mesh" card on the Home tab (H1 slot): see [MeshHomeCard]. */
@Composable
fun MessagesHomeRow(onClick: () -> Unit, onActivate: () -> Unit = onClick) = MeshHomeCard(onOpen = onClick, onActivate = onActivate)

/** A real LXMF paper message (test vector), so the preview shows what a message QR looks like. */
private const val SAMPLE_URI =
    "lxm://cZjtBEK54XSdI-Lq7sfiuBMsRCvgEPvVfnJgMyiqducfzMFQOq4hkyfRTZyZk_RyJCQkJCQkJCQkJCQkJCQkJGZmJPH5LREbVg7-fxavymGBq-emYOze9ep4HG1BgpiMsO0YQicei3VL9_fhX_CzYeJ-HHk_HVT5xu9RbabiMrSRRDbmYG4QwrAEIe723xXSPYgYXIhoiLJO3mt1pVu2wb1BhAkm_OZUO7gGUK9DPvh7FNAbO9iLtZ5XaWaneai1XheY4wiCJslOOjc3KRFYP4O795QXf0fgYmSLuugRHO4"

@Composable
private fun WebPreview() {
    ToolColumn {
        OnlyAndroidCard(stringResource(Res.string.msg_web_note))
        Text(stringResource(Res.string.msg_intro), style = MaterialTheme.typography.bodyMedium)
        QrBox(SAMPLE_URI)
        Text(SAMPLE_URI, fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
