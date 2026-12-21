package org.offark.app.tools.ui

import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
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
}
