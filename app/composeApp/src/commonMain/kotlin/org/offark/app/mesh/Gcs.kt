package org.offark.app.mesh

import org.offark.app.messages.LxCrypto

/**
 * Golomb-coded set (Golomb-Rice, as in BIP 158), salted per session (docs/DISENO_MESH.md §3.3):
 * "this is what I hold", so the peer sends only what I lack, in one round trip.
 *
 *   value(id) = (SHA-256(salt || id)[0:8] as unsigned) mod (N * 2^P)
 *   encoding  = varint N | P (1) | sorted deltas, each as (delta >> P) in unary (1s then a 0) + P low bits
 *
 * False positive rate ~ 2^-P (P = 10 -> ~0.1 %). The salt is the Noise handshake hash, so a message
 * hidden by a false positive in one encounter passes in the next. With P = 10 an entry costs
 * ~11.6 bits: 5,000 ids ~ 7.2 KB, 12,000 (5 MB of carried messages) ~ 17 KB.
 */
object Gcs {
    const val P_DEFAULT = 10
    const val MAX_ITEMS = 65_535
    /** Largest filter we send or accept (one session record). */
    const val MAX_BYTES = 24_000
    const val MAX_P = 30

    /** Values stay below N * 2^P <= 2^46, so plain Longs are enough. */
    private fun value(salt: ByteArray, id: ByteArray, range: Long): Long {
        val h = LxCrypto.sha256(salt + id)
        var v = 0UL
        for (i in 0 until 8) v = (v shl 8) or (h[i].toULong() and 0xffUL)
        return (v % range.toULong()).toLong()
    }

    /** Expected encoded size in bytes for [n] items (for budgeting). */
    fun estimateBytes(n: Int, p: Int = P_DEFAULT): Int = 4 + ((n * (p + 1.582)) / 8).toInt() + 1

    /**
     * Encodes [ids] (most important first). If they do not fit in [maxBytes], only the first ones are
     * included: the peer will then offer us some we already hold, which deduplication drops.
     */
    fun build(ids: List<ByteArray>, salt: ByteArray, p: Int = P_DEFAULT, maxBytes: Int = MAX_BYTES): ByteArray {
        require(p in 1..MAX_P)
        var n = minOf(ids.size, MAX_ITEMS)
        while (n > 0 && estimateBytes(n, p) > maxBytes) n = n * 9 / 10
        while (true) {
            val out = encode(ids.subList(0, n), salt, p)
            if (out.size <= maxBytes || n == 0) return out
            n = n * 9 / 10
        }
    }

    private fun encode(ids: List<ByteArray>, salt: ByteArray, p: Int): ByteArray {
        val n = ids.size
        val w = ByteWriter(estimateBytes(n, p) + 8)
        w.varint(n).u8(p)
        if (n == 0) return w.toByteArray()
        val range = n.toLong() shl p
        val values = ids.map { value(salt, it, range) }.sorted()
        val bits = BitWriter()
        var last = 0L
        for (v in values) {
            val delta = v - last
            last = v
            var q = delta shr p
            while (q > 0L) { bits.bit(1); q-- }
            bits.bit(0)
            for (i in p - 1 downTo 0) bits.bit(((delta shr i) and 1L).toInt())
        }
        return w.bytes(bits.toByteArray()).toByteArray()
    }

    /** A decoded filter. Duplicates collapse, which only makes it a little more permissive. */
    class Filter internal constructor(private val salt: ByteArray, val n: Int, val p: Int, private val values: LongArray) {
        private val range = n.toLong() shl p
        fun mightContain(id: ByteArray): Boolean {
            if (n == 0) return false
            val v = value(salt, id, range)
            var lo = 0
            var hi = values.size - 1
            while (lo <= hi) {
                val mid = (lo + hi) ushr 1
                val m = values[mid]
                if (m < v) lo = mid + 1 else if (m > v) hi = mid - 1 else return true
            }
            return false
        }
    }

    /** Strict decoder with bounded work: at most [MAX_ITEMS] values, never past the end of [bytes]. */
    fun decode(bytes: ByteArray, salt: ByteArray): Filter {
        if (bytes.size > MAX_BYTES) fail("filter too big")
        val r = ByteReader(bytes)
        val n = r.varint()
        if (n > MAX_ITEMS) fail("filter too many items")
        val p = r.u8()
        if (p !in 1..MAX_P) fail("bad filter parameter")
        val body = r.rest()
        val values = LongArray(n)
        if (n == 0) return Filter(salt, 0, p, values)
        val range = n.toLong() shl p
        val bits = BitReader(body)
        var acc = 0L
        for (i in 0 until n) {
            var q = 0L
            while (bits.bit() == 1) {
                q++
                // A real quotient never exceeds range >> p = n; garbage cannot make us loop for long.
                if (q > n) fail("filter quotient too big")
            }
            var rem = 0L
            for (j in 0 until p) rem = (rem shl 1) or bits.bit().toLong()
            acc += (q shl p) or rem
            if (acc >= range) fail("filter value out of range")
            values[i] = acc
        }
        if (!bits.onlyPaddingLeft()) fail("filter trailing bits")
        return Filter(salt, n, p, values)
    }

    private class BitWriter {
        private val out = ByteWriter(256)
        private var cur = 0
        private var count = 0
        fun bit(b: Int) {
            cur = (cur shl 1) or b
            if (++count == 8) { out.u8(cur); cur = 0; count = 0 }
        }
        fun toByteArray(): ByteArray {
            if (count > 0) { out.u8(cur shl (8 - count)); cur = 0; count = 0 }
            return out.toByteArray()
        }
    }

    private class BitReader(private val data: ByteArray) {
        private var pos = 0 // bit position
        fun bit(): Int {
            if (pos >= data.size * 8) fail("filter truncated")
            val b = (data[pos ushr 3].toInt() ushr (7 - (pos and 7))) and 1
            pos++
            return b
        }
        /** True if what remains is < 8 zero bits (the last byte's padding). */
        fun onlyPaddingLeft(): Boolean {
            val left = data.size * 8 - pos
            if (left >= 8) return false
            while (pos < data.size * 8) if (bit() != 0) return false
            return true
        }
    }
}
