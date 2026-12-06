package org.offark.app.mesh

import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestCoroutineScheduler
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.offark.app.messages.LxCrypto
import org.offark.app.messages.LxIdentity
import org.offark.app.messages.toHex
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.minutes

/**
 * The engine (discovery rules, sessions, store commits) over a fake "air": radios that see each
 * other's adverts and connect through in-memory links, like BleTransport does with GATT. Each engine
 * runs on its own single-threaded dispatcher, as the app's does on the main thread.
 *
 * Virtual time: every engine, radio and the test body share one [TestCoroutineScheduler], and the
 * engines' clock is that scheduler's time. Delays (scan duty cycle, the 1-min wait between sessions,
 * link timeouts) are skipped instead of slept, and everything runs on the test thread in a fixed order.
 * These tests used to run on real threads with real sleeps: under load (a full test run, another
 * build) a 15-30 s deadline could pass before the engines met, and the fake air's lists were touched
 * from several threads at once. Same engine code, only the clock and the dispatchers are fake.
 */
class MeshEngineTest {
    /** Shared medium: every scanning radio hears every advertising one. */
    class Air {
        val radios = ArrayList<FakeRadio>()
        var connects = 0
    }

    class FakeLink(override val frameSize: Int, private val inbox: Channel<ByteArray>, private val outbox: Channel<ByteArray>,
                   private val onClose: () -> Unit = {}) : MeshLink {
        @Volatile private var closed = false
        lateinit var peer: FakeLink
        override val isClosed: Boolean get() = closed
        override suspend fun send(frame: ByteArray) {
            check(frame.size <= frameSize)
            if (!closed) outbox.trySend(frame)
        }
        override suspend fun receive(timeoutMs: Long): ByteArray? = withTimeoutOrNull(timeoutMs) { inbox.receiveCatching().getOrNull() }
        override fun close() {
            if (closed) return
            closed = true
            onClose()
            inbox.close(); outbox.close()
            peer.close()
        }
    }

    class FakeRadio(val name: String, private var air: Air, dispatcher: CoroutineDispatcher, private val advertises: Boolean = true) : MeshRadio {
        /** Every other sighting comes without the scan response (as real scanners do now and then). */
        @Volatile var dropScanResponses = false
        /** Report each advertiser only while its payload is new (scanners that dedup / cache scan responses). */
        @Volatile var reportOnlyChanges = false
        private val lastReported = HashMap<String, String>()
        private var sightings = 0
        var listener: MeshRadioListener? = null
        @Volatile var payload: ByteArray? = null
        @Volatile var scanning = false
        private val scope = CoroutineScope(SupervisorJob() + dispatcher)
        override val canAdvertise: Boolean get() = advertises

        override fun start(listener: MeshRadioListener) {
            this.listener = listener
            air.radios += this
            listener.onRadioState(RadioState.READY)
            scope.launch {
                while (isActive) {
                    delay(50)
                    if (!scanning) continue
                    for (r in air.radios.toList()) {
                        val p = r.payload
                        if (r === this@FakeRadio || p == null || !r.advertises) continue
                        if (reportOnlyChanges && lastReported.put(r.name, p.toHex()) == p.toHex()) continue
                        val drop = dropScanResponses && (sightings++ % 2 == 1)
                        listener.onSeen(r.name, if (drop) null else MeshAdvert.decode(p), -55, -7)
                    }
                }
            }
        }

        override fun advertise(payload: ByteArray?, level: AdvLevel, tx: TxLevel, rotate: Boolean) {
            if (payload != null) check(payload.size == MeshAdvert.SIZE)
            this.payload = if (advertises) payload else null
        }

        override fun scan(level: ScanLevel?) { scanning = level != null }

        /** Client links by handle, like BleTransport: a second connect to the same phone is refused. */
        private val clientLinks = java.util.concurrent.ConcurrentHashMap<String, FakeLink>()

        override fun connect(handle: String) {
            // A phone seen a moment ago may have walked away (the mule): the connection fails after a while,
            // as GATT reports it. It used to throw here, killing that engine coroutine (silently on real threads).
            val other = air.radios.firstOrNull { it.name == handle }
                ?: run { scope.launch { delay(100); listener!!.onConnectFailed(handle, "out of range") }; return }
            if (clientLinks.containsKey(handle)) { listener!!.onConnectFailed(handle, "already connected"); return }
            air.connects++
            val ab = Channel<ByteArray>(Channel.UNLIMITED)
            val ba = Channel<ByteArray>(Channel.UNLIMITED)
            val mine = FakeLink(244, inbox = ba, outbox = ab) { clientLinks.remove(handle) }
            val theirs = FakeLink(244, inbox = ab, outbox = ba)
            mine.peer = theirs; theirs.peer = mine
            clientLinks[handle] = mine
            // Setting up a GATT link takes a moment (connect, MTU, discovery, subscribe).
            scope.launch {
                delay(100)
                other.listener!!.onLink(name, theirs, initiator = false)
                listener!!.onLink(handle, mine, initiator = true)
            }
        }

