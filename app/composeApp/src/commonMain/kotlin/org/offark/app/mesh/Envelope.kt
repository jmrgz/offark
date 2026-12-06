package org.offark.app.mesh

import org.offark.app.messages.LxCrypto
import org.offark.app.messages.Lxmf

/** Coarse days since 2020-01-01 (UTC): the only time a mule sees (docs/DISENO_MESH.md §3.4). */
object MeshDay {
    private const val DAY_MS = 24L * 3600 * 1000
    /** 2020-01-01 as days since 1970-01-01. */
    const val EPOCH_2020 = 18262L

    fun of(millis: Long): Int = (millis.floorDiv(DAY_MS) - EPOCH_2020).toInt()

    /** Start (UTC midnight) of [day], in epoch milliseconds. */
    fun startMillis(day: Int): Long = (day + EPOCH_2020) * DAY_MS
}

/**
 * The cleartext envelope that travels and is stored around the untouched LXMF bytes
 * (docs/DISENO_MESH.md §3.4). Wire format, big-endian:
 *
 *   type (1) | flags (1) | created_day (2) | ttl_days (1) | hops (1)
 *   | ack_hash (16, if FLAG_ACK) | sketch (16, if FLAG_SKETCH) | stamp (32, if FLAG_STAMP)
 *   | len (2) | body (len)
 *
 *   type 1 (message): body = LXMF "paper"/propagated bytes (dest 16 + Token), unchanged.
 *                     id = transient_id = SHA-256(body), the same as LXMF and as CarriedItem.tid.
 *   type 2 (receipt): body = transient_id (32) + ack_secret (16). Its lifetime is the header's
 *                     created_day + ttl_days (the message's). id = SHA-256(0x02 || body).
 *   type 3 (board):   public notice of the Tablón (F11, Board.kt): author key + signed LXMF, not
 *                     encrypted; flags = STAMP only (proof of work, mandatory), ttl ≤ Board.MAX_TTL_DAYS (180) days.
 *                     id = SHA-256(0x03 || body). Sent only to peers that announce CAP_BOARD.
 *
 * Expires at the end of day created_day + ttl_days: a chain of mules can no longer carry a message
 * forever (the old CARRY_MAX_AGE counted from *my* reception). Only [hops] and [sketch] change in
 * transit; everything else is fixed by the sender.
 */
