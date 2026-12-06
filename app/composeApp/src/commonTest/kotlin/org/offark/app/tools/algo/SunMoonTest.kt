package org.offark.app.tools.algo

import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Reference values: PyEphem 4.2.1 (XEphem engine), pressure 0 (standard refraction via the
 * horizon), sun upper limb at -0°34', civil twilight centre at -6°, moon upper limb at -0°34'
 * (topocentric). Epoch ms, UTC. Measured error: sun <= 1 min (outside the polar circle), moon <= 2 min.
 */
class SunMoonTest {
    private val min = 60_000L

    private fun day(y: Int, m: Int, d: Int) = Angles.daysFromCivil(y.toLong(), m, d)

    private fun near(expected: Long, actual: Long?, tol: Long, what: String) {
        assertNotNull(actual, "$what: missing")
        assertTrue(abs(expected - actual) <= tol, "$what: expected $expected, got $actual (diff ${(actual - expected) / 1000} s)")
    }

    private fun sun(lat: Double, lon: Double, y: Int, m: Int, d: Int, rise: Long, set: Long, dawn: Long, dusk: Long, tol: Long = 2 * min) {
        val s = SunMoon.sunDay(day(y, m, d), lat, lon)
        near(rise, s.sun.rise, tol, "rise $y-$m-$d")
        near(set, s.sun.set, tol, "set $y-$m-$d")
        near(dawn, s.civil.rise, tol, "dawn $y-$m-$d")
        near(dusk, s.civil.set, tol, "dusk $y-$m-$d")
    }

    @Test
    fun madrid() {
        val lat = 40.4168; val lon = -3.7038
        sun(lat, lon, 2026, 3, 20, 1773987505542, 1774031205007, 1773985876782, 1774032837233)
        sun(lat, lon, 2026, 6, 21, 1782017087459, 1782071308524, 1782015093936, 1782073302008)
        sun(lat, lon, 2026, 11, 17, 1794898986910, 1794934562924, 1794897226881, 1794936322479)
        sun(lat, lon, 2026, 12, 21, 1797838459095, 1797871886818, 1797836610806, 1797873735102)
        sun(lat, lon, 2026, 1, 15, 1768462555594, 1768497168330, 1768460759238, 1768498964943)
    }

    @Test
    fun otherPlaces() {
        // Oslo
        sun(59.9139, 10.7522, 2026, 6, 21, 1782006828249, 1782074627445, 1782000575377, 1782080878974)
        sun(59.9139, 10.7522, 2026, 12, 21, 1797841083541, 1797862320847, 1797837634372, 1797865769992)
        // Sydney (east of Greenwich, southern hemisphere)
        sun(-33.8688, 151.2093, 2026, 6, 21, 1781989198978, 1782024827482, 1781987533771, 1782026492691)
        sun(-33.8688, 151.2093, 2026, 12, 21, 1797792037536, 1797843925549, 1797790289127, 1797845674101)
        // Quito (equator, far west)
        sun(-0.1807, -78.4678, 2026, 3, 20, 1774005479293, 1774049069598, 1774004239772, 1774050309121)
        sun(-0.1807, -78.4678, 2026, 11, 17, 1794912902839, 1794956562521, 1794911591238, 1794957875167)
    }

    @Test
    fun polar() {
        val lat = 69.6496; val lon = 18.9560 // Tromsø
        val summer = SunMoon.sunDay(day(2026, 6, 21), lat, lon)
        assertTrue(summer.sun.alwaysUp)
        assertTrue(summer.civil.alwaysUp)
        assertEquals(86_400_000L, summer.dayLengthMs)
        val winter = SunMoon.sunDay(day(2026, 12, 21), lat, lon)
        assertTrue(winter.sun.alwaysDown)
        assertNull(winter.sun.rise)
        assertEquals(0L, winter.dayLengthMs)
        // the civil twilight still happens around noon
        near(1797841875669, winter.civil.rise, 5 * min, "polar dawn")
        near(1797857589259, winter.civil.set, 5 * min, "polar dusk")
        // grazing sun in November: still within a few minutes
        val nov = SunMoon.sunDay(day(2026, 11, 17), lat, lon)
        near(1794904686367, nov.sun.rise, 5 * min, "Tromsø rise")
        near(1794917950912, nov.sun.set, 5 * min, "Tromsø set")
    }

    @Test
    fun noonAndAltitude() {
        val s = SunMoon.sunDay(day(2026, 6, 21), 40.4168, -3.7038)
        // solar noon halfway between rise and set
        assertTrue(abs(s.noon - (s.sun.rise!! + s.sun.set!!) / 2) < 2 * min)
        // at noon on the June solstice the sun is ~90 - 40.4 + 23.4 = 73° high
        assertEquals(73.0, SunMoon.sunAltitude(s.noon, 40.4168, -3.7038), 0.3)
    }

    private fun moon(start: Long, rise: Long?, set: Long?, what: String) {
        val r = SunMoon.moonRiseSet(start, 40.4168, -3.7038)
        if (rise == null) assertNull(r.rise, "$what rise") else near(rise, r.rise, 3 * min, "$what rise")
        if (set == null) assertNull(r.set, "$what set") else near(set, r.set, 3 * min, "$what set")
    }

    @Test
    fun moonMadrid() {
        // start = local midnight (CET/CEST)
        moon(1773961200000, 1773989166307, 1774038467693, "2026-03-20")
        moon(1781992800000, 1782042931502, 1781999029899, "2026-06-21")
        moon(1794870000000, 1794920756551, null, "2026-11-17") // no moonset that day
        moon(1797807600000, 1797862266889, 1797827839260, "2026-12-21")
        moon(1785880800000, 1785881116845, 1785932901744, "2026-08-05")
    }

    @Test
    fun moonPhase() {
        assertEquals(0.502, SunMoon.moonPhase(1794916800000).illumination, 0.02) // 2026-11-17 12:00 UTC
        val full = SunMoon.moonPhase(1795521600000) // 2026-11-24 12:00 UTC, 99.8 %
        assertEquals(0.998, full.illumination, 0.02)
        assertEquals(SunMoon.Phase.FULL, full.phase)
        val dec1 = SunMoon.moonPhase(1796083200000) // 52.9 %, waning
        assertEquals(0.529, dec1.illumination, 0.02)
        assertTrue(!dec1.waxing)
        assertEquals(SunMoon.Phase.LAST_QUARTER, dec1.phase)
        assertTrue(SunMoon.moonPhase(1794916800000).waxing)
        // next full and new moon after 2026-11-17 00:00 UTC
        val from = day(2026, 11, 17) * 86_400_000L
        near(1795532009238, SunMoon.nextPhase(from, 180.0), 30 * min, "full moon")
        near(1796777506745, SunMoon.nextPhase(from, 0.0), 30 * min, "new moon")
    }
}
