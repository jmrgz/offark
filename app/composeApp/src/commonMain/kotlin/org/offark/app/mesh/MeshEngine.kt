package org.offark.app.mesh

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import org.offark.app.messages.toHex

/*
 * The mesh "brain" between a radio (Bluetooth LE on Android, fakes in tests) and the phone's store
 * (Messages, through MessagesMesh.Bridge). Platform-independent: the Android service only supplies
 * a [MeshRadio] and a [MeshHost]. Everything here runs on ONE thread ([scope] must be single-threaded,
 * Dispatchers.Main in the app): sessions interleave at suspension points, never in parallel, so the
 * node, the box and the Compose state need no locks.
 *
 * Life of an encounter:
 *   radio sees an advert (ephemeral id + summary)  ->  PeerTable says connect?  ->  radio.connect
 *   radio gives a link (MeshLink: GATT now, L2CAP later)  ->  OamSession over OamLink.run
 *   when no session is running: commit to the store, reopen (picks up what the app changed), new summary.
 */

/** A reliable link to one peer: a [MeshPipe] that can be closed. */
interface MeshLink : MeshPipe {
    fun close()
}

enum class ScanLevel { LOW_POWER, BALANCED, LOW_LATENCY }
enum class AdvLevel { LOW_POWER, BALANCED, LOW_LATENCY }
enum class TxLevel { LOW, MEDIUM }

/** Callbacks from the radio (any thread). */
interface MeshRadioListener {
    fun onRadioState(state: RadioState, detail: String = "")
    /** An OffArk phone was seen. [advert] null if its scan response did not arrive. */
    fun onSeen(handle: String, advert: MeshAdvert?, rssi: Int, txPower: Int?)
    /** A link is ready: [initiator] = we connected (central). */
    fun onLink(handle: String, link: MeshLink, initiator: Boolean)
    fun onConnectFailed(handle: String, reason: String)
    /** Something worth a line in the diagnostics. */
    fun onRadioEvent(kind: String, detail: String = "")
}

interface MeshRadio {
    /** False until [start]; then whether this phone can advertise (be found by others). */
    val canAdvertise: Boolean
    fun start(listener: MeshRadioListener)
    /** Starts/updates advertising with the 13-byte scan response; [rotate] = new random address too. null stops it. */
    fun advertise(payload: ByteArray?, level: AdvLevel, tx: TxLevel, rotate: Boolean)
    /** null stops scanning. */
    fun scan(level: ScanLevel?)
    fun connect(handle: String)
    fun stop()
}

/** What the engine needs from the phone's message store. */
interface MeshStore {
    /** A node holding what the phone has now; null if Messages is not available. */
    suspend fun open(now: Long): MeshNode?
    /** Writes the results of the sessions run on [node] back; what changed, for notifications. */
    suspend fun commit(node: MeshNode): MeshNews
    /** Changes whenever the store was saved (by the app or by commit). */
    fun version(): Long
}

/** What changed in a commit (for local notifications). Names are display names (contact or short address). */
class MeshNews(
    val newMessages: List<Pair<String, Boolean>> = emptyList(), // sender, is SOS
    val handed: List<Pair<String, Int>> = emptyList(),         // recipient, handed total
    val delivered: List<String> = emptyList(),                  // recipient
    /** New board notices that should ring: (title kind, text). See messages/BoardAlerts.kt. */
    val boardLoud: List<Pair<BoardAlertKind, String>> = emptyList(),
    /** New board notices shown silently, as one grouped line. */
    val boardQuiet: Int = 0,
) {
    val isEmpty: Boolean get() = newMessages.isEmpty() && handed.isEmpty() && delivered.isEmpty() && boardLoud.isEmpty() && boardQuiet == 0
}

/** The service side: notifications and the battery. */
interface MeshHost {
    fun onStatusChanged()
    fun notifyNews(news: MeshNews)
    fun batteryPercent(): Int?
    fun charging(): Boolean?
}

/**
 * Duty cycle and limits (docs/DISENO_MESH.md §2 and §3.6).
 * Scanning is always filtered by our service UUID, so with the screen off Android itself cuts a
 * LOW_POWER scan to 512 ms every 10.24 s (5 %): no timers needed for Normal.
 */
