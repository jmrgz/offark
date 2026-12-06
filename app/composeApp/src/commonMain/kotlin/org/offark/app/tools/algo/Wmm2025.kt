package org.offark.app.tools.algo

import kotlin.math.PI
import kotlin.math.asin
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/** Magnetic field at a point, as given by the World Magnetic Model. Angles in degrees, field in nT. */
data class MagneticField(
    /** Declination D: angle from true north to magnetic north, positive east. */
    val declination: Double,
    /** Inclination I (dip), positive down. */
    val inclination: Double,
    val horizontal: Double,
    val north: Double,
    val east: Double,
    val down: Double,
    val total: Double,
) {
    /** WMM "blackout zone": H < 2000 nT, compasses are unreliable (near the magnetic poles). */
    val blackout: Boolean get() = horizontal < 2000.0
    /** WMM "caution zone": 2000 <= H < 6000 nT. */
    val caution: Boolean get() = horizontal < 6000.0
}

/**
 * World Magnetic Model WMM2025 (NOAA NCEI / BGS), valid 2025.0 - 2030.0.
 *
 * The coefficients are copied verbatim from NCEI's WMM.COF (WMM-2025, 11/13/2024). NCEI states that
 * the WMM "is in the public domain and not licensed or under copyright". The algorithm follows the
 * WMM2025 technical report (spherical harmonics to degree 12, Schmidt semi-normalised Legendre
 * functions, linear secular variation, geodetic <-> geocentric conversion on WGS84).
 * Checked against NCEI's official test values in commonTest (Wmm2025Test).
 */
object Wmm2025 {
    const val EPOCH = 2025.0
    const val VALID_UNTIL = 2030.0
    private const val N = 12
    private const val A_REF = 6371.2 // geomagnetic reference radius, km
    private const val WGS84_A = 6378.137
    private const val WGS84_F = 1 / 298.257223563
    private val E2 = WGS84_F * (2 - WGS84_F)

