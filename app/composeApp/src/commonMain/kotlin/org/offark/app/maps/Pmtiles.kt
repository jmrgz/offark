package org.offark.app.maps

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.pow

/**
 * PMTiles v3 header (first 127 bytes of the archive, https://github.com/protomaps/PMTiles/blob/main/spec/v3/spec.md).
 * Only what the app needs: check that a file really is a vector (map) or PNG/WebP (relief) PMTiles archive before copying all of it,
 * and read the zoom range and bounds of zones imported without a manifest.
 */
data class PmtilesHeader(
    val tileType: Int,
    val minZoom: Int,
    val maxZoom: Int,
    /** minLon, minLat, maxLon, maxLat in degrees. */
    val bbox: List<Double>,
    val centerZoom: Int,
    val centerLon: Double,
    val centerLat: Double,
) {
    val isVector: Boolean get() = tileType == TILE_MVT
    /** PNG or WebP tiles: elevation data (relief, F5). */
    val isRaster: Boolean get() = tileType == TILE_PNG || tileType == TILE_WEBP

    companion object {
        const val SIZE = 127
        const val TILE_MVT = 1
        const val TILE_PNG = 2
        const val TILE_WEBP = 4
    }
}

object Pmtiles {
    /** Parses the 127-byte header; null if it is not a PMTiles v3 archive. */
    fun parseHeader(b: ByteArray): PmtilesHeader? {
        if (b.size < PmtilesHeader.SIZE) return null
        if (b.decodeToString(0, 7) != "PMTiles" || b[7].toInt() != 3) return null
        fun i32(o: Int): Int = (b[o].toInt() and 0xff) or ((b[o + 1].toInt() and 0xff) shl 8) or
            ((b[o + 2].toInt() and 0xff) shl 16) or ((b[o + 3].toInt() and 0xff) shl 24)
        fun deg(o: Int) = i32(o) / 1e7
        val minZ = b[100].toInt() and 0xff
        val maxZ = b[101].toInt() and 0xff
        if (minZ > maxZ || maxZ > 30) return null
        return PmtilesHeader(
            tileType = b[99].toInt() and 0xff,
            minZoom = minZ, maxZoom = maxZ,
            bbox = listOf(deg(102), deg(106), deg(110), deg(114)),
            centerZoom = b[118].toInt() and 0xff,
            centerLon = deg(119), centerLat = deg(123),
        )
    }
}

/** Small map maths shared by the scale bar and the style (Web Mercator, 512 px tiles as in MapLibre). */
object MapMath {
    private const val EARTH_CIRCUMFERENCE = 40_075_016.686

    /** Metres per logical pixel (dp) at [lat] and [zoom]. */
    fun metersPerDp(lat: Double, zoom: Double): Double =
        EARTH_CIRCUMFERENCE * cos(lat * PI / 180) / (512.0 * 2.0.pow(zoom))

    /**
     * Scale bar: the longest "round" distance (1, 2, 5 x 10^n m) that fits in [maxDp].
     * Returns (metres, width in dp).
     */
    fun scaleBar(lat: Double, zoom: Double, maxDp: Double = 100.0): Pair<Double, Double> {
        val mpd = metersPerDp(lat, zoom).coerceAtLeast(1e-6)
        val maxM = mpd * maxDp
        var p = 1.0
        while (p * 10 <= maxM) p *= 10
        while (p > maxM) p /= 10
        val m = listOf(5.0, 2.0, 1.0).map { it * p }.first { it <= maxM }
        return m to m / mpd
    }

    fun formatScale(m: Double): String = if (m >= 1000) "${(m / 1000).let { if (it == it.toLong().toDouble()) it.toLong().toString() else it.toString() }} km"
    else "${m.toLong()} m"

    /** True if [bbox] covers (almost) the whole world: drawn below the other zones. */
    fun isWorld(bbox: List<Double>): Boolean = bbox.size == 4 && bbox[2] - bbox[0] >= 300.0
}
