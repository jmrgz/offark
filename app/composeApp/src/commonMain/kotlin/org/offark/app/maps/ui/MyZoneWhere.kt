package org.offark.app.maps.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.filterIsInstance
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.stringResource
import org.offark.app.data.AppSettings
import org.offark.app.generated.resources.*
import org.offark.app.platform.formatDateTime
import org.offark.app.tools.algo.Coords
import org.offark.app.tools.Device
import org.offark.app.tools.GpsEvent
import org.offark.app.tools.LocationPermission
import org.offark.app.tools.ToolsData
import org.offark.app.tools.rememberLocationPermissionRequest

/*
 * Where "Mi zona actual" is, said plainly (tester feedback, 1 dec 2026): with the GPS off the zone was centred on
 * an old position or on where the Map was left, unsaid, and the person found nothing when zooming on their area.
 * Now: the place in words and coordinates, where that point comes from, and a way to find the position now.
 */

/** Where the centre of "Mi zona actual" comes from. */
enum class MyZoneFrom { GPS, MAP, POINT }

/** A GPS position older than this may not be where the person is now. */
private const val FRESH_MS = 60L * 60 * 1000

/** How long to wait for a GPS fix (a cold start indoors can take a while). */
private const val SEARCH_MS = 90_000L

private enum class Find { IDLE, SEARCHING, OFF, NO_SIGNAL, DENIED }

/**
 * The lines under "Mi zona actual": "Alrededor de Madrid, España · 40.417, -3.704", where that point comes from,
 * and, when it may not be where the person is ([from] not a fresh GPS fix, or no point at all), "Buscar mi
 * posición ahora". A fix found is saved as the last position, so the callers' centre follows it.
 */
@Composable
internal fun MyZoneWhere(lat: Double?, lon: Double?, from: MyZoneFrom?, fixTime: Long?, modifier: Modifier = Modifier) {
    val lang = AppSettings.effectiveLanguage
    val cs = MaterialTheme.colorScheme
    val places = rememberPlaces()
    Column(modifier, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        if (lat != null && lon != null) {
            val where = places?.label(lat, lon, lang)
            val coords = Coords.toDecimal(lat, lon, 3)
            Text(
                stringResource(Res.string.myzone_around, where?.let { "$it · $coords" } ?: coords),
                style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold,
            )
            Text(
                when (from) {
                    MyZoneFrom.GPS -> stringResource(Res.string.myzone_from_gps, fixTime?.let { formatDateTime(it, lang) } ?: "")
                    MyZoneFrom.MAP, null -> stringResource(Res.string.myzone_from_map)
                    MyZoneFrom.POINT -> stringResource(Res.string.myzone_from_point)
                },
                style = MaterialTheme.typography.bodyMedium, color = cs.onSurfaceVariant,
            )
        }
        // A point chosen on the Map is what the person asked for; anything else may not be where they are now.
        val stale = from != MyZoneFrom.POINT && (lat == null || from != MyZoneFrom.GPS || fixTime == null || org.offark.app.platform.nowMillis() - fixTime > FRESH_MS)
        if (stale && Device.hasGps()) FindPosition(known = lat != null)
    }
}

@Composable
private fun FindPosition(known: Boolean) {
    val cs = MaterialTheme.colorScheme
    val scope = rememberCoroutineScope()
    var find by remember { mutableStateOf(Find.IDLE) }
    var job by remember { mutableStateOf<Job?>(null) }
    fun search() {
        if (!Device.gpsEnabled()) { find = Find.OFF; return }
        find = Find.SEARCHING
        job?.cancel()
        job = scope.launch {
            val fix = withTimeoutOrNull(SEARCH_MS) { Device.gps().filterIsInstance<GpsEvent.Fix>().first().fix }
            if (fix != null) { ToolsData.saveFix(fix); find = Find.IDLE } else find = Find.NO_SIGNAL
        }
    }
    val request = rememberLocationPermissionRequest { p -> if (p == LocationPermission.NONE) find = Find.DENIED else search() }
    val start = { if (Device.locationPermission() == LocationPermission.NONE) request() else search() }

    val note = when (find) {
        Find.IDLE -> if (known) Res.string.myzone_old else Res.string.myzone_unknown
        Find.SEARCHING -> Res.string.myzone_searching
        Find.OFF -> Res.string.myzone_gps_off
        Find.NO_SIGNAL -> Res.string.myzone_no_signal
        Find.DENIED -> Res.string.myzone_denied
    }
    Text(
        stringResource(note), style = MaterialTheme.typography.bodyMedium,
        color = if (find == Find.IDLE || find == Find.SEARCHING) cs.onSurfaceVariant else cs.error,
    )
    when (find) {
        Find.SEARCHING -> Row(verticalAlignment = Alignment.CenterVertically) {
            CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
        }
        Find.OFF -> {
            OutlinedButton(onClick = { Device.openLocationSettings() }, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                Text(stringResource(Res.string.myzone_gps_on))
            }
            FindButton(onClick = start)
        }
        else -> FindButton(onClick = start)
    }
}

@Composable
private fun FindButton(onClick: () -> Unit) {
    OutlinedButton(onClick = onClick, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
        Icon(painterResource(Res.drawable.ic_pin), null, Modifier.size(18.dp))
        Spacer(Modifier.width(8.dp))
        Text(stringResource(Res.string.myzone_find))
    }
}
