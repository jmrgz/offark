package org.offark.app.messages

/** The browser preview has no crypto for messages: the screen says "Android only". */
actual object LxCrypto {
    actual val available: Boolean = false
    private fun no(): Nothing = throw UnsupportedOperationException("messages: Android only")
    actual fun randomBytes(n: Int): ByteArray = no()
    actual fun sha256(data: ByteArray): ByteArray = no()
    actual fun hmacSha256(key: ByteArray, data: ByteArray): ByteArray = no()
    actual fun aesCbcEncrypt(key: ByteArray, iv: ByteArray, plain: ByteArray): ByteArray = no()
    actual fun aesCbcDecrypt(key: ByteArray, iv: ByteArray, ciphertext: ByteArray): ByteArray = no()
    actual fun x25519Public(privateKey: ByteArray): ByteArray = no()
    actual fun x25519Shared(privateKey: ByteArray, peerPublic: ByteArray): ByteArray = no()
    actual fun ed25519Public(seed: ByteArray): ByteArray = no()
    actual fun ed25519Sign(seed: ByteArray, message: ByteArray): ByteArray = no()
    actual fun ed25519Verify(publicKey: ByteArray, message: ByteArray, signature: ByteArray): Boolean = no()
}
