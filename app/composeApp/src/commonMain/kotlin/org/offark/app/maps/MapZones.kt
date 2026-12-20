package org.offark.app.maps

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import org.offark.app.data.DriveItem
import org.offark.app.platform.KeyValueStore

/** A map zone copied to the phone (one PMTiles file in the app's private storage). */
@Serializable
data class MapZone(
    val id: String,
    val title: String,
    /** File name inside the app's maps folder. */
    val file: String,
    val size: Long,
    /** minLon, minLat, maxLon, maxLat (from the manifest or the PMTiles header). */
    val bbox: List<Double> = emptyList(),
    val minZoom: Int = 0,
    val maxZoom: Int = 0,
    /** Date of the OpenStreetMap data, if the drive said it ("2026-11-17"). */
    val date: String = "",
    /** When it was copied (epoch ms). */
    val installed: Long = 0,
    /** "usb" or "file". */
    val origin: String = "",
    val sha256: String? = null,
    val license: String = "ODbL-1.0",
    /** Where the file is: [INTERNAL_VOLUME] (also every entry written before memory cards) or "sd:<uuid>". */
    val volume: String = INTERNAL_VOLUME,
    /** [KIND_MAP] (vector tiles, the basemap) or [KIND_RELIEF] (elevation tiles: hillshade and contours, F5). */
    val kind: String = KIND_MAP,
) {
    val onCard: Boolean get() = volume != INTERNAL_VOLUME
    val isRelief: Boolean get() = kind == KIND_RELIEF
    val world: Boolean get() = MapMath.isWorld(bbox)
    private val area: Double get() = if (bbox.size == 4) (bbox[2] - bbox[0]) * (bbox[3] - bbox[1]) else 0.0

    companion object {
        const val KIND_MAP = "map"
        const val KIND_RELIEF = "relief"

        /** Kind of a zone from its PMTiles header: vector = map, PNG/WebP elevation = relief; null = neither. */
        fun kindOf(h: PmtilesHeader): String? = when {
            h.isVector -> KIND_MAP
            h.isRaster -> KIND_RELIEF
            else -> null
        }

        /** Zones in drawing order: world first, then larger before smaller (detail on top). */
        fun drawOrder(zs: List<MapZone>) = zs.sortedWith(compareByDescending<MapZone> { it.world }.thenByDescending { it.area })

        /** Relief zones, most detailed first: highest max zoom, then smallest area. */
        fun reliefOrder(zs: List<MapZone>) = zs.sortedWith(compareByDescending<MapZone> { it.maxZoom }.thenBy { it.area })

        /**
         * File of a zone installed at [installed] (ms): "mi-zona.i1796037840695.pmtiles", a new name for every copy.
         * MapLibre keeps what it read from a pmtiles URL for the whole process, so a new copy under the old name
         * showed the old tiles, or none, until the app restarted (tester feedback, 30 nov 2026: "Mi zona" downloaded
         * again did not show). [idFor] and [titleFor] drop the mark, so a shared copy keeps its id.
         */
        fun fileFor(id: String, installed: Long): String = "$id.i$installed.pmtiles"

        private fun baseName(fileName: String): String =
            fileName.substringAfterLast('/').substringBeforeLast('.').replace(installMark, "").replace(dateSuffix, "")

        /** Display name for a file without a manifest: "madrid-ciudad_2026-11-17.pmtiles" -> "Madrid ciudad". */
        fun titleFor(fileName: String): String =
            baseName(fileName).replace('_', ' ').replace('-', ' ')
                .trim().replaceFirstChar { it.uppercaseChar() }.ifEmpty { "Zona" }

        /**
         * Zone id from a file name: "Madrid ciudad.pmtiles" -> "madrid-ciudad". The date the builder appends
         * ("madrid-ciudad_2026-11-17.pmtiles") is dropped, so a newer copy of a zone replaces the old one
         * (same rule as builder/make-manifest.mjs mapName).
         */
        fun idFor(fileName: String): String {
            val base = baseName(fileName).lowercase()
            val s = buildString {
                for (c in base) append(if (c in 'a'..'z' || c in '0'..'9' || c == '_') c else '-')
            }.replace(Regex("-+"), "-").trim('-')
            return s.ifEmpty { "zona" }.take(60)
        }
    }
}

