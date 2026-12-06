package org.offark.app.messages.ui

import androidx.compose.ui.text.font.FontWeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Switch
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
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.DrawableResource
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource
import org.offark.app.generated.resources.*
import org.offark.app.mesh.MeshDiag
import org.offark.app.mesh.MeshMode
import org.offark.app.mesh.MeshPlatform
import org.offark.app.mesh.MeshPrefs
import org.offark.app.mesh.MeshState
import org.offark.app.mesh.MeshTestControl
import org.offark.app.mesh.MeshTestKit
import org.offark.app.mesh.PhoneBrand
import org.offark.app.mesh.RadioState
import org.offark.app.mesh.estimateDistanceM
import org.offark.app.mesh.rememberMeshPermissionRequest
import org.offark.app.mesh.rememberReportSaver
import org.offark.app.messages.Messages
import org.offark.app.messages.SentItem
import org.offark.app.messages.meshProgress
import org.offark.app.platform.appVersion
import org.offark.app.platform.nowMillis
import org.offark.app.tools.ui.BigButton
import org.offark.app.tools.ui.NoteCard
import org.offark.app.tools.ui.OnlyAndroidCard
import org.offark.app.tools.ui.ToolColumn
import org.offark.app.tools.ui.ago
import org.offark.app.tools.ui.rememberNow
import org.offark.app.ui.LocalBrand
import org.offark.app.ui.NavRow

/*
 * Mesh screens inside Messages (docs/DISENO_MESH.md §8 M1, docs/PRUEBA_MESH.md):
 *   ?v=mesh-intro    "Activar la red mesh": plain explanation + permissions (DM2: first use of Messages)
 *   ?v=mesh-battery  battery guide for this phone's brand
 *   ?v=mesh          status and settings
 *   ?v=mesh-test     "Probar la mesh" (test mode): permissions -> battery -> automatic test
 *   ?v=mesh-diag     "Diagnóstico mesh": phones seen, encounters, kills, battery, report
 * plus the status card on top of Messages, the progress line of Sent, and the Home card.
 */

/** One-shot note on Messages after "Enviar por la mesh". */
internal object MeshNotes {
    var justSent by mutableStateOf(false)
}

// ---------------------------------------------------------------------------
// Status
// ---------------------------------------------------------------------------

@Composable
private fun meshStateLine(): String = when {
    !MeshPrefs.enabled -> stringResource(Res.string.mesh_state_off)
    // Permissions revoked while the service was stopped (e.g. after a downgrade or from system settings).
    !MeshPlatform.permissionsGranted() -> stringResource(Res.string.mesh_state_no_perm)
    else -> when (MeshState.radio) {
        RadioState.READY -> if (MeshState.nearby > 0) pluralStringResource(Res.plurals.mesh_nearby, MeshState.nearby, MeshState.nearby)
            else stringResource(Res.string.mesh_state_searching)
        RadioState.BLUETOOTH_OFF -> stringResource(Res.string.mesh_state_bt_off)
        RadioState.NO_PERMISSION -> stringResource(Res.string.mesh_state_no_perm)
        RadioState.UNSUPPORTED -> stringResource(Res.string.mesh_state_unsupported)
        RadioState.ERROR -> stringResource(Res.string.mesh_state_error)
        RadioState.OFF, RadioState.STARTING -> stringResource(Res.string.mesh_state_starting)
    }
}

@Composable
private fun modeLabel(): String =
    stringResource(if (MeshPrefs.mode == MeshMode.AHORRO) Res.string.mesh_mode_saver else Res.string.mesh_mode_normal).substringBefore(" (")

/** Fixes for the states the user can act on (Bluetooth off, permission missing). */
@Composable
private fun StateFixes() {
    val request = rememberMeshPermissionRequest { ok -> if (ok) MeshPlatform.start() }
    if (!MeshPrefs.enabled) return
    if (!MeshPlatform.permissionsGranted()) {
        OutlinedButton(onClick = request, modifier = Modifier.heightIn(min = 48.dp)) { Text(stringResource(Res.string.mesh_test_give)) }
        return
    }
    when (MeshState.radio) {
        RadioState.BLUETOOTH_OFF -> OutlinedButton(onClick = { MeshPlatform.openBluetoothSettings() }, modifier = Modifier.heightIn(min = 48.dp)) {
            Icon(painterResource(Res.drawable.ic_bluetooth), null, Modifier.size(20.dp)); Spacer(Modifier.width(8.dp))
            Text(stringResource(Res.string.mesh_open_bt_settings))
        }
        RadioState.NO_PERMISSION -> OutlinedButton(onClick = request, modifier = Modifier.heightIn(min = 48.dp)) {
            Text(stringResource(Res.string.mesh_test_give))
        }
        else -> {}
    }
    if (MeshState.radio == RadioState.READY && !MeshState.canAdvertise) NoteCard(stringResource(Res.string.mesh_central_only))
}

