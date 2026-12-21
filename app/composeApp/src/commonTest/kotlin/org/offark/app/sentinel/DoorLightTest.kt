package org.offark.app.sentinel

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import org.offark.app.tools.algo.Vec3

class DoorLightTest {
    private val rnd = kotlin.random.Random(3)
    private fun field(x: Double) = Vec3(x + rnd.nextDouble(-0.5, 0.5), 20.0 + rnd.nextDouble(-0.5, 0.5), -40.0 + rnd.nextDouble(-0.5, 0.5))

    @Test
    fun doorFiresOnceWhileOpenAndAgainAfterClosing() {
        val d = DoorDetector(Sensitivity.MEDIUM)
        var t = 0L
        fun feed(x: Double, n: Int): Int { var hits = 0; repeat(n) { t += 20; if (d.feed(field(x), t) != null) hits++ }; return hits }
        assertEquals(0, feed(0.0, DoorDetector.WARMUP_SAMPLES + 200), "quiet")
        assertEquals(1, feed(30.0, 500), "opened (10 s open: one alarm)")
        assertEquals(0, feed(0.0, 100), "closed")
        assertEquals(1, feed(30.0, 50), "opened again")
    }

    @Test
    fun doorLeftOpenBecomesNormalAndClosingFires() {
        val d = DoorDetector(Sensitivity.MEDIUM)
        var t = 0L
        fun feed(x: Double, n: Int): Int { var hits = 0; repeat(n) { t += 20; if (d.feed(field(x), t) != null) hits++ }; return hits }
        feed(0.0, DoorDetector.WARMUP_SAMPLES + 50)
        assertEquals(1, feed(30.0, 3_500), "open for 70 s")
        assertEquals(1, feed(0.0, 100), "closed later")
    }

    @Test
    fun smallWobbleDoesNotFire() {
        val d = DoorDetector(Sensitivity.MEDIUM)
        var t = 0L
        repeat(2_000) { i -> t += 20; assertNull(d.feed(field(4.0 * kotlin.math.sin(i / 30.0)), t)) }
    }

    @Test
    fun lightInTheDarkFiresOnceUntilDarkAgain() {
        val l = LightDetector(Sensitivity.MEDIUM)
        var t = 0L
        fun at(lux: Double, s: Int = 1): Double? { var r: Double? = null; repeat(s) { t += 1_000; r = l.feed(lux, t) ?: r }; return r }
        assertNull(at(0.5, 5), "dark")
        assertNotNull(at(40.0), "torch")
        assertNull(at(40.0, 20), "still lit: once is enough")
        assertNull(at(0.5, 3))
        assertNotNull(at(12.0), "lit again")
    }

    @Test
    fun lightFollowsADarkerRoomAndIgnoresSlowDawn() {
        val l = LightDetector(Sensitivity.MEDIUM)
        var t = 0L
        var lux = 3.0
        repeat(5) { t += 1_000; l.feed(lux, t) }
        // dawn: +1 lux a minute for an hour, one reading every 30 s
        repeat(120) { t += 30_000; lux += 0.5; assertNull(l.feed(lux, t), "dawn at $lux lux") }
        assertTrue((l.backgroundLux ?: 0.0) > 40.0)
    }

    @Test
    fun lightNeedsAMomentAfterArming() {
        val l = LightDetector(Sensitivity.HIGH)
        assertNull(l.feed(0.0, 0))
        assertNull(l.feed(50.0, 500), "warming up")
    }

    @Test
    fun armingInASteadyDarkRoomStillSeesTheTorch() {
        // The light sensor reports only changes: after arming, the next reading may be the intruder's torch itself
        val l = LightDetector(Sensitivity.MEDIUM)
        assertNull(l.feed(0.5, 0))
        l.relearn(3_600_000L)
        assertNotNull(l.feed(40.0, 3_600_000L + 30_000L), "torch 30 s after arming")
    }
}
