package org.offark.app.mesh

import org.offark.app.messages.LxCrypto

/**
 * The 8-byte random id a phone shows in its BLE scan response (docs/DISENO_MESH.md §3.2, §3.7).
 * Not derived from the identity; a new one every 15 minutes (the advertiser restarts with it, which
 * also rotates the random MAC). [random] is injectable for tests.
 */
class EphemeralIds(
    private val rotationMs: Long = ROTATION_MS,
    private val random: (Int) -> ByteArray = LxCrypto::randomBytes,
) {
    private var id: ByteArray? = null
    private var until = Long.MIN_VALUE

    /** Current id; a new one once the previous is [rotationMs] old (or the clock went backwards). */
    fun current(now: Long): ByteArray {
        val cur = id
        if (cur != null && now < until && now >= until - rotationMs) return cur
        return random(LEN).also { id = it; until = now + rotationMs }
    }

    /** True if the id changed since [previous] (the advertiser must restart). */
    fun rotated(previous: ByteArray?, now: Long): Boolean = previous == null || !current(now).contentEquals(previous)

    companion object {
        const val LEN = 8
        const val ROTATION_MS = 15 * 60_000L

        /** Only one of a pair connects: the one with the smaller id is the central. */
        fun iConnect(mine: ByteArray, peer: ByteArray): Boolean = compareBytes(mine, peer) < 0
    }
}

/**
 * Scan-response service data (§3.2): version/flags (1) + ephemeral id (8) + summary (4) = 13 bytes.
 * The summary is SHA-256 of the sorted ids I hold, cut to 4 bytes: if it equals what a peer showed
 * a moment ago, there is nothing new to exchange and we do not connect.
 */
class MeshAdvert(val version: Int, val flags: Int, val ephemeralId: ByteArray, val summary: ByteArray) {
    init { require(version in 0..15 && flags in 0..15 && ephemeralId.size == EphemeralIds.LEN && summary.size == 4) }

    fun encode(): ByteArray = byteArrayOf(((version shl 4) or flags).toByte()) + ephemeralId + summary

    companion object {
        const val SIZE = 13

        fun decode(bytes: ByteArray): MeshAdvert? {
            if (bytes.size != SIZE) return null
            val vf = bytes[0].toInt() and 0xff
            if (vf ushr 4 == 0) return null
            return MeshAdvert(vf ushr 4, vf and 15, bytes.copyOfRange(1, 9), bytes.copyOfRange(9, 13))
        }

        fun summary(ids: List<ByteArray>): ByteArray {
            val sorted = ids.sortedWith { a, b -> compareBytes(a, b) }
            val w = ByteWriter(sorted.size * 32 + 1)
            sorted.forEach { w.bytes(it) }
            return LxCrypto.sha256(w.toByteArray()).copyOf(4)
        }
    }
}