class MeshProfile(
    val name: String,
    val scan: ScanLevel,
    /** null = scan all the time; else scan [scanOnMs] every [scanPeriodMs] (Ahorro). */
    val scanOnMs: Long? = null,
    val scanPeriodMs: Long? = null,
    val adv: AdvLevel,
    val tx: TxLevel,
    val maxLinks: Int,
    val minIntervalMs: Long,
    val changedIntervalMs: Long,
    val session: SessionConfig,
    /** "N móviles cerca" counts ids seen within this window. */
    val nearbyWindowMs: Long,
) {
    companion object {
        /** Screen off / app in the background, mode Normal (default, DM3). */
        val NORMAL = MeshProfile("normal", ScanLevel.LOW_POWER, adv = AdvLevel.LOW_POWER, tx = TxLevel.MEDIUM, maxLinks = 4,
            minIntervalMs = 10 * 60_000L, changedIntervalMs = 60_000L, session = SessionConfig.NORMAL, nearbyWindowMs = 2 * 60_000L)
        /** App on screen ("Activo"): faster discovery, no practical budget. */
        val ACTIVE = MeshProfile("activo", ScanLevel.BALANCED, adv = AdvLevel.BALANCED, tx = TxLevel.MEDIUM, maxLinks = 4,
            minIntervalMs = 2 * 60_000L, changedIntervalMs = 20_000L, session = SessionConfig.ACTIVE, nearbyWindowMs = 60_000L)
        /** Ahorro: scan 10 s every 5 min (like Exposure Notification), low TX power, 2 links. */
        val SAVER = MeshProfile("ahorro", ScanLevel.LOW_POWER, scanOnMs = 10_000L, scanPeriodMs = 5 * 60_000L, adv = AdvLevel.LOW_POWER,
            tx = TxLevel.LOW, maxLinks = 2, minIntervalMs = 30 * 60_000L, changedIntervalMs = 5 * 60_000L, session = SessionConfig.NORMAL,
            nearbyWindowMs = 6 * 60_000L)
        /** Automatic test ("Probar la mesh"): as fast as possible, while the test screen is used. */
        val TEST = MeshProfile("prueba", ScanLevel.LOW_LATENCY, adv = AdvLevel.LOW_LATENCY, tx = TxLevel.MEDIUM, maxLinks = 4,
            minIntervalMs = 60_000L, changedIntervalMs = 5_000L, session = SessionConfig.ACTIVE, nearbyWindowMs = 30_000L)

        fun of(mode: MeshMode, appVisible: Boolean, testing: Boolean): MeshProfile = when {
            testing -> TEST
            mode == MeshMode.AHORRO -> SAVER
            appVisible -> ACTIVE
            else -> NORMAL
        }
    }
}

fun SessionConfig.withFrameSize(frame: Int) = SessionConfig(
    frameSize = frame.coerceAtLeast(OamRecord.MIN_FRAME), maxItemsIn = maxItemsIn, maxBytesIn = maxBytesIn, maxItemsOut = maxItemsOut,
    maxBytesOut = maxBytesOut, handshakeTimeoutMs = handshakeTimeoutMs, sessionTimeoutMs = sessionTimeoutMs, idleTimeoutMs = idleTimeoutMs,
    maxSketchUpdates = maxSketchUpdates, minVersion = minVersion, maxVersion = maxVersion, caps = caps,
)

