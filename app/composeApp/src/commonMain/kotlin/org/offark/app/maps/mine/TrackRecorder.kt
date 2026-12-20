package org.offark.app.maps.mine

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.launch
import org.offark.app.platform.nowMillis

/**
 * Platform side of track recording. Android: a foreground service of type "location" with an
 * ongoing notification, started only from the map screen (no background-location permission);
 * GPS_PROVIDER every [TrackFilter.MIN_INTERVAL_MS] / [TrackFilter.MIN_DISTANCE_M]. Browser: none.
 */
expect object TrackPlatform {
    val supported: Boolean
    /** Starts (or keeps) the foreground service that feeds [TrackRecorder.onFix]. */
    fun start()
    fun stop()
}

/** "Grabar mi ruta": the track being recorded, shared by the map UI and the service. */
object TrackRecorder {
    var state by mutableStateOf<RecordingState?>(null); private set
    /** Accuracy of the last fix seen by the service (also the rejected ones), for the UI. */
    var lastAccuracy by mutableStateOf<Double?>(null); private set
    /** The recording was interrupted (app closed by the system): it stays paused until the user continues. */
    var interrupted by mutableStateOf(false); private set

    val active: Boolean get() = state != null
    val running: Boolean get() = state?.paused == false
    val lengthM: Double get() = state?.let { RouteMath.length(it.segments) } ?: 0.0
    val pointCount: Int get() = state?.segments?.sumOf { it.size } ?: 0
    /** Recording, but the last fix was too inaccurate to be used (see [TrackFilter]). */
    val waitingGps: Boolean get() {
        val acc = lastAccuracy ?: return running && state?.segments?.lastOrNull().isNullOrEmpty()
        val first = state?.segments?.lastOrNull().isNullOrEmpty()
        return running && acc > (if (first) TrackFilter.FIRST_ACCURACY_M else TrackFilter.MAX_ACCURACY_M)
    }

    private var lastSave = 0L
    private var unsaved = 0

    fun start() {
        if (state != null) { resume(); return }
        state = RecordingState(MyMap.newId(), nowMillis(), false, listOf(emptyList()))
        interrupted = false
        persist(force = true)
        TrackPlatform.start()
    }

    fun pause() {
        val s = state ?: return
        state = s.copy(paused = true)
        persist(force = true)
        // The service stays (notification "En pausa" with "Seguir") but turns the GPS off.
    }

    fun resume() {
        val s = state ?: return
        // A pause starts a new GPX segment: no straight line over the part not recorded.
        val segs = if (s.segments.lastOrNull()?.isEmpty() == true) s.segments else s.segments + listOf(emptyList())
        state = s.copy(paused = false, segments = segs)
        interrupted = false
        persist(force = true)
        TrackPlatform.start()
    }

    /** Called by the platform service for every GPS fix. */
    fun onFix(lat: Double, lon: Double, accuracyM: Double?, ele: Double?, time: Long) {
        lastAccuracy = accuracyM
        val s = state ?: return
        if (s.paused) return
        val last = s.segments.lastOrNull()?.lastOrNull()
        if (!TrackFilter.accept(last, lat, lon, accuracyM, time)) return
        val segs = if (s.segments.isEmpty()) listOf(emptyList()) else s.segments
        var seg = segs.last() + TrackPt(lat, lon, ele, time)
        if (TrackFilter.spikeAt(seg)) seg = seg.dropLast(2) + seg.last()
        state = s.copy(segments = segs.dropLast(1) + listOf(seg))
        unsaved++
        persist()
    }

    /** Saves it as a route named [name]; returns its id (null when nothing was recorded). */
    fun finish(name: String, planRoute: Boolean = false): String? {
        val s = state ?: return null
        if (!RouteFollow.active) TrackPlatform.stop() // the service stays for «Seguir esta ruta»
        state = null
        interrupted = false
        val segs = s.segments.map(TrackFilter::clean).filter { it.size >= 2 }
        MyMap.scope.launch { MyMap.saveRecording(null) }
        if (segs.isEmpty()) return null
        val r = MyRoute(s.id, name.trim().ifBlank { "Ruta" }, segs, "", s.started, "rec", planRoute)
        MyMap.saveRoute(r)
        return r.id
    }

    fun discard() {
        if (!RouteFollow.active) TrackPlatform.stop() // the service stays for «Seguir esta ruta»
        state = null
        interrupted = false
        MyMap.scope.launch { MyMap.saveRecording(null) }
    }

    /** On app start: a recording left by a killed process comes back paused. */
    internal suspend fun restore() {
        if (state != null) return
        val r = MyMap.loadRecording() ?: return
        state = r.copy(paused = true)
        interrupted = !r.paused
    }

    internal fun forget() {
        if (!RouteFollow.active) TrackPlatform.stop() // the service stays for «Seguir esta ruta»
        state = null; interrupted = false; lastAccuracy = null
    }

    /** Saves every 5 accepted points or every minute (and at every state change). */
    private fun persist(force: Boolean = false) {
        val now = nowMillis()
        if (!force && unsaved < 5 && now - lastSave < 60_000) return
        lastSave = now; unsaved = 0
        val snap = state
        MyMap.scope.launch { MyMap.saveRecording(snap) { state?.id == snap?.id } }
    }
}
