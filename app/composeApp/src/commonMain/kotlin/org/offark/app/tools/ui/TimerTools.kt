package org.offark.app.tools.ui

import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import org.jetbrains.compose.resources.DrawableResource
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.stringResource
import org.offark.app.data.AppSettings
import org.offark.app.generated.resources.*
import org.offark.app.platform.formatDateTime
import org.offark.app.platform.formatTime
import org.offark.app.platform.nowMillis
import org.offark.app.platform.shareText
import org.offark.app.tools.KeepScreenOn
import org.offark.app.tools.LogEntry
import org.offark.app.tools.ToolsData
import org.offark.app.tools.algo.Coords
import org.offark.app.tools.algo.TimerInput
import org.offark.app.ui.LocalBrand

private data class Preset(val label: StringResource, val minutes: Double, val icon: DrawableResource)

private val PRESETS = listOf(
    Preset(Res.string.timer_boil1, 1.0, Res.drawable.ic_flame),
    Preset(Res.string.timer_boil3, 3.0, Res.drawable.ic_flame),
    Preset(Res.string.timer_bleach30, 30.0, Res.drawable.ic_droplet),
    Preset(Res.string.timer_bleach60, 60.0, Res.drawable.ic_droplet),
)

// ---------------------------------------------------------------------------
// Countdown timers (screen kept on; end times stored, so a killed app shows the truth)
// ---------------------------------------------------------------------------
@Composable
fun TimersTool(prefillSeconds: Int?, prefillLabel: String?) {
    val now = rememberNow(250)
    val pre = prefillSeconds?.let { TimerInput.split(it) }
    var minutes by remember { mutableStateOf(pre?.first?.toString() ?: "") }
    var seconds by remember { mutableStateOf(pre?.second?.takeIf { it > 0 }?.toString() ?: "") }
    var label by remember { mutableStateOf(prefillLabel ?: "") }
    val timers = ToolsData.timers
    val active = timers.isNotEmpty()
    if (active) KeepScreenOn()

    // Alarm while a finished timer is still on the list (up to 5 min after it ended).
    val ringing = timers.any { it.endMillis <= now && now - it.endMillis < 5 * 60_000 }
    LaunchedEffect(ringing) {
        while (ringing) { ringAlarm(3); delay(2000) }
    }

    val generic = stringResource(Res.string.timer_generic)
    ToolColumn {
        if (timers.isNotEmpty()) {
            Text(stringResource(Res.string.timer_running), style = MaterialTheme.typography.titleMedium)
            timers.sortedBy { it.endMillis }.forEach { t ->
                val left = t.endMillis - now
                val done = left <= 0
                Card(
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(
                        containerColor = if (done) LocalBrand.current.emergency else MaterialTheme.colorScheme.primaryContainer,
                        contentColor = if (done) LocalBrand.current.onEmergency else MaterialTheme.colorScheme.onPrimaryContainer,
                    ),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(t.label, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                            IconButton(onClick = { ToolsData.removeTimer(t.id) }) {
                                Icon(painterResource(Res.drawable.ic_close), stringResource(Res.string.timer_cancel))
                            }
                        }
                        Text(
                            if (done) stringResource(Res.string.timer_done) else clock(left + 999),
                            fontSize = if (done) 36.sp else 56.sp, fontWeight = FontWeight.Bold,
                        )
                        if (!done) LinearProgressIndicator(
                            progress = { (1f - left.toFloat() / t.durationMs).coerceIn(0f, 1f) },
                            modifier = Modifier.fillMaxWidth(),
                        ) else Button(onClick = { ToolsData.removeTimer(t.id) }, modifier = Modifier.heightIn(min = 48.dp)) {
                            Text(stringResource(Res.string.timer_dismiss))
                        }
                        Text(
                            stringResource(Res.string.timer_ends_at, formatTime(t.endMillis, AppSettings.effectiveLanguage)),
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                }
            }
            AlarmsNote()
            HorizontalDivider()
        }
        Text(stringResource(Res.string.timer_presets), style = MaterialTheme.typography.titleMedium)
        PRESETS.chunked(2).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                row.forEach { p ->
                    val text = stringResource(p.label)
                    OutlinedButton(
                        onClick = { ToolsData.startTimer(text, p.minutes) },
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.weight(1f).heightIn(min = 64.dp),
                    ) {
                        Icon(painterResource(p.icon), null, modifier = Modifier.size(20.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(text, style = MaterialTheme.typography.labelLarge)
                    }
                }
            }
        }
        Text(stringResource(Res.string.timer_presets_note), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        HorizontalDivider()
        Text(generic, style = MaterialTheme.typography.titleMedium)
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(
                value = minutes, onValueChange = { v -> minutes = v.filter { it.isDigit() || it == '.' || it == ',' }.take(5) },
                singleLine = true, label = { Text(stringResource(Res.string.timer_minutes)) },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                textStyle = MaterialTheme.typography.headlineSmall,
                modifier = Modifier.weight(1f),
            )
            Text(":", style = MaterialTheme.typography.headlineMedium)
            OutlinedTextField(
                value = seconds, onValueChange = { v -> seconds = v.filter { it.isDigit() }.take(2) },
                singleLine = true, label = { Text(stringResource(Res.string.ux_timer_seconds)) },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                textStyle = MaterialTheme.typography.headlineSmall,
                isError = seconds.isNotBlank() && (seconds.toIntOrNull() ?: 99) > 59,
                modifier = Modifier.weight(1f),
            )
        }
        Text(
            stringResource(Res.string.ux_timer_seconds_hint),
            style = MaterialTheme.typography.bodySmall,
            color = if (seconds.isNotBlank() && (seconds.toIntOrNull() ?: 99) > 59) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
        )
        OutlinedTextField(
            value = label, onValueChange = { label = it.take(30) }, singleLine = true,
            label = { Text(stringResource(Res.string.timer_label)) }, modifier = Modifier.fillMaxWidth(),
        )
        val total = TimerInput.seconds(minutes, seconds)
        BigButton(
            if (total != null) stringResource(Res.string.ux_timer_start_for, TimerInput.label(total)) else stringResource(Res.string.timer_start),
            enabled = total != null,
            onClick = { ToolsData.startTimerSeconds(label.ifBlank { generic + " " + TimerInput.label(total!!) }, total!!); label = "" },
            icon = Res.drawable.ic_play, modifier = Modifier.fillMaxWidth(),
        )
        NoteCard(stringResource(Res.string.timer_screen_note))
    }
}

// ---------------------------------------------------------------------------
// Tourniquet log (a record, not an alarm)
// ---------------------------------------------------------------------------
@Composable
fun TourniquetTool(onDiary: () -> Unit = {}) {
    val now = rememberNow(15_000)
    val lang = AppSettings.effectiveLanguage
    var note by remember { mutableStateOf("") }
    var confirmDelete by remember { mutableStateOf<LogEntry?>(null) }
    var copied by remember { mutableStateOf(false) }
    val shareTitle = stringResource(Res.string.tool_tourniquet)
    val lineFmt = stringResource(Res.string.tq_share_line)
    ToolColumn {
        NoteCard(stringResource(Res.string.tq_explain), title = stringResource(Res.string.tq_explain_title))
        OutlinedTextField(
            value = note, onValueChange = { note = it.take(40) }, singleLine = true,
            label = { Text(stringResource(Res.string.tq_note)) }, modifier = Modifier.fillMaxWidth(),
        )
        BigButton(
            stringResource(Res.string.tq_now), emergency = true, icon = Res.drawable.ic_clock,
            onClick = { ToolsData.addTourniquet(note); note = "" }, modifier = Modifier.fillMaxWidth(),
        )
        ToolsData.tourniquets.forEach { e ->
            Card(
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
                modifier = Modifier.fillMaxWidth().border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(16.dp)),
            ) {
                Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text("T " + formatTime(e.timeMillis, lang), fontSize = 44.sp, fontWeight = FontWeight.Bold)
                        Text(stringResource(Res.string.tq_ago, ago(now - e.timeMillis)), style = MaterialTheme.typography.titleMedium)
                        if (!isToday(e.timeMillis)) Text(formatDateTime(e.timeMillis, lang), style = MaterialTheme.typography.bodyMedium)
                        if (e.name.isNotBlank()) Text(e.name, style = MaterialTheme.typography.bodyLarge)
                    }
                    IconButton(onClick = { confirmDelete = e }) {
                        Icon(painterResource(Res.drawable.ic_trash), stringResource(Res.string.delete), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
        if (ToolsData.tourniquets.isNotEmpty()) {
            OutlinedButton(onClick = {
                val text = ToolsData.tourniquets.joinToString("\n") { e ->
                    lineFmt.replace("%1\$s", formatDateTime(e.timeMillis, lang)).replace("%2\$s", e.name).trimEnd(' ', '·')
                }
                copied = shareText(shareTitle, text)
            }) {
                Icon(painterResource(Res.drawable.ic_share), null, modifier = Modifier.size(18.dp))
                Text("  " + stringResource(Res.string.form_share))
            }
            if (copied) Text(stringResource(Res.string.form_copied), color = MaterialTheme.colorScheme.primary)
        }
        TextButton(onClick = onDiary) {
            Icon(painterResource(Res.drawable.tool_diary), null, modifier = Modifier.size(18.dp))
            Text("  " + stringResource(Res.string.diary_link))
        }
    }
    confirmDelete?.let { e ->
        ConfirmDeleteDialog(
            text = stringResource(Res.string.tq_delete_confirm, formatTime(e.timeMillis, lang)),
            onConfirm = { ToolsData.removeTourniquet(e.id); confirmDelete = null },
            onDismiss = { confirmDelete = null },
        )
    }
    LaunchedEffect(copied) { if (copied) { delay(2500); copied = false } }
}

// ---------------------------------------------------------------------------
// Medication log
// ---------------------------------------------------------------------------
@Composable
fun MedsTool(onDiary: () -> Unit = {}) {
    val now = rememberNow(15_000)
    val lang = AppSettings.effectiveLanguage
    var name by remember { mutableStateOf("") }
    var interval by remember { mutableStateOf("") }
    var confirmDelete by remember { mutableStateOf<LogEntry?>(null) }
    var copied by remember { mutableStateOf(false) }
    val shareTitle = stringResource(Res.string.tool_meds)
    val everyFmt = stringResource(Res.string.med_every)
    ToolColumn {
        NoteCard(stringResource(Res.string.med_explain))
        AlarmsNote()
        OutlinedTextField(
            value = name, onValueChange = { name = it.take(40) }, singleLine = true,
            label = { Text(stringResource(Res.string.med_name)) }, modifier = Modifier.fillMaxWidth(),
        )
        OutlinedTextField(
            value = interval, onValueChange = { v -> interval = v.filter { it.isDigit() || it == '.' || it == ',' }.take(4) },
            singleLine = true, label = { Text(stringResource(Res.string.med_interval)) },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
            modifier = Modifier.fillMaxWidth(),
        )
        BigButton(
            stringResource(Res.string.med_take_now), enabled = name.isNotBlank(), icon = Res.drawable.ic_plus,
            onClick = { ToolsData.addMedication(name, Coords.parseNumber(interval)?.takeIf { it > 0 }); name = ""; interval = "" },
            modifier = Modifier.fillMaxWidth(),
        )
        val meds = ToolsData.medications
        val latestIds = meds.groupBy { it.name.lowercase() }.mapValues { (_, v) -> v.maxBy { it.timeMillis }.id }.values.toSet()
        meds.forEach { e ->
            val next = e.intervalH?.let { e.timeMillis + (it * 3_600_000).toLong() }
            val due = next != null && e.id in latestIds && next <= now
            Card(
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(
                    containerColor = if (due) MaterialTheme.colorScheme.tertiaryContainer else MaterialTheme.colorScheme.surfaceContainer,
                    contentColor = if (due) MaterialTheme.colorScheme.onTertiaryContainer else MaterialTheme.colorScheme.onSurface,
                ),
                modifier = Modifier.fillMaxWidth().border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(16.dp)),
            ) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(e.name, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                        IconButton(onClick = { confirmDelete = e }) {
                            Icon(painterResource(Res.drawable.ic_trash), stringResource(Res.string.delete), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                    Text(
                        stringResource(Res.string.med_taken, if (isToday(e.timeMillis)) formatTime(e.timeMillis, lang) else formatDateTime(e.timeMillis, lang), ago(now - e.timeMillis)),
                        style = MaterialTheme.typography.bodyLarge,
                    )
                    if (next != null && e.id in latestIds) {
                        Text(
                            if (due) stringResource(Res.string.med_due, formatTime(next, lang))
                            else stringResource(Res.string.med_next, formatTime(next, lang)),
                            style = MaterialTheme.typography.titleSmall,
                        )
                        TextButton(onClick = { ToolsData.addMedication(e.name, e.intervalH) }) { Text(stringResource(Res.string.med_again)) }
                    }
                }
            }
        }
        if (meds.isNotEmpty()) {
            OutlinedButton(onClick = {
                val text = meds.joinToString("\n") { e ->
                    formatDateTime(e.timeMillis, lang) + " · " + e.name +
                        (e.intervalH?.let { " · " + everyFmt.replace("%1\$s", Coords.fixed(it, if (it % 1.0 == 0.0) 0 else 1)) } ?: "")
                }
                copied = shareText(shareTitle, text)
            }) {
                Icon(painterResource(Res.drawable.ic_share), null, modifier = Modifier.size(18.dp))
                Text("  " + stringResource(Res.string.form_share))
            }
            if (copied) Text(stringResource(Res.string.form_copied), color = MaterialTheme.colorScheme.primary)
        }
        NoteCard(stringResource(Res.string.med_alarm_note))
        TextButton(onClick = onDiary) {
            Icon(painterResource(Res.drawable.tool_diary), null, modifier = Modifier.size(18.dp))
            Text("  " + stringResource(Res.string.diary_link))
        }
    }
    confirmDelete?.let { e ->
        ConfirmDeleteDialog(
            text = stringResource(Res.string.med_delete_confirm, e.name),
            onConfirm = { ToolsData.removeMedication(e.id); confirmDelete = null },
            onDismiss = { confirmDelete = null },
        )
    }
    LaunchedEffect(copied) { if (copied) { delay(2500); copied = false } }
}

@Composable
internal fun ConfirmDeleteDialog(text: String, onConfirm: () -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        text = { Text(text, style = MaterialTheme.typography.bodyLarge) },
        confirmButton = { Button(onClick = onConfirm) { Text(stringResource(Res.string.delete)) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(Res.string.cancel)) } },
    )
}

/** Recent entries show only the time; older ones show the date too. */
private fun isToday(millis: Long): Boolean = nowMillis() - millis < 12 * 3_600_000L
