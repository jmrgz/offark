package org.offark.app.tools.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.stringResource
import org.offark.app.data.AppSettings
import org.offark.app.data.ContentRepository
import org.offark.app.data.EmergencyNumbers
import org.offark.app.generated.resources.*
import org.offark.app.maps.MapZones
import org.offark.app.maps.Places
import org.offark.app.platform.nowMillis
import org.offark.app.tools.Device
import org.offark.app.tools.EmergencyRadio
import org.offark.app.tools.RadioCountry
import org.offark.app.tools.RadioFrom
import org.offark.app.tools.RadioRules
import org.offark.app.tools.ToolsData

/** Guide id of "Escuchar la radio en una emergencia" (content/es/senales/escuchar-radio-emergencia.md). */
internal const val RADIO_GUIDE = "senales-escuchar-radio-emergencia"

/** A GPS fix older than this does not decide the country (the user may be back home). */
private const val FIX_MAX_AGE_MS = 30L * 24 * 3600 * 1000

/**
 * F42 "Radio de emergencia": the public / emergency station of a country, its frequencies by band with
 * plain explanations, what is not verified, source and date. Everything is offline: the country comes
 * from a hand choice, the last GPS fix, the app country (or the phone's region) or the last map view.
 */
@Composable
fun RadioTool(onLink: (String) -> Unit) {
    val lang = AppSettings.effectiveLanguage
    val data by produceState(EmergencyRadio.data) { value = EmergencyRadio.load() }
    var picking by remember { mutableStateOf(false) }

    // Guesses from positions (need the bundled place list, so they arrive a moment later).
    val guesses by produceState(Pair<String?, String?>(null, null), data) {
        val d = data ?: return@produceState
        val places = runCatching { Places.load() }.getOrNull()
        val fix = listOfNotNull(runCatching { Device.lastKnownFix() }.getOrNull(), ToolsData.lastFix)
            .maxByOrNull { it.timeMillis }?.takeIf { nowMillis() - it.timeMillis < FIX_MAX_AGE_MS }
        val gps = fix?.let { RadioRules.countryAt(it.lat, it.lon, places, d.countries) }
        val map = MapZones.savedCamera()?.let { (la, lo, _) -> RadioRules.countryAt(la, lo, places, d.countries) }
        value = gps to map
    }

    ToolColumn {
        Text(stringResource(Res.string.radio_intro), style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
        val d = data ?: return@ToolColumn
        val available = d.countries.map { it.iso2.uppercase() }.toSet()
        val (iso, from) = RadioRules.pick(EmergencyRadio.chosen, guesses.first, EmergencyNumbers.selectedIso, guesses.second, available)
        val country = d.country(iso)

        CountryHeader(country, from, lang, onChange = { picking = true })
        if (country != null) CountryDetails(country, lang)
        HamTextReader()

        HelpExpander(stringResource(Res.string.radio_help_bands)) {
            HelpText(stringResource(Res.string.radio_help_bands_1))
            HelpText(stringResource(Res.string.radio_help_bands_2))
            HelpText(stringResource(Res.string.radio_help_bands_3))
            HelpText(stringResource(Res.string.radio_help_bands_4))
            HelpText(stringResource(Res.string.radio_help_bands_5))
        }
        HelpExpander(stringResource(Res.string.radio_help_radio)) {
            HelpText(stringResource(Res.string.radio_help_radio_1))
            HelpText(stringResource(Res.string.radio_help_radio_2))
            HelpText(stringResource(Res.string.radio_help_radio_3))
        }
        HelpExpander(stringResource(Res.string.radio_help_when)) {
            HelpText(stringResource(Res.string.radio_help_when_1))
            HelpText(stringResource(Res.string.radio_help_when_2))
            HelpText(stringResource(Res.string.radio_help_when_3))
        }
        HelpExpander(stringResource(Res.string.radio_help_signal)) {
            HelpText(stringResource(Res.string.radio_help_signal_1))
            HelpText(stringResource(Res.string.radio_help_signal_2))
            HelpText(stringResource(Res.string.radio_help_signal_3))
        }
        OutlinedButton(onClick = { onLink("guide:$RADIO_GUIDE") }, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
            Icon(painterResource(Res.drawable.ic_guide), null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
            Text(stringResource(Res.string.radio_guide))
        }
        d.note(lang)?.let {
            Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }

    if (picking) RadioCountryDialog(d = data?.countries.orEmpty(), lang = lang, onDismiss = { picking = false })
}

@Composable
private fun CountryHeader(c: RadioCountry?, from: RadioFrom, lang: String, onChange: () -> Unit) {
    val fromText = when (from) {
        RadioFrom.CHOSEN -> Res.string.radio_from_chosen
        RadioFrom.GPS -> Res.string.radio_from_gps
        RadioFrom.SETTINGS -> Res.string.radio_from_settings
        RadioFrom.MAP -> Res.string.radio_from_map
        RadioFrom.NONE -> null
    }
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(MaterialTheme.colorScheme.primaryContainer).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        val fg = MaterialTheme.colorScheme.onPrimaryContainer
        if (c == null) {
            Text(stringResource(Res.string.radio_no_country), style = MaterialTheme.typography.bodyLarge, color = fg)
        } else {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(painterResource(Res.drawable.tool_radio), null, tint = fg, modifier = Modifier.size(28.dp))
                Spacer(Modifier.width(10.dp))
                Text(c.name(lang), style = MaterialTheme.typography.headlineSmall, color = fg, modifier = Modifier.weight(1f).semantics { heading() })
                if (c.uncertain) UnverifiedBadge()
            }
            if (fromText != null) Text(stringResource(fromText), style = MaterialTheme.typography.bodySmall, color = fg)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = onChange, modifier = Modifier.heightIn(min = 48.dp)) {
                Icon(painterResource(Res.drawable.ic_search), null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text(stringResource(if (c == null) Res.string.radio_pick else Res.string.radio_change))
            }
            if (from == RadioFrom.CHOSEN) TextButton(onClick = { EmergencyRadio.choose(null) }, modifier = Modifier.heightIn(min = 48.dp)) {
                Text(stringResource(Res.string.radio_auto))
            }
        }
    }
}

@Composable
private fun CountryDetails(c: RadioCountry, lang: String) {
    if (c.uncertain) NoteCard(stringResource(Res.string.radio_unverified_text), warning = true, title = stringResource(Res.string.radio_unverified))

    c.broadcaster(lang)?.let { InfoBlock(Res.string.radio_station, it, c.isUnverified("broadcaster"), strong = true) }
    c.role(lang)?.let { InfoBlock(Res.string.radio_role, it, c.isUnverified("role")) }

    RadioSectionTitle(stringResource(Res.string.radio_freqs))
    if (!c.hasAnyBand) NoteCard(stringResource(Res.string.radio_no_freqs))
    c.fm(lang)?.takeIf { it.isNotBlank() }?.let { BandCard(Res.string.radio_fm, it, Res.string.radio_fm_hint, c.isUnverified("fm")) }
    c.mwKhz?.takeIf { it.isNotEmpty() }?.let { BandCard(Res.string.radio_mw, it.joinToString(" · ") { v -> RadioCountry.khz(v) }, Res.string.radio_mw_hint, c.isUnverified("mw"), big = true) }
    c.lwKhz?.takeIf { it.isNotEmpty() }?.let { BandCard(Res.string.radio_lw, it.joinToString(" · ") { v -> RadioCountry.khz(v) }, Res.string.radio_lw_hint, c.isUnverified("lw"), big = true) }
    c.swKhz?.takeIf { it.isNotEmpty() }?.let { BandCard(Res.string.radio_sw, it.joinToString(" · ") { v -> RadioCountry.khz(v) }, Res.string.radio_sw_hint, c.isUnverified("sw"), big = true) }
    c.other(lang)?.let { InfoBlock(Res.string.radio_other, it, false) }
    c.notes(lang)?.let { NoteCard(it, title = stringResource(Res.string.radio_notes), icon = Res.drawable.ic_tip) }

    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        val sources = listOfNotNull(c.source, c.source2).map { host(it) }.distinct()
        if (sources.isNotEmpty()) Text(
            stringResource(Res.string.radio_source, sources.joinToString(" · ")),
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        c.checked?.let {
            Text(stringResource(Res.string.radio_checked, radioDate(it, lang)), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun RadioSectionTitle(text: String) {
    Text(text, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(top = 4.dp).semantics { heading() })
}

@Composable
private fun InfoBlock(title: StringResource, text: String, unverified: Boolean, strong: Boolean = false) {
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(MaterialTheme.colorScheme.surfaceContainer)
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(14.dp)).padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(title), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f))
            if (unverified) UnverifiedBadge()
        }
        Text(
            text, style = if (strong) MaterialTheme.typography.titleMedium else MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurface,
        )
    }
}

