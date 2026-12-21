package org.offark.app.tools

import org.offark.app.tools.algo.SoundModem
import kotlin.math.PI
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** F65: text over sound, through what a room and two phones do to it. */
class SoundModemTest {
    /** What the other phone hears: quieter, delayed, with noise, a hum and its own clock ([clock] 1.003 = 0.3 % fast). */
    private fun hear(sent: ShortArray, gain: Double = 0.3, noise: Double = 0.0, delay: Int = 0, clock: Double = 1.0, hum: Double = 0.0, seed: Int = 1): ShortArray {
        val rnd = Random(seed)
        val n = ((sent.size + delay) / clock).toInt() + 2000
        return ShortArray(n) { i ->
            val src = i * clock - delay
            val a = src.toInt()
            val v = if (a in 0 until sent.size - 1) {
                val f = src - a
                sent[a] * (1 - f) + sent[a + 1] * f
            } else 0.0
            val s = v * gain + (rnd.nextDouble() * 2 - 1) * noise * 32767 + sin(2 * PI * 50 * i / SoundModem.RATE) * hum * 32767
            s.roundToInt().coerceIn(-32768, 32767).toShort()
        }
    }

    @Test
    fun roundTrip() {
        for (msg in listOf("SOS", "Estamos bien, en el refugio norte. Agua para 2 días.", "Ñandú — 🙂 ok", "")) {
            val got = SoundModem.decode(hear(SoundModem.encode(msg), delay = 1234))
            assertEquals(msg, got?.text)
        }
    }

    @Test
    fun throughNoiseHumAndDriftingClocks() {
        val msg = "Necesitamos insulina en la calle Mayor 12"
        val sound = SoundModem.encode(msg)
        assertEquals(msg, SoundModem.decode(hear(sound, gain = 0.05, noise = 0.02, delay = 777, seed = 2))?.text, "quiet, noisy room")
        assertEquals(msg, SoundModem.decode(hear(sound, hum = 0.2, delay = 50))?.text, "mains hum")
        assertEquals(msg, SoundModem.decode(hear(sound, clock = 1.002, delay = 300))?.text, "clock 0.2 % fast")
        assertEquals(msg, SoundModem.decode(hear(sound, clock = 0.998, delay = 300))?.text, "clock 0.2 % slow")
    }

    /** RBJ biquad (peaking when [gainDb] != 0, else high-pass), to bend the channel like a small speaker does. */
    private fun biquad(x: DoubleArray, f0: Double, q: Double, gainDb: Double, highPass: Boolean): DoubleArray {
        val w = 2 * PI * f0 / SoundModem.RATE
        val alpha = sin(w) / (2 * q)
        val c = kotlin.math.cos(w)
        val a0: Double; val b: DoubleArray; val a: DoubleArray
        if (highPass) {
            a0 = 1 + alpha
            b = doubleArrayOf((1 + c) / 2, -(1 + c), (1 + c) / 2); a = doubleArrayOf(-2 * c, 1 - alpha)
        } else {
            val g = 10.0.pow(gainDb / 40)
            a0 = 1 + alpha / g
            b = doubleArrayOf(1 + alpha * g, -2 * c, 1 - alpha * g); a = doubleArrayOf(-2 * c, 1 - alpha / g)
        }
        val y = DoubleArray(x.size)
        var x1 = 0.0; var x2 = 0.0; var y1 = 0.0; var y2 = 0.0
        for (i in x.indices) {
            val v = (b[0] * x[i] + b[1] * x1 + b[2] * x2 - a[0] * y1 - a[1] * y2) / a0
            x2 = x1; x1 = x[i]; y2 = y1; y1 = v; y[i] = v
        }
        return y
    }

    @Test
    fun throughASpeakerThatHidesTheLowTone() {
        // What a real laptop speaker and phone microphone did (18 dec): 1200 Hz arrived ~15 dB under 1650 Hz, with
        // a resonance near 1650 Hz and a short echo. Before tone equalization no message got through.
        val msg = "Mensaje largo: estamos bien en el refugio norte, traed agua y pilas"
        var y = SoundModem.encode(msg).map { it.toDouble() }.toDoubleArray()
        y = biquad(y, 1650.0, 1.5, 12.0, highPass = false)
        y = biquad(y, 1700.0, 0.9, 0.0, highPass = true)
        y = biquad(y, 1700.0, 0.9, 0.0, highPass = true)
        val echo = DoubleArray(y.size + 400) { i -> (if (i < y.size) y[i] else 0.0) + (if (i >= 400 && i - 400 < y.size) 0.4 * y[i - 400] else 0.0) }
        val peak = echo.maxOf { kotlin.math.abs(it) }
        val out = ShortArray(echo.size) { (echo[it] / peak * 12000).roundToInt().toShort() }
        assertEquals(msg, SoundModem.decode(hear(out, gain = 1.0, noise = 0.003, delay = 321))?.text)
    }

