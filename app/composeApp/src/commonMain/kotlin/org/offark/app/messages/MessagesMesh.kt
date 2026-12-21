package org.offark.app.messages

import org.offark.app.mesh.Envelope
import org.offark.app.mesh.HeldMessage
import org.offark.app.mesh.HeldReceipt
import org.offark.app.mesh.MeshDay
import org.offark.app.mesh.MeshNode
import org.offark.app.mesh.MuleBox
import org.offark.app.mesh.MuleConfig
import org.offark.app.mesh.MuleEvent
import org.offark.app.platform.nowMillis

/*
 * Bridge between the Messages store (one JSON document, docs/DISENO_COMUNICACION.md) and the mesh
 * core (org.offark.app.mesh, docs/DISENO_MESH.md). The Bluetooth service (next step) does:
 *
 *   val bridge = MessagesMesh.open() ?: return      // snapshot -> MeshNode
 *   ... run OamSessions with bridge.node ...
 *   MessagesMesh.commit(bridge)                       // results -> Messages, saved
 *
 * Changes made in the app meanwhile (a QR scanned, an item deleted) are kept: commit only
 * replaces what the snapshot contained.
 */
object MessagesMesh {
    class Bridge internal constructor(val node: MeshNode, internal val baseCarried: Set<String>, internal val baseReceipts: Set<String>,
                                      internal val baseHanded: Map<String, Int>, internal val baseBoard: Set<String> = emptySet()) {
        internal val arrived = ArrayList<LxOpened>()
    }

    /** Last millisecond of the envelope's expiry day. */
    fun expiresMillis(env: Envelope): Long = MeshDay.startMillis(env.expiryDay + 1) - 1

    fun carriedItem(env: Envelope, receivedAt: Long, uri: String = Lxmf.toUri(env.body), handed: Int = 0) = CarriedItem(
        tid = env.id.toHex(), dest = env.destination.toHex(), uri = uri, receivedAt = receivedAt,
        expires = expiresMillis(env), createdDay = env.createdDay, ttlDays = env.ttlDays, hops = env.hops,
        ackHash = env.ackHash?.toHex(), sketch = env.sketch?.toHex(), stamp = env.stamp?.toHex(),
        bytes = env.encodedSize, handed = handed,
    )

    /** The envelope of a carried item; items from before the mesh get one from their dates. */
    fun envelopeOf(c: CarriedItem): Envelope? = runCatching {
        val paper = Lxmf.parseUri(c.uri) ?: return null
        val created = c.createdDay ?: MeshDay.of(c.receivedAt)
        val ttl = c.ttlDays ?: (MeshDay.of(c.expires) - created)
        Envelope(Envelope.TYPE_MESSAGE, created, ttl.coerceIn(1, Envelope.MAX_TTL_DAYS), c.hops.coerceIn(0, Envelope.MAX_HOPS),
            c.ackHash?.let { hexToBytes(it) }, c.sketch?.let { hexToBytes(it) }, c.stamp?.let { hexToBytes(it) }, paper)
    }.getOrNull()

    /** The envelope of one of my messages (null once delivered); messages from before the mesh get one. */
    fun envelopeOf(s: SentItem): Envelope? = runCatching {
        if (s.deliveredAt != null) return null
        val paper = Lxmf.parseUri(s.uri) ?: return null
        val created = s.createdDay ?: MeshDay.of(s.sentAt)
        val ttl = s.ttlDays ?: (MeshDay.of(s.expires) - created)
        val ackHash = s.ackSecret?.let { hexToBytes(it) }?.let { org.offark.app.mesh.Receipts.hashOf(it) }
        Envelope(Envelope.TYPE_MESSAGE, created, ttl.coerceIn(1, Envelope.MAX_TTL_DAYS), 0, ackHash, s.sketch?.let { hexToBytes(it) }, null, paper)
    }.getOrNull()

