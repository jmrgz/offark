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
}
