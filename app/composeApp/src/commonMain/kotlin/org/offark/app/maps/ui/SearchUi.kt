package org.offark.app.maps.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.stringResource
import org.offark.app.data.AppSettings
import org.offark.app.generated.resources.*
import org.offark.app.maps.mine.Leg
import org.offark.app.maps.mine.MyMap
import org.offark.app.maps.mine.PointType
import org.offark.app.maps.poi.PoiGroup
import org.offark.app.maps.search.HitSource
import org.offark.app.maps.search.MapSearch
import org.offark.app.maps.search.MapSearchIndex
import org.offark.app.maps.search.SearchHit
import org.offark.app.maps.search.SearchResult
import org.offark.app.maps.search.SearchStore

// ---------------------------------------------------------------------------
// Place search on the map (F4): field, results, index progress
// ---------------------------------------------------------------------------

/** Label of the kind of a result ("Farmacia", "Calle", "Pueblo"…). */
internal fun searchKindRes(h: SearchHit): StringResource = when (h.source) {
    HitSource.COORDS -> Res.string.msearch_coords
    HitSource.MINE -> typeRes(PointType.of(h.kind))
    HitSource.ADDRESS -> Res.string.msk_address
    HitSource.PLACE -> when (h.kind) {
        "country" -> Res.string.msk_country
        "region", "state", "province" -> Res.string.msk_region
        "city" -> Res.string.msk_city
        "town" -> Res.string.msk_town
        "village" -> Res.string.msk_village
        "hamlet", "isolated_dwelling" -> Res.string.msk_hamlet
        "locality" -> Res.string.msk_locality
        "suburb", "quarter", "macrohood", "borough" -> Res.string.msk_suburb
        "neighbourhood" -> Res.string.msk_neighbourhood
        else -> Res.string.msk_place
    }
    HitSource.ROAD -> when (h.kind) {
        "highway" -> Res.string.msk_highway
        "major_road" -> Res.string.msk_major_road
        "minor_road" -> Res.string.msk_minor_road
        "path" -> Res.string.msk_path
        "rail" -> Res.string.msk_rail
        else -> Res.string.msk_road
    }
    HitSource.WATER -> when (h.kind) {
        "river" -> Res.string.msk_river
        "stream", "ditch", "drain" -> Res.string.msk_stream
        "canal" -> Res.string.msk_canal
        else -> Res.string.msk_lake
    }
    HitSource.POI, HitSource.NEAR -> poiKindRes(h.kind)
}

private fun poiKindRes(kind: String): StringResource = when (kind) {
    "school" -> Res.string.msk_school
    "university", "college" -> Res.string.msk_university
    "kindergarten" -> Res.string.msk_kindergarten
    "bank" -> Res.string.msk_bank
    "atm" -> Res.string.msk_atm
    "restaurant", "fast_food" -> Res.string.msk_restaurant
    "cafe" -> Res.string.msk_cafe
    "bar", "pub" -> Res.string.msk_bar
    "hotel" -> Res.string.msk_hotel
    "park", "garden", "playground" -> Res.string.msk_park
    "station", "subway_entrance", "train_station" -> Res.string.msk_station
    "place_of_worship" -> Res.string.msk_place_of_worship
    "townhall" -> Res.string.msk_townhall
    "post_office" -> Res.string.msk_post_office
    "library" -> Res.string.msk_library
    "museum" -> Res.string.msk_museum
    "bakery" -> Res.string.msk_bakery
    "dentist" -> Res.string.msk_dentist
    "parking" -> Res.string.msk_parking
    "camp_site" -> Res.string.msk_camp_site
    "peak", "volcano" -> Res.string.msk_peak
    "cemetery" -> Res.string.msk_cemetery
    "veterinary" -> Res.string.msk_veterinary
    "toilets" -> Res.string.msk_toilets
    "sports_centre" -> Res.string.msk_sports_centre
    else -> kindRes(kind) // the useful places of M3; anything else is "Lugar"
}

