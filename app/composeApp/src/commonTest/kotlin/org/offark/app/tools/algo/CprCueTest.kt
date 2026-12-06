package org.offark.app.tools.algo

import kotlin.test.assertTrue
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

class CprCueTest {
    private val plan = CprPlan(110, 30, 5000.0)
    private val pauseStart = 30 * plan.periodMs

    @Test
    fun dingDongAtTheStartOfEachPause() {
        assertNull(plan.pauseCueAt(pauseStart - 10))          // still compressing
        assertEquals(880, plan.pauseCueAt(pauseStart + 100)?.first)
        assertNull(plan.pauseCueAt(pauseStart + 250))         // gap between the two tones
        assertEquals(660, plan.pauseCueAt(pauseStart + 400)?.first)
        assertNull(plan.pauseCueAt(pauseStart + 2000))        // quiet while giving the breaths
        val second = pauseStart + 5000 + pauseStart           // next cycle's pause
        assertNotNull(plan.pauseCueAt(second + 50))
    }

    @Test
    fun noCueWithHandsOnly() {
        val hands = CprPlan(110, null)
        for (t in 0..20_000 step 37) assertNull(hands.pauseCueAt(t.toDouble()))
    }

    @Test
    fun cueRampsInAndOut() {
        val (_, g0) = plan.pauseCueAt(pauseStart + 0.5)!!
        val (_, gMid) = plan.pauseCueAt(pauseStart + 100)!!
        assertTrue(g0 < 0.2 && gMid == 1.0)
    }
}
