package org.offark.app.games.net

/** The browser cannot open local sockets: games between phones are Android only. */
actual object GameLink {
    actual val supported: Boolean = false
    actual fun start(onPacket: (String, ByteArray) -> Unit): Boolean = false
    actual fun stop() {}
    actual fun multicast(data: ByteArray) {}
    actual fun send(to: String, data: ByteArray) {}
}