/** Card on top of Messages: mesh on/off, phones nearby, last contact, and the way in. */
@Composable
internal fun MeshStatusCard() {
    if (!MeshPlatform.supported) return
    val now = rememberNow(10_000)
    val on = MeshPrefs.enabled
    Card(
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
        modifier = Modifier.fillMaxWidth().border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(16.dp)),
    ) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(painterResource(Res.drawable.ic_bluetooth), null, Modifier.size(28.dp),
                    tint = if (on) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(stringResource(Res.string.mesh_title) + if (on) " · " + modeLabel() else "", style = MaterialTheme.typography.titleMedium)
                    Text(meshStateLine(), style = MaterialTheme.typography.bodyMedium,
                        color = if (on && MeshState.nearby > 0) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant)
                    if (on) Text(
                        (MeshState.lastContact ?: MeshDiag.lastContact)?.let { stringResource(Res.string.mesh_last_contact, ago(now - it)) }
                            ?: stringResource(Res.string.mesh_no_contact),
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            if (!on) {
                Text(stringResource(Res.string.mesh_home_off), style = MaterialTheme.typography.bodyMedium)
                Button(onClick = { MessagesNav.view("mesh-intro") }, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                    Text(stringResource(Res.string.mesh_activate))
                }
            } else {
                StateFixes()
                @OptIn(ExperimentalLayoutApi::class)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = { MessagesNav.view("mesh") }, modifier = Modifier.heightIn(min = 48.dp)) {
                        Icon(painterResource(Res.drawable.ic_settings), null, Modifier.size(18.dp)); Spacer(Modifier.width(6.dp))
                        Text(stringResource(Res.string.mesh_settings))
                    }
                    if (MeshPrefs.testMode) {
                        OutlinedButton(onClick = { MessagesNav.view("mesh-test") }, modifier = Modifier.heightIn(min = 48.dp)) {
                            Icon(painterResource(Res.drawable.ic_flask_conical), null, Modifier.size(18.dp)); Spacer(Modifier.width(6.dp))
                            Text(stringResource(Res.string.mesh_test_button))
                        }
                    }
                }
            }
            if (!on && MeshPrefs.testMode) TextButton(onClick = { MessagesNav.view("mesh-test") }, modifier = Modifier.heightIn(min = 48.dp)) {
                Text(stringResource(Res.string.mesh_test_button))
            }
        }
    }
}

// ---------------------------------------------------------------------------
// Activation
// ---------------------------------------------------------------------------

