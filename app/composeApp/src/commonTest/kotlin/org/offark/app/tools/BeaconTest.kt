package org.offark.app.tools

import org.offark.app.tools.algo.Beacon
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class BeaconTest {
    @Test fun messageFitsTheScanResponse() {
        val b = Beacon.encode("SOS 2 heridos en el sótano")
        assertEquals(Beacon.MAX_BYTES, b.size)
        assertEquals("SOS 2 heridos", Beacon.decode(b))
        assertEquals("Nino aqui", Beacon.decode(Beacon.encode("  Niño aquí ")))
        assertEquals("", Beacon.decode(null))
        assertEquals(Beacon.MAX_BYTES - 3, Beacon.left("SOS"))
    }

    @Test fun nearnessAndTrend() {
        assertEquals(Beacon.Band.VERY_NEAR, Beacon.band(-55.0))
        assertEquals(Beacon.Band.FAR, Beacon.band(-85.0))
        var now = 0L
        val t = Beacon.Track(-90, now)
        // walking towards it: the signal grows, with ±5 dB jumps
        for (i in 0 until 40) { now += 200; t.add(-90 + i + (if (i % 2 == 0) 5 else -5), now) }
        assertEquals(Beacon.Trend.CLOSER, t.trend)
        for (i in 0 until 80) { now += 200; t.add(-50 + (if (i % 2 == 0) 5 else -5), now) }
        assertEquals(Beacon.Trend.SAME, t.trend)
        assertTrue(Beacon.beepEvery(-50.0) < Beacon.beepEvery(-90.0))
    }
}
