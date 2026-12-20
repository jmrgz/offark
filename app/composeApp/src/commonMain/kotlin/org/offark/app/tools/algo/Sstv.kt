package org.offark.app.tools.algo

import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * F70: photos by sound with SSTV (slow-scan television), the radio amateurs' way of sending pictures over a voice
 * channel. Mode Robot36: 320 x 240 in colour, 36 s. Being a standard, other SSTV apps (e.g. Robot36 on Android)
 * receive what OffArk sends and the other way round.
 *
 * The brightness of each pixel is a frequency (black 1500 Hz, white 2300 Hz), so noise only makes the picture
 * grainy instead of losing it. Each line starts with a 1200 Hz sync pulse; the receiver follows those pulses, so a
 * small difference between the clocks of the two phones does not slant the picture.
 *
 * Robot36 line (150 ms): sync 1200 Hz 9 ms, porch 1500 Hz 3 ms, Y 88 ms, separator 4.5 ms (1500 Hz before R-Y on
 * even lines, 2300 Hz before B-Y on odd lines), porch 1900 Hz 1.5 ms, chroma 44 ms. Before the picture, the VIS
 * header names the mode: leader 1900 Hz 300 ms, break 1200 Hz 10 ms, leader 300 ms, start bit 1200 Hz 30 ms,
 * 7 bits (LSB first; 1100 Hz = 1, 1300 Hz = 0) + even parity, 30 ms each, stop bit 1200 Hz 30 ms. Robot36 is code 8.
 */
object Sstv {
    const val RATE = 16_000
    const val W = 320
    const val H = 240
    /** Tallest picture received (Martin, Scottie, PD90: 256 lines). */
    const val MAX_H = 256
    const val ROBOT36 = 8

    /**
     * F77: the radio amateurs' most used modes, received only (OffArk sends Robot36). Each is described by its line
     * ("period"): where its colour scans lie measured from the start of the line's sync pulse. In Scottie the pulse
     * sits between blue and red, so green and blue come before it. 640-wide PD pictures come out at 320 columns
     * (each column the mean of two) and one row per period.
     */
    val MODES: Map<Int, SstvMode> = listOf(
        martin(44, "Martin M1", 146.432), martin(40, "Martin M2", 73.216),
        scottie(60, "Scottie S1", 138.24), scottie(56, "Scottie S2", 88.064), scottie(76, "Scottie DX", 345.6),
        pd(99, "PD90", 170.24, 128), pd(95, "PD120", 121.6, 248), pd(98, "PD160", 195.584, 200),
        pd(96, "PD180", 183.04, 248), pd(97, "PD240", 244.48, 248),
    ).associateBy { it.vis }

    private fun martin(vis: Int, name: String, scan: Double): SstvMode {
        val g = 4.862 + 0.572; val b = g + scan + 0.572; val r = b + scan + 0.572
        return SstvMode(vis, name, 4.862 + 4 * 0.572 + 3 * scan, 256, 4.862, 0.0, doubleArrayOf(g, b, r), scan, SstvMode.Kind.GBR)
    }

    private fun scottie(vis: Int, name: String, scan: Double): SstvMode =
        SstvMode(vis, name, 3 * scan + 3 * 1.5 + 9.0, 256, 9.0, 9.0 + 2 * (1.5 + scan), doubleArrayOf(-(2 * scan + 1.5), -scan, 10.5), scan, SstvMode.Kind.GBR)

    private fun pd(vis: Int, name: String, scan: Double, periods: Int): SstvMode {
        val y0 = 22.08
        return SstvMode(vis, name, y0 + 4 * scan, periods, 20.0, 0.0, doubleArrayOf(y0, y0 + scan, y0 + 2 * scan, y0 + 3 * scan), scan, SstvMode.Kind.PD)
    }

    internal const val SYNC_MS = 9.0
    internal const val PORCH_MS = 3.0
    internal const val Y_MS = 88.0
    internal const val SEP_MS = 4.5
    internal const val PORCH2_MS = 1.5
    internal const val C_MS = 44.0
    internal const val LINE_MS = SYNC_MS + PORCH_MS + Y_MS + SEP_MS + PORCH2_MS + C_MS // 150
    internal const val Y_AT = SYNC_MS + PORCH_MS
    internal const val SEP_AT = Y_AT + Y_MS
    internal const val C_AT = SEP_AT + SEP_MS + PORCH2_MS

    internal fun freqOf(v: Double) = 1500.0 + v.coerceIn(0.0, 255.0) * 800.0 / 255.0
    internal fun valueOf(f: Double) = ((f - 1500.0) * 255.0 / 800.0).coerceIn(0.0, 255.0)

    /** Seconds a picture takes (header + 240 lines). */
    val SECONDS: Double get() = (910 + H * LINE_MS) / 1000

