package org.offark.app.tools.algo

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.asin
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.tan

/**
 * Star map astronomy (F31 "Estrellas"), no network, no platform API; every time is epoch ms (UTC).
 * Written from the published formulas in Meeus, "Astronomical Algorithms" (2nd ed.): sidereal time
 * (12.4), precession (21.2-21.4, IAU 1976), horizontal coordinates (13.5-13.6), refraction
 * (Bennett, 16.4). Accuracy well under 0.1° for stars, ~0.3° for the Moon (series in [SunMoon]):
 * plenty for finding north or south. No third-party code copied.
 */
object Sky {
    private const val RAD = PI / 180.0

    fun julianDay(ms: Long): Double = ms / 86_400_000.0 + 2440587.5

    fun norm360(d: Double): Double { val r = d % 360.0; return if (r < 0) r + 360.0 else r }

    /** Greenwich mean sidereal time in degrees (Meeus 12.4). */
    fun gmstDeg(ms: Long): Double {
        val d = julianDay(ms) - 2451545.0
        val t = d / 36525.0
        return norm360(280.46061837 + 360.98564736629 * d + 0.000387933 * t * t - t * t * t / 38_710_000.0)
    }

    /** Local mean sidereal time in degrees; [lon] east positive. */
    fun lstDeg(ms: Long, lon: Double): Double = norm360(gmstDeg(ms) + lon)

    data class Equatorial(val raDeg: Double, val decDeg: Double)

    /** Precesses J2000.0 coordinates to the mean equinox of [ms] (Meeus 21.2-21.4). */
    fun precessFromJ2000(raDeg: Double, decDeg: Double, ms: Long): Equatorial {
        val t = (julianDay(ms) - 2451545.0) / 36525.0
        val as2r = RAD / 3600.0
        val zeta = (2306.2181 * t + 0.30188 * t * t + 0.017998 * t * t * t) * as2r
        val z = (2306.2181 * t + 1.09468 * t * t + 0.018203 * t * t * t) * as2r
        val theta = (2004.3109 * t - 0.42665 * t * t - 0.041833 * t * t * t) * as2r
        val a0 = raDeg * RAD; val d0 = decDeg * RAD
        val a = cos(d0) * sin(a0 + zeta)
        val b = cos(theta) * cos(d0) * cos(a0 + zeta) - sin(theta) * sin(d0)
        val c = sin(theta) * cos(d0) * cos(a0 + zeta) + cos(theta) * sin(d0)
        val dec = if (abs(c) > 0.9999) { // near the pole: use the cos form for accuracy
            val cd = sqrt(a * a + b * b)
            atan2(c, cd)
        } else asin(c)
        return Equatorial(norm360((atan2(a, b) + z) / RAD), dec / RAD)
    }

    /** Altitude above the horizon and azimuth from north towards east, in degrees. */
    data class Horizontal(val altDeg: Double, val azDeg: Double)

    /** Geometric (no refraction) horizontal coordinates for local sidereal time [lstDeg] (Meeus 13.5-13.6). */
    fun toHorizontal(raDeg: Double, decDeg: Double, latDeg: Double, lstDeg: Double): Horizontal {
        val h = (lstDeg - raDeg) * RAD
        val phi = latDeg * RAD; val d = decDeg * RAD
        val alt = asin((sin(phi) * sin(d) + cos(phi) * cos(d) * cos(h)).coerceIn(-1.0, 1.0))
        // Meeus measures azimuth from the south, westward; turn it into from-north, eastward.
        val azSouth = atan2(sin(h), cos(h) * sin(phi) - tan(d) * cos(phi))
        return Horizontal(alt / RAD, norm360(azSouth / RAD + 180.0))
    }

    /** Refraction to add to a geometric altitude (Bennett/Saemundsson, deg); 0 well below the horizon. */
    fun refraction(altDeg: Double): Double {
        if (altDeg < -1.5) return 0.0
        val h = maxOf(altDeg, -1.0)
        return 1.02 / tan((h + 10.3 / (h + 5.11)) * RAD) / 60.0
    }