class MeshEngine(
    private val radio: MeshRadio,
    private val store: MeshStore,
    private val host: MeshHost,
    private val scope: CoroutineScope,
    private val clock: () -> Long,
    private val ephIds: EphemeralIds = EphemeralIds(),
    /** Whether the radio state / diagnostics go to the global [MeshState] / [MeshDiag] (false in multi-engine tests). */
    private val global: Boolean = true,
) : MeshRadioListener {
    var node: MeshNode? = null
        private set
    var profile: MeshProfile = MeshProfile.NORMAL
        private set
    /** Links being set up (we connect) + sessions running: derived, so a lost callback cannot leak one. */
    val links: Int get() = pending.size + sessions.size
    var nearby = 0
        private set
    var radioState = RadioState.OFF
        private set
    var sessionsOk = 0
        private set
    val peers = PeerTable()

    private var mode = MeshMode.NORMAL
    private var appVisible = false
    private var testing = false
    private var running = false
    private var knownVersion = -1L
    private var dirty = false
    /** Stop taking new links until the running ones end, so the results can be committed. */
    private var draining = false
    private var drainSince = 0L
    private var myEph: ByteArray = ByteArray(EphemeralIds.LEN)
    private var mySummary: ByteArray = ByteArray(4)
    private var advertisedPayload: ByteArray? = null
    private val pending = HashMap<String, String>() // handle -> peer key (connections we started)
    /** Sessions running, by handle ("in:" + handle for the ones the other phone started). */
    private val sessions = HashSet<String>()
    /** handle (address) -> ephemeral-id key, from sightings with scan response: one without it is the same phone. */
    private val keyByHandle = HashMap<String, String>()
    private var recheckJob: Job? = null
    private var dutyJob: Job? = null
    private var tickJob: Job? = null
    private var lastAdvertAt = 0L
    private var advertRetry = false
    private val lastLogged = HashMap<String, Long>()

    // ------------------------------------------------------------------ control (call on the engine thread)

    fun start(mode: MeshMode, appVisible: Boolean, testing: Boolean) {
        this.mode = mode; this.appVisible = appVisible; this.testing = testing
        if (running) { applyProfile(); return }
        running = true
        setRadio(RadioState.STARTING)
        scope.launch {
            reopen()
            radio.start(this@MeshEngine)
            applyProfile()
            tickJob = scope.launch { while (isActive) { delay(TICK_MS); tick() } }
        }
    }

    /** Mode / foreground / test changed. */
    fun update(mode: MeshMode, appVisible: Boolean, testing: Boolean) {
        val changed = mode != this.mode || appVisible != this.appVisible || testing != this.testing
        this.mode = mode; this.appVisible = appVisible; this.testing = testing
        if (running && changed) applyProfile()
    }

    /** The app changed Messages: sync soon (now, if no session is running). */
    fun poke() {
        if (!running) return
        scope.launch { if (links == 0) syncStore(force = false) else startDraining() }
    }

    suspend fun stop() {
        if (!running) return
        running = false
        tickJob?.cancel(); dutyJob?.cancel(); recheckJob?.cancel()
        pending.clear()
        radio.advertise(null, AdvLevel.LOW_POWER, TxLevel.LOW, false)
        radio.scan(null)
        radio.stop()
        node?.let { n -> runCatching { notify(store.commit(n)) } }
        node = null
        setRadio(RadioState.OFF)
        if (global) MeshState.reset()
    }

    /** Re-read the store now (or as soon as no session runs): e.g. test messages were added. */
    fun reload() {
        if (!running) return
        scope.launch { dirty = true; if (links == 0) syncStore(force = true) else startDraining() }
    }

    // ------------------------------------------------------------------ internals

    private fun applyProfile() {
        val p = MeshProfile.of(mode, appVisible, testing)
        val changed = p !== profile
        profile = p
        if (global) MeshState.profile = p.name
        if (!running) return
        if (changed && global) MeshDiag.event(clock(), "profile", p.name)
        dutyJob?.cancel()
        if (p.scanOnMs != null && p.scanPeriodMs != null) {
            dutyJob = scope.launch {
                while (isActive) {
                    radio.scan(p.scan); delay(p.scanOnMs)
                    radio.scan(null); delay(p.scanPeriodMs - p.scanOnMs)
                }
            }
        } else radio.scan(p.scan)
        refreshAdvert(force = true, rotate = false)
        host.onStatusChanged()
    }

    private fun refreshAdvert(force: Boolean, rotate: Boolean = false) {
        val n = node
        val now = clock()
        val rotated = ephIds.rotated(myEph.takeIf { advertisedPayload != null }, now)
        myEph = ephIds.current(now)
        val newSummary = n?.let { MeshAdvert.summary(it.syncIds()) } ?: ByteArray(4)
        val summaryChanged = !newSummary.contentEquals(mySummary)
        mySummary = newSummary
        if (summaryChanged && running) scope.launch { recheck() }
        val payload = MeshAdvert(OamSession.VERSION, 0, myEph, mySummary).encode()
        val same = advertisedPayload?.contentEquals(payload) == true
        if (same && !force) return
        // A new summary only updates the scan response (no restart), but keep it to one update every 2 s.
        if (!force && !rotated && now - lastAdvertAt < 2_000) {
            if (!advertRetry) { advertRetry = true; scope.launch { delay(2_000); advertRetry = false; refreshAdvert(force = false) } }
            return
        }
        lastAdvertAt = now
        advertisedPayload = payload
        if (n == null) { radio.advertise(null, profile.adv, profile.tx, false); return }
        radio.advertise(payload, profile.adv, profile.tx, rotate || rotated)
    }

    private suspend fun tick() {
        val now = clock()
        if (!running) return
        refreshAdvert(force = false)
        nearby = peers.nearby(now, profile.nearbyWindowMs)
        if (global) { MeshState.nearby = nearby; MeshState.links = links }
        if (links == 0 && (dirty || store.version() != knownVersion)) syncStore(force = true)
        if (draining && now - drainSince > 120_000) draining = false // never block forever
        recheck()
        host.onStatusChanged()
    }

    /**
     * Connection decisions that do not wait for a sighting: when my summary changed, when the wait after
     * a session ends, and every tick. Scanners may report a phone only when its advert changes (or not
     * at all while nothing changes), so a change must not depend on the next sighting (§13 "reconexión").
     * While some recent peer still differs from me, looks again every [RECHECK_MS] (CPU only, no radio).
     */
    private fun recheck() {
        if (!running) return
        val now = clock()
        var differs = false
        for (p in peers.recent(now, profile.nearbyWindowMs)) {
            if (p.ephemeralId == null) continue
            if (p.summary?.contentEquals(mySummary) == false) differs = true
            maybeConnect(p.key, p.handle, null)
        }
        if (differs && recheckJob?.isActive != true) recheckJob = scope.launch { delay(RECHECK_MS); recheckJob = null; recheck() }
    }

    private fun startDraining() { if (!draining) { draining = true; drainSince = clock() } }

    /** Commit what the sessions did, then reopen with what the app changed meanwhile. Only with no session running. */
    private suspend fun syncStore(force: Boolean) {
        if (links > 0) { startDraining(); return }
        if (!force && !dirty && store.version() == knownVersion) return
        node?.let { n -> notify(store.commit(n)) }
        reopen()
        draining = false
        dirty = false
        refreshAdvert(force = false)
    }

    private suspend fun reopen() {
        node = store.open(clock())
        knownVersion = store.version()
    }

    private fun notify(news: MeshNews) { if (!news.isEmpty) host.notifyNews(news) }

    private fun setRadio(s: RadioState) {
        radioState = s
        if (global) MeshState.radio = s
        host.onStatusChanged()
    }

    // ------------------------------------------------------------------ radio callbacks (any thread)

    override fun onRadioState(state: RadioState, detail: String) {
        scope.launch {
            if (!running && state != RadioState.OFF) return@launch
            if (global) MeshDiag.event(clock(), "radio", state.name + (if (detail.isNotEmpty()) " $detail" else ""))
            if (global) MeshState.canAdvertise = radio.canAdvertise
            setRadio(state)
            if (state == RadioState.READY) { advertisedPayload = null; applyProfile() }
        }
    }

    override fun onRadioEvent(kind: String, detail: String) {
        scope.launch { if (global) MeshDiag.event(clock(), kind, detail) }
    }

    override fun onSeen(handle: String, advert: MeshAdvert?, rssi: Int, txPower: Int?) {
        scope.launch {
            if (!running) return@launch
            val now = clock()
            // Without its scan response, a phone already seen at this address is still that phone (not a "mac:" one).
            val key = if (advert != null) PeerTable.keyOf(advert.ephemeralId, handle).also { keyByHandle[handle] = it }
                      else keyByHandle[handle] ?: PeerTable.keyOf(null, handle)
            if (keyByHandle.size > 256) keyByHandle.keys.removeAll { k -> peers.get(keyByHandle[k] ?: "")?.let { now - it.lastSeen > 3_600_000 } ?: true }
            peers.seen(key, handle, advert?.summary, rssi, txPower, now, advert)
            if (global && MeshDiag.testStartedAt != null && MeshDiag.firstPeerAt == null) MeshDiag.firstPeerAt = now
            // Scans report many times a second with the screen on: log each id at most every 5 s.
            if (global && now - (lastLogged[key] ?: 0L) >= 5_000) {
                lastLogged[key] = now
                if (lastLogged.size > 256) lastLogged.entries.removeAll { now - it.value > 600_000 }
                // The ephemeral id as is; a Bluetooth address (peers without our advert) only as a short hash, never itself
                val shown = if (key.startsWith("mac:")) "mac#" + (key.hashCode().toUInt() % 65536u).toString(16) else key.take(8)
                MeshDiag.peerSeen(now, shown, rssi, txPower)
            }
            val n = peers.nearby(now, profile.nearbyWindowMs)
            if (n != nearby) { nearby = n; if (global) MeshState.nearby = n; host.onStatusChanged() }
            maybeConnect(key, handle, advert)
        }
    }

    private fun maybeConnect(key: String, handle: String, advert: MeshAdvert?) {
        if (node == null || draining || radioState != RadioState.READY) return
        if (links >= profile.maxLinks) return
        // Never two links to the same address: the radio refuses the second, and it is the same phone anyway.
        if (pending.containsKey(handle) || handle in sessions) return
        val peer = peers.get(key)
        val version = advert?.version ?: peer?.version
        val eph = advert?.ephemeralId ?: peer?.ephemeralId
        if (version != null && version != OamSession.VERSION) return
        // One link per pair: the smaller id connects. A phone that cannot advertise is invisible, so it always connects.
        // The other one connects only as a fallback (PeerTable.mayConnect).
        val central = !radio.canAdvertise || eph == null || EphemeralIds.iConnect(myEph, eph)
        val now = clock()
        if (!peers.mayConnect(key, mySummary, now, profile, central)) return
        if (!central && global) MeshDiag.event(now, "fallback-connect", key.take(8))
        peers.connecting(key, now)
        pending[handle] = key
        if (global) MeshState.links = links
        radio.connect(handle)
    }

    override fun onConnectFailed(handle: String, reason: String) {
        scope.launch {
            val key = pending.remove(handle) ?: return@launch
            if (global) { MeshState.links = links; MeshDiag.event(clock(), "connect-failed", reason) }
            peers.connectFailed(key, clock())
            if (links == 0) syncStore(force = false)
        }
    }

    override fun onLink(handle: String, link: MeshLink, initiator: Boolean) {
        scope.launch {
            val key: String
            val slot: String
            if (initiator) {
                key = pending.remove(handle) ?: run { link.close(); return@launch }
                slot = handle
            } else {
                key = "in:$handle"
                slot = key
                val n = node
                if (!running || n == null || draining || links >= profile.maxLinks || slot in sessions) {
                    // Busy: say so in clear and hang up (the peer backs off).
                    if (n != null) runCatching {
                        OamSession(false, n, profile.session.withFrameSize(link.frameSize)).refuseBusy().forEach { link.send(it) }
                    }
                    link.close()
                    return@launch
                }
            }
            sessions += slot
            if (global) MeshState.links = links
            runSession(key, slot, link, initiator)
        }
    }

    private suspend fun runSession(key: String, slot: String, link: MeshLink, initiator: Boolean) {
        val n = node
        val started = clock()
        var session: OamSession? = null
        var testIn = 0
        try {
            if (n == null) return
            // Test messages ("Probar la mesh") are logged whenever they pass through; others are untouched.
            val peer = TestAwarePeer(n) { m ->
                if (global) MeshDiag.testReceived(clock(), DiagTestIn(clock(), m.from, m.seq, m.batch, m.sentAt))
                testIn++
            }
            val s = OamSession(initiator, peer, profile.session.withFrameSize(link.frameSize))
            session = s
            OamLink.run(s, link, clock)
        } catch (e: Exception) {
            if (e is kotlinx.coroutines.CancellationException) throw e
            session?.let { if (!it.isDone) it.linkLost() }
        } finally {
            link.close()
            sessions -= slot
            if (global) MeshState.links = links
        }
        val s = session ?: return
        val now = clock()
        val ok = s.state == OamSession.State.COMPLETE
        if (initiator) peers.result(key, ok, mySummary, now)
        if (ok) sessionsOk++
        dirty = dirty || s.stats.itemsAccepted > 0 || s.stats.itemsSent > 0 || s.stats.receiptsForMine > 0 || ok
        if (global) {
            if (ok) { MeshState.lastContact = now; MeshState.itemsIn += s.stats.itemsAccepted; MeshState.itemsOut += s.stats.itemsSent }
            MeshDiag.session(DiagSession(started, initiator, ok, s.error?.name?.let { if (s.peerError) "peer:$it" else it }, now - started,
                link.frameSize, s.stats.itemsAccepted, s.stats.itemsSent, s.stats.bytesIn, s.stats.bytesSent, s.stats.forMe, testIn))
        }
        if (links == 0) syncStore(force = true)
        host.onStatusChanged()
    }

    companion object {
        const val TICK_MS = 15_000L
        const val RECHECK_MS = 5_000L

        /** Short readable form of an id for the diagnostics. */
        fun shortId(id: ByteArray) = id.toHex().take(8)
    }
}

/** Why a board notice rings: the author marked it urgent, or it matches a name I am looking for. */
enum class BoardAlertKind { URGENT, WATCHED }