class Envelope(
    val type: Int,
    val createdDay: Int,
    val ttlDays: Int,
    val hops: Int,
    val ackHash: ByteArray?,
    val sketch: ByteArray?,
    val stamp: ByteArray?,
    val body: ByteArray,
) {
    init {
        require(type == TYPE_MESSAGE || type == TYPE_RECEIPT || type == TYPE_BOARD) { "type" }
        require(createdDay in 0..0xffff && ttlDays in 1..MAX_TTL_DAYS && hops in 0..MAX_HOPS) { "header" }
        require(ackHash == null || ackHash.size == ACK_HASH_LEN)
        require(sketch == null || sketch.size == Sketch.BYTES)
        require(stamp == null || stamp.size == STAMP_LEN)
        when (type) {
            TYPE_MESSAGE -> require(validMessageBody(body.size)) { "message body size ${body.size}" }
            TYPE_RECEIPT -> require(body.size == RECEIPT_BODY && ackHash == null && sketch == null && stamp == null) { "receipt" }
            else -> require(body.size in Board.MIN_BODY..Board.MAX_BODY && ackHash == null && sketch == null && stamp != null &&
                ttlDays <= Board.MAX_TTL_DAYS) { "board notice" }
        }
    }

    /** Message: LXMF transient_id; receipt: SHA-256(0x02 || body); notice: SHA-256(0x03 || body). */
    val id: ByteArray by lazy {
        if (type == TYPE_MESSAGE) LxCrypto.sha256(body) else LxCrypto.sha256(byteArrayOf(type.toByte()) + body)
    }

    /** Last valid day (inclusive). */
    val expiryDay: Int get() = createdDay + ttlDays

    /** LXMF destination (messages only): the one thing a mule can see (DM5, destination visible). */
    val destination: ByteArray get() { check(type == TYPE_MESSAGE); return body.copyOfRange(0, Lxmf.DEST_LEN) }

    /** Receipts: the message they acknowledge and the revealed secret. */
    val receiptTid: ByteArray get() { check(type == TYPE_RECEIPT); return body.copyOfRange(0, 32) }
    val receiptSecret: ByteArray get() { check(type == TYPE_RECEIPT); return body.copyOfRange(32, 48) }

    val encodedSize: Int
        get() = HEADER + (if (ackHash != null) ACK_HASH_LEN else 0) + (if (sketch != null) Sketch.BYTES else 0) +
            (if (stamp != null) STAMP_LEN else 0) + 2 + body.size

    fun withHops(h: Int) = Envelope(type, createdDay, ttlDays, h, ackHash, sketch, stamp, body)
    fun withSketch(s: ByteArray?) = Envelope(type, createdDay, ttlDays, hops, ackHash, s, stamp, body)

    fun isExpired(today: Int): Boolean = today > expiryDay

    /** Dates a mule accepts: not expired, not from the future (one day of clock skew allowed). */
    fun datesValid(today: Int): Boolean = !isExpired(today) && createdDay <= today + 1

    fun encode(): ByteArray {
        val w = ByteWriter(encodedSize)
        var flags = 0
        if (ackHash != null) flags = flags or FLAG_ACK
        if (sketch != null) flags = flags or FLAG_SKETCH
        if (stamp != null) flags = flags or FLAG_STAMP
        w.u8(type).u8(flags).u16(createdDay).u8(ttlDays).u8(hops)
        ackHash?.let { w.bytes(it) }
        sketch?.let { w.bytes(it) }
        stamp?.let { w.bytes(it) }
        w.u16(body.size).bytes(body)
        return w.toByteArray()
    }

    companion object {
        const val TYPE_MESSAGE = 1
        const val TYPE_RECEIPT = 2
        const val TYPE_BOARD = 3
        const val FLAG_ACK = 0x01
        const val FLAG_SKETCH = 0x02
        const val FLAG_STAMP = 0x04
        const val HEADER = 6
        const val ACK_HASH_LEN = 16
        const val STAMP_LEN = 32
        const val MAX_TTL_DAYS = 180
        const val MAX_HOPS = 32
        const val RECEIPT_BODY = 48
        /** dest 16 + ephemeral key 32 + IV 16 + at least one AES block 16 + HMAC 32. */
        const val MESSAGE_MIN = 16 + 32 + 16 + 16 + 32
        val MAX_ENCODED: Int = HEADER + ACK_HASH_LEN + Sketch.BYTES + STAMP_LEN + 2 + Lxmf.PAPER_MAX

        fun validMessageBody(size: Int): Boolean =
            size in MESSAGE_MIN..Lxmf.PAPER_MAX && (size - (16 + 32 + 16 + 32)) % 16 == 0

        /** Strict decoder: unknown type or flag, bad sizes or trailing bytes -> [MeshFormatException]. */
        fun decode(bytes: ByteArray): Envelope {
            if (bytes.size > MAX_ENCODED) fail("envelope too big")
            val r = ByteReader(bytes)
            val type = r.u8()
            if (type != TYPE_MESSAGE && type != TYPE_RECEIPT && type != TYPE_BOARD) fail("unknown type $type")
            val flags = r.u8()
            if (flags and (FLAG_ACK or FLAG_SKETCH or FLAG_STAMP).inv() != 0) fail("unknown flags")
            if (type == TYPE_RECEIPT && flags != 0) fail("receipt with flags")
            if (type == TYPE_BOARD && flags != FLAG_STAMP) fail("notice flags")
            val created = r.u16()
            val ttl = r.u8()
            if (ttl !in 1..MAX_TTL_DAYS) fail("bad ttl")
            val hops = r.u8()
            if (hops > MAX_HOPS) fail("too many hops")
            val ack = if (flags and FLAG_ACK != 0) r.bytes(ACK_HASH_LEN) else null
            val sketch = if (flags and FLAG_SKETCH != 0) r.bytes(Sketch.BYTES) else null
            val stamp = if (flags and FLAG_STAMP != 0) r.bytes(STAMP_LEN) else null
            val len = r.u16()
            val body = r.bytes(len)
            r.expectEnd()
            if (type == TYPE_MESSAGE && !validMessageBody(len)) fail("bad message size")
            if (type == TYPE_RECEIPT && len != RECEIPT_BODY) fail("bad receipt size")
            if (type == TYPE_BOARD && (len !in Board.MIN_BODY..Board.MAX_BODY || ttl > Board.MAX_TTL_DAYS)) fail("bad notice")
            return Envelope(type, created, ttl, hops, ack, sketch, stamp, body)
        }

        /** A new message envelope (sender side, or a message that arrived by QR without one). */
        fun message(lxmfData: ByteArray, createdDay: Int, ttlDays: Int, ackHash: ByteArray? = null, sketch: ByteArray? = null) =
            Envelope(TYPE_MESSAGE, createdDay, ttlDays.coerceIn(1, MAX_TTL_DAYS), 0, ackHash, sketch, null, lxmfData)

        /** The receipt for message [tid], valid as long as the message was. */
        fun receipt(tid: ByteArray, secret: ByteArray, createdDay: Int, ttlDays: Int): Envelope {
            require(tid.size == 32 && secret.size == Receipts.SECRET_LEN)
            return Envelope(TYPE_RECEIPT, createdDay, ttlDays.coerceIn(1, MAX_TTL_DAYS), 0, null, null, null, tid + secret)
        }
    }
}