/** The zone index (maps/zones.json in the phone's memory, for zones on every volume). */
object MapIndex {
    private val json = kotlinx.serialization.json.Json { ignoreUnknownKeys = true; encodeDefaults = true }

    /** Index text -> zones; an older index (no `volume`) means everything is in the phone's memory. */
    fun decode(text: String): List<MapZone> = runCatching { json.decodeFromString<List<MapZone>>(text) }.getOrDefault(emptyList())

    fun encode(zs: List<MapZone>): String = json.encodeToString(zs)

    /** Zones on the volumes that are there ([mounted]) and zones on a card that is not (kept, never deleted). */
    fun split(zs: List<MapZone>, mounted: Set<String>): Pair<List<MapZone>, List<MapZone>> = zs.partition { it.volume in mounted }

    /**
     * [zone] replaces the entry with the same id (a newer copy, maybe on another volume); returns the new
     * index and the entries whose file must be deleted (the old copy when its file or volume differ).
     */
    fun replace(zs: List<MapZone>, zone: MapZone): Pair<List<MapZone>, List<MapZone>> {
        val old = zs.filter { it.id == zone.id && (it.volume != zone.volume || it.file != zone.file) }
        return (zs.filter { it.id != zone.id } + zone) to old
    }
}

private val dateSuffix = Regex("""[_-]\d{4}-\d{2}(-\d{2})?$""")
/** The install mark of [MapZone.fileFor]. */
private val installMark = Regex("""\.i\d{10,}$""")

sealed interface ImportOutcome {
    data class Done(val zone: MapZone) : ImportOutcome
    data class NoSpace(val needed: Long, val free: Long) : ImportOutcome
    data object HashMismatch : ImportOutcome
    /** Not a PMTiles v3 archive with vector tiles (map) or PNG/WebP elevation tiles (relief). */
    data object NotPmtiles : ImportOutcome
    data object Cancelled : ImportOutcome
    data class Failed(val reason: String) : ImportOutcome
}

/** One import in progress (progress 0..1). */
data class ImportJob(val key: String, val title: String, val size: Long, val progress: Float)

/**
 * App-wide state of the installed zones and of the copies in progress (they run in an app scope,
 * so leaving the screen does not stop them; "Cancel" does).
 */
object MapZones {
    /** Map zones (vector tiles). Relief zones (F5) are apart, in [relief]. */
    var zones by mutableStateOf<List<MapZone>>(emptyList()); private set
    /** Relief zones (elevation tiles for hillshade and contour lines, F5). */
    var relief by mutableStateOf<List<MapZone>>(emptyList()); private set
    var loaded by mutableStateOf(false); private set
    /** Bumped when the set of zones (or their visibility) changes: the map rebuilds its style. */
    var version by mutableIntStateOf(0); private set
    val imports = mutableStateMapOf<String, ImportJob>()
    /** Last finished import, for a message in the UI (key = import key). */
    var lastOutcome by mutableStateOf<Pair<String, ImportOutcome>?>(null)

    private const val KEY_HIDDEN = "map.hidden"
    var hidden by mutableStateOf(KeyValueStore.get(KEY_HIDDEN)?.split(',')?.filter { it.isNotBlank() }?.toSet() ?: emptySet()); private set

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val jobs = HashMap<String, Job>()

    val visible: List<MapZone> get() = MapZone.drawOrder(zones.filter { it.id !in hidden })

    /** Relief zones shown, most detailed first (the contour lines read the first one that has the tile). */
    val visibleRelief: List<MapZone> get() = MapZone.reliefOrder(relief.filter { it.id !in hidden })

    /** Zones on a memory card that is not in the phone now (shown as such, never deleted). */
    var away by mutableStateOf<List<MapZone>>(emptyList()); private set

