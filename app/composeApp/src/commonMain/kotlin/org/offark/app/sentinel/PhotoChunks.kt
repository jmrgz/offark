package org.offark.app.sentinel

import kotlin.io.encoding.Base64
import kotlin.io.encoding.ExperimentalEncodingApi
import org.offark.app.messages.LxCrypto

/**
 * F46 B: a photo sent from the sentinel to the guard in pieces, one signed line each (the channel takes lines of
 * up to 4096 characters and base64s each body again). Each piece is "id|n|total|base64"; [id] is 16 hex characters,
 * so a piece of another photo or a repeated one cannot spoil the photo being put together.
 *
 * The channel signs but does not encrypt, and a photo of the inside of a home is secret: it travels [seal]ed with
 * the pairing key (AES-CBC, then an HMAC over everything), which only the two paired phones have.
 */
@OptIn(ExperimentalEncodingApi::class)
object PhotoChunks {
    /** Base64 characters per piece: with the header and the signature the line stays well under 4096. */
    const val PIECE = 2_400
    /** Bigger photos are not sent (a sentinel photo is ~50-150 KB). */
    const val MAX_BYTES = 400_000
    private val ID = Regex("[0-9a-f]{16}")

    fun newId(): String = LxCrypto.randomBytes(8).joinToString("") { (it.toInt() and 0xFF).toString(16).padStart(2, '0') }

    private fun subKey(key: ByteArray, use: String) = LxCrypto.hmacSha256(key, "offark-sentinel-photo-$use".encodeToByteArray())

    /** iv (16) + AES-CBC of [jpeg] + a 16-byte HMAC over [id], iv and the ciphertext. */
    fun seal(key: ByteArray, id: String, jpeg: ByteArray): ByteArray {
        val iv = LxCrypto.randomBytes(16)
        val ct = LxCrypto.aesCbcEncrypt(subKey(key, "enc"), iv, jpeg)
        val tag = LxCrypto.hmacSha256(subKey(key, "mac"), id.encodeToByteArray() + iv + ct).copyOf(16)
        return iv + ct + tag
    }

    /** The photo, or null if [sealed] was not made by [seal] with this [key] and [id]. */
    fun unseal(key: ByteArray, id: String, sealed: ByteArray): ByteArray? {
        if (sealed.size < 48) return null
        val iv = sealed.copyOfRange(0, 16)
        val ct = sealed.copyOfRange(16, sealed.size - 16)
        val tag = LxCrypto.hmacSha256(subKey(key, "mac"), id.encodeToByteArray() + iv + ct).copyOf(16)
        var diff = 0
        for (i in 0 until 16) diff = diff or (tag[i].toInt() xor sealed[sealed.size - 16 + i].toInt())
        if (diff != 0) return null
        return runCatching { LxCrypto.aesCbcDecrypt(subKey(key, "enc"), iv, ct) }.getOrNull()
    }

    fun split(id: String, jpeg: ByteArray): List<String> {
        require(id.matches(ID) && jpeg.size in 1..MAX_BYTES + 64)
        val b64 = Base64.encode(jpeg)
        val total = (b64.length + PIECE - 1) / PIECE
        return List(total) { n -> "$id|$n|$total|" + b64.substring(n * PIECE, minOf(b64.length, (n + 1) * PIECE)) }
    }

    class Piece(val id: String, val n: Int, val total: Int, val data: String)

    fun parse(body: String): Piece? {
        val p = body.split('|', limit = 4)
        if (p.size != 4 || !p[0].matches(ID)) return null
        val n = p[1].toIntOrNull() ?: return null
        val total = p[2].toIntOrNull() ?: return null
        if (total !in 1..((MAX_BYTES + 64) * 4 / 3 / PIECE + 2) || n !in 0 until total || p[3].length > PIECE) return null
        return Piece(p[0], n, total, p[3])
    }

    /**
     * Puts photos together as their pieces arrive (in any order). Keeps at most [maxOpen] unfinished photos: an
     * old one left half-way (the connection dropped) is forgotten when newer ones come.
     */
    class Assembler(private val maxOpen: Int = 4) {
        private class Open(val total: Int) { val parts = arrayOfNulls<String>(total); var have = 0 }
        private val open = LinkedHashMap<String, Open>()

        /** The whole photo when [body] was its last missing piece; else null. */
        fun add(body: String): Pair<String, ByteArray>? {
            val p = parse(body) ?: return null
            val o = open.getOrPut(p.id) {
                while (open.size >= maxOpen) open.remove(open.keys.first())
                Open(p.total)
            }
            if (o.total != p.total) return null
            if (o.parts[p.n] == null) { o.parts[p.n] = p.data; o.have++ }
            if (o.have < o.total) return null
            open.remove(p.id)
            val bytes = runCatching { Base64.decode(o.parts.joinToString("") { it!! }) }.getOrNull() ?: return null
            return p.id to bytes
        }
    }
}
