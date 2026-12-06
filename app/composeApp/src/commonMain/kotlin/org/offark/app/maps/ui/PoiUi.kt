package org.offark.app.maps.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.stringResource
import org.offark.app.data.AppSettings
import org.offark.app.generated.resources.*
import org.offark.app.maps.mine.Leg
import org.offark.app.maps.poi.MapPoi
import org.offark.app.maps.poi.NearCategory
import org.offark.app.maps.poi.PoiGroup
import org.offark.app.maps.poi.PoiHit
import org.offark.app.platform.formatDateTime
import org.offark.app.tools.GeoFix
import org.offark.app.tools.algo.Coords

// ---------------------------------------------------------------------------
// "Lugares útiles" (maps M3, F2): labels, layers section, card of a place, "Lo más cercano"
// ---------------------------------------------------------------------------
internal fun groupRes(g: PoiGroup): StringResource = when (g) {
    PoiGroup.HEALTH -> Res.string.poi_group_health
    PoiGroup.PHARMACY -> Res.string.poi_group_pharmacy
    PoiGroup.WATER -> Res.string.poi_group_water
    PoiGroup.SHELTER -> Res.string.poi_group_shelter
    PoiGroup.EMERGENCY -> Res.string.poi_group_emergency
    PoiGroup.FUEL -> Res.string.poi_group_fuel
    PoiGroup.FOOD -> Res.string.poi_group_food
}

internal fun kindRes(kind: String): StringResource = when (kind) {
    "hospital" -> Res.string.poi_kind_hospital
    "clinic" -> Res.string.poi_kind_clinic
    "doctors" -> Res.string.poi_kind_doctors
    "pharmacy" -> Res.string.poi_kind_pharmacy
    "drinking_water" -> Res.string.poi_kind_drinking_water
    "water_point" -> Res.string.poi_kind_water_point
    "shelter" -> Res.string.poi_kind_shelter
    "alpine_hut" -> Res.string.poi_kind_alpine_hut
    "wilderness_hut" -> Res.string.poi_kind_wilderness_hut
    "refugee_site" -> Res.string.poi_kind_refugee_site
    "hostel" -> Res.string.poi_kind_hostel
    "fire_station" -> Res.string.poi_kind_fire_station
    "police" -> Res.string.poi_kind_police
    "fuel" -> Res.string.poi_kind_fuel
    "supermarket" -> Res.string.poi_kind_supermarket
    "convenience" -> Res.string.poi_kind_convenience
    "marketplace" -> Res.string.poi_kind_marketplace
    else -> Res.string.poi_kind_other
}

private fun nearRes(c: NearCategory): StringResource = when (c) {
    NearCategory.HOSPITAL -> Res.string.near_cat_hospital
    NearCategory.CLINIC -> Res.string.near_cat_clinic
    NearCategory.PHARMACY -> Res.string.near_cat_pharmacy
    NearCategory.WATER -> Res.string.near_cat_water
    NearCategory.SHELTER -> Res.string.near_cat_shelter
}

private fun hex(c: String): Color = Color(("FF" + c.removePrefix("#")).toLong(16))

/** The group's icon as on the map: emoji on a rounded square in the group colour (red in noche roja). */
@Composable
internal fun PoiBadge(g: PoiGroup?, size: Dp = 36.dp) {
    val shape = RoundedCornerShape(size * 0.24f)
    Box(
        Modifier.size(size).nightRed().clip(shape).background(hex(g?.color ?: "#607D8B")).padding(3.dp)
            .clip(shape).background(Color.White.copy(alpha = 0.92f)),
        contentAlignment = Alignment.Center,
    ) { Text(g?.emoji ?: "📍", fontSize = (size.value * 0.45f).sp) }
}

/** Percent-encoding for a tool: link parameter (names of places go to the point form). */
internal fun encodeParam(s: String): String = buildString {
    for (b in s.encodeToByteArray()) {
        val c = b.toInt() and 0xff
        if (c in 'a'.code..'z'.code || c in 'A'.code..'Z'.code || c in '0'.code..'9'.code || c.toChar() in "-_.~") append(c.toChar())
        else { append('%'); append("0123456789ABCDEF"[c shr 4]); append("0123456789ABCDEF"[c and 15]) }
    }
}

