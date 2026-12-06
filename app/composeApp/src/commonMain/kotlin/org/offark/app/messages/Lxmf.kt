package org.offark.app.messages

/*
 * LXMF "paper" messages, implemented from the documented format and observed behaviour of LXMF 1.3 /
 * RNS 1.6 (test vectors in androidUnitTest/LxmfVectorsTest.kt were generated with the Python
 * reference; no Reticulum-licensed code is included here). Format summary:
 *
 *   identity        X25519 public (32) + Ed25519 public (32) = 64 bytes; private = X25519 (32) + Ed25519 seed (32)
 *   identity hash   SHA-256(public 64)[0:16]
 *   delivery addr   SHA-256(SHA-256("lxmf.delivery")[0:10] + identity hash)[0:16]   (the "LXMF address")
 *   payload         msgpack [timestamp float64, title bin, content bin, fields map]
 *   message id      SHA-256(dest addr + source addr + payload)
 *   signature       Ed25519(source, dest + source + payload + message id)
 *   packed          dest (16) + source (16) + signature (64) + payload
 *   paper           dest (16) + Token(packed[16:]) encrypted to the destination identity:
 *     ephemeral X25519 public (32) + IV (16) + AES-256-CBC/PKCS7 ciphertext + HMAC-SHA256 (32)
 *     keys = HKDF-SHA256(ikm = X25519(ephemeral, dest), salt = dest identity hash, info = "", 64 bytes):
 *            [0:32] HMAC key, [32:64] AES key; the HMAC covers IV + ciphertext
 *   URI             "lxm://" + base64url(paper) without padding
 */

/** LXMF field ids used by OffArk (LXMF/LXMF.py constants). */
object LxField {
    const val TELEMETRY = 0x02
    const val CUSTOM_TYPE = 0xFB
    const val CUSTOM_DATA = 0xFC
    const val CUSTOM_META = 0xFD
}

/** A full identity with private keys (ours). [privateKey] = X25519 (32) + Ed25519 seed (32), as in RNS. */
class LxIdentity(val privateKey: ByteArray) {
    init { require(privateKey.size == 64) { "identity private key must be 64 bytes" } }
    val encPrivate: ByteArray get() = privateKey.copyOfRange(0, 32)
    val sigSeed: ByteArray get() = privateKey.copyOfRange(32, 64)
    val publicKey: ByteArray by lazy { LxCrypto.x25519Public(encPrivate) + LxCrypto.ed25519Public(sigSeed) }
    val identityHash: ByteArray by lazy { Lxmf.identityHash(publicKey) }
    val address: ByteArray by lazy { Lxmf.deliveryAddress(publicKey) }

    companion object {
        fun generate() = LxIdentity(LxCrypto.randomBytes(64))
    }
}

/** A decrypted message addressed to us. */
class LxOpened(
    val messageId: ByteArray,
    val destination: ByteArray,
    val source: ByteArray,
    /** true = signature checked with the sender's known key; false = bad signature; null = sender unknown. */
    val signatureValid: Boolean?,
    val timestamp: Double,
    val title: String,
    val content: String,
    val fields: Map<Any?, Any?>,
    /** What the signature covers (dest + source + payload + message id) and the signature: lets a key
     *  that arrives inside the message itself be checked afterwards (F6e, CUSTOM_META "pk"). */
    val signedPart: ByteArray = ByteArray(0),
    val signature: ByteArray = ByteArray(0),
)

sealed interface LxReadResult {
    data class Mine(val message: LxOpened) : LxReadResult
    /** For someone else (we can carry it); [transientId] = SHA-256 of the whole paper message. */
    data class NotMine(val destination: ByteArray, val transientId: ByteArray) : LxReadResult
    /** Addressed to us but it does not decrypt or parse. */
    data object Corrupt : LxReadResult
}

