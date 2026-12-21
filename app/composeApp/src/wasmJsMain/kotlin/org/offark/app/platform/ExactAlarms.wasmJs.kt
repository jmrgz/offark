package org.offark.app.platform

actual object ExactAlarms {
    actual fun allowed(): Boolean = false
    actual fun canAsk(): Boolean = false
    actual fun ask() {}
}
