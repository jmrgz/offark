package org.offark.app.mesh

import org.offark.app.messages.toHex

/*
 * Who is around and whether to connect (docs/DISENO_MESH.md §3.2, §3.6). Pure logic, no Bluetooth:
 * the engine feeds it what the scanner saw and the result of each session.
 *
 * Rules:
 *  - only the phone with the smaller ephemeral id connects (one link per pair), unless the peer
 *    cannot be found by others (it then connects itself; see [MeshEngine]);
 *  - no connection if both summaries are equal (nothing to exchange), or if nothing changed on
 *    either side since the last successful session with that id;
 *  - after a successful session, a new one with the same id only when something changed on either
 *    side, and not before [MeshProfile.changedIntervalMs] (1 min; so a message just written does not
 *    wait 10 minutes when someone is next to you); without a summary to compare (no scan response),
 *    one session per id every [MeshProfile.minIntervalMs] (10 min in Normal);
 *  - failures back off exponentially: 5 s, 10 s, 20 s … up to 5 min (GATT 133 and friends);
 *  - fallback for the phone that does not connect (§13 "reconexión"): if the summaries have differed
 *    for [MeshProfile.changedIntervalMs] + half of it (90 s in Normal) and the other phone has not
 *    come, it connects itself (its scanner may not see my new scan response; a change is never lost);
 *  - a "connecting" mark older than [STALE_CONNECT_MS] is ignored (a lost callback must not block
 *    a phone until its id rotates).
 */
class PeerTable {
    class Peer(val key: String) {
        var handle: String = ""
        var lastSeen = 0L
        var rssi = 0
        var txPower: Int? = null
        var summary: ByteArray? = null
        var lastSessionAt: Long? = null
        var lastOk = false
        var lastPeerSummary: ByteArray? = null
        var lastMySummary: ByteArray? = null
        var failures = 0
        var backoffUntil = 0L
        var connecting = false
        var connectingSince = 0L
        /** From its advert: ephemeral id and protocol version (null if only seen without scan response). */
        var ephemeralId: ByteArray? = null
        var version: Int? = null
        /** Since when its summary and mine differ (null = equal or not compared yet). */
        var differSince: Long? = null
    }

    private val peers = LinkedHashMap<String, Peer>()

    fun get(key: String): Peer? = peers[key]

    fun seen(key: String, handle: String, summary: ByteArray?, rssi: Int, txPower: Int?, now: Long, advert: MeshAdvert? = null): Peer {
        val p = peers.getOrPut(key) { Peer(key) }
        p.handle = handle; p.lastSeen = now; p.rssi = rssi; p.txPower = txPower ?: p.txPower
        if (summary != null) p.summary = summary
        if (advert != null) { p.ephemeralId = advert.ephemeralId; p.version = advert.version }
        // Forget ids not seen for an hour (they rotate every 15 min).
        if (peers.size > 64) peers.entries.removeAll { now - it.value.lastSeen > 3_600_000 && !it.value.connecting }
        return p
    }

    /** Distinct phones seen in the last [windowMs] (an id and its MAC rotate together, so this may count one phone twice briefly). */
    fun nearby(now: Long, windowMs: Long): Int = peers.values.count { now - it.lastSeen <= windowMs }

    /** Peers seen within [windowMs] (candidates for a connection decided by a timer, not by a sighting). */
    fun recent(now: Long, windowMs: Long): List<Peer> = peers.values.filter { now - it.lastSeen <= windowMs }

    /**
     * Whether to connect to [key] now. [central] = I am the one that connects to this phone (smaller
     * id, or it cannot be compared); otherwise only the fallback above applies.
     */
    fun mayConnect(key: String, mySummary: ByteArray, now: Long, profile: MeshProfile, central: Boolean = true): Boolean {
        val p = peers[key] ?: return false
        if (p.connecting && now - p.connectingSince < STALE_CONNECT_MS) return false
        if (now < p.backoffUntil) return false
        val peerSummary = p.summary
        if (peerSummary != null && peerSummary.contentEquals(mySummary)) { p.differSince = null; return false }
        if (peerSummary != null && p.differSince == null) p.differSince = now
        if (!central) {
            // Fallback: only with a summary to compare, and once the other phone had its chance.
            val since = p.differSince ?: return false
            if (now - since < profile.changedIntervalMs + profile.changedIntervalMs / 2) return false
        }
        val last = p.lastSessionAt ?: return true
        val sameAsLast = p.lastOk && peerSummary != null && peerSummary.contentEquals(p.lastPeerSummary) &&
            mySummary.contentEquals(p.lastMySummary)
        if (sameAsLast) return false
        val wait = when {
            !p.lastOk -> 0L // the backoff above already spaces retries
            peerSummary == null -> profile.minIntervalMs // no summary (no scan response): plain rate limit
            else -> profile.changedIntervalMs
        }
        return now - last >= wait
    }

    fun connecting(key: String, now: Long = 0L) { peers[key]?.let { it.connecting = true; it.connectingSince = now } }

    fun result(key: String, ok: Boolean, mySummary: ByteArray?, now: Long) {
        val p = peers[key] ?: return
        p.connecting = false
        p.lastSessionAt = now
        p.lastOk = ok
        if (ok) {
            p.failures = 0; p.backoffUntil = 0
            p.lastPeerSummary = p.summary; p.lastMySummary = mySummary
            p.differSince = null
        } else failed(p, now)
    }

    /** The link could not be set up (GATT 133, timeout, peer busy…). */
    fun connectFailed(key: String, now: Long) {
        val p = peers[key] ?: return
        p.connecting = false
        failed(p, now)
    }

    private fun failed(p: Peer, now: Long) {
        p.failures++
        p.backoffUntil = now + backoffMs(p.failures)
    }

    companion object {
        /** A connection attempt cannot take longer than this (connect 15 s + MTU, discovery, subscribe ~20 s). */
        const val STALE_CONNECT_MS = 60_000L

        fun backoffMs(failures: Int): Long = (5_000L shl (failures - 1).coerceIn(0, 6)).coerceAtMost(300_000L)
        fun keyOf(ephemeralId: ByteArray?, handle: String): String = ephemeralId?.toHex() ?: "mac:$handle"
    }
}
