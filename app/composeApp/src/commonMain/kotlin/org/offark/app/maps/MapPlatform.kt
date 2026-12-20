package org.offark.app.maps

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import org.offark.app.data.DriveItem

/**
 * Platform side of the offline map (docs/ARQUITECTURA.md "Mapas", docs/BACKLOG.md F1).
 * Android: MapLibre Native (BSD-2) reading PMTiles files from the app's private storage
 * (pmtiles://file://…), bundled style/glyphs/sprites (asset://), no network at all.
 * Browser preview: not available (the UI shows an "Android only" card).
 */
expect object MapStore {
    val supported: Boolean
    /** Installed zones on the volumes that are there now (entries whose file is missing or truncated are dropped). */
    suspend fun list(): List<MapZone>
    /** Zones kept on a memory card that is not in the phone now: kept in the index, never deleted. */
    suspend fun listAway(): List<MapZone>
    /** Where zones can go: the phone's own memory first, then each memory card that is in (app folder, no permission). */
    suspend fun volumes(): List<MapVolume>
    /** Copies a `pmtiles` item of the USB drive manifest to [volume] (free-space check, *.part + rename, SHA-256 if known). */
    suspend fun importFromDrive(item: DriveItem, volume: String, progress: (Float) -> Unit): ImportOutcome
    /** Same, from a file chosen with the system picker ([token] comes from [rememberPmtilesPicker]). */
    suspend fun importFromFile(token: String, volume: String, progress: (Float) -> Unit): ImportOutcome
    /**
     * Installs a PMTiles file already in the app's storage ([path], downloaded by the kit engine's direct map
     * download) on [volume]: checked like a copy, then moved (renamed on the same volume, copied + deleted
     * across volumes). [sha256] skips re-hashing.
     */
    suspend fun installLocal(path: String, id: String, title: String, date: String, sha256: String?, volume: String = INTERNAL_VOLUME): ImportOutcome
    suspend fun delete(id: String)
    /** URL of the zone for the style source (pmtiles://file://…). */
    fun tileUrl(zone: MapZone): String
    /**
     * Low-zoom world map bundled in the app (pmtiles://asset://…, z0–[BUILTIN_WORLD_MAXZOOM], see
     * tools/maps/make-world-lite.py), so the map is never empty; null where there is none.
     */
    val builtinWorldUrl: String?
    /** Style template of a flavour (bundled, see tools/maps/build-map-styles.mjs). */
    suspend fun styleTemplate(flavor: MapFlavor): String?
    /** Free space of the phone's own memory. */
    suspend fun freeBytes(): Long
    /** Free space of [volume] (-1 if it is not there). */
    suspend fun freeBytes(volume: String): Long
}

/** The phone's own memory (app private files): the default, and where every zone lived before volumes. */
const val INTERNAL_VOLUME = "internal"

/** A place for map zones: the phone's memory or a memory card ([removable], id "sd:<uuid>"). */
data class MapVolume(val id: String, val removable: Boolean, val freeBytes: Long)

/** Max zoom of the world map bundled in the app; beyond it, areas without an installed zone look empty. */
const val BUILTIN_WORLD_MAXZOOM = 5

/** Camera as reported by the map. */
data class MapCamera(val lat: Double, val lon: Double, val zoom: Double, val bearing: Double)

/** Commands from the Compose UI to the map view. */
class MapController {
    internal var exec: ((Cmd) -> Unit)? = null

    sealed interface Cmd {
        data class ZoomBy(val delta: Double) : Cmd
        data object ResetNorth : Cmd
        data class MoveTo(val lat: Double, val lon: Double, val zoom: Double?) : Cmd
        /** minLon, minLat, maxLon, maxLat */
        data class Fit(val bbox: List<Double>) : Cmd
    }

    fun zoomBy(d: Double) = exec?.invoke(Cmd.ZoomBy(d))
    fun resetNorth() = exec?.invoke(Cmd.ResetNorth)
    fun moveTo(lat: Double, lon: Double, zoom: Double? = null) = exec?.invoke(Cmd.MoveTo(lat, lon, zoom))
    fun fit(bbox: List<Double>) = exec?.invoke(Cmd.Fit(bbox))
}

/**
 * My points, routes, the recording and the "navigate" line (GeoJSON), plus how to draw the markers:
 * [night] = red-on-black markers (noche roja), [halo] = ring colour around them.
 */
data class MyLayersGeo(
    val points: String, val routes: String, val rec: String, val nav: String,
    val night: Boolean, val halo: String,
    /** "Lugares útiles" layers shown (PoiGroup keys, maps M3). */
    val poi: Set<String> = emptySet(),
    /** Relief (F5): contour lines and hillshade. */
    val relief: ReliefLayers = ReliefLayers(),
)

/**
 * Relief on the map (F5): the relief zones (most detailed first) the contour lines are made from, what is
 * switched on, and the colours of the flavour. The hillshade itself is in the style (MapStyle, ReliefStyle).
 */
data class ReliefLayers(
    val zones: List<ReliefZoneFile> = emptyList(),
    val contours: Boolean = false,
    val shade: Boolean = false,
    val colors: org.offark.app.maps.relief.ReliefColors = org.offark.app.maps.relief.ReliefColors.LIGHT,
)

/** A relief zone's file ([url] as MapStore.tileUrl), its install time (a new copy is reopened) and bbox. */
data class ReliefZoneFile(val url: String, val stamp: Long, val bbox: List<Double>)

/**
 * The map view. [style] is a complete style JSON (MapStyle.build); [meGeoJson] / [pinsGeoJson] update the
 * overlay sources without reloading the style. [onVisible] reports whether the screen is really shown
 * (started), so GPS can stop when the app goes to the background. [onTap]: a tap on one of my points
 * ("point", id), on a route ("route", id) or on empty map (null, null); a tap on a cluster zooms in.
 * [onPoiTap]: a tap on a useful place of the basemap (maps M3); my points win over places, places over routes.
 * [onPointDrag] (M2d): a long press on one of my points starts dragging it; phase [DRAG_START] (return false
 * to refuse: the long press then works as usual), [DRAG_MOVE], [DRAG_END] (save) or [DRAG_CANCEL].
 */
@Composable
expect fun MapCanvas(
    style: String,
    initial: MapCamera,
    controller: MapController,
    meGeoJson: String,
    pinsGeoJson: String,
    my: MyLayersGeo,
    onCamera: (MapCamera) -> Unit,
    onCameraIdle: (MapCamera) -> Unit,
    onLongPress: (lat: Double, lon: Double) -> Unit,
    onUserGesture: () -> Unit,
    onVisible: (Boolean) -> Unit,
    onTap: (kind: String?, id: String?) -> Unit,
    onPoiTap: (org.offark.app.maps.poi.PoiHit) -> Unit,
    modifier: Modifier = Modifier,
    onPointDrag: (id: String, lat: Double, lon: Double, phase: Int) -> Boolean = { _, _, _, _ -> false },
)

const val DRAG_START = 0
const val DRAG_MOVE = 1
const val DRAG_END = 2
const val DRAG_CANCEL = 3

/** Returns a function that opens the system file picker for a .pmtiles file; [onPicked] gets (token, name, size). */
@Composable
expect fun rememberPmtilesPicker(onPicked: (token: String, name: String, size: Long) -> Unit): () -> Unit