private fun searchEmoji(h: SearchHit): String = when (h.source) {
    HitSource.COORDS -> "🎯"
    HitSource.MINE -> PointType.of(h.kind).emoji
    HitSource.ADDRESS -> "🏠"
    HitSource.PLACE -> when (h.kind) { "country" -> "🌍"; "region", "state", "province" -> "🗺️"; "city", "town" -> "🏙️"; else -> "🏘️" }
    HitSource.ROAD -> if (h.kind == "rail") "🚆" else if (h.kind == "path") "🥾" else "🛣️"
    HitSource.WATER -> "🌊"
    HitSource.POI, HitSource.NEAR -> PoiGroup.ofKind(h.kind)?.emoji ?: "📍"
}

/** Zoom to show a result at: a country whole, a town, a street, a door. */
internal fun searchZoom(h: SearchHit): Double = when (h.source) {
    HitSource.PLACE -> when (h.kind) {
        "country" -> 5.0
        "region", "state", "province" -> 7.0
        "city" -> 12.0
        "town", "village" -> 14.0
        else -> 15.0
    }
    HitSource.ROAD, HitSource.WATER -> 16.0
    else -> 17.0
}

@Composable
private fun ResultBadge(h: SearchHit, size: Dp = 36.dp) {
    if (h.source == HitSource.MINE) { TypeBadge(PointType.of(h.kind), size); return }
    if ((h.source == HitSource.POI || h.source == HitSource.NEAR) && PoiGroup.ofKind(h.kind) != null) { PoiBadge(PoiGroup.ofKind(h.kind), size); return }
    Box(
        Modifier.size(size).nightRed().clip(RoundedCornerShape(size * 0.24f)).background(MaterialTheme.colorScheme.secondaryContainer),
        contentAlignment = Alignment.Center,
    ) { Text(searchEmoji(h), fontSize = (size.value * 0.45f).sp) }
}

/**
 * The search panel at the top of the map. [query] survives closing it (state of the map screen).
 * [fromLat]/[fromLon]: distances are measured from there ([fromGps]: my position, else the map centre).
 */
