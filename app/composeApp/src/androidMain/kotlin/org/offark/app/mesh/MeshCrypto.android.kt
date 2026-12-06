package org.offark.app.mesh

import org.bouncycastle.crypto.InvalidCipherTextException
import org.bouncycastle.crypto.modes.ChaCha20Poly1305
import org.bouncycastle.crypto.params.AEADParameters
import org.bouncycastle.crypto.params.KeyParameter

/** ChaCha20-Poly1305 from Bouncy Castle's lightweight API (no JCA provider registered). */
actual object MeshCrypto {
    actual val available: Boolean = true

    private fun run(encrypt: Boolean, key: ByteArray, nonce: ByteArray, ad: ByteArray, input: ByteArray): ByteArray {
        val c = ChaCha20Poly1305()
        c.init(encrypt, AEADParameters(KeyParameter(key), 128, nonce, ad))
        val out = ByteArray(c.getOutputSize(input.size))
        var n = c.processBytes(input, 0, input.size, out, 0)
        n += c.doFinal(out, n)
        return if (n == out.size) out else out.copyOf(n)
    }

    actual fun chachaPolyEncrypt(key: ByteArray, nonce: ByteArray, ad: ByteArray, plain: ByteArray): ByteArray =
        run(true, key, nonce, ad, plain)

    actual fun chachaPolyDecrypt(key: ByteArray, nonce: ByteArray, ad: ByteArray, ciphertext: ByteArray): ByteArray? {
        if (ciphertext.size < 16) return null
        return try { run(false, key, nonce, ad, ciphertext) } catch (_: InvalidCipherTextException) { null }
    }
}
