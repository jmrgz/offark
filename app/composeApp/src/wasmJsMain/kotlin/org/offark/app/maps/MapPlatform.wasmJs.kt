package org.offark.app.maps

import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import org.offark.app.data.DriveItem

/** Browser preview: no map engine (MapLibre Native is Android only). The UI shows an "Android only" card. */
actual object MapStore {
    actual val supported: Boolean = false
    actual suspend fun list(): List<MapZone> = emptyList()
    actual suspend fun listAway(): List<MapZone> = emptyList()
    actual suspend fun volumes(): List<MapVolume> = emptyList()
    actual suspend fun importFromDrive(item: DriveItem, volume: String, progress: (Float) -> Unit): ImportOutcome = ImportOutcome.Failed("web")
    actual suspend fun importFromFile(token: String, volume: String, progress: (Float) -> Unit): ImportOutcome = ImportOutcome.Failed("web")
    actual suspend fun installLocal(path: String, id: String, title: String, date: String, sha256: String?, volume: String): ImportOutcome = ImportOutcome.Failed("web")
    actual suspend fun delete(id: String) {}
    actual fun tileUrl(zone: MapZone): String = ""
    actual val builtinWorldUrl: String? = null
    actual suspend fun styleTemplate(flavor: MapFlavor): String? = null
    actual suspend fun freeBytes(): Long = 0
    actual suspend fun freeBytes(volume: String): Long = -1
}

@Composable
actual fun MapCanvas(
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
    modifier: Modifier,
    onPointDrag: (id: String, lat: Double, lon: Double, phase: Int) -> Boolean,
) {
    Box(modifier)
}

@Composable
actual fun rememberPmtilesPicker(onPicked: (token: String, name: String, size: Long) -> Unit): () -> Unit = {}
