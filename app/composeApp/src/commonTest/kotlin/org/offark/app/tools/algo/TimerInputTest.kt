package org.offark.app.tools.algo

import org.offark.app.tools.ui.ToolLink
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class TimerInputTest {
    @Test
    fun minutesAndSecondsFields() {
        assertEquals(150, TimerInput.seconds("2", "30"))
        assertEquals(45, TimerInput.seconds("", "45"))
        assertEquals(45, TimerInput.seconds("0", "45"))
        assertEquals(300, TimerInput.seconds("5", ""))
        assertEquals(90, TimerInput.seconds("1,5", ""))
        assertEquals(90, TimerInput.seconds("1.5", "0"))
        assertNull(TimerInput.seconds("", ""))
        assertNull(TimerInput.seconds("0", "0"))
        assertNull(TimerInput.seconds("1", "60"))
        assertNull(TimerInput.seconds("abc", "5"))
        assertNull(TimerInput.seconds("1441", ""))
        assertEquals(24 * 3600, TimerInput.seconds("1440", ""))
    }

    @Test
    fun deepLinksKeepMinutesAndAcceptSeconds() {
        fun pre(href: String) = TimerInput.prefill(ToolLink.parse(href)!!.second)
        assertEquals(30 * 60, pre("tool:temporizador?min=30"))
        assertEquals(90, pre("tool:temporizador?min=1.5"))
        assertEquals(90, pre("tool:temporizador?min=1,5"))
        assertEquals(150, pre("tool:temporizador?min=2&seg=30"))
        assertEquals(150, pre("tool:temporizador?min=2&sec=30"))
        assertEquals(45, pre("tool:temporizador?seg=45"))
        assertEquals(20, pre("tool:timer?s=20&label=Te"))
        assertNull(pre("tool:temporizador"))
        assertNull(pre("tool:temporizador?min=abc"))
        assertNull(pre("tool:temporizador?min=0"))
    }

    @Test
    fun splitsAndLabels() {
        assertEquals(2 to 30, TimerInput.split(150))
        assertEquals("45 s", TimerInput.label(45))
        assertEquals("5 min", TimerInput.label(300))
        assertEquals("2 min 30 s", TimerInput.label(150))
        assertEquals("90 min", TimerInput.label(5400))
    }
}