/** "Guardar en mis puntos" for a place: the point form with its name, type and coordinates filled in. */
internal fun savePoiHref(p: PoiHit, name: String): String =
    "tool:mapa?v=punto&lat=${Coords.fixed(p.lat, 6)}&lon=${Coords.fixed(p.lon, 6)}" +
        "&type=${(p.group?.pointType ?: org.offark.app.maps.mine.PointType.OTHER).key}&name=${encodeParam(name)}"

/** Section of the layers panel: one chip per group, the hint and "Lo más cercano". */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun PoiLayersSection(onNearest: () -> Unit) {
    Text(stringResource(Res.string.poi_title), style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(top = 2.dp))
    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        PoiGroup.entries.forEach { g ->
            FilterChip(
                selected = g.key in MapPoi.shown, onClick = { MapPoi.toggle(g) },
                leadingIcon = { Text(g.emoji, modifier = Modifier.nightRed()) },
                label = { Text(stringResource(groupRes(g))) },
            )
        }
    }
    Text(
        stringResource(Res.string.poi_hint), style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    TextButton(onClick = onNearest, modifier = Modifier.fillMaxWidth()) {
        Icon(painterResource(Res.drawable.ic_navigation), null, modifier = Modifier.size(20.dp)); Spacer(Modifier.width(10.dp))
        Text(stringResource(Res.string.near_title), modifier = Modifier.weight(1f))
    }
}

private fun localNum(s: String) = org.offark.app.data.localDecimal(s, AppSettings.effectiveLanguage)

/** Card of a place tapped on the map. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun PoiCard(
    p: PoiHit, here: GeoFix?, modifier: Modifier, onClose: () -> Unit, onNavigate: (name: String) -> Unit, onSave: (name: String) -> Unit,
    /** Kind line given by the place search (F4: "Calle · Alcalá de Henares"); else the useful-place kind. */
    label: String? = null,
) {
    val kindLabel = label ?: stringResource(kindRes(p.kind))
    val name = p.name ?: kindLabel.substringBefore("  ·  ")
    Card(
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
        modifier = modifier.fillMaxWidth().widthIn(max = 520.dp).border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(16.dp)),
    ) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                PoiBadge(p.group)
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    Text(name, style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    if (p.name != null) Text(kindLabel, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Icon(
                    painterResource(Res.drawable.ic_close), stringResource(Res.string.usb_close),
                    modifier = Modifier.size(32.dp).clip(CircleShape).clickable(onClick = onClose).padding(4.dp),
                )
            }
            Text(Coords.toDecimal(p.lat, p.lon), style = MaterialTheme.typography.bodyMedium, fontFamily = FontFamily.Monospace)
            here?.let { h ->
                Text(
                    stringResource(Res.string.my_from_here, legText(Leg.between(h.lat, h.lon, p.lat, p.lon))),
                    style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary,
                )
            }
            Text(stringResource(Res.string.poi_source), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = { onNavigate(name) }) {
                    Icon(painterResource(Res.drawable.ic_navigation), null, modifier = Modifier.size(18.dp)); Text("  " + stringResource(Res.string.my_navigate))
                }
                OutlinedButton(onClick = { onSave(name) }) {
                    Icon(painterResource(Res.drawable.ic_pin), null, modifier = Modifier.size(18.dp)); Text("  " + stringResource(Res.string.my_save_as_point))
                }
            }
        }
    }
}

