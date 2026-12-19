package org.offark.app.tools.algo

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * F65: short text messages carried by sound, from one phone's speaker to another's microphone (or over a
 * walkie-talkie, which carries 300-3000 Hz). Four tones (4-FSK, 2 bits a tone), 40 ms each: 50 bits a second,
 * a 40-character message in about 7 s. Continuous phase (no clicks), CRC-16 (a damaged message is dropped,
 * never shown wrong).
 *
 * Frame: preamble (8 tones) + sync (6) + length byte + text (UTF-8, up to [MAX_BYTES]) + CRC-16/CCITT.
 */
object SoundModem : FskModem(rate = 16_000, symbol = 640, tones = doubleArrayOf(1200.0, 1650.0, 2100.0, 2550.0), rampSamples = 40) {
    const val RATE = 16_000
    const val SYMBOL = 640 // samples: 40 ms
    val TONES get() = tones
}

/**
 * F74: the same messages, discreet: tones at 18-19.4 kHz, which most adults do not hear (children and some young
 * people may). Only a few metres, and not every phone's speaker and microphone carry them: the screen says so.
 * Long fades in and out (20 ms) so the start and end do not click.
 */
object UltraModem : FskModem(rate = 48_000, symbol = 1_920, tones = doubleArrayOf(18_000.0, 18_450.0, 18_900.0, 19_350.0), rampSamples = 960)

/** The 4-FSK modem itself, for one set of tones, sample rate and tone length. */
open class FskModem(val rate: Int, val symbol: Int, val tones: DoubleArray, private val rampSamples: Int) {
    val MAX_BYTES = 120
    private val PREAMBLE = intArrayOf(0, 3, 0, 3, 0, 3, 0, 3)
    private val SYNC = intArrayOf(1, 2, 2, 1, 3, 0)

    /** The message as sound, mono 16-bit samples at [rate], with 100 ms of silence each side. */
    fun encode(text: String, amplitude: Double = 0.7): ShortArray {
        val bytes = text.encodeToByteArray().let { if (it.size > MAX_BYTES) trimUtf8(it, MAX_BYTES) else it }
        val frame = byteArrayOf(bytes.size.toByte()) + bytes + crc16(byteArrayOf(bytes.size.toByte()) + bytes).let { byteArrayOf((it shr 8).toByte(), it.toByte()) }
        val symbols = PREAMBLE.toList() + SYNC.toList() + frame.flatMap { b -> (3 downTo 0).map { (b.toInt() shr (it * 2)) and 3 } }
        val pad = rate / 10
        val out = ShortArray(pad * 2 + symbols.size * symbol)
        var phase = 0.0
        val ramp = rampSamples
        symbols.forEachIndexed { si, s ->
            val step = 2 * PI * tones[s] / rate
            for (i in 0 until symbol) {
                // Fade in at the start and out at the end of the whole message only (the phase is continuous between tones)
                val n = si * symbol + i
                val total = symbols.size * symbol
                val env = minOf(1.0, n.toDouble() / ramp, (total - n).toDouble() / ramp)
                out[pad + n] = (sin(phase) * amplitude * env * Short.MAX_VALUE).toInt().toShort()
                phase += step
                if (phase > 2 * PI) phase -= 2 * PI
            }
        }
        return out
    }

    /** Seconds the message takes to send. */
    fun seconds(text: String): Double {
        val n = minOf(text.encodeToByteArray().size, MAX_BYTES)
        return (PREAMBLE.size + SYNC.size + (n + 3) * 4) * symbol / rate.toDouble() + 0.2
    }

    /** A message found in a recording: its text and the sample just after it (to look on from there). */
    data class Found(val text: String, val end: Int)

    /** Every message in [samples] (mono at [rate]), in order. */
    fun decodeAll(samples: ShortArray): List<Found> {
        val out = ArrayList<Found>()
        var from = 0
        while (true) {
            val f = decode(samples, from) ?: return out
            out += f; from = f.end
        }
    }

    /** The first message in [samples] from [from] on, or null. */
    fun decode(samples: ShortArray, from: Int = 0): Found? {
        val x = FloatArray(samples.size) { samples[it] / 32768f }
        val coarse = symbol / 8
        // Look for the sync at every eighth of a tone; the first full, valid frame wins
        var best: Found? = null
        for (off in 0 until symbol step coarse) {
            val syms = ArrayList<Int>()
            var p = from + off
            while (p + symbol <= x.size) { syms += strongest(x, p).first; p += symbol }
            var i = 2
            while (i + SYNC.size <= syms.size) {
                if (matchesSync(syms, i)) {
                    val base = from + off
                    val gain = gains(x, base + (i - 2) * symbol)
                    val f = readFrame(x, base + (i + SYNC.size) * symbol, gain)
                    if (f != null && (best == null || f.end < best.end)) best = f
                    if (f != null) break
                }
                i++
            }
        }
        return best
    }