    /** n, m, g, h, dg/dt, dh/dt (nT, nT/year) */
    private val COF = doubleArrayOf(
        1.0, 0.0, -29351.8, 0.0, 12.0, 0.0,
        1.0, 1.0, -1410.8, 4545.4, 9.7, -21.5,
        2.0, 0.0, -2556.6, 0.0, -11.6, 0.0,
        2.0, 1.0, 2951.1, -3133.6, -5.2, -27.7,
        2.0, 2.0, 1649.3, -815.1, -8.0, -12.1,
        3.0, 0.0, 1361.0, 0.0, -1.3, 0.0,
        3.0, 1.0, -2404.1, -56.6, -4.2, 4.0,
        3.0, 2.0, 1243.8, 237.5, 0.4, -0.3,
        3.0, 3.0, 453.6, -549.5, -15.6, -4.1,
        4.0, 0.0, 895.0, 0.0, -1.6, 0.0,
        4.0, 1.0, 799.5, 278.6, -2.4, -1.1,
        4.0, 2.0, 55.7, -133.9, -6.0, 4.1,
        4.0, 3.0, -281.1, 212.0, 5.6, 1.6,
        4.0, 4.0, 12.1, -375.6, -7.0, -4.4,
        5.0, 0.0, -233.2, 0.0, 0.6, 0.0,
        5.0, 1.0, 368.9, 45.4, 1.4, -0.5,
        5.0, 2.0, 187.2, 220.2, 0.0, 2.2,
        5.0, 3.0, -138.7, -122.9, 0.6, 0.4,
        5.0, 4.0, -142.0, 43.0, 2.2, 1.7,
        5.0, 5.0, 20.9, 106.1, 0.9, 1.9,
        6.0, 0.0, 64.4, 0.0, -0.2, 0.0,
        6.0, 1.0, 63.8, -18.4, -0.4, 0.3,
        6.0, 2.0, 76.9, 16.8, 0.9, -1.6,
        6.0, 3.0, -115.7, 48.8, 1.2, -0.4,
        6.0, 4.0, -40.9, -59.8, -0.9, 0.9,
        6.0, 5.0, 14.9, 10.9, 0.3, 0.7,
        6.0, 6.0, -60.7, 72.7, 0.9, 0.9,
        7.0, 0.0, 79.5, 0.0, -0.0, 0.0,
        7.0, 1.0, -77.0, -48.9, -0.1, 0.6,
        7.0, 2.0, -8.8, -14.4, -0.1, 0.5,
        7.0, 3.0, 59.3, -1.0, 0.5, -0.8,
        7.0, 4.0, 15.8, 23.4, -0.1, 0.0,
        7.0, 5.0, 2.5, -7.4, -0.8, -1.0,
        7.0, 6.0, -11.1, -25.1, -0.8, 0.6,
        7.0, 7.0, 14.2, -2.3, 0.8, -0.2,
        8.0, 0.0, 23.2, 0.0, -0.1, 0.0,
        8.0, 1.0, 10.8, 7.1, 0.2, -0.2,
        8.0, 2.0, -17.5, -12.6, 0.0, 0.5,
        8.0, 3.0, 2.0, 11.4, 0.5, -0.4,
        8.0, 4.0, -21.7, -9.7, -0.1, 0.4,
        8.0, 5.0, 16.9, 12.7, 0.3, -0.5,
        8.0, 6.0, 15.0, 0.7, 0.2, -0.6,
        8.0, 7.0, -16.8, -5.2, -0.0, 0.3,
        8.0, 8.0, 0.9, 3.9, 0.2, 0.2,
        9.0, 0.0, 4.6, 0.0, -0.0, 0.0,
        9.0, 1.0, 7.8, -24.8, -0.1, -0.3,
        9.0, 2.0, 3.0, 12.2, 0.1, 0.3,
        9.0, 3.0, -0.2, 8.3, 0.3, -0.3,
        9.0, 4.0, -2.5, -3.3, -0.3, 0.3,
        9.0, 5.0, -13.1, -5.2, 0.0, 0.2,
        9.0, 6.0, 2.4, 7.2, 0.3, -0.1,
        9.0, 7.0, 8.6, -0.6, -0.1, -0.2,
        9.0, 8.0, -8.7, 0.8, 0.1, 0.4,
        9.0, 9.0, -12.9, 10.0, -0.1, 0.1,
        10.0, 0.0, -1.3, 0.0, 0.1, 0.0,
        10.0, 1.0, -6.4, 3.3, 0.0, 0.0,
        10.0, 2.0, 0.2, 0.0, 0.1, -0.0,
        10.0, 3.0, 2.0, 2.4, 0.1, -0.2,
        10.0, 4.0, -1.0, 5.3, -0.0, 0.1,
        10.0, 5.0, -0.6, -9.1, -0.3, -0.1,
        10.0, 6.0, -0.9, 0.4, 0.0, 0.1,
        10.0, 7.0, 1.5, -4.2, -0.1, 0.0,
        10.0, 8.0, 0.9, -3.8, -0.1, -0.1,
        10.0, 9.0, -2.7, 0.9, -0.0, 0.2,
        10.0, 10.0, -3.9, -9.1, -0.0, -0.0,
        11.0, 0.0, 2.9, 0.0, 0.0, 0.0,
        11.0, 1.0, -1.5, 0.0, -0.0, -0.0,
        11.0, 2.0, -2.5, 2.9, 0.0, 0.1,
        11.0, 3.0, 2.4, -0.6, 0.0, -0.0,
        11.0, 4.0, -0.6, 0.2, 0.0, 0.1,
        11.0, 5.0, -0.1, 0.5, -0.1, -0.0,
        11.0, 6.0, -0.6, -0.3, 0.0, -0.0,
        11.0, 7.0, -0.1, -1.2, -0.0, 0.1,
        11.0, 8.0, 1.1, -1.7, -0.1, -0.0,
        11.0, 9.0, -1.0, -2.9, -0.1, 0.0,
        11.0, 10.0, -0.2, -1.8, -0.1, 0.0,
        11.0, 11.0, 2.6, -2.3, -0.1, 0.0,
        12.0, 0.0, -2.0, 0.0, 0.0, 0.0,
        12.0, 1.0, -0.2, -1.3, 0.0, -0.0,
        12.0, 2.0, 0.3, 0.7, -0.0, 0.0,
        12.0, 3.0, 1.2, 1.0, -0.0, -0.1,
        12.0, 4.0, -1.3, -1.4, -0.0, 0.1,
        12.0, 5.0, 0.6, -0.0, -0.0, -0.0,
        12.0, 6.0, 0.6, 0.6, 0.1, -0.0,
        12.0, 7.0, 0.5, -0.1, -0.0, -0.0,
        12.0, 8.0, -0.1, 0.8, 0.0, 0.0,
        12.0, 9.0, -0.4, 0.1, 0.0, -0.0,
        12.0, 10.0, -0.2, -1.0, -0.1, -0.0,
        12.0, 11.0, -1.3, 0.1, -0.0, 0.0,
        12.0, 12.0, -0.7, 0.2, -0.1, -0.1,
    )

    private val g = Array(N + 1) { DoubleArray(N + 1) }
    private val h = Array(N + 1) { DoubleArray(N + 1) }
    private val gDot = Array(N + 1) { DoubleArray(N + 1) }
    private val hDot = Array(N + 1) { DoubleArray(N + 1) }
    /** Gauss-normalised recursion constant K(n,m) and Schmidt factors S(n,m). */
    private val k = Array(N + 1) { DoubleArray(N + 1) }
    private val schmidt = Array(N + 1) { DoubleArray(N + 1) }