object Lxmf {
    const val URI_SCHEME = "lxm"
    const val CONTACT_SCHEME = "lxma"
    /** Largest paper message (bytes) that fits one QR code with the "lxm://" prefix: (2953 - 6) * 6 / 8. */
    const val PAPER_MAX = 2210
    const val DEST_LEN = 16
    const val SIG_LEN = 64

    private val nameHash: ByteArray by lazy { LxCrypto.sha256("lxmf.delivery".encodeToByteArray()).copyOf(10) }

    fun identityHash(publicKey: ByteArray): ByteArray = LxCrypto.sha256(publicKey).copyOf(16)

    fun deliveryAddress(publicKey: ByteArray): ByteArray =
        LxCrypto.sha256(nameHash + identityHash(publicKey)).copyOf(16)

    // -----------------------------------------------------------------------
    // Token encryption (identity-to-identity, as RNS Identity.encrypt without ratchets)
    // -----------------------------------------------------------------------

    fun hkdf(ikm: ByteArray, salt: ByteArray, length: Int, info: ByteArray = ByteArray(0)): ByteArray {
        val prk = LxCrypto.hmacSha256(if (salt.isEmpty()) ByteArray(32) else salt, ikm)
        val out = ArrayList<Byte>(length)
        var block = ByteArray(0)
        var counter = 1
        while (out.size < length) {
            block = LxCrypto.hmacSha256(prk, block + info + byteArrayOf(counter.toByte()))
            out.addAll(block.toList())
            counter++
        }
        return out.subList(0, length).toByteArray()
    }

    /** Encrypts [plain] to the identity with [publicKey]. [ephemeral]/[iv] only for test vectors. */
    fun encryptTo(publicKey: ByteArray, plain: ByteArray, ephemeral: ByteArray? = null, iv: ByteArray? = null): ByteArray {
        val eph = ephemeral ?: LxCrypto.randomBytes(32)
        val ephPub = LxCrypto.x25519Public(eph)
        val shared = LxCrypto.x25519Shared(eph, publicKey.copyOfRange(0, 32))
        val key = hkdf(shared, identityHash(publicKey), 64)
        val ivBytes = iv ?: LxCrypto.randomBytes(16)
        val ct = LxCrypto.aesCbcEncrypt(key.copyOfRange(32, 64), ivBytes, plain)
        val signed = ivBytes + ct
        return ephPub + signed + LxCrypto.hmacSha256(key.copyOfRange(0, 32), signed)
    }

    /** Null if the HMAC or padding is wrong. */
    fun decryptWith(me: LxIdentity, token: ByteArray): ByteArray? {
        if (token.size < 32 + 16 + 16 + 32) return null
        return runCatching {
            val shared = LxCrypto.x25519Shared(me.encPrivate, token.copyOfRange(0, 32))
            val key = hkdf(shared, me.identityHash, 64)
            val body = token.copyOfRange(32, token.size)
            val mac = body.copyOfRange(body.size - 32, body.size)
            val signed = body.copyOfRange(0, body.size - 32)
            if (!constantTimeEquals(mac, LxCrypto.hmacSha256(key.copyOfRange(0, 32), signed))) return null
            LxCrypto.aesCbcDecrypt(key.copyOfRange(32, 64), signed.copyOfRange(0, 16), signed.copyOfRange(16, signed.size))
        }.getOrNull()
    }

    private fun constantTimeEquals(a: ByteArray, b: ByteArray): Boolean {
        if (a.size != b.size) return false
        var d = 0
        for (i in a.indices) d = d or (a[i].toInt() xor b[i].toInt())
        return d == 0
    }

    // -----------------------------------------------------------------------
    // Messages
    // -----------------------------------------------------------------------

    class Packed(val messageId: ByteArray, val packed: ByteArray)

