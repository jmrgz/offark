package org.offark.app.share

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
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.stringResource
import org.offark.app.data.AppSettings
import org.offark.app.data.formatBytes
import org.offark.app.generated.resources.*
import org.offark.app.maps.mine.MyMap
import org.offark.app.maps.mine.MyPoint
import org.offark.app.maps.ui.MapNav
import org.offark.app.maps.ui.planLabels
import org.offark.app.maps.ui.typeRes
import org.offark.app.platform.nowMillis
import org.offark.app.tools.algo.Coords
import org.offark.app.tools.ui.NoteCard

/** A tick that waits for a notice: the session's Wi-Fi warning, or the stronger one of a sensitive place. */
private data class PendingTick(val key: String?, val sensitive: Boolean, val pointId: String? = null, val files: Boolean = false)

/** Selection of "Mis cosas" lives in [LocalShareModel] (so leaving or "Detener" forgets it). */
private fun setSelection(sel: MineSelection) {
    LocalShareModel.status = LocalShareModel.status.copy(mineSel = sel)
}

/**
 * "Mis cosas" on the Enviar tab (F36 extension): collapsed, nothing ticked. My routes, my points (with
 * "Marcar todos" that skips provisions and family places), Mi plan places, and files picked from the
 * phone. Sensitive places need a stronger confirmation, one by one.
 */
