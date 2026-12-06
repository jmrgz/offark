package org.offark.app.rns

import org.offark.app.messages.LxIdentity
import org.offark.app.messages.LxReadResult
import org.offark.app.messages.Lxmf
import java.io.File
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.net.SocketTimeoutException
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/**
 * Interop with the official Reticulum + LXMF (Python) over UDP on localhost. Skipped unless
 * OFFARK_RNS_PYTHON points to a Python with `rns` and `lxmf` installed (tools/rns/README.md).
 * Checks: their announce verifies here and ours there; their opportunistic message decrypts here
 * and we prove it; our message decrypts there and they prove it.
 */
class RnsInteropTest {
    @Test
    fun talksToReferenceLxmf() {
        val python = System.getenv("OFFARK_RNS_PYTHON") ?: return
        val script = generateSequence(File("").absoluteFile) { it.parentFile }.map { File(it, "tools/rns/interop_peer.py") }.first { it.exists() }
        val cfg = File(System.getProperty("java.io.tmpdir"), "offark-rns-" + System.nanoTime())
        val ours = 47243
        val theirs = 47242
        val proc = ProcessBuilder(python, script.path, cfg.path, theirs.toString(), ours.toString())
            .redirectErrorStream(true).also { it.environment()["PEER_SECONDS"] = "45" }.start()
        val lines = java.util.Collections.synchronizedList(ArrayList<String>())
        Thread { proc.inputStream.bufferedReader().forEachLine { lines += it; println("py> $it") } }.apply { isDaemon = true }.start()
        val me = LxIdentity.generate()
        val node = RnsNode(me, "OffArk test") { System.currentTimeMillis() }
        val sock = DatagramSocket(ours, InetAddress.getLoopbackAddress()).apply { soTimeout = 500 }
        val there = InetAddress.getLoopbackAddress()
        fun send(b: ByteArray) = sock.send(DatagramPacket(b, b.size, there, theirs))
        var heard: RnsNode.Peer? = null
        var gotText: String? = null
        var gotDirect: String? = null
        var delivered = false
        var sentOurs = false
        val buf = ByteArray(2048)
        try {
            val end = System.currentTimeMillis() + 40_000
            var lastAnnounce = 0L
            while (System.currentTimeMillis() < end) {
                if (System.currentTimeMillis() - lastAnnounce > 3000) { send(node.announce()); lastAnnounce = System.currentTimeMillis() }
                val dp = DatagramPacket(buf, buf.size)
                try { sock.receive(dp) } catch (_: SocketTimeoutException) { continue }
                val (events, out) = node.receive(buf.copyOf(dp.length))
                out.forEach(::send)
                for (e in events) when (e) {
                    is RnsNode.Event.PeerHeard -> if (e.peer.name == "PyPeer") heard = e.peer
                    is RnsNode.Event.Message -> {
                        val r = Lxmf.read(e.paper, me) { src -> heard?.takeIf { it.address.contentEquals(src) }?.publicKey }
                        gotText = (r as? LxReadResult.Mine)?.message?.content
                    }
                    is RnsNode.Event.PackedMessage -> gotDirect = Lxmf.unpack(e.packed) { null }.content
                    is RnsNode.Event.Delivered -> delivered = true
                }
                val peer = heard
                if (peer != null && !sentOurs) {
                    val packed = Lxmf.pack(me, peer.address, System.currentTimeMillis() / 1000.0, "hola desde OffArk")
                    val raw = node.send(Lxmf.paper(packed, peer.publicKey), "t1")
                    assertNotNull(raw); send(raw); sentOurs = true
                }
                if (gotText != null && gotDirect != null && lines.any { it == "PROVED_DIRECT" } && delivered && lines.any { it == "RECEIVED:hola desde OffArk" } && lines.any { it == "PROVED" }) break
            }
        } finally {
            sock.close(); proc.destroy(); cfg.deleteRecursively()
        }
        assertEquals("PyPeer", heard?.name, "their announce")
        assertTrue(lines.any { it.startsWith("ANNOUNCE:") && it.endsWith(":OffArk test") }, "our announce, as seen by RNS")
        assertEquals("hola desde python", gotText, "their opportunistic message")
        assertTrue(lines.any { it == "PROVED" }, "they got our proof of their message")
        assertTrue(lines.any { it == "RECEIVED:hola desde OffArk" }, "our message, read by LXMF")
        assertTrue(delivered, "their proof of our message")
        assertEquals("directo desde python", gotDirect, "their DIRECT message, over a link")
        assertTrue(lines.any { it == "PROVED_DIRECT" }, "they got our proof of the link packet")
    }
}
