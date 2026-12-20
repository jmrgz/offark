package org.offark.app.tools.algo

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.acos
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin

/**
 * Solar panel aligner (idea from Trail Sense, MIT; own code). Where to point a panel or a solar charger: straight
 * at the Sun now, or the best fixed position for the whole day. Sun position from [Sky] (Meeus); clear-sky beam
 * from the Meinel air-mass formula with the Kasten-Young air mass, plus a small diffuse share. Only relative
 * values matter (which direction collects most), so the absolute watts are never shown.
 */
object SolarPanel {
    private const val RAD = PI / 180.0

    /** A panel direction: [azDeg] where its face points (0 = north, 90 = east), [tiltDeg] from flat (0) to upright (90). */
    data class Aim(val azDeg: Double, val tiltDeg: Double)

    data class DayBest(val aim: Aim, val fixedShare: Double, val flatShare: Double, val sunHours: Double)

    fun sunAt(ms: Long, lat: Double, lon: Double): Sky.Horizontal {
        val eq = Sky.sun(ms)
        val h = Sky.toHorizontal(eq.raDeg, eq.decDeg, lat, Sky.lstDeg(ms, lon))
        return Sky.Horizontal(h.altDeg + Sky.refraction(h.altDeg), h.azDeg)
    }

    /** Face the Sun now; null while it is below the horizon. */
    fun now(ms: Long, lat: Double, lon: Double): Aim? {
        val s = sunAt(ms, lat, lon)
        if (s.altDeg <= 0.5) return null
        return Aim(s.azDeg, 90.0 - s.altDeg)
    }

    /** Clear-sky beam strength (relative, 0..~1) for the Sun at [altDeg]. */
    fun beam(altDeg: Double): Double {
        if (altDeg <= 0.0) return 0.0
        val am = 1.0 / (sin(altDeg * RAD) + 0.50572 * (altDeg + 6.07995).pow(-1.6364))
        return 0.7.pow(am.pow(0.678))
    }

    /** Relative power on a panel at [aim] with the Sun at [sun]: beam on the face plus a diffuse share. */
    fun power(aim: Aim, sun: Sky.Horizontal): Double {
        val b = beam(sun.altDeg)
        if (b == 0.0) return 0.0
        val t = aim.tiltDeg * RAD
        val z = (90.0 - sun.altDeg) * RAD
        val cosI = cos(z) * cos(t) + sin(z) * sin(t) * cos((sun.azDeg - aim.azDeg) * RAD)
        return b * maxOf(0.0, cosI) + 0.1 * b * (1 + cos(t)) / 2
    }

    /**
     * Best fixed aim from [fromMs] to [toMs] (normally sunrise to sunset of one day), sampled every 10 minutes;
     * also how much of "following the Sun all day" it collects, and what lying flat would collect.
     */
    fun bestFixed(fromMs: Long, toMs: Long, lat: Double, lon: Double): DayBest? {
        val suns = ArrayList<Sky.Horizontal>()
        var t = fromMs
        while (t <= toMs) { val s = sunAt(t, lat, lon); if (s.altDeg > 0) suns += s; t += 600_000 }
        if (suns.isEmpty()) return null
        val tracking = suns.sumOf { power(Aim(it.azDeg, 90 - it.altDeg), it) }
        fun total(a: Aim) = suns.sumOf { power(a, it) }
        var best = Aim(0.0, 0.0); var bestE = total(best)
        // coarse then fine search
        for (tilt in 0..90 step 5) for (az in 0 until 360 step 10) {
            val a = Aim(az.toDouble(), tilt.toDouble()); val e = total(a)
            if (e > bestE) { best = a; bestE = e }
        }
        val c = best
        for (dt in -5..5) for (da in -10..10 step 2) {
            val a = Aim(Sky.norm360(c.azDeg + da), (c.tiltDeg + dt).coerceIn(0.0, 90.0)); val e = total(a)
            if (e > bestE) { best = a; bestE = e }
        }
        return DayBest(best, bestE / tracking, total(Aim(0.0, 0.0)) / tracking, suns.size / 6.0)
    }

    /**
     * Where the panel points now, from the phone lying on it, screen up, with its top towards the panel's upper edge:
     * [headingDeg] is where the phone's top points (true north), [gx], [gy], [gz] the gravity vector.
     */
    fun measured(headingDeg: Double, gx: Double, gy: Double, gz: Double): Aim {
        val n = kotlin.math.sqrt(gx * gx + gy * gy + gz * gz).takeIf { it > 0 } ?: 1.0
        val tilt = acos((abs(gz) / n).coerceIn(0.0, 1.0)) / RAD
        return Aim(Sky.norm360(headingDeg + 180.0), tilt)
    }

    /** Signed turn in degrees (-180..180, positive = clockwise) from [fromDeg] to [toDeg]. */
    fun turn(fromDeg: Double, toDeg: Double): Double { val d = Sky.norm360(toDeg - fromDeg); return if (d > 180) d - 360 else d }
}
