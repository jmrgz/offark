package org.offark.app.quake

import kotlin.math.sin
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class QuakeTest {
    @Test
    fun aQuietTableThenShaking() {
        val d = ShakeDetector()
        var t = 0L
        var got: ShakeDetector.Shake? = null
        repeat(3_000) { d.feed(t, 9.81 + 0.005 * sin(it * 1.3)); t += 20 } // 60 s quiet
        repeat(150) { d.feed(t, 9.81 + 0.5 * sin(it * 0.9))?.let { s -> got = s }; t += 20 } // 3 s shaking
        assertNull(got)
        repeat(500) { d.feed(t, 9.81)?.let { s -> got = s }; t += 20 }
        assertNotNull(got)
        assertTrue(got!!.seconds in 2.0..4.5, "${got!!.seconds}")
    }

    @Test
    fun aKnockIsTooShort() {
        val d = ShakeDetector()
        var t = 0L
        var got: ShakeDetector.Shake? = null
        repeat(3_000) { d.feed(t, 9.81); t += 20 }
        repeat(3) { d.feed(t, 12.0); t += 20 }
        repeat(500) { d.feed(t, 9.81)?.let { s -> got = s }; t += 20 }
        assertNull(got)
    }

    @Test
    fun pressureJump() {
        val p = PressureJump()
        var t = 0L
        repeat(50) { assertNull(p.feed(t, 1013.2)); t += 100 }
        val d = p.feed(t, 1013.8)
        assertEquals(0.6, d!!, 1e-9)
        assertNull(p.feed(t + 100, 1013.8)) // not twice
    }
}
