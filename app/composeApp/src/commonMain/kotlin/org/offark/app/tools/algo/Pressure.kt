package org.offark.app.tools.algo

import kotlin.math.abs
import kotlin.math.pow

/** One barometer reading (hPa) at a wall-clock time (epoch ms). */
data class PressureSample(val timeMillis: Long, val hPa: Double)

/**
 * Barometer and altimeter maths (F30). International Standard Atmosphere formula; pressure tendency
 * over 3 hours with the usual meteorological wording (WMO code 0200 / Met Office "pressure tendency":
 * steady < 0.1 hPa, slowly 0.1–1.5, (no adverb) 1.6–3.5, quickly 3.6–6.0, very rapidly > 6.0).
 * The weather hint is the classic barometer rule: a fall of 3.6 hPa or more in 3 h often comes before
 * strong wind or a storm. It is a hint, not a forecast.
 */
object Pressure {
    const val STANDARD_HPA = 1013.25
    private const val K = 44330.77
    private const val E = 0.190263

    /** Altitude (m) from pressure [hPa] given the sea-level pressure [qnh]. */
    fun altitude(hPa: Double, qnh: Double = STANDARD_HPA): Double = K * (1 - (hPa / qnh).pow(E))

    /** Sea-level pressure (QNH) that makes [hPa] read as [altitudeM]: calibrate with a known altitude. */
    fun qnhFor(hPa: Double, altitudeM: Double): Double = hPa / (1 - altitudeM / K).pow(1 / E)

    enum class Direction { RISING, FALLING, STEADY }
    enum class Rate { STEADY, SLOW, NORMAL, QUICK, VERY_QUICK }
    enum class Hint { STORM, WORSE, SAME, BETTER }

    data class Trend(
        /** Change over 3 h (hPa); extrapolated when the readings span less ([spanMs]). */
        val change3h: Double,
        val spanMs: Long,
        val direction: Direction,
        val rate: Rate,
        val hint: Hint,
    ) {
        /** True when the readings span less than ~2.5 h, so the 3 h figure is an extrapolation. */
        val approximate: Boolean get() = spanMs < 150 * 60_000L
    }

    fun rateOf(change3h: Double): Rate {
        val a = abs(change3h)
        return when {
            a < 0.1 -> Rate.STEADY
            a < 1.6 -> Rate.SLOW
            a < 3.6 -> Rate.NORMAL
            a <= 6.0 -> Rate.QUICK
            else -> Rate.VERY_QUICK
        }
    }

    fun classify(change3h: Double, spanMs: Long = 3 * 3_600_000L): Trend {
        val rate = rateOf(change3h)
        val dir = when {
            rate == Rate.STEADY -> Direction.STEADY
            change3h > 0 -> Direction.RISING
            else -> Direction.FALLING
        }
        val hint = when {
            dir == Direction.FALLING && rate >= Rate.QUICK -> Hint.STORM
            dir == Direction.FALLING && rate == Rate.NORMAL -> Hint.WORSE
            dir == Direction.RISING && rate >= Rate.NORMAL -> Hint.BETTER
            else -> Hint.SAME
        }
        return Trend(change3h, spanMs, dir, rate, hint)
    }

    /** Minimum span of readings needed to show a trend. */
    const val MIN_SPAN_MS = 60 * 60_000L
    private const val WINDOW_MS = 3 * 3_600_000L
    private const val AVG_MS = 10 * 60_000L

    /**
     * Trend from [samples] (any order): compares the average of the last 10 min with the average of
     * the 10 min starting at the oldest reading not older than 3 h. Null if the readings span < 1 h.
     */
    fun trend(samples: List<PressureSample>): Trend? {
        if (samples.size < 2) return null
        val sorted = samples.sortedBy { it.timeMillis }
        val last = sorted.last().timeMillis
        val window = sorted.filter { it.timeMillis >= last - WINDOW_MS - 5 * 60_000L }
        val first = window.first().timeMillis
        val span = last - first
        if (span < MIN_SPAN_MS) return null
        val end = window.filter { it.timeMillis >= last - AVG_MS }.map { it.hPa }.average()
        val start = window.filter { it.timeMillis <= first + AVG_MS }.map { it.hPa }.average()
        val change = (end - start) * WINDOW_MS / span
        return classify(change, span)
    }

