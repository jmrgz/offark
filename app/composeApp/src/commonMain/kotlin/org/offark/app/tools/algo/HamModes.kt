package org.offark.app.tools.algo

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * F78: the text modes radio amateurs use on long-distance (HF) radio, received from the audio of a short-wave
 * receiver in SSB (receive only: sending needs a licence).
 *
 * - RTTY: 45.45 baud, two tones 170 Hz apart, 5-bit Baudot (ITA2) with letters and figures shifts.
 * - PSK31: 31.25 baud, one tone whose phase turns over for each 0, Varicode characters separated by «00».
 *
 * The tone can be anywhere in the audio (it depends on how the radio is tuned): [Spectrum] finds it, and the
 * PSK31 receiver follows small drifts by itself. Each receiver keeps quiet when what it hears is not clean
 * enough (no letters out of plain noise).
 */
object HamModes {
    const val RATE = 16_000

    /** PSK31 Varicode for ASCII 0-127 (from the Wikipedia «Varicode» table). */
    val VARICODE: Array<String> = arrayOf(
        "1010101011", "1011011011", "1011101101", "1101110111", "1011101011", "1101011111", "1011101111", "1011111101",
        "1011111111", "11101111", "11101", "1101101111", "1011011101", "11111", "1101110101", "1110101011",
        "1011110111", "1011110101", "1110101101", "1110101111", "1101011011", "1101101011", "1101101101", "1101010111",
        "1101111011", "1101111101", "1110110111", "1101010101", "1101011101", "1110111011", "1011111011", "1101111111",
        "1", "111111111", "101011111", "111110101", "111011011", "1011010101", "1010111011", "101111111",
        "11111011", "11110111", "101101111", "111011111", "1110101", "110101", "1010111", "110101111",
        "10110111", "10111101", "11101101", "11111111", "101110111", "101011011", "101101011", "110101101",
        "110101011", "110110111", "11110101", "110111101", "111101101", "1010101", "111010111", "1010101111",
        "1010111101", "1111101", "11101011", "10101101", "10110101", "1110111", "11011011", "11111101",
        "101010101", "1111111", "111111101", "101111101", "11010111", "10111011", "11011101", "10101011",
        "11010101", "111011101", "10101111", "1101111", "1101101", "101010111", "110110101", "101011101",
        "101110101", "101111011", "1010101101", "111110111", "111101111", "111111011", "1010111111", "101101101",
        "1011011111", "1011", "1011111", "101111", "101101", "11", "111101", "1011011",
        "101011", "1101", "111101011", "10111111", "11011", "111011", "1111", "111",
        "111111", "110111111", "10101", "10111", "101", "110111", "1111011", "1101011",
        "11011111", "1011101", "111010101", "1010110111", "110111011", "1010110101", "1011010111", "1110110101",
    )
    private val FROM_VARICODE: Map<String, Char> = VARICODE.withIndex().associate { (i, c) -> c to i.toChar() }

    // ------------------------------------------------------------------ finding the tone

    /** Power spectrum of the last [N] samples (4096: 3.9 Hz per bin). */
    class Spectrum {
        private val buf = FloatArray(N)
        private var filled = 0

        fun add(samples: ShortArray) {
            for (s in samples) {
                if (filled == N) { buf.copyInto(buf, 0, N / 4, N); filled = N - N / 4 }
                buf[filled++] = s / 32768f
            }
        }

        val ready: Boolean get() = filled == N

        /** Power per bin, 0 .. N/2, Hann window. */
        fun power(): DoubleArray {
            val re = DoubleArray(N) { i -> buf[i] * (0.5 - 0.5 * cos(2 * PI * i / (N - 1))) }
            val im = DoubleArray(N)
            fft(re, im)
            return DoubleArray(N / 2) { re[it] * re[it] + im[it] * im[it] }
        }

        companion object { const val N = 4096 }
    }

    const val BIN_HZ = RATE.toDouble() / Spectrum.N

    /** About a -50 dBFS tone through the Hann window: below that it is not a signal to read. */
    private const val MIN_POWER = 10.0

    private fun bin(hz: Double) = (hz / BIN_HZ).toInt()

