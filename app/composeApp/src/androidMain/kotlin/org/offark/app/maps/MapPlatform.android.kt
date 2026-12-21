package org.offark.app.maps

import android.content.Context
import android.net.Uri
import android.os.Environment
import android.os.StatFs
import android.os.storage.StorageManager
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import org.maplibre.android.MapLibre
import org.maplibre.android.ModuleProvider
import org.maplibre.android.camera.CameraPosition
import org.maplibre.android.camera.CameraUpdateFactory
import org.maplibre.android.geometry.LatLng
import org.maplibre.android.geometry.LatLngBounds
import org.maplibre.android.http.HttpRequest
import org.maplibre.android.http.HttpResponder
import org.maplibre.android.log.Logger
import org.maplibre.android.maps.MapLibreMap
import org.maplibre.android.maps.MapLibreMapOptions
import org.maplibre.android.maps.MapView
import org.maplibre.android.maps.Style
import org.maplibre.android.LibraryLoaderProvider
import org.maplibre.android.module.loader.LibraryLoaderProviderImpl
import org.maplibre.android.style.sources.GeoJsonSource
import org.offark.app.data.DriveItem
import org.offark.app.maps.mine.PointType
import org.offark.app.platform.AndroidPlatform
import org.offark.app.platform.UsbDrive
import java.io.File
import java.io.FileOutputStream
import java.io.InputStream
import java.security.MessageDigest
import kotlin.coroutines.coroutineContext

