package org.offark.app.tools.algo

import kotlin.math.sqrt
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class PressureTest {
    @Test
    fun altitudeFromPressure() {
        assertEquals(0.0, Pressure.altitude(1013.25), 0.01)
        // ISA: 898.75 hPa at ~1000 m, 795.0 hPa at ~2000 m
        assertEquals(1000.0, Pressure.altitude(898.75), 5.0)
        assertEquals(2000.0, Pressure.altitude(795.0), 5.0)
        // a higher QNH means the same reading is higher up
        assertTrue(Pressure.altitude(950.0, 1020.0) > Pressure.altitude(950.0, 1013.25))
    }

    @Test
    fun qnhRoundTrip() {
        val q = Pressure.qnhFor(935.0, 650.0) // Madrid-like
        assertEquals(650.0, Pressure.altitude(935.0, q), 0.01)
        assertEquals(1013.25, Pressure.qnhFor(1013.25, 0.0), 1e-9)
    }

    @Test
    fun classification() {
        assertEquals(Pressure.Rate.STEADY, Pressure.rateOf(0.05))
        assertEquals(Pressure.Rate.SLOW, Pressure.rateOf(-1.2))
        assertEquals(Pressure.Rate.NORMAL, Pressure.rateOf(2.0))
        assertEquals(Pressure.Rate.QUICK, Pressure.rateOf(-4.0))
        assertEquals(Pressure.Rate.VERY_QUICK, Pressure.rateOf(-7.0))
        assertEquals(Pressure.Hint.STORM, Pressure.classify(-4.0).hint)
        assertEquals(Pressure.Hint.WORSE, Pressure.classify(-2.0).hint)
        assertEquals(Pressure.Hint.SAME, Pressure.classify(-0.5).hint)
        assertEquals(Pressure.Hint.BETTER, Pressure.classify(2.0).hint)
        assertEquals(Pressure.Direction.STEADY, Pressure.classify(0.0).direction)
    }

    private val h = 3_600_000L

    @Test
    fun trendFromLog() {
        assertNull(Pressure.trend(emptyList()))
        // 30 min of readings is not enough
        assertNull(Pressure.trend(listOf(PressureSample(0, 1010.0), PressureSample(30 * 60_000L, 1009.0))))
        // steady fall of 1.5 hPa/h over 3 h -> -4.5 hPa: falling quickly, storm hint
        val log = (0..18).map { PressureSample(it * 10 * 60_000L, 1015.0 - 1.5 * it / 6.0) }
        val t = Pressure.trend(log)!!
        assertEquals(-4.5, t.change3h, 0.3)
        assertEquals(Pressure.Hint.STORM, t.hint)
        assertTrue(!t.approximate)
        // 1.5 h of readings: extrapolated to 3 h and flagged
        val short = (0..9).map { PressureSample(it * 10 * 60_000L, 1015.0 + 0.5 * it / 6.0) }
        val ts = Pressure.trend(short)!!
        assertEquals(1.5, ts.change3h, 0.3)
        assertTrue(ts.approximate)
        // readings older than 3 h are ignored
        val old = listOf(PressureSample(0, 990.0)) + (0..18).map { PressureSample(5 * h + it * 10 * 60_000L, 1013.0) }
        assertEquals(Pressure.Direction.STEADY, Pressure.trend(old)!!.direction)
    }

    @Test
    fun logging() {
        var log = emptyList<PressureSample>()
        log = Pressure.append(log, PressureSample(0, 1010.0))
        log = Pressure.append(log, PressureSample(5 * 60_000L, 1010.1)) // too soon
        assertEquals(1, log.size)
        log = Pressure.append(log, PressureSample(10 * 60_000L, 1010.2))
        assertEquals(2, log.size)
        log = Pressure.append(log, PressureSample(49 * h, 1011.0)) // the first two are now older than 48 h
        assertEquals(1, log.size)
        val text = Pressure.encode(listOf(PressureSample(1000, 1012.345), PressureSample(2000, 1013.0)))
        assertEquals(listOf(PressureSample(1000, 1012.34), PressureSample(2000, 1013.0)), Pressure.decode(text))
        assertEquals(emptyList(), Pressure.decode(null))
        assertEquals(emptyList(), Pressure.decode("garbage;x:y"))
    }
}

class LevelTest {
    private val g = 9.81

    @Test
    fun flatAndSlope() {
        val flat = Vec3(0.0, 0.0, g)
        assertEquals(0.0, Level.flatTilt(flat).first, 1e-9)
        assertEquals(0.0, Level.surfaceSlope(flat), 1e-9)
        // tilted 30° about the phone's x axis
        val s30 = Vec3(0.0, g * 0.5, g * sqrt(3.0) / 2)
        assertEquals(30.0, Level.surfaceSlope(s30), 1e-6)
        assertEquals(30.0, Level.flatTilt(s30).second, 1e-6)
        assertEquals(57.735, Level.percent(30.0), 0.01)
        assertEquals(45.0, Level.degreesOf(100.0), 1e-9)
    }

