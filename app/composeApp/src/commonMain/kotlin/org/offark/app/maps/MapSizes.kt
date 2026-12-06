package org.offark.app.maps

import org.offark.app.kit.KitSizes
import kotlin.math.abs
import kotlin.math.ln
import kotlin.math.pow
import kotlin.math.roundToLong

/** What the phone would download for a place: the zoom it can cut, the bytes at that zoom and whether they were measured. */
data class PlaceSize(val bytes: Long, val maxZoom: Int, val measured: Boolean)

/**
 * Map sizes before the exact one is known (owner request, 18 nov 2026: sizes outside Spain were guesses).
 *
 * - Places of the world list: the size measured by tools/maps/measure-sizes.mjs on the Protomaps build (sum of
 *   the tile lengths in the archive's directory, within ~3 % of `pmtiles extract --dry-run`), also at the
 *   lower zoom the phone uses for huge areas. The build grows a little each day, so it is still "aprox.".
 * - A zone around the user ("Mi zona actual"): [estimateZone], from the measured place around its centre
 *   whose area is closest (on 1 450 zones of 25–200 km around cities and regions of the world: median error
 *   ×1.2–1.4, 80 % within ×2; the old "country density × 2" was ×1.9, half within ×2).
 * - [fit]: the free-space check with that uncertainty, for the phone or the SD card chosen.
 */
object MapSizes {
    /** A smaller zone is denser than its place on average (the place's centre is a city): area^0.8, fitted. */
    const val SMALLER_EXPONENT = 0.8

    /** Uncertainty of a measured size (build-to-build growth, the extract's directory) and of an estimate. */
    const val MEASURED_FACTOR = 1.05
    const val ESTIMATED_FACTOR = 1.5

    /** Size of [p] at the zoom the phone can cut; [catalogZ15Mb]: the catalogue's dry-run size of the same box, if any. */
    fun placeSize(p: Place, catalogZ15Mb: Double? = null): PlaceSize {
        val z = KitSizes.phoneMaxZoom(p.bbox)
        val z15 = catalogZ15Mb?.let { mbToBytes(it) } ?: p.bytes
        val measured = catalogZ15Mb != null || p.measured
        return when {
            z >= 15 -> PlaceSize(z15, 15, measured)
            p.phoneZoom == z && p.phoneMb != null -> PlaceSize(mbToBytes(p.phoneMb), z, p.measured)
            else -> PlaceSize(KitSizes.bytesAtZoom(z15, z), z, false)
        }
    }

    /**
     * Estimated z15 extract of a custom [bbox] (a zone around the user): among the places that hold its centre,
     * the one whose area is closest; scaled by area^[SMALLER_EXPONENT] when the zone is smaller, linearly when
     * bigger. Null when no place holds the centre (open sea).
     */
    fun estimateZone(list: PlaceList, bbox: List<Double>): Long? {
        if (bbox.size != 4) return null
        val area = KitSizes.areaKm2(bbox).coerceAtLeast(1.0)
        val lat = (bbox[1] + bbox[3]) / 2
        val lon = (bbox[0] + bbox[2]) / 2
        val best = list.all.asSequence()
            .filter { (it.kind == PlaceKind.COUNTRY || it.kind == PlaceKind.REGION || it.kind == PlaceKind.CITY) && it.mb > 0 && it.contains(lat, lon) }
            .minByOrNull { abs(ln(KitSizes.areaKm2(it.bbox).coerceAtLeast(1.0) / area)) } ?: return null
        val pArea = KitSizes.areaKm2(best.bbox).coerceAtLeast(1.0)
        val ratio = area / pArea
        val bytes = best.bytes * if (ratio < 1) ratio.pow(SMALLER_EXPONENT) else ratio
        return bytes.toLong().coerceAtLeast(1_000_000)
    }

    enum class Fit { FITS, MAYBE, NO }

    /**
     * Whether [bytes] (+ [margin]) fits in [freeBytes] of the chosen volume, honest about the size being
     * approximate: FITS even if it is [MEASURED_FACTOR]/[ESTIMATED_FACTOR] bigger, NO even if that much
     * smaller, MAYBE in between (the exact size is checked once the download is planned). Unknown free
     * space (< 0) counts as FITS.
     */
    fun fit(bytes: Long, measured: Boolean, freeBytes: Long, margin: Long = 0): Fit {
        if (freeBytes < 0) return Fit.FITS
        val f = if (measured) MEASURED_FACTOR else ESTIMATED_FACTOR
        return when {
            bytes * f + margin <= freeBytes -> Fit.FITS
            bytes / f + margin > freeBytes -> Fit.NO
            else -> Fit.MAYBE
        }
    }

    private fun mbToBytes(mb: Double): Long = (mb * 1_000_000).roundToLong()
}
