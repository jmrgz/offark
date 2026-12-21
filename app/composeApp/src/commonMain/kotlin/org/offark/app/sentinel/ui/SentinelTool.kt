package org.offark.app.sentinel.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.ContentScale
import org.jetbrains.compose.resources.decodeToImageBitmap
import org.offark.app.sentinel.LogEntry
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.heightIn
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.input.pointer.pointerInput
import org.offark.app.sentinel.MotionDetector
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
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
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.LocalDensity
import kotlinx.coroutines.delay
import org.jetbrains.compose.resources.stringResource
import org.offark.app.data.AppSettings
import org.offark.app.kit.rememberNotificationPermissionRequest
import org.offark.app.kit.KitEngine
import org.offark.app.generated.resources.*
import org.offark.app.messages.QrScan
import org.offark.app.mesh.MeshPrefs
import org.offark.app.messages.rememberQrReader
import org.offark.app.messages.ui.QrBox
import org.offark.app.platform.KeyValueStore
import org.offark.app.platform.formatTime
import org.offark.app.platform.formatDate
import org.offark.app.sentinel.SentinelLog
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.launch
import org.offark.app.platform.nowMillis
import org.offark.app.sentinel.Coverage
import org.offark.app.sentinel.NoiseDetector
import org.offark.app.sentinel.Pairing
import org.offark.app.sentinel.SentinelEvent
import org.offark.app.sentinel.SentinelGuard
import org.offark.app.sentinel.SentinelPlatform
import org.offark.app.sentinel.SentinelWatch
import org.offark.app.sentinel.Sensitivity
import org.offark.app.sentinel.WatchState
import org.offark.app.sentinel.ArmSchedule
import org.offark.app.tools.ui.BigButton
import org.offark.app.tools.ui.NoteCard
import org.offark.app.tools.ui.OnlyAndroidCard
import org.offark.app.tools.ui.SectionTitle
import org.offark.app.tools.ui.ToolColumn
import org.offark.app.voice.rememberMicPermissionRequest

private const val K_ROLE = "sentinel.role"

/** Tools > Centinela (F45): one phone watches, another gets the alarm. */
@Composable
fun SentinelTool() {
    if (!SentinelPlatform.supported) { ToolColumn { OnlyAndroidCard(stringResource(Res.string.sen_web)) }; return }
    var role by remember { mutableStateOf(KeyValueStore.get(K_ROLE)) }
    fun choose(r: String?) { role = r; KeyValueStore.put(K_ROLE, r) }
    // Both roles run a service whose notification is the way to see it and stop it from outside the app:
    // Android 13+ hides it until this permission is given (a fresh install has not got it)
    val askNotif = rememberNotificationPermissionRequest { }
    LaunchedEffect(role) { if (role != null && KitEngine.notificationPermissionNeeded() != null) askNotif() }
    when (role) {
        "guard" -> GuardScreen(onStop = { SentinelGuard.stop(); choose(null) })
        "watch" -> WatchScreen(onStop = { SentinelWatch.stop(); choose(null) })
        else -> ToolColumn {
            Text(stringResource(Res.string.sen_intro), style = MaterialTheme.typography.bodyLarge)
            NoteCard(stringResource(Res.string.sen_beta_note), warning = true)
            RoleCard(stringResource(Res.string.sen_role_watch), stringResource(Res.string.sen_role_watch_sub)) { choose("watch") }
            RoleCard(stringResource(Res.string.sen_role_guard), stringResource(Res.string.sen_role_guard_sub)) { choose("guard") }
            NoteCard(stringResource(Res.string.sen_keep_open))
        }
    }
}

/**
 * When the system hides OffArk's notifications: says what is lost ([text]) and asks again or opens the settings.
 * [onAllowed] runs when they are let through again: the service's notification, posted while hidden, is not shown by itself.
 */
@Composable
private fun NotificationsWarning(text: String, onAllowed: () -> Unit) {
    // Checked again while the screen is open: the user may come back from the system settings
    var blocked by remember { mutableStateOf(SentinelPlatform.notificationsBlocked()) }
    LaunchedEffect(Unit) { while (true) { delay(2_000); blocked = SentinelPlatform.notificationsBlocked() } }
    var wasBlocked by remember { mutableStateOf(blocked) }
    LaunchedEffect(blocked) { if (wasBlocked && !blocked) onAllowed(); wasBlocked = blocked }
    // Asked first; once refused for good Android does not show the dialog again: then its settings
    val ask = rememberNotificationPermissionRequest { granted ->
        blocked = SentinelPlatform.notificationsBlocked()
        if (!granted && blocked) SentinelPlatform.openNotificationSettings()
    }
    if (!blocked) return
    NoteCard(text, warning = true)
    OutlinedButton(onClick = { if (KitEngine.notificationPermissionNeeded() != null) ask() else SentinelPlatform.openNotificationSettings() }) {
        Text(stringResource(Res.string.sen_g_notif_open))
    }
}