    /** The picture [argb] (W x H, 0xAARRGGBB) as Robot36 sound, mono 16-bit at [RATE], with 0.2 s of silence each side. */
    fun encode(argb: IntArray, amplitude: Double = 0.7): ShortArray {
        require(argb.size == W * H)
        val y = Array(H) { DoubleArray(W) }; val cb = Array(H) { DoubleArray(W) }; val cr = Array(H) { DoubleArray(W) }
        for (r in 0 until H) for (c in 0 until W) {
            val p = argb[r * W + c]
            val R = ((p shr 16) and 255).toDouble(); val G = ((p shr 8) and 255).toDouble(); val B = (p and 255).toDouble()
            y[r][c] = 16 + 0.256788 * R + 0.504129 * G + 0.097906 * B
            cb[r][c] = 128 - 0.148223 * R - 0.290993 * G + 0.439216 * B
            cr[r][c] = 128 + 0.439216 * R - 0.367788 * G - 0.071427 * B
        }
        val out = ToneWriter(amplitude)
        out.silence(200.0)
        out.tone(1900.0, 300.0); out.tone(1200.0, 10.0); out.tone(1900.0, 300.0); out.tone(1200.0, 30.0)
        var ones = 0
        for (b in 0 until 7) { val bit = (ROBOT36 shr b) and 1; ones += bit; out.tone(if (bit == 1) 1100.0 else 1300.0, 30.0) }
        out.tone(if (ones % 2 == 1) 1100.0 else 1300.0, 30.0)
        out.tone(1200.0, 30.0)
        for (r in 0 until H) {
            val even = r % 2 == 0
            val pair = if (even) r + 1 else r - 1
            out.tone(1200.0, SYNC_MS); out.tone(1500.0, PORCH_MS)
            for (c in 0 until W) out.tone(freqOf(y[r][c]), Y_MS / W)
            out.tone(if (even) 1500.0 else 2300.0, SEP_MS); out.tone(1900.0, PORCH2_MS)
            val ch = if (even) cr else cb
            for (c in 0 until W / 2) {
                // Average of the 2 x 2 pixels this chroma sample stands for (two columns, the line and its pair)
                val v = (ch[r][2 * c] + ch[r][2 * c + 1] + ch[pair][2 * c] + ch[pair][2 * c + 1]) / 4
                out.tone(freqOf(v), C_MS / (W / 2))
            }
        }
        out.silence(200.0)
        return out.samples()
    }

    /** A test picture in [m] as sound (W x [SstvMode.rows]), to check the receiver; OffArk itself sends Robot36. */
    internal fun encodeMode(m: SstvMode, argb: IntArray, amplitude: Double = 0.7): ShortArray {
        require(argb.size == W * m.rows)
        fun ch(p: Int, s: Int) = ((p shr s) and 255).toDouble()
        fun yOf(p: Int) = 16 + 0.256788 * ch(p, 16) + 0.504129 * ch(p, 8) + 0.097906 * ch(p, 0)
        fun cbOf(p: Int) = 128 - 0.148223 * ch(p, 16) - 0.290993 * ch(p, 8) + 0.439216 * ch(p, 0)
        fun crOf(p: Int) = 128 + 0.439216 * ch(p, 16) - 0.367788 * ch(p, 8) - 0.071427 * ch(p, 0)
        val out = ToneWriter(amplitude)
        out.silence(200.0)
        out.tone(1900.0, 300.0); out.tone(1200.0, 10.0); out.tone(1900.0, 300.0); out.tone(1200.0, 30.0)
        var ones = 0
        for (b in 0 until 7) { val bit = (m.vis shr b) and 1; ones += bit; out.tone(if (bit == 1) 1100.0 else 1300.0, 30.0) }
        out.tone(if (ones % 2 == 1) 1100.0 else 1300.0, 30.0)
        out.tone(1200.0, 30.0)
        fun scan(r: Int, value: (Int) -> Double) { for (c in 0 until W) out.tone(freqOf(value(argb[r * W + c])), m.scanMs / W) }
        when {
            m.name.startsWith("Martin") -> for (r in 0 until m.rows) {
                out.tone(1200.0, 4.862); out.tone(1500.0, 0.572)
                scan(r) { ch(it, 8) }; out.tone(1500.0, 0.572); scan(r) { ch(it, 0) }; out.tone(1500.0, 0.572); scan(r) { ch(it, 16) }; out.tone(1500.0, 0.572)
            }
            m.name.startsWith("Scottie") -> {
                out.tone(1200.0, 9.0)
                for (r in 0 until m.rows) {
                    out.tone(1500.0, 1.5); scan(r) { ch(it, 8) }; out.tone(1500.0, 1.5); scan(r) { ch(it, 0) }
                    out.tone(1200.0, 9.0); out.tone(1500.0, 1.5); scan(r) { ch(it, 16) }
                }
            }
            else -> for (k in 0 until m.periods) {
                val r0 = if (m.rows == m.periods) k else 2 * k; val r1 = if (m.rows == m.periods) k else 2 * k + 1
                out.tone(1200.0, 20.0); out.tone(1500.0, 2.08)
                for (c in 0 until W) out.tone(freqOf(yOf(argb[r0 * W + c])), m.scanMs / W)
                for (c in 0 until W) out.tone(freqOf((crOf(argb[r0 * W + c]) + crOf(argb[r1 * W + c])) / 2), m.scanMs / W)
                for (c in 0 until W) out.tone(freqOf((cbOf(argb[r0 * W + c]) + cbOf(argb[r1 * W + c])) / 2), m.scanMs / W)
                for (c in 0 until W) out.tone(freqOf(yOf(argb[r1 * W + c])), m.scanMs / W)
            }
        }
        out.silence(200.0)
        return out.samples()
    }