        fun move(to: Air) { air.radios -= this; air = to; to.radios += this }

        override fun stop() { payload = null; scanning = false; air.radios -= this; scope.cancel() }
    }

    /** A store that keeps the node in memory and reports delivered receipts as news. */
    class MemStore(val node: MeshNode) : MeshStore {
        val delivered = ArrayList<String>()
        override suspend fun open(now: Long): MeshNode = node
        override suspend fun commit(node: MeshNode): MeshNews {
            val d = node.box.events.filterIsInstance<MuleEvent.Delivered>().map { it.tid }
            node.box.events.clear()
            delivered += d
            return MeshNews(delivered = d)
        }
        override fun version(): Long = 0
    }

    class Host : MeshHost {
        val news = ArrayList<MeshNews>()
        override fun onStatusChanged() {}
        override fun notifyNews(news: MeshNews) { this.news += news }
        override fun batteryPercent(): Int? = null
        override fun charging(): Boolean? = null
    }

    /** A phone whose engine runs on its own dispatcher of the shared virtual-time [scheduler]. */
    inner class Phone(val name: String, air: Air, scheduler: TestCoroutineScheduler, advertises: Boolean = true) {
        val identity = LxIdentity.generate()
        val inbox = ArrayList<String>()
        val node = MeshNode(identity, MuleBox(LxCrypto.randomBytes(32)), MeshSettings(),
            onMessage = { m, _ -> synchronized(inbox) { inbox += m.content }; true })
        val store = MemStore(node)
        val host = Host()
        val radio = FakeRadio(name, air, StandardTestDispatcher(scheduler, "radio-$name"), advertises)
        val thread = StandardTestDispatcher(scheduler, "engine-$name")
        val scope = CoroutineScope(SupervisorJob() + thread)
        val clock = { T0 + scheduler.currentTime }
        val engine = MeshEngine(radio, store, host, scope, clock = clock, global = false)

        suspend fun onThread(block: suspend () -> Unit) = withContext(thread) { block() }
        suspend fun send(to: Phone, text: String): String {
            var tid = ""
            onThread {
                val out = MeshCompose.compose(identity, to.identity.publicKey, text, clock(), 3, node.settings, node.box.phoneSecret)
                node.box.addOwn(out.envelope, out.ackSecret, clock())
                tid = out.envelope.id.toHex()
                engine.reload()
            }
            return tid
        }
        suspend fun close() { onThread { engine.stop() }; scope.cancel() }
    }

    /** Polls [cond] every 50 ms of virtual time, up to [timeoutMs] of virtual time. */
    private suspend fun TestScope.until(timeoutMs: Long, cond: () -> Boolean): Boolean {
        val end = testScheduler.currentTime + timeoutMs
        while (testScheduler.currentTime < end) { if (cond()) return true; delay(50) }
        return cond()
    }

    /** A test in virtual time; the wall-clock limit only guards against a hang (the engines loop forever). */
    private fun meshTest(body: suspend TestScope.() -> Unit) = runTest(timeout = 3.minutes) { body() }

    private companion object {
        /** Virtual epoch for the engines' clock (18 Nov 2026): message days and ephemeral ids need a real date. */
        const val T0 = 1_794_960_000_000L
    }

    @Test
    fun twoPhonesFindEachOtherDeliverAndGetTheReceiptBack() = meshTest {
        val air = Air()
        val a = Phone("A", air, testScheduler)
        val b = Phone("B", air, testScheduler)
        try {
            for (p in listOf(a, b)) p.onThread { p.engine.start(MeshMode.NORMAL, appVisible = true, testing = true) }
            val tid = a.send(b, "hola desde A")
            assertTrue(until(15_000) { synchronized(b.inbox) { "hola desde A" in b.inbox } }, "B got the message")
            // B's receipt changes its summary: a second session carries it back and A sees "delivered".
            assertTrue(until(20_000) { tid in a.store.delivered }, "A got the receipt")
            assertTrue(a.host.news.any { it.delivered.isNotEmpty() }, "a notification for the sender")
            // One link per pair: only the phone with the smaller ephemeral id connects.
            assertTrue(a.engine.sessionsOk >= 2 || b.engine.sessionsOk >= 2)
            assertTrue(until(3_000) { a.engine.nearby == 1 && b.engine.nearby == 1 }, "each counts one phone nearby")
        } finally { a.close(); b.close() }
    }

