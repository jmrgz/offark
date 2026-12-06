package org.offark.app.games.net

import android.content.Context
import android.net.wifi.WifiManager
import android.util.Log
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.Inet6Address
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.MulticastSocket
import java.net.NetworkInterface
import java.util.concurrent.ConcurrentHashMap
import org.offark.app.platform.AndroidPlatform
import org.offark.app.rns.RnsWifiRules

/**
 * Games between phones on the same Wi-Fi or hotspot (GameNet). Same network policy as Reticulum's
 * AutoInterface (KitNetworkIsolationTest.gamesStayLocal): only IPv6 link-local addresses and a link-scope
 * multicast group; never DNS, a global address or TCP. Nothing leaves the local network.
 */
actual object GameLink {
    private const val TAG = "OffArkGames"
    private val WIFI_NAMES = listOf("wlan", "swlan", "ap", "softap")

    actual val supported: Boolean = true

    @Volatile private var running = false
    private var sockets = emptyList<DatagramSocket>()
    private var threads = emptyList<Thread>()
    private var lock: WifiManager.MulticastLock? = null
    private var iface: NetworkInterface? = null
    private var own = ""
    private val addresses = ConcurrentHashMap<String, Inet6Address>()

    @Synchronized
    actual fun start(onPacket: (String, ByteArray) -> Unit): Boolean {
        if (running) return true
        val (nif, ownAddr) = findInterface() ?: return false
        iface = nif
        own = RnsWifiRules.ipv6Text(ownAddr.address)
        return runCatching {
            lock = (AndroidPlatform.appContext.applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager)
                ?.createMulticastLock("offark-games")?.apply { setReferenceCounted(false); acquire() }
            val group = InetAddress.getByAddress(GameNetRules.MULTICAST_GROUP)
            val mc = MulticastSocket(null as java.net.SocketAddress?).apply {
                reuseAddress = true; bind(InetSocketAddress(GameNetRules.MULTICAST_PORT))
                networkInterface = nif; joinGroup(InetSocketAddress(group, 0), nif)
            }
            val uni = DatagramSocket(null as java.net.SocketAddress?).apply { reuseAddress = true; bind(InetSocketAddress(GameNetRules.UNICAST_PORT)) }
            sockets = listOf(mc, uni)
            running = true
            threads = listOf(receiver("games-mc", mc, onPacket), receiver("games-uni", uni, onPacket))
            true
        }.getOrElse { Log.w(TAG, "start failed", it); stop(); false }
    }

    @Synchronized
    actual fun stop() {
        running = false
        sockets.forEach { runCatching { it.close() } }
        sockets = emptyList()
        threads.forEach { it.interrupt() }
        threads = emptyList()
        runCatching { lock?.release() }
        lock = null
        addresses.clear()
    }

    actual fun multicast(data: ByteArray) {
        val s = sockets.getOrNull(0) ?: return
        // Both link-scope groups: Wi-Fi drivers/APs often drop our own ff12 group; ff02::1 always gets through.
        for (dest in listOf(GameNetRules.MULTICAST_GROUP, GameNetRules.ALL_NODES)) runCatching {
            s.send(DatagramPacket(data, data.size, InetSocketAddress(InetAddress.getByAddress(dest), GameNetRules.MULTICAST_PORT)))
        }
    }

    actual fun send(to: String, data: ByteArray) {
        val s = sockets.getOrNull(1) ?: return
        val a = addresses[to] ?: return
        runCatching { s.send(DatagramPacket(data, data.size, InetSocketAddress(a, GameNetRules.UNICAST_PORT))) }
    }

    private fun receiver(name: String, s: DatagramSocket, onPacket: (String, ByteArray) -> Unit): Thread = Thread {
        val buf = ByteArray(GameNetRules.MAX_PACKET)
        try {
            while (running) {
                val dp = DatagramPacket(buf, buf.size)
                s.receive(dp)
                val src = dp.address as? Inet6Address ?: continue
                if (!RnsWifiRules.isLinkLocal(src.address)) continue
                val text = RnsWifiRules.ipv6Text(src.address)
                if (text == own) continue // our own multicast echo
                addresses.getOrPut(text) { Inet6Address.getByAddress(null, src.address, iface) }
                onPacket(text, buf.copyOf(dp.length))
            }
        } catch (_: InterruptedException) {
        } catch (e: Exception) { if (running) Log.w(TAG, "$name stopped", e) }
    }.apply { this.name = name; isDaemon = true; start() }

    private fun findInterface(): Pair<NetworkInterface, Inet6Address>? = runCatching {
        NetworkInterface.getNetworkInterfaces().toList()
            .filter { it.isUp && !it.isLoopback && it.supportsMulticast() && WIFI_NAMES.any { p -> it.name.startsWith(p) } }
            .sortedBy { WIFI_NAMES.indexOfFirst { p -> it.name.startsWith(p) } }
            .firstNotNullOfOrNull { nif ->
                nif.inetAddresses.toList().filterIsInstance<Inet6Address>().firstOrNull { RnsWifiRules.isLinkLocal(it.address) }?.let { nif to it }
            }
    }.getOrNull()
}
