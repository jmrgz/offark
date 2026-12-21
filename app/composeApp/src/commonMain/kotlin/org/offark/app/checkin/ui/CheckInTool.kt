package org.offark.app.checkin.ui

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
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import org.jetbrains.compose.resources.stringResource
import org.offark.app.checkin.CheckIn
import org.offark.app.checkin.CheckInPlatform
import org.offark.app.checkin.CheckInStore
import org.offark.app.data.AppSettings
import org.offark.app.generated.resources.*
import org.offark.app.mesh.MeshPrefs
import org.offark.app.messages.Messages
import org.offark.app.platform.formatTime
import org.offark.app.tools.ui.BigButton
import org.offark.app.tools.ui.NoteCard
import org.offark.app.tools.ui.OnlyAndroidCard
import org.offark.app.tools.ui.ToolColumn
import org.offark.app.tools.ui.rememberNow

/** F47 «Aviso si no vuelvo». */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun CheckInTool(onOpenMessages: () -> Unit) {
    ToolColumn {
        Text(stringResource(Res.string.ci_intro), style = MaterialTheme.typography.bodyLarge)
        if (!CheckInPlatform.supported) { OnlyAndroidCard(stringResource(Res.string.ci_only_android)); return@ToolColumn }
        LaunchedEffect(Unit) { CheckInStore.reload(); if (Messages.available && !Messages.loaded) runCatching { Messages.load() } }
        val now = rememberNow(5_000)
        val lang = AppSettings.effectiveLanguage
        val c = CheckInStore.current
        org.offark.app.tools.ui.AlarmsNote()
        if (c != null) { Active(c, now, lang); return@ToolColumn }

        var note by remember { mutableStateOf("") }
        var minutes by remember { mutableStateOf(120) }
        var grace by remember { mutableStateOf(15) }
        var chosen by remember { mutableStateOf(setOf<String>()) }
        var withPosition by remember { mutableStateOf(true) }
        val askNotifications = org.offark.app.kit.rememberNotificationPermissionRequest {
            CheckInStore.start(note, minutes, grace, chosen.toList(), withPosition)
        }

        OutlinedTextField(note, { note = it.take(CheckIn.MAX_NOTE) }, label = { Text(stringResource(Res.string.ci_note)) },
            placeholder = { Text(stringResource(Res.string.ci_note_hint)) }, modifier = Modifier.fillMaxWidth())
        Text(stringResource(Res.string.ci_back_in), style = MaterialTheme.typography.titleSmall)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            CheckIn.DURATIONS_MIN.forEach { m -> FilterChip(minutes == m, { minutes = m }, label = { Text(duration(m)) }) }
        }
        Text(stringResource(Res.string.ci_back_at, formatTime(now + minutes * 60_000L, lang)), style = MaterialTheme.typography.bodyMedium)
        Text(stringResource(Res.string.ci_grace), style = MaterialTheme.typography.titleSmall)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            CheckIn.GRACES_MIN.forEach { m -> FilterChip(grace == m, { grace = m }, label = { Text(if (m == 0) stringResource(Res.string.ci_grace_none) else duration(m)) }) }
        }
        Text(stringResource(Res.string.ci_who), style = MaterialTheme.typography.titleSmall)
        val contacts = Messages.contacts
        if (contacts.isEmpty()) {
            NoteCard(stringResource(Res.string.ci_no_contacts), warning = true)
            OutlinedButton(onClick = onOpenMessages) { Text(stringResource(Res.string.ci_open_messages)) }
        } else contacts.forEach { ct ->
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                Checkbox(ct.address in chosen, { on -> chosen = if (on) chosen + ct.address else chosen - ct.address })
                Text(ct.name.ifBlank { ct.address.take(8) }, style = MaterialTheme.typography.bodyLarge)
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(Res.string.ci_position), style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
            Switch(withPosition, { withPosition = it })
        }
        if (!MeshPrefs.enabled) NoteCard(stringResource(Res.string.ci_mesh_off), warning = true)
        BigButton(stringResource(Res.string.ci_start), onClick = askNotifications, enabled = chosen.isNotEmpty(), modifier = Modifier.fillMaxWidth())
        Text(stringResource(Res.string.ci_how), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun Active(c: CheckIn, now: Long, lang: String) {
    if (c.sent) {
        NoteCard(stringResource(Res.string.ci_was_sent), warning = true)
        BigButton(stringResource(Res.string.ci_done), onClick = { CheckInStore.back() }, modifier = Modifier.fillMaxWidth())
        return
    }
    val asking = c.phase(now) == CheckIn.Phase.ASKING
    Card(colors = CardDefaults.cardColors(containerColor = if (asking) MaterialTheme.colorScheme.errorContainer else MaterialTheme.colorScheme.secondaryContainer), modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(stringResource(Res.string.ci_active_title, formatTime(c.deadline, lang)), style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
            val left = (c.deadline - now) / 60_000
            Text(
                if (left >= 0) stringResource(Res.string.ci_left, duration(left.toInt())) else stringResource(Res.string.ci_late, formatTime(c.fireAt, lang)),
                style = MaterialTheme.typography.titleMedium,
            )
            if (c.note.isNotBlank()) Text("“${c.note}”", style = MaterialTheme.typography.bodyLarge)
            val names = c.contacts.map { a -> Messages.contacts.firstOrNull { it.address == a }?.name?.ifBlank { null } ?: a.take(8) }
            Text(stringResource(Res.string.ci_will_warn, names.joinToString(", ")), style = MaterialTheme.typography.bodyMedium)
        }
    }
    BigButton(stringResource(Res.string.ci_back), onClick = { CheckInStore.back() }, modifier = Modifier.fillMaxWidth().heightIn(min = 72.dp))
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedButton(onClick = { CheckInStore.extend(30) }) { Text("+30 min") }
        OutlinedButton(onClick = { CheckInStore.extend(60) }) { Text("+1 h") }
        OutlinedButton(onClick = { CheckInStore.extend(120) }) { Text("+2 h") }
    }
    Text(stringResource(Res.string.ci_how), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable
private fun duration(min: Int): String = when {
    min < 60 -> stringResource(Res.string.ci_min, min)
    min % 60 == 0 -> stringResource(Res.string.ci_hours, min / 60)
    else -> stringResource(Res.string.ci_hours_min, min / 60, min % 60)
}
