package org.offark.app.shifts

import kotlin.test.Test
import kotlin.test.assertEquals

class ShiftsTest {
    private val h = 3_600_000L
    private val r = Roster(listOf("Ana", "Luis", "Marta"), shiftMin = 120, start = 100 * h)

    @Test
    fun turnsGoRoundAndRound() {
        assertEquals("Ana", r.current(100 * h)!!.name)
        assertEquals("Luis", r.current(102 * h + 1)!!.name)
        assertEquals("Marta", r.current(105 * h)!!.name)
        assertEquals("Ana", r.current(106 * h)!!.name)
        assertEquals(listOf("Luis", "Marta", "Ana", "Luis"), r.upcoming(103 * h, 4).map { it.name })
        // Before the start: the first turn, not begun yet
        assertEquals("Ana", r.current(90 * h)!!.name)
    }

    @Test
    fun handOverStartsTheNextPersonNow() {
        val now = 101 * h // Ana on watch
        val r2 = r.handOver(now)
        assertEquals("Luis", r2.current(now)!!.name)
        assertEquals(now, r2.current(now)!!.from)
        assertEquals("Marta", r2.current(now + 2 * h)!!.name)
    }

    @Test
    fun nextOfMe() {
        assertEquals(104 * h, r.nextOf("Marta", 101 * h)!!.from)
        assertEquals(106 * h, r.nextOf("Ana", 101 * h)!!.from)
        assertEquals(null, r.nextOf("Pepe", 101 * h))
    }
}
