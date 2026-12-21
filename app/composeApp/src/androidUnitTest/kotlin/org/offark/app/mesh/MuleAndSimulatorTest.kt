package org.offark.app.mesh

import org.offark.app.messages.LxIdentity
import org.offark.app.messages.LxReadResult
import org.offark.app.messages.Lxmf
import org.offark.app.messages.hexToBytes
import org.offark.app.messages.toHex
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

class MuleAndSimulatorTest {
    private val now = MeshSim.START
    private val today = MeshDay.of(now)
    private val rnd = Random(5)
    private fun paper(dest: ByteArray = ByteArray(16).also { rnd.nextBytes(it) }, blocks: Int = 20) =
        dest + ByteArray(32 + 16 + 16 * blocks + 32).also { rnd.nextBytes(it) }
    private val notMe: (ByteArray) -> Boolean = { false }

    // ----------------------------------------------------------------- policy

    @Test
    fun quotaAndEvictionOrder() {
        val box = MuleBox(ByteArray(32), MuleConfig(quotaBytes = 3_000))
        val old = Envelope.message(paper(), today - 10, 30, sketch = Sketch.empty())
        val spread = Envelope.message(paper(), today - 1, 30, sketch = ByteArray(16) { 0x0f })
        val fresh = Envelope.message(paper(), today, 30, sketch = Sketch.empty())
        for (e in listOf(old, spread, fresh)) assertEquals(Offer.Accepted, box.offer(e, now, notMe))
        assertTrue(box.carriedBytes <= 3_000)
        // 3 x ~420 B fit; now fill up: the most spread goes first, then the oldest
        val more = List(6) { Envelope.message(paper(), today, 30, sketch = Sketch.empty()) }
        more.forEach { box.offer(it, now, notMe) }
        assertTrue(box.carriedBytes <= 3_000)
        assertNull(box.message(spread.id), "most spread evicted first")
        assertNull(box.message(old.id), "then the oldest")
        assertTrue(box.events.any { it is MuleEvent.Evicted })
        // own messages never count nor get evicted
        val mine = Envelope.message(paper(), today, 14)
        box.addOwn(mine, null, now)
        repeat(10) { box.offer(Envelope.message(paper(), today, 30), now, notMe) }
        assertTrue(box.message(mine.id)!!.own)
        // a message bigger than the whole quota is refused
        val tiny = MuleBox(ByteArray(32), MuleConfig(quotaBytes = 100))
        assertEquals(Offer.Full, tiny.offer(Envelope.message(paper(), today, 14), now, notMe))
    }

    @Test
    fun datesHopsAndDuplicates() {
        val box = MuleBox(ByteArray(32))
        val e = Envelope.message(paper(), today, 14)
        assertEquals(Offer.Accepted, box.offer(e, now, notMe))
        assertEquals(1, box.message(e.id)!!.env.hops)
        assertEquals(Offer.Duplicate, box.offer(e, now, notMe))
        assertIs<Offer.Rejected>(box.offer(Envelope.message(paper(), today - 15, 14), now, notMe))
        assertIs<Offer.Rejected>(box.offer(Envelope.message(paper(), today + 2, 14), now, notMe))
        assertIs<Offer.Rejected>(box.offer(Envelope.message(paper(), today, 14).withHops(32), now, notMe))
        // the old gap: 90 days restarting at every hop. Now the sender's date travels with it.
        val chain = Envelope.message(paper(), today, 3)
        var env = chain
        var t = now
        repeat(5) { day ->
            val b = MuleBox(ByteArray(32))
            val o = b.offer(env, t, notMe)
            if (day <= 3) assertEquals(Offer.Accepted, o) else assertIs<Offer.Rejected>(o)
            env = b.message(chain.id)?.env ?: env
            t += 24L * 3600 * 1000
        }
        // expired items are purged
        box.purgeExpired(today + 15)
        assertNull(box.message(e.id))
    }

    @Test
    fun aForgedReceiptCannotBuryAMessageAtItsDestination() {
        // a peer holding M makes up a secret, sends its receipt and then M with the ackHash swapped to match it
        val me = ByteArray(16).also { rnd.nextBytes(it) }
        val forMe: (ByteArray) -> Boolean = { it.contentEquals(me) }
        val evil = Receipts.newSecret()
        val body = paper(me)
        val m = Envelope.message(body, today, 14, Receipts.hashOf(Receipts.newSecret()))
        val swapped = Envelope.message(body, today, 14, Receipts.hashOf(evil))
        val box = MuleBox(ByteArray(32))
        box.offer(Envelope.receipt(m.id, evil, today, 14), now, forMe)
        assertIs<Offer.ForMe>(box.offer(swapped, now, forMe))
        // once opened, it is not taken again
        box.deliveredToMe(m, null, false, now)
        assertEquals(Offer.Duplicate, box.offer(m, now, forMe))
    }

