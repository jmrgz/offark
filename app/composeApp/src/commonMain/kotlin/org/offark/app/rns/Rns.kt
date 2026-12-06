package org.offark.app.rns

import org.offark.app.messages.LxCrypto
import org.offark.app.messages.LxIdentity
import org.offark.app.messages.Lxmf
import org.offark.app.messages.MsgPack

/*
 * Reticulum (RNS) wire format, the part OffArk needs to talk to Sideband, MeshChat, NomadNet and any
 * other LXMF app on the same Wi-Fi without extra hardware (owner, 21 nov 2026; docs/DISENO_MESH.md §6,
 * "Reticulum por wifi"). Written from the reference implementation (RNS 1.6, MIT), checked against it in
 * RnsInteropTest. Only what a non-transport node needs: packets, announces (with ratchets and the stamp
 * extension read but not required), single-packet ("opportunistic") data and implicit proofs.
 * Links: only the receiving side (Sideband's DIRECT delivery opens one to us), single packets only.
 */
object Rns {
    const val MTU = 500
    /** Largest packet we accept: links over Wi-Fi may agree a bigger MTU (AutoInterface HW_MTU 1196). */
    const val MAX_PACKET = 1196
    const val HASH_LEN = 16
    const val NAME_HASH_LEN = 10
    const val KEY_LEN = 64
    const val SIG_LEN = 64
    const val RATCHET_LEN = 32
    const val RANDOM_LEN = 10

    // packet types
    const val DATA = 0
    const val ANNOUNCE = 1
    const val LINKREQUEST = 2
    const val PROOF = 3

    // destination types
    const val SINGLE = 0
    const val GROUP = 1
    const val PLAIN = 2
    const val LINK = 3

    // contexts
    const val CTX_NONE = 0x00
    const val CTX_PATH_RESPONSE = 0x0B
    const val CTX_KEEPALIVE = 0xFA
    const val CTX_LINKIDENTIFY = 0xFB
    const val CTX_LINKCLOSE = 0xFC
    const val CTX_LRRTT = 0xFE
    const val CTX_LRPROOF = 0xFF

    fun fullHash(b: ByteArray): ByteArray = LxCrypto.sha256(b)
    fun truncatedHash(b: ByteArray): ByteArray = fullHash(b).copyOf(HASH_LEN)
    fun nameHash(fullName: String): ByteArray = fullHash(fullName.encodeToByteArray()).copyOf(NAME_HASH_LEN)

    /** Hash of a destination: SHA-256(name hash + identity hash)[0:16]; PLAIN ones have no identity. */
    fun destinationHash(fullName: String, identityHash: ByteArray? = null): ByteArray =
        truncatedHash(nameHash(fullName) + (identityHash ?: ByteArray(0)))

    /** Where path requests go ("rnstransport.path.request", PLAIN). */
    val PATH_REQUEST: ByteArray by lazy { destinationHash("rnstransport.path.request") }
}

/** One Reticulum packet (HEADER_1 or HEADER_2). [data] is what follows the context byte. */
class RnsPacket(
    val headerType: Int,
    val contextFlag: Int,
    val transportType: Int,
    val destinationType: Int,
    val packetType: Int,
    val hops: Int,
    val transportId: ByteArray?,
    val destination: ByteArray,
    val context: Int,
    val data: ByteArray,
) {
    val flags: Int get() = (headerType shl 6) or (contextFlag shl 5) or (transportType shl 4) or (destinationType shl 2) or packetType

    fun encode(): ByteArray {
        val head = byteArrayOf(flags.toByte(), hops.toByte()) + (if (headerType == 1) transportId!! else ByteArray(0)) + destination
        return head + byteArrayOf(context.toByte()) + data
    }

    /** SHA-256 of the hashable part: low nibble of the flags + everything after hops (and transport id). */
    val hash: ByteArray by lazy {
        val raw = encode()
        val skip = if (headerType == 1) 2 + Rns.HASH_LEN else 2
        Rns.fullHash(byteArrayOf((raw[0].toInt() and 0x0F).toByte()) + raw.copyOfRange(skip, raw.size))
    }

    companion object {
        fun decode(raw: ByteArray): RnsPacket? {
            if (raw.size < 2 + Rns.HASH_LEN + 1 || raw.size > Rns.MAX_PACKET) return null
            val f = raw[0].toInt() and 0xff
            val headerType = (f shr 6) and 1
            if ((f shr 7) != 0) return null // IFAC-authenticated packets: not used on our interfaces
            var o = 2
            val tid = if (headerType == 1) {
                if (raw.size < 2 + 2 * Rns.HASH_LEN + 1) return null
                raw.copyOfRange(o, o + Rns.HASH_LEN).also { o += Rns.HASH_LEN }
            } else null
            val dest = raw.copyOfRange(o, o + Rns.HASH_LEN); o += Rns.HASH_LEN
            return RnsPacket(
                headerType, (f shr 5) and 1, (f shr 4) and 1, (f shr 2) and 3, f and 3,
                raw[1].toInt() and 0xff, tid, dest, raw[o].toInt() and 0xff, raw.copyOfRange(o + 1, raw.size),
            )
        }

        fun data(destination: ByteArray, payload: ByteArray, destinationType: Int = Rns.SINGLE, context: Int = Rns.CTX_NONE) =
            RnsPacket(0, 0, 0, destinationType, Rns.DATA, 0, null, destination, context, payload)
    }
}

