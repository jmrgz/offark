package org.offark.app.tools.ui

import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.stringResource
import org.offark.app.generated.resources.*
import org.offark.app.tools.Device
import org.offark.app.tools.KeepScreenOn
import org.offark.app.tools.Sound
import org.offark.app.tools.ToneMode
import org.offark.app.tools.TorchResult
import org.offark.app.tools.TorchState
import org.offark.app.tools.algo.Morse
import org.offark.app.ui.AppTheme
import org.offark.app.ui.LocalAppTheme
import org.offark.app.ui.LocalBrand
import kotlin.math.roundToInt

@Composable
private fun torchErrorText(r: TorchResult?): String? = when (r) {
    TorchResult.IN_USE -> stringResource(Res.string.torch_in_use)
    TorchResult.ERROR -> stringResource(Res.string.torch_error)
    TorchResult.NO_FLASH -> stringResource(Res.string.torch_none)
    else -> null
}

// ---------------------------------------------------------------------------
// Flashlight + screen light
// ---------------------------------------------------------------------------
@Composable
fun FlashlightTool() {
    val hasTorch = remember { Device.hasTorch() }
    var result by remember { mutableStateOf<TorchResult?>(null) }
    var onSince by remember { mutableStateOf<Long?>(null) }
    val night = LocalAppTheme.current == AppTheme.NIGHT
    var red by remember { mutableStateOf(night) }
    val now = rememberNow()
    DisposableEffect(Unit) { onDispose { if (TorchState.on) Device.setTorch(false) } }
    if (!TorchState.on && onSince != null) onSince = null

    ToolColumn {
        when {
            !Device.isAndroid -> OnlyAndroidCard(stringResource(Res.string.torch_web))
            !hasTorch -> NoteCard(stringResource(Res.string.torch_none), warning = true)
            else -> {
                val on = TorchState.on
                Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                    Surface(
                        onClick = {
                            val r = Device.setTorch(!on)
                            result = r
                            onSince = if (r == TorchResult.OK && !on) org.offark.app.platform.nowMillis() else null
                        },
                        shape = CircleShape,
                        color = if (on) LocalBrand.current.accent else MaterialTheme.colorScheme.surfaceContainerHigh,
                        contentColor = if (on) LocalBrand.current.onWarning else MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.size(180.dp).border(2.dp, MaterialTheme.colorScheme.outline, CircleShape),
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(painterResource(Res.drawable.tool_flashlight), stringResource(if (on) Res.string.torch_off else Res.string.torch_on), modifier = Modifier.size(80.dp))
                        }
                    }
                    Text(
                        stringResource(if (on) Res.string.torch_is_on else Res.string.torch_is_off),
                        style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(top = 12.dp),
                    )
                    onSince?.let { Text(stringResource(Res.string.torch_on_for, clock(now - it)), style = MaterialTheme.typography.bodyLarge) }
                }
                torchErrorText(result.takeIf { it != TorchResult.OK })?.let { NoteCard(it, warning = true) }
            }
        }
        HorizontalDivider()
        Text(stringResource(Res.string.screen_light), style = MaterialTheme.typography.titleMedium)
        Text(stringResource(Res.string.screen_light_text), style = MaterialTheme.typography.bodyMedium)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(selected = !red, onClick = { red = false }, label = { Text(stringResource(Res.string.screen_white)) })
            FilterChip(selected = red, onClick = { red = true }, label = { Text(stringResource(Res.string.screen_red)) })
        }
        BigButton(stringResource(Res.string.screen_light_on), onClick = { LightOverlay.show(red) {} }, icon = Res.drawable.ic_sun, modifier = Modifier.fillMaxWidth())
        NoteCard(stringResource(Res.string.torch_heat_note))
    }
}

