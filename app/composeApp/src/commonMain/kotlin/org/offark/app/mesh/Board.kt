package org.offark.app.mesh

import org.offark.app.messages.LxCrypto
import org.offark.app.messages.LxField
import org.offark.app.messages.LxIdentity
import org.offark.app.messages.Lxmf
import org.offark.app.messages.MsgPack
import org.offark.app.messages.SharedPoint
import org.offark.app.messages.toHex

/*
 * Local notice board ("Tablón", F11; docs/DISENO_MESH.md §5 and §14). Public notices: signed, NOT
 * encrypted, carried by every phone like messages but in their own box ([BoardBox]) and quota.
 *
 * LXMF has no board, so this is our own envelope type 3, but its body is still an LXMF message:
 *
 *   body = author public key (64) ‖ LXMF packed message
 *        = pub (64) ‖ dest (16) = Board.ADDRESS ‖ source (16) = author's lxmf.delivery address
 *          ‖ Ed25519 signature (64) ‖ msgpack [timestamp, title "", content (text), fields]
 *   fields: 0xFB CUSTOM_TYPE = "org.offark.board"
 *           0xFD CUSTOM_META = {"c": category, "d": created_day, "t": ttl_days,
 *                               ["la", "lo", "p": decimals kept], ["x": id of my notice this deletes]}
 *           0xFC CUSTOM_DATA = shared point (messages/SharedPoint.kt), optional
 *   envelope: flags = STAMP only; ttl 1..180 days (per category, see BoardCategory); stamp = proof of work over the id (below)
 *   id = SHA-256(0x03 ‖ body)
 *
 * The header's created_day / ttl_days are NOT signed by the envelope, so they are repeated inside the
 * signed meta and must match: a mule cannot stretch a notice's life. A mule can check everything:
 * the source address is derived from the included key, and the signature covers dest + source +
 * payload exactly as LXMF does (so the packed part could be fed to any LXMF reader that knows the key).
 *
 * Proof of work ("sello"): SHA-256("OffArk-board-stamp" ‖ id ‖ stamp) must start with [stampBits]
 * zero bits. Cheap to check (one hash), ~2^18 hashes to make (well under a second on a phone, measured
 * in BoardTest). Not the LXMF stamp (that one is tied to a delivery destination and costs much more).
 */

/**
 * [defaultTtlDays]: how long a notice of this kind lives unless the author picks otherwise (owner, 21 nov
 * 2026: long lives; finding family takes months; the author can renew or delete, and the age is shown).
 */
enum class BoardCategory(val key: String, val emoji: String, val color: String, val defaultTtlDays: Int) {
    PEOPLE("personas", "👪", "#C2185B", 180),
    SHELTER("refugio", "🏠", "#00897B", 90),
    NOTICE("aviso", "📢", "#546E7A", 60),
    WATER("agua", "💧", "#1E88C9", 30),
    FOOD("comida", "🍲", "#D9822B", 30),
    HELP("ayuda", "🙋", "#7B4FB0", 60),
    DANGER("peligro", "⚠️", "#D32F2F", 14),
    WANTED("buscado", "🔎", "#8D6E3F", 60),
    OFFER("oferta", "🤝", "#3E9B3E", 60);

    /** "Que suene al recibirlo" is on by default for these (the author can change it). */
    val defaultUrgent: Boolean get() = this == DANGER || this == HELP

    companion object {
        fun of(key: String?): BoardCategory? = entries.firstOrNull { it.key == key }
    }
}

/** How much of my position goes in a notice (default EXACT: in a disaster, being found matters more). */
enum class BoardPrecision(val decimals: Int?) {
    /** ~1 m (5 decimals). */
    EXACT(5),
    /** ~100 m (3 decimals). */
    APPROX(3),
    /** No location. */
    NONE(null);

    fun round(v: Double): Double {
        val d = decimals ?: return v
        var f = 1.0
        repeat(d) { f *= 10 }
        return kotlin.math.round(v * f) / f
    }
}

