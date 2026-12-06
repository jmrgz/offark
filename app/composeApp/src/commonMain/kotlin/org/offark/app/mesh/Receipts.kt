package org.offark.app.mesh

import org.offark.app.messages.LxCrypto
import kotlin.math.ln
import kotlin.math.roundToInt

/*
 * Delivery receipts and the anonymous copy counter (docs/DISENO_MESH.md §4, F6f/F6g).
 *
 *  - The sender hides a random 16-byte secret *inside* the encrypted LXMF message
 *    (FIELD_CUSTOM_META, key "ack") and puts ack_hash = SHA-256(secret)[0:16] in the envelope.
 *  - Only the recipient can read the secret. It reveals it in a receipt envelope (tid + secret).
 *  - Any mule holding the message checks the hash, drops its copy and keeps the receipt until the
 *    message would have expired; the sender recognises its own secret and shows "delivered".
 *  - Counter: a 128-bit sketch; every phone that holds the message sets bit
 *    H(phone secret || tid) mod 128; sketches merge with OR; N ~ -128 ln(zeros / 128).
 */
object Receipts {
    const val SECRET_LEN = 16
    /** Key inside FIELD_CUSTOM_META (Sideband and other LXMF clients ignore unknown keys). */
    const val META_KEY = "ack"

    fun newSecret(): ByteArray = LxCrypto.randomBytes(SECRET_LEN)

    fun hashOf(secret: ByteArray): ByteArray = LxCrypto.sha256(secret).copyOf(Envelope.ACK_HASH_LEN)

    /** Whether [receipt] reveals the secret behind [ackHash] for the message [tid]. */
    fun matches(receipt: Envelope, tid: ByteArray, ackHash: ByteArray?): Boolean =
        ackHash != null && receipt.type == Envelope.TYPE_RECEIPT &&
            constantTimeEquals(receipt.receiptTid, tid) && constantTimeEquals(hashOf(receipt.receiptSecret), ackHash)
}

/** The 16-byte anonymous counter ("en unos N móviles"). */
object Sketch {
    const val BYTES = 16
    const val BITS = BYTES * 8

    fun empty() = ByteArray(BYTES)

    /** Bit chosen by this phone for this message: different per message, so sketches do not link phones. */
    fun bitFor(phoneSecret: ByteArray, tid: ByteArray): Int {
        val h = LxCrypto.sha256(phoneSecret + tid)
        return (((h[0].toInt() and 0xff) shl 8) or (h[1].toInt() and 0xff)) % BITS
    }

    fun withBit(sketch: ByteArray, bit: Int): ByteArray =
        sketch.copyOf().also { it[bit / 8] = (it[bit / 8].toInt() or (1 shl (bit % 8))).toByte() }

    fun or(a: ByteArray, b: ByteArray): ByteArray = ByteArray(BYTES) { (a[it].toInt() or b[it].toInt()).toByte() }

    fun popCount(s: ByteArray): Int = s.sumOf { b -> var x = b.toInt() and 0xff; var c = 0; while (x != 0) { c += x and 1; x = x ushr 1 }; c }

    /** Linear counting estimate of how many phones hold the message. Saturates at ~621 (all bits set). */
    fun estimate(s: ByteArray): Int {
        val zeros = BITS - popCount(s)
        if (zeros == 0) return (BITS * ln(BITS.toDouble())).roundToInt()
        return (-BITS * ln(zeros.toDouble() / BITS)).roundToInt()
    }
}
