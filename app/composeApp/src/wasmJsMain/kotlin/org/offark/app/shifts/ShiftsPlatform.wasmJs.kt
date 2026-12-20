package org.offark.app.shifts

actual object ShiftsPlatform {
    actual val supported: Boolean = false
    actual fun schedule(r: Roster) {}
}
