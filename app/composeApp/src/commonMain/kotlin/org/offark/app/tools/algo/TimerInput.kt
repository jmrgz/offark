package org.offark.app.tools.algo

import kotlin.math.roundToInt

/**
 * Minutes + seconds for the countdown timer (owner feedback 18 Nov 2026: "que deje indicar segundos").
 * Minutes may be decimal ("1,5"); seconds are whole, 0–59. Empty fields count as 0.
 */
object TimerInput {
    const val MAX_SECONDS = 24 * 3600

    /** Total seconds from the two fields, or null if a field is invalid or the total is 0 or over 24 h. */
    fun seconds(minutes: String, seconds: String): Int? {
        val m = if (minutes.isBlank()) 0.0 else Coords.parseNumber(minutes) ?: return null
        val s = if (seconds.isBlank()) 0 else seconds.trim().toIntOrNull() ?: return null
        if (m < 0 || s !in 0..59) return null
        val total = (m * 60).roundToInt() + s
        return total.takeIf { it in 1..MAX_SECONDS }
    }

    /**
     * Deep link `tool:temporizador?min=…&seg=…` (also `sec=`, `s=`): total seconds, or null when the
     * link gives no (valid) time. `min` alone keeps working as before (`min=1.5` = 1 min 30 s).
     */
    fun prefill(params: Map<String, String>): Int? {
        val m = params["min"]?.let { Coords.parseNumber(it) }
        val s = (params["seg"] ?: params["sec"] ?: params["s"])?.let { Coords.parseNumber(it) }
        if (m == null && s == null) return null
        if ((m ?: 0.0) < 0 || (s ?: 0.0) < 0) return null
        val total = ((m ?: 0.0) * 60 + (s ?: 0.0)).roundToInt()
        return total.takeIf { it in 1..MAX_SECONDS }
    }

    /** Splits a total into the (minutes, seconds) shown in the two fields. */
    fun split(total: Int): Pair<Int, Int> = total / 60 to total % 60

    /** "45 s", "5 min", "2 min 30 s" (used as the default timer name). */
    fun label(total: Int): String {
        val (m, s) = split(total)
        return when {
            m == 0 -> "$s s"
            s == 0 -> "$m min"
            else -> "$m min $s s"
        }
    }
}