    @Test
    fun receiptsPurgeAndDeliver() {
        val secret = Receipts.newSecret()
        val e = Envelope.message(paper(), today, 14, Receipts.hashOf(secret))
        val mule = MuleBox(ByteArray(32))
        mule.offer(e, now, notMe)
        // a forged receipt (wrong secret) purges nothing
        val forged = Envelope.receipt(e.id, Receipts.newSecret(), today, 14)
        assertEquals(Offer.Accepted, mule.offer(forged, now, notMe))
        assertTrue(mule.message(e.id) != null)
        // the real one does, and the message is not accepted again
        val real = Envelope.receipt(e.id, secret, today, 14)
        assertEquals(Offer.Accepted, mule.offer(real, now, notMe))
        assertNull(mule.message(e.id))
        assertTrue(mule.events.any { it is MuleEvent.Purged })
        assertEquals(Offer.Duplicate, mule.offer(e, now, notMe))
        assertTrue(mule.syncIds().any { it.contentEquals(e.id) }, "delivered tid goes in the filter")
        // a receipt that arrives before the message also stops it
        val other = MuleBox(ByteArray(32))
        other.offer(real, now, notMe)
        assertEquals(Offer.Duplicate, other.offer(e, now, notMe))
        // sender side
        val sender = MuleBox(ByteArray(32))
        sender.addOwn(e, secret, now)
        assertEquals(Offer.DeliveredMine, sender.offer(real, now, notMe))
        assertTrue(sender.events.contains(MuleEvent.Delivered(e.id.toHex())))
        assertNull(sender.message(e.id))
        // receipt quota: 10 % of the carry quota, unverified ones go first
        val small = MuleBox(ByteArray(32), MuleConfig(quotaBytes = 10_000))
        repeat(40) { small.offer(Envelope.receipt(ByteArray(32).also { rnd.nextBytes(it) }, Receipts.newSecret(), today, 14), now, notMe) }
        assertTrue(small.receiptBytes <= 1_000)
    }

    @Test
    fun counterMergesByOr() {
        val tid = ByteArray(32)
        val box = MuleBox(ByteArray(32) { 1 })
        val e = Envelope.message(paper(), today, 14, sketch = Sketch.empty())
        box.offer(e, now, notMe)
        assertEquals(1, Sketch.popCount(box.message(e.id)!!.env.sketch!!))
        val other = Sketch.withBit(Sketch.withBit(Sketch.empty(), 3), 77)
        assertTrue(box.mergeSketch(e.id.copyOf(8), other, now))
        assertTrue(Sketch.popCount(box.message(e.id)!!.env.sketch!!) >= 2)
        assertTrue(!box.mergeSketch(e.id.copyOf(8), other, now)) // nothing new
        // a forged sketch with every bit set is refused (it would make everyone evict the message first)
        val before = Sketch.popCount(box.message(e.id)!!.env.sketch!!)
        assertTrue(!box.mergeSketch(e.id.copyOf(8), ByteArray(Sketch.BYTES) { -1 }, now))
        assertEquals(before, Sketch.popCount(box.message(e.id)!!.env.sketch!!))
        val full = Envelope.message(paper(), today, 14, sketch = ByteArray(Sketch.BYTES) { -1 })
        box.offer(full, now, notMe)
        assertTrue(Sketch.popCount(box.message(full.id)!!.env.sketch!!) <= 1, "a first copy with a forged sketch starts again")
        // counter off: no bit
        val quiet = MuleBox(ByteArray(32), MuleConfig(counter = false))
        quiet.offer(e, now, notMe)
        assertEquals(0, Sketch.popCount(quiet.message(e.id)!!.env.sketch!!))
        assertTrue(tid.isNotEmpty())
    }

    // ----------------------------------------------------------------- simulator

