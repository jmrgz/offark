package org.offark.app.tools.algo

import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/**
 * Star map astronomy against the worked examples of Meeus, "Astronomical Algorithms" (2nd ed.)
 * and against facts (the Pole Star stands at the latitude's height), plus catalogue integrity.
 */
class SkyTest {
    /** Epoch ms of a Julian Day (UT). */
    private fun ms(jd: Double) = ((jd - 2440587.5) * 86_400_000.0).toLong()

    private fun near(expected: Double, actual: Double, tol: Double, what: String) =
        assertTrue(abs(Sky.angleDiff(expected, actual)) <= tol, "$what: expected $expected, got $actual")

    @Test
    fun siderealTimeMatchesMeeusExamples() {
        // Example 12.a: 1987 April 10, 0h UT -> 13h10m46.3668s
        near((13 + 10 / 60.0 + 46.3668 / 3600) * 15, Sky.gmstDeg(ms(2446895.5)), 0.0005, "GMST 0h")
        // Example 12.b: 1987 April 10, 19h21m00s UT -> 8h34m57.0896s
        near((8 + 34 / 60.0 + 57.0896 / 3600) * 15, Sky.gmstDeg(ms(2446896.30625)), 0.0005, "GMST 19:21")
        // J2000.0 epoch: 18h41m50.548s
        near(280.46061837, Sky.gmstDeg(ms(2451545.0)), 0.00001, "GMST J2000")
        // Local sidereal time adds the east longitude
        near(Sky.gmstDeg(ms(2451545.0)) - 3.7, Sky.lstDeg(ms(2451545.0), -3.7), 1e-9, "LST")
    }

    @Test
    fun horizontalCoordinatesMatchMeeusExample13b() {
        // Venus seen from Washington (38°55'17" N, 77°03'56" W), 1987 April 10, 19h21m UT,
        // apparent sidereal time 8h34m56.853s. Meeus: h = 15.1249°, A = 68.0337° from the south.
        val ra = (23 + 9 / 60.0 + 16.641 / 3600) * 15
        val dec = -(6 + 43 / 60.0 + 11.61 / 3600)
        val lat = 38 + 55 / 60.0 + 17 / 3600.0
        val lon = -(77 + 3 / 60.0 + 56 / 3600.0)
        val lst = (8 + 34 / 60.0 + 56.853 / 3600) * 15 + lon
        val h = Sky.toHorizontal(ra, dec, lat, lst)
        near(15.1249, h.altDeg, 0.001, "altitude")
        near(68.0337 + 180, h.azDeg, 0.001, "azimuth from north")
    }

    @Test
    fun precessionMatchesMeeusExample21b() {
        // Theta Persei, J2000 position with its proper motion applied, to 2028 Nov 13.19 TD
        val p = Sky.precessFromJ2000(41.054063, 49.227750, ms(2462088.69))
        near(41.547214, p.raDeg, 0.0005, "RA")
        near(49.348483, p.decDeg, 0.0005, "Dec")
    }

    @Test
    fun sunAndMoonPositions() {
        // Meeus 25.a: Sun on 1992 Oct 13, 0h TD: apparent RA 198.38083°, Dec -7.78507°
        val s = Sky.sun(ms(2448908.5))
        near(198.38083, s.raDeg, 0.02, "sun RA")
        near(-7.78507, s.decDeg, 0.02, "sun Dec")
        // Meeus 47.a: Moon on 1992 April 12, 0h TD: RA 134.688470°, Dec 13.768368° (the series here is the short one)
        val (m, par) = Sky.moon(ms(2448724.5))
        near(134.688470, m.raDeg, 0.5, "moon RA")
        near(13.768368, m.decDeg, 0.5, "moon Dec")
        near(0.991990, par, 0.01, "moon parallax")
    }

    @Test
    fun polarisStandsAtTheLatitudeAndPointsNorth() {
        val start = ms(2461000.5) // 2025 Nov 20, 0h UT
        for (lat in listOf(5.0, 28.1, 40.4, 51.5, 64.1)) {
            for (hour in 0 until 24 step 3) {
                val t = start + hour * 3_600_000L
                val snap = SkySnapshot.compute(lat, -3.7, t)
                val polaris = assertNotNull(snap.star(StarCatalog.POLARIS))
                // Polaris is ~0.65° from the pole today; refraction adds < 0.2° except very low
                assertTrue(abs(polaris.altDeg - lat) < 1.0, "Polaris altitude at lat $lat h $hour: ${polaris.altDeg}")
                // and its bearing stays within ~1.5° of true north below 65°
                assertTrue(abs(Sky.angleDiff(polaris.azDeg, 0.0)) < 1.6, "Polaris azimuth at lat $lat h $hour: ${polaris.azDeg}")
            }
        }
    }

    @Test
    fun southernCrossIsCircumpolarFromSydney() {
        val start = ms(2461000.5)
        for (hour in 0 until 24) {
            val snap = SkySnapshot.compute(-33.87, 151.21, start + hour * 3_600_000L)
            val acrux = assertNotNull(snap.star(StarCatalog.ACRUX))
            assertTrue(acrux.altDeg > 0, "Acrux above the horizon at hour $hour")
            assertEquals(180.0, snap.pole.azDeg)
            assertEquals(33.87, snap.pole.altDeg, 1e-9)
        }
    }

