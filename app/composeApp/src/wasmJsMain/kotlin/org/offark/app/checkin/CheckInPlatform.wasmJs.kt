package org.offark.app.checkin

actual object CheckInPlatform {
    actual val supported: Boolean = false
    actual fun schedule(c: CheckIn?) {}
}