/** A verified (or, from my own storage, trusted) notice. */
class BoardNotice(
    val id: ByteArray,
    val authorKey: ByteArray,
    /** LXMF delivery address of the author (same as their contact address). */
    val author: ByteArray,
    val createdDay: Int,
    val ttlDays: Int,
    val timestamp: Double,
    val category: BoardCategory,
    val text: String,
    val lat: Double?,
    val lon: Double?,
    /** Decimals the author kept (5 ≈ 1 m, 3 ≈ 100 m). */
    val decimals: Int,
    /** Not a notice but the deletion ("lápida") of the author's notice with this id. */
    val deletes: ByteArray?,
    val point: SharedPoint?,
    /** The author asked receivers' phones to ring (signed "n": 1). Receivers may still mute it. */
    val urgent: Boolean = false,
) {
    val idHex: String get() = id.toHex()
    val authorHex: String get() = author.toHex()
    val expiryDay: Int get() = createdDay + ttlDays
    val isDeletion: Boolean get() = deletes != null
}

object Board {
    const val CUSTOM_TYPE = "org.offark.board"
    /** Fits the envelope's one-byte ttl; must be ≤ [Envelope.MAX_TTL_DAYS]. */
    const val MAX_TTL_DAYS = 180
    const val DEFAULT_TTL_DAYS = 60
    const val MAX_TEXT_CHARS = 280
    /** pub 64 + dest 16 + source 16 + signature 64 + the smallest payload. */
    const val MIN_BODY = 64 + 16 + 16 + 64 + 8
    /** 280 characters of emoji are ~1.1 KB; a point adds ~300 B. */
    const val MAX_BODY = 1900
    /** Own quota on every phone, apart from the messages' (5 MB). */
    const val QUOTA_BYTES = 4_000_000
    /** Anti-spam (§5): accepted per author and created day; deletions separately; alive per author. */
    const val PER_AUTHOR_PER_DAY = 5
    const val DELETIONS_PER_AUTHOR_PER_DAY = 5
    const val MAX_ALIVE_PER_AUTHOR = 20
    const val DEFAULT_STAMP_BITS = 18
    /** Leading zero bits of the stamp hash. Lowered only by tests (all phones must agree). */
    var stampBits = DEFAULT_STAMP_BITS
        internal set

    private val STAMP_TAG = "OffArk-board-stamp".encodeToByteArray()

    /** Well-known LXMF-style destination of every notice: SHA-256("offark.board")[0:16]. */
    val ADDRESS: ByteArray by lazy { LxCrypto.sha256("offark.board".encodeToByteArray()).copyOf(16) }

    fun idOf(body: ByteArray): ByteArray = LxCrypto.sha256(byteArrayOf(Envelope.TYPE_BOARD.toByte()) + body)

    fun stampValid(id: ByteArray, stamp: ByteArray?, bits: Int = stampBits): Boolean =
        stamp != null && stamp.size == Envelope.STAMP_LEN && leadingZeroBits(LxCrypto.sha256(STAMP_TAG + id + stamp)) >= bits

    /** Finds a stamp by brute force (expected 2^bits hashes). */
    fun makeStamp(id: ByteArray, bits: Int = stampBits): ByteArray {
        val buf = STAMP_TAG + id + LxCrypto.randomBytes(Envelope.STAMP_LEN)
        val off = buf.size - 8
        var n = 0L
        while (true) {
            for (i in 0 until 8) buf[off + i] = (n ushr (56 - 8 * i)).toByte()
            if (leadingZeroBits(LxCrypto.sha256(buf)) >= bits) return buf.copyOfRange(buf.size - Envelope.STAMP_LEN, buf.size)
            n++
        }
    }

    private fun leadingZeroBits(h: ByteArray): Int {
        var n = 0
        for (b in h) {
            val v = b.toInt() and 0xff
            if (v == 0) { n += 8; continue }
            var m = 0x80
            while (v and m == 0) { n++; m = m ushr 1 }
            return n
        }
        return n
    }