actual object MapStore {
    private val ctx: Context get() = AndroidPlatform.appContext
    /** The phone's own memory: the zone index and the zones on [INTERNAL_VOLUME]. */
    private val dir: File get() = File(ctx.filesDir, "maps").also { it.mkdirs() }
    private val index: File get() = File(dir, "zones.json")
    private const val SPACE_MARGIN = 50L * 1024 * 1024
    private val lock = Any()

    actual val supported: Boolean = true

    private fun readIndex(): List<MapZone> = synchronized(lock) {
        if (!index.isFile) emptyList() else MapIndex.decode(runCatching { index.readText() }.getOrDefault(""))
    }

    private fun writeIndex(zs: List<MapZone>) = synchronized(lock) {
        val tmp = File(dir, "zones.json.tmp")
        tmp.writeText(MapIndex.encode(zs))
        if (!tmp.renameTo(index)) { index.delete(); tmp.renameTo(index) }
    }

    /** [zone] into the index (same id replaced); the old copy's file goes if it was elsewhere. Call under [lock]. */
    private fun putInIndex(zone: MapZone) {
        val (zs, old) = MapIndex.replace(readIndex(), zone)
        for (o in old) fileOf(o)?.delete()
        writeIndex(zs)
    }

    // ------------------------------------------------------------------ volumes (owner feedback, 18 nov 2026)
    /**
     * Memory cards that are in: the app's own folder on each removable volume (getExternalFilesDirs: no
     * permission needed), id "sd:<volume uuid>" so a zone is found again when the same card comes back.
     */
    private fun cards(): List<Pair<String, File>> {
        val sm = ctx.getSystemService(StorageManager::class.java)
        val seen = HashSet<String>()
        return ctx.getExternalFilesDirs(null).filterNotNull().mapNotNull { d ->
            runCatching {
                if (!Environment.isExternalStorageRemovable(d) || Environment.getExternalStorageState(d) != Environment.MEDIA_MOUNTED) return@runCatching null
                var id = "sd:" + (sm.getStorageVolume(d)?.uuid ?: "card")
                while (!seen.add(id)) id += "+"
                id to d
            }.getOrNull()
        }
    }

    /** Folder of the zones of [volume], or null when that card is not in. */
    fun dirOf(volume: String): File? =
        if (volume == INTERNAL_VOLUME) dir else cards().firstOrNull { it.first == volume }?.second?.let { File(it, "maps").also { m -> m.mkdirs() } }

    /** Private staging folder of the direct download on [volume] (so the finished zone is only renamed). */
    fun stagingDirOf(volume: String): File? =
        (if (volume == INTERNAL_VOLUME) ctx.filesDir else cards().firstOrNull { it.first == volume }?.second)
            ?.let { File(it, "kit-maps").also { m -> m.mkdirs() } }

    private fun fileOf(z: MapZone): File? = dirOf(z.volume)?.let { File(it, z.file) }

    actual suspend fun volumes(): List<MapVolume> = withContext(Dispatchers.IO) {
        listOf(MapVolume(INTERNAL_VOLUME, false, freeBytes())) +
            cards().map { (id, d) -> MapVolume(id, true, runCatching { StatFs(d.absolutePath).availableBytes }.getOrDefault(-1L)) }
    }

    actual suspend fun freeBytes(volume: String): Long = withContext(Dispatchers.IO) {
        if (volume == INTERNAL_VOLUME) freeBytes()
        else dirOf(volume)?.let { runCatching { StatFs(it.absolutePath).availableBytes }.getOrNull() } ?: -1L
    }

    private var cleaned = false

    actual suspend fun list(): List<MapZone> = withContext(Dispatchers.IO) {
        val mounted = (listOf(INTERNAL_VOLUME to dir) + cards().map { (id, d) -> id to File(d, "maps") }).toMap()
        val zs = synchronized(lock) {
            val (here, _) = MapIndex.split(readIndex(), mounted.keys)
            // Housekeeping: map files no zone refers to (an older copy, an import cut by a crash) waste space.
            // *.part files only on the first call of the process, when no copy can be running. Only on the
            // volumes that are in; zones on a card that is out stay in the index.
            for ((v, d) in mounted) {
                val keep = here.filter { it.volume == v }.map { it.file }.toSet()
                d.listFiles()?.forEach { f ->
                    if ((f.name.endsWith(".pmtiles") && f.name !in keep) || (!cleaned && f.name.endsWith(".part"))) f.delete()
                }
            }
            cleaned = true
            here
        }
        zs.filter { z -> mounted[z.volume]?.let { File(it, z.file) }?.let { f -> f.isFile && f.length() == z.size } == true }
    }

    actual suspend fun listAway(): List<MapZone> = withContext(Dispatchers.IO) {
        val mounted = setOf(INTERNAL_VOLUME) + cards().map { it.first }
        MapIndex.split(readIndex(), mounted).second
    }

    actual suspend fun importFromDrive(item: DriveItem, volume: String, progress: (Float) -> Unit): ImportOutcome = withContext(Dispatchers.IO) {
        val input = UsbDrive.openDriveInput(item) ?: return@withContext ImportOutcome.Failed("not found")
        input.use {
            copy(
                it, item.size, item.sha256, MapZone.idFor(item.fileName), item.displayTitle, "usb", volume, progress,
                bbox = item.bbox.takeIf { b -> b.size == 4 }, minZoom = item.minzoom, maxZoom = item.maxzoom,
                date = item.date, license = item.license.ifBlank { null },
            )
        }
    }

    actual suspend fun importFromFile(token: String, volume: String, progress: (Float) -> Unit): ImportOutcome = withContext(Dispatchers.IO) {
        val uri = Uri.parse(token)
        val (name, size) = queryNameSize(uri)
        val input = runCatching { ctx.contentResolver.openInputStream(uri) }.getOrNull() ?: return@withContext ImportOutcome.Failed("not found")
        input.use {
            copy(it, size, null, MapZone.idFor(name), MapZone.titleFor(name), "file", volume, progress)
        }
    }

    actual suspend fun installLocal(path: String, id: String, title: String, date: String, sha256: String?, volume: String): ImportOutcome = withContext(Dispatchers.IO) {
        val src = File(path)
        if (!src.isFile) return@withContext ImportOutcome.Failed("not found")
        val destDir = dirOf(volume) ?: return@withContext ImportOutcome.Failed("volume")
        val head = ByteArray(PmtilesHeader.SIZE)
        val got = src.inputStream().use { i -> var k = 0; while (k < head.size) { val n = i.read(head, k, head.size - k); if (n < 0) break; k += n }; k }
        val h = (if (got == head.size) Pmtiles.parseHeader(head) else null) ?: return@withContext ImportOutcome.NotPmtiles
        val kind = MapZone.kindOf(h) ?: return@withContext ImportOutcome.NotPmtiles
        val hex = sha256 ?: run {
            val md = MessageDigest.getInstance("SHA-256")
            src.inputStream().use { i -> val buf = ByteArray(1024 * 1024); while (true) { coroutineContext.ensureActive(); val n = i.read(buf); if (n < 0) break; md.update(buf, 0, n) } }
            md.digest().joinToString("") { "%02x".format(it) }
        }
        val installed = System.currentTimeMillis()
        val file = MapZone.fileFor(id, installed)
        val dest = File(destDir, file)
        val zone = MapZone(
            id = id, title = title, file = file, size = src.length(), bbox = h.bbox, minZoom = h.minZoom, maxZoom = h.maxZoom,
            date = date, installed = installed, origin = "internet", sha256 = hex, volume = volume,
            kind = kind, license = defaultLicense(kind),
        )
        // Another volume (staging in the phone, zone to the card or back): copy to *.part first, outside the
        // lock (it may take minutes), then the same rename as on one volume. The source goes only at the end.
        val part = File(destDir, "$file.part")
        val sameVolume = src.parentFile?.let { sp -> runCatching { java.nio.file.Files.getFileStore(sp.toPath()) == java.nio.file.Files.getFileStore(destDir.toPath()) }.getOrDefault(false) } == true
        if (!sameVolume) {
            val free = freeBytes(volume)
            if (free >= 0 && src.length() + SPACE_MARGIN > free) return@withContext ImportOutcome.NoSpace(src.length() + SPACE_MARGIN, free)
            try {
                src.inputStream().use { input ->
                    FileOutputStream(part).use { out ->
                        val buf = ByteArray(1024 * 1024)
                        while (true) { coroutineContext.ensureActive(); val n = input.read(buf); if (n < 0) break; out.write(buf, 0, n) }
                        out.fd.sync()
                    }
                }
                if (part.length() != src.length()) { part.delete(); return@withContext ImportOutcome.Failed("copy") }
            } catch (e: Throwable) {
                part.delete(); throw e
            }
        }
        // Rename + index together (see copy()).
        synchronized(lock) {
            dest.delete()
            val moved = if (sameVolume) src.renameTo(dest) || runCatching { src.copyTo(dest, overwrite = true); true }.getOrDefault(false) else part.renameTo(dest)
            if (!moved) { dest.delete(); part.delete(); return@withContext ImportOutcome.Failed("move") }
            putInIndex(zone)
        }
        src.delete()
        ImportOutcome.Done(zone)
    }

    /** Licence of a zone whose source did not say it: OpenStreetMap for maps, Mapterhorn's sources for relief. */
    private fun defaultLicense(kind: String) = if (kind == MapZone.KIND_RELIEF) org.offark.app.maps.relief.ReliefData.LICENSE else "ODbL-1.0"

    private fun queryNameSize(uri: Uri): Pair<String, Long> = runCatching {
        ctx.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)?.use { c ->
            if (c.moveToFirst()) (c.getString(0) ?: "zona.pmtiles") to (if (c.isNull(1)) -1L else c.getLong(1)) else null
        }
    }.getOrNull() ?: ("zona.pmtiles" to -1L)

    /**
     * Streams [input] to maps/<id>.pmtiles.part, checking the PMTiles header in the first bytes (so a wrong
     * file fails at once, not after copying gigabytes), then size and SHA-256, then renames. Cancellable.
     */
    private suspend fun copy(
        input: InputStream, size: Long, sha256: String?, id: String, title: String, origin: String, volume: String,
        progress: (Float) -> Unit, bbox: List<Double>? = null, minZoom: Int = 0, maxZoom: Int = 0,
        date: String = "", license: String? = null,
    ): ImportOutcome {
        val destDir = dirOf(volume) ?: return ImportOutcome.Failed("volume")
        val free = freeBytes(volume)
        // An existing copy of the same zone is replaced only at the end, so it does not count as free space.
        if (size > 0 && size + SPACE_MARGIN > free) return ImportOutcome.NoSpace(size + SPACE_MARGIN, free)
        val installed = System.currentTimeMillis()
        val file = MapZone.fileFor(id, installed)
        val dest = File(destDir, file)
        val part = File(destDir, "$file.part")
        val md = MessageDigest.getInstance("SHA-256")
        val head = ByteArray(PmtilesHeader.SIZE)
        var headLen = 0
        var header: PmtilesHeader? = null
        try {
            var copied = 0L
            FileOutputStream(part).use { out ->
                if (size > 0) runCatching { ctx.getSystemService(StorageManager::class.java).allocateBytes(out.fd, size) }
                val buf = ByteArray(1024 * 1024)
                while (true) {
                    coroutineContext.ensureActive()
                    val n = input.read(buf)
                    if (n < 0) break
                    if (headLen < head.size) {
                        val k = minOf(n, head.size - headLen)
                        buf.copyInto(head, headLen, 0, k)
                        headLen += k
                        if (headLen == head.size) {
                            header = Pmtiles.parseHeader(head)
                            // A map (vector tiles) or a relief (PNG/WebP elevation tiles, F5); anything else stops at once.
                            if (header?.let { h -> MapZone.kindOf(h) } == null) { part.delete(); return ImportOutcome.NotPmtiles }
                        }
                    }
                    out.write(buf, 0, n)
                    md.update(buf, 0, n)
                    copied += n
                    if (size > 0) progress((copied.toFloat() / size).coerceAtMost(1f))
                }
                out.fd.sync()
            }
            val h = header ?: run { part.delete(); return ImportOutcome.NotPmtiles }
            val kind = MapZone.kindOf(h) ?: run { part.delete(); return ImportOutcome.NotPmtiles }
            if (size > 0 && copied != size) { part.delete(); return ImportOutcome.Failed("size $copied != $size") }
            val hex = md.digest().joinToString("") { "%02x".format(it) }
            if (sha256 != null && !hex.equals(sha256, true)) { part.delete(); return ImportOutcome.HashMismatch }
            val zone = MapZone(
                id = id, title = title, file = file, size = copied,
                bbox = bbox ?: h.bbox, minZoom = if (bbox != null && maxZoom > 0) minZoom else h.minZoom,
                maxZoom = if (maxZoom > 0) maxZoom else h.maxZoom, date = date,
                installed = installed, origin = origin, sha256 = hex, license = license ?: defaultLicense(kind), volume = volume,
                kind = kind,
            )
            // Rename + index update together, so the housekeeping in list() never sees the new file unindexed.
            synchronized(lock) {
                dest.delete()
                if (!part.renameTo(dest)) { part.delete(); return ImportOutcome.Failed("rename") }
                putInIndex(zone)
            }
            return ImportOutcome.Done(zone)
        } catch (e: Throwable) {
            part.delete()
            throw e
        }
    }

    actual suspend fun delete(id: String) = withContext(Dispatchers.IO) {
        synchronized(lock) {
            val zs = readIndex()
            zs.filter { it.id == id }.forEach { fileOf(it)?.delete() }
            writeIndex(zs.filter { it.id != id })
        }
    }

    actual fun tileUrl(zone: MapZone): String = "pmtiles://file://" + File(dirOf(zone.volume) ?: dir, zone.file).absolutePath

    // Read in place from the APK (MapLibre's asset source supports byte ranges; the file is stored
    // uncompressed, see noCompress in build.gradle.kts), so it costs no extra storage.
    actual val builtinWorldUrl: String? = "pmtiles://asset://maps/world.pmtiles"

    actual suspend fun styleTemplate(flavor: MapFlavor): String? = withContext(Dispatchers.IO) {
        runCatching { ctx.assets.open("maps/styles/${flavor.file}.json").use { String(it.readBytes(), Charsets.UTF_8) } }.getOrNull()
    }

    actual suspend fun freeBytes(): Long = UsbDrive.freeBytes()
}