/** The camera's tiny picture, upright, with the zone grid: tap a cell to watch it or not. */
@Composable
private fun ZoneEditor(px: ByteArray) {
    val w = MotionDetector.W
    val h = MotionDetector.H
    if (px.size != w * h) return
    // Again when the phone is turned: the picture must stay upright in landscape too
    val window = LocalWindowInfo.current.containerSize
    val rot = remember(window) { SentinelPlatform.cameraRotation().let { ((it % 360) + 360) % 360 } }
    val maxHeight = with(LocalDensity.current) { (window.height * 0.6f).toDp() }
    val turned = rot == 90 || rot == 270
    val dw = if (turned) h else w
    val dh = if (turned) w else h
    // Display pixel -> picture pixel (the picture turned clockwise by rot)
    fun frameIndex(dx: Int, dy: Int): Int {
        val (fx, fy) = when (rot) {
            90 -> dy to (h - 1 - dx)
            180 -> (w - 1 - dx) to (h - 1 - dy)
            270 -> (w - 1 - dy) to dx
            else -> dx to dy
        }
        return fy * w + fx
    }
    val zone = SentinelWatch.zone
    val line = MaterialTheme.colorScheme.primary
    SectionTitle(stringResource(Res.string.sen_w_zone))
    Text(stringResource(Res.string.sen_w_zone_help), style = MaterialTheme.typography.bodyMedium)
    Canvas(
        Modifier.widthIn(max = maxHeight * dw / dh).fillMaxWidth(if (turned) 0.6f else 1f).aspectRatio(dw.toFloat() / dh)
            .pointerInput(rot) {
                detectTapGestures { o ->
                    val dx = (o.x / size.width * dw).toInt().coerceIn(0, dw - 1)
                    val dy = (o.y / size.height * dh).toInt().coerceIn(0, dh - 1)
                    SentinelWatch.toggleZoneCell(MotionDetector.cellOf(frameIndex(dx, dy)))
                }
            },
    ) {
        val cw = size.width / dw
        val ch = size.height / dh
        for (dy in 0 until dh) for (dx in 0 until dw) {
            val i = frameIndex(dx, dy)
            var v = (px[i].toInt() and 0xFF) / 255f
            val watched = zone.isNotEmpty() && MotionDetector.cellOf(i) in zone
            if (zone.isNotEmpty() && !watched) v *= 0.3f
            drawRect(Color(v, v, v), Offset(dx * cw, dy * ch), Size(cw + 0.5f, ch + 0.5f))
            // A tint on the watched cells, visible even when the picture is dark
            if (watched) drawRect(line.copy(alpha = 0.3f), Offset(dx * cw, dy * ch), Size(cw + 0.5f, ch + 0.5f))
        }
        // Cell borders: where the cell changes from one display pixel to the next
        for (dx in 1 until dw) if (MotionDetector.cellOf(frameIndex(dx, 0)) != MotionDetector.cellOf(frameIndex(dx - 1, 0)))
            drawLine(line, Offset(dx * cw, 0f), Offset(dx * cw, size.height), 2f)
        for (dy in 1 until dh) if (MotionDetector.cellOf(frameIndex(0, dy)) != MotionDetector.cellOf(frameIndex(0, dy - 1)))
            drawLine(line, Offset(0f, dy * ch), Offset(size.width, dy * ch), 2f)
        if (zone.isNotEmpty()) for (dy in 0 until dh) for (dx in 0 until dw) {
            val c = MotionDetector.cellOf(frameIndex(dx, dy))
            if (c in zone && (dx == 0 || MotionDetector.cellOf(frameIndex(dx - 1, dy)) != c) && (dy == 0 || MotionDetector.cellOf(frameIndex(dx, dy - 1)) != c))
                drawCircle(line, minOf(cw, ch) * 1.6f, Offset((dx + 2) * cw, (dy + 2) * ch))
        }
    }
    if (zone.isNotEmpty()) TextButton(onClick = { SentinelWatch.clearZone() }) { Text(stringResource(Res.string.sen_w_zone_all)) }
}

@Composable
private fun RoleCard(title: String, sub: String, onClick: () -> Unit) {
    Card(onClick = onClick, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(title, style = MaterialTheme.typography.titleLarge)
            Text(sub, style = MaterialTheme.typography.bodyMedium)
        }
    }
}

/** Seconds ticking, for "last heard N s ago" and the like. */
@Composable
private fun rememberNow() = produceState(nowMillis()) { while (true) { delay(1_000); value = nowMillis() } }.value

@Composable
private fun stateText(s: String?): String = when {
    s == WatchState.ARMED -> stringResource(Res.string.sen_state_armed)
    s?.startsWith("arming:") == true -> stringResource(Res.string.sen_state_arming, s.substringAfter(':').toIntOrNull() ?: 0)
    else -> stringResource(Res.string.sen_state_disarmed)
}

