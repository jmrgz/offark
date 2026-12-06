package org.offark.app.tools.algo

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.acos
import kotlin.math.asin
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.tan

/**
 * Local astronomy for "Sol y luna" (F31e), no network, no platform API: every time is epoch ms (UTC).
 *
 * Sun: the NOAA solar calculator equations (after Meeus, "Astronomical Algorithms"), iterated at the
 * event time. Rise/set use -0.833° (refraction + upper limb), civil twilight -6°. About ±1 min below
 * ±60° latitude (tests: PyEphem/XEphem for Madrid and other places).
 * Moon: low-precision series (main periodic terms of Meeus ch. 47, ~0.2°), altitude scanned every
 * 10 min and refined by bisection. Rise/set within a few minutes. Written from the published
 * formulas; no third-party code copied.
 */
object SunMoon {
    private const val RAD = PI / 180.0
    private const val DAY_MS = 86_400_000L

    private fun jd(ms: Long) = ms / 86_400_000.0 + 2440587.5
    private fun norm(d: Double): Double { val r = d % 360.0; return if (r < 0) r + 360.0 else r }

    // -----------------------------------------------------------------------------------------
    // Sun
    // -----------------------------------------------------------------------------------------

    /** Declination (deg), equation of time (min), apparent longitude (deg) at [ms]. */
    internal data class SunPos(val decl: Double, val eotMin: Double, val appLong: Double)

    internal fun sunPos(ms: Long): SunPos {
        val t = (jd(ms) - 2451545.0) / 36525.0
        val l0 = norm(280.46646 + t * (36000.76983 + t * 0.0003032))
        val m = 357.52911 + t * (35999.05029 - 0.0001537 * t)
        val e = 0.016708634 - t * (0.000042037 + 0.0000001267 * t)
        val c = sin(m * RAD) * (1.914602 - t * (0.004817 + 0.000014 * t)) +
            sin(2 * m * RAD) * (0.019993 - 0.000101 * t) + sin(3 * m * RAD) * 0.000289
        val omega = 125.04 - 1934.136 * t
        val app = l0 + c - 0.00569 - 0.00478 * sin(omega * RAD)
        val eps0 = 23 + (26 + (21.448 - t * (46.815 + t * (0.00059 - t * 0.001813))) / 60) / 60
        val eps = eps0 + 0.00256 * cos(omega * RAD)
        val decl = asin(sin(eps * RAD) * sin(app * RAD)) / RAD
        val y = tan(eps * RAD / 2).let { it * it }
        val l0r = l0 * RAD; val mr = m * RAD
        val eot = 4 / RAD * (
            y * sin(2 * l0r) - 2 * e * sin(mr) + 4 * e * y * sin(mr) * cos(2 * l0r) -
                0.5 * y * y * sin(4 * l0r) - 1.25 * e * e * sin(2 * mr)
            )
        return SunPos(decl, eot, norm(app))
    }

    /** Sun altitude (deg, geometric, no refraction) at [ms]. */
    fun sunAltitude(ms: Long, lat: Double, lon: Double): Double {
        val p = sunPos(ms)
        val minutesUtc = ((ms % DAY_MS + DAY_MS) % DAY_MS) / 60_000.0
        val trueSolar = minutesUtc + p.eotMin + 4 * lon
        val ha = trueSolar / 4 - 180
        return asin(sin(lat * RAD) * sin(p.decl * RAD) + cos(lat * RAD) * cos(p.decl * RAD) * cos(ha * RAD)) / RAD
    }

    /**
     * Outcome for one rising/setting pair. [rise]/[set] null when the sun stays above ([alwaysUp]) or
     * below ([alwaysDown]) [altitude] that day.
     */
    data class RiseSet(val rise: Long?, val set: Long?, val alwaysUp: Boolean = false, val alwaysDown: Boolean = false)

    data class SunDay(
        /** Solar noon (transit). */
        val noon: Long,
        val sun: RiseSet,
        /** Civil twilight: dawn = [RiseSet.rise], dusk = [RiseSet.set]. */
        val civil: RiseSet,
    ) {
        /** Daylight length in ms (0 in polar night, 24 h in midnight sun). */
        val dayLengthMs: Long get() = when {
            sun.alwaysUp -> DAY_MS
            sun.rise != null && sun.set != null -> sun.set - sun.rise
            else -> 0
        }
    }

    private fun noonMinutes(dayStartUtc: Long, lon: Double, guessMin: Double): Double {
        val p = sunPos(dayStartUtc + (guessMin * 60_000).toLong())
        return 720 - 4 * lon - p.eotMin
    }

