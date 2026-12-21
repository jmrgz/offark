package org.offark.app.tools

import org.offark.app.tools.algo.Dtmf
import org.offark.app.tools.algo.SoundModem
import kotlin.math.PI
import kotlin.math.sin
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals

class DtmfTest {
    private fun read(sound: ShortArray, piece: Int = 4000): String {
        val d = Dtmf.Decoder()
        return sound.toList().chunked(piece).joinToString("") { d.feed(it.toShortArray()) }
    }

    private fun noisy(sound: ShortArray, level: Double, seed: Int = 1): ShortArray {
        val r = Random(seed)
        return ShortArray(sound.size) { i -> (sound[i] + r.nextDouble(-level, level) * Short.MAX_VALUE).toInt().coerceIn(-32768, 32767).toShort() }
    }

    @Test fun everyKeyIsRead() {
        assertEquals(Dtmf.ALL, read(Dtmf.sequence(Dtmf.ALL)))
    }

    @Test fun repeatedKeysNeedTheGap() {
        assertEquals("1100#", read(Dtmf.sequence("1100#")))
        // one long tone is one key, not many
        assertEquals("5", read(Dtmf.tone('5', 900)))
    }

    @Test fun shortFastAndNoisy() {
        // 60 ms keys with 50 ms gaps (fast dialling), quieter, with noise
        val s = Dtmf.sequence("0612*", ms = 60, gapMs = 50).map { (it * 0.3).toInt().toShort() }.toShortArray()
        assertEquals("0612*", read(noisy(s, 0.03)))
    }

    @Test fun aDipInsideAKeyReadsItOnce() {
        // a speaker or the room drops the sound for 20 ms in the middle of a long key
        val s = Dtmf.sequence("D", ms = 400, gapMs = 100)
        val start = 16_000 * 300 / 1000
        for (i in start until start + 320) s[i] = 0
        assertEquals("D", read(s))
    }

    @Test fun otherSoundsMakeNoKeys() {
        assertEquals("", read(SoundModem.encode("Hola, estamos bien en el refugio")))
        val whistle = ShortArray(16_000 * 2) { (sin(2 * PI * 1000.0 * it / 16_000) * 20000).toInt().toShort() }
        assertEquals("", read(whistle))
        assertEquals("", read(noisy(ShortArray(16_000 * 3), 0.5)))
        // a chord far from the keypad
        val chord = ShortArray(16_000) { (sin(2 * PI * 440.0 * it / 16_000) * 9000 + sin(2 * PI * 554.0 * it / 16_000) * 9000).toInt().toShort() }
        assertEquals("", read(chord))
    }

    /** Keys as a phone hears them from a cheap speaker across a room: uneven highs and lows, echo, noise, slightly off pitch. */
    private fun room(keys: String, rowGain: Double, colGain: Double, offPitch: Double, noise: Double, seed: Int): ShortArray {
        val rate = Dtmf.RATE
        val out = ArrayList<Double>()
        repeat(rate / 5) { out += 0.0 }
        for (k in keys) {
            val r = Dtmf.KEYS.indexOfFirst { k in it }
            val c = Dtmf.KEYS[r].indexOf(k)
            val n = rate * 250 / 1000
            for (i in 0 until n) {
                val t = i.toDouble() / rate
                out += 0.3 * (rowGain * sin(2 * PI * Dtmf.ROWS[r] * offPitch * t) + colGain * sin(2 * PI * Dtmf.COLS[c] * offPitch * t))
            }
            repeat(rate / 4) { out += 0.0 }
        }
        val dry = out.toDoubleArray()
        val wet = DoubleArray(dry.size) { i ->
            dry[i] + (if (i >= 400) 0.35 * dry[i - 400] else 0.0) + (if (i >= 960) 0.2 * dry[i - 960] else 0.0)
        }
        val rnd = Random(seed)
        return ShortArray(wet.size) { i -> ((wet[i] + rnd.nextDouble(-noise, noise)) * Short.MAX_VALUE).toInt().coerceIn(-32768, 32767).toShort() }
    }

    /** Seen on a real phone (21 dec): from a PC speaker it lost 1, 3, 7, 9 and * and read # three times. */
    @Test fun aCheapSpeakerAcrossTheRoom() {
        val db10 = 3.16
        for ((rowGain, colGain) in listOf(1.0 to 1.0, 1.0 to 1 / db10, 1 / db10 to 1.0)) {
            for (pitch in listOf(0.985, 1.0, 1.015)) {
                assertEquals(Dtmf.ALL, read(room(Dtmf.ALL, rowGain, colGain, pitch, 0.04, 7)), "rows $rowGain cols $colGain pitch $pitch")
            }
        }
    }

    @Test fun repeatedKeysOverARadiosHiss() {
        // a walkie's hiss as loud as the tones keeps sounding in the pauses: "00" is still two keys
        val s = Dtmf.sequence("00#", ms = 160, gapMs = 150).map { (it * 0.5).toInt().toShort() }.toShortArray()
        assertEquals("00#", read(noisy(s, 0.25, seed = 4)))
    }
}
