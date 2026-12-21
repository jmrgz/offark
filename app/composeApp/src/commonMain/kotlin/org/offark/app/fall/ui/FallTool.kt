package org.offark.app.fall.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import org.jetbrains.compose.resources.stringResource
import org.offark.app.fall.FallPlatform
import org.offark.app.fall.FallReason
import org.offark.app.fall.FallSettings
import org.offark.app.fall.FallStore
import org.offark.app.generated.resources.*
import org.offark.app.mesh.MeshPrefs
import org.offark.app.messages.Messages
import org.offark.app.tools.ui.BigButton
import org.offark.app.tools.ui.NoteCard
import org.offark.app.tools.ui.OnlyAndroidCard
import org.offark.app.tools.ui.ToolColumn
import org.offark.app.tools.ui.rememberNow

/** F48 «Detector de caídas». */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun FallTool(onOpenMessages: () -> Unit) {
    ToolColumn {
        if (!FallPlatform.supported) { Text(stringResource(Res.string.fd_intro)); OnlyAndroidCard(stringResource(Res.string.fd_no_sensor)); return@ToolColumn }
        LaunchedEffect(Unit) {
            if (Messages.available && !Messages.loaded) runCatching { Messages.load() }
            if (FallStore.on) FallPlatform.start() // after a reboot the service is not running
        }
        if (FallStore.on) org.offark.app.tools.ui.AlarmsNote()
        val alarm = FallStore.alarm
        if (alarm != null) {
            val now = rememberNow(500)
            if (alarm.sent == null) {
                Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer), modifier = Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(stringResource(Res.string.fd_are_you_ok), style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
                        Text(stringResource(when (alarm.reason) { FallReason.FALL -> Res.string.fd_why_fall; FallReason.STILL -> Res.string.fd_why_still; FallReason.TEST -> Res.string.fd_why_test }),
                            style = MaterialTheme.typography.bodyLarge)
                        val left = ((alarm.deadline - now) / 1000).coerceAtLeast(0)
                        Text(stringResource(if (alarm.reason == FallReason.TEST) Res.string.fd_test_left else Res.string.fd_left, left.toInt()), style = MaterialTheme.typography.titleLarge)
                    }
                }
                BigButton(stringResource(Res.string.fd_fine), onClick = { FallStore.imFine() }, modifier = Modifier.fillMaxWidth().heightIn(min = 96.dp))
            } else {
                NoteCard(stringResource(Res.string.fd_was_sent, alarm.sent), warning = true)
                BigButton(stringResource(Res.string.fd_understood), onClick = { FallStore.imFine() }, modifier = Modifier.fillMaxWidth())
            }
            return@ToolColumn
        }

        Text(stringResource(Res.string.fd_intro), style = MaterialTheme.typography.bodyLarge)
        val s = FallStore.settings
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(Res.string.fd_falls), style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
            Switch(s.falls, { FallStore.save(s.copy(falls = it)); if (FallStore.on) FallPlatform.start() })
        }
        Text(stringResource(Res.string.fd_still), style = MaterialTheme.typography.titleSmall)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FallSettings.STILL_OPTIONS.forEach { m ->
                FilterChip(s.stillMin == m, { FallStore.save(s.copy(stillMin = m)); if (FallStore.on) FallPlatform.start() },
                    label = { Text(if (m == 0) stringResource(Res.string.fd_still_off) else if (m < 60) "$m min" else "${m / 60} h") })
            }
        }
        Text(stringResource(Res.string.fd_countdown), style = MaterialTheme.typography.titleSmall)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FallSettings.COUNTDOWNS.forEach { c -> FilterChip(s.countdownS == c, { FallStore.save(s.copy(countdownS = c)) }, label = { Text("$c s") }) }
        }
        Text(stringResource(Res.string.fd_who), style = MaterialTheme.typography.titleSmall)
        if (Messages.contacts.isEmpty()) {
            NoteCard(stringResource(Res.string.ci_no_contacts), warning = true)
            OutlinedButton(onClick = onOpenMessages) { Text(stringResource(Res.string.ci_open_messages)) }
        } else Messages.contacts.forEach { ct ->
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                Checkbox(ct.address in s.contacts, { on -> FallStore.save(s.copy(contacts = if (on) s.contacts + ct.address else s.contacts - ct.address)) })
                Text(ct.name.ifBlank { ct.address.take(8) }, style = MaterialTheme.typography.bodyLarge)
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(Res.string.ci_position), style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
            Switch(s.withPosition, { FallStore.save(s.copy(withPosition = it)) })
        }
        if (!MeshPrefs.enabled) NoteCard(stringResource(Res.string.ci_mesh_off), warning = true)
        if (s.contacts.isEmpty()) Text(stringResource(Res.string.fd_no_one), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        val askNotifications = org.offark.app.kit.rememberNotificationPermissionRequest { FallStore.turn(true) }
        if (FallStore.on) {
            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer), modifier = Modifier.fillMaxWidth()) {
                Text(stringResource(Res.string.fd_on), style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(16.dp))
            }
            OutlinedButton(onClick = { FallStore.turn(false) }, modifier = Modifier.fillMaxWidth()) { Text(stringResource(Res.string.fd_turn_off)) }
        } else BigButton(stringResource(Res.string.fd_turn_on), onClick = askNotifications, enabled = s.falls || s.stillMin > 0, modifier = Modifier.fillMaxWidth())
        OutlinedButton(onClick = { FallPlatform.test() }, modifier = Modifier.fillMaxWidth()) { Text(stringResource(Res.string.fd_test)) }
        NoteCard(stringResource(Res.string.fd_note))
    }
}