@Composable
internal fun SearchPanel(
    modifier: Modifier, query: String, onQuery: (String) -> Unit,
    fromLat: Double, fromLon: Double, fromGps: Boolean,
    onClose: () -> Unit, onPick: (SearchHit) -> Unit,
) {
    val cs = MaterialTheme.colorScheme
    val lang = AppSettings.effectiveLanguage
    var result by remember { mutableStateOf<SearchResult?>(null) }
    var busy by remember { mutableStateOf(false) }
    val focus = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current
    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
    val indexing = MapSearchIndex.building.values.toList()
    val readyCount = indexing.size
    // Search after a short pause in typing; again when an index finishes.
    LaunchedEffect(query, readyCount) {
        if (query.trim().length < 2) { result = null; busy = false; return@LaunchedEffect }
        delay(250)
        busy = true
        MyMap.ensureLoaded()
        result = MapSearch.search(query, fromLat, fromLon, MyMap.points + MyMap.planPoints, lang)
        busy = false
    }
    Card(
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = cs.surfaceContainer),
        modifier = modifier.fillMaxWidth().widthIn(max = 560.dp).border(1.dp, cs.outlineVariant, RoundedCornerShape(16.dp)),
    ) {
        Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(
                    query, { onQuery(it.take(120)) },
                    placeholder = { Text(stringResource(Res.string.msearch_hint), maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    leadingIcon = { Icon(painterResource(Res.drawable.ic_search), null, modifier = Modifier.size(22.dp)) },
                    trailingIcon = if (query.isNotEmpty()) ({
                        Icon(
                            painterResource(Res.drawable.ic_close), stringResource(Res.string.msearch_clear),
                            modifier = Modifier.size(48.dp).clip(CircleShape).clickable { onQuery("") }.padding(12.dp),
                        )
                    }) else null,
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(onSearch = { keyboard?.hide() }),
                    modifier = Modifier.weight(1f).focusRequester(focus),
                )
                Spacer(Modifier.width(4.dp))
                Box(
                    Modifier.size(48.dp).clip(CircleShape).clickable(onClick = onClose),
                    contentAlignment = Alignment.Center,
                ) { Icon(painterResource(Res.drawable.ic_close), stringResource(Res.string.msearch_close), modifier = Modifier.size(24.dp)) }
            }
            indexing.forEach { b ->
                Text(
                    stringResource(Res.string.msearch_building, b.title.ifEmpty { stringResource(Res.string.msearch_building_world) }, (b.progress * 100).toInt()),
                    style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant,
                )
                LinearProgressIndicator(progress = { b.progress }, modifier = Modifier.fillMaxWidth())
            }
            if (indexing.isNotEmpty()) Text(stringResource(Res.string.msearch_building_note), style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant)
            val r = result
            when {
                query.trim().length < 2 -> {
                    Text(stringResource(Res.string.msearch_help), style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant)
                    Text(stringResource(Res.string.msearch_numbers), style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant)
                    if (!SearchStore.supported) Text(stringResource(Res.string.msearch_web), style = MaterialTheme.typography.bodySmall, color = cs.tertiary)
                }
                r == null || (busy && r.query != query.trim()) -> Row(verticalAlignment = Alignment.CenterVertically) {
                    CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp); Spacer(Modifier.width(8.dp))
                    Text(stringResource(Res.string.msearch_searching), style = MaterialTheme.typography.bodyMedium)
                }
                r.hits.isEmpty() -> {
                    Text(stringResource(Res.string.msearch_none), style = MaterialTheme.typography.bodyMedium)
                    Text(stringResource(Res.string.msearch_none_hint), style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant)
                }
                else -> {
                    r.numberMissing?.let { Text(stringResource(Res.string.msearch_number_missing, it), style = MaterialTheme.typography.bodySmall, color = cs.tertiary) }
                    Text(
                        stringResource(if (fromGps) Res.string.msearch_from_me else Res.string.msearch_from_center),
                        style = MaterialTheme.typography.labelMedium, color = cs.primary,
                    )
                    LazyColumn(Modifier.heightIn(max = 380.dp)) {
                        items(r.hits) { h ->
                            ResultRow(h, fromLat, fromLon) { keyboard?.hide(); onPick(h) }
                            HorizontalDivider(color = cs.outlineVariant.copy(alpha = 0.5f))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ResultRow(h: SearchHit, fromLat: Double, fromLon: Double, onClick: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    val kind = stringResource(searchKindRes(h))
    val title = when {
        h.source == HitSource.COORDS -> stringResource(Res.string.msearch_coords_go)
        h.name.isBlank() -> kind
        else -> h.name
    }
    val sub = buildList {
        if (h.source == HitSource.COORDS) add(h.name)
        else {
            if (h.name.isNotBlank()) add(kind)
            if (h.source == HitSource.MINE) add(stringResource(Res.string.msearch_mine))
            h.context?.let { add(it) }
        }
    }.joinToString("  ·  ")
    Row(
        Modifier.fillMaxWidth().heightIn(min = 56.dp).clip(RoundedCornerShape(8.dp)).clickable(onClick = onClick).padding(horizontal = 4.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        ResultBadge(h)
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
            if (sub.isNotEmpty()) Text(sub, style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        if (h.source != HitSource.COORDS) {
            Spacer(Modifier.width(8.dp))
            Text(legText(Leg.between(fromLat, fromLon, h.lat, h.lon)), style = MaterialTheme.typography.labelLarge, color = cs.primary)
        }
    }
}

/** Kind line of the card of a place chosen in the search ("Calle · Alcalá de Henares"). */
@Composable
internal fun searchCardLabel(h: SearchHit): String =
    (listOf(stringResource(searchKindRes(h))) + listOfNotNull(h.context)).joinToString("  ·  ")
