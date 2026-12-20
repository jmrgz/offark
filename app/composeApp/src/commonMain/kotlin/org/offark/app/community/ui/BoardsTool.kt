package org.offark.app.community.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource
import org.offark.app.data.AppSettings
import org.offark.app.generated.resources.*
import org.offark.app.messages.ui.QrBox
import kotlinx.coroutines.launch
import org.offark.app.share.LocalShare
import org.offark.app.share.LocalShareModel
import org.offark.app.share.ShareProblem
import org.offark.app.share.wifiQr
import org.offark.app.tools.ui.NoteCard
import org.offark.app.tools.ui.OnlyAndroidCard
import org.offark.app.tools.ui.ToolColumn

/**
 * F80 «Tableros»: this phone serves the group's notices and kanban boards to any browser on the same Wi-Fi
 * (or on a Wi-Fi network this phone creates). Open only while this screen is open; the data stays saved.
 */
@Composable
fun BoardsTool() {
    ToolColumn {
        Text(stringResource(Res.string.bd_intro), style = MaterialTheme.typography.bodyLarge)
        if (!LocalShare.supported) {
            OnlyAndroidCard(stringResource(Res.string.bd_only_android))
            return@ToolColumn
        }
        val st = LocalShareModel.status
        val lang = AppSettings.effectiveLanguage
        val askPermission = LocalShare.rememberHotspotPermission { granted ->
            if (granted) { LocalShare.shareCommunity(true, lang); LocalShare.startHotspot() }
        }
        // They stay open when leaving this screen (a foreground service keeps them): closed with «Cerrar».
        // Opened from «Compartir OffArk» without the boards: switch them on here.
        androidx.compose.runtime.LaunchedEffect(st.serving, st.communityOn) {
            if (st.serving && !st.communityOn) LocalShare.shareCommunity(true, lang)
        }
        // The notification is how the boards are closed with the screen off: ask for it first (Android 13+, once).
        var next by remember { mutableStateOf<(() -> Unit)?>(null) }
        val askNotifications = org.offark.app.kit.rememberNotificationPermissionRequest { next?.invoke(); next = null }
        val open = st.serving || st.hotspot != null || st.hotspotStarting
        if (!open) {
            Button(
                onClick = { next = { LocalShare.shareCommunity(true, lang); LocalShare.startServer() }; askNotifications() },
                modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp),
            ) {
                Icon(painterResource(Res.drawable.ic_wifi), null, Modifier.size(20.dp)); Spacer(Modifier.width(8.dp))
                Text(stringResource(Res.string.bd_open_same))
            }
            Text(stringResource(Res.string.bd_open_same_note), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            OutlinedButton(onClick = { next = askPermission; askNotifications() }, modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp)) {
                Text(stringResource(Res.string.bd_open_hotspot))
            }
            Text(stringResource(Res.string.bd_open_hotspot_note), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            NoteCard(stringResource(Res.string.bd_saved_note))
        }
        if (st.hotspotStarting) Text(stringResource(Res.string.bd_starting), style = MaterialTheme.typography.bodyMedium)
        st.problem?.let { problemText(it) }?.let { NoteCard(stringResource(it), warning = true) }
        if (st.serving || st.hotspot != null) {
            st.hotspot?.let { h ->
                Text(stringResource(Res.string.bd_step_join, 1), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                SelectionContainer {
                    Column {
                        Text(stringResource(Res.string.share_wifi_name, h.ssid), style = MaterialTheme.typography.titleMedium)
                        h.passphrase?.let { Text(stringResource(Res.string.share_wifi_pass, it), style = MaterialTheme.typography.titleMedium) }
                    }
                }
                QrBox(wifiQr(h.ssid, h.passphrase), Modifier.widthIn(max = 260.dp))
            }
            val base = st.urls.firstOrNull()
            if (base != null) {
                val url = base + "c/"
                Text(if (st.hotspot != null) stringResource(Res.string.bd_step_open, 2) else stringResource(Res.string.bd_open_title), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                Text(stringResource(Res.string.bd_scan), style = MaterialTheme.typography.bodyMedium)
                QrBox(url, Modifier.widthIn(max = 300.dp))
                SelectionContainer {
                    Text(url, style = MaterialTheme.typography.headlineSmall, color = MaterialTheme.colorScheme.primary, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())
                }
                st.urls.drop(1).forEach {
                    Text(stringResource(Res.string.share_wifi_other, it + "c/"), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                val uri = LocalUriHandler.current
                OutlinedButton(onClick = { runCatching { uri.openUri(url) } }, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                    Text(stringResource(Res.string.bd_open_here))
                }
                Text(pluralStringResource(Res.plurals.bd_channels, st.communityChannels, st.communityChannels) + " · " + pluralStringResource(Res.plurals.bd_boards, st.communityBoards, st.communityBoards), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Text(stringResource(Res.string.bd_keep_open), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            OutlinedButton(onClick = { LocalShare.stop() }, modifier = Modifier.heightIn(min = 48.dp)) {
                Icon(painterResource(Res.drawable.ic_stop), null, Modifier.size(18.dp)); Spacer(Modifier.width(6.dp))
                Text(stringResource(Res.string.bd_close))
            }
            // Admin: only for whoever organises.
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(stringResource(Res.string.bd_admin_title), style = MaterialTheme.typography.titleSmall)
                    Text(stringResource(Res.string.bd_admin_key, st.communityKey), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                    Text(stringResource(Res.string.bd_admin_note), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    TextButton(onClick = { LocalShare.newCommunityKey() }) { Text(stringResource(Res.string.bd_new_key)) }
                }
            }
        }
        BoardsCopies()
    }
}

/** Save the boards to a file, or restore one (replaces what there is, after asking). */
@Composable
private fun BoardsCopies() {
    var message by remember { mutableStateOf<String?>(null) }
    var confirm by remember { mutableStateOf(false) }
    val saved = stringResource(Res.string.bd_saved)
    val restored = stringResource(Res.string.bd_restored)
    val failed = stringResource(Res.string.bd_copy_failed)
    val export = LocalShare.rememberCommunityExport { ok -> message = if (ok) saved else failed }
    val import = LocalShare.rememberCommunityImport { ok -> message = if (ok) restored else failed }
    Text(stringResource(Res.string.bd_copies_title), style = MaterialTheme.typography.titleSmall)
    // The automatic copy on the card or drive chosen in Packs.
    var sd by remember { mutableStateOf<Pair<Boolean, Long>?>(null) }
    var refresh by remember { mutableStateOf(0) }
    var confirmSd by remember { mutableStateOf(false) }
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    androidx.compose.runtime.LaunchedEffect(refresh) {
        while (true) { sd = LocalShare.boardsSdInfo(); kotlinx.coroutines.delay(20_000) }
    }
    val lang = AppSettings.effectiveLanguage
    sd?.let { (card, at) ->
        Text(
            when {
                !card -> stringResource(Res.string.bd_sd_none)
                at == 0L -> stringResource(Res.string.bd_sd_soon)
                else -> stringResource(Res.string.bd_sd_at, org.offark.app.platform.formatDateTime(at, lang))
            },
            style = MaterialTheme.typography.bodyMedium,
        )
        if (card && at != 0L) OutlinedButton(onClick = { message = null; confirmSd = true }, modifier = Modifier.heightIn(min = 48.dp)) {
            Text(stringResource(Res.string.bd_sd_restore))
        }
    }
    if (confirmSd) AlertDialog(
        onDismissRequest = { confirmSd = false },
        title = { Text(stringResource(Res.string.bd_sd_restore)) },
        text = { Text(stringResource(Res.string.bd_restore_text)) },
        confirmButton = {
            TextButton(onClick = {
                confirmSd = false
                scope.launch { message = if (LocalShare.restoreBoardsFromSd()) restored else failed; refresh++ }
            }) { Text(stringResource(Res.string.bd_sd_restore)) }
        },
        dismissButton = { TextButton(onClick = { confirmSd = false }) { Text(stringResource(Res.string.bd_cancel)) } },
    )
    Text(stringResource(Res.string.bd_copies_manual), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedButton(onClick = { message = null; export() }, modifier = Modifier.heightIn(min = 48.dp)) { Text(stringResource(Res.string.bd_save)) }
        OutlinedButton(onClick = { message = null; confirm = true }, modifier = Modifier.heightIn(min = 48.dp)) { Text(stringResource(Res.string.bd_restore)) }
    }
    Text(stringResource(Res.string.bd_copy_note), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    message?.let { Text(it, style = MaterialTheme.typography.bodyMedium) }
    if (confirm) AlertDialog(
        onDismissRequest = { confirm = false },
        title = { Text(stringResource(Res.string.bd_restore)) },
        text = { Text(stringResource(Res.string.bd_restore_text)) },
        confirmButton = { TextButton(onClick = { confirm = false; import() }) { Text(stringResource(Res.string.bd_restore)) } },
        dismissButton = { TextButton(onClick = { confirm = false }) { Text(stringResource(Res.string.bd_cancel)) } },
    )
}

private fun problemText(p: ShareProblem) = when (p) {
    // The app file does not matter here: only the boards are served.
    ShareProblem.NO_APK, ShareProblem.SPLIT_APK -> null
    ShareProblem.PORT -> Res.string.share_err_port
    ShareProblem.NO_NETWORK -> Res.string.share_err_no_network
    ShareProblem.HOTSPOT_UNSUPPORTED -> Res.string.share_err_hotspot_unsupported
    ShareProblem.HOTSPOT_INCOMPATIBLE -> Res.string.share_err_hotspot_incompatible
    ShareProblem.HOTSPOT_FAILED -> Res.string.share_err_hotspot_failed
    ShareProblem.PERMISSION -> Res.string.share_err_permission
}
