package org.offark.app.tools.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.Image
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.runtime.produceState
import androidx.compose.ui.graphics.Color
import org.jetbrains.compose.resources.DrawableResource
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.painterResource
import org.offark.app.data.AppSettings
import org.offark.app.data.ContentRepository
import org.offark.app.data.Guide
import org.offark.app.ui.AppTheme
import org.offark.app.ui.DiagramImage
import org.offark.app.ui.LocalAppTheme
import org.offark.app.ui.NightDiagramFilter
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.jetbrains.compose.resources.stringResource
import org.offark.app.generated.resources.*
import org.offark.app.tools.Device
import org.offark.app.tools.KeepScreenOn
import org.offark.app.tools.Sound
import org.offark.app.tools.algo.CprPlan
import org.offark.app.tools.algo.CprState
import org.offark.app.ui.LocalBrand
import org.offark.app.ui.emergencyServicesNote
import kotlin.math.ceil

/** Guide whose facts (ERC/AHA 2025) the steps below copy, and its flow diagram. */
private const val CPR_GUIDE = "primeros_auxilios-rcp-adulto"
private const val CPR_DIAGRAM = "../../_assets/primeros_auxilios/rcp-flujo.svg"

private class CprStep(val title: StringResource, val body: StringResource, val picto: DrawableResource, val isIcon: Boolean = false)

/** Beginner steps (owner feedback 18 Nov 2026): wording copied from content/xx/primeros_auxilios/rcp-adulto.md. */
private val CPR_STEPS = listOf(
    CprStep(Res.string.ux_cpr_s1_t, Res.string.ux_cpr_s1, Res.drawable.picto_breathe),
    CprStep(Res.string.ux_cpr_s2_t, Res.string.ux_cpr_s2, Res.drawable.picto_help),
    CprStep(Res.string.ux_cpr_s3_t, Res.string.ux_cpr_s3, Res.drawable.picto_hand),
    CprStep(Res.string.ux_cpr_s4_t, Res.string.ux_cpr_s4, Res.drawable.picto_heart),
    CprStep(Res.string.ux_cpr_s5_t, Res.string.ux_cpr_s5, Res.drawable.ic_volume, isIcon = true),
    CprStep(Res.string.ux_cpr_s6_t, Res.string.ux_cpr_s6, Res.drawable.picto_mouth),
)

/**
 * CPR metronome: 110/min, sound (sample-accurate on Android) + vibration + pulsing circle.
 * Usable by someone who has never done CPR: what it is, 6 picture steps, a plain question for
 * 30:2 vs hands-only, a "ding-dong" + long vibration at each 30, and a link to the full guide.
 */
