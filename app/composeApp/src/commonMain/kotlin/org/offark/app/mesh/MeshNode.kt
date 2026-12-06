package org.offark.app.mesh

import org.offark.app.messages.LxField
import org.offark.app.messages.LxIdentity
import org.offark.app.messages.LxOpened
import org.offark.app.messages.LxReadResult
import org.offark.app.messages.Lxmf

/** Settings switches (DM4: both on by default). */
class MeshSettings(
    /** Ask for receipts on my messages, and reveal receipts for messages I receive. */
    val receipts: Boolean = true,
    /** Mark my bit in the anonymous counter of what I carry or send. */
    val counter: Boolean = true,
)

/**
 * A phone in the mesh: its LXMF identity (to recognise its own messages), what it holds
 * ([MuleBox]) and the per-peer limits ([PeerGate]). Implements [SyncPeer] for [OamSession].
 *
 * [onMessage] receives each new message addressed to us (already decrypted and checked by the
 * existing LXMF reader); it returns false if it was already known.
 */
class MeshNode(
    val identity: LxIdentity,
    val box: MuleBox,
    var settings: MeshSettings = MeshSettings(),
    private val knownKey: (ByteArray) -> ByteArray? = { null },
    private val onMessage: (LxOpened, Envelope) -> Boolean = { _, _ -> true },
    /** Notices of the Tablón (F11): their own box, policy and quota. */
    val board: BoardBox = BoardBox(),
) : SyncPeer {
    val gate = PeerGate()

    fun session(initiator: Boolean, config: SessionConfig = SessionConfig.NORMAL) = OamSession(initiator, this, config)

    // ------------------------------------------------------------------ SyncPeer

    override fun syncIds(): List<ByteArray> = box.syncIds() + board.syncIds()
    override val itemCount: Int get() = box.itemCount + board.size
    override fun outgoing(peerHas: (ByteArray) -> Boolean, now: Long) = box.outgoing(peerHas, MeshDay.of(now))
    override fun boardOutgoing(peerHas: (ByteArray) -> Boolean, now: Long) = board.outgoing(peerHas, MeshDay.of(now))
    override fun sketchUpdates(peerHas: (ByteArray) -> Boolean, limit: Int) = box.sketchUpdates(peerHas, limit)
    override fun mergeSketch(idPrefix: ByteArray, sketch: ByteArray, now: Long) { box.mergeSketch(idPrefix, sketch, now) }
    override fun handed(ids: List<ByteArray>) = box.handed(ids)

    override fun offer(env: Envelope, now: Long): Offer {
        if (env.type == Envelope.TYPE_BOARD) return board.offer(env, now)
        val o = box.offer(env, now) { dest -> dest.contentEquals(identity.address) }
        if (o !is Offer.ForMe) return o
        return when (val r = Lxmf.read(env.body, identity, knownKey)) {
            is LxReadResult.Mine -> {
                onMessage(r.message, env)
                box.deliveredToMe(env, MeshCompose.ackSecretOf(r.message), settings.receipts, now)
                o
            }
            // Addressed to us but it does not open: nobody else can read it either.
            else -> Offer.Rejected("corrupt")
        }
    }
}

/**
 * Per-peer limits (§3.6): one session per ephemeral id every 10 minutes, at most 4 links at once.
 * The ephemeral id rotates every 15 min, so this is a rate limit, not tracking.
 */
class PeerGate(private val minIntervalMs: Long = 10 * 60_000L, private val maxLinks: Int = 4) {
    private val last = HashMap<String, Long>()
    var active = 0
        private set

    fun tryOpen(peerEphemeralId: ByteArray, now: Long): Boolean {
        last.entries.removeAll { now - it.value >= minIntervalMs }
        val k = peerEphemeralId.key()
        if (active >= maxLinks || k in last) return false
        last[k] = now
        active++
        return true
    }

    fun close() { if (active > 0) active-- }
}

/**
 * Building and reading the parts of a message that matter to the mesh. The receipt secret goes in
 * FIELD_CUSTOM_META ("ack"); everything else in the LXMF message is unchanged.
 */
object MeshCompose {
    class Out(val envelope: Envelope, val messageId: ByteArray, val ackSecret: ByteArray?)

    /** Adds the receipt secret to the LXMF fields (CUSTOM_META map, created if missing). */
    fun withAckSecret(fields: Map<Any, Any?>, secret: ByteArray): LinkedHashMap<Any, Any?> {
        val out = LinkedHashMap(fields)
        @Suppress("UNCHECKED_CAST")
        val meta = LinkedHashMap((fields[LxField.CUSTOM_META] as? Map<Any, Any?>) ?: emptyMap())
        meta[Receipts.META_KEY] = secret
        out[LxField.CUSTOM_META] = meta
        return out
    }

    fun ackSecretOf(m: LxOpened): ByteArray? =
        ((m.fields[LxField.CUSTOM_META.toLong()] as? Map<*, *>)?.get(Receipts.META_KEY) as? ByteArray)
            ?.takeIf { it.size == Receipts.SECRET_LEN }

    /**
     * Encrypts a message from [source] to [destinationPublicKey] and wraps it in an envelope.
     * [phoneSecret] places the sender's own bit in the counter.
     */
    fun compose(
        source: LxIdentity,
        destinationPublicKey: ByteArray,
        content: String,
        nowMillis: Long,
        ttlDays: Int,
        settings: MeshSettings,
        phoneSecret: ByteArray,
        fields: Map<Any, Any?> = emptyMap(),
        title: String = "",
    ): Out {
        val secret = if (settings.receipts) Receipts.newSecret() else null
        val f = if (secret != null) withAckSecret(fields, secret) else LinkedHashMap(fields)
        val packed = Lxmf.pack(source, Lxmf.deliveryAddress(destinationPublicKey), nowMillis / 1000.0, content, title, f)
        val paper = Lxmf.paper(packed, destinationPublicKey)
        require(paper.size <= Lxmf.PAPER_MAX) { "too big" }
        return Out(wrap(paper, nowMillis, ttlDays, secret, settings.counter, phoneSecret), packed.messageId, secret)
    }

    /** Envelope for LXMF paper bytes I wrote (or that arrived without one, by QR). */
    fun wrap(paper: ByteArray, nowMillis: Long, ttlDays: Int, ackSecret: ByteArray?, counter: Boolean, phoneSecret: ByteArray): Envelope {
        val base = Envelope.message(paper, MeshDay.of(nowMillis), ttlDays, ackSecret?.let(Receipts::hashOf), if (counter) Sketch.empty() else null)
        return if (counter) base.withSketch(Sketch.withBit(base.sketch!!, Sketch.bitFor(phoneSecret, base.id))) else base
    }
}