    init {
        var i = 0
        while (i < COF.size) {
            val n = COF[i].toInt(); val m = COF[i + 1].toInt()
            g[n][m] = COF[i + 2]; h[n][m] = COF[i + 3]; gDot[n][m] = COF[i + 4]; hDot[n][m] = COF[i + 5]
            i += 6
        }
        schmidt[0][0] = 1.0
        for (n in 1..N) {
            schmidt[n][0] = schmidt[n - 1][0] * (2 * n - 1) / n
            for (m in 1..n) {
                val f = if (m == 1) 2.0 else 1.0
                schmidt[n][m] = schmidt[n][m - 1] * sqrt((n - m + 1) * f / (n + m))
            }
            for (m in 0..n) {
                k[n][m] = if (n == 1) 0.0 else ((n - 1) * (n - 1) - m * m).toDouble() / ((2 * n - 1) * (2 * n - 3))
            }
        }
    }

    /**
     * Field at geodetic [latDeg]/[lonDeg], [altKm] above the WGS84 ellipsoid, at decimal year [year]
     * (e.g. 2026.5). Outside 2025-2030 it still computes (extrapolating); callers should warn.
     */
    fun field(latDeg: Double, lonDeg: Double, altKm: Double = 0.0, year: Double): MagneticField {
        // Avoid the singularity exactly at the poles.
        val lat = latDeg.coerceIn(-89.99999, 89.99999)
        val phi = lat * PI / 180
        val lambda = lonDeg * PI / 180
        val dt = year - EPOCH

        // Geodetic -> geocentric spherical
        val sinPhi = sin(phi); val cosPhi = cos(phi)
        val rc = WGS84_A / sqrt(1 - E2 * sinPhi * sinPhi)
        val p = (rc + altKm) * cosPhi
        val z = (rc * (1 - E2) + altKm) * sinPhi
        val r = sqrt(p * p + z * z)
        val phiC = asin(z / r)

        // Legendre functions of cos(colatitude) = sin(phiC), Gauss-normalised, and d/d(colatitude)
        val cosT = sin(phiC); val sinT = cos(phiC)
        val pnm = Array(N + 1) { DoubleArray(N + 1) }
        val dp = Array(N + 1) { DoubleArray(N + 1) }
        pnm[0][0] = 1.0
        for (n in 1..N) {
            for (m in 0..n) {
                if (n == m) {
                    pnm[n][m] = sinT * pnm[n - 1][m - 1]
                    dp[n][m] = sinT * dp[n - 1][m - 1] + cosT * pnm[n - 1][m - 1]
                } else {
                    val p2 = if (n >= 2 && m <= n - 2) pnm[n - 2][m] else 0.0
                    val d2 = if (n >= 2 && m <= n - 2) dp[n - 2][m] else 0.0
                    pnm[n][m] = cosT * pnm[n - 1][m] - k[n][m] * p2
                    dp[n][m] = cosT * dp[n - 1][m] - sinT * pnm[n - 1][m] - k[n][m] * d2
                }
            }
        }

        var bx = 0.0; var by = 0.0; var bz = 0.0
        var ratio = A_REF / r
        ratio *= ratio // (a/r)^2, multiplied by (a/r) each degree -> (a/r)^(n+2)
        for (n in 1..N) {
            ratio *= A_REF / r
            for (m in 0..n) {
                val s = schmidt[n][m]
                val gt = (g[n][m] + dt * gDot[n][m]) * s
                val ht = (h[n][m] + dt * hDot[n][m]) * s
                val cm = cos(m * lambda); val sm = sin(m * lambda)
                val gc = gt * cm + ht * sm
                val gs = gt * sm - ht * cm
                bx += ratio * gc * dp[n][m]
                by += ratio * m * gs * pnm[n][m]
                bz -= (n + 1) * ratio * gc * pnm[n][m]
            }
        }
        by /= sinT

        // Geocentric -> geodetic
        val psi = phiC - phi
        val x = bx * cos(psi) - bz * sin(psi)
        val y = by
        val zz = bx * sin(psi) + bz * cos(psi)
        val hh = sqrt(x * x + y * y)
        val f = sqrt(hh * hh + zz * zz)
        return MagneticField(
            declination = atan2(y, x) * 180 / PI,
            inclination = atan2(zz, hh) * 180 / PI,
            horizontal = hh, north = x, east = y, down = zz, total = f,
        )
    }

    fun declination(latDeg: Double, lonDeg: Double, year: Double, altKm: Double = 0.0): Double =
        field(latDeg, lonDeg, altKm, year).declination

    fun isValid(year: Double) = year >= EPOCH && year < VALID_UNTIL
}