    fun pack(
        source: LxIdentity,
        destinationAddress: ByteArray,
        timestamp: Double,
        content: String,
        title: String = "",
        fields: Map<Any, Any?> = emptyMap(),
    ): Packed {
        val payload = MsgPack.pack(listOf(timestamp, title.encodeToByteArray(), content.encodeToByteArray(), fields))
        val hashed = destinationAddress + source.address + payload
        val id = LxCrypto.sha256(hashed)
        val signature = LxCrypto.ed25519Sign(source.sigSeed, hashed + id)
        return Packed(id, destinationAddress + source.address + signature + payload)
    }

    /** Paper representation: destination + encrypted rest. */
    fun paper(packed: Packed, destinationPublicKey: ByteArray, ephemeral: ByteArray? = null, iv: ByteArray? = null): ByteArray {
        val p = packed.packed
        return p.copyOfRange(0, DEST_LEN) + encryptTo(destinationPublicKey, p.copyOfRange(DEST_LEN, p.size), ephemeral, iv)
    }

    fun toUri(paper: ByteArray): String = "$URI_SCHEME://" + B64.encode(paper, url = true, pad = false)

    /**
     * Paper bytes from an `lxm://` link, as typed, pasted or scanned (case-insensitive scheme,
     * whitespace and stray slashes ignored, like the reference reader). Null if it is not one.
     */
    fun parseUri(text: String): ByteArray? {
        val t = text.trim()
        if (!t.startsWith("$URI_SCHEME://", ignoreCase = true)) return null
        val body = t.substring(URI_SCHEME.length + 3).replace("/", "").filterNot { it.isWhitespace() }
        val bytes = B64.decode(body) ?: return null
        return bytes.takeIf { it.size > DEST_LEN + 32 + 16 + 32 }
    }

    /**
     * Reads a paper message. [knownKey] returns the public key for a source address (our contacts),
     * used to verify the signature.
     */
    fun read(paper: ByteArray, me: LxIdentity, knownKey: (ByteArray) -> ByteArray?): LxReadResult {
        val dest = paper.copyOfRange(0, DEST_LEN)
        if (!dest.contentEquals(me.address)) return LxReadResult.NotMine(dest, LxCrypto.sha256(paper))
        val plain = decryptWith(me, paper.copyOfRange(DEST_LEN, paper.size)) ?: return LxReadResult.Corrupt
        return runCatching { LxReadResult.Mine(unpack(dest + plain, knownKey)) }.getOrElse { LxReadResult.Corrupt }
    }

    /** Parses a packed (decrypted) message: dest + source + signature + payload. */
    fun unpack(packed: ByteArray, knownKey: (ByteArray) -> ByteArray?): LxOpened {
        require(packed.size > 2 * DEST_LEN + SIG_LEN)
        val dest = packed.copyOfRange(0, DEST_LEN)
        val src = packed.copyOfRange(DEST_LEN, 2 * DEST_LEN)
        val sig = packed.copyOfRange(2 * DEST_LEN, 2 * DEST_LEN + SIG_LEN)
        var payload = packed.copyOfRange(2 * DEST_LEN + SIG_LEN, packed.size)
        val (header, ends) = MsgPack.arrayLayout(payload)
        require(ends.size >= 4)
        if (ends.size > 4) {
            // A stamp (5th element) is not part of the hashed payload: hash [t, title, content, fields].
            payload = byteArrayOf(0x94.toByte()) + payload.copyOfRange(header, ends[3])
        }
        val list = MsgPack.unpack(payload) as List<*>
        val hashed = dest + src + payload
        val id = LxCrypto.sha256(hashed)
        val valid = knownKey(src)?.let { pub ->
            deliveryAddress(pub).contentEquals(src) && LxCrypto.ed25519Verify(pub.copyOfRange(32, 64), hashed + id, sig)
        }
        fun text(v: Any?) = when (v) {
            is ByteArray -> v.decodeToString()
            is String -> v
            else -> ""
        }
        @Suppress("UNCHECKED_CAST")
        return LxOpened(
            messageId = id, destination = dest, source = src, signatureValid = valid,
            timestamp = (list[0] as? Number)?.toDouble() ?: 0.0,
            title = text(list[1]), content = text(list[2]),
            fields = (list[3] as? Map<Any?, Any?>) ?: emptyMap(),
            signedPart = hashed + id, signature = sig,
        )
    }

