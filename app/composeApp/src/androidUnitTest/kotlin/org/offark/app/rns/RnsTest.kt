package org.offark.app.rns

import org.offark.app.messages.LxIdentity
import org.offark.app.messages.LxReadResult
import org.offark.app.messages.Lxmf
import org.offark.app.messages.hexToBytes
import org.offark.app.messages.toHex
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Reticulum wire format without the network (vectors from Python's RNS 1.6 / inet_ntop). */
class RnsTest {
    private var clock = 1_795_000_000_000L
    private fun node(name: String) = RnsNode(LxIdentity.generate(), name) { clock }

    @Test
    fun ipv6TextMatchesInetNtop() {
        mapOf(
            "fe800000000000000000000000000001" to "fe80::1",
            "fe800000000000000a0027fffe4e66a1" to "fe80::a00:27ff:fe4e:66a1",
            "fe800000000000010000000000000001" to "fe80:0:0:1::1",
            "fe800000000000000001000000000001" to "fe80::1:0:0:1",
            "fe80000000000000abcd000000000000" to "fe80::abcd:0:0:0",
        ).forEach { (hex, text) -> assertEquals(text, RnsWifiRules.ipv6Text(hexToBytes(hex)!!)) }
        assertEquals("97b25576749ea936", RnsWifiRules.token("fe80::1").toHex().take(16))
        assertEquals("ff120000d70bfb1c16e45e39485e31e1", RnsWifiRules.multicastGroup().toHex())
        assertTrue(RnsWifiRules.tokenValid(RnsWifiRules.token("fe80::1"), "fe80::1"))
        assertFalse(RnsWifiRules.tokenValid(RnsWifiRules.token("fe80::1"), "fe80::2"))
        assertTrue(RnsWifiRules.isLinkLocal(hexToBytes("fe800000000000000000000000000001")!!))
        assertFalse(RnsWifiRules.isLinkLocal(hexToBytes("20010db8000000000000000000000001")!!))
    }

    @Test
    fun announcesVerifyAndCarryTheName() {
        val a = node("Ana"); val b = node("Luis")
        val (ev, _) = b.receive(a.announce())
        val heard = assertIs<RnsNode.Event.PeerHeard>(ev.single())
        assertEquals("Ana", heard.peer.name)
        assertContentEquals(a.address, heard.peer.address)
        assertContentEquals(a.me.publicKey, heard.peer.publicKey)
        // the same announce twice is a duplicate; a forged one is dropped
        assertTrue(b.receive(a.announce()).first.single().let { it is RnsNode.Event.PeerHeard && !it.isNew })
        val forged = a.announce().also { it[it.size - 1] = (it[it.size - 1].toInt() xor 1).toByte() }
        assertTrue(b.receive(forged).first.isEmpty())
        assertEquals("Ana", RnsLxmf.displayName("Ana".encodeToByteArray())) // legacy plain-text app data
        assertNull(RnsLxmf.displayName(null))
    }

    @Test
    fun messageProofAndDelivery() {
        val a = node("Ana"); val b = node("Luis")
        a.receive(b.announce())
        val packed = Lxmf.pack(a.me, b.address, 1.0, "¿Estás bien?")
        val raw = assertNotNull(a.send(Lxmf.paper(packed, b.me.publicKey), "m1"))
        assertTrue(raw.size <= Rns.MTU)
        val (events, replies) = b.receive(raw)
        val msg = assertIs<RnsNode.Event.Message>(events.single())
        val read = Lxmf.read(msg.paper, b.me) { a.me.publicKey }
        assertEquals("¿Estás bien?", (read as LxReadResult.Mine).message.content)
        assertEquals(true, read.message.signatureValid)
        // the proof goes back and marks it delivered; a second copy of the packet is ignored
        val (back, _) = a.receive(replies.single())
        assertEquals(RnsNode.Event.Delivered("m1"), back.single())
        assertTrue(b.receive(raw).first.isEmpty())
        // the hash ignores hops (a forwarded copy proves the same packet)
        val p = RnsPacket.decode(raw)!!
        assertContentEquals(p.hash, RnsPacket(p.headerType, p.contextFlag, p.transportType, p.destinationType, p.packetType, 3, null, p.destination, p.context, p.data).hash)
    }

    @Test
    fun limitsAndPathRequests() {
        val a = node("Ana"); val b = node("Luis")
        // unknown recipient, or too big for one packet: not sent (a link would be needed)
        assertNull(a.send(Lxmf.paper(Lxmf.pack(a.me, b.address, 1.0, "hola"), b.me.publicKey), "x"))
        a.receive(b.announce())
        assertNull(a.send(Lxmf.paper(Lxmf.pack(a.me, b.address, 1.0, "x".repeat(600)), b.me.publicKey), "big"))
        // a path request for b is answered with b's announce (context PATH_RESPONSE)
        val req = RnsPacket.data(Rns.PATH_REQUEST, b.address + ByteArray(16), Rns.PLAIN).encode()
        val answer = RnsPacket.decode(b.receive(req).second.single())!!
        assertEquals(Rns.ANNOUNCE, answer.packetType); assertEquals(Rns.CTX_PATH_RESPONSE, answer.context)
        assertNotNull(RnsAnnounce.parse(answer))
        // peers expire
        clock += 60_000; a.expire(30_000); assertTrue(a.peers().isEmpty())
    }
}
