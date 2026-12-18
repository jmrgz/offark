package org.offark.app.tools

import org.offark.app.tools.algo.Morse
import org.offark.app.tools.algo.MorseReader
import org.offark.app.tools.algo.MorseSpot
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** F66: Morse read from a light, as a camera at [fps] would see it. */
class MorseReaderTest {
    private fun read(
        text: String, unitMs: Int, fps: Int = 30, noise: Double = 0.0, dark: Double = 40.0, bright: Double = 220.0,
        lead: Int = 1500, seed: Int = 1, drift: Double = 0.0, flickers: Int = 0,
    ): MorseReader {
        val rnd = Random(seed)
        // The light over time, in ms: dark lead, the message, a long dark tail
        val spans = listOf(false to lead) + Morse.encode(text).map { it.on to it.units * unitMs } + listOf(false to 3000)
        val total = spans.sumOf { it.second }
        val flickerAt = List(flickers) { rnd.nextInt(lead, total - 3000) }.toSet()
        val r = MorseReader()
        val step = 1000.0 / fps
        var t = 0.0
        while (t < total) {
            var acc = 0; var on = false
            for ((o, ms) in spans) { if (t < acc + ms) { on = o; break }; acc += ms }
            if (flickerAt.any { it.toDouble() in t..(t + step) }) on = !on // one wrong frame
            val base = (if (on) bright else dark) + drift * t / 1000
            r.add(t.toLong(), base + (rnd.nextDouble() * 2 - 1) * noise)
            t += step
        }
        return r
    }

    @Test
    fun readsAtManySpeeds() {
        for (unit in listOf(80, 120, 200, 400, 600)) {
            val r = read("SOS AYUDA", unit)
            assertEquals("SOS AYUDA", r.text, "unit $unit ms")
            assertEquals("...---... / .- -.-- ..- -.. .-", r.code)
        }
    }

    @Test
    fun noiseFlickerAndSlowFps() {
        assertEquals("AGUA 2", read("Agua 2", 150, noise = 12.0, seed = 3).text)
        assertEquals("HELP", read("HELP", 250, fps = 10, noise = 10.0).text, "10 frames a second is enough for slow Morse")
        assertEquals("ESTAMOS BIEN", read("estamos bien", 150, flickers = 4, seed = 5).text, "single wrong frames are ignored")
        // The scene gets brighter (a cloud passes): the threshold follows it
        assertEquals("NORTE", read("NORTE", 200, drift = 4.0).text)
    }

    @Test
    fun onlyDotsOrOnlyDashes() {
        assertEquals("S", read("S", 200).text)
        assertEquals("H I", read("H I", 150).text)
        assertEquals("O M", read("O M", 150).text, "dashes alone are told apart by the short gaps between them")
    }

    @Test
    fun nothingWithoutContrast() {
        val r = read("SOS", 200, dark = 120.0, bright = 128.0)
        assertFalse(r.signal)
        assertEquals("", r.text)
        // camera noise on a still, dark scene reads as nothing
        val still = MorseReader()
        val rnd = Random(9)
        for (i in 0 until 300) still.add(i * 33L, 40 + (rnd.nextDouble() * 2 - 1) * 8)
        assertEquals("", still.text)
        val ok = read("SOS", 200)
        assertTrue(ok.signal || ok.text == "SOS")
        ok.reset()
        assertEquals("", ok.text)
        assertEquals("?", MorseReader.letter("........"))
        assertEquals("Ñ", MorseReader.letter("--.--"))
    }

    @Test
    fun spotFindsASmallLightInTheMiddle() {
        val w = 32; val h = 24
        val px = ByteArray(w * h) { 30 }
        assertEquals(30.0, MorseSpot.level(px, w, h))
        // a far torch: 2x2 bright pixels near the centre
        for ((x, y) in listOf(15 to 11, 16 to 11, 15 to 12, 16 to 12)) px[y * w + x] = 240.toByte()
        assertEquals(240.0, MorseSpot.level(px, w, h))
        // a bright lamp at the corner does not count
        val corner = ByteArray(w * h) { 30 }.also { it[0] = 255.toByte(); it[1] = 255.toByte(); it[w] = 255.toByte(); it[w + 1] = 255.toByte() }
        assertEquals(30.0, MorseSpot.level(corner, w, h))
    }
}
