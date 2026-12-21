package org.offark.app.tools.algo

import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class FieldToolsTest {
    private fun near(a: Double?, b: Double, tol: Double) = assertTrue(a != null && abs(a - b) <= tol, "$a != $b ± $tol")

    @Test
    fun vectorDetectorSeesSidewaysChangesAndSetsItsOwnThreshold() {
        val m = MetalDetector3D()
        val rnd = kotlin.random.Random(1)
        fun noisy(x: Double, y: Double, z: Double) = Vec3(x + rnd.nextDouble(-0.4, 0.4), y + rnd.nextDouble(-0.4, 0.4), z + rnd.nextDouble(-0.4, 0.4))
        repeat(MetalDetector3D.LEARN_SAMPLES) { assertNull(m.add(noisy(0.0, 20.0, -40.0))) }
        assertTrue(m.thresholdUt in 1.0..2.0, "auto ${m.thresholdUt}")
        var d: Double? = null
        repeat(30) { d = m.add(noisy(0.0, 20.0, -40.0)) }
        assertFalse(m.detected(d), "quiet $d")
        // iron bends the field 4 µT sideways: the strength barely changes (44.72 → 44.90), the vector does
        repeat(20) { d = m.add(noisy(4.0, 20.0, -40.0)) }
        assertTrue(m.detected(d), "sideways $d")
        m.auto = false; m.manualThresholdUt = 8.0
        assertFalse(m.detected(d))
    }

    @Test
    fun vectorDetectorStillSeesASlowApproachAfterManyPasses() {
        val m = MetalDetector3D()
        val rnd = kotlin.random.Random(2)
        fun noisy(x: Double) = Vec3(x + rnd.nextDouble(-0.4, 0.4), 20.0 + rnd.nextDouble(-0.4, 0.4), -40.0 + rnd.nextDouble(-0.4, 0.4))
        repeat(MetalDetector3D.LEARN_SAMPLES) { m.add(noisy(0.0)) }
        val t0 = m.thresholdUt
        // ten passes: a key brought in slowly over 4 s (50 Hz) to 5 µT, then taken away
        repeat(10) { pass ->
            var seen = false
            for (i in 0..200) { if (m.detected(m.add(noisy(5.0 * i / 200)))) seen = true }
            for (i in 200 downTo 0) m.add(noisy(5.0 * i / 200))
            repeat(100) { m.add(noisy(0.0)) }
            assertTrue(seen, "pass $pass, threshold ${m.thresholdUt}")
        }
        assertEquals(t0, m.thresholdUt)
    }

    @Test
    fun vectorDetectorRetunesAfterASensorJump() {
        // the rotation sensor resets its heading: the field jumps 4 µT and stays. "Metal" at first, quiet within ~25 s
        val m = MetalDetector3D()
        val rnd = kotlin.random.Random(3)
        fun noisy(x: Double) = Vec3(x + rnd.nextDouble(-0.4, 0.4), 20.0 + rnd.nextDouble(-0.4, 0.4), -40.0 + rnd.nextDouble(-0.4, 0.4))
        repeat(MetalDetector3D.LEARN_SAMPLES) { m.add(noisy(0.0)) }
        var d: Double? = null
        repeat(50) { d = m.add(noisy(4.0)) }
        assertTrue(m.detected(d), "jump seen $d")
        repeat(50 * 25) { d = m.add(noisy(4.0)) }
        assertFalse(m.detected(d), "still metal $d")
        // and it still finds iron afterwards
        repeat(30) { d = m.add(noisy(8.0)) }
        assertTrue(m.detected(d), "after retune $d")
    }

    @Test
    fun lightningThreeSecondsPerKilometre() {
        near(Lightning.distanceKm(3.0), 1.03, 0.01)
        near(Lightning.distanceKm(30.0), 10.3, 0.05)
        assertTrue(Lightning.shelter(25.0)); assertFalse(Lightning.shelter(40.0))
        assertEquals(Lightning.Trend.CLOSER, Lightning.trend(8.0, 5.0))
        assertEquals(Lightning.Trend.SAME, Lightning.trend(5.0, 5.2))
    }

    @Test
    fun windChillMatchesTheCanadianTable() {
        // Environment Canada table: -20 °C with 30 km/h → -33; -10 °C with 20 km/h → -18; 0 °C with 10 km/h → -3
        near(FeelsLike.windChill(-20.0, 30.0), -32.6, 0.5)
        near(FeelsLike.windChill(-10.0, 20.0), -17.9, 0.5)
        near(FeelsLike.windChill(0.0, 10.0), -3.3, 0.5)
        assertNull(FeelsLike.windChill(15.0, 30.0)); assertNull(FeelsLike.windChill(-5.0, 2.0))
        assertEquals(FeelsLike.Cold.FROSTBITE_30MIN, FeelsLike.coldBand(-30.0))
    }

    @Test
    fun heatIndexMatchesTheNwsChart() {
        // NWS chart: 90 °F 60 % → 100 °F (37.8 °C); 100 °F 50 % → 118 °F (47.8 °C); 86 °F 40 % → 85 °F (29.4 °C)
        near(FeelsLike.heatIndex(32.22, 60.0), 37.8, 0.7)
        near(FeelsLike.heatIndex(37.78, 50.0), 47.8, 0.7)
        near(FeelsLike.heatIndex(30.0, 40.0), 29.4, 0.7)
        assertNull(FeelsLike.heatIndex(22.0, 80.0))
        assertEquals(FeelsLike.Heat.DANGER, FeelsLike.heatBand(45.0))
    }

    @Test
    fun altitudeLapseRate() {
        near(FeelsLike.atAltitude(20.0, 500.0, 2500.0), 7.0, 0.01)
    }
}