    /** Continuous-phase tones with exact (fractional) durations. */
    private class ToneWriter(private val amp: Double) {
        private var buf = ShortArray(RATE * 40)
        private var n = 0
        private var t = 0.0 // samples written so far, with fractions
        private var phase = 0.0
        fun tone(freq: Double, ms: Double) {
            t += ms * RATE / 1000
            val step = 2 * PI * freq / RATE
            while (n < t) {
                if (n == buf.size) buf = buf.copyOf(buf.size * 2)
                buf[n++] = (sin(phase) * amp * Short.MAX_VALUE).roundToInt().toShort()
                phase += step
                if (phase > 2 * PI) phase -= 2 * PI
            }
        }
        fun silence(ms: Double) {
            t += ms * RATE / 1000
            while (n < t) { if (n == buf.size) buf = buf.copyOf(buf.size * 2); buf[n++] = 0 }
        }
        fun samples() = buf.copyOf(n)
    }

    const val MAX_ZOOM = 4.0

    /**
     * How a photo goes into the W x H picture, as the sender chooses it: a 4:3 crop that can be moved ([cx], [cy]:
     * its centre, 0-1 across the photo once turned) and zoomed, or the [whole] photo with dark bars; turned by
     * quarter turns clockwise ([turns]).
     */
    data class Framing(val whole: Boolean = false, val turns: Int = 0, val zoom: Double = 1.0, val cx: Double = 0.5, val cy: Double = 0.5) {
        /** A quarter turn more, crop back in the middle. */
        fun turned() = copy(turns = (turns + 1) % 4, cx = 0.5, cy = 0.5)
    }

    /** The photo's size once turned. */
    fun turnedSize(srcW: Int, srcH: Int, turns: Int): Pair<Int, Int> = if (turns % 2 == 1) srcH to srcW else srcW to srcH

    /** The crop of [f] in the turned photo: x0, y0, width, height (always inside the photo). */
    fun cropOf(srcW: Int, srcH: Int, f: Framing): DoubleArray {
        val (rw, rh) = turnedSize(srcW, srcH, f.turns)
        var cw = rw.toDouble(); var ch = rw * 3.0 / 4
        if (ch > rh) { ch = rh.toDouble(); cw = rh * 4.0 / 3 }
        val z = f.zoom.coerceIn(1.0, MAX_ZOOM)
        cw /= z; ch /= z
        val x0 = (f.cx * rw - cw / 2).coerceIn(0.0, rw - cw)
        val y0 = (f.cy * rh - ch / 2).coerceIn(0.0, rh - ch)
        return doubleArrayOf(x0, y0, cw, ch)
    }

    /** [f] with its zoom in range and its centre where the crop really is (after dragging past an edge). */
    fun clamp(srcW: Int, srcH: Int, f: Framing): Framing {
        val (rw, rh) = turnedSize(srcW, srcH, f.turns)
        val c = cropOf(srcW, srcH, f)
        return f.copy(zoom = f.zoom.coerceIn(1.0, MAX_ZOOM), cx = (c[0] + c[2] / 2) / rw, cy = (c[1] + c[3] / 2) / rh)
    }

    /** The middle 4:3 of a picture as W x H (see [frame]). */
    fun fit(srcW: Int, srcH: Int, px: (Int, Int) -> Int): IntArray = frame(srcW, srcH, Framing(), px)

    /** A photo ([srcW] x [srcH], [px] gives 0xAARRGGBB at x, y) framed by [f] as the W x H picture, averaged into each pixel. */
    fun frame(srcW: Int, srcH: Int, f: Framing, px: (Int, Int) -> Int): IntArray {
        val (rw, rh) = turnedSize(srcW, srcH, f.turns)
        val at: (Int, Int) -> Int = when (f.turns % 4) {
            1 -> { x, y -> px(y, srcH - 1 - x) }
            2 -> { x, y -> px(srcW - 1 - x, srcH - 1 - y) }
            3 -> { x, y -> px(srcW - 1 - y, x) }
            else -> px
        }
        // Part of the turned photo shown (x0, y0, cw, ch) and where it lands in the picture (ox, oy, ow, oh)
        val x0: Double; val y0: Double; val cw: Double; val ch: Double
        var ox = 0.0; var oy = 0.0; var ow = W.toDouble(); var oh = H.toDouble()
        if (f.whole) {
            x0 = 0.0; y0 = 0.0; cw = rw.toDouble(); ch = rh.toDouble()
            val scale = minOf(W / cw, H / ch)
            ow = cw * scale; oh = ch * scale; ox = (W - ow) / 2; oy = (H - oh) / 2
        } else {
            val c = cropOf(srcW, srcH, f); x0 = c[0]; y0 = c[1]; cw = c[2]; ch = c[3]
        }
        val out = IntArray(W * H) { 0xFF000000.toInt() }
        for (r in 0 until H) {
            if (r + 0.5 < oy || r + 0.5 > oy + oh) continue
            val ay = (y0 + (r - oy) * ch / oh).toInt().coerceIn(0, rh - 1)
            val by = (y0 + (r + 1 - oy) * ch / oh).toInt().coerceIn(ay + 1, rh)
            for (c in 0 until W) {
                if (c + 0.5 < ox || c + 0.5 > ox + ow) continue
                val ax = (x0 + (c - ox) * cw / ow).toInt().coerceIn(0, rw - 1)
                val bx = (x0 + (c + 1 - ox) * cw / ow).toInt().coerceIn(ax + 1, rw)
                // Up to 3 x 3 samples per pixel is plenty for an average
                val sx = maxOf(1, (bx - ax) / 3); val sy = maxOf(1, (by - ay) / 3)
                var R = 0; var G = 0; var B = 0; var k = 0
                var yy = ay
                while (yy < by) { var xx = ax; while (xx < bx) { val p = at(xx, yy); R += (p shr 16) and 255; G += (p shr 8) and 255; B += p and 255; k++; xx += sx }; yy += sy }
                out[r * W + c] = (0xFF shl 24) or ((R / k) shl 16) or ((G / k) shl 8) or (B / k)
            }
        }
        return out
    }

