package org.offark.app.tools.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource
import org.offark.app.generated.resources.*
import org.offark.app.mesh.MeshPlatform
import org.offark.app.mesh.rememberMeshPermissionRequest
import org.offark.app.tools.BeaconRadio
import org.offark.app.tools.BeaconResult
import org.offark.app.tools.Device
import org.offark.app.tools.Sound
import org.offark.app.tools.algo.Beacon

private const val FORGET_MS = 30_000L

/** F72: send an SOS beacon over Bluetooth, or search for one, inside the SOS and signals tool. */
@Composable
fun BeaconCard() {
    Text(stringResource(Res.string.bc_title), style = MaterialTheme.typography.titleMedium)
    Text(stringResource(Res.string.bc_explain), style = MaterialTheme.typography.bodyMedium)
    if (!BeaconRadio.supported) { NoteCard(stringResource(Res.string.bc_unsupported), warning = true); return }

    var text by remember { mutableStateOf("SOS") }
    var sending by remember { mutableStateOf(false) }
    var searching by remember { mutableStateOf(false) }
    var result by remember { mutableStateOf<BeaconResult?>(null) }
    var pending by remember { mutableStateOf<(() -> Unit)?>(null) }
    val scope = rememberCoroutineScope()
    DisposableEffect(Unit) { onDispose { BeaconRadio.stop(); Sound.stop() } }

    fun send() = scope.launch {
        val r = BeaconRadio.start(Beacon.encode(text))
        result = r
        sending = r == BeaconResult.OK
    }
    fun search() {
        result = if (!MeshPlatform.bluetoothOn()) BeaconResult.BLUETOOTH_OFF else null
        searching = result == null
    }
    val ask = rememberMeshPermissionRequest { ok -> if (ok) pending?.invoke() else result = BeaconResult.NO_PERMISSION; pending = null }
    fun withPermission(action: () -> Unit) {
        if (MeshPlatform.permissionsGranted()) action() else { pending = action; ask() }
    }

    // Sending
    if (!sending) {
        OutlinedTextField(
            value = text, singleLine = true,
            onValueChange = { v -> if (Beacon.left(v) >= 0 || v.length < text.length) text = v },
            label = { Text(stringResource(Res.string.bc_text)) },
            supportingText = { Text(stringResource(Res.string.ws_left, Beacon.left(text).coerceAtLeast(0))) },
            modifier = Modifier.fillMaxWidth(),
        )
        OutlinedButton(onClick = { withPermission { send() } }, enabled = !searching, modifier = Modifier.fillMaxWidth()) {
            Text(stringResource(Res.string.bc_send))
        }
    } else {
        NoteCard(stringResource(Res.string.bc_sending, Beacon.decode(Beacon.encode(text))))
        OutlinedButton(onClick = { BeaconRadio.stop(); sending = false }, modifier = Modifier.fillMaxWidth()) { Text(stringResource(Res.string.bc_stop)) }
    }

    // Searching
    if (!searching) {
        OutlinedButton(onClick = { withPermission { search() } }, enabled = !sending, modifier = Modifier.fillMaxWidth()) {
            Text(stringResource(Res.string.bc_search))
        }
    } else {
        BeaconSearch(onStop = { searching = false })
    }

    when (result) {
        BeaconResult.BLUETOOTH_OFF -> NoteCard(stringResource(Res.string.bc_bt_off), warning = true)
        BeaconResult.NO_PERMISSION -> NoteCard(stringResource(Res.string.bc_perm), warning = true)
        BeaconResult.CANNOT_ADVERTISE -> NoteCard(stringResource(Res.string.bc_cannot), warning = true)
        BeaconResult.FAILED -> NoteCard(stringResource(Res.string.bc_failed), warning = true)
        else -> {}
    }
    NoteCard(stringResource(Res.string.bc_note))
}

@Composable
private fun BeaconSearch(onStop: () -> Unit) {
    val tracks = remember { mutableStateMapOf<String, Pair<String, Beacon.Track>>() }
    var tick by remember { mutableStateOf(0) } // redraws the list as the averages move
    var sonar by remember { mutableStateOf(false) }
    var ended by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        BeaconRadio.scan().collect { s ->
            val now = Device.elapsedMillis()
            val t = tracks[s.id]
            if (t == null) tracks[s.id] = s.text to Beacon.Track(s.rssi, now) else { t.second.add(s.rssi, now); if (s.text.isNotEmpty() && s.text != t.first) tracks[s.id] = s.text to t.second }
            tick++
        }
        ended = true
    }
    LaunchedEffect(Unit) {
        while (true) {
            delay(1_000)
            val now = Device.elapsedMillis()
            tracks.keys.filter { now - tracks.getValue(it).second.lastSeen > FORGET_MS }.forEach { tracks.remove(it) }
        }
    }
    // Search beeps: faster the stronger the nearest beacon
    if (sonar) LaunchedEffect(Unit) {
        while (true) {
            val best = tracks.values.maxOfOrNull { it.second.smooth }
            if (best == null) delay(500) else { Sound.beep(1400, 60); delay(Beacon.beepEvery(best)) }
        }
    }

    Text(stringResource(Res.string.bc_searching), style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(stringResource(Res.string.bc_sonar), style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
        Switch(checked = sonar, onCheckedChange = { sonar = it; if (!it) Sound.stop() })
    }
    val list = remember(tick, tracks.size) { tracks.entries.map { it.key to it.value }.sortedByDescending { it.second.second.smooth } }
    if (list.isEmpty()) Text(stringResource(Res.string.bc_none), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    for ((_, v) in list) {
        val (msg, t) = v
        Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer), modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(msg.ifEmpty { "SOS" }, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                Text(stringResource(bandText(Beacon.band(t.smooth))) + " · " + stringResource(trendText(t.trend)), style = MaterialTheme.typography.titleMedium)
                Text("${t.smooth.toInt()} dBm", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
    if (ended) NoteCard(stringResource(Res.string.bc_failed), warning = true)
    OutlinedButton(onClick = { Sound.stop(); onStop() }, modifier = Modifier.fillMaxWidth()) { Text(stringResource(Res.string.bc_stop_search)) }
}

private fun bandText(b: Beacon.Band): StringResource = when (b) {
    Beacon.Band.VERY_NEAR -> Res.string.bc_very_near
    Beacon.Band.NEAR -> Res.string.bc_near
    Beacon.Band.FAR -> Res.string.bc_far
    Beacon.Band.VERY_FAR -> Res.string.bc_very_far
}

private fun trendText(t: Beacon.Trend): StringResource = when (t) {
    Beacon.Trend.CLOSER -> Res.string.bc_closer
    Beacon.Trend.FARTHER -> Res.string.bc_farther
    Beacon.Trend.SAME -> Res.string.bc_same
}
