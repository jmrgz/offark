package org.offark.app.tools.ui

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.AssistChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.stringResource
import org.offark.app.generated.resources.*
import org.offark.app.tools.WifiSignOut
import org.offark.app.tools.WifiSignResult
import org.offark.app.tools.algo.WifiSign
import org.offark.app.tools.rememberWifiSignPermission

/** F71: the notice as the name of a Wi-Fi network, inside the SOS and signals tool. */
@Composable
fun WifiSignCard() {
    var text by remember { mutableStateOf("") }
    var shown by remember { mutableStateOf<String?>(null) } // the Wi-Fi name in the air
    var result by remember { mutableStateOf<WifiSignResult?>(null) }
    var working by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    DisposableEffect(Unit) { onDispose { if (shown != null) WifiSignOut.stop() } }

    val name = remember(text) { WifiSign.networkName(text) }
    fun start() {
        working = true
        scope.launch {
            val r = WifiSignOut.start(name)
            result = r
            shown = if (r == WifiSignResult.OK) name else null
            working = false
        }
    }
    // Android drops a group nobody joins after ~10 s: check often and put it back, so the sign stays up.
    LaunchedEffect(shown) {
        val on = shown ?: return@LaunchedEffect
        var fails = 0
        while (true) {
            delay(WATCH_MS)
            if (WifiSignOut.isUp(on)) { fails = 0; continue }
            val r = WifiSignOut.start(on)
            if (r == WifiSignResult.OK) fails = 0
            else if (r != WifiSignResult.BUSY && ++fails >= 3) { result = r; shown = null } // e.g. Wi-Fi switched off
        }
    }
    val ask = rememberWifiSignPermission { granted -> if (granted) start() else result = WifiSignResult.NO_PERMISSION }

    Text(stringResource(Res.string.ws_title), style = MaterialTheme.typography.titleMedium)
    Text(stringResource(Res.string.ws_explain), style = MaterialTheme.typography.bodyMedium)
    if (!WifiSignOut.supported) {
        NoteCard(stringResource(Res.string.ws_unsupported), warning = true)
        return
    }
    if (shown == null) {
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            for (t in listOf(Res.string.ws_t1, Res.string.ws_t2, Res.string.ws_t3, Res.string.ws_t4)) {
                val s = stringResource(t)
                AssistChip(onClick = { text = s }, label = { Text(s) })
            }
        }
        OutlinedTextField(
            value = text, singleLine = true,
            onValueChange = { v -> if (WifiSign.left(v) >= 0 || v.length < text.length) text = v },
            label = { Text(stringResource(Res.string.ws_text)) },
            supportingText = { Text(stringResource(Res.string.ws_left, WifiSign.left(text).coerceAtLeast(0))) },
            modifier = Modifier.fillMaxWidth(),
        )
        if (name.isNotEmpty()) {
            Text(stringResource(Res.string.ws_preview), style = MaterialTheme.typography.bodySmall)
            Text(name, fontFamily = FontFamily.Monospace, fontSize = 18.sp, fontWeight = FontWeight.Bold)
        }
        OutlinedButton(onClick = { ask() }, enabled = name.isNotEmpty() && !working, modifier = Modifier.fillMaxWidth()) {
            Text(stringResource(Res.string.ws_start))
        }
    } else {
        Text(shown!!, fontFamily = FontFamily.Monospace, fontSize = 18.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
        NoteCard(stringResource(Res.string.ws_on))
        OutlinedButton(onClick = { WifiSignOut.stop(); shown = null; result = null }, modifier = Modifier.fillMaxWidth()) {
            Text(stringResource(Res.string.ws_stop))
        }
    }
    when (result) {
        WifiSignResult.WIFI_OFF -> NoteCard(stringResource(Res.string.ws_wifi_off), warning = true)
        WifiSignResult.BUSY -> NoteCard(stringResource(Res.string.ws_busy), warning = true)
        WifiSignResult.NO_PERMISSION -> NoteCard(stringResource(Res.string.ws_perm), warning = true)
        WifiSignResult.FAILED -> NoteCard(stringResource(Res.string.ws_failed), warning = true)
        else -> {}
    }
    NoteCard(stringResource(Res.string.ws_note))
}

private const val WATCH_MS = 1_500L
