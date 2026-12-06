package org.offark.app.zim

import org.offark.app.data.DriveStatus

/*
 * Automatic resume of library index builds (F44 phase C). The user's consent ("Preparar", with or
 * without "Solo mientras el móvil se carga") is saved as a pending build until it finishes, the user
 * pauses it, or the library is removed. Whenever the app starts, the charger is plugged in, the phone
 * restarts or Android lets a background job run, the pending builds are looked at again with these
 * rules. Everything here is pure (no Android, no clock): the tests use it directly.
 */
object ZimTextResume {
    /** Don't start (or continue) on battery below this unless charging. */
    const val MIN_BATTERY = 20
    /** A build that runs on battery stops below this (a little lower than [MIN_BATTERY], so it does not flap). */
    const val STOP_BATTERY = 15
    /** After Android's daily dataSync time is used up (Android 15+), no foreground service from the background for this long. */
    const val QUOTA_WINDOW_MS = 24L * 60 * 60 * 1000
    /** Waiting for the USB drive: look again this often (plugging it in also wakes the check). */
    const val DRIVE_RECHECK_MS = 60L * 60 * 1000
    /** Waiting for the battery to recover. */
    const val BATTERY_RECHECK_MS = 30L * 60 * 1000

    /** A build the user asked for, saved so that it survives the app being closed or the phone restarting. */
    data class Pending(
        val bookId: String,
        val chargingOnly: Boolean,
        val title: String = "",
        /** Where the library was when asked ("saf:zim/x.zim", "file:/…"): shown on the Mi kit card while the drive is away. */
        val locationKey: String = "",
        /** Last known progress (0..1), for the card while the library is not open. */
        val progress: Float = 0f,
    )

    enum class Presence { PRESENT, DRIVE_MISSING, REMOVED }
    enum class Wait { CHARGER, BATTERY, DRIVE }

    sealed interface Decision {
        data object Run : Decision
        data class Later(val wait: Wait) : Decision
        /** The library is gone: forget the pending build. */
        data object Forget : Decision
    }

    /**
     * Is the library still there? Found → present. Not found while the USB drive can't be read
     * (unplugged, permission lost, still loading…) → wait for it. Not found while the drive is readable,
     * or there is no drive at all → the library was removed.
     */
    fun presence(found: Boolean, drive: DriveStatus): Presence = when {
        found -> Presence.PRESENT
        drive == DriveStatus.READY || drive == DriveStatus.NOT_CONFIGURED || drive == DriveStatus.DEMO -> Presence.REMOVED
        else -> Presence.DRIVE_MISSING
    }

    /** Can [p] run now? [battery] is 0..100, or -1 when unknown (then it is not a reason to wait). */
    fun decide(p: Pending, presence: Presence, charging: Boolean, battery: Int): Decision = when {
        presence == Presence.REMOVED -> Decision.Forget
        presence == Presence.DRIVE_MISSING -> Decision.Later(Wait.DRIVE)
        p.chargingOnly && !charging -> Decision.Later(Wait.CHARGER)
        !charging && battery in 0 until MIN_BATTERY -> Decision.Later(Wait.BATTERY)
        else -> Decision.Run
    }

    /** While building: stop (keeping it pending) when the charger goes or the battery runs low. Null = carry on. */
    fun stopReason(chargingOnly: Boolean, charging: Boolean, battery: Int): Wait? = when {
        chargingOnly && !charging -> Wait.CHARGER
        !charging && battery in 0 until STOP_BATTERY -> Wait.BATTERY
        else -> null
    }

    /**
     * May the dataSync foreground service be started right now?
     *  - The app is on screen: always (and Android resets the daily dataSync time then).
     *  - Android 15+ daily time used up in the last 24 h: no, until the app is opened again.
     *  - Before Android 12: yes, from anywhere.
     *  - Just after boot / app update: yes before Android 15; Android 15 forbids dataSync from BOOT_COMPLETED.
     *  - Otherwise in the background on 12+: only if the user turned battery optimisation off for OffArk.
     */
    fun foregroundAllowed(appVisible: Boolean, fromBoot: Boolean, sdk: Int, batteryExempt: Boolean, quotaUsed: Boolean): Boolean = when {
        appVisible -> true
        quotaUsed -> false
        sdk < 31 -> true
        fromBoot -> sdk < 35
        else -> batteryExempt
    }

    /** True if the daily time ran out at [quotaAt] (ms, 0 = never) and that was less than 24 h before [now]. */
    fun quotaUsed(quotaAt: Long, now: Long): Boolean = quotaAt > 0 && now - quotaAt in 0 until QUOTA_WINDOW_MS

    /**
     * The background job that continues pending builds when the app is not on screen (Android JobScheduler).
     * [requiresCharging]: every pending build is "only while charging". Otherwise [batteryNotLow].
     * [delayMs]: wait before even looking (nothing can run yet: only the drive or the battery is missing).
     */
    data class JobPlan(val requiresCharging: Boolean, val batteryNotLow: Boolean, val delayMs: Long)

    /** Null when nothing is pending (cancel the job). [decisions] are those of [pending], same order. */
    fun plan(pending: List<Pending>, decisions: List<Decision>): JobPlan? {
        val live = pending.indices.filter { decisions.getOrNull(it) != Decision.Forget }
        if (live.isEmpty()) return null
        val charging = live.all { pending[it].chargingOnly }
        val waits = live.map { decisions.getOrNull(it) }
        val delay = when {
            waits.any { it == null || it == Decision.Run || it == Decision.Later(Wait.CHARGER) } -> 0L
            waits.any { it == Decision.Later(Wait.BATTERY) } -> BATTERY_RECHECK_MS
            else -> DRIVE_RECHECK_MS
        }
        return JobPlan(requiresCharging = charging, batteryNotLow = !charging, delayMs = delay)
    }

    // ------------------------------------------------------------------ saved form (one line per build)
    fun encode(list: List<Pending>): String = list.joinToString("\n") { p ->
        listOf(
            clean(p.bookId), if (p.chargingOnly) "1" else "0", ((p.progress.coerceIn(0f, 1f) * 1000).toInt()).toString(),
            clean(p.locationKey), clean(p.title),
        ).joinToString("\t")
    }

    fun decode(text: String?): List<Pending> {
        if (text.isNullOrBlank()) return emptyList()
        val out = ArrayList<Pending>()
        for (line in text.split('\n')) {
            val f = line.split('\t')
            if (f.size < 2 || f[0].isBlank() || f[1] !in setOf("0", "1")) continue
            if (out.any { it.bookId == f[0] }) continue
            out += Pending(
                bookId = f[0], chargingOnly = f[1] == "1",
                progress = ((f.getOrNull(2)?.toIntOrNull() ?: 0).coerceIn(0, 1000)) / 1000f,
                locationKey = f.getOrNull(3).orEmpty(),
                title = f.getOrNull(4).orEmpty(),
            )
        }
        return out
    }

    private fun clean(s: String) = s.replace('\t', ' ').replace('\n', ' ').replace('\r', ' ')

    /** Adds or replaces the build of the same library. */
    fun upsert(list: List<Pending>, p: Pending): List<Pending> = list.filterNot { it.bookId == p.bookId } + p
    fun remove(list: List<Pending>, bookId: String): List<Pending> = list.filterNot { it.bookId == bookId }
}
