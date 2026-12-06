package org.offark.app.mesh

/*
 * One OAM v1 encounter between two phones (docs/DISENO_MESH.md §3.2-§3.3), as a transport-agnostic
 * state machine ("sans I/O"): feed it frames and clock ticks, send the frames it returns.
 * The Bluetooth layer (next step) only moves frames; OamLink.run drives it over a suspending pipe.
 *
 *   initiator                                   responder
 *   HS1  Noise -> e, "OAM" min max          ->
 *                                            <-  HS2  Noise <- e, ee, chosen version (encrypted)
 *   then both, encrypted (DATA records), full duplex:
 *   HELLO  version, caps, items held, max items/bytes I accept
 *   FILTER GCS of what I hold, salted with the handshake hash
 *   ... on the peer's FILTER: SKETCHES (counters of shared items), ITEM x n (what it lacks), DONE
 *   ... on the peer's DONE: FIN (everything you sent arrived)
 *   complete when DONE and FIN went both ways; then the link is closed.
 *
 * Errors: anything malformed, a bad tag, a limit exceeded or a timeout ends the session (FAILED)
 * without touching what was already stored; a malformed ITEM alone is skipped (3 strikes and out).
 */

/** What the session needs from the phone (implemented by [MeshNode]). */
interface SyncPeer {
    fun syncIds(): List<ByteArray>
    val itemCount: Int
    fun outgoing(peerHas: (ByteArray) -> Boolean, now: Long): Sequence<Envelope>
    /** Notices of the Tablón (envelope type 3): only sent to peers that announce [OamSession.CAP_BOARD]. */
    fun boardOutgoing(peerHas: (ByteArray) -> Boolean, now: Long): Sequence<Envelope> = emptySequence()
    fun sketchUpdates(peerHas: (ByteArray) -> Boolean, limit: Int): List<Pair<ByteArray, ByteArray>>
    fun mergeSketch(idPrefix: ByteArray, sketch: ByteArray, now: Long)
    fun offer(env: Envelope, now: Long): Offer
    /** Called once the peer confirmed (FIN) it received these items. */
    fun handed(ids: List<ByteArray>)
}

class SessionConfig(
    /** Link payload per frame (ATT MTU - 3). */
    val frameSize: Int = 182,
    val maxItemsIn: Int = 500,
    val maxBytesIn: Int = 256_000,
    val maxItemsOut: Int = 500,
    val maxBytesOut: Int = 256_000,
    val handshakeTimeoutMs: Long = 10_000,
    val sessionTimeoutMs: Long = 30_000,
    val idleTimeoutMs: Long = 10_000,
    val maxSketchUpdates: Int = 128,
    val minVersion: Int = 1,
    val maxVersion: Int = OamSession.VERSION,
    /** Capabilities announced in HELLO ([OamSession.CAP_BOARD]); tests use 0 to play a build from before the Tablón. */
    val caps: Int = OamSession.CAPS,
) {
    init { require(frameSize >= OamRecord.MIN_FRAME && minVersion in 1..maxVersion) }

    companion object {
        /** "Normal" mode, screen off (§3.2 budget: 30 s, 256 KB each way). */
        val NORMAL = SessionConfig()
        /** "Activo" (app open): no practical cap. */
        val ACTIVE = SessionConfig(maxItemsIn = 10_000, maxBytesIn = 30_000_000, maxItemsOut = 10_000, maxBytesOut = 30_000_000,
            sessionTimeoutMs = 600_000, idleTimeoutMs = 20_000)
    }
}

class SessionStats {
    var itemsSent = 0; internal set
    var bytesSent = 0; internal set
    var itemsAccepted = 0; internal set
    var duplicates = 0; internal set
    var rejected = 0; internal set
    var forMe = 0; internal set
    var receiptsForMine = 0; internal set
    var bytesIn = 0; internal set
    var framesIn = 0; internal set
    var framesOut = 0; internal set
    override fun toString() = "sent=$itemsSent/${bytesSent}B accepted=$itemsAccepted dup=$duplicates rejected=$rejected forMe=$forMe receipts=$receiptsForMine"
}

