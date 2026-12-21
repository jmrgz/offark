package org.offark.app.tools.algo

import kotlin.math.abs
import kotlin.math.pow
import kotlin.math.sqrt

/**
 * Metal detector with the compass sensor (idea from Trail Sense, MIT; own code): iron and steel bend the Earth's
 * magnetic field (25-65 µT) near the phone. The field is learnt where there is no metal, then any change over
 * the threshold is "metal". Only magnetic metals (iron, steel, nickel), and only a few centimetres away.
 */
class MetalDetector(var thresholdUt: Double = 8.0) {
    private val learn = ArrayList<Double>()
    var baseline: Double? = null
        private set
    private var smooth: Double? = null

    /** Feeds one reading; returns the change from the learnt field in µT (null while learning). */
    fun add(fieldUt: Double): Double? {
        val s = smooth?.let { it * 0.6 + fieldUt * 0.4 } ?: fieldUt
        smooth = s
        val b = baseline
        if (b == null) {
            learn += fieldUt
            if (learn.size >= LEARN_SAMPLES) baseline = learn.sorted()[learn.size / 2]
            return null
        }
        return abs(s - b)
    }

    /** Learns the field again from the next readings (move the phone away from any metal first). */
    fun recalibrate() { learn.clear(); baseline = null; smooth = null }

    fun detected(delta: Double?): Boolean = delta != null && delta >= thresholdUt

    /** Beep interval: faster the stronger the change (2.5 s at the threshold, 0.1 s at 10× it). */
    fun beepEveryMs(delta: Double): Long {
        val r = (delta / thresholdUt).coerceIn(1.0, 10.0)
        return (2_500 / r.pow(1.4)).toLong().coerceAtLeast(100)
    }

    companion object { const val LEARN_SAMPLES = 25 }
}

/**
 * Metal detector, "new" mode (F83, owner 20 dec 2026: try it, drop it if worse): compares the whole field VECTOR in
 * fixed room axes (see Device.magneticWorld), not only its strength, so iron that bends the field sideways counts
 * and turning the phone does not. The learnt field follows slow drift (gyroscope yaw, temperature) while nothing is
 * detected. With [auto] the threshold sits at 5 times the measured noise of this phone (never under 1 µT).
 */
class MetalDetector3D(var manualThresholdUt: Double = 8.0, var auto: Boolean = true) {
    private val learn = ArrayList<Vec3>()
    private var base: Vec3? = null
    private var smooth: Vec3? = null
    private var noiseVar = 0.0
    val learning: Boolean get() = base == null

    /** Noise of this phone's sensor (µT, RMS), once learnt. */
    val noiseUt: Double get() = sqrt(noiseVar)

    val thresholdUt: Double get() = if (auto && base != null) maxOf(MIN_AUTO_UT, NOISE_FACTOR * noiseUt) else manualThresholdUt

    /** Feeds one reading; returns the change from the learnt field in µT (null while learning). */
    fun add(v: Vec3): Double? {
        val sm = smooth?.let { Vec3(it.x * 0.7 + v.x * 0.3, it.y * 0.7 + v.y * 0.3, it.z * 0.7 + v.z * 0.3) } ?: v
        smooth = sm
        val b = base
        if (b == null) {
            learn += sm
            if (learn.size >= LEARN_SAMPLES) {
                val m = Vec3(learn.sumOf { it.x } / learn.size, learn.sumOf { it.y } / learn.size, learn.sumOf { it.z } / learn.size)
                base = m
                noiseVar = learn.sumOf { d2(it, m) } / learn.size
            }
            return null
        }
        val d = sqrt(d2(sm, b))
        // Slow follow of sensor drift, only while the change is well below the threshold. The noise level is learnt
        // once, while standing still: re-learning it live let a slowly approaching piece of iron raise the threshold
        // in front of it, so after a few passes it never beeped (seen on a real phone, 21 Dec).
        if (d < thresholdUt * FOLLOW_BELOW) {
            base = Vec3(b.x + (sm.x - b.x) * FOLLOW, b.y + (sm.y - b.y) * FOLLOW, b.z + (sm.z - b.z) * FOLLOW)
        }
        return d
    }

    fun recalibrate() { learn.clear(); base = null; smooth = null; noiseVar = 0.0 }

    fun detected(delta: Double?): Boolean = delta != null && delta >= thresholdUt

    fun beepEveryMs(delta: Double): Long {
        val r = (delta / thresholdUt).coerceIn(1.0, 10.0)
        return (2_500 / r.pow(1.4)).toLong().coerceAtLeast(100)
    }

