package org.offark.app.mesh

import org.offark.app.messages.hexToBytes
import org.offark.app.messages.toHex

/*
 * What a phone holds for the mesh, and the mule policy (docs/DISENO_MESH.md §3.5, §3.6, §4):
 * epidemic with limits. Pure logic, no storage: the app maps it to/from the Messages JSON
 * (CarriedItem / SentItem / receipts), the simulator keeps it in memory.
 *
 *  - own messages (mine, not yet delivered): never count toward the quota, always offered first;
 *  - carried messages (for others): share the carry quota (5 MB by default, DM6);
 *  - receipts: their own quota (10 % of the carry quota), mine (I am the recipient) never evicted;
 *  - tombstones: tids already delivered (receipt verified against the hash, or delivered to me), so
 *    the message is neither accepted again nor asked for (they go in the sync filter).
 *
 * Eviction when space is needed: expired -> most spread (highest counter) -> oldest -> without stamp.
 */

class MuleConfig(
    val quotaBytes: Int = 5_000_000,
    val receiptQuotaBytes: Int = quotaBytes / 10,
    /** "Contar en cuántos móviles está" (DM4, default on): mark my bit in the sketch. */
    val counter: Boolean = true,
)

class HeldMessage(
    var env: Envelope,
    val receivedAt: Long,
    /** Mine: I wrote it. [ackSecret] then is the receipt secret I hid inside it, if any. */
    val own: Boolean,
    val ackSecret: ByteArray? = null,
    /** Sessions that completed after I gave it to someone (🤝). */
    var handed: Int = 0,
    var sketchChangedAt: Long = receivedAt,
) {
    val id: ByteArray get() = env.id
}

class HeldReceipt(
    val env: Envelope,
    val receivedAt: Long,
    /** I am the recipient and emitted it. */
    val own: Boolean,
    /** Checked against the hash of a message I held (or my own). */
    var verified: Boolean,
)

sealed interface MuleEvent {
    /** One of my messages was delivered (✅). */
    data class Delivered(val tid: String) : MuleEvent
    /** A carried copy was dropped because its receipt arrived. */
    data class Purged(val tid: String) : MuleEvent
    data class Evicted(val tid: String) : MuleEvent
    data class Expired(val tid: String) : MuleEvent
    /** The counter of one of my messages grew (🔁). */
    data class SketchChanged(val tid: String) : MuleEvent
}

sealed interface Offer {
    data object Accepted : Offer
    data object Duplicate : Offer
    /** Addressed to this phone: the caller opens it (and calls [MuleBox.deliveredToMe]). */
    data class ForMe(val env: Envelope) : Offer
    /** A receipt for one of my messages. */
    data object DeliveredMine : Offer
    data object Full : Offer
    data class Rejected(val reason: String) : Offer
}

class MuleBox(val phoneSecret: ByteArray, var config: MuleConfig = MuleConfig()) {
    private val messages = LinkedHashMap<String, HeldMessage>()
    private val byPrefix = HashMap<String, String>()
    private val receipts = LinkedHashMap<String, HeldReceipt>()
    private val receiptsByTid = HashMap<String, MutableList<String>>()
    private val tombstones = LinkedHashMap<String, Int>()
    val events = ArrayList<MuleEvent>()

    // ---------------------------------------------------------------- views

    val heldMessages: Collection<HeldMessage> get() = messages.values
    val heldReceipts: Collection<HeldReceipt> get() = receipts.values
    /** tid (hex) -> last day to remember it. */
    val tombstoneDays: Map<String, Int> get() = tombstones

    fun message(tid: ByteArray): HeldMessage? = messages[tid.key()]
    fun hasTombstone(tid: ByteArray) = tid.key() in tombstones

    val carriedBytes: Int get() = messages.values.filter { !it.own }.sumOf { it.env.encodedSize }
    val receiptBytes: Int get() = receipts.values.filter { !it.own }.sumOf { it.env.encodedSize }
    val itemCount: Int get() = messages.size + receipts.size

    // ---------------------------------------------------------------- loading

    /** Restores state (from storage): no policy is applied besides indexing. */
    fun restoreMessage(h: HeldMessage) { put(h) }