    private const val KEY_VOLUME = "map.volume"
    /** Where new zones go (downloads and copies): [INTERNAL_VOLUME] by default, or a memory card. */
    var target by mutableStateOf(KeyValueStore.get(KEY_VOLUME) ?: INTERNAL_VOLUME); private set
    fun chooseTarget(volume: String) { target = volume; KeyValueStore.put(KEY_VOLUME, volume.takeIf { it != INTERNAL_VOLUME }) }

    /** [target] if that volume is there now, else the phone's memory. */
    suspend fun targetNow(): String = target.takeIf { t -> t == INTERNAL_VOLUME || MapStore.volumes().any { it.id == t } } ?: INTERNAL_VOLUME

    suspend fun reload() {
        org.offark.app.tools.SecureLocation.ensureLoaded() // the last camera, before the map opens
        val all = MapStore.list()
        zones = all.filterNot { it.isRelief }
        relief = all.filter { it.isRelief }
        away = MapStore.listAway()
        loaded = true
        version++
        // Place search (F4): index new or updated zones in the background, drop those of deleted ones.
        org.offark.app.maps.search.MapSearchIndex.sync(zones)
        org.offark.app.maps.route.Directions.sync(zones)
    }

    fun setHidden(id: String, hide: Boolean) {
        hidden = if (hide) hidden + id else hidden - id
        KeyValueStore.put(KEY_HIDDEN, hidden.joinToString(",").ifEmpty { null })
        version++
    }

    fun importFromDrive(item: DriveItem) = start("usb:" + item.path, item.displayTitle, item.size) { p -> MapStore.importFromDrive(item, targetNow(), p) }

    fun importFromFile(token: String, name: String, size: Long) = start("file:$token", name, size) { p -> MapStore.importFromFile(token, targetNow(), p) }

    fun cancel(key: String) { jobs[key]?.cancel() }

    fun delete(zone: MapZone) {
        scope.launch {
            MapStore.delete(zone.id)
            if (zone.id in hidden) setHidden(zone.id, false)
            reload()
        }
    }

    private fun start(key: String, title: String, size: Long, block: suspend ((Float) -> Unit) -> ImportOutcome) {
        if (imports.containsKey(key)) return
        imports[key] = ImportJob(key, title, size, 0f)
        lastOutcome = null
        jobs[key] = scope.launch {
            val r = try {
                block { p -> imports[key]?.let { if (p - it.progress >= 0.005f || p >= 1f) imports[key] = it.copy(progress = p) } }
            } catch (e: kotlinx.coroutines.CancellationException) {
                ImportOutcome.Cancelled
            } catch (e: Throwable) {
                ImportOutcome.Failed(e.message ?: e::class.simpleName.orEmpty())
            }
            imports.remove(key)
            jobs.remove(key)
            lastOutcome = key to r
            if (r is ImportOutcome.Done) reload()
        }
    }

    // ------------------------------------------------------------------ map preferences
    private const val KEY_GPS = "map.gps"

    /**
     * Last camera (lat, lon, zoom), restored when the map opens again. Encrypted since maps M2b
     * (SecureLocation, loaded at start-up and before the map shows).
     */
    fun savedCamera(): Triple<Double, Double, Double>? = org.offark.app.tools.SecureLocation.camera?.let { Triple(it.lat, it.lon, it.zoom) }

    fun saveCamera(lat: Double, lon: Double, zoom: Double) = org.offark.app.tools.SecureLocation.saveCamera(lat, lon, zoom)

    /**
     * "Borrar mis datos": Home's map preview (it shows the last map position). The camera itself is wiped
     * by SecureLocation.forget(). Installed zones are kept.
     */
    fun forgetPosition() { MapPreview.clear() }

    /** "Show my position" stays on between visits once the user turned it on (GPS runs only while the map is visible). */
    var gpsOn by mutableStateOf(KeyValueStore.get(KEY_GPS) == "1"); private set
    fun setGps(on: Boolean) { gpsOn = on; KeyValueStore.put(KEY_GPS, if (on) "1" else null) }
}
