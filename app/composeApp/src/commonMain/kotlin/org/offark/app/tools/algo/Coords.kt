package org.offark.app.tools.algo

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.asin
import kotlin.math.atan
import kotlin.math.atan2
import kotlin.math.atanh
import kotlin.math.cos
import kotlin.math.cosh
import kotlin.math.floor
import kotlin.math.roundToLong
import kotlin.math.sin
import kotlin.math.sinh
import kotlin.math.sqrt

/** A WGS84 UTM coordinate. [band] is the MGRS latitude band letter (C..X). */
data class Utm(val zone: Int, val band: Char, val easting: Double, val northing: Double) {
    val south: Boolean get() = band < 'N'
    /** "30T 440290 4474257" (metres, rounded). */
    fun format(): String = "$zone$band ${easting.roundToLong()} ${northing.roundToLong()}"
}

/**
 * Coordinate formats and small geodesy helpers, pure Kotlin (works on Android and in the browser).
 * UTM uses the Krüger n-series to third order on WGS84 (sub-millimetre inside a zone), checked
 * against PROJ in commonTest.
 */
object Coords {
    private const val A = 6378137.0
    private const val F = 1 / 298.257223563
    private const val K0 = 0.9996
    private const val E0 = 500000.0
    private const val N0_SOUTH = 10000000.0
    private const val EARTH_MEAN_RADIUS = 6371008.8
    private const val BANDS = "CDEFGHJKLMNPQRSTUVWX"

    private val n = F / (2 - F)
    private val aa = A / (1 + n) * (1 + n * n / 4 + n * n * n * n / 64)
    private val alpha = doubleArrayOf(
        n / 2 - 2 * n * n / 3 + 5 * n * n * n / 16,
        13 * n * n / 48 - 3 * n * n * n / 5,
        61 * n * n * n / 240,
    )
    private val beta = doubleArrayOf(
        n / 2 - 2 * n * n / 3 + 37 * n * n * n / 96,
        n * n / 48 + n * n * n / 15,
        17 * n * n * n / 480,
    )
    private val delta = doubleArrayOf(
        2 * n - 2 * n * n / 3 - 2 * n * n * n,
        7 * n * n / 3 - 8 * n * n * n / 5,
        56 * n * n * n / 15,
    )
    private fun rad(d: Double) = d * PI / 180
    private fun deg(r: Double) = r * 180 / PI

    fun isValid(lat: Double, lon: Double) = lat in -90.0..90.0 && lon in -180.0..180.0

    /** UTM zone for a point, including the Norway (32V) and Svalbard (31X-37X) exceptions. */
    fun utmZone(lat: Double, lon: Double): Int {
        val l = if (lon >= 180.0) lon - 360 else lon
        var zone = floor((l + 180) / 6).toInt() + 1
        if (lat >= 56 && lat < 64 && l >= 3 && l < 12) zone = 32
        if (lat >= 72 && lat <= 84 && l >= 0) {
            zone = when {
                l < 9 -> 31
                l < 21 -> 33
                l < 33 -> 35
                l < 42 -> 37
                else -> zone
            }
        }
        return zone.coerceIn(1, 60)
    }

    fun latitudeBand(lat: Double): Char? {
        if (lat < -80 || lat > 84) return null
        return BANDS[floor((lat + 80) / 8).toInt().coerceAtMost(BANDS.length - 1)]
    }

    /** UTM for [lat]/[lon] (decimal degrees). Null outside -80..84 (polar areas use UPS). */
    fun toUtm(lat: Double, lon: Double, forceZone: Int? = null): Utm? {
        val band = latitudeBand(lat) ?: return null
        val zone = forceZone ?: utmZone(lat, lon)
        val lon0 = rad((zone - 1) * 6 - 180 + 3.0)
        val phi = rad(lat)
        var dl = rad(lon) - lon0
        if (dl > PI) dl -= 2 * PI
        if (dl < -PI) dl += 2 * PI
        val c = 2 * sqrt(n) / (1 + n)
        val t = sinh(atanh(sin(phi)) - c * atanh(c * sin(phi)))
        val xi = atan2(t, cos(dl))
        val eta = atanh(sin(dl) / sqrt(1 + t * t))
        var e = eta
        var nn = xi
        for (j in 1..3) {
            e += alpha[j - 1] * cos(2 * j * xi) * sinh(2 * j * eta)
            nn += alpha[j - 1] * sin(2 * j * xi) * cosh(2 * j * eta)
        }
        val easting = E0 + K0 * aa * e
        val northing = K0 * aa * nn + if (lat < 0) N0_SOUTH else 0.0
        return Utm(zone, band, easting, northing)
    }