    @Test
    fun edgeAndSight() {
        assertEquals(0.0, Level.edgeTilt(Vec3(0.0, g, 0.0)), 1e-9) // standing on its bottom edge
        assertEquals(0.0, Level.edgeTilt(Vec3(g, 0.0, 0.0)), 1e-9) // landscape
        assertEquals(10.0, Level.edgeTilt(Vec3(g * kotlin.math.sin(0.174533), g * kotlin.math.cos(0.174533), 0.0)), 0.01)
        // top edge raised 40° above the horizontal
        val r = 40 * kotlin.math.PI / 180
        assertEquals(40.0, Level.sightAngle(Vec3(0.0, g * kotlin.math.sin(r), g * kotlin.math.cos(r))), 1e-6)
    }

    @Test
    fun treeHeight() {
        // 20 m away, top at 45°, base at -4.57° (eye 1.6 m): 20 + 1.6
        assertEquals(21.6, Level.heightTwoAngles(20.0, 45.0, -4.574), 0.01)
        assertEquals(21.6, Level.heightWithEye(20.0, 45.0, 1.6), 1e-9)
        assertEquals(10.0 * kotlin.math.tan(30 * kotlin.math.PI / 180) + 1.5, Level.heightWithEye(10.0, 30.0, 1.5), 1e-9)
    }
}

class StepsTest {
    @Test
    fun steps() {
        assertEquals(0.7055, Steps.lengthFromHeight(170.0), 1e-9)
        assertEquals(0.8, Steps.calibrate(100.0, 125)!!, 1e-9)
        assertNull(Steps.calibrate(100.0, 0))
        assertEquals(750.0, Steps.distance(1000, 0.75), 1e-9)
        assertEquals(134, Steps.stepsFor(100.0, 0.75))
    }
}

class CalcsTest {
    @Test
    fun bleachMatchesTheGuide() {
        // content/es/agua/potabilizar.md: 5-6 % -> 2 drops/L clear, 4 cloudy; ~8 % -> 1-2 clear, 3 cloudy
        assertEquals(2, Calcs.bleach(1.0, Calcs.Bleach.PCT_5_6, false).drops)
        assertEquals(4, Calcs.bleach(1.0, Calcs.Bleach.PCT_5_6, true).drops)
        assertEquals(3, Calcs.bleach(1.0, Calcs.Bleach.PCT_8, true).drops)
        assertEquals(2, Calcs.bleach(1.0, Calcs.Bleach.PCT_8, false).drops) // 1.5 rounded up
        assertEquals(15, Calcs.bleach(10.0, Calcs.Bleach.PCT_8, false).drops)
        val big = Calcs.bleach(20.0, Calcs.Bleach.PCT_5_6, false)
        assertEquals(40, big.drops)
        assertEquals(2.0, big.ml, 1e-9)
        assertEquals(0, Calcs.bleach(0.0, Calcs.Bleach.PCT_5_6, false).drops)
    }

    @Test
    fun rations() {
        val r = Calcs.rations(2, 3)
        assertEquals(24.0, r.waterL, 1e-9) // 4 L x 2 x 3 (agua/cuanta-guardar.md)
        assertEquals(12600.0, r.kcal, 1e-9) // 2100 x 6 (comida/raciones.md)
        assertEquals(3.6, r.dryFoodKg, 1e-9) // 12600 / 3500 = 3.6
        assertEquals(1.8, Calcs.rations(1, 3).dryFoodKg, 1e-9)
        assertEquals(2.5, Calcs.waterDays(20.0, 2), 1e-9)
        assertEquals(0.0, Calcs.waterDays(20.0, 0), 1e-9)
    }

    @Test
    fun batteries() {
        assertEquals(37.0, Calcs.wh(10_000.0), 1e-9)
        val a = Calcs.autonomy(37.0, deviceW = 3.0, phoneMah = 4000.0)
        assertEquals(24.05, a.usableWh, 1e-9)
        assertEquals(24.05 / 3.0, a.hours!!, 1e-9)
        assertEquals(24.05 / 15.4, a.phoneCharges!!, 1e-9)
        assertNull(Calcs.autonomy(37.0).hours)
    }

    @Test
    fun units() {
        assertEquals(212.0, Calcs.convert(100.0, Calcs.Unit.C), 1e-9)
        assertEquals(-40.0, Calcs.convert(-40.0, Calcs.Unit.F), 1e-9)
        assertEquals(1.609344, Calcs.convert(1.0, Calcs.Unit.MI), 1e-12)
        assertEquals(3.785411784, Calcs.convert(1.0, Calcs.Unit.GAL), 1e-12)
        assertEquals(2.20462262, Calcs.convert(1.0, Calcs.Unit.KG), 1e-8)
        assertEquals(3.28084, Calcs.convert(1.0, Calcs.Unit.M), 1e-5)
        for (u in Calcs.Unit.entries) {
            assertEquals(u.group, Calcs.partner(u).group)
            assertEquals(u, Calcs.partner(Calcs.partner(u)))
            assertEquals(12.5, Calcs.convert(Calcs.convert(12.5, u), Calcs.partner(u)), 1e-9)
        }
    }
}
