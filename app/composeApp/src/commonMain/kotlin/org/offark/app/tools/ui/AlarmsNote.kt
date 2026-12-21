package org.offark.app.tools.ui

import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.material3.TextButton
import androidx.compose.ui.unit.dp
import org.offark.app.platform.KeyValueStore
import org.offark.app.mesh.MeshPlatform
import org.offark.app.mesh.PhoneBrand
import org.offark.app.generated.resources.*
import org.jetbrains.compose.resources.stringResource
import org.offark.app.kit.KitEngine
import org.offark.app.platform.ExactAlarms

/**
 * For tools that warn with the app closed ("if I don't come back", guard shifts, timers, doses): says what is missing
 * for the notice to appear, and on time. Nothing is shown when all is allowed.
 */
@Composable
fun AlarmsNote() {
    val now = rememberNow(2_000) // the user may come back from the settings page
    val noNotif = remember(now) { KitEngine.notificationPermissionNeeded() != null }
    val noExact = remember(now) { ExactAlarms.canAsk() }
    val askNotif = org.offark.app.kit.rememberNotificationPermissionRequest { }
    if (noNotif) NoteCard(stringResource(Res.string.al_notif), warning = true) {
        OutlinedButton(onClick = { askNotif() }) { Text(stringResource(Res.string.al_notif_btn)) }
    }
    if (noExact) NoteCard(stringResource(Res.string.al_exact)) {
        OutlinedButton(onClick = { ExactAlarms.ask() }) { Text(stringResource(Res.string.al_exact_btn)) }
    }
    // Xiaomi, Huawei and Oppo keep an app from starting by itself (after a reboot or an update) unless the user allows
    // it; alarms still arrive (checked on a Xiaomi), but the detector and the mesh stay off. The state cannot be read,
    // so the card stays until the user says it is done.
    var autostartDone by remember { mutableStateOf(KeyValueStore.get(KEY_AUTOSTART) == "1") }
    val strict = remember { MeshPlatform.brand in setOf(PhoneBrand.XIAOMI, PhoneBrand.HUAWEI, PhoneBrand.OPPO) }
    if (strict && !autostartDone) NoteCard(stringResource(Res.string.al_autostart)) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = { if (!MeshPlatform.openBrandBatterySettings()) MeshPlatform.openAppSettings() }) {
                Text(stringResource(Res.string.al_autostart_btn))
            }
            TextButton(onClick = { KeyValueStore.put(KEY_AUTOSTART, "1"); autostartDone = true }) { Text(stringResource(Res.string.al_autostart_done)) }
        }
    }
}

private const val KEY_AUTOSTART = "alarms.autostartDone"