    /** A node with what Messages holds now. Null if messages are not loaded (or unavailable). */
    fun open(): Bridge? {
        val me = Messages.identity ?: return null
        if (!Messages.loaded || Messages.meshSecret.size != 32) return null
        val now = nowMillis()
        val today = MeshDay.of(now)
        val box = MuleBox(Messages.meshSecret, MuleConfig(quotaBytes = Messages.carryQuotaBytes, counter = Messages.meshCounter))
        val handed = HashMap<String, Int>()
        for (s in Messages.sent) {
            val env = envelopeOf(s) ?: continue
            if (env.isExpired(today)) continue
            box.restoreMessage(HeldMessage(env, s.sentAt, own = true, ackSecret = s.ackSecret?.let { hexToBytes(it) }))
            handed[env.id.toHex()] = 0
        }
        val baseCarried = HashSet<String>()
        for (c in Messages.carried) {
            val env = envelopeOf(c) ?: continue
            box.restoreMessage(HeldMessage(env, c.receivedAt, own = false, handed = c.handed))
            baseCarried += c.tid
            handed[c.tid] = c.handed
        }
        val baseReceipts = HashSet<String>()
        for (r in Messages.receipts) {
            val env = runCatching { Envelope.decode(hexToBytes(r.env)!!) }.getOrNull() ?: continue
            box.restoreReceipt(HeldReceipt(env, r.receivedAt, r.own, r.verified))
            baseReceipts += r.env
        }
        Messages.tombstones.forEach { (t, d) -> box.restoreTombstone(t, d) }
        box.purgeExpired(today)
        box.events.clear()
        val board = Tablon.boxFromStore(now)
        lateinit var bridge: Bridge
        val node = MeshNode(
            me, box, Messages.meshSettings,
            knownKey = { src -> Messages.contact(src.toHex())?.let { hexToBytes(it.publicKey) } },
            onMessage = { m, _ -> bridge.arrived += m; true },
            board = board,
        )
        bridge = Bridge(node, baseCarried, baseReceipts, handed, Messages.board.mapTo(HashSet()) { it.id })
        return bridge
    }

    /** Writes the results of the sessions run on [bridge] back to Messages and saves. */
    suspend fun commit(bridge: Bridge) = Messages.mutateAndSave {
        val box = bridge.node.box
        val now = nowMillis()
        // Carried: what the box holds now + what the app added since the snapshot.
        // Deleted by the user while the session ran (in the snapshot, gone from Messages now): stays deleted
        val nowCarried = Messages.carried.mapTo(HashSet()) { it.tid }
        val deleted = bridge.baseCarried.filterTo(HashSet()) { it !in nowCarried }
        val fromBox = box.heldMessages.filter { !it.own }.map { carriedItem(it.env, it.receivedAt, handed = it.handed) }
            .filter { it.tid !in deleted }
        val boxTids = fromBox.mapTo(HashSet()) { it.tid }
        val added = Messages.carried.filter { it.tid !in bridge.baseCarried && it.tid !in boxTids && !box.hasTombstone(hexToBytes(it.tid)!!) }
        val keptUris = Messages.carried.associate { it.tid to it.uri }
        val carried = (fromBox.map { c -> keptUris[c.tid]?.let { c.copy(uri = it) } ?: c } + added).sortedByDescending { it.receivedAt }
        Messages.carried.clear(); Messages.carried.addAll(carried)
        // Receipts and tombstones
        val receipts = box.heldReceipts.map { ReceiptItem(it.env.encode().toHex(), it.receivedAt, it.own, it.verified) }
        val boxReceipts = receipts.mapTo(HashSet()) { it.env }
        val newReceipts = Messages.receipts.filter { it.env !in bridge.baseReceipts && it.env !in boxReceipts }
        Messages.receipts.clear(); Messages.receipts.addAll(receipts + newReceipts)
        box.tombstoneDays.forEach { (t, d) -> Messages.tombstones[t] = maxOf(d, Messages.tombstones[t] ?: 0) }
        // My messages: handed (🤝), counter (🔁), delivered (✅)
        val delivered = box.events.filterIsInstance<MuleEvent.Delivered>().mapTo(HashSet()) { it.tid }
        for (i in Messages.sent.indices) {
            val s = Messages.sent[i]
            val tid = s.tid ?: envelopeOf(s)?.id?.toHex() ?: continue
            val held = box.message(hexToBytes(tid)!!)
            var u = s
            if (held != null) {
                val more = held.handed - (bridge.baseHanded[tid] ?: 0)
                if (more > 0) u = u.copy(handed = u.handed + more, handedAt = now)
                held.env.sketch?.toHex()?.let { if (it != u.sketch) u = u.copy(sketch = it) }
            }
            if (tid in delivered && u.deliveredAt == null) u = u.copy(deliveredAt = now)
            if (u.tid == null) u = u.copy(tid = tid)
            if (u != s) Messages.sent[i] = u
        }
        // Tablón (F11)
        val board = Tablon.merged(bridge.node.board, bridge.baseBoard)
        Messages.board.clear(); Messages.board.addAll(board)
        // Messages for me
        val fresh = bridge.arrived.count { Messages.receiveFromMesh(it) }
        box.events.clear()
        fresh
    }
}