    // -----------------------------------------------------------------------
    // Contacts: "lxma://<address hex>:<public key hex>" (format used by Columba)
    // -----------------------------------------------------------------------

    fun contactUri(publicKey: ByteArray): String =
        "$CONTACT_SCHEME://" + deliveryAddress(publicKey).toHex() + ":" + publicKey.toHex()

    /** Public key from a contact link, or null if malformed or the address does not match the key. */
    fun parseContact(text: String): ByteArray? {
        val t = text.trim().lowercase()
        if (!t.startsWith("$CONTACT_SCHEME://")) return null
        val parts = t.substring(CONTACT_SCHEME.length + 3).trimEnd('/').split(':')
        if (parts.size != 2) return null
        val addr = hexToBytes(parts[0])?.takeIf { it.size == 16 } ?: return null
        val pub = hexToBytes(parts[1])?.takeIf { it.size == 64 } ?: return null
        return pub.takeIf { deliveryAddress(it).contentEquals(addr) }
    }

    /** 8-digit code to compare aloud ("1234 5678"), from the public key. */
    fun fingerprint(publicKey: ByteArray): String {
        val h = LxCrypto.sha256("offark-fingerprint".encodeToByteArray() + publicKey)
        var v = 0L
        for (i in 0 until 5) v = (v shl 8) or (h[i].toLong() and 0xff)
        val digits = (v % 100_000_000L).toString().padStart(8, '0')
        return digits.substring(0, 4) + " " + digits.substring(4)
    }

    /** Address in groups for reading: "<a1b2c3d4…>" style used by Sideband/Columba is plain hex. */
    fun prettyAddress(address: ByteArray): String = address.toHex().chunked(8).joinToString(" ")

    // -----------------------------------------------------------------------
    // Telemetry location (Sideband FIELD_TELEMETRY: msgpack {1: time, 2: [lat, lon, alt, speed, bearing, accuracy, time]},
    // numbers as big-endian fixed-point bytes)
    // -----------------------------------------------------------------------

    fun telemetryLocation(lat: Double, lon: Double, altitudeM: Double?, accuracyM: Double?, timeSec: Long): ByteArray {
        fun i32(v: Long) = ByteArray(4) { i -> (v ushr (24 - 8 * i)).toByte() }
        fun u16(v: Long) = ByteArray(2) { i -> (v ushr (8 - 8 * i)).toByte() }
        val loc = listOf(
            i32(kotlin.math.round(lat * 1e6).toLong()),
            i32(kotlin.math.round(lon * 1e6).toLong()),
            i32(kotlin.math.round((altitudeM ?: 0.0) * 1e2).toLong()),
            i32(0), i32(0),
            u16(kotlin.math.round((accuracyM ?: 0.0).coerceIn(0.0, 655.35) * 1e2).toLong()),
            timeSec,
        )
        return MsgPack.pack(linkedMapOf<Any, Any?>(1 to timeSec, 2 to loc))
    }

    /** (lat, lon, accuracy m) from a FIELD_TELEMETRY value, or null. */
    fun readTelemetryLocation(value: Any?): Triple<Double, Double, Double?>? = runCatching {
        val m = MsgPack.unpack(value as ByteArray) as Map<*, *>
        val loc = (m[2L] ?: return null) as List<*>
        fun s32(b: Any?): Long { val a = b as ByteArray; var v = 0L; for (x in a) v = (v shl 8) or (x.toLong() and 0xff); return v.toInt().toLong() }
        fun u(b: Any?): Long { val a = b as ByteArray; var v = 0L; for (x in a) v = (v shl 8) or (x.toLong() and 0xff); return v }
        Triple(s32(loc[0]) / 1e6, s32(loc[1]) / 1e6, u(loc[5]) / 1e2)
    }.getOrNull()
}
