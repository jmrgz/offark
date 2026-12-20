package org.offark.app.maps.mine

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class RouteFollowTest {
    // A straight route going north about 1.1 km
    private val route = listOf(TrackPt(40.0, -3.0, 600.0), TrackPt(40.005, -3.0, 650.0), TrackPt(40.01, -3.0, 620.0))

    @Test
    fun distanceToTheRoute() {
        val on = RouteFollow.nearest(route, 40.004, -3.0)
        assertTrue(on.distance < 1)
        // ~85 m east (1 deg lon at 40° ≈ 85.3 km)
        val off = RouteFollow.nearest(route, 40.004, -2.999)
        assertTrue(off.distance in 80.0..90.0, "${off.distance}")
        assertEquals(0, off.index)
    }

    @Test
    fun profileCountsUpAndDown() {
        val p = ElevationProfile.of(listOf(route))!!
        assertEquals(600.0, p.minM); assertEquals(650.0, p.maxM)
        assertEquals(50.0, p.ascentM); assertEquals(30.0, p.descentM)
        assertEquals(null, ElevationProfile.of(listOf(listOf(TrackPt(1.0, 1.0), TrackPt(1.1, 1.0)))))
    }
}
