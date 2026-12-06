package org.offark.app.games.net

/**
 * Raw datagrams between phones on the same Wi-Fi or hotspot, for games (GameNet on top).
 * Android: IPv6 link-local only, like Reticulum's AutoInterface (KitNetworkIsolationTest): never
 * internet, never DNS. Elsewhere: not supported.
 */
expect object GameLink {
    val supported: Boolean

    /**
     * Opens the sockets; [onPacket] gets (sender address, bytes) on a background thread.
     * False if there is no Wi-Fi or hotspot with a link-local address.
     */
    fun start(onPacket: (String, ByteArray) -> Unit): Boolean

    fun stop()

    /** To every phone listening (the games' link-scope multicast group). */
    fun multicast(data: ByteArray)

    /** To one phone, by the address [start] reported. */
    fun send(to: String, data: ByteArray)
}
