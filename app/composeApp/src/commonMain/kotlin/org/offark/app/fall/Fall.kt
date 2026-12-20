package org.offark.app.fall

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import org.offark.app.platform.KeyValueStore
import kotlin.math.sqrt

/**
 * F48 «Detector de caídas»: for someone alone, hurt or elderly. The phone (in a pocket or on the belt) watches the
 * accelerometer for a fall (free fall, a hard hit, then no movement) and, if chosen, for no movement at all for a
 * while. Then it rings and asks «¿Estás bien?»; with no answer in [FallSettings.countdownS] seconds it sends an SOS
 * with the position to the chosen contacts by the phone-to-phone network.
 */
@Serializable
data class FallSettings(
    val falls: Boolean = true,
    /** Minutes without moving that raise the alarm; 0 = off. */
    val stillMin: Int = 0,
    val contacts: List<String> = emptyList(),
    val withPosition: Boolean = true,
    val countdownS: Int = 60,
) {
    companion object {
        val STILL_OPTIONS = listOf(0, 15, 30, 60, 120, 240)
        val COUNTDOWNS = listOf(30, 60, 120)
    }
}

enum class FallReason { FALL, STILL, TEST }

data class FallAlarm(val reason: FallReason, val at: Long, val deadline: Long, val sent: Int? = null)

object FallStore {
    private const val KEY = "fall.settings"
    private const val KEY_ON = "fall.on"
    private val json = Json { ignoreUnknownKeys = true }

    var settings by mutableStateOf(load()); private set
    /** The watch is on (the service runs). */
    var on by mutableStateOf(KeyValueStore.get(KEY_ON) == "1"); private set
    /** An alarm counting down, or the last one sent. */
    var alarm by mutableStateOf<FallAlarm?>(null)

    private fun load(): FallSettings = runCatching { KeyValueStore.get(KEY)?.let { json.decodeFromString(FallSettings.serializer(), it) } }.getOrNull() ?: FallSettings()

    fun save(s: FallSettings) { KeyValueStore.put(KEY, json.encodeToString(FallSettings.serializer(), s)); settings = s }

    fun turn(v: Boolean) {
        KeyValueStore.put(KEY_ON, if (v) "1" else null); on = v
        if (v) FallPlatform.start() else { alarm = null; FallPlatform.stop() }
    }

    /** «Estoy bien». */
    fun imFine() { alarm = null; FallPlatform.alarmEnded() }
}

/**
 * The detection itself, fed with accelerometer samples (m/s², with gravity). Pure, so it is tested off the phone.
 * Fall: at least [FREE_FALL_MS] below [FREE_FALL] (falling), then within [IMPACT_WINDOW_MS] a hit above [IMPACT],
 * then [AFTER_MS] almost without moving (lying on the floor). Still: no movement above [MOVE] for [stillMs].
 */
class FallDetector(var fallsOn: Boolean = true, var stillMs: Long = 0) {
    enum class Event { FALL, STILL }

    private var freeSince = -1L
    private var armedUntil = -1L
    private var impactAt = -1L
    private var afterSamples = 0
    private var afterMoving = 0
    private var lastMoveAt = -1L
    private var stillFired = false
    private var gAvg = G

    fun reset(now: Long) {
        freeSince = -1; armedUntil = -1; impactAt = -1; afterSamples = 0; afterMoving = 0
        lastMoveAt = now; stillFired = false
    }

    fun feed(t: Long, x: Float, y: Float, z: Float): Event? {
        val a = sqrt((x * x + y * y + z * z).toDouble())
        if (lastMoveAt < 0) lastMoveAt = t
        gAvg = gAvg * 0.98 + a * 0.02
        // Movement (for "still" and for after the hit)
        val moving = kotlin.math.abs(a - gAvg) > MOVE
        if (moving) { lastMoveAt = t; stillFired = false }
        if (stillMs > 0 && !stillFired && t - lastMoveAt >= stillMs) { stillFired = true; return Event.STILL }
        if (!fallsOn) return null

        if (impactAt >= 0) {
            if (t - impactAt < SETTLE_MS) return null // the bounces right after the hit do not count
            afterSamples++
            if (kotlin.math.abs(a - G) > AFTER_MOVE) afterMoving++
            if (t - impactAt >= SETTLE_MS + AFTER_MS) {
                val lying = afterSamples > 0 && afterMoving.toDouble() / afterSamples < 0.15
                impactAt = -1; afterSamples = 0; afterMoving = 0
                if (lying) return Event.FALL
            }
            return null
        }
        if (a < FREE_FALL) {
            if (freeSince < 0) freeSince = t
            if (t - freeSince >= FREE_FALL_MS) armedUntil = t + IMPACT_WINDOW_MS
        } else freeSince = -1
        if (armedUntil >= 0 && t <= armedUntil && a > IMPACT) {
            armedUntil = -1; impactAt = t; afterSamples = 0; afterMoving = 0
        } else if (armedUntil >= 0 && t > armedUntil) armedUntil = -1
        return null
    }

    companion object {
        const val G = 9.81
        const val FREE_FALL = 4.0
        const val FREE_FALL_MS = 60L
        const val IMPACT = 24.0
        const val IMPACT_WINDOW_MS = 1_000L
        const val SETTLE_MS = 1_500L
        const val AFTER_MS = 4_000L
        const val AFTER_MOVE = 2.5
        const val MOVE = 0.8
    }
}

expect object FallPlatform {
    val supported: Boolean
    fun start()
    fun stop()
    /** Silences the alarm (after «Estoy bien» or once the SOS went out). */
    fun alarmEnded()
    /** Rings now without a fall, to see and hear it (nothing is sent). */
    fun test()
}
