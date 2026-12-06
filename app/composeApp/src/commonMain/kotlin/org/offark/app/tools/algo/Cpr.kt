package org.offark.app.tools.algo

import kotlin.math.floor

/** What the CPR metronome shows/sounds at a given moment. */
data class CprState(
    /** 1-based compression number inside the current cycle (or since start if there are no cycles). */
    val count: Int,
    /** Completed 30:2 cycles. */
    val cycle: Int,
    /** True during the ventilation pause. */
    val inPause: Boolean,
    /** Milliseconds since the current beat started (0 in a pause). */
    val phaseMs: Double,
    /** Milliseconds left in the pause (0 when not in a pause). */
    val pauseLeftMs: Double,
)

/**
 * Timing of the CPR metronome. Shared by the audio engine (sample-accurate clicks) and the UI
 * (pulse, counter), so sound and picture follow the same schedule.
 * [compressionsPerCycle] = null: continuous compressions (hands-only CPR).
 */
data class CprPlan(val bpm: Int = 110, val compressionsPerCycle: Int? = null, val pauseMs: Double = 5000.0) {
    val periodMs: Double get() = 60000.0 / bpm

    fun at(elapsedMs: Double): CprState {
        val e = if (elapsedMs < 0) 0.0 else elapsedMs
        val n = compressionsPerCycle
        if (n == null) {
            val beat = floor(e / periodMs)
            return CprState(beat.toInt() + 1, 0, false, e - beat * periodMs, 0.0)
        }
        val active = n * periodMs
        val cycleLen = active + pauseMs
        val c = floor(e / cycleLen)
        val r = e - c * cycleLen
        return if (r < active) {
            val beat = floor(r / periodMs)
            CprState(beat.toInt() + 1, c.toInt(), false, r - beat * periodMs, 0.0)
        } else {
            CprState(n, c.toInt() + 1, true, 0.0, cycleLen - r)
        }
    }

    /** True while a click should sound (the first [clickMs] of each beat). */
    fun clickAt(elapsedMs: Double, clickMs: Double = 30.0): Boolean {
        val s = at(elapsedMs)
        return !s.inPause && s.phaseMs < clickMs
    }

    /**
     * "Ding-dong" at the start of each 30:2 pause, so the rescuer knows without looking that it is
     * time for the 2 breaths: (frequency in Hz, gain 0–1 with 5 ms ramps), or null when silent.
     */
    fun pauseCueAt(elapsedMs: Double): Pair<Int, Double>? {
        if (compressionsPerCycle == null) return null
        val s = at(elapsedMs)
        if (!s.inPause) return null
        val d = pauseMs - s.pauseLeftMs
        for ((start, len, hz) in PAUSE_CUE) {
            val x = d - start
            if (x >= 0 && x < len) return hz to minOf(1.0, x / 5.0, (len - x) / 5.0)
        }
        return null
    }

    companion object {
        /** (start ms in the pause, length ms, Hz) */
        val PAUSE_CUE = listOf(Triple(0.0, 220.0, 880), Triple(300.0, 320.0, 660))
    }
}