    /**
     * Regression (DISENO_MESH §13, "reconexión"): two phones already in sync must meet again soon after
     * either side gets something new, even if the scanner sometimes reports the advert without its scan
     * response (it used to open a second "mac:" connection to the same phone, lose the first link's
     * bookkeeping and never connect to that id again until it rotated).
     */
    @Test
    fun syncedPhonesMeetAgainWhenScanResponsesGoMissing() = meshTest {
        val air = Air()
        val a = Phone("A", air, testScheduler)
        val b = Phone("B", air, testScheduler)
        try {
            a.radio.dropScanResponses = true; b.radio.dropScanResponses = true
            for (p in listOf(a, b)) p.onThread { p.engine.start(MeshMode.NORMAL, appVisible = true, testing = true) }
            a.send(b, "uno")
            assertTrue(until(15_000) { synchronized(b.inbox) { "uno" in b.inbox } }, "first message")
            assertTrue(until(15_000) { a.engine.links == 0 && b.engine.links == 0 }, "no link left open: ${a.engine.links} ${b.engine.links}")
            delay(6_000)
            b.send(a, "dos")
            assertTrue(until(20_000) { synchronized(a.inbox) { "dos" in a.inbox } }, "second message, the other way")
            a.send(b, "tres")
            assertTrue(until(20_000) { synchronized(b.inbox) { "tres" in b.inbox } }, "third message")
            assertTrue(until(15_000) { a.engine.links == 0 && b.engine.links == 0 }, "no link left open: ${a.engine.links} ${b.engine.links}")
        } finally { a.close(); b.close() }
    }

    /**
     * Same, with scanners that report a phone only when its advert changes (some stacks cache scan
     * responses or deliver only the first match): a change that arrives during the 1-min wait must not
     * be lost, and the phone that changed must reach the other even if it is not the one that connects.
     */
    @Test
    fun aChangeDuringTheWaitIsNotLostWithDedupingScanners() = meshTest {
        val air = Air()
        val a = Phone("A", air, testScheduler)
        val b = Phone("B", air, testScheduler)
        try {
            a.radio.reportOnlyChanges = true; b.radio.reportOnlyChanges = true
            for (p in listOf(a, b)) p.onThread { p.engine.start(MeshMode.NORMAL, appVisible = true, testing = true) }
            a.send(b, "uno")
            assertTrue(until(15_000) { synchronized(b.inbox) { "uno" in b.inbox } }, "first message")
            // Right away (inside the wait after a session): the other phone writes back.
            b.send(a, "dos")
            assertTrue(until(30_000) { synchronized(a.inbox) { "dos" in a.inbox } }, "reply after the wait")
            delay(2_000)
            a.send(b, "tres")
            assertTrue(until(30_000) { synchronized(b.inbox) { "tres" in b.inbox } }, "third message")
        } finally { a.close(); b.close() }
    }

    @Test
    fun aMuleCarriesTheMessageBetweenPhonesThatNeverMeet() = meshTest {
        val here = Air()
        val there = Air()
        val a = Phone("A", here, testScheduler)
        val m = Phone("M", here, testScheduler)
        val c = Phone("C", there, testScheduler)
        try {
            for (p in listOf(a, m, c)) p.onThread { p.engine.start(MeshMode.NORMAL, appVisible = true, testing = true) }
            val tid = a.send(c, "para C")
            assertTrue(until(15_000) { m.node.box.message(org.offark.app.messages.hexToBytes(tid)!!) != null }, "the mule took it")
            assertTrue(synchronized(c.inbox) { c.inbox.isEmpty() })
            m.radio.move(there) // the mule walks to C
            assertTrue(until(15_000) { synchronized(c.inbox) { "para C" in c.inbox } }, "C got it through the mule")
            // The receipt travels back with the mule (once it has picked it up from C).
            assertTrue(until(20_000) { m.node.box.heldReceipts.isNotEmpty() }, "the mule holds C's receipt")
            m.radio.move(here)
            assertTrue(until(20_000) { tid in a.store.delivered }, "A learnt it was delivered")
        } finally { a.close(); m.close(); c.close() }
    }