/** A verified announce. [appData] without the stamp extension. */
class RnsAnnounce(
    val destination: ByteArray,
    val publicKey: ByteArray,
    val nameHash: ByteArray,
    val ratchet: ByteArray?,
    val appData: ByteArray?,
    val hops: Int,
) {
    val identityHash: ByteArray get() = Lxmf.identityHash(publicKey)

    companion object {
        private const val EXT_MARKER = 0xC1
        /** Marker + flags + 14-byte stamp + 2-byte link cost (RNS 1.6 destination stamps, Identity.EXTPAYLOADLENGTH). */
        private const val EXT_LEN = 2 + 14 + 2

        /** Builds the announce of [identity]'s destination [fullName] (no ratchet, no stamp: both optional). */
        fun build(identity: LxIdentity, fullName: String, appData: ByteArray?, nowSec: Long, pathResponse: Boolean = false): RnsPacket {
            val nameHash = Rns.nameHash(fullName)
            val dest = Rns.truncatedHash(nameHash + identity.identityHash)
            val random = LxCrypto.randomBytes(5) + ByteArray(5) { i -> (nowSec ushr (32 - 8 * i)).toByte() }
            val signed = dest + identity.publicKey + nameHash + random + (appData ?: ByteArray(0))
            val sig = LxCrypto.ed25519Sign(identity.sigSeed, signed)
            val data = identity.publicKey + nameHash + random + sig + (appData ?: ByteArray(0))
            return RnsPacket(0, 0, 0, Rns.SINGLE, Rns.ANNOUNCE, 0, null, dest,
                if (pathResponse) Rns.CTX_PATH_RESPONSE else Rns.CTX_NONE, data)
        }

        /** Null if it is not a valid announce (bad signature, or a destination that does not match the key). */
        fun parse(p: RnsPacket): RnsAnnounce? {
            if (p.packetType != Rns.ANNOUNCE || p.destinationType != Rns.SINGLE) return null
            val d = p.data
            val ratchetLen = if (p.contextFlag == 1) Rns.RATCHET_LEN else 0
            val fixed = Rns.KEY_LEN + Rns.NAME_HASH_LEN + Rns.RANDOM_LEN + ratchetLen + Rns.SIG_LEN
            if (d.size < fixed) return null
            var o = 0
            val pub = d.copyOfRange(o, o + Rns.KEY_LEN); o += Rns.KEY_LEN
            val nameHash = d.copyOfRange(o, o + Rns.NAME_HASH_LEN); o += Rns.NAME_HASH_LEN
            val random = d.copyOfRange(o, o + Rns.RANDOM_LEN); o += Rns.RANDOM_LEN
            val ratchet = if (ratchetLen > 0) d.copyOfRange(o, o + ratchetLen).also { o += ratchetLen } else null
            val sig = d.copyOfRange(o, o + Rns.SIG_LEN); o += Rns.SIG_LEN
            val app = d.copyOfRange(o, d.size)
            val signed = p.destination + pub + nameHash + random + (ratchet ?: ByteArray(0)) + app
            val ok = runCatching { LxCrypto.ed25519Verify(pub.copyOfRange(32, 64), signed, sig) }.getOrDefault(false)
            if (!ok) return null
            if (!Rns.truncatedHash(nameHash + Lxmf.identityHash(pub)).contentEquals(p.destination)) return null
            // Strip the stamp extension (it is signed with the rest; we do not require it).
            val plainApp = if (app.size >= EXT_LEN && (app[app.size - EXT_LEN].toInt() and 0xff) == EXT_MARKER) app.copyOf(app.size - EXT_LEN) else app
            return RnsAnnounce(p.destination, pub, nameHash, ratchet, plainApp.takeIf { it.isNotEmpty() }, p.hops)
        }
    }
}

