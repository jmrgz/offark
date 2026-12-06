package org.offark.app.mesh

/**
 * The one primitive the mesh needs beyond [org.offark.app.messages.LxCrypto] (X25519, SHA-256,
 * HMAC, random): ChaCha20-Poly1305 (RFC 8439) for the Noise link (docs/DISENO_MESH.md §3.2).
 * Android: Bouncy Castle lightweight API (MIT; the platform JCA only has it from API 28).
 * Browser preview: not available, like the rest of the messages crypto.
 */
expect object MeshCrypto {
    val available: Boolean
    /** [key] 32 bytes, [nonce] 12 bytes. Returns ciphertext + 16-byte tag. */
    fun chachaPolyEncrypt(key: ByteArray, nonce: ByteArray, ad: ByteArray, plain: ByteArray): ByteArray
    /** Null when the tag does not verify. */
    fun chachaPolyDecrypt(key: ByteArray, nonce: ByteArray, ad: ByteArray, ciphertext: ByteArray): ByteArray?
}