class OamSession(
    val initiator: Boolean,
    private val peer: SyncPeer,
    private val config: SessionConfig = SessionConfig.NORMAL,
    /** Only for tests (fixed Noise ephemeral). */
    ephemeralPrivate: ByteArray? = null,
) {
    enum class State { NEW, AWAIT_HS1, AWAIT_HS2, SYNC, COMPLETE, FAILED }

    enum class Error(val code: Int) {
        VERSION(1), BUSY(2), LIMIT(3), PROTOCOL(4), TIMEOUT(5), CRYPTO(6);
        companion object { fun of(c: Int) = entries.firstOrNull { it.code == c } ?: PROTOCOL }
    }

    var state = State.NEW
        private set
    /** Why it failed; [peerError] = the peer told us. */
    var error: Error? = null
        private set
    var peerError: Boolean = false
        private set
    var version: Int = 0
        private set
    val stats = SessionStats()
    val isDone: Boolean get() = state == State.COMPLETE || state == State.FAILED

    private val noise = NoiseNN(initiator, PROLOGUE, ephemeralPrivate)
    private var send: NoiseCipherState? = null
    private var recv: NoiseCipherState? = null
    private val reader = RecordReader()
    private val out = ByteWriter(256)
    private var startedAt = 0L
    private var lastRx = 0L

    private var salt = ByteArray(0)
    private var peerMaxItems = 0
    private var peerMaxBytes = 0
    /** Capabilities the peer announced in HELLO (v1 builds before the Tablón send 0). */
    var peerCaps = 0
        private set
    private var gotHello = false
    private var gotFilter = false
    private var sentDone = false
    private var gotDone = false
    private var sentFin = false
    private var gotFin = false
    private var strikes = 0
    private val sentIds = ArrayList<ByteArray>()

    /** Starts the session; the initiator's first frames. */
    fun start(now: Long): List<ByteArray> {
        check(state == State.NEW)
        startedAt = now; lastRx = now
        if (initiator) {
            val hello = byteArrayOf('O'.code.toByte(), 'A'.code.toByte(), 'M'.code.toByte(), config.minVersion.toByte(), config.maxVersion.toByte())
            record(OamRecord.HS1, noise.writeMessage(hello))
            state = State.AWAIT_HS2
        } else state = State.AWAIT_HS1
        return flush()
    }

    /** Refuses a connection in clear (e.g. too many links, or this peer was seen < 10 min ago). */
    fun refuseBusy(): List<ByteArray> {
        record(OamRecord.ABORT, byteArrayOf(Error.BUSY.code.toByte()))
        failLocal(Error.BUSY, notify = false)
        return flush()
    }

    fun onFrame(frame: ByteArray, now: Long): List<ByteArray> {
        if (isDone) return emptyList()
        lastRx = now
        stats.framesIn++
        stats.bytesIn += frame.size
        try {
            for (r in reader.push(frame)) {
                handle(r, now)
                if (isDone) break
            }
        } catch (e: MeshFormatException) {
            failLocal(Error.PROTOCOL)
        } catch (e: NoiseException) {
            failLocal(Error.CRYPTO)
        } catch (e: IllegalArgumentException) {
            // Defensive: a peer must never be able to crash the Bluetooth service.
            failLocal(Error.PROTOCOL)
        } catch (e: IllegalStateException) {
            failLocal(Error.PROTOCOL)
        }
        return flush()
    }

    /** The link dropped (Bluetooth disconnect). */
    fun linkLost() = failLocal(Error.TIMEOUT, notify = false)

    /** Timeouts. Call every second or so. */
    fun onTick(now: Long): List<ByteArray> {
        if (isDone) return emptyList()
        val hs = state == State.AWAIT_HS1 || state == State.AWAIT_HS2
        if ((hs && now - startedAt > config.handshakeTimeoutMs) ||
            now - startedAt > config.sessionTimeoutMs || now - lastRx > config.idleTimeoutMs
        ) failLocal(Error.TIMEOUT)
        return flush()
    }

    // ------------------------------------------------------------------ records

    private fun handle(r: RecordReader.Record, now: Long) {
        when (r.type) {
            OamRecord.ABORT -> {
                if (state != State.AWAIT_HS1 && state != State.AWAIT_HS2) fail("clear abort after handshake")
                error = Error.of(r.body.firstOrNull()?.toInt() ?: 0); peerError = true; state = State.FAILED
            }
            OamRecord.HS1 -> {
                if (state != State.AWAIT_HS1) fail("unexpected HS1")
                val p = noise.readMessage(r.body)
                if (p.size != 5 || p[0] != 'O'.code.toByte() || p[1] != 'A'.code.toByte() || p[2] != 'M'.code.toByte()) fail("not OAM")
                val peerMin = p[3].toInt() and 0xff
                val peerMax = p[4].toInt() and 0xff
                val v = minOf(peerMax, config.maxVersion)
                if (v < maxOf(peerMin, config.minVersion)) {
                    record(OamRecord.ABORT, byteArrayOf(Error.VERSION.code.toByte()))
                    failLocal(Error.VERSION, notify = false)
                    return
                }
                version = v
                record(OamRecord.HS2, noise.writeMessage(byteArrayOf(v.toByte())))
                established()
            }
            OamRecord.HS2 -> {
                if (state != State.AWAIT_HS2) fail("unexpected HS2")
                val p = noise.readMessage(r.body)
                if (p.size != 1) fail("bad HS2")
                val v = p[0].toInt() and 0xff
                if (v !in config.minVersion..config.maxVersion) { failLocal(Error.VERSION); return }
                version = v
                established()
            }
            OamRecord.DATA -> {
                if (state != State.SYNC) fail("data before handshake")
                message(recv!!.decryptWithAd(EMPTY, r.body), now)
            }
        }
    }

    private fun established() {
        val (s, rc) = noise.split()
        send = s; recv = rc
        salt = noise.handshakeHash
        state = State.SYNC
        val hello = ByteWriter(16).u8(MSG_HELLO).u8(version).u8(config.caps)
            .varint(minOf(peer.itemCount, MAX_VARINT)).varint(config.maxItemsIn).varint(minOf(config.maxBytesIn, MAX_VARINT))
        data(hello.toByteArray())
        val filter = Gcs.build(peer.syncIds(), salt)
        data(ByteWriter(filter.size + 1).u8(MSG_FILTER).bytes(filter).toByteArray())
    }

    // ------------------------------------------------------------------ session messages

    private fun message(plain: ByteArray, now: Long) {
        val r = ByteReader(plain)
        when (r.u8()) {
            MSG_HELLO -> {
                if (gotHello) fail("second HELLO")
                if (r.u8() != version) fail("version mismatch")
                peerCaps = r.u8() // CAP_BOARD; older builds send 0 and reject type 3 as malformed
                r.varint() // peer item count (informative)
                peerMaxItems = r.varint()
                peerMaxBytes = r.varint()
                r.expectEnd()
                gotHello = true
            }
            MSG_FILTER -> {
                if (!gotHello || gotFilter) fail("unexpected FILTER")
                val filter = Gcs.decode(r.rest(), salt)
                gotFilter = true
                sendWhatPeerLacks(filter, now)
            }
            MSG_ITEM -> {
                if (!gotHello || gotDone) fail("unexpected ITEM")
                val bytes = r.rest()
                if (stats.itemsAccepted + stats.duplicates + stats.rejected + 1 > config.maxItemsIn ||
                    stats.bytesIn > config.maxBytesIn + MAX_OVERHEAD
                ) { failLocal(Error.LIMIT); return }
                val env = try { Envelope.decode(bytes) } catch (e: MeshFormatException) {
                    stats.rejected++
                    if (++strikes >= MAX_STRIKES) fail("too many bad items")
                    return
                }
                when (val o = peer.offer(env, now)) {
                    Offer.Accepted -> stats.itemsAccepted++
                    Offer.DeliveredMine -> { stats.itemsAccepted++; stats.receiptsForMine++ }
                    is Offer.ForMe -> stats.forMe++
                    Offer.Duplicate -> stats.duplicates++
                    Offer.Full, is Offer.Rejected -> stats.rejected++
                }
            }
            MSG_SKETCHES -> {
                if (!gotHello) fail("unexpected SKETCHES")
                val n = r.varint()
                if (n > config.maxSketchUpdates.coerceAtLeast(MAX_SKETCHES_IN) || r.remaining != n * 24) fail("bad SKETCHES")
                repeat(n) { peer.mergeSketch(r.bytes(8), r.bytes(Sketch.BYTES), now) }
            }
            MSG_DONE -> {
                if (!gotHello || gotDone) fail("unexpected DONE")
                r.varint(); r.expectEnd()
                gotDone = true
                data(ByteWriter(6).u8(MSG_FIN).varint(minOf(stats.itemsAccepted, MAX_VARINT)).toByteArray())
                sentFin = true
                maybeComplete()
            }
            MSG_FIN -> {
                if (!sentDone || gotFin) fail("unexpected FIN")
                r.varint(); r.expectEnd()
                gotFin = true
                peer.handed(sentIds)
                maybeComplete()
            }
            MSG_ERROR -> {
                error = Error.of(r.u8()); peerError = true; state = State.FAILED
            }
            else -> fail("unknown message")
        }
    }

    private fun sendWhatPeerLacks(filter: Gcs.Filter, now: Long) {
        val has: (ByteArray) -> Boolean = { filter.mightContain(it) }
        val updates = peer.sketchUpdates(has, config.maxSketchUpdates)
        if (updates.isNotEmpty()) {
            val w = ByteWriter(4 + updates.size * 24).u8(MSG_SKETCHES).varint(updates.size)
            updates.forEach { (p, s) -> w.bytes(p).bytes(s) }
            data(w.toByteArray())
        }
        val maxItems = minOf(config.maxItemsOut, peerMaxItems)
        val maxBytes = minOf(config.maxBytesOut, peerMaxBytes)
        val items = if (peerCaps and CAP_BOARD != 0 && config.caps and CAP_BOARD != 0) peer.outgoing(has, now) + peer.boardOutgoing(has, now) else peer.outgoing(has, now)
        for (env in items) {
            if (stats.itemsSent >= maxItems) break
            val bytes = env.encode()
            if (stats.bytesSent + bytes.size > maxBytes) continue
            data(ByteWriter(bytes.size + 1).u8(MSG_ITEM).bytes(bytes).toByteArray())
            stats.itemsSent++
            stats.bytesSent += bytes.size
            sentIds += env.id
        }
        data(ByteWriter(6).u8(MSG_DONE).varint(minOf(stats.itemsSent, MAX_VARINT)).toByteArray())
        sentDone = true
    }

    private fun maybeComplete() {
        if (sentDone && gotDone && sentFin && gotFin) state = State.COMPLETE
    }

    // ------------------------------------------------------------------ output

    private fun record(type: Int, body: ByteArray) { out.bytes(OamRecord.encode(type, body)) }

    private fun data(plain: ByteArray) = record(OamRecord.DATA, send!!.encryptWithAd(EMPTY, plain))

    private fun failLocal(e: Error, notify: Boolean = true) {
        if (isDone) return
        if (notify && state == State.SYNC && send != null) runCatching { data(byteArrayOf(MSG_ERROR.toByte(), e.code.toByte())) }
        error = e
        state = State.FAILED
    }

    private fun flush(): List<ByteArray> {
        if (out.size == 0) return emptyList()
        val frames = OamRecord.frames(out.toByteArray(), config.frameSize)
        out.reset()
        stats.framesOut += frames.size
        return frames
    }

    companion object {
        const val VERSION = 1
        val PROLOGUE = "OffArk-OAM".encodeToByteArray()
        private val EMPTY = ByteArray(0)
        /** Understands envelope type 3 (board notices). */
        const val CAP_BOARD = 0x01
        /** What this build announces. */
        const val CAPS = CAP_BOARD
        private const val MSG_HELLO = 0x01
        private const val MSG_FILTER = 0x02
        private const val MSG_ITEM = 0x03
        private const val MSG_SKETCHES = 0x04
        private const val MSG_DONE = 0x05
        private const val MSG_FIN = 0x06
        private const val MSG_ERROR = 0x07
        private const val MAX_STRIKES = 3
        private const val MAX_SKETCHES_IN = 1024
        private const val MAX_VARINT = (1 shl 28) - 1
        /** Filter, hello, sketches and record headers on top of the item budget. */
        private const val MAX_OVERHEAD = 64_000
    }
}
