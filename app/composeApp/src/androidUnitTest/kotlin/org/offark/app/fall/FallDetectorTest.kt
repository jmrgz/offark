package org.offark.app.fall

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class FallDetectorTest {
    /** Feeds [ms] of a constant magnitude [a] every 20 ms from [t0]; returns the events and the end time. */
    private fun FallDetector.run(t0: Long, ms: Long, a: Float, jitter: Float = 0f): Pair<List<FallDetector.Event>, Long> {
        val ev = mutableListOf<FallDetector.Event>()
        var t = t0
        var k = 0
        while (t < t0 + ms) {
            val z = a + if (jitter != 0f) (if (k++ % 2 == 0) jitter else -jitter) else 0f
            feed(t, 0f, 0f, z)?.let { ev += it }
            t += 20
        }
        return ev to t
    }

    @Test
    fun fallThenLyingStill() {
        val d = FallDetector()
        var (ev, t) = d.run(0, 3_000, 9.81f, jitter = 3f) // walking
        assertTrue(ev.isEmpty())
        d.run(t, 300, 1f).let { t = it.second }            // falling
        d.run(t, 60, 35f).let { t = it.second }            // the hit
        val after = d.run(t, 7_000, 9.81f)                 // lying on the floor
        assertEquals(listOf(FallDetector.Event.FALL), after.first)
    }

    @Test
    fun aHitWhileStillMovingIsNotAFall() {
        val d = FallDetector()
        var t = d.run(0, 1_000, 9.81f).second
        t = d.run(t, 300, 1f).second
        t = d.run(t, 60, 35f).second
        val after = d.run(t, 7_000, 9.81f, jitter = 5f)    // got up and walks on
        assertTrue(after.first.isEmpty())
    }

    @Test
    fun aJumpWithoutFreeFallIsNothing() {
        val d = FallDetector()
        val t = d.run(0, 1_000, 9.81f).second
        assertTrue(d.run(t, 60, 35f).first.isEmpty())
        assertTrue(d.run(t + 60, 7_000, 9.81f).first.isEmpty())
    }

    @Test
    fun stillForTooLong() {
        val d = FallDetector(fallsOn = false, stillMs = 60_000)
        assertTrue(d.run(0, 30_000, 9.81f, jitter = 3f).first.isEmpty())
        val ev = d.run(30_000, 70_000, 9.81f).first
        assertEquals(listOf(FallDetector.Event.STILL), ev) // once, not again until it moves
    }
}