/**
 * MapLibre set-up, once per process. The app has NO INTERNET permission and MapLibre must never try the
 * network: connectivity is forced to "offline" (also avoids ConnectivityManager, which needs
 * ACCESS_NETWORK_STATE) and the HTTP module is replaced by one that fails every request at once.
 * MapLibre Native has no telemetry.
 */
internal object MapLibreInit {
    private var done = false

    fun ensure(ctx: Context) {
        if (done) return
        MapLibre.setModuleProvider(OfflineModuleProvider)
        MapLibre.getInstance(ctx.applicationContext)
        MapLibre.setConnected(false)
        Logger.setVerbosity(Logger.WARN)
        done = true
    }
}

private object OfflineModuleProvider : ModuleProvider {
    override fun createHttpRequest(): HttpRequest = NoNetworkRequest()
    override fun createLibraryLoaderProvider(): LibraryLoaderProvider = LibraryLoaderProviderImpl()
}

private class NoNetworkRequest : HttpRequest {
    override fun executeRequest(
        httpRequest: HttpResponder, nativePtr: Long, resourceUrl: String, dataRange: String?,
        etag: String?, modified: String?, offlineUsage: Boolean,
    ) {
        httpRequest.handleFailure(HttpRequest.PERMANENT_ERROR, "OffArk is offline: no network requests")
    }