    /** Minutes from UTC midnight of the event, or NaN if the sun never reaches [h0] (sign tells which). */
    private fun eventMinutes(dayStartUtc: Long, lat: Double, lon: Double, h0: Double, rising: Boolean): Double {
        var minutes = 720 - 4 * lon
        repeat(4) {
            val p = sunPos(dayStartUtc + (minutes * 60_000).toLong())
            val cosH = (sin(h0 * RAD) - sin(lat * RAD) * sin(p.decl * RAD)) / (cos(lat * RAD) * cos(p.decl * RAD))
            if (cosH > 1) return Double.NEGATIVE_INFINITY // always below
            if (cosH < -1) return Double.POSITIVE_INFINITY // always above
            val ha = acos(cosH) / RAD
            val noon = 720 - 4 * lon - p.eotMin
            minutes = if (rising) noon - 4 * ha else noon + 4 * ha
        }
        return minutes
    }

    private fun riseSet(dayStartUtc: Long, lat: Double, lon: Double, h0: Double): RiseSet {
        val r = eventMinutes(dayStartUtc, lat, lon, h0, true)
        val s = eventMinutes(dayStartUtc, lat, lon, h0, false)
        if (r == Double.POSITIVE_INFINITY || s == Double.POSITIVE_INFINITY) return RiseSet(null, null, alwaysUp = true)
        if (r == Double.NEGATIVE_INFINITY || s == Double.NEGATIVE_INFINITY) return RiseSet(null, null, alwaysDown = true)
        return RiseSet(dayStartUtc + (r * 60_000).toLong(), dayStartUtc + (s * 60_000).toLong())
    }

    /**
     * Sun events of the civil date [epochDay] (days since 1970-01-01) at [lat]/[lon] (east positive).
     * The events found are those around that day's solar noon, which is how almanacs list them.
     */
    fun sunDay(epochDay: Long, lat: Double, lon: Double): SunDay {
        val start = epochDay * DAY_MS
        val noon = noonMinutes(start, lon, noonMinutes(start, lon, 720 - 4 * lon))
        return SunDay(
            noon = start + (noon * 60_000).toLong(),
            sun = riseSet(start, lat, lon, -0.833),
            civil = riseSet(start, lat, lon, -6.0),
        )
    }

    // -----------------------------------------------------------------------------------------
    // Moon
    // -----------------------------------------------------------------------------------------

    /** Geocentric ecliptic longitude/latitude (deg) and distance (km). */
    internal data class MoonEcl(val lon: Double, val lat: Double, val distKm: Double)

    internal fun moonEcl(ms: Long): MoonEcl {
        val d = jd(ms) - 2451545.0
        val l = 218.3164477 + 13.17639648 * d // mean longitude
        val dd = (297.8501921 + 12.19074912 * d) * RAD // mean elongation
        val ms0 = (357.5291092 + 0.98560028 * d) * RAD // sun mean anomaly
        val mm = (134.9633964 + 13.06499295 * d) * RAD // moon mean anomaly
        val f = (93.2720950 + 13.22935024 * d) * RAD // argument of latitude
        val lon = l +
            6.288774 * sin(mm) + 1.274027 * sin(2 * dd - mm) + 0.658314 * sin(2 * dd) +
            0.213618 * sin(2 * mm) - 0.185116 * sin(ms0) - 0.114332 * sin(2 * f) +
            0.058793 * sin(2 * dd - 2 * mm) + 0.057066 * sin(2 * dd - ms0 - mm) +
            0.053322 * sin(2 * dd + mm) + 0.045758 * sin(2 * dd - ms0) -
            0.040923 * sin(ms0 - mm) - 0.034720 * sin(dd) - 0.030383 * sin(ms0 + mm)
        val lat = 5.128122 * sin(f) + 0.280602 * sin(mm + f) + 0.277693 * sin(mm - f) +
            0.173237 * sin(2 * dd - f) + 0.055413 * sin(2 * dd - mm + f) + 0.046271 * sin(2 * dd - mm - f)
        val dist = 385000.56 - 20905.355 * cos(mm) - 3699.111 * cos(2 * dd - mm) - 2955.968 * cos(2 * dd) -
            569.925 * cos(2 * mm) + 48.888 * cos(ms0) - 3.149 * cos(2 * f) + 246.158 * cos(2 * dd - 2 * mm)
        return MoonEcl(norm(lon), lat, dist)
    }

    /** Geocentric altitude of the Moon's centre (deg) and its horizontal parallax (deg). */
    internal fun moonAltitude(ms: Long, lat: Double, lon: Double): Pair<Double, Double> {
        val m = moonEcl(ms)
        val d = jd(ms) - 2451545.0
        val eps = (23.4393 - 3.563e-7 * d) * RAD
        val l = m.lon * RAD; val b = m.lat * RAD
        val ra = atan2(sin(l) * cos(eps) - tan(b) * sin(eps), cos(l))
        val dec = asin(sin(b) * cos(eps) + cos(b) * sin(eps) * sin(l))
        val gmst = 280.46061837 + 360.98564736629 * d
        val h = (gmst + lon) * RAD - ra
        val alt = asin(sin(lat * RAD) * sin(dec) + cos(lat * RAD) * cos(dec) * cos(h)) / RAD
        val parallax = asin(6378.14 / m.distKm) / RAD
        return alt to parallax
    }

