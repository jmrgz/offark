package org.offark.app.tools

import org.offark.app.tools.algo.Pressure
import org.offark.app.tools.algo.PressureSample
import org.offark.app.tools.algo.StormWatch
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class StormWatchTest {
    private val h = 3_600_000L
    private fun log(fallPer3h: Double, hours: Int) = (0..hours * 4).map { i ->
        PressureSample(i * 15 * 60_000L, 1015.0 - fallPer3h * (i * 15.0 / 180.0))
    }
    private fun trend(fall: Double, hours: Int) = Pressure.trend(log(fall, hours))
    private val now = 10 * h

    @Test fun aQuickFallOverThreeHoursWarns() = assertTrue(StormWatch.shouldWarn(trend(5.0, 3), 0, now))
    @Test fun aSlowFallDoesNot() = assertFalse(StormWatch.shouldWarn(trend(2.0, 3), 0, now))
    @Test fun aRiseDoesNot() = assertFalse(StormWatch.shouldWarn(trend(-5.0, 3), 0, now))
    @Test fun notFromOneHourOfReadings() = assertFalse(StormWatch.shouldWarn(trend(5.0, 1), 0, now))
    @Test fun onceEverySixHours() {
        assertFalse(StormWatch.shouldWarn(trend(5.0, 3), now - 2 * h, now))
        assertTrue(StormWatch.shouldWarn(trend(5.0, 3), now - 7 * h, now))
    }
}
