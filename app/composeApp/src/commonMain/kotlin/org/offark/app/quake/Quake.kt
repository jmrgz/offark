package org.offark.app.quake

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import org.offark.app.platform.KeyValueStore
import kotlin.math.abs
import kotlin.math.sqrt

/**
 * F53 «Sismógrafo» (experimental): with the phone lying on something firm, the accelerometer feels shaking (an
 * earthquake, a heavy vehicle, an explosion far away) and the barometer a sudden jump of pressure (a blast wave, the
 * shelter door opening). Each one goes to a log with its time. Only while the tool is open (screen on).
 */
@Serializable
data class QuakeEvent(val at: Long, val kind: String, val value: Double, val seconds: Double = 0.0) {
    companion object { const val SHAKE = "shake"; const val PRESSURE = "pressure" }
}

object QuakeLog {
    private const val KEY = "quake.log"
    private const val MAX = 100
    private val json = Json { ignoreUnknownKeys = true }
    var events by mutableStateOf(load()); private set

    private fun load(): List<QuakeEvent> = runCatching { json.decodeFromString(ListSerializer(QuakeEvent.serializer()), KeyValueStore.get(KEY) ?: "[]") }.getOrDefault(emptyList())

    fun add(e: QuakeEvent) { events = (listOf(e) + events).take(MAX); KeyValueStore.put(KEY, json.encodeToString(ListSerializer(QuakeEvent.serializer()), events)) }
    fun clear() { events = emptyList(); KeyValueStore.put(KEY, null) }
}

/**
 * Shaking from |a| samples: removes gravity with a slow average, keeps the RMS of the rest over ~0.3 s and compares it
 * with the quiet level learnt while nothing happens. A shake is ≥ [minSeconds] above max([floor], noise × [factor]).
 */
class ShakeDetector(var factor: Double = 5.0, val floor: Double = 0.04, val minSeconds: Double = 2.0) {
    private var mean = Double.NaN
    private var rms2 = 0.0
    private var noise = 0.02
    private var since = -1L
    private var peak = 0.0
    var level = 0.0; private set

    data class Shake(val startedAt: Long, val seconds: Double, val peak: Double)

    /** Returns a finished shake when it ends. */
    fun feed(t: Long, a: Double): Shake? {
        if (mean.isNaN()) mean = a
        mean += (a - mean) * 0.01
        val d = a - mean
        rms2 += (d * d - rms2) * 0.15
        level = sqrt(rms2)
        val threshold = maxOf(floor, noise * factor)
        if (level > threshold) {
            if (since < 0) { since = t; peak = 0.0 }
            peak = maxOf(peak, abs(d))
            return null
        }
        noise += (level - noise) * 0.002 // learns only while quiet
        if (since >= 0) {
            val s = (t - since) / 1000.0
            val start = since
            since = -1
            if (s >= minSeconds) return Shake(start, s, peak)
        }
        return null
    }
}

/** A sudden pressure change: the reading now against the median of the previous [windowMs], beyond [jumpHpa]. */
class PressureJump(var jumpHpa: Double = 0.3, private val windowMs: Long = 10_000) {
    private val samples = ArrayDeque<Pair<Long, Double>>()
    private var quietUntil = 0L

    fun feed(t: Long, hPa: Double): Double? {
        while (samples.isNotEmpty() && t - samples.first().first > windowMs) samples.removeFirst()
        val ref = if (samples.size >= 10) samples.map { it.second }.sorted()[samples.size / 2] else null
        samples.addLast(t to hPa)
        if (ref == null || t < quietUntil) return null
        val delta = hPa - ref
        if (abs(delta) < jumpHpa) return null
        quietUntil = t + windowMs // one event per jump
        samples.clear()
        return delta
    }
}
