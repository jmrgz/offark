package org.offark.app.tools

import org.offark.app.tools.algo.SoundModem
import kotlin.math.PI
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
}