@Composable
private fun BandCard(band: StringResource, value: String, hint: StringResource, unverified: Boolean, big: Boolean = false) {
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(MaterialTheme.colorScheme.surfaceContainer)
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(14.dp)).padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(band), style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary, modifier = Modifier.weight(1f))
            if (unverified) UnverifiedBadge()
        }
        Text(
            value,
            style = if (big) MaterialTheme.typography.headlineSmall else MaterialTheme.typography.bodyLarge,
            fontWeight = if (big) FontWeight.Bold else FontWeight.Normal,
            color = MaterialTheme.colorScheme.onSurface,
        )
        Text(stringResource(hint), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** Clear "Sin verificar" label (theme colours, so it also reads in the red night mode). */
@Composable
private fun UnverifiedBadge() {
    Row(
        Modifier.clip(RoundedCornerShape(8.dp)).background(MaterialTheme.colorScheme.tertiaryContainer)
            .border(1.dp, MaterialTheme.colorScheme.onTertiaryContainer, RoundedCornerShape(8.dp))
            .padding(horizontal = 8.dp, vertical = 3.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(painterResource(Res.drawable.ic_alert), null, tint = MaterialTheme.colorScheme.onTertiaryContainer, modifier = Modifier.size(14.dp))
        Spacer(Modifier.width(4.dp))
        Text(stringResource(Res.string.radio_unverified), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onTertiaryContainer)
    }
}

@Composable
private fun RadioCountryDialog(d: List<RadioCountry>, lang: String, onDismiss: () -> Unit) {
    var q by remember { mutableStateOf("") }
    val norm = { s: String -> ContentRepository.normalize(s) }
    val shown = d.sortedBy { norm(it.name(lang)) }.filter { q.isBlank() || norm(it.name(lang)).contains(norm(q)) || it.iso2.equals(q.trim(), true) }
    val current = EmergencyRadio.chosen
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(Res.string.radio_pick)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = q, onValueChange = { q = it.take(40) }, singleLine = true,
                    placeholder = { Text(stringResource(Res.string.country_search)) }, modifier = Modifier.fillMaxWidth(),
                )
                HorizontalDivider()
                LazyColumn(Modifier.heightIn(max = 320.dp)) {
                    items(shown, key = { it.iso2 }) { c ->
                        Row(
                            Modifier.fillMaxWidth().heightIn(min = 48.dp).clip(RoundedCornerShape(8.dp))
                                .background(if (current == c.iso2) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surface.copy(alpha = 0f))
                                .clickable { EmergencyRadio.choose(c.iso2); onDismiss() }
                                .padding(horizontal = 8.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(c.name(lang), style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
                            if (c.uncertain) Text(
                                stringResource(Res.string.radio_unverified), style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.tertiary,
                            )
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(Res.string.cancel)) } },
    )
}

/** "https://www.weather.gov/nwr/" -> "weather.gov" (offline, the full address is not useful). */
internal fun host(url: String): String =
    url.substringAfter("://").substringBefore('/').removePrefix("www.").ifBlank { url }

/** "2026-11-17" -> "17/11/2026" (es) or "17 Nov 2026" (en); anything else is shown as is. */
internal fun radioDate(iso: String, lang: String): String {
    val p = iso.split('-')
    val y = p.getOrNull(0)?.toIntOrNull(); val m = p.getOrNull(1)?.toIntOrNull(); val d = p.getOrNull(2)?.toIntOrNull()
    if (p.size != 3 || y == null || m == null || d == null || m !in 1..12) return iso
    return if (org.offark.app.data.dayFirstDates(lang)) "$d/$m/$y"
    else "$d ${listOf("Jan", "Feb", "Mar", "Apr", "May", "Jun", "Jul", "Aug", "Sep", "Oct", "Nov", "Dec")[m - 1]} $y"
}
