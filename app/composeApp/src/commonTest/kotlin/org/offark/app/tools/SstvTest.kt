package org.offark.app.tools

import org.offark.app.tools.algo.Sstv
import org.offark.app.tools.algo.SstvReceiver
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** F70: Robot36 pictures by sound. */
class SstvTest {
    /** Colour bars on top, a grey ramp and a colour ramp below: easy to check by eye and by numbers. */
    private val picture = IntArray(Sstv.W * Sstv.H) { i ->
        val x = i % Sstv.W; val y = i / Sstv.W
        val bars = intArrayOf(0xFFFFFF, 0xFFFF00, 0x00FFFF, 0x00FF00, 0xFF00FF, 0xFF0000, 0x0000FF, 0x000000)
        val rgb = when {
            y < 120 -> bars[x * 8 / Sstv.W]
            y < 180 -> { val g = x * 255 / (Sstv.W - 1); (g shl 16) or (g shl 8) or g }
            else -> { val r = x * 255 / (Sstv.W - 1); (r shl 16) or (64 shl 8) or (255 - r) }
        }
        (0xFF shl 24) or rgb
    }

    private fun hear(sent: ShortArray, gain: Double = 0.4, noise: Double = 0.0, delay: Int = 0, clock: Double = 1.0, seed: Int = 1): ShortArray {
        val rnd = Random(seed)
        val n = ((sent.size + delay) / clock).toInt() + 4000
        return ShortArray(n) { i ->
            val src = i * clock - delay
            val a = src.toInt()
            val v = if (a in 0 until sent.size - 1) { val fr = src - a; sent[a] * (1 - fr) + sent[a + 1] * fr } else 0.0
            (v * gain + (rnd.nextDouble() * 2 - 1) * noise * 32767).roundToInt().coerceIn(-32768, 32767).toShort()
        }
    }

    private fun receive(sound: ShortArray): SstvReceiver {
        val r = SstvReceiver()
        var i = 0
        while (i < sound.size) { val n = minOf(4000, sound.size - i); r.add(sound.copyOfRange(i, i + n)); i += n }
        return r
    }

    /** Mean difference per colour channel (0-255), leaving out 6 px at each side (edges of the bars blur). */
    private fun error(a: IntArray, b: IntArray): Double {
        var sum = 0.0; var n = 0
        for (y in 0 until Sstv.H) for (x in 6 until Sstv.W - 6) {
            val p = a[y * Sstv.W + x]; val q = b[y * Sstv.W + x]
            for (s in intArrayOf(16, 8, 0)) { sum += abs(((p shr s) and 255) - ((q shr s) and 255)); n++ }
        }
        return sum / n
    }

    @Test
    fun cleanRoundTrip() {
        val sound = Sstv.encode(picture)
        assertTrue(sound.size / Sstv.RATE.toDouble() in 36.0..38.5, "Robot36 takes ~37 s")
        val r = receive(hear(sound, delay = 5000))
        assertEquals(1, r.completed)
        assertEquals(Sstv.H, r.lines)
        val e = error(picture, r.pixels)
        assertTrue(e < 14, "mean error $e")
    }

    @Test
    fun edgesKeepTheirColour() {
        // An even colour everywhere: the first and last columns must not take on the tones next to the picture
        // (the next line's 1200 Hz pulse once turned the right edge green)
        val flat = IntArray(Sstv.W * Sstv.H) { (0xFF shl 24) or (0x60 shl 16) or (0x80 shl 8) or 0xA0 }
        val r = receive(hear(Sstv.encode(flat), delay = 500))
        assertEquals(1, r.completed)
        for (c in intArrayOf(0, 1, 2, Sstv.W - 3, Sstv.W - 2, Sstv.W - 1)) {
            var e = 0
            for (y in 0 until Sstv.H) { val p = r.pixels[y * Sstv.W + c]; for (sh in intArrayOf(16, 8, 0)) e += abs(((p shr sh) and 255) - ((flat[0] shr sh) and 255)) }
            assertTrue(e / (Sstv.H * 3) < 10, "column $c: mean error ${e / (Sstv.H * 3)}")
        }
    }