    /** A 24-bit BMP of [argb] ([w] x [h]): shown with the usual image decoder and kept in Documentos. */
    fun toBmp(argb: IntArray, w: Int = W, h: Int = H): ByteArray {
        val row = (w * 3 + 3) / 4 * 4
        val size = 54 + row * h
        val b = ByteArray(size)
        fun le(at: Int, v: Int, n: Int) { for (i in 0 until n) b[at + i] = (v shr (8 * i)).toByte() }
        b[0] = 'B'.code.toByte(); b[1] = 'M'.code.toByte(); le(2, size, 4); le(10, 54, 4)
        le(14, 40, 4); le(18, w, 4); le(22, h, 4); le(26, 1, 2); le(28, 24, 2); le(34, row * h, 4); le(38, 2835, 4); le(42, 2835, 4)
        for (r in 0 until h) {
            val at = 54 + (h - 1 - r) * row
            for (c in 0 until w) {
                val p = argb[r * w + c]
                b[at + 3 * c] = p.toByte(); b[at + 3 * c + 1] = (p shr 8).toByte(); b[at + 3 * c + 2] = (p shr 16).toByte()
            }
        }
        return b
    }
}

/** F77: one receive-only SSTV mode (see [Sstv.MODES]). Times in ms; [channels] start from the line's sync pulse. */
class SstvMode(
    val vis: Int,
    val name: String,
    val periodMs: Double,
    val periods: Int,
    val syncMs: Double,
    /** From the end of the VIS header to the first sync pulse used as a line's reference. */
    val firstSyncMs: Double,
    val channels: DoubleArray,
    val scanMs: Double,
    val kind: Kind,
) {
    /** GBR: green, blue, red (Martin, Scottie). PD: Y of the first row, R-Y, B-Y, Y of the second row. */
    enum class Kind { GBR, PD }
    /** Rows of the picture received: PD90 gives two per period; the 640-wide PD modes one (their two rows averaged). */
    val rows: Int get() = if (kind == Kind.PD && periods <= 128) periods * 2 else periods
}

/**
 * Listens for Robot36 pictures (and, F77, Martin, Scottie and PD ones: [height] and [modeName] say which) in a stream of samples ([add], any piece size, mono at [Sstv.RATE]). The picture
 * fills [pixels] line by line ([lines] of [Sstv.H]); [done] when complete, then it looks for the next header.
 */
class SstvReceiver {
    enum class State { SEARCH, IMAGE }

    var state = State.SEARCH; private set
    /** The picture being received (or the last one), 0xAARRGGBB, grey until its lines arrive. */
    val pixels = IntArray(Sstv.W * Sstv.MAX_H) { 0xFF202020.toInt() }
    var lines = 0; private set
    /** Rows of the picture being received (240 in Robot36). */
    var height = Sstv.H; private set
    var modeName = "Robot36"; private set
    private var mode: SstvMode? = null
    private var syncMs = Sstv.SYNC_MS
    private var keepBackMs = 200.0
    private var periodsRead = 0
    /** Pulses heard in this picture (the header's stop bit can pass for the first one). */
    private var heardCount = 0
    /** Pictures completed since this receiver was made. */
    var completed = 0; private set

    // --- FM demodulation: mix down around F0, low-pass, phase step between samples = frequency ---
    private val f0 = 1700.0
    private val taps: DoubleArray = run {
        val n = 33; val fc = 900.0 / Sstv.RATE; val m = (n - 1) / 2.0
        val h = DoubleArray(n) { i ->
            val x = i - m
            val sinc = if (x == 0.0) 2 * fc else sin(2 * PI * fc * x) / (PI * x)
            sinc * (0.54 - 0.46 * cos(2 * PI * i / (n - 1)))
        }
        val s = h.sum(); DoubleArray(n) { h[it] / s }
    }
    private val re = DoubleArray(taps.size); private val im = DoubleArray(taps.size)
    private var ring = 0
    private var mixPhase = 0.0
    private var lastRe = 1.0; private var lastIm = 0.0

    // --- Demodulated frequency, with prefix sums for averages; absolute sample index = base + i ---
    private var f = FloatArray(Sstv.RATE * 4)
    private var ps = DoubleArray(Sstv.RATE * 4 + 1)
    private var count = 0
    private var base = 0L