    /**
     * A new notice (or, with [deletes], the deletion of one of mine) signed by [author], with its
     * proof of work. [lat]/[lon] are rounded to [precision] here, before anything leaves the phone.
     */
    fun create(
        author: LxIdentity,
        category: BoardCategory,
        text: String,
        nowMillis: Long,
        ttlDays: Int = DEFAULT_TTL_DAYS,
        lat: Double? = null,
        lon: Double? = null,
        precision: BoardPrecision = BoardPrecision.EXACT,
        deletes: ByteArray? = null,
        point: SharedPoint? = null,
        bits: Int = stampBits,
        urgent: Boolean = false,
    ): Envelope {
        require(text.length <= MAX_TEXT_CHARS) { "text too long" }
        require(ttlDays in 1..MAX_TTL_DAYS)
        require(deletes == null || deletes.size == 32)
        val day = MeshDay.of(nowMillis)
        val meta = linkedMapOf<Any, Any?>("c" to category.key, "d" to day, "t" to ttlDays)
        val dec = precision.decimals
        if (lat != null && lon != null && dec != null) {
            meta["la"] = precision.round(lat); meta["lo"] = precision.round(lon); meta["p"] = dec
        }
        if (deletes != null) meta["x"] = deletes
        if (urgent && deletes == null) meta["n"] = 1
        val fields = linkedMapOf<Any, Any?>(LxField.CUSTOM_TYPE to CUSTOM_TYPE, LxField.CUSTOM_META to meta)
        if (point != null) {
            // The point's own coordinates follow the same privacy choice as the notice.
            val p = if (dec == null) null else point.copy(lat = precision.round(point.lat), lon = precision.round(point.lon))
            if (p != null) fields[LxField.CUSTOM_DATA] = p.toField()
        }
        val packed = Lxmf.pack(author, ADDRESS, nowMillis / 1000.0, text, "", fields)
        val body = author.publicKey + packed.packed
        require(body.size in MIN_BODY..MAX_BODY) { "notice too big" }
        val stamp = makeStamp(idOf(body), bits)
        return Envelope(Envelope.TYPE_BOARD, day, ttlDays, 0, null, null, stamp, body)
    }

    /**
     * Checks and reads a notice: stamp, signature, sizes, dates repeated inside, category, text.
     * [verify] = false skips the stamp and signature (only for notices read back from my own storage,
     * which were verified when they arrived). Throws [MeshFormatException].
     */
    fun parse(env: Envelope, verify: Boolean = true): BoardNotice {
        if (env.type != Envelope.TYPE_BOARD) fail("not a notice")
        val body = env.body
        if (body.size !in MIN_BODY..MAX_BODY) fail("notice size")
        if (verify && !stampValid(env.id, env.stamp)) fail("bad stamp")
        val pub = body.copyOfRange(0, 64)
        val dest = body.copyOfRange(64, 80)
        val src = body.copyOfRange(80, 96)
        val sig = body.copyOfRange(96, 160)
        val payload = body.copyOfRange(160, body.size)
        if (!dest.contentEquals(ADDRESS)) fail("not for the board")
        if (verify) {
            if (!Lxmf.deliveryAddress(pub).contentEquals(src)) fail("source does not match key")
            val hashed = dest + src + payload
            val messageId = LxCrypto.sha256(hashed)
            val ok = runCatching { LxCrypto.ed25519Verify(pub.copyOfRange(32, 64), hashed + messageId, sig) }.getOrDefault(false)
            if (!ok) fail("bad signature")
        }
        try {
            val list = MsgPack.unpack(payload) as? List<*> ?: fail("payload")
            if (list.size != 4) fail("payload size")
            val ts = (list[0] as? Number)?.toDouble() ?: fail("timestamp")
            val text = when (val c = list[2]) {
                is ByteArray -> c.decodeToString()
                is String -> c
                else -> fail("content")
            }
            if (text.length > MAX_TEXT_CHARS) fail("text too long")
            val fields = list[3] as? Map<*, *> ?: fail("fields")
            if (fields[LxField.CUSTOM_TYPE.toLong()] != CUSTOM_TYPE) fail("not a board notice")
            val meta = fields[LxField.CUSTOM_META.toLong()] as? Map<*, *> ?: fail("meta")
            val cat = BoardCategory.of(meta["c"] as? String) ?: fail("category")
            if ((meta["d"] as? Number)?.toLong() != env.createdDay.toLong()) fail("created day does not match")
            if ((meta["t"] as? Number)?.toLong() != env.ttlDays.toLong()) fail("ttl does not match")
            val la = (meta["la"] as? Number)?.toDouble()
            val lo = (meta["lo"] as? Number)?.toDouble()
            val hasLoc = la != null && lo != null
            if (la != null && lo != null && (la !in -90.0..90.0 || lo !in -180.0..180.0)) fail("coordinates")
            val dec = ((meta["p"] as? Number)?.toInt() ?: 5).coerceIn(0, 6)
            val del = meta["x"]?.let { (it as? ByteArray)?.takeIf { b -> b.size == 32 } ?: fail("deletes") }
            if (del == null && text.isBlank()) fail("empty notice")
            val point = SharedPoint.fromField(fields[LxField.CUSTOM_DATA.toLong()])
            return BoardNotice(
                env.id, pub, src, env.createdDay, env.ttlDays, ts, cat, text.trim(),
                if (hasLoc) la else null, if (hasLoc) lo else null, dec, del, point,
                urgent = del == null && (meta["n"] as? Number)?.toInt() == 1,
            )
        } catch (e: MeshFormatException) {
            throw e
        } catch (e: Exception) {
            // msgpack errors, casts: a notice can never crash the mesh
            fail("bad notice: ${e::class.simpleName}")
        }
    }
}