    /** The last two preamble tones (0, 3) and the sync, as they must sound at the start of every message. */
    private val KNOWN = intArrayOf(0, 3) + SYNC

    /** The 8 known tones at [i] - 2, allowing one heard wrong (a weak tone can lose to the one before; the CRC still guards). */
    private fun matchesSync(syms: List<Int>, i: Int): Boolean {
        if (i < 2) return false
        var wrong = 0
        for (k in KNOWN.indices) if (syms[i - 2 + k] != KNOWN[k]) wrong++
        return wrong <= 1
    }

    /**
     * How loud each tone arrives, from the 8 known tones starting at [at]. Speakers, microphones, rooms and walkies
     * do not carry all tones alike (one phone heard 1200 Hz at 1/40 the power of 1650 Hz): each tone is then judged
     * against its own loudness, not against the others'.
     */
    private fun gains(x: FloatArray, at: Int): DoubleArray {
        val sum = DoubleArray(tones.size)
        val n = IntArray(tones.size)
        for (k in KNOWN.indices) {
            val p = at + k * symbol
            if (p < 0 || p + symbol > x.size) continue
            val t = KNOWN[k]
            sum[t] += energies(x, p)[t]; n[t]++
        }
        val g = DoubleArray(tones.size) { if (n[it] == 0) 0.0 else sum[it] / n[it] }
        val top = g.max()
        // A tone that did not come through at all keeps a floor, so it cannot win just by being divided by ~0
        return DoubleArray(g.size) { maxOf(g[it], top * 0.002, 1e-12) }
    }

    /** Reads length, text and CRC from [start], following the timing as the clocks of both phones drift apart. */
    private fun readFrame(x: FloatArray, start: Int, gain: DoubleArray): Found? {
        var p = start
        val nudge = symbol / 16
        fun next(): Int? {
            if (p + symbol + nudge > x.size) return null
            // Of a little earlier, here and a little later, the one with the purest tone
            var bestAt = p; var bestSym = 0; var bestPurity = -1.0
            for (d in intArrayOf(0, -nudge, nudge)) {
                val at = p + d
                if (at < 0) continue
                val (s, purity) = strongest(x, at, gain)
                if (purity > bestPurity + 0.02) { bestPurity = purity; bestSym = s; bestAt = at }
            }
            p = bestAt + symbol
            return bestSym
        }
        fun byte(): Int? {
            var b = 0
            repeat(4) { b = (b shl 2) or (next() ?: return null) }
            return b
        }
        val len = byte() ?: return null
        if (len > MAX_BYTES) return null
        val body = ByteArray(len) { (byte() ?: return null).toByte() }
        val hi = byte() ?: return null
        val lo = byte() ?: return null
        val crc = crc16(byteArrayOf(len.toByte()) + body)
        if ((hi shl 8 or lo) != crc) return null
        return Found(body.decodeToString(), p)
    }

    /** The energy of each tone in the tone starting at [at] (its middle 3/4). */
    private fun energies(x: FloatArray, at: Int): DoubleArray {
        val a = at + symbol / 8
        val n = symbol * 3 / 4
        return DoubleArray(tones.size) { goertzel(x, a, n, tones[it]) }
    }

    private val FLAT = DoubleArray(4) { 1.0 }

    /** The strongest tone at [at], each divided by its [gain], and how much of the (so weighted) energy it holds. */
    private fun strongest(x: FloatArray, at: Int, gain: DoubleArray = FLAT): Pair<Int, Double> {
        val e = energies(x, at)
        var best = 0; var bestE = -1.0; var sum = 0.0
        for (t in tones.indices) {
            val v = e[t] / gain[t]
            sum += v
            if (v > bestE) { bestE = v; best = t }
        }
        return best to (if (sum <= 0) 0.0 else bestE / sum)
    }

    private fun goertzel(x: FloatArray, from: Int, n: Int, freq: Double): Double {
        val w = 2 * PI * freq / rate
        val c = 2 * cos(w)
        var s1 = 0.0; var s2 = 0.0
        val end = minOf(from + n, x.size)
        for (i in from until end) {
            val s = x[i] + c * s1 - s2
            s2 = s1; s1 = s
        }
        return s1 * s1 + s2 * s2 - c * s1 * s2
    }

    /** CRC-16/CCITT-FALSE. */
    fun crc16(data: ByteArray): Int {
        var crc = 0xFFFF
        for (b in data) {
            crc = crc xor ((b.toInt() and 0xFF) shl 8)
            repeat(8) { crc = if (crc and 0x8000 != 0) (crc shl 1) xor 0x1021 else crc shl 1 }
            crc = crc and 0xFFFF
        }
        return crc
    }

    /** Cuts UTF-8 at [max] bytes without splitting a character. */
    private fun trimUtf8(b: ByteArray, max: Int): ByteArray {
        var n = max
        while (n > 0 && (b[n].toInt() and 0xC0) == 0x80) n--
        return b.copyOf(n)
    }
}
