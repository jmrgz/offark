package org.offark.app.tools.algo

import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.sin

object Angles {
    /** 0 <= result < 360 */
    fun normalize(deg: Double): Double {
        val r = deg % 360.0
        return if (r < 0) r + 360.0 else r
    }

    /** Signed smallest difference b - a in (-180, 180]. */
    fun diff(a: Double, b: Double): Double {
        var d = normalize(b - a)
        if (d > 180) d -= 360
        return d
    }

    private val CARDINALS = listOf("N", "NE", "E", "SE", "S", "SW", "W", "NW")

    /** 8-point cardinal; [west] lets Spanish show "O" (oeste) instead of "W". */
    fun cardinal(deg: Double, west: String = "W"): String {
        val i = floor((normalize(deg) + 22.5) / 45.0).toInt() % 8
        return CARDINALS[i].replace("W", west)
    }

    /**
     * Decimal year for an epoch-millisecond instant (UTC), e.g. 2026-07-02 -> ~2026.5.
     * Uses the civil-from-days algorithm (H. Hinnant), no platform date API.
     */
    fun decimalYear(epochMillis: Long): Double {
        val dayFloat = epochMillis / 86_400_000.0
        val days = floor(dayFloat).toLong()
        val year = civilYear(days)
        val start = daysFromCivil(year, 1, 1)
        val end = daysFromCivil(year + 1, 1, 1)
        return year + (dayFloat - start) / (end - start)
    }

    private fun civilYear(z0: Long): Long {
        val z = z0 + 719468
        val era = (if (z >= 0) z else z - 146096) / 146097
        val doe = z - era * 146097
        val yoe = (doe - doe / 1460 + doe / 36524 - doe / 146096) / 365
        val y = yoe + era * 400
        val doy = doe - (365 * yoe + yoe / 4 - yoe / 100)
        val mp = (5 * doy + 2) / 153
        val m = if (mp < 10) mp + 3 else mp - 9
        return if (m <= 2) y + 1 else y
    }

    fun daysFromCivil(y0: Long, m: Int, d: Int): Long {
        val y = if (m <= 2) y0 - 1 else y0
        val era = (if (y >= 0) y else y - 399) / 400
        val yoe = y - era * 400
        val mp = if (m > 2) m - 3 else m + 9
        val doy = (153 * mp + 2) / 5 + d - 1
        val doe = yoe * 365 + yoe / 4 - yoe / 100 + doy
        return era * 146097 + doe - 719468
    }
}

/**
 * Low-pass filter for compass headings. Filters sin/cos (never raw degrees), so 359 -> 0 does not
 * swing the needle all the way round.
 */
class AngleSmoother(private val alpha: Double = 0.15) {
    private var s = 0.0
    private var c = 0.0
    private var init = false

    fun update(deg: Double): Double {
        val r = deg * PI / 180
        if (!init) {
            s = sin(r); c = cos(r); init = true
        } else {
            s += alpha * (sin(r) - s)
            c += alpha * (cos(r) - c)
        }
        return Angles.normalize(atan2(s, c) * 180 / PI)
    }

    fun reset() { init = false }
}
