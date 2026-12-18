package org.offark.app.sentinel

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** F64: the sentinel arms and disarms itself at set times. */
class ArmScheduleTest {
    private val night = ArmSchedule(true, 23 * 60, 7 * 60)
    private val day = ArmSchedule(true, 9 * 60, 17 * 60 + 30)

    @Test
    fun windowsAcrossMidnightAndWithinTheDay() {
        assertTrue(night.inside(23 * 60)); assertTrue(night.inside(2 * 60)); assertTrue(night.inside(7 * 60 - 1))
        assertFalse(night.inside(7 * 60)); assertFalse(night.inside(12 * 60)); assertFalse(night.inside(23 * 60 - 1))
        assertTrue(day.inside(9 * 60)); assertTrue(day.inside(17 * 60 + 29))
        assertFalse(day.inside(17 * 60 + 30)); assertFalse(day.inside(8 * 60))
        assertFalse(ArmSchedule(true, 600, 600).inside(600), "equal ends: no window")
    }

    @Test
    fun onlyTheEdgesAct() {
        assertNull(night.edge(null, 23 * 60), "the first check only learns where it is")
        assertEquals(ArmSchedule.Edge.ARM, night.edge(false, 23 * 60))
        assertNull(night.edge(true, 2 * 60), "inside the window a manual disarm is respected")
        assertEquals(ArmSchedule.Edge.DISARM, night.edge(true, 7 * 60))
        assertNull(night.edge(false, 12 * 60))
        assertNull(night.copyOff().edge(false, 23 * 60), "switched off: nothing")
    }

    @Test
    fun storedCodeAndClock() {
        assertEquals("1:1380:420", night.code())
        val back = ArmSchedule.parse(night.code())
        assertTrue(back.on); assertEquals(1380, back.fromMin); assertEquals(420, back.toMin)
        assertFalse(ArmSchedule.parse(null).on)
        assertEquals(ArmSchedule.DEFAULT.code(), ArmSchedule.parse("1:9999:0").code())
        assertEquals(ArmSchedule.DEFAULT.code(), ArmSchedule.parse("basura").code())
        // 2026-12-18 22:30 UTC is 23:30 in CET (+1 h)
        val t = 1_797_633_000_000L
        assertEquals(22 * 60 + 30, ArmSchedule.minuteOfDay(t, 0))
        assertEquals(23 * 60 + 30, ArmSchedule.minuteOfDay(t, 3_600_000))
        assertEquals(17 * 60 + 30, ArmSchedule.minuteOfDay(t, -5 * 3_600_000L))
        assertEquals("07:05", ArmSchedule.hhmm(425))
    }

    private fun ArmSchedule.copyOff() = ArmSchedule(false, fromMin, toMin)
}
