package org.offark.app.tools.algo

/**
 * Storm warning in the background (F69): the barometer is read every ~15 min while OffArk is closed and a notice
 * is shown when the pressure falls quickly (the Barómetro's STORM hint: 3.6 hPa or more in 3 h). Only on a real
 * span (2 h of readings or more, not an extrapolation from a few minutes), and at most once every 6 h.
 */
object StormWatch {
    const val PERIOD_MS = 15 * 60_000L
    const val QUIET_MS = 6 * 3_600_000L
    private const val MIN_SPAN_MS = 2 * 3_600_000L

    fun shouldWarn(trend: Pressure.Trend?, lastWarnedAt: Long, now: Long): Boolean =
        trend != null && trend.hint == Pressure.Hint.STORM && trend.spanMs >= MIN_SPAN_MS && now - lastWarnedAt >= QUIET_MS
}