@Composable
private fun ExplainRow(icon: DrawableResource, text: String) {
    Row(verticalAlignment = Alignment.Top) {
        Icon(painterResource(icon), null, Modifier.padding(top = 2.dp).size(24.dp), tint = MaterialTheme.colorScheme.primary)
        Spacer(Modifier.width(12.dp))
        Text(text, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
    }
}

@Composable
internal fun MeshIntroView() {
    if (!MeshPlatform.supported) { ToolColumn { OnlyAndroidCard(stringResource(Res.string.mesh_only_android)) }; return }
    var denied by remember { mutableStateOf(false) }
    val request = rememberMeshPermissionRequest { ok ->
        if (ok) {
            MeshPrefs.updateEnabled(true)
            MessagesNav.back()
            if (!MeshPrefs.batteryGuideDone && !MeshPlatform.ignoringBatteryOptimizations()) MessagesNav.view("mesh-battery")
        } else denied = true
    }
    LaunchedEffect(Unit) { MeshPrefs.markAsked() }
    ToolColumn {
        Text(stringResource(Res.string.mesh_intro_title), style = MaterialTheme.typography.headlineSmall)
        ExplainRow(Res.drawable.ic_bluetooth, stringResource(Res.string.mesh_intro_what))
        ExplainRow(Res.drawable.ic_lock, stringResource(Res.string.mesh_intro_private))
        ExplainRow(Res.drawable.ic_bell, stringResource(Res.string.mesh_intro_notif))
        ExplainRow(Res.drawable.ic_battery, stringResource(Res.string.mesh_intro_battery))
        ExplainRow(Res.drawable.ic_shield_check, stringResource(Res.string.mesh_intro_perms))
        if (denied) {
            NoteCard(stringResource(Res.string.mesh_perm_denied), warning = true)
            OutlinedButton(onClick = { MeshPlatform.openAppSettings() }, modifier = Modifier.heightIn(min = 48.dp)) {
                Text(stringResource(Res.string.mesh_open_app_settings))
            }
        }
        BigButton(stringResource(Res.string.mesh_activate), onClick = request, icon = Res.drawable.ic_bluetooth, modifier = Modifier.fillMaxWidth())
        TextButton(onClick = { MessagesNav.back() }, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
            Text(stringResource(Res.string.mesh_intro_later))
        }
        Text(stringResource(Res.string.mesh_intro_qr), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

// ---------------------------------------------------------------------------
// Battery guide (docs/PRUEBA_MESH.md §1.5)
// ---------------------------------------------------------------------------

@Composable
private fun BatteryGuide() {
    val now = rememberNow(2_000) // re-check after coming back from the system screen
    val ignoring = remember(now) { MeshPlatform.ignoringBatteryOptimizations() }
    val brand = MeshPlatform.brand
    Text(stringResource(Res.string.mesh_battery_intro), style = MaterialTheme.typography.bodyLarge)
    Text(stringResource(Res.string.mesh_battery_detected, MeshPlatform.deviceLabel()), style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant)
    NoteCard(
        stringResource(when (brand) {
            PhoneBrand.SAMSUNG -> Res.string.mesh_battery_samsung
            PhoneBrand.XIAOMI -> Res.string.mesh_battery_xiaomi
            PhoneBrand.HUAWEI -> Res.string.mesh_battery_huawei
            PhoneBrand.OPPO -> Res.string.mesh_battery_oppo
            else -> Res.string.mesh_battery_other
        }),
        icon = Res.drawable.ic_battery,
    )
    if (ignoring) Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(painterResource(Res.drawable.ic_check_circle), null, Modifier.size(22.dp), tint = LocalBrand.current.success)
        Spacer(Modifier.width(8.dp))
        Text(stringResource(Res.string.mesh_battery_ok), style = MaterialTheme.typography.bodyMedium)
    } else Button(onClick = { MeshPlatform.requestIgnoreBatteryOptimizations() }, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
        Text(stringResource(Res.string.mesh_battery_request))
    }
    @OptIn(ExperimentalLayoutApi::class)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (brand in setOf(PhoneBrand.XIAOMI, PhoneBrand.HUAWEI, PhoneBrand.OPPO, PhoneBrand.SAMSUNG)) {
            OutlinedButton(onClick = { if (!MeshPlatform.openBrandBatterySettings()) MeshPlatform.openAppSettings() }, modifier = Modifier.heightIn(min = 48.dp)) {
                Text(stringResource(Res.string.mesh_battery_brand))
            }
        }
        OutlinedButton(onClick = { MeshPlatform.openAppSettings() }, modifier = Modifier.heightIn(min = 48.dp)) {
            Text(stringResource(Res.string.mesh_battery_app))
        }
    }
    Text(stringResource(Res.string.mesh_battery_more), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable
internal fun MeshBatteryView() {
    ToolColumn {
        Text(stringResource(Res.string.mesh_battery_title), style = MaterialTheme.typography.headlineSmall)
        BatteryGuide()
        BigButton(stringResource(Res.string.mesh_done), onClick = { MeshPrefs.markBatteryGuideDone(); MessagesNav.back() },
            icon = Res.drawable.ic_check_circle, modifier = Modifier.fillMaxWidth())
    }
}

// ---------------------------------------------------------------------------
// Status + settings
// ---------------------------------------------------------------------------

@Composable
internal fun MeshView() {
    val now = rememberNow(10_000)
    ToolColumn {
        Text(stringResource(Res.string.mesh_title), style = MaterialTheme.typography.headlineSmall)
        if (MeshPrefs.enabled) {
            Text(meshStateLine(), style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
            Text(
                (MeshState.lastContact ?: MeshDiag.lastContact)?.let { stringResource(Res.string.mesh_last_contact, ago(now - it)) }
                    ?: stringResource(Res.string.mesh_no_contact),
                style = MaterialTheme.typography.bodyMedium,
            )
            Text(stringResource(Res.string.mesh_passed, MeshState.itemsIn, MeshState.itemsOut), style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
            StateFixes()
        }
        MeshSettingsSection()
    }
}

/** Mesh switches; also used by the app Settings. */
@Composable
fun MeshSettingsSection() {
    if (!MeshPlatform.supported) { Text(stringResource(Res.string.mesh_only_android), style = MaterialTheme.typography.bodyMedium); return }
    MeshSwitch(stringResource(Res.string.mesh_switch), stringResource(Res.string.mesh_switch_text), MeshPrefs.enabled) { on ->
        if (on && !MeshPlatform.permissionsGranted()) MessagesNav.view("mesh-intro") else MeshPrefs.updateEnabled(on)
    }
    Text(stringResource(Res.string.mesh_mode), style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(top = 4.dp))
    Column(Modifier.selectableGroup()) {
        ModeRow(stringResource(Res.string.mesh_mode_normal), stringResource(Res.string.mesh_mode_normal_text), MeshPrefs.mode == MeshMode.NORMAL) {
            MeshPrefs.updateMode(MeshMode.NORMAL)
        }
        ModeRow(stringResource(Res.string.mesh_mode_saver), stringResource(Res.string.mesh_mode_saver_text), MeshPrefs.mode == MeshMode.AHORRO) {
            MeshPrefs.updateMode(MeshMode.AHORRO)
        }
    }
    MeshSwitch(stringResource(Res.string.mesh_receipts), stringResource(Res.string.mesh_receipts_text), Messages.meshReceipts) {
        Messages.updateMeshReceipts(it); MeshPlatform.poke()
    }
    MeshSwitch(stringResource(Res.string.mesh_counter), stringResource(Res.string.mesh_counter_text), Messages.meshCounter) {
        Messages.updateMeshCounter(it); MeshPlatform.poke()
    }
    MeshSwitch(stringResource(Res.string.mesh_share_key), stringResource(Res.string.mesh_share_key_text), Messages.shareMyKey) {
        Messages.updateShareMyKey(it)
    }
    NavRow(Res.drawable.ic_battery, stringResource(Res.string.mesh_battery_link)) { MessagesNav.view("mesh-battery") }
    MeshSwitch(stringResource(Res.string.mesh_test_mode), stringResource(Res.string.mesh_test_mode_text), MeshPrefs.testMode) { MeshPrefs.updateTestMode(it) }
    if (MeshPrefs.testMode) {
        NavRow(Res.drawable.ic_flask_conical, stringResource(Res.string.mesh_test_button)) { MessagesNav.view("mesh-test") }
        NavRow(Res.drawable.ic_activity, stringResource(Res.string.mesh_diag_title)) { MessagesNav.view("mesh-diag") }
    }
}

@Composable
private fun MeshSwitch(label: String, text: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 56.dp).clip(RoundedCornerShape(8.dp))
            .toggleable(value = checked, onValueChange = onChange, role = Role.Switch).padding(horizontal = 4.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(label, style = MaterialTheme.typography.bodyLarge)
            Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Spacer(Modifier.width(12.dp))
        Switch(checked = checked, onCheckedChange = null)
    }
}

@Composable
private fun ModeRow(label: String, text: String, selected: Boolean, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 56.dp).clip(RoundedCornerShape(8.dp))
            .selectable(selected = selected, onClick = onClick, role = Role.RadioButton).padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RadioButton(selected = selected, onClick = null, modifier = Modifier.padding(horizontal = 12.dp))
        Column(Modifier.weight(1f)) {
            Text(label, style = MaterialTheme.typography.bodyLarge)
            Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

// ---------------------------------------------------------------------------
// Sent: 🤝 lo lleva N · 🔁 en unos N móviles · ✅ entregado (F6g), as tinted icons (they follow Noche roja)
// ---------------------------------------------------------------------------

@Composable
private fun Chip(icon: DrawableResource, text: String, strong: Boolean = false) {
    Row(
        Modifier.clip(RoundedCornerShape(8.dp))
            .background(if (strong) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerHighest)
            .padding(horizontal = 8.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val fg = if (strong) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface
        Icon(painterResource(icon), null, Modifier.size(16.dp), tint = fg)
        Spacer(Modifier.width(4.dp))
        Text(text, style = MaterialTheme.typography.labelLarge, color = fg)
    }
}

@Composable
internal fun MeshProgressRow(s: SentItem) {
    val p = s.meshProgress(nowMillis())
    @OptIn(ExperimentalLayoutApi::class)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.padding(top = 4.dp)) {
        when {
            p.delivered -> Chip(Res.drawable.ic_check_circle, stringResource(Res.string.mesh_p_delivered), strong = true)
            p.expired -> Chip(Res.drawable.ic_clock, stringResource(Res.string.mesh_p_expired))
            p.handed == 0 && p.copies <= 1 -> Chip(Res.drawable.ic_send, stringResource(Res.string.mesh_p_created))
            else -> {
                if (p.handed > 0) Chip(Res.drawable.ic_handshake, stringResource(Res.string.mesh_p_handed, p.handed))
                if (p.copies >= 2) Chip(Res.drawable.ic_repeat, stringResource(Res.string.mesh_p_copies, p.copies))
            }
        }
    }
}

// ---------------------------------------------------------------------------
// Diagnostics
// ---------------------------------------------------------------------------

private fun oneDecimal(x: Double): String {
    val t = kotlin.math.round(x * 10).toLong()
    return "${t / 10}.${kotlin.math.abs(t % 10)}"
}

/** Distance by signal, or "?" when the radio reports no real RSSI (>= 0 dBm, e.g. the emulator's virtual Bluetooth). */
private fun distText(rssi: Int, tx: Int?): String = if (rssi >= 0) "?" else oneDecimal(estimateDistanceM(rssi, tx))

private fun kb(bytesPerSecond: Int): String =
    if (bytesPerSecond >= 1024) oneDecimal(bytesPerSecond / 1024.0) + " KB" else "$bytesPerSecond B"

/** yyyyMMdd-HHmm (UTC) for file names. */
private fun utcStamp(ms: Long): String {
    val days = ms.floorDiv(86_400_000L)
    val secs = ms.mod(86_400_000L) / 1000
    // Civil date from days since 1970-01-01 (H. Hinnant's algorithm).
    val z = days + 719_468
    val era = z.floorDiv(146_097)
    val doe = z - era * 146_097
    val yoe = (doe - doe / 1460 + doe / 36_524 - doe / 146_096) / 365
    val doy = doe - (365 * yoe + yoe / 4 - yoe / 100)
    val mp = (5 * doy + 2) / 153
    val d = doy - (153 * mp + 2) / 5 + 1
    val m = if (mp < 10) mp + 3 else mp - 9
    val y = yoe + era * 400 + if (m <= 2) 1 else 0
    fun p2(v: Long) = v.toString().padStart(2, '0')
    return "$y${p2(m)}${p2(d)}-${p2(secs / 3600)}${p2(secs % 3600 / 60)}"
}

/** The JSON report (docs/PRUEBA_MESH.md "Guardar informe"). */
private fun buildReport(now: Long): Pair<String, String> {
    val name = "offark-mesh-informe-${MeshTestKit.phoneTag}-${utcStamp(now)}.json"
    val settings = mapOf(
        "enabled" to MeshPrefs.enabled.toString(), "mode" to MeshPrefs.mode.code, "testMode" to MeshPrefs.testMode.toString(),
        "testing" to MeshState.testing.toString(), "receipts" to Messages.meshReceipts.toString(), "counter" to Messages.meshCounter.toString(),
        "quotaMb" to Messages.carryQuotaMb.toString(), "radio" to MeshState.radio.name, "canAdvertise" to MeshState.canAdvertise.toString(),
        "phoneTag" to MeshTestKit.phoneTag, "batteryNow" to (MeshPlatform.batteryPercent()?.toString() ?: "?"),
    )
    return name to MeshDiag.report(now, appVersion, MeshPlatform.deviceInfo(), settings)
}

@Composable
private fun ReportButtons() {
    val scope = rememberCoroutineScope()
    var note by remember { mutableStateOf<String?>(null) }
    val savedMsg = stringResource(Res.string.mesh_diag_saved)
    val failedMsg = stringResource(Res.string.mesh_diag_save_failed)
    val kitMsg = stringResource(Res.string.mesh_diag_saved_kit, "%s")
    val saver = rememberReportSaver { ok -> note = if (ok) savedMsg else failedMsg }
    @OptIn(ExperimentalLayoutApi::class)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Button(onClick = {
            val (name, text) = buildReport(nowMillis())
            MeshDiag.persist()
            scope.launch {
                if (MeshPlatform.saveToKit(name, text)) note = kitMsg.replace("%s", name)
                else saver(name, text) // no writable Mi kit: the system "save as" dialog
            }
        }, modifier = Modifier.heightIn(min = 48.dp)) {
            Icon(painterResource(Res.drawable.ic_save), null, Modifier.size(18.dp)); Spacer(Modifier.width(6.dp))
            Text(stringResource(Res.string.mesh_diag_save))
        }
        OutlinedButton(onClick = { val (name, text) = buildReport(nowMillis()); MeshPlatform.shareFile(name, text) }, modifier = Modifier.heightIn(min = 48.dp)) {
            Icon(painterResource(Res.drawable.ic_share), null, Modifier.size(18.dp)); Spacer(Modifier.width(6.dp))
            Text(stringResource(Res.string.mesh_diag_share))
        }
    }
    note?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.primary) }
}

@Composable
private fun Send50Button() {
    var sent by remember { mutableStateOf(false) }
    OutlinedButton(onClick = { MeshTestControl.send50(nowMillis()); sent = true }, modifier = Modifier.heightIn(min = 48.dp)) {
        Icon(painterResource(Res.drawable.ic_send), null, Modifier.size(18.dp)); Spacer(Modifier.width(6.dp))
        Text(stringResource(Res.string.mesh_diag_send50))
    }
    if (sent) Text(stringResource(Res.string.mesh_diag_sent50), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
}

@Composable
private fun Heading(text: String) =
    Text(text, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(top = 6.dp))

@Composable
private fun Small(text: String, mono: Boolean = false) =
    Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
        fontFamily = if (mono) FontFamily.Monospace else null)

@Composable
private fun BatteryLine() {
    val first = MeshDiag.battery.firstOrNull() ?: return
    val nowPct = MeshPlatform.batteryPercent() ?: MeshDiag.battery.last().pct
    Text(stringResource(Res.string.mesh_diag_battery, "${first.pct} %", "$nowPct %"), style = MaterialTheme.typography.bodyMedium)
}

@Composable
private fun TestReceivedLines() {
    val bySender = MeshDiag.testSummary()
    if (bySender.isEmpty()) return
    Heading(stringResource(Res.string.mesh_diag_tests))
    bySender.forEach { (from, n) -> Text(stringResource(Res.string.mesh_test_from, from, n), style = MaterialTheme.typography.bodyMedium) }
    MeshDiag.testIn.map { it.from to it.batch }.distinct().filter { it.second > 0 }.forEach { (from, batch) ->
        MeshDiag.batchSeconds(from, batch)?.let { (n, secs) ->
            if (n >= MeshTestKit.BATCH) Text(stringResource(Res.string.mesh_test_batch, from, oneDecimal(secs)), style = MaterialTheme.typography.bodyMedium)
        }
    }
}

@Composable
internal fun MeshDiagView() {
    val now = rememberNow(5_000)
    val scope = rememberCoroutineScope()
    LaunchedEffect(Unit) { MeshDiag.load() }
    @Suppress("UNUSED_VARIABLE") val rev = MeshDiag.revision // recompose on changes
    ToolColumn {
        Text(stringResource(Res.string.mesh_diag_title), style = MaterialTheme.typography.headlineSmall)
        Small(stringResource(Res.string.mesh_diag_version, appVersion, MeshPlatform.deviceLabel()))
        Small(stringResource(Res.string.mesh_diag_this_phone, MeshTestKit.phoneTag))
        Text(meshStateLine() + if (MeshPrefs.enabled) " · " + modeLabel() else "", style = MaterialTheme.typography.titleMedium)
        Text(
            MeshDiag.lastContact?.let { stringResource(Res.string.mesh_last_contact, ago(now - it)) } ?: stringResource(Res.string.mesh_no_contact),
            style = MaterialTheme.typography.bodyMedium,
        )
        val ok = MeshDiag.sessions.count { it.ok }
        Text(stringResource(Res.string.mesh_diag_sessions, MeshDiag.sessions.size, ok, MeshDiag.itemsPassed), style = MaterialTheme.typography.bodyMedium)
        MeshDiag.bestThroughput()?.let { Text(stringResource(Res.string.mesh_diag_speed, kb(it)), style = MaterialTheme.typography.bodyMedium) }
        Text(stringResource(Res.string.mesh_diag_kills, MeshDiag.kills.size), style = MaterialTheme.typography.bodyMedium)
        BatteryLine()

        Heading(stringResource(Res.string.mesh_diag_phones))
        val peers = MeshDiag.peers.sortedByDescending { it.lastSeen }.take(20)
        if (peers.isEmpty()) Small(stringResource(Res.string.mesh_diag_empty))
        peers.forEach { p ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(painterResource(Res.drawable.ic_smartphone), null, Modifier.size(18.dp), tint = MaterialTheme.colorScheme.primary)
                Spacer(Modifier.width(8.dp))
                Text(stringResource(Res.string.mesh_diag_peer, p.id, p.rssi, distText(p.rssi, p.txPower), ago(now - p.lastSeen)),
                    style = MaterialTheme.typography.bodyMedium)
            }
        }
        Small(stringResource(Res.string.mesh_diag_phones_note))
        TestReceivedLines()

        HorizontalDivider()
        if (MeshPrefs.testMode) Send50Button()
        ReportButtons()

        Heading(stringResource(Res.string.mesh_diag_events))
        val events = MeshDiag.events.takeLast(40).asReversed()
        if (events.isEmpty()) Small(stringResource(Res.string.mesh_diag_empty))
        events.forEach { e -> Small("${ago(now - e.t)} · ${e.kind} ${e.detail}", mono = true) }
        TextButton(onClick = { scope.launch { MeshDiag.clear(nowMillis()) } }, modifier = Modifier.heightIn(min = 48.dp)) {
            Text(stringResource(Res.string.mesh_diag_clear))
        }
    }
}

// ---------------------------------------------------------------------------
// "Probar la mesh": permissions -> battery -> automatic test
// ---------------------------------------------------------------------------

@Composable
private fun StepTitle(text: String, done: Boolean) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 6.dp)) {
        Text(text, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary, modifier = Modifier.weight(1f))
        if (done) {
            Icon(painterResource(Res.drawable.ic_check_circle), null, Modifier.size(20.dp), tint = LocalBrand.current.success)
            Spacer(Modifier.width(6.dp))
            Text(stringResource(Res.string.mesh_test_ready), style = MaterialTheme.typography.bodyMedium)
        }
    }
}

