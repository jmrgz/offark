package org.offark.app.tools.algo

import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class CoordsTest {
    /** lat, lon, zone, easting, northing — reference values computed with PROJ (pyproj 3, EPSG:326xx/327xx). */
    private val proj = listOf(
        doubleArrayOf(40.4168, -3.7038, 30.0, 440290.458, 4474257.382),
        doubleArrayOf(43.642567, -79.387139, 17.0, 630084.301, 4833438.586),
        doubleArrayOf(-33.8568, 151.2153, 56.0, 334900.57, 6252288.753),
        doubleArrayOf(64.1466, -21.9426, 27.0, 454138.377, 7113689.869),
        doubleArrayOf(-54.8019, -68.303, 19.0, 544805.097, 3927029.885),
        doubleArrayOf(60.0, 5.5, 32.0, 304838.827, 6656575.859), // Norway exception (32V)
        doubleArrayOf(78.2232, 15.6267, 33.0, 514278.715, 8683355.469), // Svalbard exception (33X)
        doubleArrayOf(0.0001, -3.0, 30.0, 500000.0, 11.053),
        doubleArrayOf(-0.5, 179.9, 60.0, 822823.963, 9944663.622),
        doubleArrayOf(83.9, -30.0, 26.0, 464424.32, 9317856.466),
        doubleArrayOf(-79.9, 10.0, 32.0, 519576.611, 1129407.483),
        doubleArrayOf(51.4778, -0.0015, 30.0, 708213.951, 5707224.543),
    )

    @Test
    fun utmMatchesProj() {
        for (p in proj) {
            val u = Coords.toUtm(p[0], p[1])!!
            assertEquals(p[2].toInt(), u.zone, "zone for ${p.toList()}")
            assertTrue(abs(u.easting - p[3]) < 0.01, "E ${u.easting} vs ${p[3]}")
            assertTrue(abs(u.northing - p[4]) < 0.01, "N ${u.northing} vs ${p[4]}")
        }
    }

    @Test
    fun utmRoundTrip() {
        for (p in proj) {
            val u = Coords.toUtm(p[0], p[1])!!
            val (lat, lon) = Coords.fromUtm(u.zone, u.south, u.easting, u.northing)
            assertTrue(abs(lat - p[0]) < 1e-7 && abs(lon - p[1]) < 1e-7, "round trip ${p.toList()} -> $lat,$lon")
        }
    }

    @Test
    fun utmFormatAndBands() {
        assertEquals("30T 440290 4474257", Coords.toUtm(40.4168, -3.7038)!!.format())
        assertEquals("17T 630084 4833439", Coords.toUtm(43.642567, -79.387139)!!.format())
        assertEquals('H', Coords.toUtm(-33.8568, 151.2153)!!.band)
        assertEquals('X', Coords.latitudeBand(84.0))
        assertEquals('C', Coords.latitudeBand(-80.0))
        assertNull(Coords.toUtm(85.0, 0.0))
        assertNull(Coords.toUtm(-80.5, 0.0))
    }

    @Test
    fun dms() {
        assertEquals("40°25'00.5\"N", Coords.toDms(40.4168, true))
        assertEquals("3°42'13.7\"W", Coords.toDms(-3.7038, false))
        assertEquals("33°51'24.5\"S", Coords.toDms(-33.8568, true))
        assertEquals("0°00'00.0\"E", Coords.toDms(0.0, false))
        // 59.99" must carry into the next minute, not show 60.0"
        assertEquals("10°01'00.0\"N", Coords.toDms(10.0 + 59.99 / 3600, true))
        assertEquals("40°25.008'N", Coords.toDm(40.4168, true))
        assertEquals("3°42.228'W", Coords.toDm(-3.7038, false))
    }

    @Test
    fun parseAndFormat() {
        assertEquals(40.4168 to -3.7038, Coords.parseDecimalPair("40.4168, -3.7038"))
        assertEquals(40.4168 to -3.7038, Coords.parseDecimalPair("40.4168 -3.7038"))
        assertEquals(40.4168 to -3.7038, Coords.parseDecimalPair("40,4168; -3,7038"))
        assertEquals(40.4168 to -3.7038, Coords.parseDecimalPair("40,4168 -3,7038"))
        assertNull(Coords.parseDecimalPair("91, 0"))
        assertNull(Coords.parseDecimalPair("hola"))
        assertEquals("-3.70380", Coords.fixed(-3.7038, 5))
        assertEquals("0.0", Coords.fixed(-0.01, 1))
        assertEquals("40.41680, -3.70380", Coords.toDecimal(40.4168, -3.7038))
    }

    @Test
    fun distanceAndBearing() {
        // One degree of longitude on the equator, mean radius 6371008.8 m
        assertTrue(abs(Coords.distance(0.0, 0.0, 0.0, 1.0) - 111195.08) < 0.1)
        assertTrue(abs(Coords.bearing(0.0, 0.0, 1.0, 0.0) - 0.0) < 1e-9)
        assertTrue(abs(Coords.bearing(0.0, 0.0, 0.0, 1.0) - 90.0) < 1e-9)
        assertTrue(abs(Coords.bearing(0.0, 0.0, -1.0, 0.0) - 180.0) < 1e-9)
        assertTrue(abs(Coords.bearing(0.0, 0.0, 0.0, -1.0) - 270.0) < 1e-9)
        // Madrid (Sol) -> Barcelona (Pl. Catalunya): ~505 km, heading ~ENE
        val d = Coords.distance(40.4168, -3.7038, 41.3870, 2.1700)
        assertTrue(d in 500_000.0..510_000.0, "d=$d")
        val b = Coords.bearing(40.4168, -3.7038, 41.3870, 2.1700)
        assertTrue(b in 70.0..80.0, "b=$b")
        assertEquals("850 m", Coords.formatDistance(850.2))
        assertEquals("12.4 km", Coords.formatDistance(12_400.0))
    }
}

