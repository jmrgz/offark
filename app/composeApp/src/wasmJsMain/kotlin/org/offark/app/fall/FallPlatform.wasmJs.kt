package org.offark.app.fall

actual object FallPlatform {
    actual val supported: Boolean = false
    actual fun start() {}
    actual fun stop() {}
    actual fun alarmEnded() {}
    actual fun test() {}
}