// ---------------------------------------------------------------------------
// SOS and Morse (torch / screen / sound)
// ---------------------------------------------------------------------------
@Composable
fun SignalsTool(initialText: String?) {
    val hasTorch = remember { Device.hasTorch() }
    var useTorch by remember { mutableStateOf(hasTorch) }
    var useScreen by remember { mutableStateOf(!hasTorch) }
    var useSound by remember { mutableStateOf(false) }
    var unit by remember { mutableFloatStateOf(250f) }
    var text by remember { mutableStateOf(initialText ?: "") }
    var repeat by remember { mutableStateOf(true) }
    var running by remember { mutableStateOf<String?>(null) }
    var pendingStart by remember { mutableStateOf<String?>(null) }
    var torchProblem by remember { mutableStateOf<TorchResult?>(null) }
    val scope = rememberCoroutineScope()
    var job by remember { mutableStateOf<Job?>(null) }
    val red = LocalAppTheme.current == AppTheme.NIGHT

    fun stop() { job?.cancel(); job = null }

    fun start(message: String, loop: Boolean) {
        stop()
        val pulses = Morse.encode(message)
        if (pulses.isEmpty()) return
        val torch = useTorch && hasTorch
        val screen = useScreen
        val sound = useSound
        val unitMs = unit.roundToInt().toLong()
        running = message
        job = scope.launch {
            fun set(on: Boolean) {
                if (torch) Device.setTorch(on).let { if (it != TorchResult.OK && on) torchProblem = it }
                if (screen) LightOverlay.lit = on
                if (sound) Sound.key(on, 700)
            }
            val me = coroutineContext[Job]
            try {
                if (screen) LightOverlay.show(red) { stop() }
                var t = Device.elapsedMillis()
                do {
                    for (p in pulses) {
                        set(p.on)
                        t += p.units * unitMs
                        delay((t - Device.elapsedMillis()).coerceAtLeast(0))
                    }
                } while (loop)
            } finally {
                if (torch) Device.setTorch(false)
                if (sound) Sound.stop()
                val current = job == null || job == me // a newer start may already own the outputs
                if (screen && current) LightOverlay.hide()
                if (current) running = null
            }
        }
    }

    fun requestStart(message: String, loop: Boolean) {
        if ((useScreen || (useTorch && hasTorch)) && !Photosensitivity.acknowledged) pendingStart = message
        else start(message, loop)
    }

    DisposableEffect(Unit) { onDispose { job?.cancel() } }
    if (running != null) KeepScreenOn()

    ToolColumn {
        if (!Device.isAndroid) OnlyAndroidCard(stringResource(Res.string.sos_web))
        Text(stringResource(Res.string.sos_outputs), style = MaterialTheme.typography.titleMedium)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(selected = useTorch && hasTorch, enabled = hasTorch && running == null, onClick = { useTorch = !useTorch }, label = { Text(stringResource(Res.string.out_torch)) })
            FilterChip(selected = useScreen, enabled = running == null, onClick = { useScreen = !useScreen }, label = { Text(stringResource(Res.string.out_screen)) })
            FilterChip(selected = useSound, enabled = running == null, onClick = { useSound = !useSound }, label = { Text(stringResource(Res.string.out_sound)) })
        }
        if (!hasTorch && Device.isAndroid) Text(stringResource(Res.string.torch_none), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        torchErrorText(torchProblem)?.let { NoteCard(it, warning = true) }

        val nothing = !(useTorch && hasTorch) && !useScreen && !useSound
        if (running == null) {
            BigButton(
                stringResource(Res.string.sos_start), onClick = { requestStart("SOS", true) }, emergency = true,
                enabled = !nothing, icon = Res.drawable.tool_sos, modifier = Modifier.fillMaxWidth(),
            )
        } else {
            BigButton(stringResource(Res.string.sos_stop), onClick = { stop() }, icon = Res.drawable.ic_stop, modifier = Modifier.fillMaxWidth())
            Text(stringResource(Res.string.sos_sending, running!!), style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
        }
        Text("SOS  =  ··· – – – ···", fontFamily = FontFamily.Monospace, fontSize = 20.sp, fontWeight = FontWeight.Bold)
        Text(stringResource(Res.string.sos_explain), style = MaterialTheme.typography.bodyMedium)

        HorizontalDivider()
        Text(stringResource(Res.string.morse_title), style = MaterialTheme.typography.titleMedium)
        OutlinedTextField(
            value = text, onValueChange = { text = it.take(60) }, singleLine = true,
            label = { Text(stringResource(Res.string.morse_text)) },
            modifier = Modifier.fillMaxWidth(),
        )
        val code = remember(text) { Morse.toCode(text) }
        if (code.isNotEmpty()) Text(code.replace('.', '·').replace('-', '–'), fontFamily = FontFamily.Monospace, fontSize = 18.sp)
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(Res.string.morse_repeat), style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
            Switch(checked = repeat, onCheckedChange = { repeat = it })
        }
        Text(stringResource(Res.string.morse_speed, unit.roundToInt()), style = MaterialTheme.typography.bodyMedium)
        Slider(value = unit, onValueChange = { unit = it }, valueRange = 200f..400f, steps = 3, enabled = running == null)
        OutlinedButton(
            onClick = { requestStart(text, repeat) }, enabled = running == null && code.isNotEmpty() && !nothing,
            modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
        ) { Text(stringResource(Res.string.morse_send)) }
        NoteCard(stringResource(Res.string.sos_flash_note))
        if (running == null) { HorizontalDivider(); MorseCameraReader() }
        if (running == null) { HorizontalDivider(); WifiSignCard() }
        if (running == null) { HorizontalDivider(); BeaconCard() }
    }

    pendingStart?.let { msg ->
        PhotosensitivityDialog(
            onAccept = { pendingStart = null; start(msg, msg == "SOS" || repeat) },
            onDismiss = { pendingStart = null },
        )
    }
}