    private fun d2(a: Vec3, b: Vec3): Double { val x = a.x - b.x; val y = a.y - b.y; val z = a.z - b.z; return x * x + y * y + z * z }

    companion object {
        const val LEARN_SAMPLES = 50
        const val MIN_AUTO_UT = 1.0
        const val NOISE_FACTOR = 5.0
        const val FOLLOW = 0.001
        const val FOLLOW_BELOW = 0.4
    }
}

/**
 * Lightning distance by "flash to bang" (Trail Sense has the same tool; own code): sound travels about 343 m/s,
 * about 3 seconds per kilometre. The 30-30 rule: thunder within 30 s (about 10 km) means shelter now, and
 * wait 30 minutes after the last thunder before going out.
 */
object Lightning {
    const val SOUND_MS = 343.0
    const val SHELTER_S = 30.0
    const val WAIT_AFTER_MIN = 30

    fun distanceKm(seconds: Double): Double = seconds * SOUND_MS / 1000.0

    enum class Trend { CLOSER, FARTHER, SAME }

    /** Compared with the previous strike: more than 0.5 km difference counts. */
    fun trend(prevKm: Double, nowKm: Double): Trend = when {
        nowKm < prevKm - 0.5 -> Trend.CLOSER
        nowKm > prevKm + 0.5 -> Trend.FARTHER
        else -> Trend.SAME
    }

    fun shelter(seconds: Double): Boolean = seconds <= SHELTER_S
}

/**
 * Wind chill and heat index (US National Weather Service / Environment Canada formulas) and the temperature at
 * another altitude (standard atmosphere, 6.5 °C per km). Trail Sense has a similar calculator; own code.
 */
object FeelsLike {
    /** Wind chill in °C, or null outside its range (over 10 °C or wind under 4.8 km/h: it does not apply). */
    fun windChill(tC: Double, windKmh: Double): Double? {
        if (tC > 10.0 || windKmh < 4.8) return null
        val v = windKmh.pow(0.16)
        return 13.12 + 0.6215 * tC - 11.37 * v + 0.3965 * tC * v
    }

    /** Heat index in °C (Rothfusz with the NWS adjustments), or null when it does not apply (under 27 °C). */
    fun heatIndex(tC: Double, rh: Double): Double? {
        if (tC < 26.7) return null
        val t = tC * 9 / 5 + 32
        val simple = 0.5 * (t + 61.0 + (t - 68.0) * 1.2 + rh * 0.094)
        var hi = if ((simple + t) / 2 < 80) simple else {
            -42.379 + 2.04901523 * t + 10.14333127 * rh - 0.22475541 * t * rh - 0.00683783 * t * t -
                0.05481717 * rh * rh + 0.00122874 * t * t * rh + 0.00085282 * t * rh * rh - 0.00000199 * t * t * rh * rh
        }
        if (rh < 13 && t in 80.0..112.0) hi -= (13 - rh) / 4 * sqrt((17 - abs(t - 95)) / 17)
        else if (rh > 85 && t in 80.0..87.0) hi += (rh - 85) / 10 * ((87 - t) / 5)
        return (hi - 32) * 5 / 9
    }

    enum class Heat { CAUTION, EXTREME_CAUTION, DANGER, EXTREME_DANGER }

    /** NWS heat-index bands in °C. */
    fun heatBand(hiC: Double): Heat? = when {
        hiC >= 54 -> Heat.EXTREME_DANGER
        hiC >= 41 -> Heat.DANGER
        hiC >= 32 -> Heat.EXTREME_CAUTION
        hiC >= 27 -> Heat.CAUTION
        else -> null
    }

    enum class Cold { COLD, FROSTBITE_30MIN, FROSTBITE_10MIN, FROSTBITE_5MIN }

    /** Environment Canada wind-chill bands: frostbite in 10-30 min from -28, in under 10 from -40, under 5 from -48. */
    fun coldBand(wcC: Double): Cold? = when {
        wcC <= -48 -> Cold.FROSTBITE_5MIN
        wcC <= -40 -> Cold.FROSTBITE_10MIN
        wcC <= -28 -> Cold.FROSTBITE_30MIN
        wcC <= -10 -> Cold.COLD
        else -> null
    }

    /** Temperature at [toM] metres from [tC] measured at [fromM] metres (6.5 °C less per 1000 m up). */
    fun atAltitude(tC: Double, fromM: Double, toM: Double): Double = tC - (toM - fromM) * 0.0065
}
