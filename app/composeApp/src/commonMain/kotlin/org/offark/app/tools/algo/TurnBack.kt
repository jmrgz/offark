package org.offark.app.tools.algo

/**
 * When to turn back to be home before dark (idea from Trail Sense, MIT; own code): the way back takes about as long
 * as the way out, so turn at the middle between leaving and the deadline (sunset or last light) less a margin.
 */
object TurnBack {
    /** The time to turn back, or null when there is no time to go out at all ([deadline] - [marginMs] <= [start]). */
    fun at(start: Long, deadline: Long, marginMs: Long): Long? {
        val end = deadline - marginMs
        if (end <= start) return null
        return start + (end - start) / 2
    }
}