    @Test
    fun noiseAndDriftingClocks() {
        val sound = Sstv.encode(picture)
        for ((clock, noise) in listOf(1.002 to 0.0, 0.998 to 0.0, 1.0 to 0.05, 1.0015 to 0.03)) {
            val r = receive(hear(sound, noise = noise, clock = clock, delay = 1234, seed = 7))
            assertEquals(1, r.completed, "clock $clock noise $noise")
            val e = error(picture, r.pixels)
            assertTrue(e < 24, "clock $clock noise $noise: mean error $e")
        }
    }

    /** A room: echoes up to 120 ms later (a loud tone outlasts the start of the next one). */
    private fun room(x: ShortArray): ShortArray {
        val echoes = listOf(240 to 0.3, 560 to 0.2, 1100 to 0.15, 1900 to 0.1)
        return ShortArray(x.size + 2000) { i ->
            var v = if (i < x.size) x[i].toDouble() else 0.0
            for ((d, g) in echoes) if (i - d in x.indices) v += g * x[i - d]
            (v * 0.5).roundToInt().coerceIn(-32768, 32767).toShort()
        }
    }

    @Test
    fun inARoomAndWithoutTheHeader() {
        val sound = Sstv.encode(picture)
        val r = receive(hear(room(sound), delay = 777))
        assertEquals(1, r.completed, "room")
        assertTrue(error(picture, r.pixels) < 45, "room: mean error ${error(picture, r.pixels)}")
        // The header lost (the receiver started listening late): the line pulses alone start the picture
        val cut = (Sstv.RATE * 1.4).toInt() // 0.2 s silence + 0.91 s header + the first ~2 lines
        val r2 = receive(hear(sound.copyOfRange(cut, sound.size), delay = 2000) + ShortArray(Sstv.RATE * 2)) // and it goes on listening
        assertEquals(SstvReceiver.State.SEARCH, r2.state)
        assertTrue(r2.completed == 1, "started from the pulses")
        // Rows are counted from where it caught on, so the picture is shifted up by the lines missed; it still
        // matches the original a couple of lines further down
        val shifted = IntArray(picture.size) { i -> val row = i / Sstv.W + 2; if (row < Sstv.H) picture[row * Sstv.W + i % Sstv.W] else picture[i] }
        val top = IntArray(Sstv.W * 200); val want = IntArray(Sstv.W * 200)
        r2.pixels.copyInto(top, 0, 0, top.size); shifted.copyInto(want, 0, 0, want.size)
        var diff = 0.0
        for (i in top.indices) for (sh in intArrayOf(16, 8, 0)) diff += abs(((top[i] shr sh) and 255) - ((want[i] shr sh) and 255))
        assertTrue(diff / (top.size * 3) < 20, "no header: mean error ${diff / (top.size * 3)}")
    }

    @Test
    fun cutShort() {
        val sound = Sstv.encode(picture)
        // The sound stops after ~100 lines: the picture is kept, the rest left blank, and it does not hang on noise
        val part = sound.copyOfRange(0, (Sstv.RATE * (0.2 + 0.91 + 100 * 0.15)).toInt())
        val rnd = Random(5)
        val r = receive(hear(part, delay = 100) + ShortArray(Sstv.RATE * 6) { ((rnd.nextDouble() * 2 - 1) * 300).toInt().toShort() })
        assertEquals(1, r.completed)
        assertEquals(SstvReceiver.State.SEARCH, r.state)
        assertTrue(r.lines in 98..101, "lines ${r.lines}")
        // Only the last 20 lines of a picture (started from the pulses): too little, dropped
        val tail = sound.copyOfRange(sound.size - (Sstv.RATE * 3.2).toInt(), sound.size)
        val r2 = receive(hear(tail, delay = 100) + ShortArray(Sstv.RATE * 4))
        assertEquals(0, r2.completed)
        assertEquals(SstvReceiver.State.SEARCH, r2.state)
    }

