package org.offark.app.messages

/**
 * Cryptographic primitives needed by LXMF (docs/DISENO_COMUNICACION.md §2).
 * Android: Bouncy Castle lightweight API for X25519/Ed25519, the platform JCA for SHA-256,
 * HMAC-SHA256 and AES-256-CBC. Browser preview: not available ([available] = false).
 */
expect object LxCrypto {
    val available: Boolean
    fun randomBytes(n: Int): ByteArray
    fun sha256(data: ByteArray): ByteArray
    fun hmacSha256(key: ByteArray, data: ByteArray): ByteArray
    /** AES-CBC with PKCS#7 padding; key 16 or 32 bytes. */
    fun aesCbcEncrypt(key: ByteArray, iv: ByteArray, plain: ByteArray): ByteArray
    /** Throws on bad padding. */
    fun aesCbcDecrypt(key: ByteArray, iv: ByteArray, ciphertext: ByteArray): ByteArray
    fun x25519Public(privateKey: ByteArray): ByteArray
    fun x25519Shared(privateKey: ByteArray, peerPublic: ByteArray): ByteArray
    /** [seed] is the 32-byte Ed25519 private key (RFC 8032 seed). */
    fun ed25519Public(seed: ByteArray): ByteArray
    fun ed25519Sign(seed: ByteArray, message: ByteArray): ByteArray
    fun ed25519Verify(publicKey: ByteArray, message: ByteArray, signature: ByteArray): Boolean
}