    @Test
    fun aPhoneThatCannotAdvertiseStillConnects() = meshTest {
        val air = Air()
        val a = Phone("A", air, testScheduler, advertises = false) // central only: invisible to B
        val b = Phone("B", air, testScheduler)
        try {
            for (p in listOf(a, b)) p.onThread { p.engine.start(MeshMode.NORMAL, appVisible = true, testing = true) }
            b.send(a, "para el que no se anuncia")
            assertTrue(until(15_000) { synchronized(a.inbox) { "para el que no se anuncia" in a.inbox } })
        } finally { a.close(); b.close() }
    }

    @Test
    fun equalSummariesDoNotConnect() = meshTest {
        val air = Air()
        val a = Phone("A", air, testScheduler)
        val b = Phone("B", air, testScheduler)
        try {
            for (p in listOf(a, b)) p.onThread { p.engine.start(MeshMode.NORMAL, appVisible = true, testing = true) }
            delay(1_500)
            assertEquals(0, air.connects, "two empty phones have the same summary: nothing to exchange")
        } finally { a.close(); b.close() }
    }

    @Test
    fun peerTableBacksOffAndRateLimits() {
        val t = PeerTable()
        val p = MeshProfile.NORMAL
        val mine = byteArrayOf(1, 2, 3, 4)
        t.seen("x", "h", byteArrayOf(9, 9, 9, 9), -60, null, 0)
        assertTrue(t.mayConnect("x", mine, 0, p))
        t.connecting("x"); t.connectFailed("x", 0)
        assertTrue(!t.mayConnect("x", mine, 1_000, p), "5 s backoff after a failure")
        assertTrue(t.mayConnect("x", mine, 5_001, p))
        t.connecting("x"); t.result("x", ok = true, mySummary = mine, now = 10_000)
        assertTrue(!t.mayConnect("x", mine, 10_000 + 3_600_000, p), "nothing changed on either side")
        val changed = byteArrayOf(5, 5, 5, 5)
        assertTrue(!t.mayConnect("x", changed, 10_000 + 30_000, p), "changed, but within a minute")
        assertTrue(t.mayConnect("x", changed, 10_000 + 61_000, p))
        assertEquals(300_000L, PeerTable.backoffMs(20))
    }

    @Test
    fun peerTableFallbackAndStaleConnecting() {
        val t = PeerTable()
        val p = MeshProfile.NORMAL
        val mine = byteArrayOf(1, 2, 3, 4)
        val theirs = byteArrayOf(9, 9, 9, 9)
        t.seen("x", "h", theirs, -60, null, 0)
        // Not the central: wait for the other phone first (1 min + 30 s in Normal), then connect anyway.
        assertTrue(!t.mayConnect("x", mine, 0, p, central = false))
        assertTrue(!t.mayConnect("x", mine, 80_000, p, central = false))
        assertTrue(t.mayConnect("x", mine, 90_000, p, central = false))
        // Equal summaries reset the fallback clock.
        t.seen("x", "h", mine, -60, null, 100_000)
        assertTrue(!t.mayConnect("x", mine, 100_000, p, central = false))
        t.seen("x", "h", theirs, -60, null, 110_000)
        assertTrue(!t.mayConnect("x", mine, 150_000, p, central = false))
        // A "connecting" mark whose callback never came stops blocking after a minute.
        assertTrue(t.mayConnect("x", mine, 150_000, p))
        t.connecting("x", 150_000)
        assertTrue(!t.mayConnect("x", mine, 180_000, p))
        assertTrue(t.mayConnect("x", mine, 150_000 + PeerTable.STALE_CONNECT_MS, p))
    }

    @Test
    fun distanceFromSignalIsRoughButMonotonic() {
        val near = estimateDistanceM(-50, -7)
        val far = estimateDistanceM(-85, -7)
        assertTrue(near < 2.0 && far > 10.0 && far <= 200.0, "$near $far")
    }

    @Test
    fun testMessagesOpenWithThePublicTestKey() {
        val me = LxIdentity.generate()
        val env = MeshTestKit.compose(me, seq = 7, batch = 2, now = 1_794_916_800_000L, phoneSecret = LxCrypto.randomBytes(32))
        assertTrue(MeshTestKit.isTest(env))
        val m = MeshTestKit.parse(env)!!
        assertEquals(7, m.seq); assertEquals(2, m.batch); assertEquals(1_794_916_800_000L, m.sentAt)
        assertTrue(env.encodedSize < 400)
    }
}