    // --- Tone energies: prefix sums of the sound mixed with each tone, so the energy of a tone over any stretch is
    // O(1). The header and the line pulses are found by energy, not by the FM frequency: in a room, the echo of a
    // loud tone can outlast the start of the next one, and FM follows whichever is louder. All tones are multiples
    // of 100 Hz, so one 160-sample table per tone repeats exactly. ---
    private val toneHz = intArrayOf(1100, 1200, 1300, 1500, 1900, 2300)
    private val cosT = Array(toneHz.size) { t -> DoubleArray(160) { cos(2 * PI * toneHz[t] * it / Sstv.RATE) } }
    private val sinT = Array(toneHz.size) { t -> DoubleArray(160) { sin(2 * PI * toneHz[t] * it / Sstv.RATE) } }
    private var tRe = Array(toneHz.size) { DoubleArray(Sstv.RATE * 4 + 1) }
    private var tIm = Array(toneHz.size) { DoubleArray(Sstv.RATE * 4 + 1) }

    private var searchFrom = 0L
    private var lineStart = 0.0 // absolute sample where the next line's sync is expected
    private var period = Sstv.LINE_MS * Sstv.RATE / 1000
    private val yLine = DoubleArray(Sstv.W)
    private var cr = DoubleArray(Sstv.W / 2); private var cb = DoubleArray(Sstv.W / 2)
    private val yPrev = DoubleArray(Sstv.W)
    private var havePrev = false

    private fun ms(v: Double) = v * Sstv.RATE / 1000

    private companion object {
        const val LOST_LINES = 10
        const val EDGE_MS = 0.7
        const val MIN_LINES = 40
        const val T1100 = 0; const val T1200 = 1; const val T1300 = 2; const val T1500 = 3; const val T1900 = 4; const val T2300 = 5
    }

    fun add(samples: ShortArray) {
        val step = 2 * PI * f0 / Sstv.RATE
        for (s in samples) {
            val x = s / 32768.0
            re[ring] = x * cos(mixPhase); im[ring] = -x * sin(mixPhase)
            mixPhase += step; if (mixPhase > 2 * PI) mixPhase -= 2 * PI
            var zr = 0.0; var zi = 0.0
            var k = ring
            for (t in taps.indices) { zr += taps[t] * re[k]; zi += taps[t] * im[k]; k = if (k == 0) taps.size - 1 else k - 1 }
            ring = (ring + 1) % taps.size
            // frequency = f0 + angle(z * conj(last)) * rate / 2π
            val dr = zr * lastRe + zi * lastIm; val di = zi * lastRe - zr * lastIm
            lastRe = zr; lastIm = zi
            push((f0 + atan2(di, dr) * Sstv.RATE / (2 * PI)).toFloat(), x)
        }
        work()
    }

    private fun push(v: Float, x: Double) {
        if (count == f.size) {
            f = f.copyOf(f.size * 2)
            ps = ps.copyOf(f.size + 1)
            for (t in toneHz.indices) { tRe[t] = tRe[t].copyOf(f.size + 1); tIm[t] = tIm[t].copyOf(f.size + 1) }
        }
        f[count] = v
        ps[count + 1] = ps[count] + v
        val k = ((base + count) % 160).toInt()
        for (t in toneHz.indices) { tRe[t][count + 1] = tRe[t][count] + x * cosT[t][k]; tIm[t][count + 1] = tIm[t][count] - x * sinT[t][k] }
        count++
    }

    /** Drops what is no longer needed (before absolute [keepFrom]). */
    private fun compact(keepFrom: Long) {
        val d = (keepFrom - base).toInt()
        if (d < Sstv.RATE * 2) return
        val shift = ps[d]
        f.copyInto(f, 0, d, count)
        for (i in 0..count - d) ps[i] = ps[i + d] - shift
        for (t in toneHz.indices) {
            val r = tRe[t]; val m = tIm[t]; val sr = r[d]; val sm = m[d]
            for (i in 0..count - d) { r[i] = r[i + d] - sr; m[i] = m[i + d] - sm }
        }
        count -= d; base += d
    }

    private val end: Long get() = base + count

    private fun idx(a: Double) = (a.toLong() - base).toInt().coerceIn(0, count)

    /** Power of tone number [tone] ([toneHz]) over absolute samples [a, b); a steady tone gives the same at any length. */
    private fun energy(tone: Int, a: Double, b: Double): Double {
        val ia = idx(a); val ib = idx(b); val n = ib - ia
        if (n <= 0) return 0.0
        val r = tRe[tone][ib] - tRe[tone][ia]; val i = tIm[tone][ib] - tIm[tone][ia]
        return (r * r + i * i) / (n.toDouble() * n)
    }

    /**
     * Where, within [half] of [around], a line pulse starts: the sharpest rise of 1200 Hz, on a stretch that keeps it
     * for the 9 ms of the pulse. The start is used, not the end: the sound arriving straight is sharp, while the
     * echoes of a room only drag out the end of the pulse.
     */
    private fun bestPulse(around: Double, half: Double): Double {
        val w = ms(syncMs); val e = ms(2.0)
        var p = around; var best = -Double.MAX_VALUE
        var t = around - half
        while (t <= around + half) {
            val score = energy(T1200, t, t + e) - energy(T1200, t - e, t) + 0.5 * energy(T1200, t, t + w)
            if (score > best) { best = score; p = t }
            t += 1.0
        }
        return p
    }

