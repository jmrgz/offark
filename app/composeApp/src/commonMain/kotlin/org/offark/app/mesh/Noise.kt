package org.offark.app.mesh

import org.offark.app.messages.LxCrypto

/*
 * Noise Protocol Framework, revision 34 (https://noiseprotocol.org/noise.html, public domain),
 * written from the specification. Only what OAM v1 needs: pattern NN with
 * DH = 25519, cipher = ChaChaPoly, hash = SHA-256 (docs/DISENO_MESH.md §3.2).
 *
 *   NN:
 *     -> e
 *     <- e, ee
 *
 * Validated against the cacophony and snow test vectors (androidUnitTest/mesh/NoiseVectorsTest.kt).
 */

class NoiseException(message: String) : Exception(message)

/** Spec §5.1. Nonce = 4 zero bytes + 64-bit little-endian counter (ChaChaPoly, §12.4). */
class NoiseCipherState internal constructor(private var k: ByteArray?) {
    private var n: Long = 0

    val hasKey: Boolean get() = k != null

    private fun nonce(): ByteArray {
        val out = ByteArray(12)
        for (i in 0 until 8) out[4 + i] = (n ushr (8 * i)).toByte()
        return out
    }

    fun encryptWithAd(ad: ByteArray, plain: ByteArray): ByteArray {
        val key = k ?: return plain
        // 2^64-1 is reserved; a session never gets anywhere near it, but never reuse a nonce.
        if (n == -1L) throw NoiseException("nonce exhausted")
        return MeshCrypto.chachaPolyEncrypt(key, nonce(), ad, plain).also { n++ }
    }

    fun decryptWithAd(ad: ByteArray, ciphertext: ByteArray): ByteArray {
        val key = k ?: return ciphertext
        if (n == -1L) throw NoiseException("nonce exhausted")
        val plain = MeshCrypto.chachaPolyDecrypt(key, nonce(), ad, ciphertext) ?: throw NoiseException("bad tag")
        n++
        return plain
    }
}

/** Spec §5.2. */
internal class NoiseSymmetricState(protocolName: String) {
    private var ck: ByteArray
    var h: ByteArray
        private set
    private var cipher = NoiseCipherState(null)

    init {
        val name = protocolName.encodeToByteArray()
        h = if (name.size <= HASHLEN) name.copyOf(HASHLEN) else LxCrypto.sha256(name)
        ck = h
    }

    fun mixKey(ikm: ByteArray) {
        val (ck2, tempK) = hkdf2(ck, ikm)
        ck = ck2
        cipher = NoiseCipherState(tempK)
    }

    fun mixHash(data: ByteArray) { h = LxCrypto.sha256(h + data) }

    fun encryptAndHash(plain: ByteArray): ByteArray = cipher.encryptWithAd(h, plain).also { mixHash(it) }

    fun decryptAndHash(ciphertext: ByteArray): ByteArray = cipher.decryptWithAd(h, ciphertext).also { mixHash(ciphertext) }

    fun split(): Pair<NoiseCipherState, NoiseCipherState> {
        val (k1, k2) = hkdf2(ck, ByteArray(0))
        return NoiseCipherState(k1) to NoiseCipherState(k2)
    }

    companion object {
        const val HASHLEN = 32

        /** HKDF with two outputs (spec §4.3): HMAC-SHA256 with chaining key as salt. */
        fun hkdf2(chainingKey: ByteArray, ikm: ByteArray): Pair<ByteArray, ByteArray> {
            val temp = LxCrypto.hmacSha256(chainingKey, ikm)
            val o1 = LxCrypto.hmacSha256(temp, byteArrayOf(1))
            val o2 = LxCrypto.hmacSha256(temp, o1 + byteArrayOf(2))
            return o1 to o2
        }
    }
}

/**
 * Handshake state for Noise_NN_25519_ChaChaPoly_SHA256. Two messages: the initiator writes the
 * first, the responder the second. After that [split] gives the transport ciphers.
 * [ephemeralPrivate] is only for test vectors; normally a fresh random key.
 */
class NoiseNN(
    val initiator: Boolean,
    prologue: ByteArray = ByteArray(0),
    ephemeralPrivate: ByteArray? = null,
) {
    private val ss = NoiseSymmetricState(PROTOCOL_NAME)
    private val ePriv = ephemeralPrivate ?: LxCrypto.randomBytes(32)
    private val ePub = LxCrypto.x25519Public(ePriv)
    private var re: ByteArray? = null
    private var step = 0

    init { ss.mixHash(prologue) }

    val isComplete: Boolean get() = step == 2

    /** Hash of the whole handshake (channel binding); also the per-session salt of the sync filter. */
    val handshakeHash: ByteArray get() { check(isComplete); return ss.h }

    private fun dh(peer: ByteArray): ByteArray =
        runCatching { LxCrypto.x25519Shared(ePriv, peer) }.getOrElse { throw NoiseException("bad DH") }

    fun writeMessage(payload: ByteArray): ByteArray {
        if (payload.size > MAX_MESSAGE - DHLEN - 16) throw NoiseException("payload too big")
        return when {
            initiator && step == 0 -> {
                ss.mixHash(ePub)
                (ePub + ss.encryptAndHash(payload)).also { step = 1 }
            }
            !initiator && step == 1 -> {
                ss.mixHash(ePub)
                ss.mixKey(dh(re!!))
                (ePub + ss.encryptAndHash(payload)).also { step = 2 }
            }
            else -> throw NoiseException("not my turn")
        }
    }

    fun readMessage(message: ByteArray): ByteArray {
        if (message.size < DHLEN || message.size > MAX_MESSAGE) throw NoiseException("bad handshake length")
        val peer = message.copyOfRange(0, DHLEN)
        val rest = message.copyOfRange(DHLEN, message.size)
        return when {
            !initiator && step == 0 -> {
                re = peer
                ss.mixHash(peer)
                ss.decryptAndHash(rest).also { step = 1 }
            }
            initiator && step == 1 -> {
                re = peer
                ss.mixHash(peer)
                ss.mixKey(dh(peer))
                ss.decryptAndHash(rest).also { step = 2 }
            }
            else -> throw NoiseException("not my turn")
        }
    }

    /** (send, receive) ciphers for this side. */
    fun split(): Pair<NoiseCipherState, NoiseCipherState> {
        check(isComplete)
        val (c1, c2) = ss.split()
        return if (initiator) c1 to c2 else c2 to c1
    }

    companion object {
        const val PROTOCOL_NAME = "Noise_NN_25519_ChaChaPoly_SHA256"
        const val DHLEN = 32
        const val MAX_MESSAGE = 65535
    }
}
