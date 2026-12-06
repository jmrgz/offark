package org.offark.app.messages

/**
 * Minimal MessagePack (https://github.com/msgpack/msgpack/blob/master/spec.md), enough for LXMF.
 * Always uses the smallest encoding, like the reference implementation used by LXMF, so that
 * re-encoding a decoded payload gives the same bytes (the LXMF message id is a hash of them).
 *
 * Kotlin values: null, Boolean, Int/Long (integers), Double/Float, String (str), ByteArray (bin),
 * List (array), Map (map, insertion order kept).
 */
object MsgPack {
    fun pack(value: Any?): ByteArray = Writer().apply { write(value) }.toByteArray()

    fun unpack(bytes: ByteArray): Any? {
        val r = Reader(bytes, 0)
        val v = r.read()
        require(r.pos == bytes.size) { "trailing bytes" }
        return v
    }

    /** Byte ranges of the elements of a top-level array: (header length, element end offsets). */
    fun arrayLayout(bytes: ByteArray): Pair<Int, List<Int>> {
        val r = Reader(bytes, 0)
        val n = r.arrayHeader()
        val header = r.pos
        require(n in 0..bytes.size) { "msgpack: bad length" }
        val ends = ArrayList<Int>(n)
        repeat(n) { r.read(); ends += r.pos }
        return header to ends
    }

    private class Writer {
        private var buf = ByteArray(64)
        private var n = 0
        fun toByteArray() = buf.copyOf(n)
        private fun ensure(extra: Int) { if (n + extra > buf.size) buf = buf.copyOf(maxOf(buf.size * 2, n + extra)) }
        private fun b(v: Int) { ensure(1); buf[n++] = v.toByte() }
        private fun be(v: Long, bytes: Int) { for (i in bytes - 1 downTo 0) b(((v ushr (8 * i)) and 0xFF).toInt()) }
        private fun raw(a: ByteArray) { ensure(a.size); a.copyInto(buf, n); n += a.size }

        fun write(v: Any?) {
            when (v) {
                null -> b(0xc0)
                is Boolean -> b(if (v) 0xc3 else 0xc2)
                is Int -> int(v.toLong())
                is Long -> int(v)
                is Short -> int(v.toLong())
                is Byte -> int(v.toLong())
                is Double -> { b(0xcb); be(v.toRawBits(), 8) }
                is Float -> { b(0xcb); be(v.toDouble().toRawBits(), 8) }
                is String -> {
                    val s = v.encodeToByteArray()
                    when {
                        s.size < 32 -> b(0xa0 or s.size)
                        s.size < 0x100 -> { b(0xd9); b(s.size) }
                        s.size < 0x10000 -> { b(0xda); be(s.size.toLong(), 2) }
                        else -> { b(0xdb); be(s.size.toLong(), 4) }
                    }
                    raw(s)
                }
                is ByteArray -> {
                    when {
                        v.size < 0x100 -> { b(0xc4); b(v.size) }
                        v.size < 0x10000 -> { b(0xc5); be(v.size.toLong(), 2) }
                        else -> { b(0xc6); be(v.size.toLong(), 4) }
                    }
                    raw(v)
                }
                is List<*> -> {
                    when {
                        v.size < 16 -> b(0x90 or v.size)
                        v.size < 0x10000 -> { b(0xdc); be(v.size.toLong(), 2) }
                        else -> { b(0xdd); be(v.size.toLong(), 4) }
                    }
                    v.forEach { write(it) }
                }
                is Map<*, *> -> {
                    when {
                        v.size < 16 -> b(0x80 or v.size)
                        v.size < 0x10000 -> { b(0xde); be(v.size.toLong(), 2) }
                        else -> { b(0xdf); be(v.size.toLong(), 4) }
                    }
                    v.forEach { (k, value) -> write(k); write(value) }
                }
                else -> throw IllegalArgumentException("msgpack: unsupported ${v::class}")
            }
        }

        private fun int(v: Long) {
            when {
                v in 0..0x7f -> b(v.toInt())
                v in -32..-1 -> b(v.toInt() and 0xff)
                v in 0..0xff -> { b(0xcc); be(v, 1) }
                v in 0..0xffff -> { b(0xcd); be(v, 2) }
                v in 0..0xffffffffL -> { b(0xce); be(v, 4) }
                v > 0 -> { b(0xcf); be(v, 8) }
                v >= -0x80 -> { b(0xd0); be(v, 1) }
                v >= -0x8000 -> { b(0xd1); be(v, 2) }
                v >= -0x80000000L -> { b(0xd2); be(v, 4) }
                else -> { b(0xd3); be(v, 8) }
            }
        }
    }

    private const val MAX_DEPTH = 64

    private class Reader(val a: ByteArray, var pos: Int) {
        private fun u8(): Int { require(pos < a.size) { "msgpack: truncated" }; return a[pos++].toInt() and 0xff }
        private fun be(bytes: Int): Long { var v = 0L; repeat(bytes) { v = (v shl 8) or u8().toLong() }; return v }
        private fun bytes(len: Long): ByteArray {
            require(len >= 0 && pos + len <= a.size) { "msgpack: truncated" }
            return a.copyOfRange(pos, (pos + len).toInt()).also { pos += len.toInt() }
        }

        fun arrayHeader(): Int {
            val t = u8()
            return when {
                t and 0xf0 == 0x90 -> t and 0x0f
                t == 0xdc -> be(2).toInt()
                t == 0xdd -> be(4).toInt()
                else -> throw IllegalArgumentException("msgpack: not an array")
            }
        }

        private var depth = 0

        fun read(): Any? {
            require(++depth <= MAX_DEPTH) { "msgpack: too deep" }
            try { return readValue() } finally { depth-- }
        }

