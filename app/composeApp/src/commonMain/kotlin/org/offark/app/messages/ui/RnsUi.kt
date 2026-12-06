package org.offark.app.messages.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.stringResource
import org.offark.app.generated.resources.*
import org.offark.app.mesh.MeshPlatform
import org.offark.app.mesh.MeshPrefs
import org.offark.app.messages.Messages
import org.offark.app.rns.RnsBridge
import org.offark.app.rns.RnsNode

/**
 * Messages → "Cerca por wifi" (21 nov 2026): LXMF apps heard over Reticulum on the same Wi-Fi or
 * hotspot (Sideband, MeshChat, NomadNet, other OffArk). Add them as contacts and write as usual: short
 * messages go straight over the Wi-Fi.
 */
@Composable
internal fun RnsNearbySection() {
    if (!MeshPlatform.supported) return
    var addKey by remember { mutableStateOf<ByteArray?>(null) }
    val cs = MaterialTheme.colorScheme
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.weight(1f)) {
                Text("📶 " + stringResource(Res.string.rns_title), style = MaterialTheme.typography.titleMedium, color = cs.primary)
                Text(stringResource(Res.string.rns_sub), style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant)
            }
            Switch(checked = RnsBridge.enabled, onCheckedChange = { RnsBridge.updateEnabled(it) })
        }
        if (!RnsBridge.enabled) return@Column
        val state = when {
            !MeshPrefs.enabled -> stringResource(Res.string.rns_needs_mesh)
            RnsBridge.wifiOk == false -> stringResource(Res.string.rns_no_wifi)
            RnsBridge.wifiOk == null -> stringResource(Res.string.rns_starting)
            RnsBridge.peers.isEmpty() -> stringResource(Res.string.rns_searching)
            else -> null
        }
        if (state != null) Text(state, style = MaterialTheme.typography.bodyMedium, color = cs.onSurfaceVariant)
        RnsBridge.peers.forEach { p -> PeerRow(p) { addKey = p.publicKey } }
    }
    addKey?.let { k -> AddContactDialog(k) { addKey = null } }
}

@Composable
private fun PeerRow(p: RnsNode.Peer, onAdd: () -> Unit) {
    val contact = Messages.contact(p.addressHex)
    Row(Modifier.fillMaxWidth().heightIn(min = 56.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(contact?.name ?: p.name ?: stringResource(Res.string.rns_no_name), style = MaterialTheme.typography.titleSmall)
            Text(p.addressHex.take(8) + "…" + if (p.hops > 0) " · " + stringResource(Res.string.rns_hops, p.hops) else "",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (contact != null) OutlinedButton(
            onClick = { MessagesNav.open("tool:mensajes?v=compose&k=text&to=${p.addressHex}") }, modifier = Modifier.heightIn(min = 48.dp),
        ) {
            Icon(painterResource(Res.drawable.ic_send), null, Modifier.size(18.dp)); Spacer(Modifier.width(6.dp))
            Text(stringResource(Res.string.tb_write))
        }
        else TextButton(onClick = onAdd, modifier = Modifier.heightIn(min = 48.dp)) {
            Icon(painterResource(Res.drawable.ic_user_plus), null, Modifier.size(18.dp)); Spacer(Modifier.width(6.dp))
            Text(stringResource(Res.string.tb_add_contact))
        }
    }
}
