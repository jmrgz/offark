package org.offark.app.tools.algo

import kotlin.math.PI
import kotlin.math.asin
import kotlin.math.atan
import kotlin.math.atan2
import kotlin.math.ceil
import kotlin.math.sqrt
import kotlin.math.tan

/** Acceleration (m/s²) in SCREEN axes: x to the right, y to the top of the screen, z out of it. */
data class Vec3(val x: Double, val y: Double, val z: Double) {
    val norm: Double get() = sqrt(x * x + y * y + z * z)
}

/**
 * Level, inclinometer and tree height (F31d). The accelerometer at rest reads +g pointing UP, so a
 * phone lying flat reads z = +9.8 and one held upright reads y = +9.8.
 */
object Level {
    private const val DEG = 180.0 / PI

    /** Bubble tilt (deg) of a phone lying flat: left/right ([first]) and top/bottom ([second]). */
    fun flatTilt(g: Vec3): Pair<Double, Double> {
        val n = g.norm.takeIf { it > 0.1 } ?: return 0.0 to 0.0
        return asin((g.x / n).coerceIn(-1.0, 1.0)) * DEG to asin((g.y / n).coerceIn(-1.0, 1.0)) * DEG
    }

    /** Angle (deg, 0..90) between the phone's back and the horizontal: the slope of a surface it lies on. */
    fun surfaceSlope(g: Vec3): Double {
        val horizontal = sqrt(g.x * g.x + g.y * g.y)
        return atan2(horizontal, kotlin.math.abs(g.z)) * DEG
    }

    /**
     * Phone standing on one of its edges (screen vertical): signed angle (deg, -45..45) of that edge
     * from the horizontal. 0 = level.
     */
    fun edgeTilt(g: Vec3): Double {
        val a = atan2(g.x, g.y) * DEG // 0 when standing on the bottom edge
        var d = (a + 45) % 90
        if (d < 0) d += 90
        return d - 45
    }

    /**
     * Elevation (deg, -90..90) of the line along the top edge of the phone, for sighting: aim the top
     * edge at the treetop. Positive above the horizontal.
     */
    fun sightAngle(g: Vec3): Double {
        val n = g.norm.takeIf { it > 0.1 } ?: return 0.0
        return asin((g.y / n).coerceIn(-1.0, 1.0)) * DEG
    }

    /** Slope as a percentage (rise / run × 100) for an angle in degrees. */
    fun percent(deg: Double): Double = tan(deg / DEG) * 100

    /** Angle (deg) for a slope given as a percentage. */
    fun degreesOf(percent: Double): Double = atan(percent / 100) * DEG

    /**
     * Height (m) by the inclinometer method, standing [distanceM] from the base on level ground:
     * angle to the top and angle to the base (negative when looking down).
     */
    fun heightTwoAngles(distanceM: Double, topDeg: Double, baseDeg: Double): Double =
        distanceM * (tan(topDeg / DEG) - tan(baseDeg / DEG))

    /** Same, with only the top angle plus the observer's eye height (flat ground). */
    fun heightWithEye(distanceM: Double, topDeg: Double, eyeM: Double): Double =
        distanceM * tan(topDeg / DEG) + eyeM
}

/** Walking distance by steps (F31f). */
object Steps {
    /** Rough walking step length (m) from body height: 0.415 × height. Calibrate for better results. */
    fun lengthFromHeight(heightCm: Double): Double = 0.415 * heightCm / 100

    /** Calibrated step length from a walk of known [distanceM] in [steps]. */
    fun calibrate(distanceM: Double, steps: Int): Double? = if (steps > 0 && distanceM > 0) distanceM / steps else null

    fun distance(steps: Int, stepLengthM: Double): Double = steps * stepLengthM

    /** Steps needed for [distanceM]. */
    fun stepsFor(distanceM: Double, stepLengthM: Double): Int = if (stepLengthM <= 0) 0 else ceil(distanceM / stepLengthM).toInt()
}