/** LXMF on top of Reticulum: delivery announces, single-packet messages and their proofs. */
object RnsLxmf {
    const val DELIVERY = "lxmf.delivery"
    val DELIVERY_NAME_HASH: ByteArray by lazy { Rns.nameHash(DELIVERY) }

    /** Largest paper message (dest + token) that fits one packet. */
    const val MAX_PAPER = Rns.MTU - 19

    /** LXMF announce data: [display name, stamp cost] (msgpack), as LXMRouter.get_announce_app_data. */
    fun announceData(displayName: String?): ByteArray =
        MsgPack.pack(listOf(displayName?.takeIf { it.isNotBlank() }?.take(64)?.encodeToByteArray(), null))

    /** The display name an LXMF app put in its announce (also the legacy plain UTF-8 form). */
    fun displayName(appData: ByteArray?): String? {
        if (appData == null || appData.isEmpty()) return null
        val b = appData[0].toInt() and 0xff
        return runCatching {
            if (b in 0x90..0x9f || b == 0xdc) {
                when (val n = (MsgPack.unpack(appData) as? List<*>)?.firstOrNull()) {
                    is ByteArray -> n.decodeToString()
                    is String -> n
                    else -> null
                }
            } else appData.decodeToString()
        }.getOrNull()?.replace("\u0000", "")?.trim()?.takeIf { it.isNotEmpty() }
    }

    /** A paper message (dest + token, as in `lxm://`) as one opportunistic packet; null if it is too big. */
    fun packetFor(paper: ByteArray): RnsPacket? {
        if (paper.size > MAX_PAPER || paper.size <= Rns.HASH_LEN) return null
        val p = RnsPacket.data(paper.copyOf(Rns.HASH_LEN), paper.copyOfRange(Rns.HASH_LEN, paper.size))
        return p.takeIf { it.encode().size <= Rns.MTU }
    }

    /** The paper form of an opportunistic packet for [me]: the same bytes a QR would carry. */
    fun paperOf(p: RnsPacket): ByteArray = p.destination + p.data

    /** Implicit proof for a packet I received: signature of its hash, sent to its truncated hash. */
    fun proofFor(received: RnsPacket, me: LxIdentity): RnsPacket =
        RnsPacket(0, 0, 0, Rns.SINGLE, Rns.PROOF, 0, null, received.hash.copyOf(Rns.HASH_LEN), Rns.CTX_NONE,
            LxCrypto.ed25519Sign(me.sigSeed, received.hash))

    /** True if [proof] proves [sent] was received by the identity with [publicKey] (implicit or explicit form). */
    fun proves(proof: RnsPacket, sent: RnsPacket, publicKey: ByteArray): Boolean {
        if (proof.packetType != Rns.PROOF || !proof.destination.contentEquals(sent.hash.copyOf(Rns.HASH_LEN))) return false
        val sig = when (proof.data.size) {
            Rns.SIG_LEN -> proof.data
            32 + Rns.SIG_LEN -> if (proof.data.copyOf(32).contentEquals(sent.hash)) proof.data.copyOfRange(32, proof.data.size) else return false
            else -> return false
        }
        return runCatching { LxCrypto.ed25519Verify(publicKey.copyOfRange(32, 64), sent.hash, sig) }.getOrDefault(false)
    }

