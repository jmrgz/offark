package org.offark.app.sentinel

import kotlin.math.abs
import kotlin.math.log10
import kotlin.math.sqrt

/** Sound level of a microphone piece in dBFS: its loudest 20 ms slice (a clap is not diluted in the average). */
fun levelOf(piece: ShortArray, slice: Int = 320): Double {
    var rms = 0.0
    for (start in piece.indices step slice) {
        var sum = 0.0
        val end = minOf(start + slice, piece.size)
        for (i in start until end) sum += piece[i].toDouble() * piece[i]
        rms = maxOf(rms, sqrt(sum / (end - start)))
    }
    return if (rms < 1.0) -96.0 else 20 * log10(rms / 32768.0)
}

/**
 * F46 C: a baby crying, from 100 ms microphone pieces at 16 kHz. A cry is loud, voiced (periodic) and high: its
 * fundamental is ~300-800 Hz, above an adult's voice (85-255 Hz). One piece counts when it stands over the
 * background and its autocorrelation has a clear peak in that range; it fires when [NEED] of the last [WINDOW]
 * pieces count (1.5 s of crying in 4 s), then rests [COOLDOWN_MS]. Nothing is kept but the background level.
 */
class CryDetector {
    var background: Double? = null
        private set
    private val recent = ArrayDeque<Boolean>()
    private var quietUntil = 0L
    private var pieces = 0
    /** Whether it sounded like crying in the last half second (for the screen: one piece flickers too fast to read). */
    var last = false
        private set

    /** True when it fires. */
    fun feed(piece: ShortArray, nowMs: Long): Boolean {
        pieces++
        val level = levelOf(piece)
        val bg = background ?: level.also { background = it }
        // The background follows quiet, slowly; it barely moves while it is loud
        background = bg + (if (level < bg) 0.2 else 0.01) * (level - bg)
        recent.addLast(level > maxOf(bg + OVER_DB, FLOOR_DB) && pitched(piece))
        if (recent.size > WINDOW) recent.removeFirst()
        last = recent.takeLast(5).any { it }
        if (pieces < WARMUP || nowMs < quietUntil || recent.count { it } < NEED) return false
        quietUntil = nowMs + COOLDOWN_MS
        recent.clear()
        return true
    }

    companion object {
        const val RATE = 16_000
        const val WINDOW = 40
        const val NEED = 15
        const val OVER_DB = 12.0
        const val FLOOR_DB = -55.0
        const val WARMUP = 20
        const val COOLDOWN_MS = 30_000L
        const val MIN_HZ = 300
        const val MAX_HZ = 800
        /** Normalised autocorrelation for "voiced": a clean cry is ~0.8, noise ~0.1, speech at 120 Hz has no peak up here. */
        const val VOICED = 0.55

        /** A clear periodic peak with a period between [MAX_HZ] and [MIN_HZ], in some 40 ms of the piece. */
        fun pitched(piece: ShortArray): Boolean {
            val n = 640
            if (piece.size < n + RATE / MIN_HZ) return false
            val minLag = RATE / MAX_HZ
            val maxLag = RATE / MIN_HZ
            // Two windows (start and middle): a cry wavers, one of them is enough
            for (start in intArrayOf(0, (piece.size - n - maxLag) / 2)) {
                var e0 = 0.0
                for (i in start until start + n) e0 += piece[i].toDouble() * piece[i]
                if (e0 <= 0.0) continue
                var best = 0.0
                var bestLag = 0
                for (lag in minLag..maxLag) {
                    var c = 0.0
                    var e1 = 0.0
                    for (i in start until start + n) {
                        val b = piece[i + lag].toDouble()
                        c += piece[i] * b
                        e1 += b * b
                    }
                    val r = if (e1 <= 0.0) 0.0 else c / sqrt(e0 * e1)
                    if (r > best) { best = r; bestLag = lag }
                }
                // The peak must not sit on the range's edge (a lower voice's period climbing out of it)
                if (best >= VOICED && bestLag in (minLag + 1) until maxLag && !lowerVoice(piece, start, n, bestLag, best)) return true
            }
            return false
        }

        /**
         * An adult's voice can also correlate at half or a third of its period (inside the cry range); then its own
         * period, 2 or 3 times [lag] and at 85-255 Hz, correlates clearly better. A cry's double period does not.
         */
        private fun lowerVoice(piece: ShortArray, start: Int, n: Int, lag: Int, best: Double): Boolean {
            for (k in 2..3) {
                val l = lag * k
                if (l <= RATE / MIN_HZ) continue // still a cry's own period range: fine
                if (start + n + l > piece.size) return false
                var c = 0.0; var e0 = 0.0; var e1 = 0.0
                for (i in start until start + n) { val a = piece[i].toDouble(); val b = piece[i + l].toDouble(); c += a * b; e0 += a * a; e1 += b * b }
                // As good at a period of a 85-255 Hz voice: an adult speaking, not a baby
                if (e0 > 0 && e1 > 0 && c / sqrt(e0 * e1) > best + 0.1 && RATE / l in 85..255) return true
            }
            return false
        }
    }
}

/**
 * F46 C: live sound from the sentinel to the guard: 8 kHz, 8-bit mu-law (64 kbit/s, a telephone's), from the
 * 16 kHz microphone. Sealed with the pairing key like the photos ([PhotoChunks.seal]) before it travels.
 */
object LiveAudio {
    const val RATE = 8_000

    /** 16 kHz -> 8 kHz (the mean of each pair: a crude low-pass, enough for a voice) -> mu-law. */
    fun encode(piece16k: ShortArray): ByteArray = ByteArray(piece16k.size / 2) { i ->
        mulaw(((piece16k[2 * i].toInt() + piece16k[2 * i + 1]) / 2))
    }

    fun decode(bytes: ByteArray): ShortArray = ShortArray(bytes.size) { unmulaw(bytes[it]).toShort() }

    private const val BIAS = 0x84
    private const val CLIP = 32635

    fun mulaw(sample: Int): Byte {
        var s = sample
        val sign = if (s < 0) { s = -s; 0x80 } else 0
        if (s > CLIP) s = CLIP
        s += BIAS
        var exp = 7
        var mask = 0x4000
        while (exp > 0 && s and mask == 0) { exp--; mask = mask shr 1 }
        val mant = (s shr (exp + 3)) and 0x0F
        return (sign or (exp shl 4) or mant).inv().toByte()
    }

    fun unmulaw(b: Byte): Int {
        val u = b.toInt().inv() and 0xFF
        val exp = (u shr 4) and 0x07
        val mant = u and 0x0F
        val s = (((mant shl 3) + BIAS) shl exp) - BIAS
        return if (u and 0x80 != 0) -s else s
    }

    /** Peak of a piece, 0..1, for the listener's meter. */
    fun peak(samples: ShortArray): Double = (samples.maxOfOrNull { abs(it.toInt()) } ?: 0) / 32768.0
}
