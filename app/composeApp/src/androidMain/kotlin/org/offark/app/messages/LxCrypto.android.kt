package org.offark.app.messages

import org.bouncycastle.crypto.params.Ed25519PrivateKeyParameters
import org.bouncycastle.crypto.params.Ed25519PublicKeyParameters
import org.bouncycastle.crypto.params.X25519PrivateKeyParameters
import org.bouncycastle.crypto.params.X25519PublicKeyParameters
import org.bouncycastle.crypto.signers.Ed25519Signer
import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.Mac
import javax.crypto.spec.IvParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * X25519 / Ed25519 from Bouncy Castle's lightweight API (MIT; no JCA provider is registered, so it
 * never clashes with Android's own repackaged copy). SHA-256, HMAC and AES-CBC from the platform.
 */
actual object LxCrypto {
    actual val available: Boolean = true
    private val random = SecureRandom()

    actual fun randomBytes(n: Int): ByteArray = ByteArray(n).also { random.nextBytes(it) }

    actual fun sha256(data: ByteArray): ByteArray = MessageDigest.getInstance("SHA-256").digest(data)

    actual fun hmacSha256(key: ByteArray, data: ByteArray): ByteArray =
        Mac.getInstance("HmacSHA256").run { init(SecretKeySpec(key, "HmacSHA256")); doFinal(data) }

    actual fun aesCbcEncrypt(key: ByteArray, iv: ByteArray, plain: ByteArray): ByteArray =
        Cipher.getInstance("AES/CBC/PKCS5Padding").run {
            init(Cipher.ENCRYPT_MODE, SecretKeySpec(key, "AES"), IvParameterSpec(iv)); doFinal(plain)
        }

    actual fun aesCbcDecrypt(key: ByteArray, iv: ByteArray, ciphertext: ByteArray): ByteArray =
        Cipher.getInstance("AES/CBC/PKCS5Padding").run {
            init(Cipher.DECRYPT_MODE, SecretKeySpec(key, "AES"), IvParameterSpec(iv)); doFinal(ciphertext)
        }

    actual fun x25519Public(privateKey: ByteArray): ByteArray =
        X25519PrivateKeyParameters(privateKey, 0).generatePublicKey().encoded

    actual fun x25519Shared(privateKey: ByteArray, peerPublic: ByteArray): ByteArray {
        val out = ByteArray(32)
        X25519PrivateKeyParameters(privateKey, 0).generateSecret(X25519PublicKeyParameters(peerPublic, 0), out, 0)
        require(out.any { it.toInt() != 0 }) { "weak X25519 key" }
        return out
    }

    actual fun ed25519Public(seed: ByteArray): ByteArray =
        Ed25519PrivateKeyParameters(seed, 0).generatePublicKey().encoded

    actual fun ed25519Sign(seed: ByteArray, message: ByteArray): ByteArray =
        Ed25519Signer().run {
            init(true, Ed25519PrivateKeyParameters(seed, 0)); update(message, 0, message.size); generateSignature()
        }

    actual fun ed25519Verify(publicKey: ByteArray, message: ByteArray, signature: ByteArray): Boolean = runCatching {
        Ed25519Signer().run {
            init(false, Ed25519PublicKeyParameters(publicKey, 0)); update(message, 0, message.size); verifySignature(signature)
        }
    }.getOrDefault(false)
}