    fun restoreReceipt(r: HeldReceipt) { putReceipt(r) }

    fun restoreTombstone(tid: String, untilDay: Int) { tombstones[tid] = untilDay }

    private fun put(h: HeldMessage) {
        val k = h.id.key()
        messages[k] = h
        byPrefix[k.substring(0, 16)] = k
    }

    private fun remove(k: String): HeldMessage? {
        val h = messages.remove(k) ?: return null
        byPrefix.remove(k.substring(0, 16))
        return h
    }

    private fun putReceipt(r: HeldReceipt) {
        val k = r.env.id.key()
        receipts[k] = r
        receiptsByTid.getOrPut(r.env.receiptTid.key()) { ArrayList(1) }.add(k)
    }

    private fun removeReceipt(k: String) {
        val r = receipts.remove(k) ?: return
        val t = r.env.receiptTid.key()
        receiptsByTid[t]?.let { it.remove(k); if (it.isEmpty()) receiptsByTid.remove(t) }
    }

    private fun tombstone(tid: String, untilDay: Int) {
        tombstones[tid] = maxOf(untilDay, tombstones[tid] ?: 0)
        // Bounded: junk plus its own valid receipt makes a tombstone, and a peer could send thousands. The ones that
        // end soonest go first.
        if (tombstones.size > MAX_TOMBSTONES) {
            tombstones.entries.sortedBy { it.value }.take(tombstones.size - MAX_TOMBSTONES).map { it.key }.forEach { tombstones.remove(it) }
        }
    }

    // ---------------------------------------------------------------- own messages

    /** A message I wrote (it already carries my bit if the counter is on). */
    fun addOwn(env: Envelope, ackSecret: ByteArray?, now: Long) {
        require(env.type == Envelope.TYPE_MESSAGE)
        put(HeldMessage(env, now, own = true, ackSecret = ackSecret))
    }

    /** My sketch bit for [tid], if the counter is on. */
    fun markMine(sketch: ByteArray?, tid: ByteArray): ByteArray? =
        if (sketch == null || !config.counter) sketch else Sketch.withBit(sketch, Sketch.bitFor(phoneSecret, tid))

    // ---------------------------------------------------------------- receiving

    /** Applies the mule policy to an envelope from a peer (or from a QR/USB). */
    fun offer(env: Envelope, now: Long, isForMe: (ByteArray) -> Boolean): Offer {
        val today = MeshDay.of(now)
        if (env.isExpired(today)) return Offer.Rejected("expired")
        if (env.createdDay > today + 1) return Offer.Rejected("future date")
        return when (env.type) {
            Envelope.TYPE_MESSAGE -> offerMessage(env, now, isForMe)
            Envelope.TYPE_RECEIPT -> offerReceipt(env, now)
            else -> Offer.Rejected("not for the mule box") // board notices go to BoardBox (MeshNode)
        }
    }

    private fun offerMessage(env: Envelope, now: Long, isForMe: (ByteArray) -> Boolean): Offer {
        val k = env.id.key()
        if (k in tombstones) return Offer.Duplicate
        // For me: before looking at receipts. The ackHash travels unsigned, so a peer holding the message could send
        // a receipt it made up plus the message with a matching hash, and the receipt check below would bury it here,
        // at its destination. Messages for me are never held, so here a tombstone only comes from deliveredToMe.
        // (Hops do not matter any more: it has arrived.)
        if (isForMe(env.destination)) return Offer.ForMe(env)
        messages[k]?.let { held ->
            mergeSketchInto(held, env.sketch, now)
            return Offer.Duplicate
        }
        receiptsByTid[k]?.toList()?.forEach { rk ->
            val r = receipts[rk] ?: return@forEach
            if (Receipts.matches(r.env, env.id, env.ackHash)) {
                r.verified = true
                tombstone(k, env.expiryDay)
                return Offer.Duplicate
            }
        }
        if (env.hops >= Envelope.MAX_HOPS) return Offer.Rejected("too many hops")
        // The same limit on the sketch of a first copy: an implausible one starts again from my bit
        val incoming = env.sketch?.let { if (Sketch.popCount(it) > MAX_BITS) Sketch.empty() else it }
        val stored = env.withHops(env.hops + 1).withSketch(markMine(incoming, env.id))
        put(HeldMessage(stored, now, own = false))
        trimToQuota(MeshDay.of(now))
        return if (k in messages) Offer.Accepted else Offer.Full
    }

