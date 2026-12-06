package org.offark.app.tools

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import org.offark.app.maps.mine.SecretDocs
import org.offark.app.maps.mine.SecurePlanDocs
import org.offark.app.platform.KeyValueStore

/** Last map camera (lat, lon, zoom). */
data class SavedCamera(val lat: Double, val lon: Double, val zoom: Double)

/** Plain preferences, only to migrate (and wipe) the old unencrypted keys. Swappable for tests. */
internal interface PlainKeys {
    fun get(key: String): String?
    fun put(key: String, value: String?)
}

internal object KeyValuePlainKeys : PlainKeys {
    override fun get(key: String) = KeyValueStore.get(key)
    override fun put(key: String, value: String?) = KeyValueStore.put(key, value)
}

/**
 * Where the user was (last GPS fix), where the map was last looking (maps M2b), the return point
 * ("volver al punto", also set from the map and from a received position) and the compass's manual
 * place (maps M3): all of them can reveal where the family lives, so they are kept ENCRYPTED in the
 * "Mi plan" store (one document, [DOC]) instead of plain preferences, and wiped by "Borrar mis datos".
 *
 * Reads are synchronous (Compose state, filled by [ensureLoaded] at start-up); writes are coalesced and
 * saved in the background (the map saves its camera on every stop and the GPS fix every 10 s).
 * Values found in the old plain keys (`tools.fix`, `map.camera`, `tools.mark`, `tools.place`) are moved
 * here once and deleted.
 */
object SecureLocation {
    const val DOC = "loc.last"
    const val OLD_FIX = "tools.fix"
    const val OLD_CAMERA = "map.camera"
    const val OLD_MARK = "tools.mark"
    const val OLD_PLACE = "tools.place"
    internal val OLD_KEYS = listOf(OLD_FIX, OLD_CAMERA, OLD_MARK, OLD_PLACE)
    private const val US = '\u001F'

    internal var store: SecretDocs = SecurePlanDocs
    internal var plain: PlainKeys = KeyValuePlainKeys
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val lock = Mutex()
    private var pending: Job? = null
    /** Bumped by [forget], so a save scheduled before a wipe never writes the old position back. */
    private var generation = 0

    var loaded by mutableStateOf(false); private set
    var fix by mutableStateOf<GeoFix?>(null); private set
    var camera by mutableStateOf<SavedCamera?>(null); private set
    /** Return point ("volver al punto"). */
    var mark by mutableStateOf<MarkedPoint?>(null); private set
    /** Manual place for the magnetic declination. */
    var place by mutableStateOf<ManualPlace?>(null); private set
    // Set (or cleared) by the user before loading finished: then memory wins over what is stored.
    private var markTouched = false
    private var placeTouched = false

    @Serializable
    internal data class Stored(
        val lat: Double? = null, val lon: Double? = null, val acc: Double? = null, val alt: Double? = null, val time: Long = 0,
        val camLat: Double? = null, val camLon: Double? = null, val camZoom: Double? = null,
        val markLat: Double? = null, val markLon: Double? = null, val markTime: Long = 0,
        val placeLat: Double? = null, val placeLon: Double? = null, val placeLabel: String? = null, val placeTime: Long = 0,
    )

    /** Everything kept in [DOC]. */
    internal data class Snapshot(
        val fix: GeoFix? = null, val camera: SavedCamera? = null, val mark: MarkedPoint? = null, val place: ManualPlace? = null,
    )

    private val json = Json { ignoreUnknownKeys = true }

    internal fun encode(fix: GeoFix?, cam: SavedCamera?, mark: MarkedPoint? = null, place: ManualPlace? = null): String =
        json.encodeToString(
            Stored.serializer(),
            Stored(
                fix?.lat, fix?.lon, fix?.accuracyM, fix?.altitudeM, fix?.timeMillis ?: 0, cam?.lat, cam?.lon, cam?.zoom,
                mark?.lat, mark?.lon, mark?.timeMillis ?: 0, place?.lat, place?.lon, place?.label, place?.timeMillis ?: 0,
            ),
        )

    internal fun decodeAll(text: String?): Snapshot {
        val s = text?.let { runCatching { json.decodeFromString(Stored.serializer(), it) }.getOrNull() } ?: return Snapshot()
        val f = if (s.lat != null && s.lon != null) GeoFix(s.lat, s.lon, s.acc, s.alt, s.time) else null
        val c = if (s.camLat != null && s.camLon != null && s.camZoom != null) SavedCamera(s.camLat, s.camLon, s.camZoom) else null
        val m = if (s.markLat != null && s.markLon != null) MarkedPoint(s.markLat, s.markLon, s.markTime) else null
        val p = if (s.placeLat != null && s.placeLon != null) ManualPlace(s.placeLat, s.placeLon, s.placeLabel ?: "", s.placeTime) else null
        return Snapshot(f, c, m, p)
    }

    internal fun decode(text: String?): Pair<GeoFix?, SavedCamera?> = decodeAll(text).let { it.fix to it.camera }

