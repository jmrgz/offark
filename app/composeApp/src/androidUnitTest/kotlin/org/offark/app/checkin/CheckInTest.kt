package org.offark.app.checkin

import kotlin.test.Test
import kotlin.test.assertEquals

class CheckInTest {
    private val c = CheckIn("agua", deadline = 10 * 3_600_000L, graceMin = 15, contacts = listOf("a"), startedAt = 0)

    @Test
    fun asksTenMinutesBeforeAndSendsAfterTheMargin() {
        assertEquals(CheckIn.Due.NOTHING, c.due(c.deadline - 11 * 60_000))
        assertEquals(CheckIn.Due.ASK, c.due(c.deadline - 9 * 60_000))
        assertEquals(CheckIn.Due.NOTHING, c.copy(warned = true).due(c.deadline + 14 * 60_000))
        assertEquals(CheckIn.Due.SEND, c.copy(warned = true).due(c.deadline + 15 * 60_000))
        // Late job (deep sleep): straight to sending, even if it never asked
        assertEquals(CheckIn.Due.SEND, c.due(c.deadline + 60 * 60_000))
        assertEquals(CheckIn.Due.NOTHING, c.copy(sent = true).due(c.deadline + 60 * 60_000))
    }

    @Test
    fun phases() {
        assertEquals(CheckIn.Phase.WAITING, c.phase(0))
        assertEquals(CheckIn.Phase.ASKING, c.phase(c.deadline - 60_000))
        assertEquals(CheckIn.Phase.SENT, c.copy(sent = true).phase(0))
    }
}