    /**
     * Zambretti forecaster (Negretti & Zambra, 1915), the simplified form used by most weather-station
     * firmware: sea-level pressure [seaHPa] and the 3 h [direction] give a number 1–32, folded here into
     * a few plain outlooks. Good for the next ~12 h in temperate latitudes; a hint, not a forecast.
     * Northern-hemisphere seasonal tweak (Beteljuice): rising in summer counts as a little better,
     * falling in winter as a little worse; [month] 1–12, [south] flips the seasons.
     */
    enum class Outlook { SETTLED, FINE_WORSENING, FAIR_SHOWERS, SHOWERY, IMPROVING, UNSETTLED, VERY_UNSETTLED, STORMY }

    fun zambrettiNumber(seaHPa: Double, direction: Direction, month: Int = 0, south: Boolean = false): Int {
        val m = if (south && month in 1..12) (month + 5) % 12 + 1 else month
        val summer = m in 4..9
        val winter = m == 12 || m in 1..2
        return when (direction) {
            Direction.FALLING -> (127 - 0.12 * seaHPa + (if (winter) 1 else 0)).roundTo().coerceIn(1, 9)
            Direction.STEADY -> (144 - 0.13 * seaHPa).roundTo().coerceIn(10, 19)
            Direction.RISING -> (185 - 0.16 * seaHPa - (if (summer) 1 else 0)).roundTo().coerceIn(20, 32)
        }
    }

    fun outlook(z: Int): Outlook = when (z) {
        1, 2, 10, 11, 20, 21 -> Outlook.SETTLED
        3, 4 -> Outlook.FINE_WORSENING
        12, 13, 24 -> Outlook.FAIR_SHOWERS
        5, 6, 7, 14, 15 -> Outlook.SHOWERY
        22, 23, 25, 26, 27, 28 -> Outlook.IMPROVING
        8, 16, 17, 29 -> Outlook.UNSETTLED
        9, 18, 30 -> Outlook.VERY_UNSETTLED
        else -> Outlook.STORMY
    }

    private fun Double.roundTo(): Int = kotlin.math.round(this).toInt()

    /** Minimum time between stored readings. */
    const val LOG_INTERVAL_MS = 10 * 60_000L
    /** Readings older than this are dropped. */
    const val KEEP_MS = 48 * 3_600_000L

    /**
     * Adds [s] to the log if the newest stored reading is at least [LOG_INTERVAL_MS] older (or newer:
     * the clock went back), and drops readings older than [KEEP_MS]. Returns the new list (oldest first).
     */
    fun append(log: List<PressureSample>, s: PressureSample): List<PressureSample> {
        val newest = log.maxByOrNull { it.timeMillis }
        val keep = log.filter { it.timeMillis in (s.timeMillis - KEEP_MS)..s.timeMillis }
        return if (newest == null || s.timeMillis - newest.timeMillis >= LOG_INTERVAL_MS || s.timeMillis < newest.timeMillis) {
            (keep + s).sortedBy { it.timeMillis }
        } else keep.sortedBy { it.timeMillis }
    }

    /** Compact text form "time:hPa;time:hPa" (stored in plain preferences: not personal data). */
    fun encode(log: List<PressureSample>): String = log.joinToString(";") { "${it.timeMillis}:${(it.hPa * 100).toLong() / 100.0}" }

    fun decode(s: String?): List<PressureSample> = s?.split(';')?.mapNotNull { r ->
        val t = r.substringBefore(':').toLongOrNull()
        val p = r.substringAfter(':', "").toDoubleOrNull()
        if (t != null && p != null) PressureSample(t, p) else null
    }.orEmpty()
}
