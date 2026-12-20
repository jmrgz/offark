package org.offark.app.qrfile

import org.offark.app.messages.B64
import org.offark.app.messages.LxCrypto

/**
 * F73: a file from one phone to another through a sequence of QR codes: one screen shows them in a loop, the
 * other phone's camera reads them. No network, no sound and no pairing.
 *
 * What travels is a package: name length (1 byte) + name (UTF-8) + SHA-256 of the file (32 bytes) + the file.
 * It is cut into slices of [CHUNK] bytes; each QR holds one:
 *
 *   "oaq1:" + base64url-without-padding( id (4 bytes: start of the SHA-256) + index (2) + total (2) + slice )
 *
 * The codes go round and round, so a missed one comes back on the next turn, and they can be read in any order.
 * The file is only given when every slice is in and the SHA-256 matches: never a damaged file.
 * With ~500 characters a code is a version-15 QR at low correction (a screen is clean): easy for a camera.
 */
/**
 * A file another tool hands to «Archivos por QR» to show (the Pizarra's drawing, F31j + F73): the send pane picks it up
 * once instead of asking to pick a file.
 */
object QrFileHandoff {
    var pending: Pair<String, ByteArray>? = null
    /** A received drawing to open in the Pizarra (its text, WbCodec). */
    var drawing: String? = null
    const val DRAWING_SUFFIX = ".pizarra.txt"
}

object QrFile {
    const val PREFIX = "oaq1:"
    const val CHUNK = 360
    const val MAX_BYTES = 512 * 1024
    const val MAX_NAME = 80
    private const val HEADER = 8

    class Received(val name: String, val bytes: ByteArray)

    /** The codes for [bytes] named [name], in order. Throws IllegalArgumentException above [MAX_BYTES]. */
    fun frames(name: String, bytes: ByteArray): List<String> {
        require(bytes.size <= MAX_BYTES) { "too big" }
        val n = safeName(name).encodeToByteArray()
        val sha = LxCrypto.sha256(bytes)
        val pkg = byteArrayOf(n.size.toByte()) + n + sha + bytes
        val total = (pkg.size + CHUNK - 1) / CHUNK
        val id = sha.copyOf(4)
        return (0 until total).map { i ->
            val slice = pkg.copyOfRange(i * CHUNK, minOf((i + 1) * CHUNK, pkg.size))
            PREFIX + B64.encode(id + u16(i) + u16(total) + slice, url = true, pad = false)
        }
    }

    /** How many codes a file of [size] bytes named [name] needs. */
    fun count(name: String, size: Int): Int = (1 + safeName(name).encodeToByteArray().size + 32 + size + CHUNK - 1) / CHUNK

    /** Name without folders or control characters, at most [MAX_NAME] bytes; never empty. */
    fun safeName(name: String): String {
        val base = name.substringAfterLast('/').substringAfterLast('\\').filter { it >= ' ' && it != '\u007f' }.trim()
        var s = base.ifEmpty { "archivo" }
        while (s.encodeToByteArray().size > MAX_NAME) s = s.dropLast(1)
        return s
    }

    class Frame(val id: Int, val index: Int, val total: Int, val data: ByteArray)

    /** Reads one code; null if it is not one of ours or is damaged. */
    fun parse(text: String): Frame? {
        val t = text.trim()
        if (!t.startsWith(PREFIX)) return null
        val b = B64.decode(t.substring(PREFIX.length)) ?: return null
        if (b.size <= HEADER) return null
        val id = ((b[0].toInt() and 0xff) shl 24) or ((b[1].toInt() and 0xff) shl 16) or ((b[2].toInt() and 0xff) shl 8) or (b[3].toInt() and 0xff)
        val index = ((b[4].toInt() and 0xff) shl 8) or (b[5].toInt() and 0xff)
        val total = ((b[6].toInt() and 0xff) shl 8) or (b[7].toInt() and 0xff)
        if (total == 0 || index >= total || total > MAX_BYTES / CHUNK + 2) return null
        return Frame(id, index, total, b.copyOfRange(HEADER, b.size))
    }

    /** Gathers the codes of one file as they are seen. */
    class Collector {
        private val slices = HashMap<Int, ByteArray>()
        var id: Int? = null; private set
        var total = 0; private set
        val got: Int get() = slices.size
        /** True if the last file was complete but its checksum did not match (it starts again). */
        var damaged = false; private set

        /** Takes a code; returns the file once every slice is in and it checks out. */
        fun add(text: String): Received? {
            val f = parse(text) ?: return null
            if (f.id != id || f.total != total) { // another file started on the screen
                slices.clear(); id = f.id; total = f.total; damaged = false
            }
            if (f.index in slices) return null
            slices[f.index] = f.data
            if (slices.size < total) return null
            val pkg = (0 until total).map { slices.getValue(it) }.fold(ByteArray(0)) { a, b -> a + b }
            val r = unpack(pkg)
            if (r == null) { slices.clear(); damaged = true }
            return r
        }

        fun reset() { slices.clear(); id = null; total = 0; damaged = false }

        /** Which slices are still missing (to show a grid). */
        fun has(index: Int) = index in slices
    }

    private fun unpack(pkg: ByteArray): Received? {
        if (pkg.isEmpty()) return null
        val n = pkg[0].toInt() and 0xff
        if (pkg.size < 1 + n + 32) return null
        val name = pkg.copyOfRange(1, 1 + n).decodeToString()
        val sha = pkg.copyOfRange(1 + n, 1 + n + 32)
        val bytes = pkg.copyOfRange(1 + n + 32, pkg.size)
        if (!LxCrypto.sha256(bytes).contentEquals(sha)) return null
        return Received(safeName(name), bytes)
    }

    private fun u16(v: Int) = byteArrayOf((v shr 8).toByte(), v.toByte())
}
