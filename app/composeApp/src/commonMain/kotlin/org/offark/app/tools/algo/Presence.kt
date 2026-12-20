package org.offark.app.tools.algo

/**
 * F52: how many Bluetooth devices are around, and whether new ones turn up. Only numbers: the radio addresses are
 * replaced by a hash with a salt made for this session and kept in memory only, never saved or shown.
 *
 * The first [baselineMs] count as "already here". After that, an address never seen before is "new". Phones
 * change their address every few minutes, so a "new" one can be a device that was already around: the screen
 * says so; a new one with a strong signal is the useful hint (something came close).
 */
class Presence(private val salt: Long, val baselineMs: Long = 120_000L) {
    private class Dev(val first: Long, var last: Long, var rssi: Double, val arrived: Boolean)

    private val devs = HashMap<Long, Dev>()
    private var start = -1L
    /** Devices seen per minute, oldest first (at most [HISTORY_MIN]). */
    private val perMinute = ArrayDeque<Int>()
    private var minuteStart = -1L
    private val minuteSet = HashSet<Long>()

    data class Arrival(val at: Long, val near: Boolean)
    private val arrivals = ArrayList<Arrival>()

    data class Snapshot(
        /** Heard in the last minute. */
        val now: Int,
        /** Of those, with a strong signal (a few metres, through at most a wall). */
        val near: Int,
        /** First heard in the last 5 minutes, after the first [baselineMs]. */
        val newRecent: Int,
        val nearNewRecent: Int,
        /** Different addresses since the start. */
        val total: Int,
        val learning: Boolean,
        /** Milliseconds of learning left (0 once done). */
        val learnLeftMs: Long,
        val perMinute: List<Int>,
    )

    fun key(address: String): Long {
        var h = salt xor -0x3c5a2b1d7e4f6a09L
        for (c in address) { h = (h xor c.code.toLong()) * 0x100000001B3L; h = h xor (h ushr 29) }
        return h
    }

    /** One sighting; returns the arrival if this is a device not seen before, after the learning time. */
    fun seen(address: String, rssi: Int, now: Long): Arrival? {
        if (start < 0) { start = now; minuteStart = now }
        roll(now)
        val k = key(address)
        minuteSet += k
        val d = devs[k]
        if (d != null) {
            d.last = now
            d.rssi = d.rssi * 0.7 + rssi * 0.3
            return null
        }
        val arrived = now - start >= baselineMs
        devs[k] = Dev(now, now, rssi.toDouble(), arrived)
        if (!arrived) return null
        return Arrival(now, rssi >= NEAR_DBM).also { arrivals += it; if (arrivals.size > 500) arrivals.removeAt(0) }
    }

    fun snapshot(now: Long): Snapshot {
        if (start >= 0) roll(now)
        val active = devs.values.filter { now - it.last <= ACTIVE_MS }
        val recent = arrivals.filter { now - it.at <= RECENT_MS }
        return Snapshot(
            now = active.size,
            near = active.count { it.rssi >= NEAR_DBM },
            newRecent = recent.size,
            nearNewRecent = recent.count { it.near },
            total = devs.size,
            learning = start < 0 || now - start < baselineMs,
            learnLeftMs = if (start < 0) baselineMs else (baselineMs - (now - start)).coerceAtLeast(0),
            perMinute = perMinute.toList() + minuteSet.size,
        )
    }

    private fun roll(now: Long) {
        while (now - minuteStart >= 60_000L) {
            perMinute.addLast(minuteSet.size)
            minuteSet.clear()
            if (perMinute.size > HISTORY_MIN) perMinute.removeFirst()
            minuteStart += 60_000L
        }
    }

    companion object {
        const val NEAR_DBM = -65
        const val ACTIVE_MS = 60_000L
        const val RECENT_MS = 5 * 60_000L
        const val HISTORY_MIN = 59
    }
}