    private fun obliquity(ms: Long): Double = 23.4392911 - 0.0130042 * (julianDay(ms) - 2451545.0) / 36525.0

    private fun eclipticToEquatorial(lonDeg: Double, latDeg: Double, ms: Long): Equatorial {
        val eps = obliquity(ms) * RAD
        val l = lonDeg * RAD; val b = latDeg * RAD
        val ra = atan2(sin(l) * cos(eps) - tan(b) * sin(eps), cos(l))
        val dec = asin(sin(b) * cos(eps) + cos(b) * sin(eps) * sin(l))
        return Equatorial(norm360(ra / RAD), dec / RAD)
    }

    /** Apparent geocentric position of the Sun (equinox of date). */
    fun sun(ms: Long): Equatorial {
        val p = SunMoon.sunPos(ms)
        return eclipticToEquatorial(p.appLong, 0.0, ms)
    }

    /** Geocentric position of the Moon (low-precision series, ~0.3°) and its horizontal parallax (deg). */
    fun moon(ms: Long): Pair<Equatorial, Double> {
        val m = SunMoon.moonEcl(ms)
        return eclipticToEquatorial(m.lon, m.lat, ms) to asin(6378.14 / m.distKm) / RAD
    }

    /** The Moon as seen from the ground: geocentric altitude lowered by the parallax (up to ~1°). */
    fun moonHorizontal(ms: Long, lat: Double, lon: Double): Horizontal {
        val (eq, par) = moon(ms)
        val g = toHorizontal(eq.raDeg, eq.decDeg, lat, lstDeg(ms, lon))
        return Horizontal(g.altDeg - par * cos(g.altDeg * RAD), g.azDeg)
    }

    fun sunHorizontal(ms: Long, lat: Double, lon: Double): Horizontal {
        val eq = sun(ms)
        return toHorizontal(eq.raDeg, eq.decDeg, lat, lstDeg(ms, lon))
    }

    /** How dark it is, from the Sun's altitude: stars are only useful at [NIGHT] or [TWILIGHT]. */
    enum class Darkness { DAY, TWILIGHT, NIGHT }

    fun darkness(sunAltDeg: Double): Darkness = when {
        sunAltDeg > -4.0 -> Darkness.DAY
        sunAltDeg > -10.0 -> Darkness.TWILIGHT
        else -> Darkness.NIGHT
    }

    /** Smallest signed difference a - b in degrees, in (-180, 180]. */
    fun angleDiff(a: Double, b: Double): Double {
        var d = norm360(a - b)
        if (d > 180.0) d -= 360.0
        return d
    }
}

/**
 * Screen projections of the star map, in "degree units" (the screen multiplies by pixels per degree).
 * Both put the direction the user faces ([heading]) at the bottom centre, on the horizon, and
 * what is to the user's right (larger azimuth) to the right, so the sky looks as it does in front.
 */
object SkyProjection {
    private const val RAD = PI / 180.0

    /**
     * "In front of you": sinusoidal projection centred on [heading]. x = right of centre, y = height
     * above the horizon (both in degrees). Shapes stay recognisable up to ~60° of altitude.
     */
    fun front(altDeg: Double, azDeg: Double, heading: Double): Pair<Double, Double> {
        val d = Sky.angleDiff(azDeg, heading)
        return d * cos(altDeg.coerceIn(-90.0, 90.0) * RAD) to altDeg
    }

    /**
     * "Whole sky": stereographic dome, zenith at the centre, horizon on the unit circle. Returns
     * x (right) and y (down) as fractions of the horizon radius; the facing direction is at the bottom.
     */
    fun dome(altDeg: Double, azDeg: Double, heading: Double): Pair<Double, Double> {
        val r = tan((90.0 - altDeg).coerceIn(0.0, 179.0) / 2.0 * RAD)
        val th = Sky.angleDiff(azDeg, heading) * RAD
        return r * sin(th) to r * cos(th)
    }
}
