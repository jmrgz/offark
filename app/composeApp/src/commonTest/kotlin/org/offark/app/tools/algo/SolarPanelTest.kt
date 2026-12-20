package org.offark.app.tools.algo

import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class SolarPanelTest {
    // 21 Dec 2026 and 21 Jun 2026, 00:00 UTC
    private val dec21 = 1_797_811_200_000L
    private val jun21 = 1_782_000_000_000L - (1_782_000_000_000L % 86_400_000L)
    private val day = 86_400_000L

    @Test
    fun noonSunFacesSouthInTheNorth() {
        // lat 40, lon 0, 12:00 UTC on 21 Dec: Sun to the south, ~26.5° high
        val a = assertNotNull(SolarPanel.now(dec21 + 12 * 3_600_000L, 40.0, 0.0))
        assertTrue(abs(a.azDeg - 180) < 3, "az ${a.azDeg}")
        assertTrue(abs(a.tiltDeg - 63.5) < 1.5, "tilt ${a.tiltDeg}")
        assertNull(SolarPanel.now(dec21, 40.0, 0.0)) // midnight
    }

    @Test
    fun bestFixedFollowsLatitudeAndSeason() {
        val winter = assertNotNull(SolarPanel.bestFixed(dec21, dec21 + day, 40.0, 0.0))
        assertTrue(abs(winter.aim.azDeg - 180) <= 6 && winter.aim.tiltDeg in 50.0..70.0, "$winter")
        val summer = assertNotNull(SolarPanel.bestFixed(jun21, jun21 + day, 40.0, 0.0))
        assertTrue(summer.aim.tiltDeg < 25, "$summer")
        // southern hemisphere in its winter (June): face north
        val south = assertNotNull(SolarPanel.bestFixed(jun21, jun21 + day, -35.0, 0.0))
        val az = south.aim.azDeg
        assertTrue((az <= 6 || az >= 354) && south.aim.tiltDeg > 40, "$south")
        assertTrue(winter.fixedShare in 0.5..1.0 && winter.flatShare < winter.fixedShare)
    }

    @Test
    fun phoneOnThePanel() {
        // phone top pointing north, tilted 30° (gravity split between y and z): the panel faces south, 30°
        val g = 9.81
        val a = SolarPanel.measured(0.0, 0.0, g * kotlin.math.sin(30 * kotlin.math.PI / 180), g * kotlin.math.cos(30 * kotlin.math.PI / 180))
        assertTrue(abs(a.azDeg - 180) < 0.01 && abs(a.tiltDeg - 30) < 0.01, "$a")
        assertTrue(abs(SolarPanel.turn(350.0, 10.0) - 20) < 1e-9 && abs(SolarPanel.turn(10.0, 350.0) + 20) < 1e-9)
    }
}