@Composable
internal fun MeshTestView() {
    if (!MeshPlatform.supported) { ToolColumn { OnlyAndroidCard(stringResource(Res.string.mesh_only_android)) }; return }
    val now = rememberNow(2_000)
    LaunchedEffect(Unit) { MeshDiag.load() }
    @Suppress("UNUSED_VARIABLE") val rev = MeshDiag.revision
    var permsOk by remember { mutableStateOf(MeshPlatform.permissionsGranted()) }
    val request = rememberMeshPermissionRequest { ok -> permsOk = ok; if (ok) MeshPrefs.updateEnabled(true) }
    val ready = permsOk && MeshPrefs.enabled
    val batteryOk = MeshPrefs.batteryGuideDone || remember(now) { MeshPlatform.ignoringBatteryOptimizations() }
    ToolColumn {
        Text(stringResource(Res.string.mesh_test_button), style = MaterialTheme.typography.headlineSmall)
        Text(stringResource(Res.string.mesh_test_intro), style = MaterialTheme.typography.bodyLarge)
        Small(stringResource(Res.string.mesh_diag_this_phone, MeshTestKit.phoneTag) + " · " + appVersion)

        StepTitle(stringResource(Res.string.mesh_test_step1), ready)
        if (!ready) Button(onClick = { if (permsOk) MeshPrefs.updateEnabled(true) else request() }, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
            Text(stringResource(Res.string.mesh_test_give))
        } else StateFixes()

        StepTitle(stringResource(Res.string.mesh_test_step2), batteryOk)
        if (!batteryOk) {
            BatteryGuide()
            OutlinedButton(onClick = { MeshPrefs.markBatteryGuideDone() }, modifier = Modifier.heightIn(min = 48.dp)) { Text(stringResource(Res.string.mesh_done)) }
        }

        StepTitle(stringResource(Res.string.mesh_test_step3), false)
        if (!MeshState.testing) {
            BigButton(stringResource(Res.string.mesh_test_start), onClick = { MeshTestControl.start(nowMillis()) }, enabled = ready,
                icon = Res.drawable.ic_play, modifier = Modifier.fillMaxWidth())
        } else {
            NoteCard(stringResource(Res.string.mesh_test_running), icon = Res.drawable.ic_flask_conical)
        }
        val started = MeshDiag.testStartedAt
        if (started != null) {
            val firstPeer = MeshDiag.firstPeerAt
            Text(
                if (firstPeer == null) stringResource(Res.string.mesh_test_waiting)
                else stringResource(Res.string.mesh_test_found, oneDecimal((firstPeer - started) / 1000.0)),
                style = MaterialTheme.typography.bodyLarge,
            )
            MeshDiag.firstSessionAt?.let { Text(stringResource(Res.string.mesh_test_first, oneDecimal((it - started) / 1000.0)), style = MaterialTheme.typography.bodyLarge) }
            MeshDiag.peers.filter { now - it.lastSeen < 120_000 }.maxByOrNull { it.lastSeen }?.let { p ->
                Text(stringResource(Res.string.mesh_test_distance, distText(p.rssi, p.txPower), p.rssi), style = MaterialTheme.typography.bodyLarge)
            }
            TestReceivedLines()
            MeshDiag.bestThroughput()?.let { Text(stringResource(Res.string.mesh_diag_speed, kb(it)), style = MaterialTheme.typography.bodyMedium) }
            BatteryLine()
            Text(stringResource(Res.string.mesh_diag_kills, MeshDiag.kills.size), style = MaterialTheme.typography.bodyMedium)
        }
        @OptIn(ExperimentalLayoutApi::class)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (MeshState.testing) OutlinedButton(onClick = { MeshTestControl.stop(nowMillis()) }, modifier = Modifier.heightIn(min = 48.dp)) {
                Icon(painterResource(Res.drawable.ic_stop), null, Modifier.size(18.dp)); Spacer(Modifier.width(6.dp))
                Text(stringResource(Res.string.mesh_test_stop))
            }
            OutlinedButton(onClick = { MessagesNav.view("mesh-diag") }, modifier = Modifier.heightIn(min = 48.dp)) {
                Icon(painterResource(Res.drawable.ic_activity), null, Modifier.size(18.dp)); Spacer(Modifier.width(6.dp))
                Text(stringResource(Res.string.mesh_diag_title))
            }
        }
        if (ready) Send50Button()
        HorizontalDivider()
        ReportButtons()
        Text(stringResource(Res.string.mesh_test_end), style = MaterialTheme.typography.bodyMedium)
    }
}

