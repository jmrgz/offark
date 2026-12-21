package org.offark.app.sentinel

import android.util.Log
import java.io.OutputStream
import java.net.Inet4Address
import java.net.Inet6Address
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.NetworkInterface
import java.net.ServerSocket
import java.net.Socket
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Sentinel mode's only network code (KitNetworkIsolationTest.sentinelStaysOnTheLan): a TCP listener
 * that drops anyone not on the local network, and a client that connects only to literal private
 * IPv4 addresses from the guard's code (no names, no DNS, no URLs). Lines of text, signed by
 * [SignedChannel]; nothing goes beyond the Wi-Fi or hotspot.
 */
internal object SentinelLink {
    private const val TAG = "OffArkSentinel"
    private const val MAX_LINE = 4096
    private const val READ_TIMEOUT_MS = 20_000
    @Volatile private var server: ServerSocket? = null

    /** Wi-Fi, hotspot and wired interfaces; never mobile data (rmnet, ccmni…), whose 10.x is the carrier's network. */
    private val LAN_NAMES = listOf("ap", "swlan", "softap", "wlan", "eth")

    fun lanAddresses(): List<String> = runCatching {
        NetworkInterface.getNetworkInterfaces().toList()
            .filter { it.isUp && !it.isLoopback && LAN_NAMES.any { p -> it.name.startsWith(p) } }
            .flatMap { nif -> nif.inetAddresses.toList().filterIsInstance<Inet4Address>().map { nif.name to it.hostAddress.orEmpty() } }
            .filter { Pairing.isPrivateIpv4(it.second) }
            .sortedBy { (name, _) -> when { name.startsWith("ap") || name.startsWith("swlan") || name.startsWith("softap") -> 0; name.startsWith("wlan") -> 1; else -> 2 } }
            .map { it.second }
            .distinct()
    }.getOrDefault(emptyList())

    private fun isLocal(a: InetAddress?): Boolean = when (a) {
        is Inet4Address -> Pairing.isPrivateIpv4(a.hostAddress.orEmpty()) || a.isLoopbackAddress
        is Inet6Address -> a.isLinkLocalAddress || a.isLoopbackAddress || (a.address[0].toInt() and 0xfe) == 0xfc
        else -> false
    }

    @Synchronized
    fun listen(port: Int, onLink: (LineLink) -> Unit): Int {
        server?.let { return it.localPort }
        val ss = runCatching { ServerSocket().apply { reuseAddress = true; bind(InetSocketAddress(port)) } }
            .recoverCatching { ServerSocket().apply { bind(InetSocketAddress(0)) } }
            .getOrElse { Log.w(TAG, "listen failed", it); return -1 }
        server = ss
        Thread {
            while (!ss.isClosed) {
                val c = runCatching { ss.accept() }.getOrNull() ?: break
                // From the local network, arriving through the Wi-Fi or hotspot (not mobile data), or from this
                // same phone (loopback: the USB test bridge, `adb forward`; still needs the key)
                val fromHere = c.inetAddress?.isLoopbackAddress == true
                if (!isLocal(c.inetAddress) || (!fromHere && c.localAddress?.hostAddress !in lanAddresses())) { runCatching { c.close() }; continue }
                runCatching { c.tcpNoDelay = true; c.keepAlive = true }
                onLink(TcpLine(c))
            }
        }.apply { name = "sentinel-accept"; isDaemon = true; start() }
        return ss.localPort
    }

    @Synchronized
    fun stopListening() {
        runCatching { server?.close() }
        server = null
    }

    suspend fun connect(hosts: List<String>, port: Int): LineLink? = withContext(Dispatchers.IO) {
        for (h in hosts) {
            if (!Pairing.isAllowedHost(h)) continue
            val ip = h.split('.').map { it.toInt().toByte() }.toByteArray()
            val addr = InetAddress.getByAddress(ip)
            if (!isLocal(addr)) throw SecurityException("not a local address")
            val s = Socket()
            val ok = runCatching { s.connect(InetSocketAddress(addr, port), 3000); s.tcpNoDelay = true; s.keepAlive = true }.isSuccess
            if (ok) return@withContext TcpLine(s)
            runCatching { s.close() }
        }
        null
    }

    private class TcpLine(private val s: Socket) : LineLink {
        override val remote: String = s.inetAddress?.hostAddress.orEmpty()
        private val input = java.io.BufferedInputStream(s.getInputStream(), MAX_LINE)
        private val out: OutputStream = s.getOutputStream()

        init {
            // Both ends send something every 5 s: 20 s of silence is a dead link (or someone who connected and says
            // nothing). Without it a read could hang for ever, and a half-dead link took TCP ~15 min to notice.
            runCatching { s.soTimeout = READ_TIMEOUT_MS }
        }

        /** One line of at most [MAX_LINE] bytes, read before any signature check: a longer one closes the link. */
        override suspend fun readLine(): String? = withContext(Dispatchers.IO) {
            runCatching {
                val buf = java.io.ByteArrayOutputStream(256)
                while (true) {
                    val b = input.read()
                    if (b < 0) return@runCatching if (buf.size() > 0) buf.toString("UTF-8") else null
                    if (b == '\n'.code) break
                    if (buf.size() >= MAX_LINE) { close(); return@runCatching null }
                    buf.write(b)
                }
                buf.toString("UTF-8").removeSuffix("\r")
            }.getOrNull()
        }

        override suspend fun send(line: String): Boolean = withContext(Dispatchers.IO) {
            runCatching { synchronized(out) { out.write((line + "\n").encodeToByteArray()); out.flush() } }.isSuccess
        }

        override fun close() { runCatching { s.close() } }
    }
}
