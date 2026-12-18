package org.offark.app.tools.algo

import kotlin.math.ln

/**
 * F66: reads Morse sent with a light (a torch, a window, the other phone's "SOS" tool) from the brightness of
 * a spot over time. Works at any speed: the length of a unit is learnt from the signal itself.
 *
 * Feed it [add] (time in ms, brightness 0..255) about 15-30 times a second. It decides on/off against the
 * recent darkest and brightest values, keeps the runs and decodes them again each time ([text], [code]).
 */
class MorseReader(
    /** Below this difference between dark and bright there is no signal (just noise or a still scene). */
    private val minContrast: Double = 30.0,
    /** Runs shorter than this are flicker, not a dot (one camera frame at 30 fps is 33 ms). */
    private val minRunMs: Long = 45,
    /** Brightness memory for the threshold. */
    private val windowMs: Long = 8_000,
) {
    private data class Sample(val t: Long, val v: Double)
    private val samples = ArrayDeque<Sample>()
    /** (on, ms) closed runs, oldest first; the open run is [runOn] since [runStart]. */
    private val runs = ArrayList<Pair<Boolean, Long>>()
    private var runOn: Boolean? = null
    private var runStart = 0L
    private var lastT = 0L
    /** The contrast the kept runs were read with. */
    private var runsContrast = 0.0

    /** True while the light is seen on (for the screen). */
    var on = false; private set
    /** True while bright and dark differ enough to read anything. */
    var signal = false; private set

    fun reset() { samples.clear(); runs.clear(); runOn = null; on = false; signal = false; runsContrast = 0.0 }

    fun add(t: Long, v: Double) {
        lastT = t
        samples.addLast(Sample(t, v))
        while (samples.isNotEmpty() && samples.first().t < t - windowMs) samples.removeFirst()
        // The darkest and brightest of the last seconds: the first flash counts at once
        val lo = samples.minOf { it.v }
        val hi = samples.maxOf { it.v }
        signal = hi - lo >= minContrast
        // A light far brighter than anything before: what was read until now was noise
        if (signal && hi - lo > runsContrast * 2.5) { runs.clear(); runOn = null }
        if (runs.isEmpty()) runsContrast = hi - lo
        // Hysteresis: once on, it must fall below 40 % to switch off; once off, rise above 60 % to switch on
        val now = if (!signal) false else if (on) v > lo + (hi - lo) * 0.4 else v > lo + (hi - lo) * 0.6
        on = now
        when (val r = runOn) {
            null -> { runOn = now; runStart = t }
            else -> if (r != now) {
                val ms = t - runStart
                if (ms < minRunMs && runs.isNotEmpty()) {
                    // A flicker: give it back to the run before, as if it had never changed
                    val (pOn, pMs) = runs.removeAt(runs.lastIndex)
                    runOn = pOn; runStart = t - (pMs + ms)
                    if (pOn != now) { runs.add(pOn to (t - runStart)); runOn = now; runStart = t }
                } else {
                    runs.add(r to ms); runOn = now; runStart = t
                }
                if (runs.size > MAX_RUNS) runs.subList(0, runs.size - MAX_RUNS).clear()
            }
        }
    }

    /** Dots and dashes read so far: letters split by spaces, words by " / " (like [Morse.toCode]). */
    val code: String get() = decodeRuns(currentRuns()).first

    /** The text read so far; unknown letters are '?'. */
    val text: String get() = decodeRuns(currentRuns()).second

    /** The closed runs plus the open one (a long dark at the end counts as the end of a word). */
    private fun currentRuns(): List<Pair<Boolean, Long>> {
        val r = runOn ?: return runs.toList()
        return runs + (r to (lastT - runStart))
    }

    companion object {
        const val MAX_RUNS = 2_000

        private val REVERSE: Map<String, Char> by lazy {
            ('A'..'Z').plus('Ñ').plus('0'..'9').plus(listOf('.', ',', '?', '/', '-', '=', '+', '@', '!', '(', ')', ':'))
                .associateBy { Morse.toCode(it.toString()) }.filterKeys { it.isNotEmpty() }
        }

        fun letter(code: String): String = when (code) {
            Morse.SOS_CODE -> "SOS"
            else -> REVERSE[code]?.toString() ?: "?"
        }

        /** The length of one unit in ms, from the runs; null if there is too little to tell. */
        fun unitOf(runs: List<Pair<Boolean, Long>>): Double? {
            val marks = runs.filter { it.first }.map { it.second.toDouble() }
            if (marks.isEmpty()) return null
            val (shortC, longC) = twoGroups(marks)
            if (longC != null && longC.average() / shortC.average() >= 2.0) {
                // Dots are 1 unit, dashes 3: both groups tell the unit
                return (shortC.sum() + longC.sum() / 3) / (shortC.size + longC.size)
            }
            // Only one kind of mark: the gaps inside letters (1 unit) say whether they are dots or dashes
            val gaps = runs.drop(1).filter { !it.first }.map { it.second.toDouble() }
            val m = marks.average()
            val g = if (gaps.isEmpty()) null else twoGroups(gaps).first.average()
            return if (g != null && m / g >= 2.0) m / 3 else m
        }

        /** Splits [xs] in a short and a long group (2-means on the logarithms); the long one is null if all are alike. */
        private fun twoGroups(xs: List<Double>): Pair<List<Double>, List<Double>?> {
            val logs = xs.map { ln(it.coerceAtLeast(1.0)) }
            var a = logs.min(); var b = logs.max()
            if (b - a < ln(1.6)) return xs to null
            repeat(12) {
                val cut = (a + b) / 2
                val s = logs.filter { it < cut }; val l = logs.filter { it >= cut }
                if (s.isEmpty() || l.isEmpty()) return xs to null
                a = s.average(); b = l.average()
            }
            val cut = (a + b) / 2
            val s = xs.filter { ln(it.coerceAtLeast(1.0)) < cut }; val l = xs.filter { ln(it.coerceAtLeast(1.0)) >= cut }
            return s to l
        }

        /** (code, text) for [runs]. Dark at the start is skipped; the open dark at the end ends the letter or word. */
        fun decodeRuns(runs: List<Pair<Boolean, Long>>): Pair<String, String> {
            val rs = runs.dropWhile { !it.first }
            val unit = unitOf(rs) ?: return "" to ""
            val code = StringBuilder(); val text = StringBuilder()
            val letter = StringBuilder()
            fun endLetter() {
                if (letter.isEmpty()) return
                if (code.isNotEmpty() && !code.endsWith("/ ")) code.append(' ')
                code.append(letter); text.append(letter(letter.toString())); letter.clear()
            }
            fun endWord() {
                endLetter()
                if (text.isNotEmpty() && !text.endsWith(" ")) { text.append(' '); code.append(" /") ; code.append(' ') }
            }
            for ((isOn, ms) in rs) {
                val u = ms / unit
                if (isOn) letter.append(if (u < 2.0) '.' else '-')
                else when {
                    u < 2.0 -> {}
                    u < 5.0 -> endLetter()
                    else -> endWord()
                }
            }
            endLetter()
            return code.toString().trimEnd(' ', '/').trimEnd() to text.toString().trimEnd()
        }
    }
}

/**
 * The brightness of the light to read in a small grey picture ([w] x [h], one byte a pixel): the brightest
 * 2x2 block in the middle third, so a far torch that fills a few pixels still counts.
 */
object MorseSpot {
    fun level(pixels: ByteArray, w: Int, h: Int): Double {
        if (w < 2 || h < 2 || pixels.size < w * h) return 0.0
        var best = 0
        for (y in h / 3 until (2 * h / 3).coerceAtMost(h - 1)) for (x in w / 3 until (2 * w / 3).coerceAtMost(w - 1)) {
            val s = (pixels[y * w + x].toInt() and 0xFF) + (pixels[y * w + x + 1].toInt() and 0xFF) +
                (pixels[(y + 1) * w + x].toInt() and 0xFF) + (pixels[(y + 1) * w + x + 1].toInt() and 0xFF)
            if (s > best) best = s
        }
        return best / 4.0
    }
}
