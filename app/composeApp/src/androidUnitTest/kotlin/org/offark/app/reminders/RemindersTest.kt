package org.offark.app.reminders

import org.offark.app.tools.LogEntry
import org.offark.app.tools.RunningTimer
import kotlin.test.Test
import kotlin.test.assertEquals

class RemindersTest {
    private val h = 3_600_000L

    @Test
    fun timersAndDosesDueSinceTheLastCheck() {
        val timers = listOf(RunningTimer(1, "Hervir agua", 10 * h, h), RunningTimer(2, "Lejía", 20 * h, h))
        val meds = listOf(LogEntry(1, 2 * h, "Ibuprofeno", 8.0), LogEntry(2, 1 * h, "Ibuprofeno", 8.0), LogEntry(3, 0, "Vitamina", null))
        val d = Reminders.due(9 * h, 10 * h, timers, meds, emptyList(), null, 0, Long.MAX_VALUE)
        assertEquals(listOf<Reminders.Notice>(Reminders.Notice.TimerDone("Hervir agua"), Reminders.Notice.Dose("Ibuprofeno")), d)
        assertEquals(10 * h + 1, Reminders.nextAt(10 * h - 1, timers, meds, emptyList(), 0, 0, 0, true)!! + 1)
        assertEquals(20 * h, Reminders.nextAt(10 * h, timers, meds, emptyList(), 0, 0, 0, true))
    }

    @Test
    fun pantryOnTheDayItEntersTheWindowAndOnItsLastDay() {
        val today = 20_000L
        val exp = listOf(today, today + 30, today + 30, today + 90)
        val d = Reminders.due(0, 100, emptyList(), emptyList(), exp, today - 1, today, 50)
        assertEquals(listOf<Reminders.Notice>(Reminders.Notice.Pantry(soon = 2, expired = 1)), d)
        // Already told today, or before the hour: nothing
        assertEquals(emptyList(), Reminders.due(0, 100, emptyList(), emptyList(), exp, today, today, 50))
        assertEquals(emptyList(), Reminders.due(0, 40, emptyList(), emptyList(), exp, today - 1, today, 50))
    }
}
