package org.offark.app.tools

import org.offark.app.tools.algo.SoundModem
import org.offark.app.tools.algo.UltraModem
import kotlin.math.PI
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class UltraModemTest {
    private val msg = "Salimos a las 6 por la puerta de atrás"

    @Test fun roundTrip() {
        assertEquals(msg, UltraModem.decode(UltraModem.encode(msg))?.text)
        // the normal modem is unchanged and does not read ultrasound (nor the other way round)
        assertEquals(msg, SoundModem.decode(SoundModem.encode(msg))?.text)
        assertEquals(null, SoundModem.decodeAll(UltraModem.encode(msg)).firstOrNull())
    }

    /** A cheap speaker and microphone: the higher tones arrive weaker; a voice and noise in the room. */
    @Test fun throughAPhoneInARoom() {
        val clean = UltraModem.encode(msg, amplitude = 0.3)
        // roll-off: about -4 dB per tone step (19.35 kHz arrives ~12 dB under 18 kHz) with a 3-tap smoothing
        val rolled = ShortArray(clean.size) { i ->
            val a = clean[i].toDouble(); val b = if (i > 0) clean[i - 1].toDouble() else 0.0; val c = if (i > 1) clean[i - 2].toDouble() else 0.0
            ((a + 0.9 * b + 0.45 * c) / 2.35).toInt().toShort()
        }
        val r = Random(5)
        val room = ShortArray(rolled.size + 48_000) { i ->
            val t = i / 48_000.0
            val voice = 9000 * sin(2 * PI * 220 * t) * (0.6 + 0.4 * sin(2 * PI * 3 * t)) + 4000 * sin(2 * PI * 1300 * t)
            val noise = r.nextDouble(-1.0, 1.0) * 700
            val s = if (i >= 24_000 && i - 24_000 < rolled.size) rolled[i - 24_000].toDouble() else 0.0
            (s + voice + noise).toInt().coerceIn(-32768, 32767).toShort()
        }
        assertEquals(msg, UltraModem.decodeAll(room).firstOrNull()?.text)
    }

    /** Almost nothing below 16 kHz: no audible clicks at the start, end or between tones. */
    @Test fun nearlySilentToAdults() {
        val x = UltraModem.encode(msg)
        // windowed-sinc low-pass at 15 kHz, 127 taps
        val n = 127; val fc = 15_000.0 / 48_000
        val h = DoubleArray(n) { k ->
            val m = k - n / 2
            val sinc = if (m == 0) 2 * fc else sin(2 * PI * fc * m) / (PI * m)
            sinc * (0.42 - 0.5 * kotlin.math.cos(2 * PI * k / (n - 1)) + 0.08 * kotlin.math.cos(4 * PI * k / (n - 1)))
        }
        var all = 0.0; var low = 0.0
        for (i in n until x.size) {
            var y = 0.0
            for (k in 0 until n) y += h[k] * x[i - k]
            low += y * y; all += x[i].toDouble() * x[i]
        }
        val ratioDb = 10 * kotlin.math.log10(low / all)
        assertTrue(ratioDb < -40, "audible part ${ratioDb.toInt()} dB")
        assertTrue(sqrt(all / x.size) > 1000)
    }
}