    /** A path request asks for [destination]; answered with our announce (context PATH_RESPONSE). */
    fun pathRequestFor(p: RnsPacket): ByteArray? =
        if (p.packetType == Rns.DATA && p.destinationType == Rns.PLAIN && p.destination.contentEquals(Rns.PATH_REQUEST) && p.data.size >= Rns.HASH_LEN)
            p.data.copyOf(Rns.HASH_LEN) else null
}

/**
 * The receiving side of a Reticulum link (RNS Link.py, "not initiator"): Sideband's DIRECT delivery
 * opens one to our LXMF address and sends the message as one encrypted packet on it.
 */
class RnsLink private constructor(
    val id: ByteArray,
    private val derived: ByteArray,
    val peerSigPub: ByteArray,
    val mtu: Int,
) {
    var active = false
    var lastHeard = 0L

    /** Token without the ephemeral key: iv + AES-256-CBC + HMAC (keys from the link's HKDF). */
    fun encrypt(plain: ByteArray): ByteArray {
        val iv = LxCrypto.randomBytes(16)
        val signed = iv + LxCrypto.aesCbcEncrypt(derived.copyOfRange(32, 64), iv, plain)
        return signed + LxCrypto.hmacSha256(derived.copyOfRange(0, 32), signed)
    }

    fun decrypt(token: ByteArray): ByteArray? {
        if (token.size < 16 + 16 + 32) return null
        val signed = token.copyOf(token.size - 32)
        val mac = token.copyOfRange(token.size - 32, token.size)
        if (!mac.contentEquals(LxCrypto.hmacSha256(derived.copyOfRange(0, 32), signed))) return null
        return runCatching { LxCrypto.aesCbcDecrypt(derived.copyOfRange(32, 64), signed.copyOf(16), signed.copyOfRange(16, signed.size)) }.getOrNull()
    }

    fun packet(context: Int, data: ByteArray, type: Int = Rns.DATA) = RnsPacket(0, 0, 0, Rns.LINK, type, 0, null, id, context, data)

    companion object {
        private const val EC_PUB = 64
        private const val SIGNALLING = 3

        /** Link id: truncated hash of the request's hashable part without the signalling bytes. */
        fun idOf(request: RnsPacket): ByteArray {
            val raw = request.encode()
            var hashable = byteArrayOf((raw[0].toInt() and 0x0F).toByte()) + raw.copyOfRange(2, raw.size)
            val extra = request.data.size - EC_PUB
            if (extra > 0) hashable = hashable.copyOf(hashable.size - extra)
            return Rns.truncatedHash(hashable)
        }

        /** Accepts a link request to our [me] destination; returns the link and its proof (LRPROOF). */
        fun accept(request: RnsPacket, me: LxIdentity, now: Long): Pair<RnsLink, RnsPacket>? {
            val d = request.data
            if (d.size != EC_PUB && d.size != EC_PUB + SIGNALLING) return null
            val requestedMtu = if (d.size == EC_PUB + SIGNALLING)
                (((d[64].toInt() and 0xff) shl 16) or ((d[65].toInt() and 0xff) shl 8) or (d[66].toInt() and 0xff)) and 0x1FFFFF else Rns.MTU
            val mode = if (d.size == EC_PUB + SIGNALLING) (d[64].toInt() and 0xE0) shr 5 else 1
            if (mode != 1) return null // only AES-256-CBC, as RNS 1.6
            val mtu = requestedMtu.coerceIn(Rns.MTU, Rns.MAX_PACKET)
            val id = idOf(request)
            val eph = LxCrypto.randomBytes(32)
            val ephPub = LxCrypto.x25519Public(eph)
            val shared = LxCrypto.x25519Shared(eph, d.copyOf(32))
            val derived = Lxmf.hkdf(shared, id, 64)
            val signalling = byteArrayOf(((mtu shr 16) and 0x1F or (1 shl 5)).toByte(), (mtu shr 8).toByte(), mtu.toByte())
            val ourSigPub = me.publicKey.copyOfRange(32, 64)
            val sig = LxCrypto.ed25519Sign(me.sigSeed, id + ephPub + ourSigPub + signalling)
            val link = RnsLink(id, derived, d.copyOfRange(32, 64), mtu).also { it.lastHeard = now }
            return link to link.packet(Rns.CTX_LRPROOF, sig + ephPub + signalling, Rns.PROOF)
        }
    }
}
