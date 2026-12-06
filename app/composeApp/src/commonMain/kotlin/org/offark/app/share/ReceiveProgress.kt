package org.offark.app.share

/**
 * "Recibir de otro móvil" in the background (F36): what the ongoing notification shows and how a
 * round of downloads ended, worked out from [ReceiveStatus] alone (no Android, unit-tested).
 */
object ReceiveProgress {

    /** "File [index] of [count] · [doneBytes] of [totalBytes]"; [current] is the item arriving now. */
    data class Summary(
        val index: Int,
        val count: Int,
        val doneBytes: Long,
        val totalBytes: Long,
        val current: ShareItem?,
        val done: Int,
        val failed: Int,
    ) {
        /** 0..1000 for a notification progress bar. */
        val permille: Int get() = if (totalBytes <= 0) 0 else (doneBytes.coerceAtMost(totalBytes) * 1000 / totalBytes).toInt()
    }

    enum class Outcome {
        /** Still downloading. */
        RUNNING,
        /** Nothing was asked in this round. */
        NONE,
        /** Everything asked arrived. */
        DONE,
        /** At least one item failed (some may have arrived). */
        FAILED,
        /** Stopped by the user (or by Android) before the end: partial files are kept. */
        STOPPED,
    }

    /** The items of the current round, in the order they are downloaded. */
    fun batchItems(s: ReceiveStatus): List<ShareItem> {
        val byId = s.offer.associateBy { it.id }
        return s.batch.mapNotNull { byId[it] }
    }

    fun summary(s: ReceiveStatus): Summary {
        val items = batchItems(s)
        var done = 0
        var failed = 0
        var bytes = 0L
        var current: ShareItem? = null
        var currentIndex = 0
        for ((n, i) in items.withIndex()) {
            val st = s.items[i.id]
            when (st?.status) {
                ReceiveItemStatus.DONE -> { done++; bytes += i.size }
                ReceiveItemStatus.FAILED -> failed++
                else -> bytes += (st?.doneBytes ?: 0L).coerceIn(0L, i.size)
            }
            if (current == null && (st?.status == ReceiveItemStatus.DOWNLOADING || st?.status == ReceiveItemStatus.VERIFYING)) {
                current = i; currentIndex = n + 1
            }
        }
        val index = if (current != null) currentIndex else (done + failed).coerceAtMost(items.size)
        return Summary(index, items.size, bytes, items.sumOf { it.size }, current, done, failed)
    }

    fun outcome(s: ReceiveStatus): Outcome {
        if (s.running) return Outcome.RUNNING
        val items = batchItems(s)
        if (items.isEmpty()) return Outcome.NONE
        val states = items.map { s.items[it.id]?.status }
        return when {
            states.any { it == ReceiveItemStatus.FAILED } -> Outcome.FAILED
            states.all { it == ReceiveItemStatus.DONE } -> Outcome.DONE
            else -> Outcome.STOPPED
        }
    }

    /**
     * After an item fails with [error], whether the rest of the round should wait (paused, resumable)
     * instead of being tried: when the connection is gone (retries already used up), the next items
     * would only fail the same way after another minute each.
     */
    fun stopsTheRest(error: ReceiveError?): Boolean = error == ReceiveError.CUT
}

/**
 * Waits between attempts when the Wi-Fi drops for a moment: [baseMs], then double each time up to
 * [maxMs]. It gives up after [maxTries] attempts in a row that brought no new bytes; an attempt that
 * did bring bytes starts the count again (a long transfer on a flaky Wi-Fi keeps going).
 */
class RetryBackoff(private val baseMs: Long, private val maxMs: Long, private val maxTries: Int) {
    private var tries = 0

    /** After a failed attempt: how long to wait before the next one, or null to give up. */
    fun next(progressed: Boolean): Long? {
        if (progressed) tries = 0
        tries++
        if (tries >= maxTries) return null
        var d = baseMs
        repeat(tries - 1) { d = (d * 2).coerceAtMost(maxMs) }
        return d.coerceAtMost(maxMs)
    }
}