@Composable
private fun kindText(kind: String) = when (kind) {
    "noise" -> stringResource(Res.string.sen_kind_noise)
    "knock" -> stringResource(Res.string.sen_kind_knock)
    "door" -> stringResource(Res.string.sen_kind_door)
    "light" -> stringResource(Res.string.sen_kind_light)
    "motion" -> stringResource(Res.string.sen_kind_motion)
    "off_restart" -> stringResource(Res.string.sen_kind_off_restart)
    "off_local" -> stringResource(Res.string.sen_kind_off_local)
    "mesh" -> stringResource(Res.string.sen_kind_mesh)
    "sched_on" -> stringResource(Res.string.sen_kind_sched_on)
    "sched_off" -> stringResource(Res.string.sen_kind_sched_off)
    "armed" -> stringResource(Res.string.sen_kind_armed)
    "disarmed" -> stringResource(Res.string.sen_kind_disarmed)
    "silent" -> stringResource(Res.string.sen_kind_silent)
    "link_lost" -> stringResource(Res.string.sen_kind_link_lost)
    "link_back" -> stringResource(Res.string.sen_kind_link_back)
    "mesh_sent" -> stringResource(Res.string.sen_kind_mesh_sent)
    "photo" -> stringResource(Res.string.sen_kind_photo)
    "cry" -> stringResource(Res.string.sen_kind_cry)
    "listened" -> stringResource(Res.string.sen_kind_listened)
    "watched" -> stringResource(Res.string.sen_kind_watched)
    "photo_sent" -> stringResource(Res.string.sen_kind_photo_sent)
    else -> kind
}

