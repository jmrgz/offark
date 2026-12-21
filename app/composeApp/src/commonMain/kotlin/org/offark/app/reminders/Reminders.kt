package org.offark.app.reminders

import org.offark.app.platform.KeyValueStore
import org.offark.app.platform.nowMillis
import org.offark.app.platform.todayEpochDay
import org.offark.app.platform.utcOffsetMillis
import org.offark.app.tools.LogEntry
import org.offark.app.tools.RunningTimer
import org.offark.app.tools.ToolsData

/**
 * Notifications for the tools that only warned inside the app: a timer that ends, the next dose of a medicine and
 * food or medicines of the pantry that are about to expire. One alarm is planned for the earliest thing due (exact
 * if the user allowed it, otherwise Android may delay it in deep sleep); when it rings, everything due since the last
 * check is notified and the next one planned. Pantry: the expiry days only (no names) are kept unencrypted
 * for this; the notice says how many and the names are seen in the app.
 */
object Reminders {
    private const val KEY_LAST = "reminders.last"
    private const val KEY_PANTRY = "reminders.pantry"
    private const val KEY_PANTRY_DAY = "reminders.pantryDay"
    /** Pantry notices at this local hour. */
    const val PANTRY_HOUR = 10

    sealed interface Notice {
        data class TimerDone(val label: String) : Notice
        data class Dose(val name: String) : Notice
        data class Pantry(val soon: Int, val expired: Int) : Notice
    }

    /** Next dose time of each medicine with an interval (its latest entry). */
    fun nextDoses(meds: List<LogEntry>): List<Pair<String, Long>> =
        meds.groupBy { it.name.lowercase() }.values.mapNotNull { list ->
            val last = list.maxBy { it.timeMillis }
            last.intervalH?.let { last.name to last.timeMillis + (it * 3_600_000).toLong() }
        }

    /** The local [PANTRY_HOUR] of epoch day [day], in epoch ms. */
    fun pantryMoment(day: Long): Long {
        val guess = day * 86_400_000L + PANTRY_HOUR * 3_600_000L
        return guess - utcOffsetMillis(guess)
    }

    /** Pure: what is due in (last, now]. */
    fun due(last: Long, now: Long, timers: List<RunningTimer>, meds: List<LogEntry>, expiries: List<Long>, pantryDay: Long?, today: Long, pantryTime: Long): List<Notice> {
        val out = mutableListOf<Notice>()
        timers.filter { it.endMillis in (last + 1)..now }.forEach { out += Notice.TimerDone(it.label) }
        nextDoses(meds).filter { it.second in (last + 1)..now }.forEach { out += Notice.Dose(it.first) }
        if (expiries.isNotEmpty() && (pantryDay == null || pantryDay < today) && now >= pantryTime) {
            // New since the last pantry notice (yesterday, or earlier if the phone was off): entering the 30-day
            // window, or expiring. Counting only "exactly today" lost the days the alarm did not ring.
            val since = (pantryDay ?: (today - 1)).coerceIn(today - 60, today - 1)
            val soon = org.offark.app.tools.Pantry.SOON_DAYS
            val entering = expiries.count { it in (since + soon + 1)..(today + soon) }
            val expiring = expiries.count { it in (since + 1)..today }
            if (entering + expiring > 0) out += Notice.Pantry(entering, expiring)
        }
        return out
    }

    /** Pure: the earliest moment after [now] when something will be due. */
    fun nextAt(now: Long, timers: List<RunningTimer>, meds: List<LogEntry>, expiries: List<Long>, today: Long, pantryToday: Long, pantryTomorrow: Long, pantryDoneToday: Boolean): Long? {
        val c = mutableListOf<Long>()
        timers.map { it.endMillis }.filter { it > now }.minOrNull()?.let { c += it }
        nextDoses(meds).map { it.second }.filter { it > now }.minOrNull()?.let { c += it }
        if (expiries.any { it >= today }) c += if (!pantryDoneToday && pantryToday > now) pantryToday else pantryTomorrow
        return c.minOrNull()
    }

    fun setPantryExpiries(days: List<Long>) {
        KeyValueStore.put(KEY_PANTRY, days.sorted().joinToString(",").ifEmpty { null })
        sync()
    }

    private fun expiries(): List<Long> = KeyValueStore.get(KEY_PANTRY)?.split(',')?.mapNotNull { it.toLongOrNull() } ?: emptyList()

    /** Plans the next alarm (call after any change of timers, doses or pantry). */
    fun sync() {
        val now = nowMillis()
        if (KeyValueStore.get(KEY_LAST) == null) KeyValueStore.put(KEY_LAST, now.toString())
        val today = todayEpochDay()
        val doneToday = KeyValueStore.get(KEY_PANTRY_DAY)?.toLongOrNull() == today
        RemindersPlatform.schedule(nextAt(now, ToolsData.timers.toList(), ToolsData.medications.toList(), expiries(), today, pantryMoment(today), pantryMoment(today + 1), doneToday))
    }

    /** Called when the alarm rings: what to notify now. Plans the next one. */
    fun fire(): List<Notice> {
        val now = nowMillis()
        // Never in the future: if the clock went back, a "last" ahead of now would hide everything until then
        val last = (KeyValueStore.get(KEY_LAST)?.toLongOrNull() ?: now).coerceAtMost(now)
        val today = todayEpochDay()
        val pantryDay = KeyValueStore.get(KEY_PANTRY_DAY)?.toLongOrNull()?.takeIf { it <= today }
        val pantryTime = pantryMoment(today)
        val out = due(last, now, ToolsData.timers.toList(), ToolsData.medications.toList(), expiries(), pantryDay, today, pantryTime)
        KeyValueStore.put(KEY_LAST, now.toString())
        if (now >= pantryTime) KeyValueStore.put(KEY_PANTRY_DAY, today.toString())
        sync()
        return out
    }
}

expect object RemindersPlatform {
    /** One alarm at [at] (epoch ms), replacing the previous one; null cancels it. */
    fun schedule(at: Long?)
}
