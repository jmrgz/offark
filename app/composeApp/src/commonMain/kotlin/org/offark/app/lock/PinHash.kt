package org.offark.app.lock

import kotlin.io.encoding.Base64
import kotlin.io.encoding.ExperimentalEncodingApi
import kotlin.random.Random

/**
 * PBKDF2-HMAC-SHA256 in plain Kotlin (F38), so the PIN works the same on Android and in the browser
 * preview without a crypto dependency. Checked against the RFC 7914 §11 / RFC 6070-style vectors (PinHashTest).
 * Stored form: `pbkdf2-sha256$<iterations>$<salt b64>$<hash b64>`; the iteration count travels with the
 * hash so it can be raised later without breaking stored PINs.
 */
@OptIn(ExperimentalEncodingApi::class)
object PinHash {
    const val ITERATIONS = 60_000
    private const val PREFIX = "pbkdf2-sha256"

    fun create(pin: String, iterations: Int = ITERATIONS, salt: ByteArray = Random.Default.nextBytes(16)): String {
        val dk = pbkdf2(pin.encodeToByteArray(), salt, iterations, 32)
        return "$PREFIX$$iterations$${Base64.encode(salt)}$${Base64.encode(dk)}"
    }

    /** Constant-time compare of [pin] against a stored [encoded] hash; false for any malformed value. */
    fun verify(pin: String, encoded: String?): Boolean {
        val parts = encoded?.split('$') ?: return false
        if (parts.size != 4 || parts[0] != PREFIX) return false
        val iter = parts[1].toIntOrNull()?.takeIf { it in 1..10_000_000 } ?: return false
        val salt = runCatching { Base64.decode(parts[2]) }.getOrNull() ?: return false
        val want = runCatching { Base64.decode(parts[3]) }.getOrNull() ?: return false
        val got = pbkdf2(pin.encodeToByteArray(), salt, iter, want.size)
        var diff = 0
        for (i in want.indices) diff = diff or (want[i].toInt() xor got[i].toInt())
        return diff == 0
    }

    fun pbkdf2(password: ByteArray, salt: ByteArray, iterations: Int, dkLen: Int): ByteArray {
        val mac = HmacSha256(password)
        val out = ByteArray(dkLen)
        var block = 1
        var off = 0
        while (off < dkLen) {
            var u = mac.mac(salt + byteArrayOf((block ushr 24).toByte(), (block ushr 16).toByte(), (block ushr 8).toByte(), block.toByte()))
            val t = u.copyOf()
            repeat(iterations - 1) {
                u = mac.mac(u)
                for (i in t.indices) t[i] = (t[i].toInt() xor u[i].toInt()).toByte()
            }
            val n = minOf(32, dkLen - off)
            t.copyInto(out, off, 0, n)
            off += n; block++
        }
        return out
    }
}

/** HMAC-SHA256 with the inner/outer pad states computed once (2 compressions per short message). */
internal class HmacSha256(key: ByteArray) {
    private val inner: IntArray
    private val outer: IntArray

    init {
        val k = (if (key.size > 64) Sha256.digest(key) else key).copyOf(64)
        inner = Sha256.H0.copyOf().also { Sha256.compress(it, ByteArray(64) { i -> (k[i].toInt() xor 0x36).toByte() }, 0) }
        outer = Sha256.H0.copyOf().also { Sha256.compress(it, ByteArray(64) { i -> (k[i].toInt() xor 0x5c).toByte() }, 0) }
    }

    fun mac(msg: ByteArray): ByteArray {
        val ih = Sha256.finish(inner.copyOf(), msg, 64)
        return Sha256.finish(outer.copyOf(), ih, 64)
    }
}