class HeldNotice(val env: Envelope, val notice: BoardNotice, val receivedAt: Long, val own: Boolean) {
    val id: ByteArray get() = env.id
}

/**
 * The notices this phone holds and carries, with the board's own policy (§5, §14):
 *  - verified on arrival (stamp + signature), deduplicated by id, dropped when expired (≤ 7 days);
 *  - per author: ≤ [Board.PER_AUTHOR_PER_DAY] notices per created day, ≤ [Board.DELETIONS_PER_AUTHOR_PER_DAY]
 *    deletions, ≤ [Board.MAX_ALIVE_PER_AUTHOR] alive;
 *  - a deletion removes the author's notice and stays (so the notice is never accepted again) until it expires;
 *  - authors hidden on this phone ("Ocultar a este autor") are neither shown nor carried;
 *  - own quota ([Board.QUOTA_BYTES]); eviction: oldest first, then the most travelled; mine never.
 */
class BoardBox(var quotaBytes: Int = Board.QUOTA_BYTES, hiddenAuthors: Set<String> = emptySet()) {
    private val notices = LinkedHashMap<String, HeldNotice>()
    /** Notice id -> authors of deletions naming it (only the notice's own author's counts). */
    private val deletedBy = HashMap<String, MutableSet<String>>()
    var hidden: Set<String> = hiddenAuthors
        private set
    /** Ids of notices that arrived (accepted) since the box was opened: "new on the board". */
    val arrived = ArrayList<String>()

    val held: Collection<HeldNotice> get() = notices.values
    val bytes: Int get() = notices.values.filter { !it.own }.sumOf { it.env.encodedSize }
    val size: Int get() = notices.size

    fun notice(id: ByteArray): HeldNotice? = notices[id.toHex()]

    /** Restores state from storage: no checks besides indexing. */
    fun restore(h: HeldNotice) {
        notices[h.id.toHex()] = h
        h.notice.deletes?.let { deletedBy.getOrPut(it.toHex()) { HashSet(1) } += h.notice.authorHex }
    }

    /** A notice or deletion I wrote. */
    fun addOwn(env: Envelope, now: Long): HeldNotice {
        val n = Board.parse(env, verify = false)
        val h = HeldNotice(env, n, now, own = true)
        n.deletes?.let { applyDeletion(it.toHex(), n.authorHex) }
        restore(h)
        return h
    }

