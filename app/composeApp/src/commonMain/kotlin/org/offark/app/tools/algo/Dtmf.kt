package org.offark.app.tools.algo

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

/**
 * F76: DTMF, the tones of a phone keypad (also used by walkie-talkies for selective calls, by switchboards
 * and by radio repeaters). Each key is one low tone (row) plus one high tone (column) at the same time.
 *
 * Reading: Goertzel on blocks of 25.6 ms (the usual 205 samples at 8 kHz, here 410 at 16 kHz) that overlap by half.
 * A key counts when one row and one column clearly stand out over the others and carry most of the sound, in
 * two blocks in a row; it is written once until the tones stop. A single tone (whistle, messages or photos by sound) never
 * makes a key, as it has no partner.
 */
object Dtmf {
    const val RATE = 16_000
    val ROWS = doubleArrayOf(697.0, 770.0, 852.0, 941.0)
    val COLS = doubleArrayOf(1209.0, 1336.0, 1477.0, 1633.0)
    val KEYS = arrayOf("123A", "456B", "789C", "*0#D")
    const val ALL = "123A456B789C*0#D"

    /** Sound of [key] for [ms] milliseconds, mono 16-bit at [RATE]; empty for anything that is not a key. */
    fun tone(key: Char, ms: Int = 160, amplitude: Double = 0.7): ShortArray {
        val r = KEYS.indexOfFirst { key.uppercaseChar() in it }
        if (r < 0) return ShortArray(0)
        val c = KEYS[r].indexOf(key.uppercaseChar())
        val n = RATE * ms / 1000
        val ramp = RATE / 200 // 5 ms, no clicks
        return ShortArray(n) { i ->
            val env = min(1.0, min(i.toDouble(), (n - 1 - i).toDouble()) / ramp)
            val t = i.toDouble() / RATE
            // the column tone slightly louder (as phones do: the line loses more of the highs)
            val v = 0.45 * sin(2 * PI * ROWS[r] * t) + 0.55 * sin(2 * PI * COLS[c] * t)
            (v * amplitude * env * Short.MAX_VALUE).toInt().toShort()
        }
    }

    /** A whole sequence: each key [ms] long with [gapMs] of silence after it; other characters are skipped. */
    fun sequence(keys: String, ms: Int = 160, gapMs: Int = 90): ShortArray {
        val gap = ShortArray(RATE * gapMs / 1000)
        val parts = keys.filter { it.uppercaseChar() in ALL }.map { tone(it, ms) + gap }
        return parts.fold(ShortArray(0)) { a, b -> a + b }
    }

    /** Reads keys from sound that comes in pieces of any size. */
    class Decoder {
        private val block = ShortArray(N)
        private var filled = 0
        private var candidate: Char? = null
        private var held = 0
        private var reported: Char? = null
        private var quiet = 0
        private var unheard = 0
        private var peak = 0.0
        private var lastEnded: Char? = null
        private var lastPeak = 0.0
        private var sinceEnd = 1_000

        /** Feeds samples; returns the keys finished in them (usually none or one). */
        fun feed(samples: ShortArray): String {
            val out = StringBuilder()
            var i = 0
            while (i < samples.size) {
                val take = min(N - filled, samples.size - i)
                samples.copyInto(block, filled, i, i + take)
                filled += take; i += take
                if (filled == N) {
                    var e = 0.0
                    for (v in block) e += v.toDouble() * v
                    step(detect(block, reported), e)?.let { out.append(it) }
                    // Blocks overlap by half: a new one every 12.8 ms, so short keys are not missed
                    block.copyInto(block, 0, HOP, N)
                    filled = N - HOP
                }
            }
            return out.toString()
        }

        private fun step(key: Char?, energy: Double): Char? {
            sinceEnd++
            if (key == null) {
                // three silent blocks (about 38 ms, the shortest pause the DTMF standard allows) end the key: the
                // same key can then come again. Fewer, and a dip of the sound in the middle of a key read it twice
                // While the sound stays loud it is the same key blurred by the room, not a pause
                // (but ~100 ms without the key also ends it: a radio's hiss can stay loud in the pause)
                val silent = reported == null || energy < peak * 0.25
                if (silent) quiet++
                if (++unheard >= 8 || quiet >= 3) {
                    if (reported != null) { lastEnded = reported; lastPeak = peak; sinceEnd = 0; reported = null }
                }
                candidate = null; held = 0
                return null
            }
            quiet = 0; unheard = 0
            if (key == candidate) held++ else { candidate = key; held = 1 }
            if (key == reported) { if (energy > peak) peak = energy; return null }
            if (held < 2) return null
            // The room's echo of the key that has just ended (much weaker, within ~150 ms) is not a new key
            if (key == lastEnded && sinceEnd < ECHO_BLOCKS && energy < lastPeak * ECHO_SHARE) return null
            reported = key; peak = energy
            return key
        }
    }

    private const val N = 410
    private const val HOP = N / 2
    /** Row and column may differ by up to 12 dB (a cheap speaker, a room that swallows some notes). */
    private const val TWIST = 16.0
    /** Share of the block's sound that the two tones must carry (the rest: noise, echo of the last key). */
    private const val TONAL = 0.5
    /** An echo is under this share of the key's loudest block (−3 dB) and within this many blocks (~150 ms). */
    private const val ECHO_SHARE = 0.5
    private const val ECHO_BLOCKS = 12

    /** The key in one block, or null. [holding] is the key heard just before: it may go on with looser checks (a dip, an echo). */
    internal fun detect(x: ShortArray, holding: Char? = null): Char? {
        var energy = 0.0
        for (s in x) energy += s.toDouble() * s
        // Too quiet to be a key (below about -60 dBFS)
        if (energy / x.size < 1e3 * 1.07) return null
        // Each tone is looked for a little above and below too: the standard lets a sender be 1.5 % off pitch
        val rows = DoubleArray(4) { tone(x, ROWS[it]) }
        val cols = DoubleArray(4) { tone(x, COLS[it]) }
        val r = rows.indices.maxBy { rows[it] }
        val c = cols.indices.maxBy { cols[it] }
        val key = KEYS[r][c]
        val going = key == holding
        val over = if (going) 2.0 else 4.0
        // Each must stand out over the rest of its group (6 dB; 3 dB to go on)...
        for (k in 0 until 4) {
            if (k != r && rows[k] * over > rows[r]) return null
            if (k != c && cols[k] * over > cols[c]) return null
        }
        // ...be within 12 dB of each other (twist; 20 dB to go on)...
        val twist = if (going) 100.0 else TWIST
        if (rows[r] > cols[c] * twist || cols[c] > rows[r] * twist) return null
        // ...and carry most of the sound: Goertzel power of a pure tone is about N/2 × the mean square × N
        val tonal = (rows[r] + cols[c]) * 2.0 / N
        if (tonal < energy * (if (going) TONAL / 2 else TONAL)) return null
        return key
    }

    private fun tone(x: ShortArray, f: Double): Double = maxOf(goertzel(x, f), goertzel(x, f * 0.988), goertzel(x, f * 1.012))

    private fun goertzel(x: ShortArray, f: Double): Double {
        val w = 2 * cos(2 * PI * f / RATE)
        var s1 = 0.0
        var s2 = 0.0
        for (v in x) {
            val s0 = v + w * s1 - s2
            s2 = s1; s1 = s0
        }
        return s1 * s1 + s2 * s2 - w * s1 * s2
    }
}