@Composable
internal fun MineSection(st: LocalShareStatus) {
    val lang = AppSettings.effectiveLanguage
    var open by remember { mutableStateOf(false) }
    var pending by remember { mutableStateOf<PendingTick?>(null) }
    val labels = planLabels()
    val pointsTitle = stringResource(Res.string.mine_points_gpx)
    val pickFiles = LocalShare.rememberFilePicker()
    LaunchedEffect(Unit) { MyMap.ensureLoaded(); MyMap.refreshPlanPoints(labels.first, labels.second) }
    val sel = st.mineSel
    // The served GPX follow the ticks (and my data if it changes meanwhile).
    LaunchedEffect(sel, MyMap.version, pointsTitle) {
        if (sel.isEmpty) { LocalShare.setMine(emptyList()); return@LaunchedEffect }
        val routes = sel.routes.mapNotNull { MyMap.route(it) }
        val points = MyMap.points + MyMap.planPoints
        val built = withContext(Dispatchers.Default) { MyThings.build(sel, points, routes, pointsTitle, nowMillis()) }
        LocalShare.setMine(built)
    }

    fun tick(key: String, on: Boolean, sensitive: Boolean, pointId: String? = null) {
        when (val r = sel.toggle(key, on, sensitive)) {
            is MineSelection.Toggle.Done -> setSelection(r.selection)
            MineSelection.Toggle.NeedsWarning -> pending = PendingTick(key, false)
            MineSelection.Toggle.NeedsConfirm -> pending = PendingTick(key, true, pointId)
        }
    }

    val count = st.mine.size + st.files.size
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp).clip(MaterialTheme.shapes.small).clickable { open = !open }.padding(vertical = 4.dp),
    ) {
        Icon(painterResource(Res.drawable.ic_lock), null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(24.dp))
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text(stringResource(Res.string.mine_title), style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
            Text(
                if (count == 0) stringResource(Res.string.mine_sub) else stringResource(Res.string.mine_sub_count, count),
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Icon(painterResource(Res.drawable.ic_chevron), null, modifier = Modifier.size(20.dp).rotate(if (open) 90f else 0f))
    }
    if (open) Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(stringResource(Res.string.mine_note), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)

        // My routes
        Text(stringResource(Res.string.mine_routes), style = MaterialTheme.typography.titleSmall)
        if (MyMap.routes.isEmpty()) Text(stringResource(Res.string.mine_routes_none), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        for (m in MyMap.routes.sortedBy { it.name.lowercase() }) {
            val sensitive = MyThings.isSensitive(m)
            val sub = listOfNotNull(
                stringResource(Res.string.share_type_route), Coords.formatDistance(m.lengthM).let { org.offark.app.data.localDecimal(it, lang) },
                if (sensitive) stringResource(Res.string.mine_private_plan) else null,
            ).joinToString(" · ")
            CheckItem(m.name, sub, m.id in sel.routes) { on -> tick(MyThings.routeKey(m.id), on, sensitive) }
        }

        // My points
        val mine = MyMap.points
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
            Text(stringResource(Res.string.mine_points), style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
            val plain = mine.filterNot(MyThings::isSensitive)
            if (plain.size > 1) {
                val all = plain.all { it.id in sel.points }
                TextButton(onClick = {
                    if (all) setSelection(MyThings.clearPoints(sel, mine))
                    else if (!sel.warned) pending = PendingTick(null, false)
                    else setSelection(MyThings.selectAllPoints(sel, mine))
                }, modifier = Modifier.heightIn(min = 48.dp)) { Text(stringResource(if (all) Res.string.share_what_none else Res.string.mine_points_all)) }
            }
        }
        if (mine.isEmpty()) Text(stringResource(Res.string.mine_points_none), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        else if (mine.any(MyThings::isSensitive)) Text(stringResource(Res.string.mine_points_all_note), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        for (p in mine.sortedWith(compareBy<MyPoint> { MyThings.isSensitive(it) }.thenBy { it.name.lowercase() })) PointTick(p, sel, ::tick)

        // Mi plan places
        if (MyMap.planPoints.isNotEmpty()) {
            Text(stringResource(Res.string.mine_plan), style = MaterialTheme.typography.titleSmall)
            for (p in MyMap.planPoints) PointTick(p, sel, ::tick)
        }

        // Files of the phone
        Text(stringResource(Res.string.mine_files), style = MaterialTheme.typography.titleSmall)
        if (pickFiles == null) Text(stringResource(Res.string.share_web_note), style = MaterialTheme.typography.bodySmall)
        else OutlinedButton(
            onClick = { if (!sel.warned) pending = PendingTick(null, false, files = true) else pickFiles() },
            modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp),
        ) {
            Icon(painterResource(Res.drawable.ic_file), null, modifier = Modifier.size(20.dp))
            Spacer(Modifier.width(8.dp))
            Text(stringResource(Res.string.mine_files_add))
        }
        Text(stringResource(Res.string.mine_files_note), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (st.filesRefused > 0) NoteCard(stringResource(Res.string.mine_files_refused, st.filesRefused), warning = true)
        for (f in st.files) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp)) {
                Icon(painterResource(Res.drawable.ic_file), null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(24.dp))
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    Text(f.file, style = MaterialTheme.typography.bodyLarge)
                    Text(
                        listOf(formatBytes(f.size, lang), f.mime).filter { it.isNotEmpty() }.joinToString(" · "),
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                IconButton(onClick = { LocalShare.removeFile(f.id) }, modifier = Modifier.size(48.dp)) {
                    Icon(painterResource(Res.drawable.ic_close), stringResource(Res.string.mine_files_remove))
                }
            }
        }
    }

    pending?.let { p ->
        if (p.sensitive) SensitiveDialog(
            onCancel = { pending = null },
            onShare = {
                pending = null
                val key = p.key ?: return@SensitiveDialog
                (sel.toggle(key, true, sensitive = true, confirm = true) as? MineSelection.Toggle.Done)?.let { setSelection(it.selection) }
            },
            onEncrypted = if (p.pointId != null && org.offark.app.messages.Messages.available) ({
                pending = null
                MapNav.open("tool:mensajes?v=compose&k=org.offark.point&pt=${p.pointId}")
            }) else null,
        ) else WifiWarningDialog(
            onCancel = { pending = null },
            onOk = {
                pending = null
                val warned = sel.copy(warned = true)
                when {
                    p.files -> { setSelection(warned); pickFiles?.invoke() }
                    p.key == null -> setSelection(MyThings.selectAllPoints(warned, MyMap.points))
                    else -> (warned.toggle(p.key, true, sensitive = false) as? MineSelection.Toggle.Done)?.let { setSelection(it.selection) }
                }
            },
        )
    }
}

@Composable
private fun PointTick(p: MyPoint, sel: MineSelection, tick: (String, Boolean, Boolean, String?) -> Unit) {
    val sensitive = MyThings.isSensitive(p)
    val sub = listOfNotNull(
        p.kind.emoji + " " + stringResource(typeRes(p.kind)),
        if (p.received) stringResource(Res.string.my_received_from, p.from) else null,
        if (sensitive) stringResource(Res.string.mine_private) else null,
    ).joinToString(" · ")
    CheckItem(p.name, sub, p.id in sel.points) { on -> tick(MyThings.pointKey(p.id), on, sensitive, p.id) }
}

/** First personal thing of the session. */
@Composable
private fun WifiWarningDialog(onCancel: () -> Unit, onOk: () -> Unit) {
    AlertDialog(
        onDismissRequest = onCancel,
        icon = { Icon(painterResource(Res.drawable.ic_wifi), null) },
        title = { Text(stringResource(Res.string.mine_warn_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(Res.string.mine_warn_text), style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Bold)
                Text(stringResource(Res.string.mine_warn_tip), style = MaterialTheme.typography.bodyMedium)
            }
        },
        confirmButton = { Button(onClick = onOk) { Text(stringResource(Res.string.mine_warn_ok)) } },
        dismissButton = { TextButton(onClick = onCancel) { Text(stringResource(Res.string.cancel)) } },
    )
}

/** Provisions, family places, Mi plan: the stronger confirmation, with the encrypted way when there is one. */
@Composable
private fun SensitiveDialog(onCancel: () -> Unit, onShare: () -> Unit, onEncrypted: (() -> Unit)?) {
    AlertDialog(
        onDismissRequest = onCancel,
        icon = { Icon(painterResource(Res.drawable.ic_lock), null, tint = MaterialTheme.colorScheme.error) },
        title = { Text(stringResource(Res.string.mine_sensitive_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(Res.string.mine_sensitive_text), style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Bold)
                Text(stringResource(Res.string.mine_warn_tip), style = MaterialTheme.typography.bodyMedium)
                if (onEncrypted != null) {
                    Text(stringResource(Res.string.mine_sensitive_better), style = MaterialTheme.typography.bodyMedium)
                    OutlinedButton(onClick = onEncrypted, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                        Icon(painterResource(Res.drawable.ic_send), null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(stringResource(Res.string.mine_sensitive_encrypted))
                    }
                }
            }
        },
        confirmButton = {
            Button(onClick = onShare, colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error, contentColor = MaterialTheme.colorScheme.onError)) {
                Text(stringResource(Res.string.mine_sensitive_ok))
            }
        },
        dismissButton = { TextButton(onClick = onCancel) { Text(stringResource(Res.string.cancel)) } },
    )
}
