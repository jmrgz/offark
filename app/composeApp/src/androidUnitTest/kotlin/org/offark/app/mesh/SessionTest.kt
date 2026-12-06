package org.offark.app.mesh

import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withTimeoutOrNull
import org.offark.app.messages.toHex
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class SessionTest {

    @Test
    fun framingReassemblesAtEveryMtu() {
        val rnd = Random(3)
        val records = List(30) { i -> OamRecord.encode(if (i % 2 == 0) OamRecord.DATA else OamRecord.HS1, ByteArray(rnd.nextInt(0, 5_000)).also { rnd.nextBytes(it) }) }
        val stream = records.fold(ByteArray(0)) { a, b -> a + b }
        for (mtu in listOf(23, 185, 244, 512)) {
            val frameSize = mtu - 3
            val frames = OamRecord.frames(stream, frameSize)
            assertTrue(frames.all { it.size <= frameSize })
            val r = RecordReader()
            val got = frames.flatMap { r.push(it) }
            assertEquals(records.size, got.size)
            assertTrue(!r.pending)
            // and byte by byte
            val r2 = RecordReader()
            assertEquals(records.size, stream.flatMap { r2.push(byteArrayOf(it)) }.size)
        }
        assertFailsWith<MeshFormatException> { RecordReader().push(byteArrayOf(0x55, 1, 0)) }
        assertFailsWith<MeshFormatException> { RecordReader().push(byteArrayOf(OamRecord.DATA.toByte(), -1, -1, 0x7f)) } // 2 MB
        assertFailsWith<MeshFormatException> { RecordReader().push(byteArrayOf(OamRecord.DATA.toByte(), -1, -1, -1, 1)) }
    }

    @Test
    fun twoPhonesExchangeEverythingAtSmallMtus() {
        for (frame in listOf(20, 182, 241, 509)) {
            val sim = MeshSim(2, seed = frame, frameSize = frame)
            val (a, b) = sim.phones
            val ab = List(5) { a.send(b, "de A a B $it") }
            val ba = List(3) { b.send(a, "de B a A $it") }
            val r = sim.encounter(a, b)
            assertEquals(OamSession.State.COMPLETE, r.a.state, "frame $frame: ${r.a.error}")
            assertEquals(OamSession.State.COMPLETE, r.b.state)
            assertEquals(1, r.a.version)
            println("frame $frame B: ${r.a.stats} frames=${r.frames}")
            // The GCS filter has a small false-positive rate (~0.1 %, random identities each run): an item can
            // be skipped in one encounter. The per-session salt changes the false positives, so the next
            // encounter fixes it. Allow a couple of encounters before checking (this used to be flaky).
            repeat(3) {
                if (b.inbox.size == 5 && a.inbox.size == 3 && ab.all { a.delivered(it.envelope.id.toHex()) } &&
                    ba.all { b.delivered(it.envelope.id.toHex()) } && a.box.heldMessages.size + b.box.heldMessages.size == 0
                ) return@repeat
                sim.now += 10 * 60_000
                sim.encounter(b, a)
            }
            assertEquals(5, b.inbox.size); assertEquals(3, a.inbox.size)
            assertEquals(ab.map { it.messageId.toHex() }.toSet(), b.inbox.map { it.messageId.toHex() }.toSet())
            // receipts emitted by the recipients reached the senders and purged the copies
            assertTrue(ab.all { a.delivered(it.envelope.id.toHex()) })
            assertTrue(ba.all { b.delivered(it.envelope.id.toHex()) })
            assertEquals(0, a.box.heldMessages.size + b.box.heldMessages.size)
            // then: nothing new to exchange
            sim.now += 10 * 60_000
            val r3 = sim.encounter(a, b)
            assertEquals(0, r3.a.stats.itemsSent + r3.b.stats.itemsSent)
        }
    }

    @Test
    fun versionNegotiation() {
        val sim = MeshSim(2)
        val (a, b) = sim.phones
        // initiator 1..3, responder 1..1 -> 1
        val sa = OamSession(true, a.node, SessionConfig(maxVersion = 3))
        val sb = OamSession(false, b.node, SessionConfig())
        sb.start(0)
        val f = sb.onFrame(sa.start(0).fold(ByteArray(0)) { x, y -> x + y }, 1)
        f.forEach { sa.onFrame(it, 2) }
        assertEquals(1, sa.version); assertEquals(1, sb.version)
        // incompatible: initiator only 2..3
        val sc = OamSession(true, a.node, SessionConfig(minVersion = 2, maxVersion = 3))
        val sd = OamSession(false, b.node, SessionConfig())
        sd.start(0)
        val back = sd.onFrame(sc.start(0).fold(ByteArray(0)) { x, y -> x + y }, 1)
        assertEquals(OamSession.Error.VERSION, sd.error)
        back.forEach { sc.onFrame(it, 2) }
        assertEquals(OamSession.State.FAILED, sc.state)
        assertEquals(OamSession.Error.VERSION, sc.error)
        assertTrue(sc.peerError)
    }

    @Test
    fun busyRefusalAndGate() {
        val sim = MeshSim(2)
        val (a, b) = sim.phones
        val sa = a.node.session(true)
        val sb = b.node.session(false)
        sb.start(0)
        val hs1 = sa.start(0)
        val busy = sb.refuseBusy()
        hs1.forEach { sb.onFrame(it, 1) }
        busy.forEach { sa.onFrame(it, 1) }
        assertEquals(OamSession.Error.BUSY, sa.error)
        val g = PeerGate()
        val p1 = byteArrayOf(1, 2, 3, 4, 5, 6, 7, 8)
        assertTrue(g.tryOpen(p1, 0)); g.close()
        assertTrue(!g.tryOpen(p1, 9 * 60_000L)) // same ephemeral id within 10 min
        assertTrue(g.tryOpen(p1, 10 * 60_000L)); g.close()
        repeat(4) { i -> assertTrue(g.tryOpen(byteArrayOf(i.toByte()), 0)) }
        assertTrue(!g.tryOpen(byteArrayOf(9), 0)) // max 4 links
    }

    @Test
    fun timeouts() {
        val sim = MeshSim(2)
        val (a, b) = sim.phones
        val sa = a.node.session(true)
        sa.start(0)
        assertTrue(sa.onTick(5_000).isEmpty() && !sa.isDone)
        sa.onTick(10_001)
        assertEquals(OamSession.Error.TIMEOUT, sa.error)
        // a silent peer after the handshake: idle timeout, and the peer is told
        val sc = a.node.session(true)
        val sd = b.node.session(false)
        sd.start(0)
        val toC = sd.onFrame(sc.start(0).fold(ByteArray(0)) { x, y -> x + y }, 1)
        // D gets C's HELLO, FILTER and DONE; D's answer is lost, so C waits in vain
        toC.flatMap { sc.onFrame(it, 2) }.forEach { sd.onFrame(it, 3) }
        assertEquals(OamSession.State.SYNC, sc.state)
        val bye = sc.onTick(10_003)
        assertEquals(OamSession.Error.TIMEOUT, sc.error)
        assertTrue(bye.isNotEmpty())
        sd.onFrame(bye.fold(ByteArray(0)) { x, y -> x + y }, 10_004)
        assertEquals(OamSession.Error.TIMEOUT, sd.error); assertTrue(sd.peerError)
    }

    @Test
    fun capsPerEncounter() {
        val sim = MeshSim(3)
        val (a, b, c) = sim.phones
        repeat(40) { a.send(c, "mensaje $it " + "x".repeat(200)) }
        val cfg = SessionConfig(maxItemsIn = 10, maxBytesIn = 6_000)
        val r = sim.encounter(a, b, cfg)
        assertEquals(OamSession.State.COMPLETE, r.a.state)
        assertTrue(r.a.stats.itemsSent <= 10 && r.a.stats.bytesSent <= 6_000, "${r.a.stats}")
        assertEquals(r.a.stats.itemsSent, b.box.heldMessages.size)
        // the rest goes in later encounters
        var rounds = 0
        while (b.box.heldMessages.size < 40 && rounds++ < 20) { sim.now += 600_000; sim.encounter(a, b, cfg) }
        assertEquals(40, b.box.heldMessages.size)
    }

    @Test
    fun droppedLinkKeepsWhatArrived() {
        val sim = MeshSim(2)
        val (a, b) = sim.phones
        repeat(10) { a.send(sim.phones[1], "corte $it") }
        val r = sim.encounter(a, b, cutAfter = 12)
        assertEquals(OamSession.State.FAILED, r.a.state)
        assertTrue(b.inbox.size < 10)
        // handed is only counted after FIN
        assertTrue(a.box.heldMessages.all { it.handed == 0 })
        sim.now += 600_000
        val r2 = sim.encounter(a, b)
        assertEquals(OamSession.State.COMPLETE, r2.a.state)
        // B already holds some: its GCS filter has a ~0.1 % false-positive rate per item (random keys each
        // run), so an item can be skipped in one encounter and passes in the next (new salt), as in
        // twoPhonesExchangeEverythingAtSmallMtus. Without this the test failed now and then (~1 in 200).
        repeat(3) { if (b.inbox.size < 10) { sim.now += 600_000; sim.encounter(a, b) } }
        assertEquals(10, b.inbox.size)
        assertEquals(10, b.inbox.map { it.messageId.toHex() }.toSet().size)
    }

    @Test
    fun tamperedOrGarbageFramesFailCleanly() {
        val sim = MeshSim(2, seed = 9)
        val (a, b) = sim.phones
        repeat(3) { a.send(b, "hola $it") }
        // flip a bit in a frame once the link is encrypted
        var n = 0
        val r = sim.encounter(a, b, tamper = { f -> if (++n == 3) f.copyOf().also { it[it.size - 1] = (it[it.size - 1].toInt() xor 0x40).toByte() } else f })
        assertEquals(OamSession.State.FAILED, r.b.state, "B must not accept an altered frame")
        assertTrue(r.b.error != null)
        // fuzz: random frames into fresh responders and into established sessions
        val rnd = Random(11)
        repeat(3_000) { i ->
            val s = b.node.session(false)
            s.start(0)
            if (i % 2 == 1) {
                val init = a.node.session(true)
                s.onFrame(init.start(0).fold(ByteArray(0)) { x, y -> x + y }, 1).forEach { init.onFrame(it, 1) }
            }
            repeat(rnd.nextInt(1, 6)) {
                val f = ByteArray(rnd.nextInt(1, 300)).also { rnd.nextBytes(it) }
                if (rnd.nextInt(4) == 0) f[0] = OamRecord.DATA.toByte()
                s.onFrame(f, 2)
            }
            s.onTick(100_000)
            assertTrue(s.isDone)
        }
    }

    @Test
    fun maliciousItemsAreSkipped() {
        // A peer that sends bad items inside a valid session: each is rejected; three in a row end it.
        val sim = MeshSim(2)
        val (a, b) = sim.phones
        val evil = object : SyncPeer by a.node {
            override fun outgoing(peerHas: (ByteArray) -> Boolean, now: Long) = sequence {
                // expired, future, too many hops, then a valid one
                val p = ByteArray(16 + 32 + 16 + 32 + 32).also { Random(1).nextBytes(it) }
                val today = MeshDay.of(now)
                yield(Envelope.message(p, today - 20, 14))
                yield(Envelope.message(p, today + 5, 14))
                yield(Envelope.message(p, today, 14).withHops(32))
                yield(Envelope.message(p, today, 14))
            }
        }
        val sa = OamSession(true, evil)
        val sb = b.node.session(false)
        val toB = ArrayDeque(sa.start(sim.now)); val toA = ArrayDeque(sb.start(sim.now))
        var guard = 0
        while ((toA.isNotEmpty() || toB.isNotEmpty()) && guard++ < 10_000) {
            toB.removeFirstOrNull()?.let { toA.addAll(sb.onFrame(it, sim.now)) }
            toA.removeFirstOrNull()?.let { toB.addAll(sa.onFrame(it, sim.now)) }
        }
        assertEquals(3, sb.stats.rejected)
        assertEquals(1, sb.stats.itemsAccepted)
        assertEquals(1, b.box.heldMessages.size)
        assertEquals(OamSession.State.COMPLETE, sb.state)
    }

    @Test
    fun runsOverASuspendingPipe() = runTest {
        // Virtual time (it used the wall clock: under load the 50 ms polls and the session timeouts raced).
        val sim = MeshSim(2)
        val (a, b) = sim.phones
        repeat(4) { a.send(b, "por tubería $it") }
        class ChanPipe(val inbox: Channel<ByteArray>, val outbox: Channel<ByteArray>) : MeshPipe {
            override val frameSize = 182
            override suspend fun send(frame: ByteArray) { outbox.send(frame) }
            override suspend fun receive(timeoutMs: Long) = withTimeoutOrNull(timeoutMs) { inbox.receive() }
            override val isClosed = false
        }
        val ab = Channel<ByteArray>(Channel.UNLIMITED)
        val ba = Channel<ByteArray>(Channel.UNLIMITED)
        val clock = { sim.now + testScheduler.currentTime }
        val sa = a.node.session(true)
        val sb = b.node.session(false)
        val j = launch { OamLink.run(sb, ChanPipe(ab, ba), clock, pollMs = 50) }
        OamLink.run(sa, ChanPipe(ba, ab), clock, pollMs = 50)
        j.join()
        assertEquals(OamSession.State.COMPLETE, sa.state)
        assertEquals(OamSession.State.COMPLETE, sb.state)
        assertEquals(4, b.inbox.size)
    }
}
