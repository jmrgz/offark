package org.offark.app.tools

import org.offark.app.tools.algo.Aprs
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class AprsTest {
    // ---- a 1200-baud AFSK transmitter, only for the tests (the app does not transmit)
    private fun addr(call: String, last: Boolean): ByteArray {
        val (c, ssid) = call.split('-').let { it[0] to (it.getOrNull(1)?.toInt() ?: 0) }
        val b = ByteArray(7) { i -> if (i < 6) ((c.getOrElse(i) { ' ' }.code) shl 1).toByte() else 0 }
        b[6] = (0x60 or (ssid shl 1) or (if (last) 1 else 0)).toByte()
        return b
    }

    private fun frame(src: String, dest: String, path: List<String>, info: String, rawDest: ByteArray? = null): ByteArray {
        val calls = listOf(dest, src) + path
        var b = ByteArray(0)
        calls.forEachIndexed { i, c -> b += if (i == 0 && rawDest != null) rawDest else addr(c, i == calls.size - 1) }
        b += byteArrayOf(0x03, 0xF0.toByte()) + info.encodeToByteArray()
        val fcs = Aprs.crcX25(b)
        return b + byteArrayOf(fcs.toByte(), (fcs shr 8).toByte())
    }

    private fun afsk(frame: ByteArray, markGain: Double = 1.0, spaceGain: Double = 1.0): ShortArray {
        val bits = ArrayList<Boolean>()
        fun flag() { for (k in 0 until 8) bits += (0x7E shr k) and 1 == 1 }
        repeat(30) { flag() }
        var ones = 0
        for (byte in frame) for (k in 0 until 8) {
            val b = (byte.toInt() shr k) and 1 == 1
            bits += b
            if (b) { ones++; if (ones == 5) { bits += false; ones = 0 } } else ones = 0
        }
        repeat(3) { flag() }
        val out = ArrayList<Short>()
        var level = true; var phase = 0.0; var t = 0.0
        repeat(800) { out += 0 }
        for (b in bits) {
            if (!b) level = !level // NRZI
            val f = if (level) 1200.0 else 2200.0
            val g = if (level) markGain else spaceGain
            t += 16_000 / 1200.0
            while (out.size - 800 < t) { phase += 2 * PI * f / 16_000; out += (sin(phase) * 12_000 * g).toInt().toShort() }
        }
        repeat(800) { out += 0 }
        return out.toShortArray()
    }

    private fun hear(sound: ShortArray, noise: Double = 0.0, seed: Int = 1): List<Aprs.Packet> {
        val r = Random(seed)
        val x = if (noise == 0.0) sound else ShortArray(sound.size) { (sound[it] + r.nextDouble(-noise, noise) * 32767).toInt().coerceIn(-32768, 32767).toShort() }
        val rx = Aprs.Receiver()
        return x.toList().chunked(4000).flatMap { rx.feed(it.toShortArray()) }
    }

    @Test fun plainPositionWithNoise() {
        val f = frame("EA1ABC-9", "APRS", listOf("WIDE1-1", "WIDE2-1"), "!4024.50N/00342.20W>Ruta a Navacerrada")
        val p = hear(afsk(f), noise = 0.15).single()
        assertEquals("EA1ABC-9", p.source)
        assertEquals(listOf("WIDE1-1", "WIDE2-1"), p.path)
        assertEquals(Aprs.Kind.POSITION, p.kind)
        assertTrue(abs(p.lat!! - 40.40833) < 1e-4 && abs(p.lon!! + 3.70333) < 1e-4, "${p.lat} ${p.lon}")
        assertEquals("Ruta a Navacerrada", p.text)
    }

    @Test fun walkieTiltsTheTones() {
        // de-emphasis: the 2200 Hz tone 7 dB under the 1200 Hz one (and the other way round)
        val f = frame("EB3XYZ", "APRS", emptyList(), ">En el refugio, todos bien")
        assertEquals("En el refugio, todos bien", hear(afsk(f, spaceGain = 0.45), 0.05).single().text)
        assertEquals(Aprs.Kind.STATUS, hear(afsk(f, markGain = 0.45), 0.05).single().kind)
    }

    @Test fun messageCompressedAndMicE() {
        val m = hear(afsk(frame("CT1AAA", "APRS", emptyList(), ":EA1ABC-9 :Llego en 20 min{12"))).single()
        assertEquals(Aprs.Kind.MESSAGE, m.kind); assertEquals("EA1ABC-9", m.to); assertEquals("Llego en 20 min", m.text)

        // Compressed (APRS 1.01 example): 49°30'N 72°45'W
        val c = Aprs.aprs("F1AAA", "APRS", emptyList(), "!/5L!!<*e7>7P[")
        assertEquals(Aprs.Kind.POSITION, c.kind)
        assertTrue(abs(c.lat!! - 49.5) < 1e-3 && abs(c.lon!! + 72.75) < 1e-3, "${c.lat} ${c.lon}")

        // Mic-E: 33°25.64'N 112°07.74'W (destination 332UVT; +100 degrees, west)
        val raw = ByteArray(7) { i -> if (i < 6) ("332UVT"[i].code shl 1).toByte() else 0x60 }
        val mic = hear(afsk(frame("W1ABC-7", "332UVT", emptyList(), "`(#fn\"Oj/]Kenwood", rawDest = raw))).single()
        assertEquals(Aprs.Kind.POSITION, mic.kind)
        assertTrue(abs(mic.lat!! - 33.42733) < 1e-4 && abs(mic.lon!! + 112.129) < 1e-3, "${mic.lat} ${mic.lon}")
    }

    @Test fun noiseAndOtherSoundsGiveNothing() {
        val r = Random(9)
        val noise = ShortArray(16_000 * 10) { (r.nextDouble(-1.0, 1.0) * 9000).toInt().toShort() }
        assertEquals(0, Aprs.Receiver().feed(noise).size)
        assertEquals(0, Aprs.Receiver().feed(org.offark.app.tools.algo.SoundModem.encode("hola que tal")).size)
        // a packet damaged in several places is dropped (one bit or one NRZI level is repaired: see below)
        val f = frame("EA1ABC", "APRS", emptyList(), "!4024.50N/00342.20W>x"); f[20] = (f[20].toInt() xor 0x5A).toByte()
        assertEquals(0, hear(afsk(f)).size)
        assertNotNull(Aprs.parse(frame("EA1ABC", "APRS", emptyList(), ">ok").copyOfRange(0, 19)))
    }

    // ---- through the air: a speaker, a room and a phone's microphone (diagnostic matrix, printed)
    private fun air(x: ShortArray, echo: Double, delayMs: Int, rt60: Double, wet: Double, stretch: Double, seed: Int): ShortArray {
        val rate = 16_000
        val rnd = Random(seed)
        // a different sample clock in the speaker: resample by [stretch]
        val n = (x.size / stretch).toInt()
        val y = DoubleArray(n) { i -> val p = i * stretch; val k = p.toInt(); val f = p - k
            if (k + 1 < x.size) x[k] * (1 - f) + x[k + 1] * f else 0.0 }
        val out = y.copyOf()
        val dl = rate * delayMs / 1000
        if (echo > 0) for (i in dl until n) out[i] += echo * y[i - dl]
        if (wet > 0) {
            val len = (rt60 * rate).toInt()
            val taps = (0 until 300).map { val d = rate / 200 + rnd.nextInt(len - rate / 200); d to (rnd.nextDouble(-1.0, 1.0) * kotlin.math.exp(-6.9 * d / len)) }
            val norm = wet / kotlin.math.sqrt(taps.sumOf { it.second * it.second })
            for ((d, g) in taps) { val k = g * norm; for (i in 0 until n - d) out[i + d] += k * y[i] }
        }
        return ShortArray(n) { out[it].toInt().coerceIn(-32768, 32767).toShort() }
    }

    /**
     * Speaker → room → microphone. Hidden on 19 dec after it read nothing from a PC's speakers (most likely the sound
     * went to a headset, as with DTMF on 21 dec). What it must survive; a hall's reverb (RT60 0.3 s at half the level of
     * the sound, or longer), or one tone 12 dB under the other plus an echo, stay out of reach of 1200-baud AFSK.
     */
    @Test fun throughTheAir() {
        val f = frame("EA1ABC-9", "APRS", listOf("WIDE1-1"), "!4024.50N/00342.20W>Ruta a Navacerrada")
        val failed = ArrayList<String>()
        for ((name, s) in listOf("flat" to afsk(f), "tilt-7dB" to afsk(f, spaceGain = 0.45), "tilt+7dB" to afsk(f, markGain = 0.45), "tilt-12dB" to afsk(f, spaceGain = 0.25)))
            for ((label, a) in listOf(
                "clock+0.1%" to air(s, 0.0, 0, 0.0, 0.0, 1.001, 1),
                "clock-0.5%" to air(s, 0.0, 0, 0.0, 0.0, 0.995, 1),
                "echo.3@2ms" to air(s, 0.3, 2, 0.0, 0.0, 1.0, 1),
                "echo.35@25ms" to air(s, 0.35, 25, 0.0, 0.0, 1.0, 1),
                "rev.3/.3" to air(s, 0.0, 0, 0.3, 0.3, 1.0, 2),
            )) {
                if (name == "tilt-12dB" && label.startsWith("echo") || label == "rev.3/.3" && name in setOf("tilt+7dB", "tilt-12dB")) continue
                val ok = (1..3).count { seed -> hear(a, 0.03, seed).any { it.text == "Ruta a Navacerrada" } }
                if (ok < 3) failed += "$name $label $ok/3"
            }
        assertTrue(failed.isEmpty(), failed.joinToString())
    }

    @Test fun oneWrongBitIsRepaired() {
        val f = frame("EA1ABC", "APRS", emptyList(), "!4024.50N/00342.20W>arreglado")
        f[25] = (f[25].toInt() xor 0x08).toByte()
        assertEquals("arreglado", hear(afsk(f)).single().text)
    }

    @Test fun aMinuteOfNoiseInventsNoPacket() {
        // the repair tries ~1000 variants of every broken frame: noise must still give nothing
        for (seed in 1..6) {
            val r = Random(seed)
            var lp = 0.0
            val noise = ShortArray(16_000 * 10) { lp = lp * 0.6 + r.nextDouble(-1.0, 1.0) * 0.4; (lp * 20000).toInt().toShort() }
            assertEquals(0, Aprs.Receiver().feed(noise).size, "seed $seed")
        }
    }
}