@Composable
fun CprTool(start30to2: Boolean, onLink: (String) -> Unit = {}) {
    var cycles by remember { mutableStateOf(start30to2) }
    var sound by remember { mutableStateOf(true) }
    var vibrate by remember { mutableStateOf(true) }
    var startedAt by remember { mutableStateOf<Long?>(null) }
    var state by remember { mutableStateOf<CprState?>(null) }
    var pulse by remember { mutableFloatStateOf(0f) }
    var elapsed by remember { mutableStateOf(0L) }
    val plan = remember(cycles) { CprPlan(110, if (cycles) 30 else null, 5000.0) }

    KeepScreenOn()
    DisposableEffect(Unit) { onDispose { Sound.stop() } }
    LaunchedEffect(startedAt) {
        val t0 = startedAt
        if (t0 == null) { Sound.stop(); state = null; pulse = 0f; elapsed = 0L; return@LaunchedEffect }
        if (sound) Sound.metronome(plan)
        var last = -1
        while (true) {
            val e = Device.elapsedMillis() - t0
            elapsed = e
            val s = plan.at(e.toDouble())
            state = s
            pulse = if (s.inPause) 0f else (1f - (s.phaseMs / (plan.periodMs * 0.6)).toFloat()).coerceIn(0f, 1f)
            val key = s.cycle * 100 + s.count + if (s.inPause) 50 else 0
            if (key != last) {
                last = key
                if (vibrate) Device.vibrate(if (s.inPause) 600 else 40)
            }
            withFrameMillis { }
        }
    }

    val brand = LocalBrand.current
    val running = startedAt != null
    val s = state
    ToolColumn {
        // What is this? One calm line.
        Text(stringResource(Res.string.ux_cpr_what), style = MaterialTheme.typography.bodyLarge)
        if (!running) {
            CprSteps()
            Text(stringResource(Res.string.ux_cpr_mode_q), style = MaterialTheme.typography.titleMedium)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(selected = !cycles, onClick = { cycles = false }, label = { Text(stringResource(Res.string.ux_cpr_mode_no)) })
                FilterChip(selected = cycles, onClick = { cycles = true }, label = { Text(stringResource(Res.string.ux_cpr_mode_yes)) })
            }
            if (cycles) Text(stringResource(Res.string.ux_cpr_cue_note), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (running) {
            Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                val base = MaterialTheme.colorScheme.surfaceContainerHigh
                val color = when {
                    s == null -> base
                    s.inPause -> MaterialTheme.colorScheme.primaryContainer
                    else -> lerp(base, brand.emergency, 0.35f + 0.65f * pulse)
                }
                Box(
                    Modifier.size(240.dp).scale(0.86f + 0.14f * pulse).clip(CircleShape).background(color),
                    contentAlignment = Alignment.Center,
                ) {
                    val onColor = if (s != null && !s.inPause && pulse > 0.3f) brand.onEmergency else MaterialTheme.colorScheme.onSurface
                    when {
                        s == null -> Text("110", fontSize = 64.sp, fontWeight = FontWeight.Bold, color = onColor)
                        s.inPause -> Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text("2", fontSize = 72.sp, fontWeight = FontWeight.Bold)
                            Text(stringResource(Res.string.cpr_breaths), style = MaterialTheme.typography.titleLarge, textAlign = TextAlign.Center)
                            Text("${ceil(s.pauseLeftMs / 1000).toInt()} s", style = MaterialTheme.typography.titleMedium)
                        }
                        else -> Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text("${s.count}", fontSize = 88.sp, fontWeight = FontWeight.Bold, color = onColor)
                            if (cycles) Text(stringResource(Res.string.ux_cpr_of_30), style = MaterialTheme.typography.titleMedium, color = onColor)
                        }
                    }
                }
            }
            Text(
                stringResource(if (s?.inPause == true) Res.string.ux_cpr_now_breaths else Res.string.ux_cpr_now_push),
                style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth(),
            )
            Text(
                listOfNotNull(
                    if (s != null && cycles) stringResource(Res.string.cpr_cycle, s.cycle + if (s.inPause) 0 else 1) else null,
                    stringResource(Res.string.ux_cpr_elapsed, clock(elapsed)),
                ).joinToString("  ·  "),
                style = MaterialTheme.typography.titleMedium, modifier = Modifier.align(Alignment.CenterHorizontally),
            )
        }
        BigButton(
            stringResource(if (running) Res.string.stop else Res.string.cpr_start),
            onClick = { startedAt = if (running) null else Device.elapsedMillis() },
            emergency = !running,
            icon = if (running) Res.drawable.ic_stop else Res.drawable.ic_play,
            modifier = Modifier.fillMaxWidth(),
        )
        NoteCard(stringResource(Res.string.ux_cpr_until), title = stringResource(Res.string.ux_cpr_until_title))
        if (!running) {
            SwitchRow(stringResource(Res.string.cpr_sound), sound) { sound = it }
            SwitchRow(stringResource(Res.string.cpr_vibrate), vibrate) { vibrate = it }
        }
        CprDiagram()
        OutlinedButton(onClick = { onLink("guide:$CPR_GUIDE") }, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
            Icon(painterResource(Res.drawable.ic_book), null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
            Text(stringResource(Res.string.ux_cpr_guide))
        }
        NoteCard(emergencyServicesNote(), warning = true)
    }
}

@Composable
private fun CprSteps() {
    val night = LocalAppTheme.current == AppTheme.NIGHT
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(MaterialTheme.colorScheme.surfaceContainer)
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(16.dp)).padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Text(stringResource(Res.string.ux_cpr_steps_title), style = MaterialTheme.typography.titleMedium)
        CPR_STEPS.forEachIndexed { i, step ->
            Row(verticalAlignment = Alignment.Top) {
                Box(
                    Modifier.size(52.dp).clip(RoundedCornerShape(12.dp)).background(if (night) Color.Black else Color.White).padding(4.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    if (step.isIcon) Icon(painterResource(step.picto), null, tint = LocalBrand.current.emergency, modifier = Modifier.size(34.dp))
                    else Image(painterResource(step.picto), null, colorFilter = if (night) NightDiagramFilter else null, modifier = Modifier.fillMaxSize())
                }
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text("${i + 1}. " + stringResource(step.title), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    Text(stringResource(step.body), style = MaterialTheme.typography.bodyLarge)
                }
            }
        }
    }
}

/** The guide's flow diagram (translated SVG), folded away so it does not push the button down. */
@Composable
private fun CprDiagram() {
    val lang = AppSettings.effectiveLanguage
    val guide by produceState<Guide?>(null, lang) { value = runCatching { ContentRepository.library(lang).guide(CPR_GUIDE) }.getOrNull() }
    val g = guide ?: return
    val alt = stringResource(Res.string.ux_cpr_diagram)
    HelpExpander(alt) { DiagramImage(g, CPR_DIAGRAM, alt, lang) }
}

@Composable
fun SwitchRow(label: String, checked: Boolean, enabled: Boolean = true, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(label, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
        Switch(checked = checked, onCheckedChange = onChange, enabled = enabled)
    }
}
