package org.offark.app.lock

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.stringResource
import org.offark.app.generated.resources.*
import org.offark.app.platform.nowMillis
import org.offark.app.ui.Centered

/** Shows [content], or the PIN pad while the lock is on and this screen is personal ([protect]). */
@Composable
fun LockGate(protect: Boolean, content: @Composable () -> Unit) {
    if (protect && AppLock.locked) LockScreen() else content()
}

// ---------------------------------------------------------------------------
// Lock screen: big keypad, growing wait after wrong PINs, optional biometric
// ---------------------------------------------------------------------------
@Composable
fun LockScreen() {
    val scope = rememberCoroutineScope()
    var pin by remember { mutableStateOf("") }
    var message by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    var now by remember { mutableLongStateOf(nowMillis()) }
    var forgot by remember { mutableStateOf(false) }
    val waitLeft = AppLock.waitLeft(now)
    LaunchedEffect(AppLock.waitUntil) { while (AppLock.waitLeft(nowMillis()) > 0) { now = nowMillis(); delay(500) }; now = nowMillis() }

    val wrong = stringResource(Res.string.lock_wrong)
    val bioPrompt = if (AppLock.biometric && BiometricUnlock.available())
        BiometricUnlock.rememberPrompt(stringResource(Res.string.lock_biometric_title), stringResource(Res.string.lock_use_pin)) { AppLock.unlockByBiometric() }
    else null
    LaunchedEffect(Unit) { bioPrompt?.invoke() }

    fun submit() {
        if (busy || !AppLock.validPin(pin)) return
        busy = true
        val typed = pin
        scope.launch {
            val r = AppLock.tryUnlock(typed)
            pin = ""; busy = false; now = nowMillis()
            message = when (r) {
                UnlockResult.WRONG -> wrong
                else -> null
            }
        }
    }

    Centered {
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Icon(painterResource(Res.drawable.ic_lock), null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(top = 8.dp).size(40.dp))
            Text(stringResource(Res.string.lock_enter), style = MaterialTheme.typography.headlineSmall, textAlign = TextAlign.Center)
            Text(
                stringResource(Res.string.lock_enter_sub), style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center,
            )
            PinDots(pin.length)
            val status = when {
                waitLeft > 0 -> stringResource(Res.string.lock_wait, formatWait(waitLeft))
                message != null && AppLock.failures in 1 until AppLock.FREE_ATTEMPTS ->
                    stringResource(Res.string.lock_wrong_left, AppLock.FREE_ATTEMPTS - AppLock.failures)
                else -> message
            }
            Text(
                status ?: " ", color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyLarge,
                textAlign = TextAlign.Center, modifier = Modifier.heightIn(min = 24.dp),
            )
            PinPad(
                enabled = waitLeft == 0L && !busy,
                canSubmit = AppLock.validPin(pin),
                onDigit = { d -> if (pin.length < AppLock.PIN_MAX) { pin += d; message = null } },
                onDelete = { pin = pin.dropLast(1) },
                onOk = { submit() },
            )
            if (bioPrompt != null) OutlinedButton(onClick = bioPrompt, modifier = Modifier.heightIn(min = 48.dp)) {
                Icon(painterResource(Res.drawable.ic_fingerprint), null, modifier = Modifier.size(20.dp))
                Spacer(Modifier.width(8.dp))
                Text(stringResource(Res.string.lock_unlock_biometric))
            }
            TextButton(onClick = { forgot = true }, modifier = Modifier.heightIn(min = 48.dp)) { Text(stringResource(Res.string.lock_forgot)) }
        }
    }
    if (forgot) AlertDialog(
        onDismissRequest = { forgot = false },
        icon = { Icon(painterResource(Res.drawable.ic_trash), null) },
        title = { Text(stringResource(Res.string.lock_forgot)) },
        text = { Text(stringResource(Res.string.lock_forgot_text) + "\n\n" + stringResource(Res.string.wipe_what), style = MaterialTheme.typography.bodyLarge) },
        confirmButton = {
            Button(
                onClick = { forgot = false; scope.launch { AppLock.forgotPin() } },
                colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error, contentColor = MaterialTheme.colorScheme.onError),
            ) { Text(stringResource(Res.string.lock_forgot_confirm)) }
        },
        dismissButton = { TextButton(onClick = { forgot = false }) { Text(stringResource(Res.string.cancel)) } },
    )
}

