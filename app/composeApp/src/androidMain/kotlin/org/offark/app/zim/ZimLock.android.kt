package org.offark.app.zim

internal actual inline fun <T> zimLocked(lock: Any, block: () -> T): T = synchronized(lock, block)
