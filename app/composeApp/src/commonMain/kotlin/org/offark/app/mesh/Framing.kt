package org.offark.app.mesh

/*
 * OAM v1 link framing (docs/DISENO_MESH.md §3.2: "tipo 1 B + longitud varint").
 *
 * The link is an ordered byte stream (GATT write-without-response one way, notifications the
 * other; later L2CAP). On it travel *records*:
 *
 *   type (1) | varint length | body
 *
 *   0x01 HS1    Noise NN message 1 (-> e), payload = "OAM" + min version + max version, in clear
 *   0x02 HS2    Noise NN message 2 (<- e, ee), payload (encrypted) = chosen version
 *   0x03 DATA   a Noise transport message carrying one session message (see OamSession)
 *   0x7F ABORT  clear error code (1 byte) before the link is encrypted: version, busy
 *
 * The record stream is cut into *frames* of at most the link's payload size (ATT MTU - 3:
 * 20, 182, 241, 509 bytes for MTU 23/185/244/512). Frames have no header of their own: the
 * underlying link is reliable and ordered, and every encrypted record is authenticated, so a
 * lost or altered frame ends the session instead of corrupting data.
 */
object OamRecord {
    const val HS1 = 0x01
    const val HS2 = 0x02
    const val DATA = 0x03
    const val ABORT = 0x7F
    /** A Noise message is at most 65,535 bytes. */
    const val MAX_BODY = 65_535
    /** Smallest link payload (BLE default ATT MTU 23 - 3). */
    const val MIN_FRAME = 20

    fun encode(type: Int, body: ByteArray): ByteArray {
        require(body.size <= MAX_BODY)
        return ByteWriter(body.size + 4).u8(type).varint(body.size).bytes(body).toByteArray()
    }

    /** Cuts [stream] into frames of at most [frameSize] bytes. */
    fun frames(stream: ByteArray, frameSize: Int): List<ByteArray> {
        require(frameSize >= MIN_FRAME)
        val out = ArrayList<ByteArray>((stream.size + frameSize - 1) / frameSize)
        var i = 0
        while (i < stream.size) {
            val end = minOf(stream.size, i + frameSize)
            out += stream.copyOfRange(i, end)
            i = end
        }
        return out
    }
}

/**
 * Reassembles records from frames. Bounded: an unknown type or a length above [OamRecord.MAX_BODY]
 * throws [MeshFormatException] as soon as the header is seen, before buffering the body.
 */
class RecordReader {
    class Record(val type: Int, val body: ByteArray)

    private var buf = ByteArray(0)
    private var len = 0

    fun push(frame: ByteArray): List<Record> {
        if (frame.isEmpty()) return emptyList()
        if (len + frame.size > buf.size) buf = buf.copyOf(maxOf(buf.size * 2, len + frame.size, 64))
        frame.copyInto(buf, len)
        len += frame.size
        val out = ArrayList<Record>()
        var start = 0
        while (true) {
            val rec = tryParse(start) ?: break
            out += rec.first
            start = rec.second
        }
        if (start > 0) {
            buf.copyInto(buf, 0, start, len)
            len -= start
        }
        return out
    }

    /** True if part of a record is waiting for more frames. */
    val pending: Boolean get() = len > 0

    private fun tryParse(start: Int): Pair<Record, Int>? {
        if (start >= len) return null
        val type = buf[start].toInt() and 0xff
        if (type != OamRecord.HS1 && type != OamRecord.HS2 && type != OamRecord.DATA && type != OamRecord.ABORT) fail("unknown record type $type")
        var p = start + 1
        var length = 0
        var i = 0
        while (true) {
            if (p >= len) return null
            val b = buf[p++].toInt() and 0xff
            length = length or ((b and 0x7f) shl (7 * i))
            if (b and 0x80 == 0) break
            if (++i == 3) fail("record length too long")
        }
        if (length > OamRecord.MAX_BODY) fail("record too big")
        if (p + length > len) return null
        return Record(type, buf.copyOfRange(p, p + length)) to (p + length)
    }
}