internal object Sha256 {
    val H0 = longArrayOf(
        0x6a09e667, 0xbb67ae85, 0x3c6ef372, 0xa54ff53a, 0x510e527f, 0x9b05688c, 0x1f83d9ab, 0x5be0cd19,
    ).map { it.toInt() }.toIntArray()
    private val K = longArrayOf(
        0x428a2f98, 0x71374491, 0xb5c0fbcf, 0xe9b5dba5, 0x3956c25b, 0x59f111f1, 0x923f82a4, 0xab1c5ed5,
        0xd807aa98, 0x12835b01, 0x243185be, 0x550c7dc3, 0x72be5d74, 0x80deb1fe, 0x9bdc06a7, 0xc19bf174,
        0xe49b69c1, 0xefbe4786, 0x0fc19dc6, 0x240ca1cc, 0x2de92c6f, 0x4a7484aa, 0x5cb0a9dc, 0x76f988da,
        0x983e5152, 0xa831c66d, 0xb00327c8, 0xbf597fc7, 0xc6e00bf3, 0xd5a79147, 0x06ca6351, 0x14292967,
        0x27b70a85, 0x2e1b2138, 0x4d2c6dfc, 0x53380d13, 0x650a7354, 0x766a0abb, 0x81c2c92e, 0x92722c85,
        0xa2bfe8a1, 0xa81a664b, 0xc24b8b70, 0xc76c51a3, 0xd192e819, 0xd6990624, 0xf40e3585, 0x106aa070,
        0x19a4c116, 0x1e376c08, 0x2748774c, 0x34b0bcb5, 0x391c0cb3, 0x4ed8aa4a, 0x5b9cca4f, 0x682e6ff3,
        0x748f82ee, 0x78a5636f, 0x84c87814, 0x8cc70208, 0x90befffa, 0xa4506ceb, 0xbef9a3f7, 0xc67178f2,
    ).map { it.toInt() }.toIntArray()

    fun digest(msg: ByteArray): ByteArray = finish(H0.copyOf(), msg, 0)

    /** Hashes [msg] on top of state [h] that has already absorbed [prefixLen] bytes (whole blocks). */
    fun finish(h: IntArray, msg: ByteArray, prefixLen: Int): ByteArray {
        val total = prefixLen.toLong() + msg.size
        val padLen = ((msg.size + 9 + 63) / 64) * 64
        val buf = msg.copyOf(padLen)
        buf[msg.size] = 0x80.toByte()
        val bits = total * 8
        for (i in 0 until 8) buf[padLen - 1 - i] = (bits ushr (8 * i)).toByte()
        var off = 0
        while (off < padLen) { compress(h, buf, off); off += 64 }
        val out = ByteArray(32)
        for (i in 0 until 8) for (j in 0 until 4) out[i * 4 + j] = (h[i] ushr (24 - 8 * j)).toByte()
        return out
    }

    fun compress(h: IntArray, b: ByteArray, off: Int) {
        val w = IntArray(64)
        for (i in 0 until 16) {
            val p = off + i * 4
            w[i] = (b[p].toInt() and 0xff shl 24) or (b[p + 1].toInt() and 0xff shl 16) or
                (b[p + 2].toInt() and 0xff shl 8) or (b[p + 3].toInt() and 0xff)
        }
        for (i in 16 until 64) {
            val s0 = w[i - 15].rotateRight(7) xor w[i - 15].rotateRight(18) xor (w[i - 15] ushr 3)
            val s1 = w[i - 2].rotateRight(17) xor w[i - 2].rotateRight(19) xor (w[i - 2] ushr 10)
            w[i] = w[i - 16] + s0 + w[i - 7] + s1
        }
        var a = h[0]; var bb = h[1]; var c = h[2]; var d = h[3]
        var e = h[4]; var f = h[5]; var g = h[6]; var hh = h[7]
        for (i in 0 until 64) {
            val t1 = hh + (e.rotateRight(6) xor e.rotateRight(11) xor e.rotateRight(25)) + ((e and f) xor (e.inv() and g)) + K[i] + w[i]
            val t2 = (a.rotateRight(2) xor a.rotateRight(13) xor a.rotateRight(22)) + ((a and bb) xor (a and c) xor (bb and c))
            hh = g; g = f; f = e; e = d + t1; d = c; c = bb; bb = a; a = t1 + t2
        }
        h[0] += a; h[1] += bb; h[2] += c; h[3] += d; h[4] += e; h[5] += f; h[6] += g; h[7] += hh
    }
}