private fun formatWait(ms: Long): String {
    val s = ((ms + 999) / 1000).toInt()
    return if (s >= 60) "${s / 60}:${(s % 60).toString().padStart(2, '0')} min" else "$s s"
}

@Composable
private fun PinDots(n: Int) {
    val desc = stringResource(Res.string.lock_digits, n)
    Row(horizontalArrangement = Arrangement.spacedBy(14.dp), modifier = Modifier.heightIn(min = 24.dp).semantics { contentDescription = desc }) {
        repeat(maxOf(AppLock.PIN_MIN, n)) { i ->
            val filled = i < n
            Box(
                Modifier.size(16.dp).clip(CircleShape)
                    .background(if (filled) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surface)
                    .border(2.dp, MaterialTheme.colorScheme.primary, CircleShape),
            )
        }
    }
}

@Composable
private fun PinPad(enabled: Boolean, canSubmit: Boolean, onDigit: (Char) -> Unit, onDelete: () -> Unit, onOk: () -> Unit) {
    val rows = listOf("123", "456", "789")
    Column(verticalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.widthIn(max = 320.dp)) {
        rows.forEach { r ->
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) { r.forEach { d -> Key(d.toString(), enabled) { onDigit(d) } } }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            KeyIcon(stringResource(Res.string.lock_delete), enabled, onDelete)
            Key("0", enabled) { onDigit('0') }
            KeyOk(enabled && canSubmit, onOk)
        }
    }
}

@Composable
private fun KeyBox(enabled: Boolean, onClick: () -> Unit, primary: Boolean = false, desc: String? = null, content: @Composable () -> Unit) {
    val bg = if (primary) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceContainerHigh
    Box(
        Modifier.size(width = 88.dp, height = 64.dp).clip(RoundedCornerShape(16.dp))
            .background(if (enabled) bg else bg.copy(alpha = 0.4f))
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .then(if (desc != null) Modifier.semantics { contentDescription = desc } else Modifier),
        contentAlignment = Alignment.Center,
    ) { content() }
}

@Composable
private fun Key(label: String, enabled: Boolean, onClick: () -> Unit) = KeyBox(enabled, onClick) {
    Text(label, fontSize = 28.sp, fontWeight = FontWeight.Medium, color = MaterialTheme.colorScheme.onSurface)
}

@Composable
private fun KeyIcon(desc: String, enabled: Boolean, onClick: () -> Unit) = KeyBox(enabled, onClick, desc = desc) {
    Icon(painterResource(Res.drawable.ic_delete_left), null, tint = MaterialTheme.colorScheme.onSurface, modifier = Modifier.size(28.dp))
}

@Composable
private fun KeyOk(enabled: Boolean, onClick: () -> Unit) = KeyBox(enabled, onClick, primary = true) {
    Text(stringResource(Res.string.lock_ok), fontSize = 20.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onPrimary)
}

// ---------------------------------------------------------------------------
// Settings block: "Proteger mis datos" row + emergency wipe (hold 5 s, then confirm)
// ---------------------------------------------------------------------------
@Composable
fun ProtectDataSettings(onOpen: () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(stringResource(Res.string.lock_section), style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(top = 8.dp))
        Row(
            Modifier.fillMaxWidth().heightIn(min = 56.dp).clip(RoundedCornerShape(10.dp)).clickable(onClick = onOpen).padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(painterResource(Res.drawable.ic_lock), null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(24.dp))
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text(stringResource(Res.string.lock_title), style = MaterialTheme.typography.bodyLarge)
                Text(
                    stringResource(if (AppLock.enabled) Res.string.lock_state_on else Res.string.lock_state_off),
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Icon(painterResource(Res.drawable.ic_chevron), null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(20.dp))
        }
        EmergencyWipe()
    }
}

