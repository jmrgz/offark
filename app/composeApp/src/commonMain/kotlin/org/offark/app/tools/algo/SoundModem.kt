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
object SoundModem {
    const val RATE = 16_000
    const val SYMBOL = 640 // samples: 40 ms
    val TONES = doubleArrayOf(1200.0, 1650.0, 2100.0, 2550.0)
    const val MAX_BYTES = 120
    private val PREAMBLE = intArrayOf(0, 3, 0, 3, 0, 3, 0, 3)
    private val SYNC = intArrayOf(1, 2, 2, 1, 3, 0)

    /** The message as sound, mono 16-bit samples at [RATE], with 100 ms of silence each side. */
    fun encode(text: String, amplitude: Double = 0.7): ShortArray {
        val bytes = text.encodeToByteArray().let { if (it.size > MAX_BYTES) trimUtf8(it, MAX_BYTES) else it }
        val frame = byteArrayOf(bytes.size.toByte()) + bytes + crc16(byteArrayOf(bytes.size.toByte()) + bytes).let { byteArrayOf((it shr 8).toByte(), it.toByte()) }
        val symbols = PREAMBLE.toList() + SYNC.toList() + frame.flatMap { b -> (3 downTo 0).map { (b.toInt() shr (it * 2)) and 3 } }
        val pad = RATE / 10
        val out = ShortArray(pad * 2 + symbols.size * SYMBOL)
        var phase = 0.0
        val ramp = SYMBOL / 16
        symbols.forEachIndexed { si, s ->
            val step = 2 * PI * TONES[s] / RATE
            for (i in 0 until SYMBOL) {
                // Fade in at the start and out at the end of the whole message only (the phase is continuous between tones)
                val n = si * SYMBOL + i
                val total = symbols.size * SYMBOL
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
        return (PREAMBLE.size + SYNC.size + (n + 3) * 4) * SYMBOL / RATE.toDouble() + 0.2
    }

    /** A message found in a recording: its text and the sample just after it (to look on from there). */
    data class Found(val text: String, val end: Int)

    /** Every message in [samples] (mono at [RATE]), in order. */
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
        val coarse = SYMBOL / 8
        // Look for the sync at every eighth of a tone; the first full, valid frame wins
        var best: Found? = null
        for (off in 0 until SYMBOL step coarse) {
            val syms = ArrayList<Int>()
            var p = from + off
            while (p + SYMBOL <= x.size) { syms += strongest(x, p).first; p += SYMBOL }
            var i = 0
            while (i + SYNC.size <= syms.size) {
                if (matchesSync(syms, i)) {
                    val start = from + off + (i + SYNC.size) * SYMBOL
                    val f = readFrame(x, start)
                    if (f != null && (best == null || f.end < best.end)) best = f
                    if (f != null) break
                }
                i++
            }
        }
        return best
    }

    private fun matchesSync(syms: List<Int>, i: Int): Boolean {
        for (k in SYNC.indices) if (syms[i + k] != SYNC[k]) return false
        // At least two preamble tones just before (the end of 0,3,0,3…)
        return i >= 2 && syms[i - 1] == 3 && syms[i - 2] == 0
    }

    /** Reads length, text and CRC from [start], following the timing as the clocks of both phones drift apart. */
    private fun readFrame(x: FloatArray, start: Int): Found? {
        var p = start
        val nudge = SYMBOL / 16
        fun next(): Int? {
            if (p + SYMBOL + nudge > x.size) return null
            // Of a little earlier, here and a little later, the one with the purest tone
            var bestAt = p; var bestSym = 0; var bestPurity = -1.0
            for (d in intArrayOf(0, -nudge, nudge)) {
                val at = p + d
                if (at < 0) continue
                val (s, purity) = strongest(x, at)
                if (purity > bestPurity + 0.02) { bestPurity = purity; bestSym = s; bestAt = at }
            }
            p = bestAt + SYMBOL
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

    /** The strongest tone in the tone starting at [at] (its middle 3/4) and how much of the energy it holds. */
    private fun strongest(x: FloatArray, at: Int): Pair<Int, Double> {
        val a = at + SYMBOL / 8
        val n = SYMBOL * 3 / 4
        var best = 0; var bestE = -1.0; var sum = 0.0
        for (t in TONES.indices) {
            val e = goertzel(x, a, n, TONES[t])
            sum += e
            if (e > bestE) { bestE = e; best = t }
        }
        return best to (if (sum <= 0) 0.0 else bestE / sum)
    }

    private fun goertzel(x: FloatArray, from: Int, n: Int, freq: Double): Double {
        val w = 2 * PI * freq / RATE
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