    override fun cancelRequest() {}
}

private fun CameraPosition.toCamera() = MapCamera(target?.latitude ?: 0.0, target?.longitude ?: 0.0, zoom, bearing)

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
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val cbCamera = rememberUpdatedState(onCamera)
    val cbIdle = rememberUpdatedState(onCameraIdle)
    val cbLong = rememberUpdatedState(onLongPress)
    val cbGesture = rememberUpdatedState(onUserGesture)
    val cbVisible = rememberUpdatedState(onVisible)
    val cbTap = rememberUpdatedState(onTap)
    val cbPoi = rememberUpdatedState(onPoiTap)
    val cbDrag = rememberUpdatedState(onPointDrag)
    val drag = remember { PointDrag() }
    val reliefNow = rememberUpdatedState(my.relief)

    val mapView = remember {
        MapLibreInit.ensure(context)
        val opts = MapLibreMapOptions.createFromAttributes(context)
            .compassEnabled(false).logoEnabled(false).attributionEnabled(false)
            .camera(CameraPosition.Builder().target(LatLng(initial.lat, initial.lon)).zoom(initial.zoom).bearing(initial.bearing).build())
            .maxZoomPreference(19.0)
            // TextureView instead of GLSurfaceView: a SurfaceView inside Compose stayed blank after a style
            // reload or a dialog over the map until the next gesture (owner feedback on the test phone).
            .textureMode(true)
        MapView(context, opts).apply {
            onCreate(null)
            // Battery: MapLibre only redraws when something changes; also cap animations at 30 fps.
            setMaximumFps(30)
        }
    }
    var map by remember { mutableStateOf<MapLibreMap?>(null) }
    var loadedStyle by remember { mutableStateOf<Style?>(null) }

    DisposableEffect(lifecycle, mapView) {
        var started = false
        var resumed = false
        fun sync(state: Lifecycle.State) {
            val s = state.isAtLeast(Lifecycle.State.STARTED)
            val r = state.isAtLeast(Lifecycle.State.RESUMED)
            if (s && !started) { mapView.onStart(); started = true }
            if (r && !resumed) { mapView.onResume(); resumed = true }
            if (!r && resumed) { mapView.onPause(); resumed = false }
            if (!s && started) { mapView.onStop(); started = false }
            cbVisible.value(s)
        }
        val observer = LifecycleEventObserver { _, _ -> sync(lifecycle.currentState) }
        lifecycle.addObserver(observer)
        sync(lifecycle.currentState)
        onDispose {
            lifecycle.removeObserver(observer)
            sync(Lifecycle.State.CREATED)
            cbVisible.value(false)
            drag.detach()
            mapView.onDestroy()
        }
    }

    LaunchedEffect(mapView) {
        mapView.getMapAsync { m ->
            m.uiSettings.isCompassEnabled = false
            m.uiSettings.isLogoEnabled = false
            m.uiSettings.isAttributionEnabled = false
            m.uiSettings.isRotateGesturesEnabled = true
            m.addOnCameraMoveListener { cbCamera.value(m.cameraPosition.toCamera()) }
            m.addOnCameraIdleListener { val c = m.cameraPosition.toCamera(); cbCamera.value(c); cbIdle.value(c) }
            m.addOnCameraMoveStartedListener { reason ->
                if (reason == MapLibreMap.OnCameraMoveStartedListener.REASON_API_GESTURE) cbGesture.value()
            }
            m.addOnMapLongClickListener { p -> if (!drag.swallowLongClick()) cbLong.value(p.latitude, p.longitude); true }
            drag.attach(mapView, m, context) { id, lat, lon, phase -> cbDrag.value(id, lat, lon, phase) }
            m.addOnMapClickListener { p ->
                val sp = m.projection.toScreenLocation(p)
                val r = 16f * context.resources.displayMetrics.density
                val box = android.graphics.RectF(sp.x - r, sp.y - r, sp.x + r, sp.y + r)
                val hit = runCatching { m.queryRenderedFeatures(box, MapStyle.LAYER_POINT, MapStyle.LAYER_CLUSTER) }.getOrNull().orEmpty()
                    // the nearest marker to the finger
                    .minByOrNull { f ->
                        val g = f.geometry() as? org.maplibre.geojson.Point
                        if (g == null) Float.MAX_VALUE else {
                            val q = m.projection.toScreenLocation(LatLng(g.latitude(), g.longitude()))
                            (q.x - sp.x) * (q.x - sp.x) + (q.y - sp.y) * (q.y - sp.y)
                        }
                    }
                if (hit != null && hit.hasProperty("point_count")) {
                    val g = hit.geometry() as? org.maplibre.geojson.Point
                    if (g != null) m.animateCamera(CameraUpdateFactory.newLatLngZoom(LatLng(g.latitude(), g.longitude()), m.cameraPosition.zoom + 2), 300)
                    return@addOnMapClickListener true
                }
                if (hit != null) { cbTap.value("point", hit.getStringProperty("id")); return@addOnMapClickListener true }
                // Useful places (maps M3): the layers are cloned once per zone ("<zone>:offark-poi-<group>").
                val poiIds = m.style?.layers?.map { it.id }?.filter { it.contains(":" + MapStyle.POI_LAYER_PREFIX) }.orEmpty()
                val poi = if (poiIds.isEmpty()) null else runCatching { m.queryRenderedFeatures(box, *poiIds.toTypedArray()) }.getOrNull().orEmpty()
                    .filter { it.geometry() is org.maplibre.geojson.Point }
                    .minByOrNull { f ->
                        val g = f.geometry() as org.maplibre.geojson.Point
                        val q = m.projection.toScreenLocation(LatLng(g.latitude(), g.longitude()))
                        (q.x - sp.x) * (q.x - sp.x) + (q.y - sp.y) * (q.y - sp.y)
                    }
                if (poi != null) {
                    val g = poi.geometry() as org.maplibre.geojson.Point
                    fun prop(k: String) = if (poi.hasProperty(k)) runCatching { poi.getStringProperty(k) }.getOrNull()?.takeIf { it.isNotBlank() } else null
                    val lang = org.offark.app.data.AppSettings.effectiveLanguage
                    val kind = prop("kind")
                    if (kind != null) {
                        cbPoi.value(org.offark.app.maps.poi.PoiHit(kind, prop("name:$lang") ?: prop("name"), g.latitude(), g.longitude()))
                        return@addOnMapClickListener true
                    }
                }
                val route = runCatching { m.queryRenderedFeatures(box, MapStyle.LAYER_ROUTE) }.getOrNull()?.firstOrNull()
                if (route != null) { cbTap.value("route", route.getStringProperty("id")); return@addOnMapClickListener true }
                cbTap.value(null, null)
                false
            }
            map = m
        }
    }

    LaunchedEffect(map, style) {
        val m = map ?: return@LaunchedEffect
        loadedStyle = null
        m.setStyle(Style.Builder().fromJson(style)) { s ->
            MarkerIcons.addTo(s, context, my.night, my.halo)
            PoiIcons.addTo(s, context, my.night, my.halo)
            // Contour lines (F5): a source made on the phone, added under the anchors the style left.
            val r = reliefNow.value
            org.offark.app.maps.relief.ReliefContours.addTo(
                s, r.zones.map { z -> org.offark.app.maps.relief.ReliefContours.Zone(z.url.removePrefix("pmtiles://file://"), z.stamp, z.bbox) },
                r.colors, r.contours,
            )
            loadedStyle = s
            m.triggerRepaint()
        }
    }
    LaunchedEffect(loadedStyle, my.night, my.halo) { loadedStyle?.let { MarkerIcons.addTo(it, context, my.night, my.halo); PoiIcons.addTo(it, context, my.night, my.halo) } }
    // "Lugares útiles": switch the per-zone copies of each group's layer on/off without reloading the style.
    LaunchedEffect(loadedStyle, my.poi) {
        val s = loadedStyle ?: return@LaunchedEffect
        for (l in s.layers) {
            val key = l.id.substringAfter(":" + MapStyle.POI_LAYER_PREFIX, "").takeIf { it.isNotEmpty() } ?: continue
            l.setProperties(org.maplibre.android.style.layers.PropertyFactory.visibility(
                if (key in my.poi) org.maplibre.android.style.layers.Property.VISIBLE else org.maplibre.android.style.layers.Property.NONE,
            ))
        }
    }
    // Relief (F5): contour lines and hillshade on/off without reloading the style.
    LaunchedEffect(loadedStyle, my.relief.contours) { loadedStyle?.let { org.offark.app.maps.relief.ReliefContours.setVisible(it, my.relief.contours); map?.triggerRepaint() } }
    LaunchedEffect(loadedStyle, my.relief.shade) { loadedStyle?.let { org.offark.app.maps.relief.ReliefContours.setShade(it, my.relief.shade); map?.triggerRepaint() } }
    LaunchedEffect(loadedStyle, my.points) { loadedStyle?.getSourceAs<GeoJsonSource>(MapStyle.SOURCE_MY_POINTS)?.setGeoJson(my.points); map?.triggerRepaint() }
    LaunchedEffect(loadedStyle, my.routes) { loadedStyle?.getSourceAs<GeoJsonSource>(MapStyle.SOURCE_MY_ROUTES)?.setGeoJson(my.routes); map?.triggerRepaint() }
    LaunchedEffect(loadedStyle, my.rec) { loadedStyle?.getSourceAs<GeoJsonSource>(MapStyle.SOURCE_REC)?.setGeoJson(my.rec); map?.triggerRepaint() }
    LaunchedEffect(loadedStyle, my.nav) { loadedStyle?.getSourceAs<GeoJsonSource>(MapStyle.SOURCE_NAV)?.setGeoJson(my.nav); map?.triggerRepaint() }
    LaunchedEffect(loadedStyle, meGeoJson) {
        loadedStyle?.getSourceAs<GeoJsonSource>(MapStyle.SOURCE_ME)?.setGeoJson(meGeoJson)
    }
    LaunchedEffect(loadedStyle, pinsGeoJson) {
        loadedStyle?.getSourceAs<GeoJsonSource>(MapStyle.SOURCE_PINS)?.setGeoJson(pinsGeoJson)
    }

    controller.exec = exec@{ cmd ->
        val m = map ?: return@exec
        when (cmd) {
            is MapController.Cmd.ZoomBy -> m.animateCamera(CameraUpdateFactory.zoomBy(cmd.delta), 250)
            MapController.Cmd.ResetNorth -> m.animateCamera(CameraUpdateFactory.bearingTo(0.0), 300)
            is MapController.Cmd.MoveTo -> m.animateCamera(
                if (cmd.zoom != null) CameraUpdateFactory.newLatLngZoom(LatLng(cmd.lat, cmd.lon), cmd.zoom)
                else CameraUpdateFactory.newLatLng(LatLng(cmd.lat, cmd.lon)), 400,
            )
            is MapController.Cmd.Fit -> if (cmd.bbox.size == 4) {
                val b = LatLngBounds.from(cmd.bbox[3].coerceIn(-85.0, 85.0), cmd.bbox[2], cmd.bbox[1].coerceIn(-85.0, 85.0), cmd.bbox[0])
                runCatching { m.animateCamera(CameraUpdateFactory.newLatLngBounds(b, 40), 400) }
            }
        }
    }

    AndroidView(factory = { mapView }, modifier = modifier)
}