/** "Lo más cercano": nearest hospital, health centre, pharmacy, water and shelter, read from the installed maps. */
@Composable
internal fun NearestPanel(
    modifier: Modifier, result: MapPoi.Nearest?, fromTime: Long?, onClose: () -> Unit, onAgain: () -> Unit, onPick: (PoiHit) -> Unit,
) {
    val cs = MaterialTheme.colorScheme
    Card(
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = cs.surfaceContainer),
        modifier = modifier.fillMaxWidth().widthIn(max = 520.dp).heightIn(max = 460.dp).border(1.dp, cs.outlineVariant, RoundedCornerShape(16.dp)),
    ) {
        Column(Modifier.padding(14.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(Res.string.near_title), style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                Icon(
                    painterResource(Res.drawable.ic_close), stringResource(Res.string.usb_close),
                    modifier = Modifier.size(32.dp).clip(CircleShape).clickable(onClick = onClose).padding(4.dp),
                )
            }
            if (result == null) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp); Spacer(Modifier.width(10.dp))
                    Text(stringResource(Res.string.near_searching), style = MaterialTheme.typography.bodyMedium)
                }
                return@Column
            }
            Text(
                when (result.from) {
                    MapPoi.From.GPS -> stringResource(Res.string.near_from_gps)
                    MapPoi.From.LAST_FIX -> stringResource(Res.string.near_from_last, fromTime?.let { formatDateTime(it, AppSettings.effectiveLanguage) } ?: "")
                    MapPoi.From.MAP_CENTER -> stringResource(Res.string.near_from_center)
                },
                style = MaterialTheme.typography.labelLarge, color = cs.primary,
            )
            if (result.noZone) Text(stringResource(Res.string.near_no_zone), style = MaterialTheme.typography.bodyMedium, color = cs.tertiary)
            NearCategory.entries.forEach { c ->
                HorizontalDivider(Modifier.padding(vertical = 2.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    PoiBadge(c.group, 28.dp); Spacer(Modifier.width(8.dp))
                    Text(stringResource(nearRes(c)), style = MaterialTheme.typography.titleSmall)
                }
                val rows = result.rows[c].orEmpty()
                if (rows.isEmpty()) Text(
                    stringResource(Res.string.near_none), style = MaterialTheme.typography.bodyMedium, color = cs.onSurfaceVariant,
                    modifier = Modifier.padding(start = 36.dp),
                )
                val catLabel = stringResource(nearRes(c))
                rows.forEach { n ->
                    val kindLabel = stringResource(kindRes(n.poi.kind))
                    val name = n.poi.name ?: kindLabel
                    val leg = Leg.between(result.lat, result.lon, n.poi.lat, n.poi.lon)
                    Row(
                        Modifier.fillMaxWidth().heightIn(min = 44.dp).clip(RoundedCornerShape(8.dp)).clickable { onPick(n.poi) }
                            .padding(start = 36.dp, end = 4.dp, top = 2.dp, bottom = 2.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(name, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            if (n.poi.name != null && kindLabel != catLabel) Text(
                                kindLabel, style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant,
                            )
                        }
                        Text(localNum(leg.format(stringResource(Res.string.compass_west_letter))), style = MaterialTheme.typography.labelLarge, color = cs.primary)
                    }
                }
            }
            val missingDetail = result.lacksDetail && NearCategory.entries.any { it.needsZ15 && result.rows[it].isNullOrEmpty() }
            if (missingDetail) Text(stringResource(Res.string.near_lacks_detail), style = MaterialTheme.typography.bodySmall, color = cs.tertiary)
            Text(stringResource(Res.string.near_note), style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant)
            TextButton(onClick = onAgain) { Text(stringResource(Res.string.near_again)) }
        }
    }
}

/** Pick mode (Mi plan "Elegir en el mapa"): a crosshair in the centre and "Elegir este sitio". */
@Composable
internal fun PickOverlay(center: Modifier, bar: Modifier, lat: Double, lon: Double, onCancel: () -> Unit, onPick: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    Canvas(center.size(48.dp)) {
        val c = Offset(size.width / 2, size.height / 2)
        for ((col, w) in listOf(cs.surface to 6f, cs.primary to 3f)) {
            drawLine(col, Offset(0f, c.y), Offset(size.width, c.y), w)
            drawLine(col, Offset(c.x, 0f), Offset(c.x, size.height), w)
        }
    }
    Card(
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = cs.surfaceContainer),
        modifier = bar.fillMaxWidth().widthIn(max = 520.dp).border(1.dp, cs.outlineVariant, RoundedCornerShape(16.dp)),
    ) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(stringResource(Res.string.pick_hint), style = MaterialTheme.typography.bodyMedium)
            Text(Coords.toDecimal(lat, lon), style = MaterialTheme.typography.titleSmall, fontFamily = FontFamily.Monospace)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TextButton(onClick = onCancel) { Text(stringResource(Res.string.cancel)) }
                Button(onClick = onPick) { Text(stringResource(Res.string.pick_here)) }
            }
        }
    }
}
