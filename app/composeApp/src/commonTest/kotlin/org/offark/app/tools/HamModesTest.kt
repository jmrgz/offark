package org.offark.app.tools

import org.offark.app.tools.algo.HamModes
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class HamModesTest {
    private val rate = HamModes.RATE

    // ---- transmitters, only for the tests (the app does not transmit)
    private fun rtty(text: String, mark: Double, shift: Double = 170.0): ShortArray {
        val bits = ArrayList<Boolean>()
        repeat(40) { bits += true } // idle mark
        var figs: Boolean? = null
        fun send(code: Int) { bits += false; for (k in 0 until 5) bits += (code shr k) and 1 == 1; bits += true; bits += true }
        for (c in text.uppercase()) {
            val l = HamModes.LTRS.indexOf(c); val f = HamModes.FIGS.indexOf(c)
            if (c == ' ') { send(4); if (figs == true) figs = null; continue }
            if (l > 0) { if (figs != false) { send(0x1F); figs = false }; send(l) }
            else if (f > 0) { if (figs != true) { send(0x1B); figs = true }; send(f) }
        }
        repeat(40) { bits += true }
        val spb = rate / 45.45
        val out = ShortArray((bits.size * spb).toInt())
        var ph = 0.0
        for (i in out.indices) {
            val b = bits[(i / spb).toInt().coerceAtMost(bits.size - 1)]
            ph += 2 * PI * (if (b) mark else mark + shift) / rate
            out[i] = (sin(ph) * 10_000).toInt().toShort()
        }
        return out
    }

    private fun psk(text: String, freq: Double): ShortArray {
        val bits = StringBuilder("0".repeat(40))
        for (c in text) bits.append(HamModes.VARICODE[c.code]).append("00")
        bits.append("1".repeat(40))
        val sps = 512
        val out = ShortArray(bits.length * sps)
        var sign = 1.0
        for ((i, b) in bits.withIndex()) {
            val flip = b == '0'
            val next = if (flip) -sign else sign
            for (k in 0 until sps) {
                val t = (i * sps + k).toDouble() / rate
                // a reversal fades through zero (cosine), as real PSK31 does
                val amp = if (flip) sign * cos(PI * k / sps) else sign
                out[i * sps + k] = (amp * sin(2 * PI * freq * t) * 10_000).toInt().toShort()
            }
            sign = next
        }
        return out
    }

    private fun noisy(x: ShortArray, level: Double, seed: Int = 3): ShortArray {
        val r = Random(seed)
        return ShortArray(x.size) { (x[it] + r.nextDouble(-level, level) * 32767).toInt().coerceIn(-32768, 32767).toShort() }
    }

    private fun spectrum(x: ShortArray): DoubleArray {
        val s = HamModes.Spectrum(); s.add(x.copyOfRange(0, minOf(x.size, rate * 2))); return s.power()
    }

    @Test fun rttyFindsTheToneAndReads() {
        val text = "CQ CQ DE EA4TST QTH MADRID 73"
        val sound = noisy(rtty(text, 1275.0), 0.12)
        val mark = HamModes.findRtty(spectrum(sound))
        assertNotNull(mark); assertTrue(abs(mark - 1275) < 10, "$mark")
        val rx = HamModes.Rtty(mark)
        val got = sound.toList().chunked(3000).joinToString("") { rx.feed(it.toShortArray()) }
        assertEquals(text, got.trim())
    }

    @Test fun pskFindsTheToneFollowsDriftAndReads() {
        val text = "cq cq de EA4TST: all fine here, 73!"
        val sound = noisy(psk(text, 1503.0), 0.12)
        val f = HamModes.findPsk(spectrum(sound))
        assertNotNull(f); assertTrue(abs(f - 1503) < 4, "$f")
        // start 3 Hz off, as when found on a coarse spectrum
        val rx = HamModes.Psk31(f + 3)
        val got = sound.toList().chunked(3000).joinToString("") { rx.feed(it.toShortArray()) }
        assertTrue(got.contains(text.drop(1)), got) // the first letter may go while the receiver settles
    }

    @Test fun pskThroughNoiseAndDrift() {
        // a short-wave receiver drifting 6 Hz over the message, with a lot of noise
        val text = "de EA4TST: agua y comida para 3 dias, todos bien"
        val bits = StringBuilder("0".repeat(40))
        for (c in text) bits.append(HamModes.VARICODE[c.code]).append("00")
        bits.append("1".repeat(40))
        val drift = ShortArray(bits.length * 512)
        var sign = 1.0
        var ph = 0.0
        for ((i, b) in bits.withIndex()) {
            val flip = b == '0'
            for (k in 0 until 512) {
                val n = i * 512 + k
                ph += 2 * PI * (1200.0 + 6.0 * n / drift.size) / rate
                val amp = if (flip) sign * cos(PI * k / 512) else sign
                drift[n] = (amp * sin(ph) * 8_000).toInt().toShort()
            }
            if (flip) sign = -sign
        }
        val sound = noisy(drift, 0.35)
        val f = HamModes.findPsk(spectrum(sound))
        assertNotNull(f)
        val rx = HamModes.Psk31(f)
        val got = sound.toList().chunked(3000).joinToString("") { rx.feed(it.toShortArray()) }
        assertTrue(got.contains(text.drop(1)), got)
    }

    @Test fun rttyOnTheOtherSideband() {
        val text = "QTH VALENCIA WX LLUVIA 73"
        // on LSB the tones come swapped: the mark is the upper one
        val sound = noisy(rtty(text, 1445.0, shift = -170.0), 0.15)
        val low = HamModes.findRtty(spectrum(sound))
        assertNotNull(low); assertTrue(abs(low - 1275) < 10, "$low")
        val rx = HamModes.Rtty(low, inverted = true)
        val got = sound.toList().chunked(3000).joinToString("") { rx.feed(it.toShortArray()) }
        assertEquals(text, got.trim())
    }

    @Test fun noiseGivesNoLetters() {
        val r = Random(5)
        val noise = ShortArray(rate * 8) { (r.nextDouble(-1.0, 1.0) * 8000).toInt().toShort() }
        assertNull(HamModes.findPsk(spectrum(noise)))
        assertNull(HamModes.findRtty(spectrum(noise)))
        assertTrue(HamModes.Psk31(1000.0).feed(noise).length <= 2)
        assertTrue(HamModes.Rtty(1000.0).feed(noise).length <= 2)
        // a quiet room: mains hum and a whisper of noise
        val quiet = ShortArray(rate * 2) { (sin(2 * PI * 50 * it / rate) * 300 + r.nextDouble(-20.0, 20.0)).toInt().toShort() }
        assertNull(HamModes.findPsk(spectrum(quiet)))
        assertNull(HamModes.findRtty(spectrum(quiet)))
        assertNull(HamModes.findPsk(spectrum(ShortArray(rate * 2))))
    }
}