    /** How much a 1200 Hz pulse at [t] stands out from the rest of its line (stretches of the same length). */
    private fun pulse(t: Double): Double {
        val w = ms(syncMs)
        var rest = 0.0
        for (k in 0 until 8) { val a = t + ms(15.0 + 16.0 * k); rest += energy(T1200, a, a + w) }
        return energy(T1200, t, t + w) / (rest / 8 + 1e-15)
    }

    /** Mean frequency of the sound at absolute samples [a, b) (the FM filter delays it by half its length). */
    private fun mean(a: Double, b: Double): Double = meanRaw(a + fmDelay, b + fmDelay)
    private val fmDelay = (taps.size - 1) / 2.0

    /**
     * Mean frequency over [a, b), kept [EDGE_MS] inside the stretch [from, to): the FM filter blurs each moment with
     * the millisecond around it, so the pixels at the very edge would take on the tone next door (the next line's
     * 1200 Hz pulse turned the last column green). They take the nearest clean reading instead.
     */
    private fun within(a: Double, b: Double, from: Double, to: Double): Double {
        val lo = from + ms(EDGE_MS); val hi = to - ms(EDGE_MS)
        val w = maxOf(1.0, b - a)
        val ca = a.coerceIn(lo, hi - w); val cb = b.coerceIn(lo + w, hi)
        return mean(minOf(ca, cb - 1), cb)
    }

    private fun meanRaw(a: Double, b: Double): Double {
        val ia = (a.toLong() - base).toInt().coerceIn(0, count); val ib = (b.toLong() - base).toInt().coerceIn(0, count)
        if (ib <= ia) return f[(ia - 1).coerceIn(0, maxOf(0, count - 1))].toDouble()
        return (ps[ib] - ps[ia]) / (ib - ia)
    }

    private fun work() {
        while (true) {
            val progressed = when (state) {
                State.SEARCH -> search()
                State.IMAGE -> nextLine()
            }
            if (!progressed) break
        }
        when (state) {
            State.SEARCH -> compact(maxOf(base, end - ms(1200.0).toLong()))
            State.IMAGE -> compact(maxOf(base, lineStart.toLong() - ms(keepBackMs).toLong()))
        }
    }

    /**
     * Looks for the start of a picture; true if found. Normally the VIS header names Robot36; if the header was lost
     * (a speaker or a room can swallow one of its tones), four line pulses 150 ms apart are enough: only Robot36
     * has lines that long.
     */
    private fun search(): Boolean {
        val need = ms(4 * Sstv.LINE_MS + 20.0)
        val from = maxOf(searchFrom, base + ms(300.0).toLong())
        var s = from
        while (s + need < end) {
            val sd = s.toDouble()
            if (vis(sd) || train(sd)) return true
            s += ms(1.0).toLong()
        }
        searchFrom = maxOf(from, (end - need).toLong())
        return false
    }

    /** A VIS header whose start bit begins near [s0]. */
    private fun vis(s0: Double): Boolean {
        val a = s0 - ms(280.0); val b = s0 - ms(20.0)
        if (energy(T1900, a, b) < 8 * (energy(T1100, a, b) + energy(T1200, a, b) + energy(T1300, a, b))) return false
        val sa = s0 + ms(3.0); val sb = s0 + ms(27.0)
        val st = energy(T1200, sa, sb)
        if (st < energy(T1100, sa, sb) || st < energy(T1300, sa, sb) || st < 10 * energy(T1200, s0 - ms(200.0), s0 - ms(20.0))) return false
        // The exact start: where 1200 Hz switches on
        var s = s0; var best = -1.0
        val w = ms(8.0)
        var t = s0 - ms(10.0)
        while (t <= s0 + ms(30.0)) {
            val r = energy(T1200, t, t + w) / (energy(T1200, t - w, t) + 1e-15)
            if (r > best) { best = r; s = t }
            t += 1.0
        }
        // Bits: each tone against its own loudest bit (a speaker or a room can favour one of the two)
        val e1 = DoubleArray(8); val e3 = DoubleArray(8)
        for (k in 0 until 8) {
            val x0 = s + ms(30.0 * (k + 1) + 3); val x1 = s + ms(30.0 * (k + 2) - 3)
            e1[k] = energy(T1100, x0, x1); e3[k] = energy(T1300, x0, x1)
        }
        val top = maxOf(e1.max(), e3.max())
        val g1 = maxOf(e1.max(), top * 0.03, 1e-15); val g3 = maxOf(e3.max(), top * 0.03, 1e-15)
        var code = 0; var ones = 0
        for (k in 0 until 8) {
            val bit = if (e1[k] / g1 > e3[k] / g3) 1 else 0
            ones += bit
            if (k < 7) code = code or (bit shl k)
        }
        val pa = s + ms(273.0); val pb = s + ms(297.0)
        val stop = energy(T1200, pa, pb)
        if (ones % 2 != 0 || stop < energy(T1100, pa, pb) || stop < energy(T1300, pa, pb)) return false
        if (code == Sstv.ROBOT36) { begin(s + ms(300.0), 0); return true }
        val m = Sstv.MODES[code] ?: return false
        beginMode(m, s + ms(300.0))
        return true
    }