    private fun offerReceipt(env: Envelope, now: Long): Offer {
        val k = env.id.key()
        if (k in receipts) return Offer.Duplicate
        val tid = env.receiptTid.key()
        val held = messages[tid]
        val verified = held != null && Receipts.matches(env, held.id, held.env.ackHash)
        if (held == null && tid in tombstones && receiptsByTid[tid].orEmpty().any { receipts[it]?.verified == true }) {
            // Already purged with a valid receipt: keep only one.
            return Offer.Duplicate
        }
        putReceipt(HeldReceipt(env.withHops(minOf(env.hops + 1, Envelope.MAX_HOPS)), now, own = false, verified = verified))
        var result: Offer = Offer.Accepted
        if (verified) {
            remove(tid)
            tombstone(tid, env.expiryDay)
            if (held!!.own) { events += MuleEvent.Delivered(tid); result = Offer.DeliveredMine }
            else events += MuleEvent.Purged(tid)
        }
        trimReceipts()
        return if (k in receipts) result else Offer.Full
    }

    /**
     * A message for me was opened. Remembers it (never accepted or asked for again) and, if the
     * sender asked for a receipt and [sendReceipt], emits it: it then spreads like any item.
     */
    fun deliveredToMe(env: Envelope, ackSecret: ByteArray?, sendReceipt: Boolean, now: Long): Envelope? {
        tombstone(env.id.key(), env.expiryDay)
        if (!sendReceipt || ackSecret == null || ackSecret.size != Receipts.SECRET_LEN) return null
        // Only if the envelope's hash matches: otherwise the receipt would purge nothing anyway.
        if (env.ackHash == null || !constantTimeEquals(Receipts.hashOf(ackSecret), env.ackHash)) return null
        val receipt = Envelope.receipt(env.id, ackSecret, env.createdDay, env.ttlDays)
        if (receipt.id.key() !in receipts) putReceipt(HeldReceipt(receipt, now, own = true, verified = true))
        return receipt
    }

    // ---------------------------------------------------------------- counter

    private fun mergeSketchInto(held: HeldMessage, sketch: ByteArray?, now: Long): Boolean {
        val mine = held.env.sketch ?: return false
        if (sketch == null) return false
        val merged = Sketch.or(mine, sketch)
        if (merged.contentEquals(mine)) return false
        // A sketch is unsigned: one with (nearly) every bit set would mark the message as "everywhere already", so
        // every phone would evict it first and its sender would read "~600 phones". Real ones grow a few bits at a time.
        if (Sketch.popCount(merged) - Sketch.popCount(mine) > MAX_NEW_BITS || Sketch.popCount(merged) > MAX_BITS) return false
        held.env = held.env.withSketch(merged)
        held.sketchChangedAt = now
        if (held.own) events += MuleEvent.SketchChanged(held.id.key())
        return true
    }

    /** A peer's sketch for a message we both hold, by the 8-byte id prefix. */
    fun mergeSketch(idPrefix: ByteArray, sketch: ByteArray, now: Long): Boolean {
        if (idPrefix.size != 8 || sketch.size != Sketch.BYTES) return false
        val k = byPrefix[idPrefix.toHex()] ?: return false
        return mergeSketchInto(messages[k] ?: return false, sketch, now)
    }

    /** Recently changed sketches of messages the peer also holds (so the counter flows back to the sender). */
    fun sketchUpdates(peerHas: (ByteArray) -> Boolean, limit: Int): List<Pair<ByteArray, ByteArray>> =
        messages.values.asSequence().filter { it.env.sketch != null && peerHas(it.id) }
            .sortedByDescending { it.sketchChangedAt }.take(limit)
            .map { it.id.copyOf(8) to it.env.sketch!! }.toList()

    // ---------------------------------------------------------------- sending