// ---------------------------------------------------------------------------
// Home card (H1 slot): "Mensajes · red mesh"
// ---------------------------------------------------------------------------

/** "Mensajes · red mesh" on Home: new messages, phones nearby, and "Activar" while the mesh is off. */
@Composable
fun MeshHomeCard(onOpen: () -> Unit, onActivate: () -> Unit) {
    if (Messages.available) LaunchedEffect(Unit) { if (!Messages.loaded) Messages.load() }
    val unread = if (Messages.loaded) Messages.unread else 0
    val on = MeshPrefs.enabled && MeshPlatform.supported
    Card(
        onClick = onOpen,
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
        modifier = Modifier.fillMaxWidth().heightIn(min = 64.dp).border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(16.dp)),
    ) {
        Column(Modifier.padding(horizontal = 16.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(painterResource(Res.drawable.tool_messages), null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(28.dp))
                Spacer(Modifier.width(14.dp))
                Column(Modifier.weight(1f)) {
                    Text(stringResource(Res.string.mesh_home_title), style = MaterialTheme.typography.titleMedium)
                    if (unread > 0) Text(stringResource(Res.string.msg_unread, unread), style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.primary)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(painterResource(Res.drawable.ic_bluetooth), null, Modifier.size(16.dp),
                            tint = if (on) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant)
                        Spacer(Modifier.width(4.dp))
                        Text(
                            when {
                                !MeshPlatform.supported -> stringResource(Res.string.mesh_only_android)
                                !on -> stringResource(Res.string.mesh_state_off)
                                else -> meshStateLine()
                            },
                            style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                Icon(painterResource(Res.drawable.ic_chevron), null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            if (MeshPlatform.supported && !MeshPrefs.enabled) {
                Text(stringResource(Res.string.mesh_home_off), style = MaterialTheme.typography.bodyMedium)
                Button(onClick = onActivate, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                    Icon(painterResource(Res.drawable.ic_bluetooth), null, Modifier.size(18.dp)); Spacer(Modifier.width(6.dp))
                    Text(stringResource(Res.string.mesh_activate))
                }
            }
        }
    }
}

/**
 * Home v4 (21 nov 2026, owner): the messages tile next to the map. Compact, but in the first screen:
 * state of the network, unread messages and, while it is off, a button to turn it on.
 */
@Composable
fun MeshHomeTile(modifier: Modifier, onOpen: () -> Unit, onActivate: () -> Unit) {
    if (Messages.available) LaunchedEffect(Unit) { if (!Messages.loaded) Messages.load() }
    val unread = if (Messages.loaded) Messages.unread else 0
    val on = MeshPrefs.enabled && MeshPlatform.supported
    val cs = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(20.dp)
    Card(
        onClick = onOpen, shape = shape,
        colors = CardDefaults.cardColors(containerColor = if (unread > 0) cs.primaryContainer else cs.surfaceContainer),
        modifier = modifier.fillMaxWidth().border(1.dp, cs.outlineVariant, shape),
    ) {
        Column(Modifier.fillMaxSize().padding(14.dp), verticalArrangement = Arrangement.SpaceBetween) {
            Column {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(painterResource(Res.drawable.tool_messages), null, tint = cs.primary, modifier = Modifier.size(26.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(stringResource(Res.string.mesh_tile_title), style = MaterialTheme.typography.titleMedium, maxLines = 1)
                }
                Spacer(Modifier.height(4.dp))
                // The public board is what is useful without contacts: count, dangers and the latest notice.
                val board = if (Messages.loaded) remember(Messages.board.toList()) { org.offark.app.messages.Tablon.entries() } else emptyList()
                if (board.isEmpty()) Text(stringResource(Res.string.mesh_tile_sub), style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant, maxLines = 2)
                else {
                    val dangers = board.count { it.notice.category == org.offark.app.mesh.BoardCategory.DANGER }
                    Text(
                        "📢 " + stringResource(Res.string.mesh_tile_board, board.size) + if (dangers > 0) " · ⚠️ " + stringResource(Res.string.mesh_tile_danger, dangers) else "",
                        style = MaterialTheme.typography.labelMedium, color = if (dangers > 0) cs.error else cs.primary, maxLines = 2,
                    )
                    val top = board.firstOrNull { it.notice.category == org.offark.app.mesh.BoardCategory.DANGER } ?: board.first()
                    Text(top.notice.category.emoji + " " + top.notice.text, style = MaterialTheme.typography.bodySmall, maxLines = 2,
                        overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                }
            }
            if (unread > 0) Text(
                stringResource(Res.string.msg_unread, unread), style = MaterialTheme.typography.titleSmall,
                color = cs.primary, fontWeight = FontWeight.Bold,
            )
            if (MeshPlatform.supported && !MeshPrefs.enabled) {
                Button(onClick = onActivate, modifier = Modifier.fillMaxWidth().heightIn(min = 44.dp), contentPadding = PaddingValues(horizontal = 8.dp)) {
                    Icon(painterResource(Res.drawable.ic_bluetooth), null, Modifier.size(18.dp)); Spacer(Modifier.width(4.dp))
                    Text(stringResource(Res.string.mesh_tile_activate), maxLines = 1)
                }
            } else Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(painterResource(Res.drawable.ic_bluetooth), null, Modifier.size(16.dp), tint = if (on) cs.primary else cs.onSurfaceVariant)
                Spacer(Modifier.width(4.dp))
                Text(
                    if (!MeshPlatform.supported) stringResource(Res.string.mesh_only_android) else meshStateLine(),
                    style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant, maxLines = 2,
                )
            }
        }
    }
}

/** One line at the top of Messages: network state and a way to its settings (was a big card). */
@Composable
internal fun MeshStatusLine() {
    if (!MeshPlatform.supported) return
    val on = MeshPrefs.enabled
    val cs = MaterialTheme.colorScheme
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(cs.surfaceContainer)
            .clickable { MessagesNav.view(if (on) "mesh" else "mesh-intro") }.padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(painterResource(Res.drawable.ic_bluetooth), null, Modifier.size(20.dp), tint = if (on) cs.primary else cs.onSurfaceVariant)
        Spacer(Modifier.width(8.dp))
        Text(
            stringResource(Res.string.mesh_tile_sub) + " · " + meshStateLine(),
            style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f), maxLines = 2,
        )
        if (!on) TextButton(onClick = { MessagesNav.view("mesh-intro") }) { Text(stringResource(Res.string.mesh_tile_activate)) }
        else Icon(painterResource(Res.drawable.ic_settings), null, Modifier.size(20.dp), tint = cs.onSurfaceVariant)
    }
}
