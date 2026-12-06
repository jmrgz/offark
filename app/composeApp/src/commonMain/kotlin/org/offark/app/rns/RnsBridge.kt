package org.offark.app.rns

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import org.offark.app.messages.Ingest
import org.offark.app.messages.Lxmf
import org.offark.app.messages.Messages
import org.offark.app.platform.KeyValueStore

/**
 * Glue between a running [RnsNode] (Reticulum over Wi-Fi, platform side) and Messages: incoming
 * messages go to the inbox like a scanned QR, our pending messages go to recipients we can hear, and
 * proofs mark them ✅ entregado. Peers are shown in Messages → "Cerca por wifi".
 */
object RnsBridge {
    private const val KEY_ENABLED = "rns.wifi"
    private const val RETRY_MS = 30_000L

    /** Reticulum over Wi-Fi is on (default on: it only works while the mesh service runs). */
    var enabled by mutableStateOf(KeyValueStore.get(KEY_ENABLED) != "0"); private set
    fun updateEnabled(on: Boolean) { enabled = on; KeyValueStore.put(KEY_ENABLED, if (on) "1" else "0") }

    /** LXMF apps heard on the Wi-Fi (Sideband, MeshChat, other OffArk…). */
    var peers by mutableStateOf<List<RnsNode.Peer>>(emptyList()); internal set
    /** The Wi-Fi interface is up and listening (null = not running; false = no suitable Wi-Fi). */
    var wifiOk by mutableStateOf<Boolean?>(null); internal set

    private val lastTry = HashMap<String, Long>()

    /** Name in our announces: the one used in "Estoy bien", else "OffArk". */
    fun displayName(): String = KeyValueStore.get("board.myName")?.takeIf { it.isNotBlank() } ?: "OffArk"

    /** Our messages that can go now (recipient heard, not delivered, not tried in the last 30 s). */
    fun outgoing(node: RnsNode, now: Long): List<ByteArray> {
        if (!Messages.loaded) return emptyList()
        return Messages.sent.toList().mapNotNull { s ->
            if (s.deliveredAt != null || s.expires in 1 until now || node.peer(s.to) == null) return@mapNotNull null
            if (now - (lastTry[s.id] ?: 0) < RETRY_MS) return@mapNotNull null
            val paper = Lxmf.parseUri(s.uri) ?: return@mapNotNull null
            lastTry[s.id] = now
            node.send(paper, s.id)
        }
    }

    /**
     * Applies the node's events; returns the new messages as (sender name, is SOS) for a notification.
     */
    suspend fun handle(node: RnsNode, events: List<RnsNode.Event>): List<Pair<String, Boolean>> {
        val news = ArrayList<Pair<String, Boolean>>()
        for (e in events) when (e) {
            is RnsNode.Event.PeerHeard -> peers = node.peers()
            is RnsNode.Event.Message -> {
                if (!Messages.loaded) runCatching { Messages.load() }
                val r = runCatching { Messages.ingestNetworkPaper(e.paper) }.getOrNull()
                if (r is Ingest.NewMessage) {
                    val name = Messages.contact(r.item.from)?.name ?: node.peer(r.item.from)?.name ?: r.item.from.take(8)
                    news += name to (r.item.kind == org.offark.app.messages.MsgKind.SOS.code)
                }
            }
            is RnsNode.Event.PackedMessage -> {
                if (!Messages.loaded) runCatching { Messages.load() }
                val r = runCatching { Messages.ingestNetworkPacked(e.packed) }.getOrNull()
                if (r is Ingest.NewMessage) {
                    val name = Messages.contact(r.item.from)?.name ?: node.peer(r.item.from)?.name ?: r.item.from.take(8)
                    news += name to (r.item.kind == org.offark.app.messages.MsgKind.SOS.code)
                }
            }
            is RnsNode.Event.Delivered -> runCatching { Messages.markDelivered(e.tag) }
        }
        return news
    }

    internal fun refreshPeers(node: RnsNode?) { peers = node?.peers() ?: emptyList() }
}