    /** Inverse of [toUtm]: returns (lat, lon) in decimal degrees. */
    fun fromUtm(zone: Int, south: Boolean, easting: Double, northing: Double): Pair<Double, Double> {
        val xi = (northing - if (south) N0_SOUTH else 0.0) / (K0 * aa)
        val eta = (easting - E0) / (K0 * aa)
        var xiP = xi
        var etaP = eta
        for (j in 1..3) {
            xiP -= beta[j - 1] * sin(2 * j * xi) * cosh(2 * j * eta)
            etaP -= beta[j - 1] * cos(2 * j * xi) * sinh(2 * j * eta)
        }
        val chi = asin(sin(xiP) / cosh(etaP))
        var phi = chi
        for (j in 1..3) phi += delta[j - 1] * sin(2 * j * chi)
        val lon0 = (zone - 1) * 6 - 180 + 3.0
        val lon = lon0 + deg(atan(sinh(etaP) / cos(xiP)))
        return deg(phi) to lon
    }

    /** 40°25'00.5"N  /  3°42'13.7"W */
    fun toDms(value: Double, isLat: Boolean): String {
        val hemi = if (isLat) (if (value >= 0) 'N' else 'S') else (if (value >= 0) 'E' else 'W')
        // Round once at 0.1" so 59.96" never shows as 60.0"
        val tenths = (abs(value) * 36000).roundToLong()
        val d = tenths / 36000
        val m = (tenths % 36000) / 600
        val s = (tenths % 600) / 10.0
        val sTxt = fixed(s, 1).padStart(4, '0')
        return "$d°${m.toString().padStart(2, '0')}'$sTxt\"$hemi"
    }

    /** 40°25.008'N (degrees + decimal minutes, used by many GPS units and marine charts). */
    fun toDm(value: Double, isLat: Boolean): String {
        val hemi = if (isLat) (if (value >= 0) 'N' else 'S') else (if (value >= 0) 'E' else 'W')
        val thousandths = (abs(value) * 60000).roundToLong()
        val d = thousandths / 60000
        val m = (thousandths % 60000) / 1000.0
        return "$d°${fixed(m, 3).padStart(6, '0')}'$hemi"
    }

    fun toDecimal(lat: Double, lon: Double, decimals: Int = 5) = "${fixed(lat, decimals)}, ${fixed(lon, decimals)}"

    /** Fixed-point formatting without String.format (not available on wasm). */
    fun fixed(v: Double, decimals: Int): String {
        var p = 1L
        repeat(decimals) { p *= 10 }
        val neg = v < 0
        val scaled = (abs(v) * p).roundToLong()
        val ip = scaled / p
        val fp = scaled % p
        val s = if (decimals == 0) "$ip" else "$ip." + fp.toString().padStart(decimals, '0')
        return if (neg && scaled != 0L) "-$s" else s
    }

    /**
     * Parses a decimal pair: "40.4168, -3.7038", "40.4168 -3.7038" or with decimal commas
     * "40,4168; -3,7038". Returns null if it is not a valid pair.
     */
    fun parseDecimalPair(text: String): Pair<Double, Double>? {
        val t = text.trim()
        val parts: List<String> = when {
            ';' in t -> t.split(';')
            t.count { it == ',' } == 1 -> t.split(',')
            t.count { it == ',' } == 2 && ' ' in t -> t.split(Regex("\\s+")) // "40,41 -3,70"
            else -> t.split(Regex("[\\s,]+"))
        }.map { it.trim().replace(',', '.') }.filter { it.isNotEmpty() }
        if (parts.size != 2) return null
        val lat = parts[0].toDoubleOrNull() ?: return null
        val lon = parts[1].toDoubleOrNull() ?: return null
        return if (isValid(lat, lon)) lat to lon else null
    }

    /** Parses one decimal number, accepting a decimal comma. */
    fun parseNumber(text: String): Double? = text.trim().replace(',', '.').toDoubleOrNull()

    /** Great-circle distance in metres (haversine, mean Earth radius). */
    fun distance(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double {
        val p1 = rad(lat1); val p2 = rad(lat2)
        val dp = p2 - p1; val dl = rad(lon2 - lon1)
        val h = sin(dp / 2) * sin(dp / 2) + cos(p1) * cos(p2) * sin(dl / 2) * sin(dl / 2)
        return 2 * EARTH_MEAN_RADIUS * asin(sqrt(h.coerceIn(0.0, 1.0)))
    }

    /** Initial bearing from point 1 to point 2, degrees from TRUE north (0..360). */
    fun bearing(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double {
        val p1 = rad(lat1); val p2 = rad(lat2); val dl = rad(lon2 - lon1)
        val y = sin(dl) * cos(p2)
        val x = cos(p1) * sin(p2) - sin(p1) * cos(p2) * cos(dl)
        return Angles.normalize(deg(atan2(y, x)))
    }

    /** "850 m" / "12.4 km" */
    fun formatDistance(m: Double): String = when {
        m < 1000 -> "${m.roundToLong()} m"
        m < 100_000 -> "${fixed(m / 1000, 1)} km"
        else -> "${(m / 1000).roundToLong()} km"
    }
}
