package org.offark.app.reminders

import org.offark.app.checkin.CheckInPlatform
import org.offark.app.checkin.CheckInStore
import org.offark.app.fall.FallPlatform
import org.offark.app.fall.FallStore
import org.offark.app.shifts.ShiftsPlatform
import org.offark.app.shifts.ShiftsStore

/**
 * Puts back everything that warns with the app closed: alarms of timers, doses and pantry, the "if I don't come back"
 * check-in, guard shifts and the fall detector. A reboot clears the alarms, and a force stop (or a phone that does
 * not let the app start by itself, as Xiaomi without "Autostart") leaves them gone until the app is opened again:
 * so this runs after a reboot or an update, and again every time the app opens. Each step is idempotent.
 */
object Watchers {
    fun restore() {
        runCatching { Reminders.sync() }
        runCatching { CheckInStore.reload(); CheckInStore.current?.let { if (!it.sent) CheckInPlatform.schedule(it) } }
        runCatching { ShiftsStore.reload(); ShiftsPlatform.schedule(ShiftsStore.roster) }
        runCatching { if (FallStore.on) FallPlatform.start() }
    }
}