@Composable
actual fun rememberPmtilesPicker(onPicked: (token: String, name: String, size: Long) -> Unit): () -> Unit {
    val cb = rememberUpdatedState(onPicked)
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            val cr = AndroidPlatform.appContext.contentResolver
            val (name, size) = runCatching {
                cr.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)?.use { c ->
                    if (c.moveToFirst()) (c.getString(0) ?: "zona.pmtiles") to (if (c.isNull(1)) -1L else c.getLong(1)) else null
                }
            }.getOrNull() ?: ("zona.pmtiles" to -1L)
            cb.value(uri.toString(), name, size)
        }
    }
    // .pmtiles has no registered MIME type: offer every file; the header is checked before copying.
    return { runCatching { launcher.launch(arrayOf("*/*")) } }
}

/**
 * Marker images of my points: a disc in the type's colour with a ring and the type's emoji
 * (system emoji font, drawn once per style load). Noche roja: the whole marker is turned into
 * shades of red by luminance, like the night map style, so nothing white or blue lights the screen.
 */
private object MarkerIcons {
    private val cache = HashMap<String, android.graphics.Bitmap>()

    fun addTo(style: Style, ctx: Context, night: Boolean, halo: String) {
        val density = ctx.resources.displayMetrics.density
        for (t in PointType.entries) {
            val key = "${t.key}|$night|$halo|$density"
            val bmp = cache.getOrPut(key) { draw(t.emoji, t.color, density, night, halo) }
            style.addImage(MapStyle.ICON_PREFIX + t.key, bmp)
        }
        // Tablón notices (F11): a rounded square (my points are discs) in the category colour.
        for (c in org.offark.app.mesh.BoardCategory.entries) {
            val type = org.offark.app.maps.mine.MyMapGeo.BOARD_TYPE + c.key
            val bmp = cache.getOrPut("$type|$night|$halo|$density") { draw(c.emoji, c.color, density, night, halo, square = true) }
            style.addImage(MapStyle.ICON_PREFIX + type, bmp)
        }
    }

