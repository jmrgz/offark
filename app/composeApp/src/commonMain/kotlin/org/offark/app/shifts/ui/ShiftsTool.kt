package org.offark.app.shifts.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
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
import org.offark.app.data.AppSettings
import org.offark.app.generated.resources.*
import org.offark.app.platform.formatTime
import org.offark.app.platform.nowMillis
import org.offark.app.platform.shareText
import org.offark.app.shifts.Roster
import org.offark.app.shifts.ShiftsPlatform
import org.offark.app.shifts.ShiftsStore
import org.offark.app.tools.ui.BigButton
import org.offark.app.tools.ui.NoteCard
import org.offark.app.tools.ui.ToolColumn
import org.offark.app.tools.ui.rememberNow

/** F49 «Turnos de guardia». */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ShiftsTool() {
    ToolColumn {
        LaunchedEffect(Unit) { ShiftsStore.reload() }
        val r = ShiftsStore.roster
        val now = rememberNow(15_000)
        val lang = AppSettings.effectiveLanguage
        var editing by remember { mutableStateOf(r.names.isEmpty()) }
        Text(stringResource(Res.string.sh_intro), style = MaterialTheme.typography.bodyLarge)
        if (r.remind && r.me != null) org.offark.app.tools.ui.AlarmsNote()

        if (!editing && r.names.isNotEmpty()) {
            val cur = r.current(now)!!
            val started = now >= cur.from
            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer), modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(stringResource(if (started) Res.string.sh_now else Res.string.sh_first), style = MaterialTheme.typography.labelLarge)
                    Text(cur.name, style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
                    Text(stringResource(Res.string.sh_until, formatTime(cur.from, lang), formatTime(cur.to, lang)), style = MaterialTheme.typography.titleMedium)
                }
            }
            if (started) BigButton(stringResource(Res.string.sh_hand_over, r.upcoming(now, 2).getOrNull(1)?.name ?: ""),
                onClick = { ShiftsStore.save(r.handOver(nowMillis())) }, modifier = Modifier.fillMaxWidth())
            Text(stringResource(Res.string.sh_next), style = MaterialTheme.typography.titleSmall)
            r.upcoming(now, minOf(10, r.names.size * 2)).drop(1).forEach { t ->
                Row(Modifier.fillMaxWidth()) {
                    Text(formatTime(t.from, lang) + "–" + formatTime(t.to, lang), modifier = Modifier.weight(0.45f), style = MaterialTheme.typography.bodyLarge)
                    Text(t.name, modifier = Modifier.weight(0.55f), style = MaterialTheme.typography.bodyLarge,
                        fontWeight = if (t.name == r.me) FontWeight.Bold else FontWeight.Normal)
                }
            }
            r.me?.let { me -> r.nextOf(me, now)?.let { Text(stringResource(Res.string.sh_my_next, formatTime(it.from, lang)), style = MaterialTheme.typography.bodyMedium) } }
            val title = stringResource(Res.string.sh_share_title)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = { shareText(title, ShiftsStore.asText(r, nowMillis(), title, { formatTime(it, lang) })) }) { Text(stringResource(Res.string.sh_share)) }
                OutlinedButton(onClick = { editing = true }) { Text(stringResource(Res.string.sh_edit)) }
            }
            Text(stringResource(Res.string.sh_share_note), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            // The guards are over: no roster and no more notices.
            var confirmClear by remember { mutableStateOf(false) }
            TextButton(onClick = { confirmClear = true }) { Text(stringResource(Res.string.sh_clear)) }
            if (confirmClear) androidx.compose.material3.AlertDialog(
                onDismissRequest = { confirmClear = false },
                title = { Text(stringResource(Res.string.sh_clear_q)) },
                text = { Text(stringResource(Res.string.sh_clear_text)) },
                confirmButton = { androidx.compose.material3.Button(onClick = { ShiftsStore.save(Roster()); confirmClear = false; editing = true }) { Text(stringResource(Res.string.sh_clear)) } },
                dismissButton = { TextButton(onClick = { confirmClear = false }) { Text(stringResource(Res.string.sh_cancel)) } },
            )
            return@ToolColumn
        }

        // Editing
        var text by remember { mutableStateOf(r.names.joinToString("\n")) }
        var shift by remember { mutableStateOf(r.shiftMin) }
        var me by remember { mutableStateOf(r.me) }
        var remind by remember { mutableStateOf(r.remind) }
        val names = text.lines().map { it.trim() }.filter { it.isNotEmpty() }.distinct().take(Roster.MAX_NAMES)
        OutlinedTextField(text, { text = it }, label = { Text(stringResource(Res.string.sh_names)) },
            placeholder = { Text(stringResource(Res.string.sh_names_hint)) }, minLines = 4, modifier = Modifier.fillMaxWidth())
        Text(stringResource(Res.string.sh_length), style = MaterialTheme.typography.titleSmall)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Roster.SHIFTS_MIN.forEach { m -> FilterChip(shift == m, { shift = m }, label = { Text("${m / 60} h") }) }
        }
        if (names.isNotEmpty()) {
            Text(stringResource(Res.string.sh_who_am_i), style = MaterialTheme.typography.titleSmall)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(me == null, { me = null }, label = { Text(stringResource(Res.string.sh_nobody)) })
                names.forEach { n -> FilterChip(me == n, { me = n }, label = { Text(n) }) }
            }
            if (ShiftsPlatform.supported) Row(verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(Res.string.sh_remind), modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
                Switch(remind, { remind = it })
            }
        }
        val askNotifications = org.offark.app.kit.rememberNotificationPermissionRequest {
            ShiftsStore.save(Roster(names, shift, nowMillis(), me?.takeIf { it in names }, remind)); editing = false
        }
        BigButton(stringResource(Res.string.sh_start), onClick = askNotifications, enabled = names.size >= 1, modifier = Modifier.fillMaxWidth())
        Text(stringResource(Res.string.sh_start_note), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (r.names.isNotEmpty()) TextButton(onClick = { editing = false }) { Text(stringResource(Res.string.sh_cancel)) }
    }
}
