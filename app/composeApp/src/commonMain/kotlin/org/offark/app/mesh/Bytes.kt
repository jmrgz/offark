package org.offark.app.mesh

import org.offark.app.messages.toHex

/*
 * Small, bounds-checked byte readers/writers for the mesh wire formats (docs/DISENO_MESH.md §3).
 * Every decoder in this package reads through [ByteReader]: any malformed input ends in a
 * [MeshFormatException], never in an index error, an endless loop or a huge allocation.
 */

/** Malformed bytes from a peer (or from storage). Always caught by the session or the store. */
class MeshFormatException(message: String) : Exception(message)

internal fun fail(message: String): Nothing = throw MeshFormatException(message)

internal class ByteReader(private val buf: ByteArray, start: Int = 0, private val end: Int = buf.size) {
    var pos: Int = start
        private set

    init { if (start < 0 || end > buf.size || start > end) fail("bad range") }

    val remaining: Int get() = end - pos

    fun u8(): Int {
        if (pos >= end) fail("truncated")
        return buf[pos++].toInt() and 0xff
    }

    fun u16(): Int = (u8() shl 8) or u8()

    fun bytes(n: Int): ByteArray {
        if (n < 0 || n > remaining) fail("truncated")
        return buf.copyOfRange(pos, pos + n).also { pos += n }
    }

    fun rest(): ByteArray = bytes(remaining)

    /** Unsigned LEB128, at most 4 bytes (values < 2^28): enough for every length we use. */
    fun varint(): Int {
        var value = 0
        for (i in 0 until 4) {
            val b = u8()
            value = value or ((b and 0x7f) shl (7 * i))
            if (b and 0x80 == 0) {
                if (i > 0 && b == 0) fail("non-minimal varint")
                return value
            }
        }
        fail("varint too long")
    }

    fun expectEnd() { if (pos != end) fail("trailing bytes") }
}

internal class ByteWriter(capacity: Int = 64) {
    private var buf = ByteArray(capacity)
    var size: Int = 0
        private set

    private fun ensure(n: Int) {
        if (size + n <= buf.size) return
        var cap = buf.size * 2
        while (cap < size + n) cap *= 2
        buf = buf.copyOf(cap)
    }

    fun u8(v: Int): ByteWriter { ensure(1); buf[size++] = v.toByte(); return this }
    fun u16(v: Int): ByteWriter { require(v in 0..0xffff); u8(v ushr 8); return u8(v) }
    fun bytes(b: ByteArray): ByteWriter { ensure(b.size); b.copyInto(buf, size); size += b.size; return this }

    fun varint(v: Int): ByteWriter {
        require(v in 0 until (1 shl 28))
        var x = v
        while (x >= 0x80) { u8((x and 0x7f) or 0x80); x = x ushr 7 }
        return u8(x)
    }

    fun toByteArray(): ByteArray = buf.copyOf(size)

    fun reset() { size = 0 }
}

internal fun varintSize(v: Int): Int = when {
    v < 0x80 -> 1
    v < 0x4000 -> 2
    v < 0x200000 -> 3
    else -> 4
}

internal fun ByteArray.startsWith(prefix: ByteArray): Boolean {
    if (size < prefix.size) return false
    for (i in prefix.indices) if (this[i] != prefix[i]) return false
    return true
}

/** Lexicographic unsigned comparison. */
internal fun compareBytes(a: ByteArray, b: ByteArray): Int {
    for (i in 0 until minOf(a.size, b.size)) {
        val d = (a[i].toInt() and 0xff) - (b[i].toInt() and 0xff)
        if (d != 0) return d
    }
    return a.size - b.size
}

internal fun constantTimeEquals(a: ByteArray, b: ByteArray): Boolean {
    if (a.size != b.size) return false
    var d = 0
    for (i in a.indices) d = d or (a[i].toInt() xor b[i].toInt())
    return d == 0
}

/** Key for maps of ids (ByteArray has identity equality). */
internal fun ByteArray.key(): String = toHex()