    private fun draw(emoji: String, color: String, density: Float, night: Boolean, halo: String, square: Boolean = false): android.graphics.Bitmap {
        val size = (34 * density).toInt()
        val bmp = android.graphics.Bitmap.createBitmap(size, size, android.graphics.Bitmap.Config.ARGB_8888)
        val c = android.graphics.Canvas(bmp)
        val p = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)
        val cx = size / 2f
        val ring = 2.5f * density
        fun shape(inset: Float) {
            if (square) { val r = 8f * density; c.drawRoundRect(inset, inset, size - inset, size - inset, r, r, p) }
            else c.drawCircle(cx, cx, cx - inset, p)
        }
        p.color = android.graphics.Color.parseColor(halo)
        shape(0.5f)
        p.color = android.graphics.Color.parseColor(color)
        shape(ring)
        // A lighter inner disc so dark emoji stay visible on dark colours.
        p.color = android.graphics.Color.argb(235, 255, 255, 255)
        shape(ring + 3.2f * density)
        val tp = android.text.TextPaint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply { textSize = 15.5f * density; textAlign = android.graphics.Paint.Align.CENTER }
        val fm = tp.fontMetrics
        c.drawText(emoji, cx, cx - (fm.ascent + fm.descent) / 2f, tp)
        if (!night) return bmp
        val out = android.graphics.Bitmap.createBitmap(size, size, android.graphics.Bitmap.Config.ARGB_8888)
        val red = android.graphics.ColorMatrix(floatArrayOf(
            0.35f, 0.65f, 0.15f, 0f, 10f,
            0f, 0f, 0f, 0f, 0f,
            0f, 0f, 0f, 0f, 0f,
            0f, 0f, 0f, 1f, 0f,
        ))
        android.graphics.Canvas(out).drawBitmap(bmp, 0f, 0f, android.graphics.Paint().apply { colorFilter = android.graphics.ColorMatrixColorFilter(red) })
        bmp.recycle()
        return out
    }
}

