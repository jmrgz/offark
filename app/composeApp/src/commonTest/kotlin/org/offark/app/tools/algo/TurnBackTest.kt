package org.offark.app.tools.algo

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class TurnBackTest {
    private val h = 3_600_000L

    @Test
    fun halfwayToTheDeadlineLessTheMargin() {
        // out at 10:00, sunset 18:00, 30 min margin: turn at 13:45
        assertEquals(13 * h + 45 * 60_000L, TurnBack.at(10 * h, 18 * h, 30 * 60_000L))
        assertEquals(14 * h, TurnBack.at(10 * h, 18 * h, 0))
    }

    @Test
    fun noTimeLeft() {
        assertNull(TurnBack.at(17 * h + 45 * 60_000L, 18 * h, 30 * 60_000L))
    }
}