    /** Ids for the sync filter, most relevant first: what I hold plus what I know was delivered. */
    fun syncIds(): List<ByteArray> {
        val out = ArrayList<Pair<Int, ByteArray>>(messages.size + receipts.size + tombstones.size)
        messages.values.forEach { out += it.env.createdDay to it.id }
        receipts.values.forEach { out += it.env.createdDay to it.env.id }
        // Tombstones after what I hold (a flood of them must not push my own ids out of the filter)
        tombstones.forEach { (t, until) -> if (t !in messages) hexToBytes(t)?.let { out += (until - TOMBSTONE_RANK) to it } }
        return out.sortedByDescending { it.first }.map { it.second }
    }

    /**
     * What to give a peer that does not have it, in order (§3.3): my messages, receipts, then the
     * least spread, newest first. Expired items are skipped.
     */
    fun outgoing(peerHas: (ByteArray) -> Boolean, today: Int): Sequence<Envelope> {
        val own = messages.values.asSequence().filter { it.own }.sortedByDescending { it.env.createdDay }.map { it.env }
        val recs = receipts.values.asSequence().sortedWith(compareByDescending<HeldReceipt> { it.own }.thenByDescending { it.env.createdDay }).map { it.env }
        val carried = messages.values.asSequence().filter { !it.own }
            .sortedWith(compareBy<HeldMessage> { it.env.sketch?.let(Sketch::popCount) ?: 0 }.thenByDescending { it.env.createdDay })
            .map { it.env }
        return (own + recs + carried).filter { !it.isExpired(today) && !peerHas(it.id) }
    }

    fun handed(ids: List<ByteArray>) {
        for (id in ids) messages[id.key()]?.let { it.handed++ }
    }

    // ---------------------------------------------------------------- housekeeping

    fun purgeExpired(today: Int) {
        messages.values.filter { it.env.isExpired(today) }.forEach { remove(it.id.key()); events += MuleEvent.Expired(it.id.key()) }
        receipts.values.filter { it.env.isExpired(today) }.map { it.env.id.key() }.forEach { removeReceipt(it) }
        tombstones.entries.removeAll { it.value < today }
    }


    fun trimToQuota(today: Int) {
        if (carriedBytes <= config.quotaBytes) return
        purgeExpired(today)
        var bytes = carriedBytes
        if (bytes <= config.quotaBytes) return
        val order = evictionOrder(messages.values.filter { !it.own }, { it.env.sketch?.let(Sketch::popCount) ?: 0 },
            { it.env.createdDay }, { it.env.stamp != null }, { it.receivedAt })
        for (h in order) {
            if (bytes <= config.quotaBytes) break
            remove(h.id.key())
            bytes -= h.env.encodedSize
            events += MuleEvent.Evicted(h.id.key())
        }
    }

    private fun trimReceipts() {
        var bytes = receiptBytes
        if (bytes <= config.receiptQuotaBytes) return
        // Unverified first (they purge nothing I hold), then the ones that expire soonest.
        for (r in receipts.values.filter { !it.own }.sortedWith(compareBy<HeldReceipt> { it.verified }.thenBy { it.env.expiryDay })) {
            if (bytes <= config.receiptQuotaBytes) break
            removeReceipt(r.env.id.key())
            bytes -= r.env.encodedSize
        }
    }

    companion object {
        /** Tombstones kept at most (each is a 64-character key and a day). */
        const val MAX_TOMBSTONES = 20_000
        /** Most bits one merge may add, and most bits a sketch may have, before it is taken as forged (of 128). */
        const val MAX_NEW_BITS = 32
        const val MAX_BITS = 96
        /** Days subtracted from a tombstone's end day in [syncIds], so it ranks after every held item. */
        private const val TOMBSTONE_RANK = 100_000
        /**
         * Carried messages in eviction order, first = first to go (§3.5): most spread (counter),
         * then oldest, then without a stamp, then the one received first. Shared with Messages.
         */
        fun <T> evictionOrder(items: List<T>, popCount: (T) -> Int, createdDay: (T) -> Int, stamped: (T) -> Boolean, receivedAt: (T) -> Long): List<T> =
            items.sortedWith(compareByDescending(popCount).thenBy(createdDay).thenBy { if (stamped(it)) 1 else 0 }.thenBy(receivedAt))
    }
}
