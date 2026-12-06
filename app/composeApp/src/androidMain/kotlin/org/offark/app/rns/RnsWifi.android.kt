package org.offark.app.rns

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
import org.offark.app.messages.LxIdentity

/**
 * Reticulum's AutoInterface on Android (rules in [RnsWifiRules]): finds Sideband / MeshChat / other
 * OffArk on the same Wi-Fi or hotspot and exchanges Reticulum packets with them.
 *
 * Network policy (KitNetworkIsolationTest): only IPv6 **link-local** addresses and the link-scope
 * multicast group; never DNS, never a global address, never TCP. Nothing leaves the local network.
 */
class RnsWifi(
    private val ctx: Context,
    identity: LxIdentity,
    private val onEvents: (RnsNode, List<RnsNode.Event>) -> Unit,
) {
    val node = RnsNode(identity, RnsBridge.displayName(), System::currentTimeMillis)

    private class Peer(val address: Inet6Address, @Volatile var lastHeard: Long, @Volatile var lastReverse: Long = 0)

    private val peers = ConcurrentHashMap<String, Peer>()
    @Volatile private var running = false
    private var threads = emptyList<Thread>()
    private var sockets = emptyList<DatagramSocket>()
    private var lock: WifiManager.MulticastLock? = null
    private var iface: NetworkInterface? = null
    private var ownText = ""

    /** True if a Wi-Fi interface with a link-local address was found and the sockets are open. */
    fun start(): Boolean {
        if (running) return true
        val (nif, own) = findInterface() ?: return false
        iface = nif
        ownText = RnsWifiRules.ipv6Text(own.address)
        return runCatching {
            lock = (ctx.applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager)
                ?.createMulticastLock("offark-rns")?.apply { setReferenceCounted(false); acquire() }
            val group = InetAddress.getByAddress(RnsWifiRules.multicastGroup())
            val discovery = MulticastSocket(null as java.net.SocketAddress?).apply {
                reuseAddress = true; bind(InetSocketAddress(RnsWifiRules.DISCOVERY_PORT))
                networkInterface = nif; joinGroup(InetSocketAddress(group, 0), nif)
            }
            val unicast = DatagramSocket(null as java.net.SocketAddress?).apply { reuseAddress = true; bind(InetSocketAddress(RnsWifiRules.UNICAST_DISCOVERY_PORT)) }
            val data = DatagramSocket(null as java.net.SocketAddress?).apply { reuseAddress = true; bind(InetSocketAddress(RnsWifiRules.DATA_PORT)) }
            sockets = listOf(discovery, unicast, data)
            running = true
            val token = RnsWifiRules.token(ownText)
            threads = listOf(
                loop("rns-disc") { discoveryReceive(discovery) },
                loop("rns-udisc") { discoveryReceive(unicast) },
                loop("rns-data") { dataReceive(data) },
                loop("rns-jobs") {
                    var lastAnnounce = 0L
                    while (running) {
                        val now = System.currentTimeMillis()
                        discovery.send(DatagramPacket(token, token.size, InetSocketAddress(group, RnsWifiRules.DISCOVERY_PORT)))
                        peers.entries.removeIf { now - it.value.lastHeard > RnsWifiRules.PEERING_TIMEOUT_MS }
                        for (p in peers.values) if (now - p.lastReverse > RnsWifiRules.REVERSE_PEERING_MS) {
                            p.lastReverse = now
                            unicast.send(DatagramPacket(token, token.size, InetSocketAddress(p.address, RnsWifiRules.UNICAST_DISCOVERY_PORT)))
                        }
                        if (peers.isNotEmpty() && now - lastAnnounce > ANNOUNCE_EVERY_MS) { lastAnnounce = now; broadcast(synchronized(node) { node.announce() }) }
                        val out = synchronized(node) { node.expire(PEER_FORGET_MS); RnsBridge.outgoing(node, now) }
                        out.forEach(::broadcast)
                        Thread.sleep(RnsWifiRules.ANNOUNCE_INTERVAL_MS)
                    }
                },
            )
            true
        }.getOrElse { Log.w(TAG, "start failed", it); stop(); false }
    }

    fun stop() {
        running = false
        sockets.forEach { runCatching { it.close() } }
        sockets = emptyList()
        threads.forEach { it.interrupt() }
        threads = emptyList()
        runCatching { lock?.release() }
        lock = null
        peers.clear()
    }

    /** Sends a Reticulum packet to every peer on the Wi-Fi. */
    fun broadcast(raw: ByteArray) {
        val data = sockets.getOrNull(2) ?: return
        for (p in peers.values) runCatching { data.send(DatagramPacket(raw, raw.size, InetSocketAddress(p.address, RnsWifiRules.DATA_PORT))) }
    }

    private fun discoveryReceive(s: DatagramSocket) {
        val buf = ByteArray(1024)
        while (running) {
            val dp = DatagramPacket(buf, buf.size)
            s.receive(dp)
            val src = dp.address as? Inet6Address ?: continue
            if (!RnsWifiRules.isLinkLocal(src.address)) continue
            val text = RnsWifiRules.ipv6Text(src.address)
            if (text == ownText) continue // our own multicast echo
            if (!RnsWifiRules.tokenValid(buf.copyOf(dp.length), text)) continue
            val now = System.currentTimeMillis()
            val known = peers[text]
            if (known != null) known.lastHeard = now
            else {
                peers[text] = Peer(Inet6Address.getByAddress(null, src.address, iface), now)
                // A new neighbour: tell it who we are right away.
                broadcast(synchronized(node) { node.announce() })
            }
        }
    }

    private fun dataReceive(s: DatagramSocket) {
        val buf = ByteArray(RnsWifiRules.HW_MTU + 64)
        while (running) {
            val dp = DatagramPacket(buf, buf.size)
            s.receive(dp)
            val src = dp.address as? Inet6Address ?: continue
            if (!RnsWifiRules.isLinkLocal(src.address)) continue
            peers[RnsWifiRules.ipv6Text(src.address)]?.lastHeard = System.currentTimeMillis()
            val (events, replies) = synchronized(node) { node.receive(buf.copyOf(dp.length)) }
            replies.forEach(::broadcast)
            if (events.isNotEmpty()) onEvents(node, events)
        }
    }

    private fun loop(name: String, body: () -> Unit): Thread = Thread {
        try { body() } catch (_: InterruptedException) {
        } catch (e: Exception) { if (running) Log.w(TAG, "$name stopped", e) }
    }.apply { this.name = name; isDaemon = true; start() }

    /** The Wi-Fi (or hotspot) interface and its link-local address. */
    private fun findInterface(): Pair<NetworkInterface, Inet6Address>? = runCatching {
        NetworkInterface.getNetworkInterfaces().toList()
            .filter { it.isUp && !it.isLoopback && it.supportsMulticast() && WIFI_NAMES.any { p -> it.name.startsWith(p) } }
            .sortedBy { WIFI_NAMES.indexOfFirst { p -> it.name.startsWith(p) } }
            .firstNotNullOfOrNull { nif ->
                nif.inetAddresses.toList().filterIsInstance<Inet6Address>().firstOrNull { RnsWifiRules.isLinkLocal(it.address) }?.let { nif to it }
            }
    }.getOrNull()

    val peerCount: Int get() = peers.size

    companion object {
        private const val TAG = "OffArkRns"
        private val WIFI_NAMES = listOf("wlan", "swlan", "ap", "softap")
        private const val ANNOUNCE_EVERY_MS = 5 * 60_000L
        private const val PEER_FORGET_MS = 30 * 60_000L
    }
}
