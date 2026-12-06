package org.offark.app.rns

import org.offark.app.messages.LxIdentity
import org.offark.app.messages.toHex

/**
 * A Reticulum endpoint for our LXMF identity, independent of the radio: the platform feeds it raw
 * packets ([receive]) and sends what it returns. Not a transport node (it never forwards other
 * people's packets): on a shared Wi-Fi every app hears every other directly, which is the case we want.
 */
class RnsNode(
    val me: LxIdentity,
    /** Our display name in announces (what Sideband shows in its list). */
    var displayName: String?,
    private val now: () -> Long,
) {
    /** An LXMF app heard on the network. */
    data class Peer(val address: ByteArray, val publicKey: ByteArray, val name: String?, val ratchet: ByteArray?, val lastSeen: Long, val hops: Int) {
        val addressHex: String get() = address.toHex()
    }

    sealed interface Event {
        data class PeerHeard(val peer: Peer, val isNew: Boolean) : Event
        /** A message for us, in its paper form (destination + token): feed it to Messages like a QR. */
        data class Message(val paper: ByteArray) : Event
        /** A message for us that came over a link, already decrypted (LXMF packed form). */
        data class PackedMessage(val packed: ByteArray) : Event
        /** A packet we sent was proven by its recipient. [tag] is what [send] got. */
        data class Delivered(val tag: String) : Event
    }

    val address: ByteArray = me.address
    private val peers = LinkedHashMap<String, Peer>()
    private val seen = LinkedHashSet<String>()
    private class Pending(val packet: RnsPacket, val to: ByteArray, val tag: String, val at: Long)
    private val pending = LinkedHashMap<String, Pending>() // truncated packet hash -> sent packet
    private val links = LinkedHashMap<String, RnsLink>()

    fun peers(): List<Peer> = peers.values.sortedByDescending { it.lastSeen }
    fun peer(addressHex: String): Peer? = peers[addressHex]

    /** Our announce (also the answer to a path request). */
    fun announce(pathResponse: Boolean = false): ByteArray =
        RnsAnnounce.build(me, RnsLxmf.DELIVERY, RnsLxmf.announceData(displayName), now() / 1000, pathResponse).encode()

    /**
     * Handles one received packet. Returns the events and the packets to send back (proofs, path
     * responses), already encoded.
     */
    fun receive(raw: ByteArray): Pair<List<Event>, List<ByteArray>> {
        val p = RnsPacket.decode(raw) ?: return emptyList<Event>() to emptyList()
        val h = p.hash.toHex()
        // Keepalives repeat the same bytes on purpose (RNS lets them through its packet filter too).
        if (p.context != Rns.CTX_KEEPALIVE && !remember(h)) return emptyList<Event>() to emptyList()
        val events = ArrayList<Event>()
        val out = ArrayList<ByteArray>()
        when (p.packetType) {
            Rns.ANNOUNCE -> {
                val a = RnsAnnounce.parse(p) ?: return events to out
                if (!a.nameHash.contentEquals(RnsLxmf.DELIVERY_NAME_HASH) || a.destination.contentEquals(address)) return events to out
                val key = a.destination.toHex()
                val old = peers[key]
                val peer = Peer(a.destination, a.publicKey, RnsLxmf.displayName(a.appData) ?: old?.name, a.ratchet ?: old?.ratchet, now(), a.hops)
                peers[key] = peer
                events += Event.PeerHeard(peer, old == null)
            }
            Rns.LINKREQUEST -> {
                if (p.destinationType != Rns.SINGLE || !p.destination.contentEquals(address)) return events to out
                val (link, proof) = RnsLink.accept(p, me, now()) ?: return events to out
                links[link.id.toHex()] = link
                while (links.size > MAX_LINKS) links.remove(links.keys.first())
                out += proof.encode()
            }
            Rns.DATA -> {
                if (p.destinationType == Rns.LINK) {
                    val link = links[p.destination.toHex()] ?: return events to out
                    link.lastHeard = now()
                    when (p.context) {
                        Rns.CTX_LRRTT -> if (link.decrypt(p.data) != null) link.active = true
                        Rns.CTX_KEEPALIVE -> if (p.data.contentEquals(byteArrayOf(0xFF.toByte()))) out += link.packet(Rns.CTX_KEEPALIVE, byteArrayOf(0xFE.toByte())).encode()
                        Rns.CTX_LINKCLOSE -> if (link.decrypt(p.data)?.contentEquals(link.id) == true) links.remove(p.destination.toHex())
                        Rns.CTX_NONE -> {
                            val plain = link.decrypt(p.data) ?: return events to out
                            link.active = true
                            // An LXMF message for us (DIRECT delivery, single packet): prove it, explicit form.
                            if (plain.size > 16 && plain.copyOf(16).contentEquals(address)) events += Event.PackedMessage(plain)
                            out += link.packet(Rns.CTX_NONE, p.hash + org.offark.app.messages.LxCrypto.ed25519Sign(me.sigSeed, p.hash), Rns.PROOF).encode()
                        }
                    }
                } else if (p.destinationType == Rns.SINGLE && p.destination.contentEquals(address)) {
                    events += Event.Message(RnsLxmf.paperOf(p))
                    out += RnsLxmf.proofFor(p, me).encode()
                } else if (RnsLxmf.pathRequestFor(p)?.contentEquals(address) == true) {
                    out += announce(pathResponse = true)
                }
            }
            Rns.PROOF -> {
                val key = p.destination.toHex()
                val sent = pending[key] ?: return events to out
                val pub = peers[sent.to.toHex()]?.publicKey ?: return events to out
                if (RnsLxmf.proves(p, sent.packet, pub)) {
                    pending.remove(key)
                    events += Event.Delivered(sent.tag)
                }
            }
        }
        return events to out
    }

    /**
     * A paper message as one packet to a peer we have heard; null if we have not heard the recipient
     * or it does not fit one packet. [tag] comes back in [Event.Delivered].
     */
    fun send(paper: ByteArray, tag: String): ByteArray? {
        val to = paper.copyOf(16)
        if (peers[to.toHex()] == null) return null
        val p = RnsLxmf.packetFor(paper) ?: return null
        pending[p.hash.copyOf(Rns.HASH_LEN).toHex()] = Pending(p, to, tag, now())
        while (pending.size > MAX_PENDING) pending.remove(pending.keys.first())
        remember(p.hash.toHex())
        return p.encode()
    }

    /** Forgets peers not heard for [maxAgeMs]. */
    fun expire(maxAgeMs: Long) {
        val limit = now() - maxAgeMs
        peers.values.removeAll { it.lastSeen < limit }
        links.values.removeAll { now() - it.lastHeard > LINK_IDLE_MS }
    }

    private fun remember(h: String): Boolean {
        if (!seen.add(h)) return false
        while (seen.size > MAX_SEEN) seen.remove(seen.first())
        return true
    }

    companion object {
        const val MAX_SEEN = 2000
        const val MAX_PENDING = 200
        const val MAX_LINKS = 32
        /** RNS keepalive is 360 s; a link silent for longer than that and a margin is gone. */
        const val LINK_IDLE_MS = 15 * 60_000L
    }
}