    /** The centre of the strongest narrow signal between 300 and 3000 Hz (PSK31), or null if nothing stands out. */
    fun findPsk(p: DoubleArray): Double? {
        val lo = bin(300.0); val hi = bin(3000.0)
        // PSK31 is about 60 Hz wide (two humps at ±15.6 Hz while idle): sum 9 bins (35 Hz) around each
        val smooth = DoubleArray(p.size) { i -> if (i < 4 || i >= p.size - 4) 0.0 else (i - 4..i + 4).sumOf { p[it] } }
        val best = (lo..hi).maxBy { smooth[it] }
        // a real signal: well above the rest, not just the edge of the band (hum), and not near silence
        if (best <= lo + 4 || best >= hi - 4 || smooth[best] < MIN_POWER) return null
        if (smooth[best] < 25 * median(smooth, lo, hi)) return null
        // centre of mass of the peak: better than one bin
        var w = 0.0; var s = 0.0
        for (k in best - 6..best + 6) { w += p[k]; s += p[k] * k }
        return s / w * BIN_HZ
    }

    /** The lower of two tones [shift] Hz apart (RTTY), or null. */
    fun findRtty(p: DoubleArray, shift: Double = 170.0): Double? {
        val lo = bin(300.0); val hi = bin(3000.0 - shift)
        val d = (shift / BIN_HZ).toInt()
        fun e(k: Int) = p[k - 1] + p[k] + p[k + 1]
        val best = (lo..hi).maxBy { minOf(e(it), e(it + d)) } // both tones must be there
        val floor = median(p, lo, hi + d) * 3
        if (best <= lo + 2 || best >= hi - 2 || minOf(e(best), e(best + d)) < MIN_POWER) return null
        if (minOf(e(best), e(best + d)) < 25 * floor) return null
        return best * BIN_HZ
    }

    private fun median(a: DoubleArray, from: Int, to: Int): Double = a.copyOfRange(from, to + 1).sorted()[(to - from) / 2]

    private fun fft(re: DoubleArray, im: DoubleArray) {
        val n = re.size
        var j = 0
        for (i in 1 until n) {
            var bit = n shr 1
            while (j and bit != 0) { j = j xor bit; bit = bit shr 1 }
            j = j xor bit
            if (i < j) { var t = re[i]; re[i] = re[j]; re[j] = t; t = im[i]; im[i] = im[j]; im[j] = t }
        }
        var len = 2
        while (len <= n) {
            val ang = -2 * PI / len
            val wr = cos(ang); val wi = sin(ang)
            var i = 0
            while (i < n) {
                var cr = 1.0; var ci = 0.0
                for (k in 0 until len / 2) {
                    val ar = re[i + k + len / 2] * cr - im[i + k + len / 2] * ci
                    val ai = re[i + k + len / 2] * ci + im[i + k + len / 2] * cr
                    re[i + k + len / 2] = re[i + k] - ar; im[i + k + len / 2] = im[i + k] - ai
                    re[i + k] += ar; im[i + k] += ai
                    val nr = cr * wr - ci * wi; ci = cr * wi + ci * wr; cr = nr
                }
                i += len
            }
            len = len shl 1
        }
    }

    // ------------------------------------------------------------------ RTTY

    internal const val LTRS = "\u0000E\nA SIU\rDRJNFCKTZLWHYPQOBG\u0000MXV\u0000"
    internal const val FIGS = "\u00003\n- '87\r$4',!:(5\")2#6019?&\u0000./;\u0000"

    /** RTTY at [markHz] (the space tone [shift] Hz above; [inverted] swaps them, as on LSB). */
    class Rtty(markHz: Double, shift: Double = 170.0, inverted: Boolean = false, private val baud: Double = 45.45) {
        private val fm = if (inverted) markHz + shift else markHz
        private val fs = if (inverted) markHz else markHz + shift
        private val w = (RATE / baud / 2).toInt() // half a bit of smoothing
        private val bm = Array(4) { DoubleArray(w) }
        private val sum = DoubleArray(4)
        private var pos = 0
        private var t = 0L
        private var lastD = 0.0
        private var state = 0 // 0 idle, 1 start, 2 data, 3 stop
        private var next = 0.0
        private var code = 0
        private var n = 0
        private var figs = false
        private var quality = 0.0
        private val spb = RATE / baud