    @Test
    fun chainABCWithReceiptBack() {
        val sim = MeshSim(3, seed = 2)
        val (a, b, c) = sim.phones
        val out = a.send(c, "Estoy bien. Vamos al refugio del norte.")
        val tid = out.envelope.id.toHex()
        sim.encounter(a, b) // A gives it to B
        assertEquals(1, b.box.heldMessages.size)
        assertEquals(1, a.box.message(out.envelope.id)!!.handed, "🤝 handed to 1")
        // The inventory filter (GCS, P = 10) has ~0.1 % false positives by design, with a fresh salt per
        // session: an item it hides passes in the next encounter. So each hand-over may take a second meeting.
        fun meet(x: MeshSim.Phone, y: MeshSim.Phone, done: () -> Boolean) {
            repeat(3) { if (!done()) { sim.now += 3_600_000; sim.encounter(x, y) } }
        }
        meet(b, c) { c.inbox.isNotEmpty() } // B meets C: delivered
        assertEquals(1, c.inbox.size)
        assertEquals("Estoy bien. Vamos al refugio del norte.", c.inbox[0].content)
        assertEquals(true, c.inbox[0].signatureValid)
        assertTrue(c.box.hasTombstone(out.envelope.id))
        // C's receipt goes back to B in that same encounter? No: C emitted it after B sent; next time.
        meet(c, b) { b.box.message(out.envelope.id) == null }
        assertNull(b.box.message(out.envelope.id), "B purged its copy")
        meet(b, a) { a.delivered(tid) }
        assertTrue(a.delivered(tid), "✅ at the sender")
        assertEquals(0, sim.copies(tid))
        // and nothing bounces back
        sim.now += 3_600_000
        sim.encounter(a, c)
        assertEquals(1, c.inbox.size)
    }

    @Test
    fun counterReachesTheSender() {
        val sim = MeshSim(6, seed = 4)
        val p = sim.phones
        val out = p[0].send(p[5], "para alguien lejano")
        // spread among 1..4 (5 never shows up)
        for ((x, y) in listOf(0 to 1, 1 to 2, 2 to 3, 3 to 4, 4 to 1, 1 to 0)) { sim.now += 700_000; sim.encounter(p[x], p[y]) }
        val est = Sketch.estimate(p[0].box.message(out.envelope.id)!!.env.sketch!!)
        println("counter at the sender: ~$est phones (really 5 incl. the sender)")
        assertTrue(est >= 3, "the counter grew: $est")
        assertTrue(p[0].box.events.any { it is MuleEvent.SketchChanged })
    }

    @Test
    fun randomEncountersDeliverEverythingOnce() {
        val sim = MeshSim(20, seed = 42, quotaBytes = 30_000)
        val p = sim.phones
        val sent = ArrayList<Pair<MeshSim.Phone, MeshCompose.Out>>()
        repeat(40) {
            val from = p[sim.rnd.nextInt(p.size)]
            var to = p[sim.rnd.nextInt(p.size)]
            while (to === from) to = p[sim.rnd.nextInt(p.size)]
            sent += from to from.send(to, "mensaje $it " + "·".repeat(sim.rnd.nextInt(10, 300)))
        }
        // garbage the simulation also has to survive: a phone injects random frames now and then
        var encounters = 0
        var maxCarried = 0
        repeat(600) {
            val a = p[sim.rnd.nextInt(p.size)]
            var b = p[sim.rnd.nextInt(p.size)]
            while (b === a) b = p[sim.rnd.nextInt(p.size)]
            sim.now += 600_000L + sim.rnd.nextLong(3_600_000L)
            sim.frameSize = listOf(20, 182, 241, 509)[sim.rnd.nextInt(4)]
            val r = sim.encounter(a, b)
            if (r.a.state == OamSession.State.COMPLETE) encounters++
            maxCarried = maxOf(maxCarried, p.maxOf { it.box.carriedBytes })
        }
        val delivered = sent.count { (_, o) -> p.any { ph -> ph.inbox.any { it.messageId.contentEquals(o.messageId) } } }
        val acked = sent.count { (from, o) -> from.delivered(o.envelope.id.toHex()) }
        val leftover = sent.sumOf { (_, o) -> sim.copies(o.envelope.id.toHex()) }
        println("sim: 20 phones, 600 encounters ($encounters complete), 40 messages: delivered $delivered, receipts at sender $acked, copies left $leftover, max carried ${maxCarried} B")
        assertEquals(600, encounters)
        assertEquals(40, delivered)
        assertTrue(acked >= 36, "receipts reached most senders: $acked")
        assertTrue(maxCarried <= 30_000, "quota held")
        // no duplicates in any inbox
        for (ph in p) assertEquals(ph.inbox.size, ph.inbox.map { it.messageId.toHex() }.toSet().size)
        // each message arrived at its addressee only
        for ((_, o) in sent) {
            val holders = p.filter { ph -> ph.inbox.any { it.messageId.contentEquals(o.messageId) } }
            assertEquals(1, holders.size)
            assertContentEquals(o.envelope.destination, holders[0].identity.address)
        }
    }