    /** Four line pulses 150 ms apart, the first near [s]. */
    private fun train(s: Double): Boolean {
        if (pulse(s) < 8) return false
        val at = DoubleArray(4)
        at[0] = bestPulse(s + ms(2.0), ms(3.0))
        if (pulse(at[0]) < 8) return false
        for (k in 1 until 4) {
            at[k] = bestPulse(at[k - 1] + ms(Sstv.LINE_MS), ms(2.0))
            if (pulse(at[k]) < 8) return false
        }
        // Which of them are even lines (R-Y, after a 1500 Hz separator; B-Y lines have 2300 Hz)
        var vote = 0
        for (k in 0 until 4) {
            val a = at[k] + ms(Sstv.SEP_AT + 0.5); val b = at[k] + ms(Sstv.SEP_AT + Sstv.SEP_MS - 0.5)
            if ((energy(T1500, a, b) > energy(T2300, a, b)) == (k % 2 == 0)) vote++
        }
        begin(at[0], if (vote >= 2) 0 else 1)
        return true
    }

    private fun begin(at: Double, row: Int) {
        mode = null; syncMs = Sstv.SYNC_MS; height = Sstv.H; modeName = "Robot36"; keepBackMs = 200.0
        lineStart = at
        pulseLevel = energy(T1200, at, at + ms(Sstv.SYNC_MS))
        period = ms(Sstv.LINE_MS)
        lines = row; firstRow = row; lastGood = row; tracked = 0; havePrev = false
        pixels.fill(0xFF202020.toInt())
        state = State.IMAGE
        searchFrom = at.toLong()
    }

    private var tracked = 0
    private var firstRow = 0
    private var lastGood = 0 // last row whose pulse was heard
    private var pulseLevel = 0.0 // typical energy of this picture's pulses

    /** F77: a Martin, Scottie or PD picture starts; [visEnd] is the end of its header. */
    private fun beginMode(m: SstvMode, visEnd: Double) {
        mode = m; syncMs = m.syncMs; height = m.rows; modeName = m.name
        keepBackMs = 200.0 + maxOf(0.0, -m.channels.min())
        lineStart = visEnd + ms(m.firstSyncMs)
        pulseLevel = energy(T1200, lineStart, lineStart + ms(syncMs))
        period = ms(m.periodMs)
        lines = 0; periodsRead = 0; firstRow = 0; lastGood = 0; tracked = 0; havePrev = false; heardCount = 0
        pixels.fill(0xFF202020.toInt())
        state = State.IMAGE
        searchFrom = lineStart.toLong()
    }

    private fun rowsOf(m: SstvMode, periods: Int) = if (m.rows == m.periods) periods else periods * 2

    /** F77: the next period of a Martin, Scottie or PD picture; same pulse following as Robot36. */
    private fun nextModeLine(m: SstvMode): Boolean {
        val half = ms(3.0)
        val last = maxOf(m.periodMs, m.channels.max() + m.scanMs)
        if (lineStart + ms(last) + half + ms(12.0) > end) return false
        val found = bestPulse(lineStart, half)
        val level = energy(T1200, found, found + ms(syncMs))
        val heard = pulse(found) >= 4 && level > pulseLevel * 0.1
        if (heard) { lastGood = periodsRead; heardCount++; pulseLevel = pulseLevel * 0.9 + level * 0.1 }
        else if (periodsRead - lastGood >= LOST_LINES) {
            lines = if (heardCount >= 2) rowsOf(m, lastGood + 1) else 0 // a header with no picture after it leaves nothing
            for (i in lines * Sstv.W until pixels.size) pixels[i] = 0xFF202020.toInt()
            if (lastGood >= MIN_LINES) completed++
            state = State.SEARCH
            searchFrom = (lineStart - LOST_LINES * period).toLong()
            return true
        }
        val p = if (!heard) lineStart else {
            val err = found - lineStart
            if (tracked > 0) period = (period + 0.05 * err).coerceIn(ms(m.periodMs * 0.99), ms(m.periodMs * 1.01))
            lineStart + (if (tracked < 4) 1.0 else 0.5) * err
        }
        tracked++
        val v = Array(m.channels.size) { DoubleArray(Sstv.W) }
        for ((k, o) in m.channels.withIndex()) {
            val from = p + ms(o); val to = from + ms(m.scanMs)
            for (c in 0 until Sstv.W) {
                val a = from + ms(m.scanMs * c / Sstv.W)
                v[k][c] = Sstv.valueOf(within(a, a + ms(m.scanMs / Sstv.W), from, to))
            }
        }
        val k = periodsRead
        when (m.kind) {
            SstvMode.Kind.GBR -> for (c in 0 until Sstv.W) {
                val g = v[0][c].roundToInt(); val b = v[1][c].roundToInt(); val r = v[2][c].roundToInt()
                pixels[k * Sstv.W + c] = (0xFF shl 24) or (r shl 16) or (g shl 8) or b
            }
            SstvMode.Kind.PD -> {
                for (c in 0 until Sstv.W / 2) { cr[c] = (v[1][2 * c] + v[1][2 * c + 1]) / 2; cb[c] = (v[2][2 * c] + v[2][2 * c + 1]) / 2 }
                if (m.rows == m.periods) {
                    for (c in 0 until Sstv.W) yLine[c] = (v[0][c] + v[3][c]) / 2
                    paintChroma(k, yLine, v[1], v[2])
                } else { paintChroma(2 * k, v[0], v[1], v[2]); paintChroma(2 * k + 1, v[3], v[1], v[2]) }
            }
        }
        periodsRead++
        lines = rowsOf(m, periodsRead)
        lineStart = p + period
        if (periodsRead >= m.periods) {
            completed++
            state = State.SEARCH
            searchFrom = lineStart.toLong()
        }
        return true
    }

