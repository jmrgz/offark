package org.offark.app.tools.algo

import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class BleSensorsTest {
    private fun hex(s: String): ByteArray = s.replace(" ", "").chunked(2).map { it.toInt(16).toByte() }.toByteArray()
    private fun near(a: Double?, b: Double, tol: Double = 0.001) = assertTrue(a != null && abs(a - b) < tol, "$a != $b")

    @Test
    fun bthomeSpecExample() {
        // bthome.io: service data D2FC 40 02C409 03BF13 → 25.00 °C, 50.55 %
        val r = assertNotNull(BleSensors.decode(mapOf(BleSensors.UUID_BTHOME to hex("40 02C409 03BF13")), emptyMap()))
        assertEquals(BleSensors.Kind.BTHOME, r.kind)
        near(r.tempC, 25.0); near(r.humidity, 50.55)
    }

    @Test
    fun bthomeObjectsOfTheSpec() {
        near(BleSensors.bthome(hex("40 4511 01"))?.tempC, 27.3)
        near(BleSensors.bthome(hex("40 57EA"))?.tempC, -22.0)
        assertEquals(1250, BleSensors.bthome(hex("40 12E204"))?.co2)
        near(BleSensors.bthome(hex("40 04138A01"))?.pressureHpa, 1008.83)
        near(BleSensors.bthome(hex("40 2E23"))?.humidity, 35.0)
        assertEquals(3090, BleSensors.bthome(hex("40 0D120C"))?.pm25)
        // packet id and battery before the temperature; voltage skipped by its length
        val r = assertNotNull(BleSensors.bthome(hex("40 0007 0164 02C409 0C020C 12E204")))
        assertEquals(100, r.battery); near(r.tempC, 25.0); assertEquals(1250, r.co2)
    }

    @Test
    fun shellyBluHtWithItsButtonEvent() {
        // Shelly BLU H&T: packet id, battery, humidity, button event, temperature 0.1 °C (the temperature comes last)
        val r = assertNotNull(BleSensors.bthome(hex("44 0001 0164 2E30 3A00 45E600")))
        assertEquals(100, r.battery); near(r.humidity, 48.0); near(r.tempC, 23.0)
        // a command (variable length) and device information are skipped, not the end
        near(BleSensors.bthome(hex("40 3B010305 F00100 F2000102 02C409"))?.tempC, 25.0)
    }

    @Test
    fun bthomeStopsAtUnknownIdsAndFlagsEncryption() {
        val r = assertNotNull(BleSensors.bthome(hex("40 02C409 7F 0102 03BF13")))
        near(r.tempC, 25.0); assertNull(r.humidity)
        assertTrue(assertNotNull(BleSensors.bthome(hex("41 AABBCCDD"))).encrypted)
        assertNull(BleSensors.bthome(hex("20 02C409"))) // version 1
    }

    @Test
    fun pvvxCustomFormat() {
        // MAC, 23.45 °C, 56.78 %, 2950 mV, 87 %, counter, flags
        val b = hex("112233445566 2909 2E16 860B 57 01 00")
        val r = assertNotNull(BleSensors.decode(mapOf(BleSensors.UUID_ENV to b), emptyMap()))
        assertEquals(BleSensors.Kind.PVVX, r.kind)
        near(r.tempC, 23.45); near(r.humidity, 56.78); assertEquals(87, r.battery)
        near(BleSensors.env(hex("112233445566 06FF 2E16 860B 57 01 00"))?.tempC, -2.5) // 0xFF06 = -250
    }

    @Test
    fun goveeH5075SignBitNotTwosComplement() {
        val warm = assertNotNull(BleSensors.decode(emptyMap(), mapOf(BleSensors.CO_GOVEE to hex("00 03D284 64 00"))))
        near(warm.tempC, 25.0); near(warm.humidity, 50.0); assertEquals(100, warm.battery)
        val cold = assertNotNull(BleSensors.govee(hex("00 80639C 64 00")))
        near(cold.tempC, -2.5); near(cold.humidity, 50.0)
    }

    @Test
    fun ruuviFormat5SpecVectors() {
        val r = assertNotNull(BleSensors.decode(emptyMap(), mapOf(BleSensors.CO_RUUVI to hex("0512FC5394C37C0004FFFC040CAC364200CDCBB8334C884F"))))
        near(r.tempC, 24.3); near(r.humidity, 53.49); near(r.pressureHpa, 1000.44)
        assertNull(BleSensors.ruuvi(hex("058000FFFFFFFF800080008000FFFFFFFFFFFFFFFFFFFFFF")))
    }

    @Test
    fun aranet4WithIntegration() {
        // flags (bit5), version 1.2.3, 4 unused, CO2 812, 22.5 °C (450 × 0.05), 1013.2 hPa, 45 %, 90 %, green, 300 s, 120 s
        val m = hex("21 03 02 01 00000000 2C03 C201 9427 2D 5A 01 2C01 7800")
        val r = assertNotNull(BleSensors.decode(emptyMap(), mapOf(BleSensors.CO_ARANET to m)))
        assertEquals(812, r.co2); near(r.tempC, 22.5); near(r.pressureHpa, 1013.2); near(r.humidity, 45.0); assertEquals(90, r.battery)
        assertNull(BleSensors.aranet4(hex("01 03 02 01 00000000 2C03 C201 9427 2D 5A 01 2C01 7800"))) // integration off
    }

    @Test
    fun co2Bands() {
        assertEquals(BleSensors.Co2Level.GOOD, BleSensors.co2Level(650))
        assertEquals(BleSensors.Co2Level.VENTILATE, BleSensors.co2Level(1200))
        assertEquals(BleSensors.Co2Level.BAD, BleSensors.co2Level(2500))
        assertEquals(BleSensors.Co2Level.DANGER, BleSensors.co2Level(6000))
    }

    @Test
    fun presenceLearnsThenCountsArrivals() {
        val p = Presence(salt = 42L, baselineMs = 120_000L)
        assertNull(p.seen("AA", -80, 0))
        assertNull(p.seen("BB", -50, 10_000))
        assertTrue(p.snapshot(20_000).learning)
        assertNull(p.seen("AA", -80, 130_000)) // already known
        val a = assertNotNull(p.seen("CC", -55, 140_000))
        assertTrue(a.near)
        val s = p.snapshot(150_000)
        assertEquals(1, s.newRecent); assertEquals(1, s.nearNewRecent); assertEquals(3, s.total)
        assertEquals(2, s.now) // BB not heard in the last minute
        assertTrue(p.snapshot(150_000 + 6 * 60_000).newRecent == 0)
        assertTrue(p.key("AA") != Presence(7L).key("AA")) // a new salt each session
    }
}