    @Test
    fun twoPicturesInARowAndHeadersWithoutPictures() {
        val sound = Sstv.encode(picture)
        val r = receive(hear(sound + ShortArray(8000) + sound, delay = 300))
        assertEquals(2, r.completed)
        // A Martin M1 header (code 44, received since F77) with no picture after it leaves nothing
        val other = martinHeader()
        val r2 = receive(hear(other + ShortArray(Sstv.RATE * 6), delay = 10))
        assertEquals(0, r2.completed, "completed")
        assertEquals(SstvReceiver.State.SEARCH, r2.state, "state")
        assertEquals(0, r2.lines, "lines ${r2.modeName}")
        // Plain noise is nothing
        val rnd = Random(3)
        val r3 = receive(ShortArray(Sstv.RATE * 10) { ((rnd.nextDouble() * 2 - 1) * 9000).toInt().toShort() })
        assertEquals(0, r3.completed); assertEquals(0, r3.lines)
    }

    private fun martinHeader(): ShortArray {
        val seg = mutableListOf(1900.0 to 300.0, 1200.0 to 10.0, 1900.0 to 300.0, 1200.0 to 30.0)
        var ones = 0
        for (b in 0 until 7) { val bit = (44 shr b) and 1; ones += bit; seg += (if (bit == 1) 1100.0 else 1300.0) to 30.0 }
        seg += (if (ones % 2 == 1) 1100.0 else 1300.0) to 30.0
        seg += 1200.0 to 30.0
        seg += 1500.0 to 2000.0
        val out = ArrayList<Short>(); var ph = 0.0
        for ((fr, ms) in seg) repeat((ms * Sstv.RATE / 1000).toInt()) { out += (sin(ph) * 20000).toInt().toShort(); ph += 2 * PI * fr / Sstv.RATE }
        return out.toShortArray()
    }

    @Test
    fun framing() {
        // A 400 x 600 portrait photo: top third red, middle green, bottom blue
        val w = 400; val h = 600
        val photo: (Int, Int) -> Int = { _, y -> when { y < 200 -> 0xFFFF0000.toInt(); y < 400 -> 0xFF00FF00.toInt(); else -> 0xFF0000FF.toInt() } }
        fun at(px: IntArray, x: Int, y: Int) = px[y * Sstv.W + x]
        // Crop (default): the middle 400 x 300, so green in the middle, a little red and blue at top and bottom
        val crop = Sstv.frame(w, h, Sstv.Framing(), photo)
        assertEquals(0xFF00FF00.toInt(), at(crop, 160, 120))
        assertEquals(0xFFFF0000.toInt(), at(crop, 160, 10))
        // Moved to the top: all red at the top, green at the bottom
        val top = Sstv.frame(w, h, Sstv.clamp(w, h, Sstv.Framing(cy = 0.0)), photo)
        assertEquals(0xFFFF0000.toInt(), at(top, 160, 60)); assertEquals(0xFF00FF00.toInt(), at(top, 160, 230))
        assertEquals(0.25, Sstv.clamp(w, h, Sstv.Framing(cy = 0.0)).cy, 1e-9) // the centre stays where the crop really is
        // Zoom 4 on the bottom: only blue
        val zoom = Sstv.frame(w, h, Sstv.clamp(w, h, Sstv.Framing(zoom = 9.0, cy = 1.0)), photo)
        assertTrue(zoom.all { it == 0xFF0000FF.toInt() })
        assertEquals(Sstv.MAX_ZOOM, Sstv.clamp(w, h, Sstv.Framing(zoom = 9.0)).zoom)
        // Whole: dark bars at the sides, all three colours top to bottom
        val whole = Sstv.frame(w, h, Sstv.Framing(whole = true), photo)
        assertEquals(0xFF000000.toInt(), at(whole, 5, 120)); assertEquals(0xFF000000.toInt(), at(whole, 314, 120))
        assertEquals(0xFFFF0000.toInt(), at(whole, 160, 20)); assertEquals(0xFF00FF00.toInt(), at(whole, 160, 120)); assertEquals(0xFF0000FF.toInt(), at(whole, 160, 220))
        // A quarter turn clockwise: the top (red) goes to the right, the bottom (blue) to the left
        val turned = Sstv.frame(w, h, Sstv.Framing(whole = true, turns = 1), photo)
        assertEquals(0xFF0000FF.toInt(), at(turned, 20, 120)); assertEquals(0xFFFF0000.toInt(), at(turned, 300, 120))
        assertEquals(Pair(600, 400), Sstv.turnedSize(w, h, 1))
        // Half a turn: red at the bottom
        val upside = Sstv.frame(w, h, Sstv.Framing(whole = true, turns = 2), photo)
        assertEquals(0xFF0000FF.toInt(), at(upside, 160, 20)); assertEquals(0xFFFF0000.toInt(), at(upside, 160, 220))
        // Three quarters: red on the left
        val back = Sstv.frame(w, h, Sstv.Framing(whole = true, turns = 3), photo)
        assertEquals(0xFFFF0000.toInt(), at(back, 20, 120))
        assertEquals(1, Sstv.Framing(turns = 0, cx = 0.1).turned().turns); assertEquals(0.5, Sstv.Framing(cx = 0.1).turned().cx)
    }

