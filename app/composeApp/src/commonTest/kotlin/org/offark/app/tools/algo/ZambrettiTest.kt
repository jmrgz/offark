package org.offark.app.tools.algo

import org.offark.app.tools.algo.Pressure.Direction
import org.offark.app.tools.algo.Pressure.Outlook
import kotlin.test.Test
import kotlin.test.assertEquals

class ZambrettiTest {
    private fun o(p: Double, d: Direction, month: Int = 0, south: Boolean = false) =
        Pressure.outlook(Pressure.zambrettiNumber(p, d, month, south))

    @Test fun highSteadyOrRisingIsSettled() {
        assertEquals(Outlook.SETTLED, o(1030.0, Direction.STEADY))
        assertEquals(Outlook.SETTLED, o(1030.0, Direction.RISING))
    }

    @Test fun fallingGetsWorseAsPressureDrops() {
        assertEquals(Outlook.FINE_WORSENING, o(1030.0, Direction.FALLING))
        assertEquals(Outlook.SHOWERY, o(1000.0, Direction.FALLING))
        assertEquals(Outlook.VERY_UNSETTLED, o(980.0, Direction.FALLING))
    }

    @Test fun lowSteadyIsUnsettledAndRisingFromLowImproves() {
        assertEquals(Outlook.SHOWERY, o(1000.0, Direction.STEADY))
        assertEquals(Outlook.UNSETTLED, o(975.0, Direction.STEADY))
        assertEquals(Outlook.IMPROVING, o(1000.0, Direction.RISING))
        assertEquals(Outlook.STORMY, o(960.0, Direction.RISING))
    }

    @Test fun numbersStayInsideTheirBand() {
        for (p in 900..1100 step 5) {
            assertEquals(true, Pressure.zambrettiNumber(p.toDouble(), Direction.FALLING) in 1..9)
            assertEquals(true, Pressure.zambrettiNumber(p.toDouble(), Direction.STEADY) in 10..19)
            assertEquals(true, Pressure.zambrettiNumber(p.toDouble(), Direction.RISING) in 20..32)
        }
    }

    @Test fun seasonsFlipInTheSouth() {
        // Rising in summer counts as a little better: 25 -> 24.
        assertEquals(25, Pressure.zambrettiNumber(1000.0, Direction.RISING, month = 1))
        assertEquals(24, Pressure.zambrettiNumber(1000.0, Direction.RISING, month = 7))
        assertEquals(24, Pressure.zambrettiNumber(1000.0, Direction.RISING, month = 1, south = true))
        // Falling in winter a little worse (higher number in the falling band): 7 -> 8.
        assertEquals(7, Pressure.zambrettiNumber(1000.0, Direction.FALLING, month = 7))
        assertEquals(8, Pressure.zambrettiNumber(1000.0, Direction.FALLING, month = 1))
        assertEquals(8, Pressure.zambrettiNumber(1000.0, Direction.FALLING, month = 7, south = true))
    }
}
