package org.offark.app.tools.algo

import kotlin.test.Test
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ResectionTest {
    @Test
    fun findsMeFromTwoBearings() {
        val me = 42.5 to 1.2
        val a = 42.56 to 1.25   // a peak to the NE
        val b = 42.47 to 1.30   // a village to the SE
        val ba = Coords.bearing(me.first, me.second, a.first, a.second)
        val bb = Coords.bearing(me.first, me.second, b.first, b.second)
        val f = assertNotNull(Resection.locate(a.first, a.second, ba, b.first, b.second, bb))
        assertTrue(Coords.distance(f.lat, f.lon, me.first, me.second) < 1.0, "$f")
        assertTrue(f.crossingDeg > 40 && f.errorM in 100.0..2000.0, "$f")
    }

    @Test
    fun refusesParallelOrBehind() {
        // both places straight north of each other and the same bearing: no crossing
        assertNull(Resection.locate(43.0, 1.0, 0.0, 44.0, 1.0, 0.0))
        // bearings that would put the places behind me
        val me = 40.0 to -3.0
        val a = 40.1 to -3.0; val b = 40.0 to -2.9
        val ba = Coords.bearing(me.first, me.second, a.first, a.second)
        val bb = Coords.bearing(me.first, me.second, b.first, b.second)
        assertNull(Resection.locate(a.first, a.second, ba + 180, b.first, b.second, bb + 180))
    }

    @Test
    fun southernAndAcrossTheDateLine() {
        val me = -41.0 to 179.95
        val a = -40.9 to -179.9; val b = -41.05 to 179.85
        val f = assertNotNull(Resection.locate(a.first, a.second, Coords.bearing(me.first, me.second, a.first, a.second), b.first, b.second, Coords.bearing(me.first, me.second, b.first, b.second)))
        assertTrue(Coords.distance(f.lat, f.lon, me.first, me.second) < 1.0, "$f")
    }
}