    /** Altitude minus the rise/set threshold (upper limb, refraction 34', topocentric). */
    private fun moonAbove(ms: Long, lat: Double, lon: Double): Double {
        val (alt, par) = moonAltitude(ms, lat, lon)
        return alt - (0.7275 * par - 0.5667)
    }

    /**
     * Moonrise and moonset between [startMs] and [startMs] + 24 h (usually local midnight to midnight).
     * Either can be null: some days the Moon only rises or only sets.
     */
    fun moonRiseSet(startMs: Long, lat: Double, lon: Double): RiseSet {
        val step = 10 * 60_000L
        var rise: Long? = null
        var set: Long? = null
        var t0 = startMs
        var v0 = moonAbove(t0, lat, lon)
        val firstAbove = v0 > 0
        var crossed = false
        while (t0 < startMs + DAY_MS) {
            val t1 = minOf(t0 + step, startMs + DAY_MS)
            val v1 = moonAbove(t1, lat, lon)
            if ((v0 <= 0) != (v1 <= 0)) {
                crossed = true
                var a = t0; var b = t1; var va = v0
                while (b - a > 5_000) {
                    val mid = (a + b) / 2
                    val vm = moonAbove(mid, lat, lon)
                    if ((va <= 0) == (vm <= 0)) { a = mid; va = vm } else b = mid
                }
                val at = (a + b) / 2
                if (v1 > 0) { if (rise == null) rise = at } else { if (set == null) set = at }
            }
            t0 = t1; v0 = v1
        }
        return RiseSet(rise, set, alwaysUp = !crossed && firstAbove, alwaysDown = !crossed && !firstAbove)
    }

    enum class Phase { NEW, WAXING_CRESCENT, FIRST_QUARTER, WAXING_GIBBOUS, FULL, WANING_GIBBOUS, LAST_QUARTER, WANING_CRESCENT }

    data class MoonPhase(
        /** Illuminated fraction 0..1. */
        val illumination: Double,
        /** Elongation from the Sun along the ecliptic, 0..360 (0 new, 90 first quarter, 180 full). */
        val angle: Double,
        val phase: Phase,
    ) {
        val waxing: Boolean get() = angle < 180
        /** Approximate age in days since new moon. */
        val ageDays: Double get() = angle / 360.0 * SYNODIC_DAYS
    }

    const val SYNODIC_DAYS = 29.530588853

    private fun elongation(ms: Long): Double = norm(moonEcl(ms).lon - sunPos(ms).appLong)

    fun moonPhase(ms: Long): MoonPhase {
        val m = moonEcl(ms)
        val sunLon = sunPos(ms).appLong
        val angle = norm(m.lon - sunLon)
        val cosPsi = cos(m.lat * RAD) * cos((m.lon - sunLon) * RAD)
        val psi = acos(cosPsi.coerceIn(-1.0, 1.0))
        val rSun = 149_597_870.7
        val i = atan2(rSun * sin(psi), m.distKm - rSun * cosPsi)
        val k = (1 + cos(i)) / 2
        // Named "quarter"/"new"/"full" only near the exact instant (±~1.7 days); the rest are in-between phases.
        val phase = when {
            angle < 20 || angle >= 340 -> Phase.NEW
            abs(angle - 90) < 20 -> Phase.FIRST_QUARTER
            abs(angle - 180) < 20 -> Phase.FULL
            abs(angle - 270) < 20 -> Phase.LAST_QUARTER
            angle < 90 -> Phase.WAXING_CRESCENT
            angle < 180 -> Phase.WAXING_GIBBOUS
            angle < 270 -> Phase.WANING_GIBBOUS
            else -> Phase.WANING_CRESCENT
        }
        return MoonPhase(k, angle, phase)
    }

    /** Next instant after [fromMs] when the elongation reaches [target] (0 = new, 180 = full), ±~10 min. */
    fun nextPhase(fromMs: Long, target: Double): Long {
        val step = 6 * 3_600_000L
        var t0 = fromMs
        var d0 = norm(elongation(t0) - target)
        var t = fromMs
        while (t < fromMs + 31 * DAY_MS) {
            t += step
            val d1 = norm(elongation(t) - target)
            if (d1 < d0 && d0 > 300 && d1 < 60) {
                // crossed target between t0 and t
                var a = t0; var b = t
                while (b - a > 60_000) {
                    val mid = (a + b) / 2
                    val dm = norm(elongation(mid) - target)
                    if (dm > 180) a = mid else b = mid
                }
                return (a + b) / 2
            }
            t0 = t; d0 = d1
        }
        return fromMs
    }
}