/**
 * Icons of the "Lugares útiles" layers (maps M3): a rounded square (my points are discs) in the group's
 * colour with its emoji. Noche roja: the same red-luminance matrix as my points.
 */
private object PoiIcons {
    private val cache = HashMap<String, android.graphics.Bitmap>()

    fun addTo(style: Style, ctx: Context, night: Boolean, halo: String) {
        val density = ctx.resources.displayMetrics.density
        for (g in org.offark.app.maps.poi.PoiGroup.entries) {
            val bmp = cache.getOrPut("${g.key}|$night|$halo|$density") { draw(g, density, night, halo) }
            style.addImage(MapStyle.POI_LAYER_PREFIX + g.key, bmp)
        }
    }

    private fun draw(g: org.offark.app.maps.poi.PoiGroup, density: Float, night: Boolean, halo: String): android.graphics.Bitmap {
        val size = (30 * density).toInt()
        val bmp = android.graphics.Bitmap.createBitmap(size, size, android.graphics.Bitmap.Config.ARGB_8888)
        val c = android.graphics.Canvas(bmp)
        val p = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)
        val r = 7f * density
        p.color = android.graphics.Color.parseColor(halo)
        c.drawRoundRect(0.5f, 0.5f, size - 0.5f, size - 0.5f, r, r, p)
        val ring = 2.2f * density
        p.color = android.graphics.Color.parseColor(g.color)
        c.drawRoundRect(ring, ring, size - ring, size - ring, r - 1.5f, r - 1.5f, p)
        val inner = ring + 2.6f * density
        p.color = android.graphics.Color.argb(235, 255, 255, 255)
        c.drawRoundRect(inner, inner, size - inner, size - inner, r - 3f, r - 3f, p)
        val tp = android.text.TextPaint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply { textSize = 14f * density; textAlign = android.graphics.Paint.Align.CENTER }
        val fm = tp.fontMetrics
        c.drawText(g.emoji, size / 2f, size / 2f - (fm.ascent + fm.descent) / 2f, tp)
        if (!night) return bmp
        val out = android.graphics.Bitmap.createBitmap(size, size, android.graphics.Bitmap.Config.ARGB_8888)
        val red = android.graphics.ColorMatrix(floatArrayOf(
            0.35f, 0.65f, 0.15f, 0f, 10f,
            0f, 0f, 0f, 0f, 0f,
            0f, 0f, 0f, 0f, 0f,
            0f, 0f, 0f, 1f, 0f,
        ))
        android.graphics.Canvas(out).drawBitmap(bmp, 0f, 0f, android.graphics.Paint().apply { colorFilter = android.graphics.ColorMatrixColorFilter(red) })
        bmp.recycle()
        return out
    }
}