    fun hide(author: String) {
        hidden = hidden + author
        notices.values.filter { it.notice.authorHex == author && !it.own }.map { it.id.toHex() }.forEach { notices.remove(it) }
    }

    private fun applyDeletion(target: String, author: String) {
        deletedBy.getOrPut(target) { HashSet(1) } += author
        val t = notices[target] ?: return
        if (t.notice.authorHex == author) notices.remove(target)
    }

    fun offer(env: Envelope, now: Long): Offer {
        if (env.type != Envelope.TYPE_BOARD) return Offer.Rejected("not a notice")
        val today = MeshDay.of(now)
        if (env.isExpired(today)) return Offer.Rejected("expired")
        if (env.createdDay > today + 1) return Offer.Rejected("future date")
        val k = env.id.toHex()
        if (k in notices) return Offer.Duplicate
        if (env.hops >= Envelope.MAX_HOPS) return Offer.Rejected("too many hops")
        val n = try { Board.parse(env) } catch (e: MeshFormatException) { return Offer.Rejected("invalid notice") }
        val author = n.authorHex
        if (author in hidden) return Offer.Rejected("hidden author")
        if (deletedBy[k]?.contains(author) == true) return Offer.Duplicate
        val mine = notices.values.filter { it.notice.authorHex == author }
        if (n.isDeletion) {
            if (mine.count { it.notice.isDeletion && it.notice.createdDay == n.createdDay } >= Board.DELETIONS_PER_AUTHOR_PER_DAY) return Offer.Rejected("rate")
            applyDeletion(n.deletes!!.toHex(), author)
        } else {
            if (mine.count { !it.notice.isDeletion && it.notice.createdDay == n.createdDay } >= Board.PER_AUTHOR_PER_DAY) return Offer.Rejected("rate")
            if (mine.count { !it.notice.isDeletion && !it.env.isExpired(today) } >= Board.MAX_ALIVE_PER_AUTHOR) return Offer.Rejected("rate")
        }
        notices[k] = HeldNotice(env.withHops(env.hops + 1), n, now, own = false)
        trimToQuota(today)
        if (k !in notices) return Offer.Full
        if (!n.isDeletion) arrived += k
        return Offer.Accepted
    }

    fun syncIds(): List<ByteArray> =
        notices.values.sortedByDescending { it.env.createdDay }.map { it.id } +
            // a deleted notice is "known": the peer must not offer it again
            deletedBy.keys.filter { it !in notices }.mapNotNull { org.offark.app.messages.hexToBytes(it) }

    /** Mine first, then deletions (so they purge quickly), then the newest notices. */
    fun outgoing(peerHas: (ByteArray) -> Boolean, today: Int): Sequence<Envelope> =
        notices.values.asSequence()
            .sortedWith(compareByDescending<HeldNotice> { it.own }.thenByDescending { it.notice.isDeletion }.thenByDescending { it.env.createdDay })
            .map { it.env }.filter { !it.isExpired(today) && !peerHas(it.id) }

    fun purgeExpired(today: Int) {
        notices.values.filter { it.env.isExpired(today) }.map { it.id.toHex() }.forEach { notices.remove(it) }
        // Remember deletions only while some deletion notice is held (they expire with it).
        val alive = notices.values.mapNotNull { it.notice.deletes?.toHex() }.toSet()
        deletedBy.keys.retainAll(alive)
    }

    fun trimToQuota(today: Int) {
        if (bytes <= quotaBytes) return
        purgeExpired(today)
        var b = bytes
        val order = notices.values.filter { !it.own }
            .sortedWith(compareBy<HeldNotice> { it.env.createdDay }.thenByDescending { it.env.hops }.thenBy { it.receivedAt })
        for (h in order) {
            if (b <= quotaBytes) break
            notices.remove(h.id.toHex())
            b -= h.env.encodedSize
        }
    }
}