class AnglesTest {
    @Test
    fun normalizeAndDiff() {
        assertEquals(350.0, Angles.normalize(-10.0))
        assertEquals(0.0, Angles.normalize(360.0))
        assertEquals(20.0, Angles.diff(350.0, 10.0))
        assertEquals(-20.0, Angles.diff(10.0, 350.0))
        assertEquals("N", Angles.cardinal(359.0))
        assertEquals("NO", Angles.cardinal(315.0, west = "O"))
    }

    @Test
    fun smootherDoesNotSwingThroughSouth() {
        val s = AngleSmoother(0.5)
        s.update(355.0)
        val v = s.update(5.0)
        assertTrue(v > 355.0 || v < 5.0, "smoothed $v should stay near north")
    }
}

class MorseTest {
    @Test
    fun sos() {
        assertEquals("...---...", Morse.toCode("sos"))
        val p = Morse.encode("SOS")
        // 3 dots, 3 dashes, 3 dots, intra-gaps of 1, final word gap 7
        assertEquals(listOf(1, 1, 1, 1, 1, 1, 3, 1, 3, 1, 3, 1, 1, 1, 1, 1, 1, 7), p.map { it.units })
        assertEquals(true, p.first().on)
        assertEquals(false, p.last().on)
    }

    @Test
    fun wordsAndAccents() {
        assertEquals(".- / -...", Morse.toCode("a b"))
        assertEquals("-. .. --.--", Morse.toCode("niñ"))
        assertEquals(".-", Morse.toCode("á"))
        assertEquals("", Morse.toCode("¿¿"))
        val p = Morse.encode("E E")
        assertEquals(listOf(true to 1, false to 7, true to 1, false to 7), p.map { it.on to it.units })
        assertEquals(16, Morse.totalUnits(p))
    }
}

class CprTest {
    @Test
    fun continuous() {
        val plan = CprPlan(110)
        assertEquals(1, plan.at(0.0).count)
        assertEquals(2, plan.at(plan.periodMs + 1).count)
        assertEquals(110, plan.at(60_000.0 - 1).count)
        assertTrue(plan.clickAt(plan.periodMs * 5 + 10))
        assertTrue(!plan.clickAt(plan.periodMs * 5 + 100))
    }

    @Test
    fun thirtyTwo() {
        val plan = CprPlan(110, 30, 5000.0)
        assertEquals(30, plan.at(plan.periodMs * 29.5).count)
        val pause = plan.at(plan.periodMs * 30 + 100)
        assertTrue(pause.inPause)
        assertEquals(1, pause.cycle)
        assertTrue(abs(pause.pauseLeftMs - 4900) < 1e-6)
        val next = plan.at(plan.periodMs * 30 + 5000 + 1)
        assertEquals(1, next.count)
        assertEquals(1, next.cycle)
        assertTrue(!next.inPause)
        assertTrue(!plan.clickAt(plan.periodMs * 30 + 10))
    }
}