    @Test
    fun fitAndBmp() {
        // A 1000 x 500 picture, left half red and right half blue: the middle 4:3 keeps both halves
        val fitted = Sstv.fit(1000, 500) { x, _ -> if (x < 500) 0xFFFF0000.toInt() else 0xFF0000FF.toInt() }
        assertEquals(0xFFFF0000.toInt(), fitted[100 * Sstv.W + 10])
        assertEquals(0xFF0000FF.toInt(), fitted[100 * Sstv.W + 310])
        val bmp = Sstv.toBmp(fitted)
        assertEquals('B'.code.toByte(), bmp[0]); assertEquals(54 + Sstv.W * 3 * Sstv.H, bmp.size)
    }

    // ---- F77: Martin, Scottie and PD received ----
    private fun pictureOf(rows: Int) = IntArray(Sstv.W * rows) { i -> picture[(i / Sstv.W).coerceAtMost(Sstv.H - 1) * Sstv.W + i % Sstv.W] }

    private fun roundTrip(name: String, maxError: Double) {
        val m = Sstv.MODES.values.first { it.name == name }
        val pic = pictureOf(m.rows)
        val r = receive(hear(Sstv.encodeMode(m, pic), delay = 3000, noise = 0.01))
        assertEquals(1, r.completed, name)
        assertEquals(name, r.modeName)
        assertEquals(m.rows, r.height)
        assertEquals(m.rows, r.lines)
        var sum = 0.0; var n = 0
        for (y in 0 until m.rows) for (x in 6 until Sstv.W - 6) {
            val p = pic[y * Sstv.W + x]; val q = r.pixels[y * Sstv.W + x]
            for (s in intArrayOf(16, 8, 0)) { sum += abs(((p shr s) and 255) - ((q shr s) and 255)); n++ }
        }
        assertTrue(sum / n < maxError, "$name mean error ${sum / n}")
    }

    @Test fun martinM1() = roundTrip("Martin M1", 14.0)
    @Test fun martinM2() = roundTrip("Martin M2", 16.0)
    @Test fun scottieS1() = roundTrip("Scottie S1", 14.0)
    @Test fun scottieS2() = roundTrip("Scottie S2", 16.0)
    @Test fun pd90() = roundTrip("PD90", 16.0)
    @Test fun pd120() = roundTrip("PD120", 18.0)
}