/** Hold-to-wipe: 5 s press (with a filling bar), then an in-app confirmation. */
@Composable
fun EmergencyWipe() {
    val scope = rememberCoroutineScope()
    var progress by remember { mutableFloatStateOf(0f) }
    var confirm by remember { mutableStateOf(false) }
    var done by remember { mutableStateOf(false) }
    val holdMs = 5_000L
    Text(stringResource(Res.string.wipe_title), style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(top = 4.dp))
    Text(stringResource(Res.string.wipe_text), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    Text(stringResource(Res.string.wipe_what), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    val err = MaterialTheme.colorScheme.error
    val holdDesc = stringResource(Res.string.wipe_hold)
    Box(
        Modifier.fillMaxWidth().heightIn(min = 56.dp).clip(RoundedCornerShape(14.dp))
            .border(2.dp, err, RoundedCornerShape(14.dp))
            .semantics { contentDescription = holdDesc; role = Role.Button }
            .pointerInput(Unit) {
                awaitEachGesture {
                    awaitFirstDown()
                    val start = nowMillis()
                    val job = scope.launch {
                        while (true) {
                            progress = ((nowMillis() - start).toFloat() / holdMs).coerceAtMost(1f)
                            if (progress >= 1f) { confirm = true; break }
                            delay(50)
                        }
                    }
                    waitForUpOrCancellation()
                    job.cancel()
                    progress = 0f
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        Box(Modifier.matchParentSizeFraction(progress).background(err.copy(alpha = 0.25f)).align(Alignment.CenterStart))
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(12.dp)) {
            Icon(painterResource(Res.drawable.ic_trash), null, tint = err, modifier = Modifier.size(22.dp))
            Spacer(Modifier.width(8.dp))
            val secs = ((1f - progress) * holdMs / 1000f).let { kotlin.math.ceil(it).toInt() }
            Text(
                if (progress > 0f) stringResource(Res.string.wipe_holding, secs) else holdDesc,
                color = err, style = MaterialTheme.typography.titleMedium,
            )
        }
    }
    if (done) Text(stringResource(Res.string.wipe_done), color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.bodyMedium)
    if (confirm) AlertDialog(
        onDismissRequest = { confirm = false },
        icon = { Icon(painterResource(Res.drawable.ic_trash), null, tint = err) },
        title = { Text(stringResource(Res.string.wipe_confirm_title)) },
        text = { Text(stringResource(Res.string.wipe_what), style = MaterialTheme.typography.bodyLarge) },
        confirmButton = {
            Button(
                onClick = { confirm = false; scope.launch { PersonalData.wipe(); done = true } },
                colors = ButtonDefaults.buttonColors(containerColor = err, contentColor = MaterialTheme.colorScheme.onError),
                modifier = Modifier.heightIn(min = 48.dp),
            ) { Text(stringResource(Res.string.wipe_confirm)) }
        },
        dismissButton = { TextButton(onClick = { confirm = false }) { Text(stringResource(Res.string.cancel)) } },
    )
}

private fun Modifier.matchParentSizeFraction(f: Float): Modifier =
    this.fillMaxWidth(f.coerceIn(0f, 1f)).height(56.dp)

// ---------------------------------------------------------------------------
// "Proteger mis datos" screen (itself behind the PIN once a PIN is set)
// ---------------------------------------------------------------------------
@Composable
fun ProtectScreen() {
    val scope = rememberCoroutineScope()
    var dialog by remember { mutableStateOf<PinDialog?>(null) }
    var note by remember { mutableStateOf<String?>(null) }
    Centered {
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(painterResource(Res.drawable.ic_shield_check), null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(32.dp))
                Spacer(Modifier.width(10.dp))
                Text(stringResource(Res.string.lock_title), style = MaterialTheme.typography.headlineSmall)
            }
            Text(stringResource(Res.string.lock_intro), style = MaterialTheme.typography.bodyLarge)
            Text(stringResource(Res.string.lock_ice_note), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)

            if (!AppLock.enabled) {
                Button(onClick = { dialog = PinDialog.SET }, modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp)) {
                    Icon(painterResource(Res.drawable.ic_lock), null, modifier = Modifier.size(20.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(stringResource(Res.string.lock_set_pin))
                }
            } else {
                Text(stringResource(Res.string.lock_state_on), style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = { dialog = PinDialog.SET }, modifier = Modifier.heightIn(min = 48.dp)) { Text(stringResource(Res.string.lock_change_pin)) }
                    OutlinedButton(onClick = { AppLock.lockNow() }, modifier = Modifier.heightIn(min = 48.dp)) { Text(stringResource(Res.string.lock_now)) }
                }
                TextButton(onClick = { AppLock.disable(); note = null }, modifier = Modifier.heightIn(min = 48.dp)) {
                    Text(stringResource(Res.string.lock_remove_pin), color = MaterialTheme.colorScheme.error)
                }

                HorizontalDivider()
                Text(stringResource(Res.string.lock_auto_title), style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
                Column(Modifier.selectableGroup()) {
                    AppLock.AUTO_LOCK_OPTIONS.forEach { m ->
                        val label = stringResource(Res.string.lock_auto_n, m)
                        Row(
                            Modifier.fillMaxWidth().heightIn(min = 52.dp).clip(RoundedCornerShape(8.dp))
                                .selectable(selected = AppLock.autoLockMinutes == m, onClick = { AppLock.updateAutoLock(m) }, role = Role.RadioButton),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            RadioButton(selected = AppLock.autoLockMinutes == m, onClick = null, modifier = Modifier.padding(horizontal = 12.dp))
                            Text(label, style = MaterialTheme.typography.bodyLarge)
                        }
                    }
                }

                if (BiometricUnlock.available()) {
                    HorizontalDivider()
                    Row(
                        Modifier.fillMaxWidth().heightIn(min = 56.dp).clip(RoundedCornerShape(8.dp))
                            .toggleable(value = AppLock.biometric, onValueChange = { AppLock.updateBiometric(it) }, role = Role.Switch)
                            .padding(horizontal = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(painterResource(Res.drawable.ic_fingerprint), null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(24.dp))
                        Spacer(Modifier.width(12.dp))
                        Text(stringResource(Res.string.lock_biometric_switch), style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
                        Switch(checked = AppLock.biometric, onCheckedChange = null)
                    }
                    Text(stringResource(Res.string.lock_biometric_note), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }

                HorizontalDivider()
                Text(stringResource(Res.string.lock_panic_title), style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
                Text(stringResource(Res.string.lock_panic_text), style = MaterialTheme.typography.bodyMedium)
                Text(stringResource(Res.string.wipe_what), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                if (AppLock.panicSet) Text(stringResource(Res.string.lock_panic_on), style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Bold)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = { dialog = PinDialog.PANIC }, modifier = Modifier.heightIn(min = 48.dp)) {
                        Text(stringResource(if (AppLock.panicSet) Res.string.lock_panic_change else Res.string.lock_panic_set))
                    }
                    if (AppLock.panicSet) TextButton(onClick = { AppLock.clearPanicPin() }, modifier = Modifier.heightIn(min = 48.dp)) {
                        Text(stringResource(Res.string.lock_panic_remove))
                    }
                }
            }
            note?.let { Text(it, color = MaterialTheme.colorScheme.primary) }
        }
    }
    val same = stringResource(Res.string.lock_panic_same)
    val saved = stringResource(Res.string.lock_saved)
    dialog?.let { kind ->
        NewPinDialog(
            title = stringResource(if (kind == PinDialog.PANIC) Res.string.lock_panic_title else Res.string.lock_set_pin),
            onDismiss = { dialog = null },
            onSave = { pin, setError ->
                scope.launch {
                    if (kind == PinDialog.PANIC) {
                        if (AppLock.setPanicPin(pin)) { dialog = null; note = saved } else setError(same)
                    } else {
                        AppLock.setPin(pin); dialog = null; note = saved
                    }
                }
            },
        )
    }
}

private enum class PinDialog { SET, PANIC }

@Composable
private fun NewPinDialog(title: String, onDismiss: () -> Unit, onSave: (String, (String) -> Unit) -> Unit) {
    var a by remember { mutableStateOf("") }
    var b by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    val invalid = stringResource(Res.string.lock_pin_invalid)
    val mismatch = stringResource(Res.string.lock_pin_mismatch)
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(painterResource(Res.drawable.ic_lock), null) },
        title = { Text(title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = a, onValueChange = { v -> a = v.filter { it.isDigit() }.take(AppLock.PIN_MAX); error = null },
                    label = { Text(stringResource(Res.string.lock_pin_field)) }, singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = b, onValueChange = { v -> b = v.filter { it.isDigit() }.take(AppLock.PIN_MAX); error = null },
                    label = { Text(stringResource(Res.string.lock_pin_repeat)) }, singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                    modifier = Modifier.fillMaxWidth(),
                )
                error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            }
        },
        confirmButton = {
            Button(onClick = {
                error = when {
                    !AppLock.validPin(a) -> invalid
                    a != b -> mismatch
                    else -> null
                }
                if (error == null) onSave(a) { error = it }
            }, modifier = Modifier.heightIn(min = 48.dp)) { Text(stringResource(Res.string.lock_save)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(Res.string.cancel)) } },
    )
}
