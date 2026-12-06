package org.offark.app.maps.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.stringResource
import org.offark.app.data.formatBytes
import org.offark.app.generated.resources.*
import org.offark.app.maps.INTERNAL_VOLUME
import org.offark.app.maps.MapSizes
import org.offark.app.maps.MapVolume
import org.offark.app.maps.Place
import org.offark.app.maps.PlaceKind
import org.offark.app.maps.PlaceList
import org.offark.app.maps.Places

/*
 * Shared pieces of the world list (owner feedback, 18 nov 2026), used by "Descargar mapa" (MapDownloadUi)
 * and "Preparar Mi kit" -> Mapas (KitPrepScreen): the place list, its size on the phone and the storage choice.
 */

@Composable
internal fun rememberPlaces(): PlaceList? = produceState<PlaceList?>(null) { value = runCatching { Places.load() }.getOrNull() }.value

/** "aprox. 3,9 GB": every size before the download is planned is approximate. */
@Composable
internal fun approxBytes(bytes: Long, lang: String): String = stringResource(Res.string.mapdl_approx, formatBytes(bytes, lang))

/** "Cabe" / "Quizá no cabe" / "No cabe aquí" for the volume chosen. */
@Composable
internal fun fitText(fit: MapSizes.Fit): String = stringResource(
    when (fit) {
        MapSizes.Fit.FITS -> Res.string.mapdl_fits
        MapSizes.Fit.MAYBE -> Res.string.mapdl_fits_maybe
        MapSizes.Fit.NO -> Res.string.mapdl_fits_not
    },
)

@Composable
internal fun placeSubtitle(p: Place, places: PlaceList, lang: String): String = when (p.kind) {
    PlaceKind.WORLD -> stringResource(Res.string.mapdl_kind_world)
    PlaceKind.CONTINENT -> stringResource(Res.string.mapdl_kind_continent)
    PlaceKind.COUNTRY -> stringResource(Res.string.mapdl_kind_country)
    PlaceKind.REGION -> places.parentOf(p)?.let { stringResource(Res.string.mapdl_kind_region, it.name(lang)) } ?: ""
    PlaceKind.CITY -> stringResource(Res.string.mapdl_kind_city, places.parentOf(p)?.name(lang).orEmpty()).trimEnd(' ', '·')
}

@Composable
internal fun lessDetailText(maxZoom: Int): String? = when {
    maxZoom >= 15 -> null
    maxZoom == 14 -> stringResource(Res.string.mapdl_less_detail_14)
    else -> stringResource(Res.string.mapdl_less_detail, maxZoom)
}

@Composable
internal fun PlaceSearchField(query: String, onQuery: (String) -> Unit) {
    val keyboard = LocalSoftwareKeyboardController.current
    OutlinedTextField(
        query, { onQuery(it.take(80)) },
        placeholder = { Text(stringResource(Res.string.mapdl_search_hint), maxLines = 1, overflow = TextOverflow.Ellipsis) },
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
        modifier = Modifier.fillMaxWidth(),
    )
}

/** Places to show: search results, or the nearest ones (then continents and the world) with nothing typed. */
internal fun PlaceList.shown(query: String, lat: Double?, lon: Double?): List<Place> = when {
    query.isNotBlank() -> search(query)
    lat != null && lon != null -> nearest(lat, lon)
    else -> continents + listOfNotNull(world)
}

/** "Memoria del móvil" / "Tarjeta SD" when a memory card is in; nothing when there is only the phone. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun VolumeChooser(volumes: List<MapVolume>, selected: String, lang: String, onSelect: (String) -> Unit) {
    if (volumes.size < 2) return
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(stringResource(Res.string.mapdl_where), style = MaterialTheme.typography.titleMedium)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            for (v in volumes) {
                val free = if (v.freeBytes >= 0) formatBytes(v.freeBytes, lang) else "?"
                FilterChip(
                    selected = v.id == selected, onClick = { onSelect(v.id) },
                    label = { Text(stringResource(if (v.id == INTERNAL_VOLUME) Res.string.mapdl_vol_phone else Res.string.mapdl_vol_card, free)) },
                    leadingIcon = { Icon(painterResource(if (v.removable) Res.drawable.ic_drive else Res.drawable.ic_phone), null, modifier = Modifier.size(18.dp)) },
                    modifier = Modifier.heightIn(min = 48.dp),
                )
            }
        }
        Text(stringResource(Res.string.mapdl_vol_note), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
