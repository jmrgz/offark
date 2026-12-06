package org.offark.app.messages

import kotlinx.serialization.Serializable

/**
 * A place shared by mesh/QR (F5b / maps M2c): one of "mis puntos" (incl. provision sites with their
 * stock and "comprobado el"), carried inside an LXMF message (encrypted, to a contact) or a board
 * notice (public, signed). Plain data, no map types, so mesh/ and messages/ can use it.
 *
 * Wire form: LXMF FIELD_CUSTOM_DATA (0xFC) = msgpack map with short keys
 *   "n" name · "t" type key (maps/mine PointType.key) · "la"/"lo" degrees · "s" stock key ·
 *   "c" confirmed (epoch seconds, 0 = never) · "o" note
 * Other LXMF clients ignore the field and show the message text (which repeats the essentials).
 */
@Serializable
data class SharedPoint(
    val name: String,
    val type: String,
    val lat: Double,
    val lon: Double,
    val stock: String = "unknown",
    /** epoch ms, 0 = never checked. */
    val confirmed: Long = 0,
    val note: String = "",
) {
    fun toField(): Map<Any, Any?> = linkedMapOf<Any, Any?>(
        "n" to name.take(MAX_NAME), "t" to type.take(16), "la" to lat, "lo" to lon,
        "s" to stock.take(16), "c" to confirmed / 1000, "o" to note.take(MAX_NOTE),
    )

    companion object {
        const val MAX_NAME = 80
        const val MAX_NOTE = 200

        /** Lenient reader: null if it is not a usable point (bad coordinates, no name). */
        fun fromField(v: Any?): SharedPoint? {
            val m = v as? Map<*, *> ?: return null
            fun s(k: String) = (m[k] as? String) ?: (m[k] as? ByteArray)?.decodeToString()
            fun d(k: String) = (m[k] as? Number)?.toDouble()
            val lat = d("la")?.takeIf { it in -90.0..90.0 && !it.isNaN() } ?: return null
            val lon = d("lo")?.takeIf { it in -180.0..180.0 && !it.isNaN() } ?: return null
            val name = s("n")?.trim()?.take(MAX_NAME)?.takeIf { it.isNotEmpty() } ?: return null
            val confirmed = ((m["c"] as? Number)?.toLong() ?: 0L).coerceIn(0L, 10_000_000_000L) * 1000
            return SharedPoint(name, s("t")?.take(16) ?: "other", lat, lon, s("s")?.take(16) ?: "unknown", confirmed, s("o")?.take(MAX_NOTE) ?: "")
        }
    }
}

/**
 * F6e: an OffArk sender may put their public key (their contact card, as in `lxma://`) in
 * CUSTOM_META["pk"] of a message. It travels inside the encryption, so only the recipient sees it.
 */
object SenderKey {
    const val META = "pk"

    /**
     * The sender's key carried in the message, if it is really theirs: its address is the message's
     * source and it verifies the message's signature. Null otherwise (or not included).
     */
    fun of(m: LxOpened): ByteArray? {
        val pk = (m.fields[LxField.CUSTOM_META.toLong()] as? Map<*, *>)?.get(META) as? ByteArray ?: return null
        if (pk.size != 64 || !Lxmf.deliveryAddress(pk).contentEquals(m.source) || m.signature.size != 64) return null
        return pk.takeIf { runCatching { LxCrypto.ed25519Verify(it.copyOfRange(32, 64), m.signedPart, m.signature) }.getOrDefault(false) }
    }
}
