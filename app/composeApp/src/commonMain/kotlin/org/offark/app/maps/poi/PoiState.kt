package org.offark.app.maps.poi

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.offark.app.maps.MapZone
import org.offark.app.maps.MapZones
import org.offark.app.platform.KeyValueStore

/** Opens an installed zone's tiles for reading places (Android: PMTiles in place; browser: none). */
expect object PoiFiles {
    val supported: Boolean
    fun open(zone: MapZone): PoiTiles?
}

/**
 * Which "Lugares útiles" layers are shown (not personal: plain preferences; off by default, so the
 * map stays as clean as before until the user asks for them).
 */
object MapPoi {
    private const val KEY = "map.poi"
    var shown by mutableStateOf(
        KeyValueStore.get(KEY)?.split(',')?.filter { PoiGroup.of(it) != null }?.toSet() ?: emptySet()
    ); private set

    fun toggle(g: PoiGroup) = set(g, g.key !in shown)

    fun set(g: PoiGroup, on: Boolean) {
        shown = if (on) shown + g.key else shown - g.key
        KeyValueStore.put(KEY, shown.joinToString(",").ifEmpty { null })
    }

    /** Result of the last "Lo más cercano" search (kept while the app runs, so going back keeps the list). */
    data class Nearest(val lat: Double, val lon: Double, val from: From, val rows: Map<NearCategory, List<PoiNear>>, val lacksDetail: Boolean, val noZone: Boolean)
    enum class From { GPS, LAST_FIX, MAP_CENTER }

    /** Searches the visible zones (runs off the main thread; reads only the tiles around the point). */
    suspend fun nearest(lat: Double, lon: Double, from: From, lang: String): Nearest = withContext(Dispatchers.Default) {
        val zones = MapZones.visible.filter { !it.world }.mapNotNull { PoiFiles.open(it) }
        val covering = zones.filter { it.bbox.size == 4 && lon >= it.bbox[0] && lon <= it.bbox[2] && lat >= it.bbox[1] && lat <= it.bbox[3] }
        val rows = PoiSearch.nearest(zones, lat, lon, NearCategory.entries, lang)
        Nearest(lat, lon, from, rows, PoiSearch.lacksDetail(zones, lat, lon), noZone = covering.isEmpty())
    }
}