    @Test
    fun crossLongAxisPointsToTheSouthPole() {
        // Gacrux -> Acrux, carried on ~4.5 times its length, lands near the south celestial pole
        val g = assertNotNull(StarCatalog.star(StarCatalog.GACRUX))
        val a = assertNotNull(StarCatalog.star(StarCatalog.ACRUX))
        val decStep = a.decDeg - g.decDeg // ~6°
        val far = a.decDeg + 4.5 * decStep
        assertTrue(far < -84, "4.5 cross lengths reach dec $far")
    }

    @Test
    fun catalogueLoadsWithTheExpectedStars() {
        val stars = StarCatalog.stars
        assertTrue(stars.size in 500..1000, "size ${stars.size}")
        assertEquals(stars.size, stars.map { it.hr }.toSet().size, "duplicate HR numbers")
        val sirius = stars.minBy { it.mag }
        assertEquals(2491, sirius.hr, "Sirius is the brightest")
        val polaris = assertNotNull(StarCatalog.star(StarCatalog.POLARIS))
        assertEquals(2.02, polaris.mag, 0.001)
        assertTrue(polaris.decDeg > 89.2)
        val inFigures = Figure.entries.flatMap { StarCatalog.segments(it) }.flatMap { listOf(it.first, it.second) }.toSet()
        for (s in stars) {
            assertTrue(s.raDeg in 0.0..360.0 && s.decDeg in -90.0..90.0, "position of HR ${s.hr}")
            assertTrue(s.mag <= StarData.MAG_LIMIT || s.hr in inFigures, "HR ${s.hr} too faint (${s.mag})")
        }
    }

    @Test
    fun everyFigureAndNameUsesCatalogueStars() {
        for (f in Figure.entries) {
            val segs = StarCatalog.segments(f)
            assertTrue(segs.isNotEmpty(), "figure $f is empty")
            for ((a, b) in segs) {
                assertNotNull(StarCatalog.star(a), "$f: HR $a missing")
                assertNotNull(StarCatalog.star(b), "$f: HR $b missing")
            }
        }
        assertEquals(StarData.FIGURES.keys, Figure.entries.map { it.key }.toSet())
        for (hr in StarCatalog.names.keys) assertNotNull(StarCatalog.star(hr), "named star HR $hr missing")
        for (hr in listOf(StarCatalog.DUBHE, StarCatalog.MERAK, StarCatalog.GACRUX, StarCatalog.RIGIL_KENT, StarCatalog.HADAR, StarCatalog.CAPH, StarCatalog.RUCHBAH)) {
            assertNotNull(StarCatalog.star(hr), "method star HR $hr missing")
        }
        // The Big Dipper pointers are in the figure, next to each other
        assertTrue(StarCatalog.MERAK to StarCatalog.DUBHE in StarCatalog.segments(Figure.BIG_DIPPER))
    }

    @Test
    fun darknessFromSunAltitude() {
        assertEquals(Sky.Darkness.DAY, Sky.darkness(10.0))
        assertEquals(Sky.Darkness.TWILIGHT, Sky.darkness(-6.0))
        assertEquals(Sky.Darkness.NIGHT, Sky.darkness(-15.0))
        assertEquals(-170.0, Sky.angleDiff(10.0, 180.0), 1e-9)
        assertEquals(20.0, Sky.angleDiff(10.0, 350.0), 1e-9)
    }
}

class SkyProjectionTest {
    @Test
    fun frontViewPutsTheFacingDirectionInTheMiddleAndEastOnTheRight() {
        val (x0, y0) = SkyProjection.front(0.0, 90.0, 90.0)
        assertEquals(0.0, x0, 1e-9); assertEquals(0.0, y0, 1e-9)
        val (xr, _) = SkyProjection.front(0.0, 30.0, 0.0) // facing north, NE is to the right
        assertTrue(xr > 0)
        val (xl, _) = SkyProjection.front(0.0, 330.0, 0.0)
        assertEquals(-30.0, xl, 1e-9)
        val (_, yz) = SkyProjection.front(45.0, 0.0, 0.0)
        assertEquals(45.0, yz, 1e-9)
    }

    @Test
    fun domeViewHasTheZenithInTheCentreAndTheFacingHorizonAtTheBottom() {
        val (zx, zy) = SkyProjection.dome(90.0, 123.0, 0.0)
        assertEquals(0.0, zx, 1e-9); assertEquals(0.0, zy, 1e-9)
        val (fx, fy) = SkyProjection.dome(0.0, 200.0, 200.0)
        assertEquals(0.0, fx, 1e-9); assertEquals(1.0, fy, 1e-9) // bottom edge
        val (rx, ry) = SkyProjection.dome(0.0, 290.0, 200.0) // 90° to the right
        assertEquals(1.0, rx, 1e-9); assertEquals(0.0, ry, 1e-9)
    }
}