/** F64: arms itself at a time every day and disarms at another. Half-hour steps, enough for a house. */
@Composable
private fun ScheduleSection() {
    val sch = SentinelWatch.schedule
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(stringResource(Res.string.sen_w_sched), style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
        Switch(sch.on, { SentinelWatch.updateSchedule(ArmSchedule(it, sch.fromMin, sch.toMin)) })
    }
    Text(stringResource(Res.string.sen_w_sched_text), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    if (!sch.on) return
    TimeStepper(stringResource(Res.string.sen_w_sched_from), sch.fromMin) { SentinelWatch.updateSchedule(ArmSchedule(true, it, sch.toMin)) }
    TimeStepper(stringResource(Res.string.sen_w_sched_to), sch.toMin) { SentinelWatch.updateSchedule(ArmSchedule(true, sch.fromMin, it)) }
    if (sch.fromMin == sch.toMin) Text(stringResource(Res.string.sen_w_sched_same), color = MaterialTheme.colorScheme.error)
    else Text(stringResource(Res.string.sen_w_sched_keep), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable
private fun TimeStepper(label: String, minute: Int, onChange: (Int) -> Unit) {
    fun step(d: Int) = onChange(((minute + d) % 1440 + 1440) % 1440)
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(label, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
        OutlinedButton(onClick = { step(-30) }, modifier = Modifier.heightIn(min = 48.dp)) { Text("−") }
        Text(ArmSchedule.hhmm(minute), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
        OutlinedButton(onClick = { step(30) }, modifier = Modifier.heightIn(min = 48.dp)) { Text("+") }
    }
}

/** F46 A: the history kept on this phone, by day, newest first; [showWho] on the guard (which sentinel). */
@Composable
private fun History(log: SentinelLog, showWho: Boolean) {
    LaunchedEffect(log) { runCatching { log.load() } }
    val scope = rememberCoroutineScope()
    val lang = AppSettings.effectiveLanguage
    var onlyAlarms by remember { mutableStateOf(false) }
    var shown by remember { mutableIntStateOf(30) }
    var sure by remember { mutableStateOf(false) }
    val all = log.entries
    val alarms = all.count { it.kind in SentinelLog.ALARMS }
    val list = if (onlyAlarms) all.filter { it.kind in SentinelLog.ALARMS } else all
    SectionTitle(stringResource(Res.string.sen_history))
    if (all.isNotEmpty()) Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        FilterChip(!onlyAlarms, { onlyAlarms = false }, label = { Text(stringResource(Res.string.sen_filter_all)) }, modifier = Modifier.heightIn(min = 48.dp))
        FilterChip(onlyAlarms, { onlyAlarms = true }, label = { Text(stringResource(Res.string.sen_filter_alarms, alarms)) }, modifier = Modifier.heightIn(min = 48.dp))
    }
    if (list.isEmpty()) Text(stringResource(Res.string.sen_no_events), style = MaterialTheme.typography.bodyMedium)
    var day: String? = null
    list.take(shown).forEach { e ->
        val d = formatDate(e.at, lang)
        if (d != day) {
            day = d
            Text(d, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(top = 6.dp))
        }
        val alarm = e.kind in SentinelLog.ALARMS
        val detail = when (e.detail) {
            "guard" -> stringResource(Res.string.sen_by_guard)
            "screen" -> stringResource(Res.string.sen_by_screen)
            "sched" -> stringResource(Res.string.sen_by_sched)
            else -> e.detail.ifBlank { null }
        }
        if (e.kind == "photo") { PhotoEntry(log, e, showWho, lang); return@forEach }
        Text(
            iconOf(e.kind) + "  " + formatTime(e.at, lang) + " · " +
                listOfNotNull(e.who.takeIf { showWho && it.isNotBlank() }, kindText(e.kind), detail).joinToString(" · "),
            style = MaterialTheme.typography.bodyLarge,
            fontWeight = if (alarm) FontWeight.Bold else FontWeight.Normal,
            color = if (alarm) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface,
        )
    }
    if (list.size > shown) TextButton(onClick = { shown += 50 }) { Text(stringResource(Res.string.sen_more, list.size - shown)) }
    Text(stringResource(Res.string.sen_history_note), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    if (all.isNotEmpty()) TextButton(onClick = {
        if (sure) { sure = false; scope.launch { runCatching { log.clear() } } } else sure = true
    }) { Text(stringResource(if (sure) Res.string.sen_clear_sure else Res.string.sen_clear), color = if (sure) MaterialTheme.colorScheme.error else Color.Unspecified) }
}

/** F46 B: a photo in the history: closed until tapped (it is the inside of a home), read from its encrypted file. */
@Composable
private fun PhotoEntry(log: SentinelLog, e: LogEntry, showWho: Boolean, lang: String) {
    var open by remember(e.detail) { mutableStateOf(false) }
    TextButton(onClick = { open = !open }, modifier = Modifier.heightIn(min = 48.dp)) {
        Text(
            formatTime(e.at, lang) + " · " + listOfNotNull(e.who.takeIf { showWho && it.isNotBlank() }).joinToString("") { "$it · " } +
                stringResource(if (open) Res.string.sen_photo_hide else Res.string.sen_photo_show),
        )
    }
    if (open) {
        val img by produceState<ImageBitmap?>(null, e.detail) { value = log.photo(e.detail)?.let { runCatching { it.decodeToImageBitmap() }.getOrNull() } }
        img?.let { AlarmPhoto(it) }
    }
}

@Composable
private fun AlarmPhoto(img: ImageBitmap) {
    Image(img, null, contentScale = ContentScale.Fit, modifier = Modifier.fillMaxWidth().aspectRatio(img.width.toFloat() / img.height.coerceAtLeast(1)))
}

private fun iconOf(kind: String) = when (kind) {
    "noise" -> "🔊"; "knock" -> "💥"; "door" -> "🚪"; "light" -> "💡"; "motion" -> "👁️"; "cry" -> "👶"; "listened" -> "🎧"; "watched" -> "📹"
    "armed", "sched_on" -> "🔒"; "disarmed", "sched_off" -> "🔓"
    "off_restart", "off_local" -> "⚠️"; "silent" -> "🔇"
    "link_lost" -> "📵"; "link_back" -> "📶"; "mesh", "mesh_sent" -> "📨"; "photo", "photo_sent" -> "📷"
    else -> "•"
}

/** 🟢 / 🟡 / 🔴 and what to do about it. */
@Composable
private fun CoverageLine(c: Coverage, rtt: Long?) {
    val (dot, text) = when (c) {
        Coverage.GOOD -> "🟢" to stringResource(Res.string.sen_cov_good)
        Coverage.WEAK -> "🟡" to stringResource(Res.string.sen_cov_weak)
        Coverage.NONE -> "🔴" to stringResource(Res.string.sen_cov_none)
    }
    Text(
        "$dot $text" + (rtt?.takeIf { c != Coverage.NONE }?.let { " · $it ms" } ?: ""),
        style = MaterialTheme.typography.bodyLarge,
        color = if (c == Coverage.GOOD) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.error,
    )
}

/** No router around: this phone makes the Wi-Fi, and its QR lets the sentinel's camera join it. */
@Composable
private fun HotspotSection() {
    val ask = org.offark.app.share.LocalShare.rememberHotspotPermission { granted -> if (granted) SentinelGuard.startHotspot() }
    val h = SentinelGuard.hotspot
    if (h == null) {
        OutlinedButton(onClick = ask, enabled = !SentinelGuard.hotspotBusy) {
            Text(stringResource(if (SentinelGuard.hotspotBusy) Res.string.sen_g_hotspot_busy else Res.string.sen_g_hotspot_make))
        }
        Text(stringResource(Res.string.sen_g_hotspot_sub), style = MaterialTheme.typography.bodyMedium)
        SentinelGuard.hotspotFailed?.let {
            Text(stringResource(if (it) Res.string.sen_g_hotspot_incompatible else Res.string.sen_g_hotspot_failed), color = MaterialTheme.colorScheme.error)
        }
    } else {
        Text(stringResource(Res.string.sen_g_hotspot_steps), style = MaterialTheme.typography.bodyLarge)
        QrBox(org.offark.app.sentinel.wifiQr(h.ssid, h.password))
        SelectionContainer {
            Text(stringResource(Res.string.sen_g_hotspot_on, h.ssid, h.password ?: "—"), style = MaterialTheme.typography.titleMedium)
        }
        TextButton(onClick = { SentinelGuard.stopHotspot() }) { Text(stringResource(Res.string.sen_g_hotspot_off)) }
        HorizontalDivider()
    }
}

@Composable
private fun GuardScreen(onStop: () -> Unit) {
    // Goes on with the screen off or the app closed (SentinelService) until "Detener"
    val title = stringResource(Res.string.sen_notif_guard_title)
    val text = stringResource(Res.string.sen_notif_guard_text)
    val stop = stringResource(Res.string.sen_stop)
    LaunchedEffect(Unit) { SentinelGuard.start(); if (SentinelGuard.running) SentinelPlatform.keepRunning("guard", title, text, stop) }
    val now = rememberNow()
    val peer = SentinelGuard.peer
    val alarm = SentinelGuard.alarm
    var showCode by remember { mutableStateOf(false) }
    val lang = AppSettings.effectiveLanguage
    ToolColumn {
        NotificationsWarning(stringResource(Res.string.sen_g_notif_blocked)) { if (SentinelGuard.running) SentinelPlatform.keepRunning("guard", title, text, stop) }
        if (alarm != null) {
            Card(colors = CardDefaults.cardColors(containerColor = Color(0xFFB00020), contentColor = Color.White), modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(stringResource(Res.string.sen_alarm_title), style = MaterialTheme.typography.displaySmall, fontWeight = FontWeight.Bold)
                    val e = alarm.event
                    Text(
                        if (e == null) stringResource(Res.string.sen_alarm_silent, alarm.from)
                        else stringResource(Res.string.sen_alarm_event, alarm.from, (if (e.kind == "mesh") e.detail + " " + kindText(e.kind) else kindText(e.kind) + " " + e.detail).trim(), formatTime(e.at, lang)),
                        style = MaterialTheme.typography.titleLarge,
                    )
                    SentinelGuard.alarmPhoto?.let { bytes ->
                        val img = remember(bytes) { runCatching { bytes.decodeToImageBitmap() }.getOrNull() }
                        img?.let { AlarmPhoto(it) }
                    }
                    BigButton(stringResource(Res.string.sen_silence), onClick = { SentinelGuard.silence() }, modifier = Modifier.fillMaxWidth().height(72.dp))
                }
            }
        }
        if (peer != null) {
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        stringResource(if (peer.connected) Res.string.sen_g_connected else Res.string.sen_g_lost, peer.name),
                        style = MaterialTheme.typography.titleLarge,
                        color = if (peer.connected) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.error,
                    )
                    Text(stateText(peer.state), style = MaterialTheme.typography.titleMedium)
                    CoverageLine(Coverage.of(peer, now), peer.rtt)
                    Text(stringResource(Res.string.sen_g_heard, ((now - peer.lastHeard) / 1000).coerceAtLeast(0).toInt()), style = MaterialTheme.typography.bodyMedium)
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                BigButton(stringResource(Res.string.sen_arm), onClick = { SentinelGuard.arm() }, modifier = Modifier.weight(1f).height(72.dp),
                    enabled = peer.connected && !WatchState.isOn(peer.state))
                BigButton(stringResource(Res.string.sen_disarm), onClick = { SentinelGuard.disarm() }, modifier = Modifier.weight(1f).height(72.dp),
                    enabled = peer.connected && WatchState.isOn(peer.state), emergency = true)
            }
            SentinelGuard.unanswered?.let { Text(stringResource(Res.string.sen_g_unanswered), color = MaterialTheme.colorScheme.error) }
            // F46 C: hear the sentinel live (if it allows it)
            OutlinedButton(onClick = { SentinelGuard.listen(!SentinelGuard.listening) }, enabled = peer.connected || SentinelGuard.listening,
                modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp)) {
                Text(stringResource(if (SentinelGuard.listening) Res.string.sen_g_listen_stop else Res.string.sen_g_listen), style = MaterialTheme.typography.titleMedium)
            }
            if (SentinelGuard.listening) Text(
                stringResource(Res.string.sen_g_listening, peer.name, "🔊 " + "▮".repeat((SentinelGuard.listenLevel * 20).toInt().coerceIn(0, 10)).ifEmpty { "·" }),
                style = MaterialTheme.typography.titleMedium,
            )
            if (SentinelGuard.listenRefused) Text(stringResource(Res.string.sen_g_listen_refused), color = MaterialTheme.colorScheme.error)
            // F46 D: see the sentinel's camera live (if it allows it)
            OutlinedButton(onClick = { SentinelGuard.watch(!SentinelGuard.watching) }, enabled = peer.connected || SentinelGuard.watching,
                modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp)) {
                Text(stringResource(if (SentinelGuard.watching) Res.string.sen_g_video_stop else Res.string.sen_g_video), style = MaterialTheme.typography.titleMedium)
            }
            if (SentinelGuard.watching) {
                val frame = SentinelGuard.videoFrame
                val img = remember(frame) { frame?.let { runCatching { it.decodeToImageBitmap() }.getOrNull() } }
                if (img != null) {
                    AlarmPhoto(img)
                    val age = (now - SentinelGuard.videoAt) / 1000
                    Text(
                        if (age >= 3) stringResource(Res.string.sen_g_video_late, age.toInt()) else stringResource(Res.string.sen_g_video_live, peer.name),
                        style = MaterialTheme.typography.bodyMedium,
                        color = if (age >= 3) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                } else Text(stringResource(Res.string.sen_g_video_waiting), style = MaterialTheme.typography.bodyMedium)
            }
            if (SentinelGuard.videoRefused) Text(stringResource(Res.string.sen_g_video_refused), color = MaterialTheme.colorScheme.error)
        } else {
            SectionTitle(stringResource(Res.string.sen_g_waiting))
        }
        val code = SentinelGuard.code
        if (peer == null || showCode) {
            HotspotSection()
            if (code == null) NoteCard(stringResource(Res.string.sen_g_nonet), warning = true)
            else {
                Text(stringResource(Res.string.sen_g_scan), style = MaterialTheme.typography.bodyLarge)
                QrBox(code)
                SelectionContainer { Text(code, style = MaterialTheme.typography.bodySmall) }
            }
            TextButton(onClick = { SentinelGuard.refresh() }) { Text(stringResource(Res.string.sen_g_refresh)) }
        } else {
            TextButton(onClick = { showCode = true }) { Text(stringResource(Res.string.sen_g_show_code)) }
        }
        HorizontalDivider()
        SectionTitle(stringResource(Res.string.sen_g_mode))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            SentinelGuard.Mode.entries.forEach { m ->
                FilterChip(SentinelGuard.mode == m, { SentinelGuard.updateMode(m) }, label = {
                    Text(stringResource(when (m) { SentinelGuard.Mode.VIBRATE -> Res.string.sen_mode_vibrate; SentinelGuard.Mode.SCREEN -> Res.string.sen_mode_screen; SentinelGuard.Mode.SIREN -> Res.string.sen_mode_siren }))
                })
            }
        }
        Text(stringResource(when (SentinelGuard.mode) {
            SentinelGuard.Mode.VIBRATE -> Res.string.sen_mode_vibrate_sub; SentinelGuard.Mode.SCREEN -> Res.string.sen_mode_screen_sub; SentinelGuard.Mode.SIREN -> Res.string.sen_mode_siren_sub
        }), style = MaterialTheme.typography.bodyMedium)
        // Backup path when the Wi-Fi fails: the mesh of Mensajes, if it is on
        Text(stringResource(if (MeshPrefs.enabled) Res.string.sen_mesh_on else Res.string.sen_mesh_off_guard), style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant)
        HorizontalDivider()
        History(SentinelGuard.log, showWho = true)
        NoteCard(stringResource(Res.string.sen_keep_open))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = onStop) { Text(stringResource(Res.string.sen_stop)) }
            TextButton(onClick = { SentinelGuard.forget() }) { Text(stringResource(Res.string.sen_g_forget)) }
        }
    }
}