    /** One row from Y and full-width R-Y / B-Y (PD). */
    private fun paintChroma(row: Int, y: DoubleArray, crRow: DoubleArray, cbRow: DoubleArray) {
        for (c in 0 until Sstv.W) {
            val yy = 1.164 * (y[c] - 16); val u = cbRow[c] - 128; val v = crRow[c] - 128
            val R = (yy + 1.596 * v).roundToInt().coerceIn(0, 255)
            val G = (yy - 0.813 * v - 0.391 * u).roundToInt().coerceIn(0, 255)
            val B = (yy + 2.018 * u).roundToInt().coerceIn(0, 255)
            pixels[row * Sstv.W + c] = (0xFF shl 24) or (R shl 16) or (G shl 8) or B
        }
    }

    /** Reads the next line if all its sound has arrived; true if a line was read. */
    private fun nextLine(): Boolean {
        mode?.let { return nextModeLine(it) }
        val half = ms(3.0)
        if (lineStart + ms(Sstv.LINE_MS) + half + ms(12.0) > end) return false
        // Follow the pulses smoothly (a timing loop): one pulse moved by an echo or noise barely shifts the picture,
        // and a steady difference between the two phones' clocks is learnt as a longer or shorter line.
        val found = bestPulse(lineStart, half)
        val level = energy(T1200, found, found + ms(Sstv.SYNC_MS))
        val heard = pulse(found) >= 4 && level > pulseLevel * 0.1
        if (heard) { lastGood = lines; pulseLevel = pulseLevel * 0.9 + level * 0.1 }
        else if (lines - lastGood >= LOST_LINES) {
            // The pulses stopped (the sound ended, or it started from the pulses and the picture is over): what came
            // after the last pulse is noise. Keep the picture if enough of it arrived.
            for (i in (lastGood + 1) * Sstv.W until pixels.size) pixels[i] = 0xFF202020.toInt()
            if (lastGood - firstRow >= MIN_LINES) completed++
            lines = lastGood + 1
            state = State.SEARCH
            searchFrom = (lineStart - LOST_LINES * period).toLong()
            return true
        }
        val p = if (!heard) lineStart else {
            val err = found - lineStart
            if (tracked > 0) period = (period + 0.05 * err).coerceIn(ms(Sstv.LINE_MS * 0.99), ms(Sstv.LINE_MS * 1.01))
            lineStart + (if (tracked < 4) 1.0 else 0.5) * err
        }
        tracked++
        val r = lines
        for (c in 0 until Sstv.W) {
            val a = p + ms(Sstv.Y_AT + Sstv.Y_MS * c / Sstv.W)
            yLine[c] = Sstv.valueOf(within(a, a + ms(Sstv.Y_MS / Sstv.W), p + ms(Sstv.Y_AT), p + ms(Sstv.SEP_AT)))
        }
        val even = r % 2 == 0 // even lines carry R-Y, odd ones B-Y
        val ch = if (even) cr else cb
        for (c in 0 until Sstv.W / 2) {
            val a = p + ms(Sstv.C_AT + Sstv.C_MS * c / (Sstv.W / 2))
            ch[c] = Sstv.valueOf(within(a, a + ms(Sstv.C_MS / (Sstv.W / 2)), p + ms(Sstv.C_AT), p + ms(Sstv.LINE_MS)))
        }
        if (even) { yLine.copyInto(yPrev); havePrev = true; if (r == Sstv.H - 1) paint(r, yLine) }
        else {
            if (havePrev && r > 0) paint(r - 1, yPrev)
            paint(r, yLine)
            havePrev = false
        }
        lines++
        lineStart = p + period
        if (lines >= Sstv.H) {
            completed++
            state = State.SEARCH
            searchFrom = lineStart.toLong()
        }
        return true
    }

    private fun paint(row: Int, y: DoubleArray) {
        for (c in 0 until Sstv.W) {
            val yy = 1.164 * (y[c] - 16); val u = cb[c / 2] - 128; val v = cr[c / 2] - 128
            val R = (yy + 1.596 * v).roundToInt().coerceIn(0, 255)
            val G = (yy - 0.813 * v - 0.391 * u).roundToInt().coerceIn(0, 255)
            val B = (yy + 2.018 * u).roundToInt().coerceIn(0, 255)
            pixels[row * Sstv.W + c] = (0xFF shl 24) or (R shl 16) or (G shl 8) or B
        }
    }
}
