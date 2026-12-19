package org.offark.app.sentinel

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** F46 C: crying detected, other sounds not; the live sound's codec. */
class BabyMonitorTest {
    private val rate = 16_000
    private val rnd = Random(7)

    /** [seconds] of sound in 100 ms pieces: [voice] gives the sample at time t (s), plus a little room noise. */
    private fun sound(seconds: Double, voice: (Double) -> Double): List<ShortArray> {
        val n = (seconds * rate).toInt()
        val all = DoubleArray(n) { i -> voice(i.toDouble() / rate) + rnd.nextDouble(-60.0, 60.0) }
        return all.toList().chunked(1600).filter { it.size == 1600 }.map { c -> ShortArray(1600) { c[it].coerceIn(-32767.0, 32767.0).toInt().toShort() } }
    }

    /** Four harmonics of a voice whose phase (in turns) at t is [turns]. */
    private fun voiced(turns: Double, amp: Double) =
        amp * (sin(2 * PI * turns) + 0.6 * sin(4 * PI * turns) + 0.35 * sin(6 * PI * turns) + 0.2 * sin(8 * PI * turns))

    private fun harmonic(f0: Double, amp: Double, t: Double) = voiced(f0 * t, amp)

    /** A pitch of [f0] wavering by [by] Hz [rate] times a second: its phase is the integral of the frequency. */
    private fun wavering(f0: Double, by: Double, rate: Double, amp: Double, t: Double) =
        voiced(f0 * t - by / (2 * PI * rate) * cos(2 * PI * rate * t), amp)

    /** A baby's cry: ~450 Hz wavering, in bursts of 1 s with 0.4 s breaths. */
    private fun cry(t: Double): Double {
        val inBurst = (t % 1.4) < 1.0
        return if (inBurst) wavering(450.0, 60.0, 3.0, 3000.0, t) else 0.0
    }

    /** Fires? Quiet room first (warm-up), then the sound. */
    private fun fires(seconds: Double, voice: (Double) -> Double): Boolean {
        val d = CryDetector()
        var now = 0L
        sound(4.0) { 0.0 }.forEach { d.feed(it, now); now += 100 }
        return sound(seconds, voice).any { val f = d.feed(it, now); now += 100; f }
    }

    @Test
    fun cryingFires() {
        assertTrue(fires(6.0, ::cry))
        // Also a lower, steadier cry at 330 Hz
        assertTrue(fires(6.0) { t -> harmonic(330.0, 2500.0, t) })
    }

    @Test
    fun otherSoundsDoNot() {
        // A man talking, ~120 Hz, in syllables
        assertFalse(fires(8.0) { t -> if ((t % 0.3) < 0.2) wavering(120.0, 20.0, 2.0, 4000.0, t) else 0.0 }, "adult speech")
        // A woman talking, ~210 Hz
        assertFalse(fires(8.0) { t -> if ((t % 0.3) < 0.2) harmonic(210.0, 4000.0, t) else 0.0 }, "woman speech")
        // Loud noise (a fan, rain, a car)
        assertFalse(fires(8.0) { rnd.nextDouble(-6000.0, 6000.0) }, "noise")
        // A short beep: high and voiced, but half a second
        assertFalse(fires(6.0) { t -> if (t < 0.5) harmonic(500.0, 4000.0, t) else 0.0 }, "a beep")
    }

    @Test
    fun restsAfterFiring() {
        val d = CryDetector()
        var now = 0L
        sound(4.0) { 0.0 }.forEach { d.feed(it, now); now += 100 }
        val times = mutableListOf<Long>()
        sound(20.0, ::cry).forEach { if (d.feed(it, now)) times += now; now += 100 }
        assertEquals(1, times.size, "one alarm, then 30 s of rest")
    }

    @Test
    fun muLawRoundTrip() {
        for (s in listOf(0, 1, -1, 100, -100, 1000, -5000, 20000, -32768, 32767)) {
            val back = LiveAudio.unmulaw(LiveAudio.mulaw(s))
            assertTrue(abs(back - s.coerceIn(-32635, 32635)) <= maxOf(8, abs(s) / 16), "$s -> $back")
        }
        val piece = ShortArray(1600) { (8000 * sin(2 * PI * 440 * it / rate)).toInt().toShort() }
        val bytes = LiveAudio.encode(piece)
        assertEquals(800, bytes.size)
        val out = LiveAudio.decode(bytes)
        assertTrue(LiveAudio.peak(out) in 0.2..0.3)
        assertEquals(-96.0, levelOf(ShortArray(1600)))
    }
}
