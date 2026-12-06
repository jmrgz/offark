package org.offark.app.kit

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.ln
import kotlin.math.pow
import kotlin.math.tan

/**
 * Sizes for "Preparar Mi kit" and the direct map download (owner feedback, 18 nov 2026): the drive size
 * to recommend for a total, and a size estimate for a custom map zone before the exact one is known.
 */
object KitSizes {
    /** Standard drive sizes (GB, decimal, as sold). */
    val DRIVE_GB = listOf(8, 16, 32, 64, 128, 256, 512, 1000)

    /** File system overhead + room for updates. */
    const val HEADROOM = 1.15

    /** Smallest standard drive (GB) that holds [bytes] × [HEADROOM]; null when not even 1 TB does. */
    fun recommendedDriveGb(bytes: Long): Int? = DRIVE_GB.firstOrNull { bytes * HEADROOM <= it * 1e9 }

    /** Area of a bbox (west, south, east, north) in km². */
    fun areaKm2(b: List<Double>): Double {
        if (b.size != 4) return 0.0
        val midLat = (b[1] + b[3]) / 2 * PI / 180
        return abs(b[2] - b[0]) * 111.32 * cos(midLat).coerceAtLeast(0.01) * abs(b[3] - b[1]) * 111.32
    }

    /** Average density outside every catalogue region (rural Iberia measured ≈ 3.5 KB/km² at z15). */
    private const val DEFAULT_BYTES_PER_KM2 = 3_500.0

    /** Regions this big are mostly countryside (and sea): their average density scales linearly. */
    private const val COUNTRY_KM2 = 100_000.0

    /**
     * Estimated z15 extract of [bbox] from the measured catalogue regions (`size_mb`): the region around the
     * centre whose area is closest to the zone's. City/province regions scale with area^0.6 (the centre is
     * denser than the edges: around Madrid this gives ≈ 36 / 83 / 190 / 440 MB for 25 / 50 / 100 / 200 km,
     * measured 50 / 90 / 180 / 490); country regions and places outside any region scale linearly.
     * Only a guide: the exact size is known once the engine plans the extract. Outside the catalogue regions,
     * [defaultBytesPerKm2] (the density of the country around, from the world list) replaces the Iberian default.
     */
    fun estimateZoneBytes(catalog: KitCatalog, bbox: List<Double>, defaultBytesPerKm2: Double = DEFAULT_BYTES_PER_KM2): Long {
        val area = areaKm2(bbox).coerceAtLeast(1.0)
        if (bbox.size != 4) return 0
        val lat = (bbox[1] + bbox[3]) / 2
        val lon = (bbox[0] + bbox[2]) / 2
        val around = catalog.mapRegions.filter { r ->
            r.bbox.size == 4 && r.sizeMb != null && !(r.bbox[0] <= -179.9 && r.bbox[2] >= 179.9) &&
                lon >= r.bbox[0] && lon <= r.bbox[2] && lat >= r.bbox[1] && lat <= r.bbox[3]
        }
        val r = around.minByOrNull { abs(ln(areaKm2(it.bbox).coerceAtLeast(1.0) / area)) }
        val bytes = if (r == null) area * defaultBytesPerKm2 else {
            val rArea = areaKm2(r.bbox).coerceAtLeast(1.0)
            val rBytes = r.sizeMb!! * 1_000_000
            if (rArea >= COUNTRY_KM2) rBytes * area / rArea else rBytes * (area / rArea).pow(0.6)
        }
        return bytes.toLong().coerceAtLeast(1_000_000)
    }

    /**
     * Most tiles the phone can cut in one extract (PmtilesExtractPlan keeps one entry per tile in memory):
     * Europe fits at z15, Russia or a big continent only with less detail, the whole world up to z12.
     */
    const val PHONE_MAX_TILES = 80_000_000L

    /**
     * Extract up to zoom z relative to the one up to z + 1, for z = 6..14: measured on the whole planet
     * (Protomaps build 20261117, tools/maps/measure-sizes.mjs). Each level has 4× the tiles, mostly smaller.
     */
    private val ZOOM_RATIO = doubleArrayOf(0.238, 0.338, 0.354, 0.417, 0.472, 0.453, 0.494, 0.522, 0.495)

    /** Tiles of [bbox] (west, south, east, north) at zooms 0..[maxZoom], as `pmtiles extract` counts them. */
    fun tileCount(bbox: List<Double>, maxZoom: Int): Long {
        if (bbox.size != 4) return 0
        var total = 0L
        for (z in 0..maxZoom) {
            val n = 1L shl z
            fun x(lon: Double) = floor((lon + 180.0) / 360.0 * n).toLong().coerceIn(0, n - 1)
            fun y(lat: Double): Long {
                val l = lat.coerceIn(-85.0511, 85.0511) * PI / 180
                return floor((1.0 - ln(tan(l) + 1 / cos(l)) / PI) / 2.0 * n).toLong().coerceIn(0, n - 1)
            }
            total += (x(bbox[2]) - x(bbox[0]) + 1) * (y(bbox[1]) - y(bbox[3]) + 1)
        }
        return total
    }

    /** Highest zoom (<= 15) the phone can cut for [bbox] within [PHONE_MAX_TILES]. */
    fun phoneMaxZoom(bbox: List<Double>): Int {
        var z = 15
        while (z > 6 && tileCount(bbox, z) > PHONE_MAX_TILES) z--
        return z
    }

    /**
     * Estimated extract size at [maxZoom] from the z15 size [bytesZ15] (each level down ≈ 50 % of the one
     * above near z15, less further down: [ZOOM_RATIO]). The world list carries the measured size for the
     * places the phone cuts with less detail; this is only for the rest.
     */
    fun bytesAtZoom(bytesZ15: Long, maxZoom: Int): Long {
        if (maxZoom >= 15) return bytesZ15
        var b = bytesZ15.toDouble()
        for (z in 14 downTo maxZoom.coerceAtLeast(0)) b *= ZOOM_RATIO[(z - 6).coerceAtLeast(0)]
        return b.toLong().coerceAtLeast(1_000_000)
    }

    /** Groups shown on the profile cards ("qué lleva cada pack"). */
    /** By need, not by publisher, in the order they are shown. */
    enum class Group { HEALTH, WATER_FOOD, GROW, REPAIR, EMERGENCY, KNOWLEDGE, KIDS, AI, TRANSLATE, LEISURE, APPS, MAPS }

    fun groupOf(item: CatalogItem): Group = when {
        item.type == "apk" -> Group.APPS
        item.type == "gguf" -> Group.AI
        item.type == "mt" -> Group.TRANSLATE
        item.type == "pmtiles" || item.type == "obf" -> Group.MAPS
        else -> when (item.category) {
            "primeros_auxilios", "salud" -> Group.HEALTH
            "agua", "comida" -> Group.WATER_FOOD
            "cultivar" -> Group.GROW
            "reparaciones", "energia" -> Group.REPAIR
            "emergencia", "nudos" -> Group.EMERGENCY
            "ninos" -> Group.KIDS
            "ocio" -> Group.LEISURE
            else -> Group.KNOWLEDGE
        }
    }
}