    @Test
    fun twoMessagesAndLimits() {
        val both = SoundModem.encode("uno") + ShortArray(3000) + SoundModem.encode("dos")
        assertEquals(listOf("uno", "dos"), SoundModem.decodeAll(hear(both, delay = 99)).map { it.text })
        val long = "x".repeat(300)
        assertEquals(SoundModem.MAX_BYTES, SoundModem.decode(SoundModem.encode(long))?.text?.length)
        // a cut in the middle of a character is moved back, never left half
        val cut = SoundModem.decode(SoundModem.encode("a".repeat(119) + "ñ"))!!.text
        assertEquals("a".repeat(119), cut)
        assertTrue(SoundModem.seconds("Hola") in 1.0..3.0)
        assertEquals(0x29B1, SoundModem.crc16("123456789".encodeToByteArray()))
    }

    @Test
    fun noiseAloneIsNothing() {
        val rnd = Random(4)
        val noise = ShortArray(SoundModem.RATE * 5) { (rnd.nextDouble() * 2 - 1).times(8000).toInt().toShort() }
        assertEquals(null, SoundModem.decode(noise))
        // a damaged message is dropped, not shown wrong
        val sound = SoundModem.encode("Hola qué tal")
        for (i in sound.size / 2 until sound.size / 2 + SoundModem.SYMBOL * 2) sound[i] = 0
        assertEquals(null, SoundModem.decode(sound))
    }

    /** A room's echo: the sound again [d1] samples later at [a1] and [d2] later at [a2]. */
    private fun echo(x: ShortArray, d1: Int, a1: Double, d2: Int, a2: Double): ShortArray = ShortArray(x.size + d2) { i ->
        val v = (if (i < x.size) x[i].toDouble() else 0.0) +
            (if (i - d1 in x.indices) a1 * x[i - d1] else 0.0) + (if (i - d2 in x.indices) a2 * x[i - d2] else 0.0)
        v.roundToInt().coerceIn(-32768, 32767).toShort()
    }

    @Test
    fun throughARoomsEcho() {
        val msg = "Estamos bien, en el refugio norte. Agua para 2 días."
        val sound = SoundModem.encode(msg, amplitude = 0.5)
        val results = listOf(
            Triple(400, 0.35, 960) to 0.2, Triple(240, 0.5, 800) to 0.3, Triple(160, 0.6, 560) to 0.35,
        ).map { (a, a2) ->
            val (d1, a1, d2) = a
            val got = SoundModem.decode(hear(echo(sound, d1, a1, d2, a2), noise = 0.01, delay = 321, seed = d1))?.text
            "$d1/$a1/$d2/$a2 -> " + (if (got == msg) "ok" else "FAIL")
        }
        assertTrue(results.all { it.endsWith("ok") }, results.toString())
    }

    /** A bare, tiled room: a diffuse tail that dies away 60 dB in [rt60] seconds (random reflections from 5 ms on). */
    private fun reverb(x: ShortArray, rt60: Double, wet: Double, seed: Int): ShortArray {
        val rate = SoundModem.RATE
        val len = (rt60 * rate).toInt()
        val rnd = Random(seed)
        val taps = (0 until 400).map { val d = rate / 200 + rnd.nextInt(len - rate / 200); d to (rnd.nextDouble(-1.0, 1.0) * 10.0.pow(-3.0 * d / len)) }
        val norm = wet / kotlin.math.sqrt(taps.sumOf { it.second * it.second })
        val out = DoubleArray(x.size + len)
        for (i in x.indices) out[i] += x[i].toDouble()
        for ((d, g) in taps) { val k = g * norm; for (i in x.indices) out[i + d] += k * x[i] }
        return ShortArray(out.size) { out[it].roundToInt().coerceIn(-32768, 32767).toShort() }
    }

    @Test
    fun throughAReverberantRoom() {
        val msg = "Estamos bien, en el refugio norte. Agua para 2 días."
        val sound = SoundModem.encode(msg, amplitude = 0.4)
        val results = listOf(0.3 to 0.5, 0.5 to 0.7, 0.8 to 1.0).map { (rt, wet) ->
            val got = SoundModem.decode(hear(reverb(sound, rt, wet, 5), noise = 0.01, delay = 99))?.text
            "rt60 $rt wet $wet -> " + (if (got == msg) "ok" else "FAIL")
        }
        // A living room or a tiled bathroom must work; a hall with 0.8 s of reverb as loud as the voice (far from the
        // speaker) does not, which is why the screen says 0.5-2 m (21 dec 2026)
        assertTrue(results.take(2).all { it.endsWith("ok") }, results.toString())
    }
}
