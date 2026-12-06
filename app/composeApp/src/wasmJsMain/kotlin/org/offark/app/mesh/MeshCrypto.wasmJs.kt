package org.offark.app.mesh

/** The browser preview has no mesh (no Bluetooth, no messages crypto). */
actual object MeshCrypto {
    actual val available: Boolean = false
    private fun no(): Nothing = throw UnsupportedOperationException("mesh: Android only")
    actual fun chachaPolyEncrypt(key: ByteArray, nonce: ByteArray, ad: ByteArray, plain: ByteArray): ByteArray = no()
    actual fun chachaPolyDecrypt(key: ByteArray, nonce: ByteArray, ad: ByteArray, ciphertext: ByteArray): ByteArray? = no()
}