@Composable
private fun WatchScreen(onStop: () -> Unit) {
    val title = stringResource(Res.string.sen_notif_watch_title)
    val text = stringResource(Res.string.sen_notif_watch_text, SentinelWatch.name.ifBlank { title })
    val stop = stringResource(Res.string.sen_stop)
    var error by remember { mutableStateOf<String?>(null) }
    var typed by remember { mutableStateOf("") }
    val bad = stringResource(Res.string.sen_w_bad)
    fun take(text: String) {
        val p = Pairing.parse(text)
        if (p == null) error = bad else { error = null; typed = ""; SentinelWatch.pairWith(p) }
    }
    val reader = rememberQrReader { scan ->
        when (scan) {
            is QrScan.Found -> take(scan.text)
            QrScan.NotFound -> error = bad
            else -> {}
        }
    }
    var micDenied by remember { mutableStateOf(false) }
    // Each answer from a permission dialog: read the permissions again (granting does not redraw the screen by itself)
    var answers by remember { mutableIntStateOf(0) }
    val askMic = rememberMicPermissionRequest { granted, _ -> micDenied = !granted; answers++; if (granted) SentinelWatch.restartMic() }
    var camDenied by remember { mutableStateOf(false) }
    val askCam = org.offark.app.sentinel.rememberCameraPermissionRequest { granted -> camDenied = !granted; answers++; if (granted) SentinelWatch.restartCamera() }
    val camNow = answers.let { SentinelPlatform.cameraPermission() }
    // Permission given outside the dialog (the app's settings): pick it up when back on screen
    val micNow = answers.let { SentinelPlatform.micPermission() }
    // Started (or the service redone with the microphone once allowed); goes on with the screen off until "Detener"
    // Again when a permission arrives or the camera is switched: the service declares what it uses
    LaunchedEffect(micNow, camNow, SentinelWatch.cameraOn, SentinelWatch.stoppedInBackground) {
        // Stopped in the background (disarmed, no guard): not again until the app is in front
        if (SentinelWatch.stoppedInBackground) return@LaunchedEffect
        SentinelWatch.start()
        if (micNow && SentinelWatch.level == null) SentinelWatch.restartMic()
        SentinelPlatform.keepRunning("watch", title, text, stop)
    }
    val state = SentinelWatch.state
    ToolColumn {
        NotificationsWarning(stringResource(Res.string.sen_w_notif_blocked)) { SentinelPlatform.keepRunning("watch", title, text, stop) }
        // Arm / disarm and where it stands
        // Lying sideways (landscape, plugged in) the screen is short: state and button on one row, smaller
        val short = with(LocalDensity.current) { LocalWindowInfo.current.containerSize.height.toDp() } < 520.dp
        val armButton: @Composable (Modifier) -> Unit = { m ->
            if (WatchState.isOn(state)) BigButton(stringResource(Res.string.sen_disarm), onClick = { SentinelWatch.disarm() }, modifier = m, emergency = true)
            else BigButton(stringResource(Res.string.sen_arm), onClick = { SentinelWatch.arm() }, modifier = m)
        }
        val stateLine: @Composable (Modifier) -> Unit = { m ->
            Text(stateText(state), style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold, modifier = m,
                color = if (WatchState.isOn(state)) Color(0xFFB00020) else MaterialTheme.colorScheme.onSurface)
        }
        if (short) Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            stateLine(Modifier.weight(1f))
            armButton(Modifier.weight(1f).height(56.dp))
        } else {
            stateLine(Modifier)
            armButton(Modifier.fillMaxWidth().height(80.dp))
        }
        if (SentinelWatch.watched) Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.tertiaryContainer), modifier = Modifier.fillMaxWidth()) {
            Text(stringResource(Res.string.sen_w_watched), style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold, modifier = Modifier.padding(16.dp))
        }
        if (SentinelWatch.listened) Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.tertiaryContainer), modifier = Modifier.fillMaxWidth()) {
            Text(stringResource(Res.string.sen_w_listened), style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold, modifier = Modifier.padding(16.dp))
        }
        // What it senses right now, in one line (the detailed meters are further down)
        val live = buildList {
            if (SentinelWatch.noiseOn) SentinelWatch.level?.let { add("🔊 ${it.toInt()} dB") }
            if (SentinelWatch.knockOn) add("📳 ${((SentinelWatch.jolt * 100).toInt() / 100.0)}")
            if (SentinelWatch.doorOn) SentinelWatch.doorChange?.let { add("🚪 ${it.toInt()} µT") }
            if (SentinelWatch.lightOn) SentinelWatch.lux?.let { add("💡 ${it.toInt()} lux") }
            if (SentinelWatch.cameraOn) SentinelWatch.motion?.let { add("📷 ${(it * 100).toInt()} %") }
        }
        if (live.isNotEmpty()) Text(live.joinToString("   "), style = MaterialTheme.typography.titleMedium)

        // The guard
        val pairing = SentinelWatch.pairing
        if (pairing == null) {
            SectionTitle(stringResource(Res.string.sen_w_pair))
            if (reader.available) BigButton(stringResource(Res.string.sen_w_scan), onClick = reader.takePhoto, modifier = Modifier.fillMaxWidth())
            OutlinedTextField(typed, { typed = it }, label = { Text(stringResource(Res.string.sen_w_type)) }, singleLine = true, modifier = Modifier.fillMaxWidth())
            if (typed.isNotBlank()) OutlinedButton(onClick = { take(typed) }) { Text(stringResource(Res.string.sen_w_use)) }
            error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        } else {
            Text(
                when (SentinelWatch.link) {
                    SentinelWatch.Link.CONNECTED -> stringResource(Res.string.sen_w_connected)
                    SentinelWatch.Link.FAILED -> stringResource(Res.string.sen_w_failed)
                    else -> stringResource(Res.string.sen_w_connecting)
                },
                style = MaterialTheme.typography.titleMedium,
                color = if (SentinelWatch.link == SentinelWatch.Link.FAILED) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface,
            )
            val now = rememberNow()
            if (SentinelWatch.link == SentinelWatch.Link.CONNECTED && now - SentinelWatch.guardHeard > Coverage.WEAK_MS) {
                CoverageLine(Coverage.WEAK, null)
            }
            if (SentinelWatch.meshReady) Text(
                stringResource(if (MeshPrefs.enabled) Res.string.sen_mesh_on else Res.string.sen_mesh_off_watch),
                style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (SentinelWatch.meshSentAt > 0) Text(
                stringResource(Res.string.sen_mesh_sent, formatTime(SentinelWatch.meshSentAt, AppSettings.effectiveLanguage)),
                style = MaterialTheme.typography.bodyMedium,
            )
        }
        OutlinedTextField(
            SentinelWatch.name, { SentinelWatch.updateName(it) }, singleLine = true, modifier = Modifier.fillMaxWidth(),
            label = { Text(stringResource(Res.string.sen_w_name)) }, placeholder = { Text(stringResource(Res.string.sen_w_name_hint)) },
        )

        HorizontalDivider()
        // Triggers, with live meters to test them
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(Res.string.sen_w_noise), style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
            Switch(SentinelWatch.noiseOn, { SentinelWatch.updateNoise(it); if (it && !SentinelPlatform.micPermission()) askMic() })
        }
        if (SentinelWatch.noiseOn) {
            if (!SentinelPlatform.micPermission()) {
                Text(stringResource(Res.string.sen_w_mic_needed), style = MaterialTheme.typography.bodyMedium)
                OutlinedButton(onClick = askMic) { Text(stringResource(Res.string.sen_w_mic_allow)) }
                if (micDenied) Text(stringResource(Res.string.sen_w_mic_denied), color = MaterialTheme.colorScheme.error)
            } else {
                val l = SentinelWatch.level
                val b = SentinelWatch.background
                if (l != null && b != null) Text(stringResource(Res.string.sen_w_noise_level, l.toInt(), b.toInt()), style = MaterialTheme.typography.bodyLarge)
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(Res.string.sen_w_cry), style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
            Switch(SentinelWatch.cryOn, { SentinelWatch.updateCry(it); if (it && !SentinelPlatform.micPermission()) askMic() })
        }
        if (SentinelWatch.cryOn) {
            Text(stringResource(Res.string.sen_w_cry_note), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (SentinelPlatform.micPermission()) Text(stringResource(Res.string.sen_w_cry_now,
                stringResource(if (SentinelWatch.crying) Res.string.sen_w_cry_yes else Res.string.sen_w_cry_no)), style = MaterialTheme.typography.bodyLarge)
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(Res.string.sen_w_listen), style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
            Switch(SentinelWatch.listenAllowed, { SentinelWatch.updateListen(it); if (it && !SentinelPlatform.micPermission()) askMic() })
        }
        if (SentinelWatch.listenAllowed) Text(stringResource(Res.string.sen_w_listen_note), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        // Crying or listening without the noise switch: the microphone is still needed
        if (!SentinelWatch.noiseOn && (SentinelWatch.cryOn || SentinelWatch.listenAllowed) && !SentinelPlatform.micPermission()) {
            Text(stringResource(Res.string.sen_w_mic_needed), style = MaterialTheme.typography.bodyMedium)
            OutlinedButton(onClick = askMic) { Text(stringResource(Res.string.sen_w_mic_allow)) }
            if (micDenied) Text(stringResource(Res.string.sen_w_mic_denied), color = MaterialTheme.colorScheme.error)
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(Res.string.sen_w_knock), style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
            Switch(SentinelWatch.knockOn, { SentinelWatch.updateKnock(it) })
        }
        if (SentinelWatch.knockOn) Text(stringResource(Res.string.sen_w_knock_level, ((SentinelWatch.jolt * 100).toInt() / 100.0).toString()), style = MaterialTheme.typography.bodyLarge)
        if (SentinelPlatform.hasMagnetometer()) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(Res.string.sen_w_door), style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                Switch(SentinelWatch.doorOn, { SentinelWatch.updateDoor(it) })
            }
            if (SentinelWatch.doorOn) {
                Text(stringResource(Res.string.sen_w_door_note), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(SentinelWatch.doorChange?.let { stringResource(Res.string.sen_w_door_level, it.toInt().toString()) } ?: stringResource(Res.string.sen_w_learning),
                    style = MaterialTheme.typography.bodyLarge)
            }
        }
        if (SentinelPlatform.hasLightSensor()) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(Res.string.sen_w_light), style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                Switch(SentinelWatch.lightOn, { SentinelWatch.updateLight(it) })
            }
            if (SentinelWatch.lightOn) {
                Text(stringResource(Res.string.sen_w_light_note), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                val l = SentinelWatch.lux
                if (l != null) Text(stringResource(Res.string.sen_w_light_level, l.toInt().toString(), (SentinelWatch.luxBackground ?: l).toInt().toString()), style = MaterialTheme.typography.bodyLarge)
            }
        }
        if (SentinelPlatform.hasCamera()) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(Res.string.sen_w_motion), style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                Switch(SentinelWatch.cameraOn, { SentinelWatch.updateCamera(it); if (it && !camNow) askCam() })
            }
            if (SentinelWatch.cameraOn) {
                if (!camNow) {
                    Text(stringResource(Res.string.sen_w_cam_needed), style = MaterialTheme.typography.bodyMedium)
                    OutlinedButton(onClick = askCam) { Text(stringResource(Res.string.sen_w_cam_allow)) }
                    if (camDenied) Text(stringResource(Res.string.sen_w_cam_denied), color = MaterialTheme.colorScheme.error)
                } else {
                    val m = SentinelWatch.motion
                    Text(
                        stringResource(Res.string.sen_w_motion_level, if (m == null) "…" else "${(m * 100).toInt()} %", "${(SentinelWatch.sensitivity.motion * 100).let { if (it < 10) ((it * 10).toInt() / 10.0).toString() else it.toInt().toString() }} %"),
                        style = MaterialTheme.typography.bodyLarge,
                    )
                    Text(stringResource(Res.string.sen_w_cam_note), style = MaterialTheme.typography.bodyMedium)
                    SentinelWatch.picture?.let { ZoneEditor(it) }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(stringResource(Res.string.sen_w_photo), style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                        Switch(SentinelWatch.photoOn, { SentinelWatch.updatePhoto(it) })
                    }
                    Text(stringResource(Res.string.sen_w_photo_note), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(stringResource(Res.string.sen_w_video), style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                        Switch(SentinelWatch.videoAllowed, { SentinelWatch.updateVideo(it) })
                    }
                    if (SentinelWatch.videoAllowed) Text(stringResource(Res.string.sen_w_video_note), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
        SectionTitle(stringResource(Res.string.sen_w_sens))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Sensitivity.entries.forEach { s ->
                FilterChip(SentinelWatch.sensitivity == s, { SentinelWatch.updateSensitivity(s) }, label = {
                    Text(stringResource(when (s) { Sensitivity.LOW -> Res.string.sen_sens_low; Sensitivity.MEDIUM -> Res.string.sen_sens_medium; Sensitivity.HIGH -> Res.string.sen_sens_high }))
                })
            }
        }
        val sens = SentinelWatch.sensitivity
        Text(stringResource(Res.string.sen_w_sens_detail, sens.noiseDb.toInt(), (sens.noiseDb + NoiseDetector.IMPULSE_EXTRA_DB).toInt()), style = MaterialTheme.typography.bodyMedium)
        SectionTitle(stringResource(Res.string.sen_w_delay))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            SentinelWatch.DELAYS.forEach { d ->
                FilterChip(SentinelWatch.exitDelay == d, { SentinelWatch.updateDelay(d) }, label = { Text(stringResource(Res.string.sen_w_delay_n, d)) })
            }
        }
        ScheduleSection()
        NoteCard(stringResource(Res.string.sen_w_tip))
        HorizontalDivider()
        History(SentinelWatch.log, showWho = false)
        NoteCard(stringResource(Res.string.sen_keep_open))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = onStop) { Text(stringResource(Res.string.sen_stop)) }
            if (pairing != null) TextButton(onClick = { SentinelWatch.pairWith(null) }) { Text(stringResource(Res.string.sen_w_forget)) }
        }
    }
}