        private fun readValue(): Any? {
            val t = u8()
            return when {
                t <= 0x7f -> t.toLong()
                t >= 0xe0 -> (t - 0x100).toLong()
                t and 0xe0 == 0xa0 -> bytes((t and 0x1f).toLong()).decodeToString()
                t and 0xf0 == 0x90 -> List(count(t and 0x0f)) { read() }
                t and 0xf0 == 0x80 -> map(t and 0x0f)
                else -> when (t) {
                    0xc0 -> null
                    0xc2 -> false
                    0xc3 -> true
                    0xc4 -> bytes(be(1))
                    0xc5 -> bytes(be(2))
                    0xc6 -> bytes(be(4))
                    0xca -> Float.fromBits(be(4).toInt()).toDouble()
                    0xcb -> Double.fromBits(be(8))
                    0xcc -> be(1)
                    0xcd -> be(2)
                    0xce -> be(4)
                    0xcf -> be(8)
                    0xd0 -> be(1).toByte().toLong()
                    0xd1 -> be(2).toShort().toLong()
                    0xd2 -> be(4).toInt().toLong()
                    0xd3 -> be(8)
                    0xd9 -> bytes(be(1)).decodeToString()
                    0xda -> bytes(be(2)).decodeToString()
                    0xdb -> bytes(be(4)).decodeToString()
                    0xdc -> List(count(be(2))) { read() }
                    0xdd -> List(count(be(4))) { read() }
                    0xde -> map(count(be(2)))
                    0xdf -> map(count(be(4)))
                    // ext types are not used by LXMF: skip them as opaque bytes
                    0xd4 -> bytes(2)
                    0xd5 -> bytes(3)
                    0xd6 -> bytes(5)
                    0xd7 -> bytes(9)
                    0xd8 -> bytes(17)
                    0xc7 -> bytes(be(1) + 1)
                    0xc8 -> bytes(be(2) + 1)
                    0xc9 -> bytes(be(4) + 1)
                    else -> throw IllegalArgumentException("msgpack: bad type 0x${t.toString(16)}")
                }
            }
        }

        /** Every element takes at least one byte: a count larger than what is left is malformed (no huge allocations). */
        private fun count(n: Long): Int { require(n >= 0 && n <= a.size - pos) { "msgpack: bad length" }; return n.toInt() }
        private fun count(n: Int): Int = count(n.toLong())

        private fun map(n: Int): Map<Any?, Any?> {
            val m = LinkedHashMap<Any?, Any?>()
            repeat(n) {
                var k = read()
                if (k is ByteArray) k = k.toHex() // byte keys: compare by value
                m[k] = read()
            }
            return m
        }
    }
}

// ---------------------------------------------------------------------------
// Small byte helpers shared by the messages code
// ---------------------------------------------------------------------------

fun ByteArray.toHex(): String {
    val hex = "0123456789abcdef"
    val sb = StringBuilder(size * 2)
    for (b in this) { val v = b.toInt() and 0xff; sb.append(hex[v ushr 4]).append(hex[v and 0x0f]) }
    return sb.toString()
}

fun hexToBytes(s: String): ByteArray? {
    val t = s.trim()
    if (t.length % 2 != 0) return null
    val out = ByteArray(t.length / 2)
    for (i in out.indices) {
        val hi = t[2 * i].digitToIntOrNull(16) ?: return null
        val lo = t[2 * i + 1].digitToIntOrNull(16) ?: return null
        out[i] = ((hi shl 4) or lo).toByte()
    }
    return out
}

/** Base64 (RFC 4648). [url] = URL-safe alphabet; decoding accepts both alphabets, padding optional. */
object B64 {
    private const val STD = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789+/"
    private const val URL = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789-_"

    fun encode(data: ByteArray, url: Boolean = false, pad: Boolean = !url): String {
        val alpha = if (url) URL else STD
        val sb = StringBuilder((data.size + 2) / 3 * 4)
        var i = 0
        while (i + 3 <= data.size) {
            val v = ((data[i].toInt() and 0xff) shl 16) or ((data[i + 1].toInt() and 0xff) shl 8) or (data[i + 2].toInt() and 0xff)
            sb.append(alpha[v ushr 18]).append(alpha[(v ushr 12) and 63]).append(alpha[(v ushr 6) and 63]).append(alpha[v and 63])
            i += 3
        }
        val rest = data.size - i
        if (rest == 1) {
            val v = (data[i].toInt() and 0xff) shl 16
            sb.append(alpha[v ushr 18]).append(alpha[(v ushr 12) and 63])
            if (pad) sb.append("==")
        } else if (rest == 2) {
            val v = ((data[i].toInt() and 0xff) shl 16) or ((data[i + 1].toInt() and 0xff) shl 8)
            sb.append(alpha[v ushr 18]).append(alpha[(v ushr 12) and 63]).append(alpha[(v ushr 6) and 63])
            if (pad) sb.append('=')
        }
        return sb.toString()
    }

    /** Null on any character outside the alphabets (whitespace is ignored). */
    fun decode(text: String): ByteArray? {
        val out = ArrayList<Byte>(text.length * 3 / 4)
        var acc = 0
        var bits = 0
        for (c in text) {
            if (c == '=' || c.isWhitespace()) continue
            val v = when (c) {
                in 'A'..'Z' -> c - 'A'
                in 'a'..'z' -> c - 'a' + 26
                in '0'..'9' -> c - '0' + 52
                '+', '-' -> 62
                '/', '_' -> 63
                else -> return null
            }
            acc = (acc shl 6) or v
            bits += 6
            if (bits >= 8) { bits -= 8; out += ((acc ushr bits) and 0xff).toByte() }
        }
        return out.toByteArray()
    }
}
