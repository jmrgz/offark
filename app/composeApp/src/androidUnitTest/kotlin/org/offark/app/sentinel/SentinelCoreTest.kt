package org.offark.app.sentinel

import kotlin.test.Test
import org.offark.app.messages.toHex
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class SentinelCoreTest {
    @Test fun noiseFiresOnALoudSoundNotOnAClickOrTheRoom() {
        val d = NoiseDetector(Sensitivity.MEDIUM)
        var t = 0L
        fun feed(db: Double) = d.feed(db, t).also { t += 100 }
        repeat(50) { assertNull(feed(-55.0 + (it % 3))) } // a quiet room with a little variation
        assertNull(feed(-38.0)) // one click: a single window, not far over the threshold
        repeat(5) { feed(-55.0) }
        assertNull(feed(-38.0))
        val over = assertNotNull(feed(-38.0)) // a voice or a dragged chair: two windows
        assertTrue(over > 15)
        assertNull(feed(-38.0)) // cooling down
    }

    @Test fun noiseFiresOnOneSharpBang() {
        val d = NoiseDetector(Sensitivity.MEDIUM)
        var t = 0L
        fun feed(db: Double) = d.feed(db, t).also { t += 100 }
        repeat(50) { assertNull(feed(-55.0)) }
        val over = assertNotNull(feed(-27.0)) // a clap or a slammed door: one window, well over
        assertTrue(over >= Sensitivity.MEDIUM.noiseDb + NoiseDetector.IMPULSE_EXTRA_DB)
    }

    @Test fun noiseIgnoresTheWarmUpAndSilence() {
        val d = NoiseDetector(Sensitivity.HIGH)
        assertNull(d.feed(-40.0, 0)); assertNull(d.feed(-10.0, 100)); assertNull(d.feed(-10.0, 200)) // warming up
        val q = NoiseDetector(Sensitivity.HIGH)
        repeat(40) { q.feed(-95.0, it * 100L) }
        assertNull(q.feed(-80.0, 4100)); assertNull(q.feed(-80.0, 4200)) // still under the floor
    }

    @Test fun aSteadyNewNoiseStopsFiring() {
        val d = NoiseDetector(Sensitivity.MEDIUM)
        var t = 0L
        repeat(40) { d.feed(-55.0, t); t += 100 }
        var fired = 0
        repeat(6000) { if (d.feed(-35.0, t) != null) fired++; t += 100 } // ten minutes of rain
        assertTrue(fired in 1..40, "fired $fired times")
        assertNull(d.feed(-35.0, t + 100))
    }

    @Test fun knockFiresOnAJoltNotOnStillnessOrSlowTilt() {
        val k = KnockDetector(Sensitivity.MEDIUM)
        var t = 0L
        repeat(100) { assertNull(k.feed(0.01 * (it % 2), 0.0, 9.81, t)); t += 20 }
        repeat(100) { assertNull(k.feed(0.002 * it, 0.0, 9.81, t)); t += 20 } // slowly tilting
        assertNotNull(k.feed(0.2, 1.5, 9.81, t)); t += 20
        assertNull(k.feed(0.2, -1.5, 9.81, t)) // cooling down
        assertNull(KnockDetector(Sensitivity.LOW).apply { repeat(30) { feed(0.0, 0.0, 9.81, it * 20L) } }.feed(0.0, 1.0, 9.81, 700))
    }

    @Test fun pairingCodeRoundTripAndOnlyLanAddresses() {
        val p = Pairing(ByteArray(16) { it.toByte() }, listOf("192.168.1.34", "10.0.0.2"), 47630)
        val back = assertNotNull(Pairing.parse(p.code()))
        assertEquals(listOf("192.168.1.34", "10.0.0.2"), back.hosts)
        assertEquals(47630, back.port)
        assertTrue(back.key.contentEquals(p.key))
        assertNull(Pairing.parse(p.code().replace("192.168.1.34", "8.8.8.8")))
        assertNull(Pairing.parse(p.code().replace("192.168.1.34", "example.com")))
        assertNull(Pairing.parse("offark-centinela:1:00:192.168.1.2:47630"))
        assertNotNull(Pairing.parse(p.code().replace("192.168.1.34,10.0.0.2", "127.0.0.1")))
        assertNull(Pairing.parse(p.code().replace("192.168.1.34", "127.0.0.2")))
        assertTrue(Pairing.isPrivateIpv4("172.20.1.1"))
        assertFalse(Pairing.isPrivateIpv4("172.32.1.1"))
        assertFalse(Pairing.isPrivateIpv4("192.168.01.1"))
    }

    @Test fun signedChannelAcceptsOnlyTheRightKeyOnceAndInOrder() {
        val key = ByteArray(16) { 7 }
        val g = SignedChannel(key, 'g', ByteArray(16) { 1 })
        val s = SignedChannel(key, 's', ByteArray(16) { 2 })
        assertTrue(s.takeHello(g.hello()) && g.takeHello(s.hello()))
        val a = s.seal("EVENT", "noise|+18 dB|14:32")
        val f = assertNotNull(g.open(a))
        assertEquals("EVENT", f.type); assertEquals("noise|+18 dB|14:32", f.body)
        assertNull(g.open(a), "replayed")
        assertNotNull(s.open(g.seal("ARM")))
        assertNull(s.open(s.seal("ARM").also { }), "own line echoed back")
        // A neighbour with another key
        val evil = SignedChannel(ByteArray(16) { 9 }, 's', ByteArray(16) { 2 })
        evil.takeHello(g.hello())
        assertNull(g.open(evil.seal("DISARM").replace(Regex("^\\d+"), "99")))
        // Tampered body
        val b = s.seal("EVENT", "knock").split(' ').toMutableList()
        b[2] = b[2].reversed()
        assertNull(g.open(b.joinToString(" ")))
        // A recording from an earlier connection (other nonces)
        val g2 = SignedChannel(key, 'g', ByteArray(16) { 3 }); g2.takeHello(s.hello())
        assertNull(g2.open(s.seal("DISARM")))
    }

    @Test fun coverageFromBeatsAndPings() {
        val p = SentinelGuard.Peer("Puerta", "", true, lastHeard = 100_000, state = WatchState.ARMED, rtt = 8, lastPong = 100_000)
        assertEquals(Coverage.GOOD, Coverage.of(p, 104_000))
        assertEquals(Coverage.WEAK, Coverage.of(p, 113_000)) // two beats missing
        assertEquals(Coverage.NONE, Coverage.of(p, 121_000))
        assertEquals(Coverage.WEAK, Coverage.of(p.copy(rtt = 900), 101_000)) // slow answers
        assertEquals(Coverage.WEAK, Coverage.of(p.copy(lastHeard = 112_000), 113_000)) // beats fine, pings unanswered
        assertEquals(Coverage.NONE, Coverage.of(p.copy(connected = false), 100_500))
    }

    private fun frame(base: Int, patch: Int? = null, x0: Int = 0, w: Int = 0): ByteArray {
        val f = ByteArray(MotionDetector.W * MotionDetector.H)
        for (y in 0 until MotionDetector.H) for (x in 0 until MotionDetector.W) {
            val noise = (x * 7 + y * 13) % 5 // a little texture
            val v = if (patch != null && x in x0 until x0 + w) patch else base + noise
            f[y * MotionDetector.W + x] = v.coerceIn(0, 255).toByte()
        }
        return f
    }

    @Test fun motionFiresOnAPersonNotOnTheLights() {
        val d = MotionDetector(Sensitivity.MEDIUM)
        var t = 0L
        fun feed(f: ByteArray) = d.feed(f, t).also { t += 500 }
        repeat(10) { assertNull(feed(frame(90))) } // a still room
        assertNull(feed(frame(150))) // the light switched on: every pixel alike
        assertNull(feed(frame(150)))
        assertTrue(d.last < 0.01)
        repeat(5) { feed(frame(150)) }
        assertNull(feed(frame(150, patch = 30, x0 = 20, w = 10))) // a dark figure: the first frame
        val share = assertNotNull(feed(frame(150, patch = 30, x0 = 22, w = 10))) // and the next
        assertTrue(share > 0.1)
        assertNull(feed(frame(150, patch = 30, x0 = 24, w = 10))) // cooling down
    }

    @Test fun meshAddressesHaveTheFormatTheLinkAccepts() {
        // Guard -> sentinel: "address:publicKey"; sentinel -> guard: its address (both hex, as Mensajes keeps them)
        val id = org.offark.app.messages.LxIdentity.generate()
        val addr = id.address.toHex()
        val pub = id.publicKey.toHex()
        assertTrue(MeshAddress.FULL.matches("$addr:$pub"))
        assertTrue(MeshAddress.ADDRESS.matches(addr))
        assertTrue(!MeshAddress.ADDRESS.matches("$addr:$pub"))
        assertTrue(!MeshAddress.FULL.matches("x$addr:$pub"))
    }

    @Test fun motionOnlyCountsInTheChosenZone() {
        // A figure moving in the left quarter of the picture (zone column 0: cells 0, 4, 8)
        fun run(zone: Set<Int>): Boolean {
            val d = MotionDetector(Sensitivity.MEDIUM).also { it.zone = zone }
            var t = 0L
            repeat(10) { d.feed(frame(90), t); t += 500 }
            var fired = false
            for (x in listOf(2, 4, 6)) { if (d.feed(frame(90, patch = 20, x0 = x, w = 8), t) != null) fired = true; t += 500 }
            return fired
        }
        assertTrue(!run(setOf(3, 7, 11))) // only the right side watched (the window is on the left)
        assertTrue(run(setOf(0, 4, 8)))
        assertTrue(run(emptySet())) // no zone: everything
        assertEquals(setOf(0, 4, 8), MotionDetector.parseZone(MotionDetector.zoneCode(setOf(8, 0, 4))))
        assertEquals(emptySet(), MotionDetector.parseZone("x,99,"))
        assertEquals(11, MotionDetector.cellOf(MotionDetector.W * MotionDetector.H - 1))
    }

    @Test fun motionWaitsForTheWarmUpAndFollowsSensitivity() {
        val low = MotionDetector(Sensitivity.LOW)
        val high = MotionDetector(Sensitivity.HIGH)
        var t = 0L
        repeat(3) { assertNull(low.feed(frame(90, patch = 200, x0 = it * 10, w = 10), t)); t += 500 } // warming up
        repeat(10) { low.feed(frame(90), t); high.feed(frame(90), t); t += 500 }
        // A small change (2 columns of 64, ~3 %): only the high sensitivity sees it
        var lowFired = false
        var highFired = false
        repeat(2) {
            if (low.feed(frame(90, patch = 220, x0 = 40, w = 2), t) != null) lowFired = true
            if (high.feed(frame(90, patch = 220, x0 = 40, w = 2), t) != null) highFired = true
            t += 500
        }
        assertTrue(highFired)
        assertTrue(!lowFired)
    }

    @Test fun guardNoticesASentinelThatTurnsOffByItself() {
        assertTrue(WatchState.unexpectedOff(WatchState.ARMED, WatchState.DISARMED, ordered = false)) // restarted, or disarmed on it
        assertTrue(!WatchState.unexpectedOff(WatchState.ARMED, WatchState.DISARMED, ordered = true)) // the guard asked
        assertTrue(!WatchState.unexpectedOff(WatchState.arming(5), WatchState.DISARMED, ordered = false)) // a countdown cancelled
        assertTrue(!WatchState.unexpectedOff(null, WatchState.DISARMED, ordered = false)) // first time seen
        assertTrue(!WatchState.unexpectedOff(WatchState.ARMED, WatchState.ARMED, ordered = false))
    }

    @Test fun wifiQrIsTheStandardFormatEscaped() {
        assertEquals("WIFI:T:WPA;S:AndroidShare_1234;P:abc12345;;", wifiQr("AndroidShare_1234", "abc12345"))
        assertEquals("WIFI:T:WPA;S:Mi\\;red\\:1;P:a\\,b\\\\c\\\"d;;", wifiQr("Mi;red:1", "a,b\\c\"d"))
        assertEquals("WIFI:T:nopass;S:Abierta;;", wifiQr("Abierta", null))
    }
}
