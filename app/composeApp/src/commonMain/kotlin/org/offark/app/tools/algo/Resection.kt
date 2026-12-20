package org.offark.app.tools.algo

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.acos
import kotlin.math.asin
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Where am I without GPS (F87; Trail Sense calls it "Triangulate"; own code): take compass bearings to two places
 * whose position you know; you are where the two lines back from them cross. Intersection of two great circles
 * (formula as published by Ed Williams / Chris Veness). Bearings in degrees from TRUE north, from me to the place.
 */
object Resection {
    private const val RAD = PI / 180.0

    data class Fix(val lat: Double, val lon: Double, val crossingDeg: Double, val errorM: Double)

    /** Bearings [b1] to ([lat1],[lon1]) and [b2] to ([lat2],[lon2]); null if the lines do not cross ahead (parallel, wrong side). */
    fun locate(lat1: Double, lon1: Double, b1: Double, lat2: Double, lon2: Double, b2: Double, bearingErrorDeg: Double = 3.0): Fix? {
        val c = abs(turn(b1, b2)).let { if (it > 90) 180 - it else it }
        if (c < 2.0) return null // almost parallel: no useful crossing
        // From each place, my position lies along the reverse bearing; on a sphere it is not exactly +180° (the
        // meridians converge), so correct it from the estimate a few times (millimetres after 3 rounds).
        var t1 = Sky.norm360(b1 + 180); var t2 = Sky.norm360(b2 + 180)
        var p = cross(lat1, lon1, t1, lat2, lon2, t2) ?: return null
        repeat(3) {
            t1 = Sky.norm360(Coords.bearing(lat1, lon1, p.first, p.second) + turn(Coords.bearing(p.first, p.second, lat1, lon1), b1))
            t2 = Sky.norm360(Coords.bearing(lat2, lon2, p.first, p.second) + turn(Coords.bearing(p.first, p.second, lat2, lon2), b2))
            p = cross(lat1, lon1, t1, lat2, lon2, t2) ?: return null
        }
        val d1 = Coords.distance(p.first, p.second, lat1, lon1)
        val d2 = Coords.distance(p.first, p.second, lat2, lon2)
        // The two places must be in front along the bearings taken (not behind me)
        if (abs(turn(Coords.bearing(p.first, p.second, lat1, lon1), b1)) > 5 || abs(turn(Coords.bearing(p.first, p.second, lat2, lon2), b2)) > 5) return null
        val err = maxOf(d1, d2) * bearingErrorDeg * RAD / sin(maxOf(c, 1.0) * RAD)
        return Fix(p.first, p.second, c, err)
    }

    private fun turn(a: Double, b: Double): Double { val d = Sky.norm360(b - a); return if (d > 180) d - 360 else d }

    /** Point where the path from 1 with bearing [t1] meets the path from 2 with bearing [t2]. */
    fun cross(lat1: Double, lon1: Double, t1: Double, lat2: Double, lon2: Double, t2: Double): Pair<Double, Double>? {
        val f1 = lat1 * RAD; val l1 = lon1 * RAD; val f2 = lat2 * RAD; val l2 = lon2 * RAD
        val th13 = t1 * RAD; val th23 = t2 * RAD
        val df = f2 - f1; val dl = l2 - l1
        val d12 = 2 * asin(sqrt(sin(df / 2) * sin(df / 2) + cos(f1) * cos(f2) * sin(dl / 2) * sin(dl / 2)))
        if (abs(d12) < 1e-12) return null
        val ta = acos(((sin(f2) - sin(f1) * cos(d12)) / (sin(d12) * cos(f1))).coerceIn(-1.0, 1.0))
        val tb = acos(((sin(f1) - sin(f2) * cos(d12)) / (sin(d12) * cos(f2))).coerceIn(-1.0, 1.0))
        val th12 = if (sin(l2 - l1) > 0) ta else 2 * PI - ta
        val th21 = if (sin(l2 - l1) > 0) 2 * PI - tb else tb
        val a1 = th13 - th12
        val a2 = th21 - th23
        if (sin(a1) == 0.0 && sin(a2) == 0.0) return null
        if (sin(a1) * sin(a2) < 0) return null
        val a3 = acos((-cos(a1) * cos(a2) + sin(a1) * sin(a2) * cos(d12)).coerceIn(-1.0, 1.0))
        val d13 = atan2(sin(d12) * sin(a1) * sin(a2), cos(a2) + cos(a1) * cos(a3))
        val f3 = asin((sin(f1) * cos(d13) + cos(f1) * sin(d13) * cos(th13)).coerceIn(-1.0, 1.0))
        val dl13 = atan2(sin(th13) * sin(d13) * cos(f1), cos(d13) - sin(f1) * sin(f3))
        val lon = ((l1 + dl13) / RAD + 540) % 360 - 180
        return f3 / RAD to lon
    }
}