        fun feed(samples: ShortArray): String {
            val out = StringBuilder()
            for (s in samples) {
                val v = s / 32768.0
                val tt = t.toDouble() / RATE
                val x = doubleArrayOf(v * cos(2 * PI * fm * tt), v * sin(2 * PI * fm * tt), v * cos(2 * PI * fs * tt), v * sin(2 * PI * fs * tt))
                for (k in 0 until 4) { sum[k] += x[k] - bm[k][pos]; bm[k][pos] = x[k] }
                pos = (pos + 1) % w
                t++
                val em = sum[0] * sum[0] + sum[1] * sum[1]
                val es = sum[2] * sum[2] + sum[3] * sum[3]
                val d = (em - es) / (em + es + 1e-12)
                quality += (abs(d) - quality) * 0.002
                when (state) {
                    0 -> if (lastD > 0 && d <= 0) { state = 1; next = t + spb * 0.5 }
                    1 -> if (t >= next) { if (d < 0) { state = 2; next += spb; code = 0; n = 0 } else state = 0 }
                    2 -> if (t >= next) {
                        if (d > 0) code = code or (1 shl n)
                        n++; next += spb
                        if (n == 5) state = 3
                    }
                    3 -> if (t >= next) {
                        if (d > 0 && quality > 0.7) letter(code)?.let { out.append(it) }
                        state = 0
                    }
                }
                lastD = d
            }
            return out.toString()
        }

        private fun letter(c: Int): Char? {
            when (c) {
                0x1B -> { figs = true; return null }
                0x1F -> { figs = false; return null }
                0x04 -> { figs = false; return ' ' } // unshift on space, as most stations do
            }
            val ch = (if (figs) FIGS else LTRS)[c]
            return if (ch == '\u0000' || ch == '\r') null else ch
        }
    }

    // ------------------------------------------------------------------ PSK31

    /** PSK31 around [freq] Hz, following drifts of a few hertz. */
    class Psk31(freq: Double) {
        var freq = freq; private set
        private val start = freq
        private val sps = 512 // samples per symbol at 16 kHz
        private val bi = DoubleArray(sps); private val bq = DoubleArray(sps)
        private var si = 0.0; private var sq = 0.0
        private var pos = 0
        private var t = 0L
        private var phase = 0.0
        private val slot = DoubleArray(16)
        private var pi = 0.0; private var pq = 0.0
        private val bits = StringBuilder()
        private var coherence = 0.0
        private var lock = -1

        fun feed(samples: ShortArray): String {
            val out = StringBuilder()
            for (s in samples) {
                val v = s / 32768.0
                phase += 2 * PI * freq / RATE
                if (phase > 2 * PI) phase -= 2 * PI
                val a = v * cos(phase); val b = -v * sin(phase)
                si += a - bi[pos]; sq += b - bq[pos]
                bi[pos] = a; bq[pos] = b
                pos = (pos + 1) % sps
                t++
                // Symbol timing: of 16 moments in the symbol, the one where the filtered signal dips (a phase
                // reversal half-way through the window) is the sharpest mark; read half a symbol after it
                if (t % 32 == 0L) {
                    val k = ((t / 32) % 16).toInt()
                    slot[k] = slot[k] * 0.98 + (si * si + sq * sq)
                    if (lock < 0) lock = k
                    if (k == lock) {
                        symbol(si, sq)?.let { out.append(it) }
                        // move the sampling moment at most one slot per symbol, only right after sampling (no
                        // symbol read twice or skipped)
                        val best = (slot.indices.minBy { slot[it] } + 8) % 16
                        val step = ((best - lock + 24) % 16) - 8
                        if (step != 0) lock = (lock + if (step > 0) 1 else -1 + 16) % 16
                    }
                }
            }
            return out.toString()
        }

        private fun symbol(zi: Double, zq: Double): Char? {
            val re = zi * pi + zq * pq
            val im = zq * pi - zi * pq
            pi = zi; pq = zq
            val mag = sqrt(re * re + im * im)
            if (mag < 1e-12) return null
            // AFC: what is left of the phase step after taking away the 0/180 degrees of the data
            var err = atan2(im, re)
            if (err > PI / 2) err -= PI else if (err < -PI / 2) err += PI
            freq += err / (2 * PI) * 31.25 * 0.08
            freq = freq.coerceIn(start - 20, start + 20)
            // cos(2·angle): near 1 for clean 0/180-degree steps, about 0 for noise
            coherence += ((re * re - im * im) / (mag * mag) - coherence) * 0.05
            bits.append(if (re > 0) '1' else '0')
            if (bits.endsWith("00")) {
                val code = bits.substring(0, bits.length - 2)
                bits.clear()
                if (code.isNotEmpty() && coherence > 0.6) {
                    val c = FROM_VARICODE[code] ?: return null
                    return if (c == '\n' || c.code in 32..126) c else null
                }
            } else if (bits.length > 12) bits.clear()
            return null
        }
    }
}