// ---------------------------------------------------------------------------
// Whistle / siren
// ---------------------------------------------------------------------------
@Composable
fun WhistleTool() {
    var playing by remember { mutableStateOf<ToneMode?>(null) }
    DisposableEffect(Unit) { onDispose { Sound.stop() } }
    if (playing != null) KeepScreenOn()
    ToolColumn {
        if (!Device.isAndroid) NoteCard(stringResource(Res.string.whistle_web))
        BigButton(
            stringResource(Res.string.whistle_3), emergency = playing != ToneMode.WHISTLE,
            onClick = { if (playing == ToneMode.WHISTLE) { Sound.stop(); playing = null } else { Sound.play(ToneMode.WHISTLE); playing = ToneMode.WHISTLE } },
            icon = if (playing == ToneMode.WHISTLE) Res.drawable.ic_stop else Res.drawable.tool_whistle,
            modifier = Modifier.fillMaxWidth(),
        )
        BigButton(
            stringResource(Res.string.whistle_siren),
            onClick = { if (playing == ToneMode.SIREN) { Sound.stop(); playing = null } else { Sound.play(ToneMode.SIREN); playing = ToneMode.SIREN } },
            icon = if (playing == ToneMode.SIREN) Res.drawable.ic_stop else Res.drawable.ic_volume,
            modifier = Modifier.fillMaxWidth(),
        )
        if (playing != null) {
            OutlinedButton(onClick = { Sound.stop(); playing = null }, modifier = Modifier.fillMaxWidth()) {
                Icon(painterResource(Res.drawable.ic_stop), null, modifier = Modifier.size(18.dp))
                Text("  " + stringResource(Res.string.stop))
            }
        }
        NoteCard(stringResource(Res.string.whistle_note))
        NoteCard(stringResource(Res.string.whistle_volume), icon = Res.drawable.ic_volume)
    }
}

/** Short alarm used when a countdown ends (sound + vibration). */
suspend fun ringAlarm(times: Int = 3) {
    repeat(times) {
        Sound.beep(1800, 180); Device.vibrate(200)
        delay(350)
    }
}