/**
 * Dragging one of my points (maps M2d): a long press on a point (shorter than the map's own long press, which is
 * then swallowed) lifts it; the map stops panning, the point follows the finger keeping the distance it had to it,
 * and lifting the finger drops it. A small vibration says it is lifted.
 */
private class PointDrag {
    private var downX = 0f
    private var downY = 0f
    private var offX = 0f
    private var offY = 0f
    private var candidate: String? = null
    private var dragging: String? = null
    private var swallowUntil = 0L
    private var lastMove = 0L
    private val handler = android.os.Handler(android.os.Looper.getMainLooper())
    private var pending: Runnable? = null

    fun swallowLongClick(): Boolean = dragging != null || android.os.SystemClock.uptimeMillis() < swallowUntil

    /** The map is going away: no delayed start may run on it. */
    fun detach() { pending?.let { handler.removeCallbacks(it) }; pending = null; candidate = null; dragging = null }

    @android.annotation.SuppressLint("ClickableViewAccessibility")
    fun attach(view: MapView, m: MapLibreMap, ctx: android.content.Context, cb: (String, Double, Double, Int) -> Boolean) {
        val slop = android.view.ViewConfiguration.get(ctx).scaledTouchSlop
        val r = 18f * ctx.resources.displayMetrics.density
        fun at(x: Float, y: Float): LatLng = m.projection.fromScreenLocation(android.graphics.PointF(x + offX, y + offY))
        fun cancelPending() { pending?.let { handler.removeCallbacks(it) }; pending = null; candidate = null }
        view.setOnTouchListener { v, e ->
            when (e.actionMasked) {
                android.view.MotionEvent.ACTION_DOWN -> {
                    cancelPending()
                    downX = e.x; downY = e.y
                    val box = android.graphics.RectF(e.x - r, e.y - r, e.x + r, e.y + r)
                    val hit = runCatching { m.queryRenderedFeatures(box, MapStyle.LAYER_POINT) }.getOrNull().orEmpty()
                        .filter { it.geometry() is org.maplibre.geojson.Point && it.hasProperty("id") && !it.hasProperty("point_count") }
                        .minByOrNull { f ->
                            val g = f.geometry() as org.maplibre.geojson.Point
                            val q = m.projection.toScreenLocation(LatLng(g.latitude(), g.longitude()))
                            (q.x - e.x) * (q.x - e.x) + (q.y - e.y) * (q.y - e.y)
                        }
                    if (hit != null) {
                        // The event is recycled once handled: keep what the delayed start needs
                        val downTime = e.downTime
                        val g = hit.geometry() as org.maplibre.geojson.Point
                        val q = m.projection.toScreenLocation(LatLng(g.latitude(), g.longitude()))
                        offX = q.x - e.x; offY = q.y - e.y
                        val id = runCatching { hit.getStringProperty("id") }.getOrNull()
                        candidate = id
                        if (id != null) {
                            val run = Runnable {
                                pending = null
                                if (candidate == id && cb(id, g.latitude(), g.longitude(), DRAG_START)) {
                                    dragging = id
                                    m.uiSettings.isScrollGesturesEnabled = false
                                    v.performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS)
                                    // The map must forget this touch, or it pans or opens "new point here" too
                                    val c = android.view.MotionEvent.obtain(downTime, android.os.SystemClock.uptimeMillis(), android.view.MotionEvent.ACTION_CANCEL, downX, downY, 0)
                                    view.onTouchEvent(c); c.recycle()
                                }
                            }
                            pending = run
                            handler.postDelayed(run, (android.view.ViewConfiguration.getLongPressTimeout() * 0.8).toLong())
                        }
                    }
                    false
                }
                android.view.MotionEvent.ACTION_MOVE -> {
                    val id = dragging
                    if (id != null) {
                        val now = android.os.SystemClock.uptimeMillis()
                        if (now - lastMove >= 33) { lastMove = now; val p = at(e.x, e.y); cb(id, p.latitude, p.longitude, DRAG_MOVE) }
                        true
                    } else {
                        if (pending != null && (kotlin.math.abs(e.x - downX) > slop || kotlin.math.abs(e.y - downY) > slop)) cancelPending()
                        false
                    }
                }
                android.view.MotionEvent.ACTION_POINTER_DOWN -> {
                    cancelPending()
                    dragging?.let { id -> val p = at(e.x, e.y); cb(id, p.latitude, p.longitude, DRAG_CANCEL); end(m) }
                    false
                }
                android.view.MotionEvent.ACTION_UP, android.view.MotionEvent.ACTION_CANCEL -> {
                    cancelPending()
                    val id = dragging
                    if (id != null) {
                        val p = at(e.x, e.y)
                        cb(id, p.latitude, p.longitude, if (e.actionMasked == android.view.MotionEvent.ACTION_UP) DRAG_END else DRAG_CANCEL)
                        end(m)
                        true
                    } else false
                }
                else -> dragging != null
            }
        }
    }

    private fun end(m: MapLibreMap) {
        dragging = null
        swallowUntil = android.os.SystemClock.uptimeMillis() + 300
        m.uiSettings.isScrollGesturesEnabled = true
    }
}