    @Test
    fun expiredMessagesAreDropped() {
        val sim = MeshSim(4, seed = 8)
        val (a, b, c, d) = sim.phones
        val sos = a.send(d, "SOS caducado", ttlDays = 3)
        sim.encounter(a, b)
        sim.advanceDays(2); sim.encounter(b, c)
        assertTrue(c.box.message(sos.envelope.id) != null)
        sim.advanceDays(2) // day 4 > created + 3
        val r = sim.encounter(c, d)
        assertEquals(OamSession.State.COMPLETE, r.a.state)
        assertEquals(0, d.inbox.size, "expired: not even sent")
        c.box.purgeExpired(MeshDay.of(sim.now))
        assertNull(c.box.message(sos.envelope.id))
    }

    @Test
    fun switchesOffMeanNoReceiptNoCounter() {
        val sim = MeshSim(3, seed = 3, settings = MeshSettings(receipts = false, counter = false))
        val (a, b, c) = sim.phones
        val out = a.send(c, "sin acuse")
        assertNull(out.envelope.ackHash); assertNull(out.envelope.sketch)
        sim.encounter(a, b); sim.now += 700_000; sim.encounter(b, c)
        assertEquals(1, c.inbox.size)
        assertEquals(0, c.box.heldReceipts.size)
    }

    // ----------------------------------------------------------------- interop

    @Test
    fun meshDeliversReferenceLxmfBytesUnchanged() {
        // Paper message m1 from LxmfVectorsTest (Python lxmf 1.3.0), carried through two mules.
        val bPrv = hexToBytes("65666768696a6b6c6d6e6f707172737475767778797a7b7c7d7e7f808182838485868788898a8b8c8d8e8f909192939495969798999a9b9c9d9e9fa0a1a2a3a4")!!
        val uri = "lxm://cZjtBEK54XSdI-Lq7sfiuBMsRCvgEPvVfnJgMyiqducfzMFQOq4hkyfRTZyZk_RyJCQkJCQkJCQkJCQkJCQkJGZmJPH5LR" +
            "EbVg7-fxavymGBq-emYOze9ep4HG1BgpiMsO0YQicei3VL9_fhX_CzYeJ-HHk_HVT5xu9RbabiMrSRRDbmYG4QwrAEIe723xXSPY" +
            "gYXIhoiLJO3mt1pVu2wb1BhAkm_OZUO7gGUK9DPvh7FNAbO9iLtZ5XaWaneai1XheY4wiCJslOOjc3KRFYP4O795QXf0fgYmSLuu" +
            "gRHO4"
        val paper = Lxmf.parseUri(uri)!!
        val recipient = LxIdentity(bPrv)
        val inbox = ArrayList<org.offark.app.messages.LxOpened>()
        val mule1 = MeshNode(LxIdentity.generate(), MuleBox(ByteArray(32) { 1 }))
        val mule2 = MeshNode(LxIdentity.generate(), MuleBox(ByteArray(32) { 2 }))
        val dest = MeshNode(recipient, MuleBox(ByteArray(32) { 3 }), onMessage = { m, _ -> inbox += m; true })
        // arrived at mule1 by QR: wrapped in a bare envelope
        assertEquals(Offer.Accepted, mule1.box.offer(Envelope.message(paper, today, 14), now) { false })
        fun meet(x: MeshNode, y: MeshNode) {
            val sx = x.session(true); val sy = y.session(false)
            val q1 = ArrayDeque(sx.start(now)); val q2 = ArrayDeque(sy.start(now))
            while (q1.isNotEmpty() || q2.isNotEmpty()) {
                q1.removeFirstOrNull()?.let { q2.addAll(sy.onFrame(it, now)) }
                q2.removeFirstOrNull()?.let { q1.addAll(sx.onFrame(it, now)) }
            }
            assertEquals(OamSession.State.COMPLETE, sx.state)
        }
        meet(mule1, mule2)
        val carried = mule2.box.heldMessages.single().env
        assertContentEquals(paper, carried.body, "LXMF bytes unchanged by the mesh")
        assertEquals("lxm://" + uri.removePrefix("lxm://"), Lxmf.toUri(carried.body))
        meet(mule2, dest)
        assertEquals(1, inbox.size)
        assertEquals("2770454bcfca3ff6d67d03d6cf4ad09b0af2d548556b75378730f25226d95f45", inbox[0].messageId.toHex())
        assertEquals("Hola desde LXMF ✓ ñ", inbox[0].content)
        // and the existing reader still reads what the mesh delivered
        assertIs<LxReadResult.Mine>(Lxmf.read(carried.body, recipient) { null })
        // no receipt secret in a reference message: nothing to emit
        assertEquals(0, dest.box.heldReceipts.size)
    }
}
