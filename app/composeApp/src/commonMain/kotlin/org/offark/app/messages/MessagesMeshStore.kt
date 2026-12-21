package org.offark.app.messages

import org.offark.app.mesh.MeshNews
import org.offark.app.mesh.MeshNode
import org.offark.app.mesh.MeshStore
import org.offark.app.mesh.MeshTestKit
import org.offark.app.mesh.Sketch

/**
 * The mesh service's view of Messages (docs/DISENO_MESH.md §12, last open question): holds ONE
 * [MessagesMesh.Bridge] at a time; the engine commits it when no session is running and reopens a
 * fresh one, which also picks up what the app changed meanwhile. Runs on the main thread, like the UI.
 */
object MessagesMeshStore : MeshStore {
    private var bridge: MessagesMesh.Bridge? = null

    override suspend fun open(now: Long): MeshNode? {
        bridge = null
        if (!Messages.available) return null
        if (!Messages.loaded) runCatching { Messages.load() }
        val b = MessagesMesh.open() ?: return null
        MeshTestKit.restore(b.node.box, now)
        bridge = b
        return b.node
    }

    override suspend fun commit(node: MeshNode): MeshNews {
        val b = bridge?.takeIf { it.node === node } ?: return MeshNews()
        bridge = null
        // "Borrar mis datos" (or another identity) since the snapshot: drop the results.
        if (!Messages.loaded || Messages.identity?.address?.contentEquals(node.identity.address) != true) return MeshNews()
        val sentBefore = Messages.sent.associateBy { it.id }
        val inboxBefore = Messages.inbox.mapTo(HashSet()) { it.id }
        val boardBefore = Messages.board.mapTo(HashSet()) { it.id }
        MessagesMesh.commit(b)
        val (boardLoud, boardQuiet) = BoardAlerts.classify(Tablon.entries().filter { it.item.id !in boardBefore })
        val newMessages = Messages.inbox.filter { it.id !in inboxBefore }
            .map { (Messages.senderContact(it)?.name ?: it.from.take(8)) to (it.kind == MsgKind.SOS.code) }
        val handed = ArrayList<Pair<String, Int>>()
        val delivered = ArrayList<String>()
        for (s in Messages.sent) {
            val old = sentBefore[s.id] ?: continue
            val name = Messages.contact(s.to)?.name ?: s.to.take(8)
            if (s.deliveredAt != null && old.deliveredAt == null) delivered += name
            else if (s.handed > old.handed && old.handed == 0) handed += name to s.handed
        }
        return MeshNews(newMessages, handed, delivered, boardLoud, boardQuiet)
    }

    override fun version(): Long = Messages.version
}

/** Mesh status of one of my messages (F6g): 🤝 handed, 🔁 estimated copies, ✅ delivered. */
class MeshProgress(val handed: Int, val copies: Int, val delivered: Boolean, val expired: Boolean)

fun SentItem.meshProgress(now: Long): MeshProgress {
    val copies = sketch?.let { hexToBytes(it) }?.takeIf { it.size == Sketch.BYTES }?.let(Sketch::estimate) ?: 0
    return MeshProgress(handed, copies, deliveredAt != null, deliveredAt == null && expires < now)
}
