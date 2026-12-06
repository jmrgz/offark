package org.offark.app.zim

/** The browser preview is single-threaded. */
internal actual inline fun <T> zimLocked(lock: Any, block: () -> T): T = block()
