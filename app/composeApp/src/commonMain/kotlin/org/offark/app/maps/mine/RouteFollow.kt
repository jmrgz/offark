package org.offark.app.maps.mine

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlin.math.PI
import kotlin.math.cos

import kotlin.math.sqrt

/**
 * F3 «Seguir esta ruta»: the phone watches the GPS (the same foreground service as «Grabar mi ruta», so it works with
 * the screen off) and warns, with vibration and a notification, when the walker strays more than [OFF_M] from the
 * route; and again when they are back on it. Also says how much is left to the end.
 */
object RouteFollow {
    const val OFF_M = 50.0
    const val BACK_M = 30.0
    /** A fix worse than this does not decide anything. */
    const val MAX_ACCURACY_M = 40.0

    data class State(
        val routeId: String,
        val name: String,
        val off: Boolean = false,
        val distanceM: Double? = null,
        val leftM: Double? = null,
        val fixes: Int = 0,
        /** Consecutive fixes beyond [OFF_M] (two are needed, so one bad fix does not alarm). */
        val farCount: Int = 0,
    )

    var state by mutableStateOf<State?>(null); private set
    private var line: List<TrackPt> = emptyList()
    private var cumulative: DoubleArray = DoubleArray(0)

    val active: Boolean get() = state != null

    fun follow(route: MyRoute) {
        val pts = route.segments.flatten()
        if (pts.size < 2) return
        line = pts
        cumulative = DoubleArray(pts.size).also { c -> for (i in 1 until pts.size) c[i] = c[i - 1] + RouteMath.metres(pts[i - 1], pts[i]) }
        state = State(route.id, route.name)
        TrackPlatform.start()
    }

    fun stop() {
        state = null; line = emptyList(); cumulative = DoubleArray(0)
        RouteFollowAlerts.cancel()
        if (TrackRecorder.state == null) TrackPlatform.stop()
    }

    /** Called by the GPS service for every fix. */
    fun onFix(lat: Double, lon: Double, accuracyM: Double?) {
        val s = state ?: return
        if (line.size < 2) return
        if (accuracyM != null && accuracyM > MAX_ACCURACY_M) return
        val near = nearest(line, lat, lon)
        val left = (cumulative.last() - (cumulative[near.index] + near.along)).coerceAtLeast(0.0)
        val far = if (near.distance > OFF_M) s.farCount + 1 else 0
        val nowOff = when {
            !s.off && far >= 2 -> true
            s.off && near.distance < BACK_M -> false
            else -> s.off
        }
        state = s.copy(off = nowOff, distanceM = near.distance, leftM = left, fixes = s.fixes + 1, farCount = far)
        if (nowOff != s.off) RouteFollowAlerts.changed(nowOff, s.name, near.distance)
    }

    data class Nearest(val distance: Double, val index: Int, val along: Double)

    /** Distance (m) from a point to the polyline, the segment index and the metres along that segment. */
    fun nearest(pts: List<TrackPt>, lat: Double, lon: Double): Nearest {
        var best = Nearest(Double.MAX_VALUE, 0, 0.0)
        val kx = 111_320.0 * cos(lat * PI / 180)
        val ky = 110_540.0
        for (i in 0 until pts.size - 1) {
            val ax = (pts[i].lon - lon) * kx; val ay = (pts[i].lat - lat) * ky
            val bx = (pts[i + 1].lon - lon) * kx; val by = (pts[i + 1].lat - lat) * ky
            val dx = bx - ax; val dy = by - ay
            val len2 = dx * dx + dy * dy
            val t = if (len2 == 0.0) 0.0 else (-(ax * dx + ay * dy) / len2).coerceIn(0.0, 1.0)
            val px = ax + t * dx; val py = ay + t * dy
            val d = sqrt(px * px + py * py)
            if (d < best.distance) best = Nearest(d, i, t * sqrt(len2))
        }
        return best
    }
}

/** The warning itself (vibration + notification on Android). */
expect object RouteFollowAlerts {
    fun changed(off: Boolean, routeName: String, distanceM: Double)
    fun cancel()
}

/** F3: an elevation profile from a route's points that carry altitude. */
class ElevationProfile(val distancesM: DoubleArray, val elevationsM: DoubleArray, val ascentM: Double, val descentM: Double) {
    val minM: Double get() = elevationsM.min()
    val maxM: Double get() = elevationsM.max()

    companion object {
        /** Null when fewer than 2 points have altitude. Small ups and downs (GPS noise, < 3 m) are not counted. */
        fun of(segments: List<List<TrackPt>>): ElevationProfile? {
            val d = ArrayList<Double>(); val e = ArrayList<Double>()
            var total = 0.0
            var prev: TrackPt? = null
            for (seg in segments) {
                for (p in seg) {
                    prev?.let { total += RouteMath.metres(it, p) }
                    prev = p
                    p.ele?.let { d += total; e += it }
                }
            }
            if (e.size < 2) return null
            var up = 0.0; var down = 0.0
            var ref = e[0]
            for (v in e) {
                val diff = v - ref
                if (diff >= 3) { up += diff; ref = v } else if (diff <= -3) { down -= diff; ref = v }
            }
            return ElevationProfile(d.toDoubleArray(), e.toDoubleArray(), up, down)
        }
    }
}