    /** Old plain formats: "lat␟lon␟acc␟alt␟time" and "lat,lon,zoom". */
    internal fun parseOldFix(s: String?): GeoFix? = s?.split(US)?.let { f ->
        runCatching { GeoFix(f[0].toDouble(), f[1].toDouble(), f[2].toDoubleOrNull(), f[3].toDoubleOrNull(), f[4].toLong()) }.getOrNull()
    }

    internal fun parseOldCamera(s: String?): SavedCamera? = s?.split(',')?.mapNotNull { it.toDoubleOrNull() }
        ?.takeIf { it.size == 3 }?.let { SavedCamera(it[0], it[1], it[2]) }

    /** Old plain `tools.mark`: "lat␟lon␟time". */
    internal fun parseOldMark(s: String?): MarkedPoint? = s?.split(US)?.let { f ->
        runCatching { MarkedPoint(f[0].toDouble(), f[1].toDouble(), f[2].toLong()) }.getOrNull()
    }

    /** Old plain `tools.place`: "lat␟lon␟label␟time". */
    internal fun parseOldPlace(s: String?): ManualPlace? = s?.split(US)?.let { f ->
        runCatching { ManualPlace(f[0].toDouble(), f[1].toDouble(), f[2], f[3].toLong()) }.getOrNull()
    }

    /**
     * Merges what is stored encrypted, what the old plain keys hold and what was set in memory before
     * loading finished (newest fix wins; a camera set in memory wins). Pure, for tests.
     */
    internal fun merge(
        stored: Pair<GeoFix?, SavedCamera?>, oldFix: GeoFix?, oldCam: SavedCamera?, memFix: GeoFix?, memCam: SavedCamera?,
    ): Pair<GeoFix?, SavedCamera?> {
        val f = listOfNotNull(stored.first, oldFix, memFix).maxByOrNull { it.timeMillis }
        val c = memCam ?: stored.second ?: oldCam
        return f to c
    }

    /**
     * Return point / manual place: what the user set (or cleared) in memory before loading finished wins;
     * otherwise the newest of the encrypted copy and the old plain one. Pure, for tests.
     */
    internal fun <T : Any> pick(stored: T?, old: T?, mem: T?, touched: Boolean, time: (T) -> Long): T? =
        if (touched) mem else listOfNotNull(stored, old).maxByOrNull(time)

    /** Loads (and migrates the old plain keys, once). Safe to call many times. */
    suspend fun ensureLoaded() {
        if (loaded) return
        lock.withLock {
            if (loaded) return
            val stored = decodeAll(runCatching { store.read(DOC) }.getOrNull())
            val oldFix = parseOldFix(plain.get(OLD_FIX))
            val oldCam = parseOldCamera(plain.get(OLD_CAMERA))
            val (f, c) = merge(stored.fix to stored.camera, oldFix, oldCam, fix, camera)
            val m = pick(stored.mark, parseOldMark(plain.get(OLD_MARK)), mark, markTouched) { it.timeMillis }
            val p = pick(stored.place, parseOldPlace(plain.get(OLD_PLACE)), place, placeTouched) { it.timeMillis }
            fix = f; camera = c; mark = m; place = p
            if (OLD_KEYS.any { plain.get(it) != null }) {
                // Written encrypted first; the plain copies go only once that worked.
                val ok = runCatching { store.write(DOC, encode(f, c, m, p)) }.isSuccess
                if (ok) OLD_KEYS.forEach { plain.put(it, null) }
            }
            loaded = true
        }
    }

    fun saveFix(f: GeoFix) { fix = f; schedule() }

    fun saveCamera(lat: Double, lon: Double, zoom: Double) {
        camera = SavedCamera((lat * 1e6).toLong() / 1e6, (lon * 1e6).toLong() / 1e6, (zoom * 100).toLong() / 100.0)
        schedule()
    }

    /** Sets (or, with null, clears) the return point. */
    fun saveMark(m: MarkedPoint?) { mark = m; if (!loaded) markTouched = true; schedule() }

    /** Sets (or, with null, clears) the compass's manual place. */
    fun savePlace(p: ManualPlace?) { place = p; if (!loaded) placeTouched = true; schedule() }

    private fun schedule() {
        val gen = generation
        pending?.cancel()
        pending = scope.launch {
            delay(1500)
            ensureLoaded()
            lock.withLock { if (gen == generation) store.write(DOC, encode(fix, camera, mark, place)) }
        }
    }

    /** "Borrar mis datos": memory, the encrypted document and any old plain copy. */
    suspend fun forget() {
        pending?.cancel()
        lock.withLock {
            generation++
            fix = null; camera = null; mark = null; place = null
            markTouched = false; placeTouched = false
            runCatching { store.delete(DOC) }
            OLD_KEYS.forEach { plain.put(it, null) }
        }
    }

    /** Tests only: back to the state before [ensureLoaded]. */
    internal fun resetForTest() {
        pending?.cancel(); generation++
        loaded = false; fix = null; camera = null; mark = null; place = null
        markTouched = false; placeTouched = false
    }
}
