package org.offark.app.mesh

import org.offark.app.messages.LxField
import org.offark.app.messages.LxIdentity
import org.offark.app.messages.SenderKey
import org.offark.app.messages.SharedPoint
import org.offark.app.messages.toHex
import kotlin.random.Random
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Tablón (F11): notice format, policy (rate, deletions, expiry, quota), propagation in the simulator, fuzz; F5b/F6e round trip. */
class BoardTest {
    private val now = MeshSim.START
    private val today = MeshDay.of(now)
    private val rnd = Random(21)

    // Proof of work at full cost only where we measure it; elsewhere cheap (every phone in a test agrees).
    @BeforeTest fun cheapStamps() { Board.stampBits = 8 }
    @AfterTest fun restoreStamps() { Board.stampBits = Board.DEFAULT_STAMP_BITS }

    private fun notice(a: LxIdentity, text: String = "Agua potable en la fuente de la plaza", t: Long = now, ttl: Int = 2,
                       cat: BoardCategory = BoardCategory.WATER, lat: Double? = 40.416775, lon: Double? = -3.703790,
                       precision: BoardPrecision = BoardPrecision.APPROX, deletes: ByteArray? = null, point: SharedPoint? = null) =
        Board.create(a, cat, text, t, ttl, lat, lon, precision, deletes, point)

    // ----------------------------------------------------------------- format

    @Test
    fun everyCategoryLivesItsDefault() {
        val a = LxIdentity.generate()
        for (c in BoardCategory.entries) {
            assertTrue(c.defaultTtlDays in 1..Board.MAX_TTL_DAYS, c.key)
            val n = Board.parse(notice(a, cat = c, ttl = c.defaultTtlDays))
            assertEquals(c, n.category); assertEquals(c.defaultTtlDays, n.ttlDays)
        }
        assertTrue(Board.MAX_TTL_DAYS <= Envelope.MAX_TTL_DAYS)
        assertEquals(180, BoardCategory.PEOPLE.defaultTtlDays)
    }

    @Test
    fun createParseAndPrivacyRounding() {
        val a = LxIdentity.generate()
        val env = notice(a)
        val decoded = Envelope.decode(env.encode())
        assertContentEquals(env.id, decoded.id)
        assertEquals(Envelope.TYPE_BOARD, decoded.type)
        val n = Board.parse(decoded)
        assertEquals("Agua potable en la fuente de la plaza", n.text)
        assertEquals(BoardCategory.WATER, n.category)
        assertContentEquals(a.address, n.author)
        assertEquals(40.417, n.lat); assertEquals(-3.704, n.lon) // ~100 m by default
        assertEquals(3, n.decimals)
        assertEquals(today + 2, n.expiryDay)
        assertTrue(Board.stampValid(env.id, env.stamp))
        println("Board notice: ${env.encodedSize} B on the wire (text ${n.text.length} chars)")
        assertTrue(env.encodedSize < 500)
        // exact and none
        assertEquals(40.41678, Board.parse(notice(a, precision = BoardPrecision.EXACT)).lat)
        val none = Board.parse(notice(a, precision = BoardPrecision.NONE))
        assertNull(none.lat); assertNull(none.lon)
        // a shared point follows the notice's precision
        val sp = SharedPoint("Fuente", "water", 40.416775, -3.703790, "yes", now - 3_600_000, "Grifo azul")
        val withPoint = Board.parse(notice(a, point = sp))
        assertEquals("Fuente", withPoint.point?.name)
        assertEquals(40.417, withPoint.point?.lat)
        assertEquals("yes", withPoint.point?.stock)
        // limits
        assertFailsWith<IllegalArgumentException> { notice(a, text = "x".repeat(Board.MAX_TEXT_CHARS + 1)) }
        assertFailsWith<IllegalArgumentException> { notice(a, ttl = Board.MAX_TTL_DAYS + 1) }
        // 280 emoji still fit
        Board.parse(notice(a, text = "💧".repeat(140), point = sp))
    }

    @Test
    fun forgeriesAreRejected() {
        val a = LxIdentity.generate()
        val env = notice(a)
        val body = env.body
        // text changed, stamp redone: the signature fails
        val forged = body.copyOf().also { it[it.size - 20] = (it[it.size - 20].toInt() xor 1).toByte() }
        val forgedEnv = Envelope(Envelope.TYPE_BOARD, env.createdDay, env.ttlDays, 0, null, null, Board.makeStamp(Board.idOf(forged)), forged)
        assertFailsWith<MeshFormatException> { Board.parse(forgedEnv) }
        // someone else's key in front of my signed part
        val b = LxIdentity.generate()
        val swapped = b.publicKey + body.copyOfRange(64, body.size)
        assertFailsWith<MeshFormatException> {
            Board.parse(Envelope(Envelope.TYPE_BOARD, env.createdDay, env.ttlDays, 0, null, null, Board.makeStamp(Board.idOf(swapped)), swapped))
        }
        // a mule stretching the life (header is not signed, the copy inside is)
        assertFailsWith<MeshFormatException> { Board.parse(Envelope(Envelope.TYPE_BOARD, env.createdDay, 7, 0, null, null, env.stamp, body)) }
        assertFailsWith<MeshFormatException> { Board.parse(Envelope(Envelope.TYPE_BOARD, env.createdDay + 1, 2, 0, null, null, env.stamp, body)) }
        // no proof of work
        assertFailsWith<MeshFormatException> { Board.parse(Envelope(Envelope.TYPE_BOARD, env.createdDay, 2, 0, null, null, ByteArray(32), body)) }
        // strict envelope: type 3 needs exactly the stamp flag and ttl ≤ Board.MAX_TTL_DAYS
        val wire = env.encode()
        assertFailsWith<MeshFormatException> { Envelope.decode(wire.copyOf().also { it[1] = 0 }) }
        assertFailsWith<MeshFormatException> { Envelope.decode(wire.copyOf().also { it[1] = (Envelope.FLAG_STAMP or Envelope.FLAG_ACK).toByte() }) }
        assertFailsWith<MeshFormatException> { Envelope.decode(wire.copyOf().also { it[4] = (Board.MAX_TTL_DAYS + 1).toByte() }) }
        // the message box never takes a notice
        assertIs<Offer.Rejected>(MuleBox(ByteArray(32)).offer(env, now) { false })
    }

    @Test
    fun fuzzNoticesOnlyFailCleanly() {
        val a = LxIdentity.generate()
        val base = notice(a, point = SharedPoint("P", "water", 1.0, 2.0)).encode()
        val box = BoardBox()
        var accepted = 0
        repeat(20_000) { i ->
            val b = when (i % 3) {
                0 -> ByteArray(rnd.nextInt(0, 600)).also { rnd.nextBytes(it); if (it.isNotEmpty()) it[0] = 3 }
                1 -> base.copyOf().also { m -> repeat(rnd.nextInt(1, 6)) { m[rnd.nextInt(m.size)] = rnd.nextInt(256).toByte() } }
                else -> base.copyOf(rnd.nextInt(base.size))
            }
            val env = try { Envelope.decode(b) } catch (_: MeshFormatException) { return@repeat }
            try { Board.parse(env) } catch (_: MeshFormatException) { }
            if (box.offer(env, now) == Offer.Accepted) accepted++
        }
        // header bytes that are not covered (hops) can change and still be the same notice: at most that one
        assertTrue(accepted <= 1, "accepted $accepted mutants")
        // payloads built to blow up a msgpack reader: huge counts, deep nesting
        val evil = listOf(byteArrayOf(0xdd.toByte(), 0x7f, -1, -1, -1), ByteArray(1500) { 0x91.toByte() }, byteArrayOf(0xdf.toByte(), 0x7f, -1, -1, -1))
        for (p in evil) assertFailsWith<IllegalArgumentException> { org.offark.app.messages.MsgPack.unpack(p) }
    }

    // ----------------------------------------------------------------- policy

    @Test
    fun rateLimitPerAuthor() {
        val a = LxIdentity.generate()
        val box = BoardBox()
        val results = List(7) { box.offer(notice(a, text = "aviso $it"), now) }
        assertEquals(5, results.count { it == Offer.Accepted })
        assertTrue(results.drop(5).all { it is Offer.Rejected })
        // another author is not affected
        assertEquals(Offer.Accepted, box.offer(notice(LxIdentity.generate()), now))
        // over several days: never more than 10 alive per author
        val c = LxIdentity.generate()
        val box2 = BoardBox()
        var ok = 0
        for (d in 0 until 4) for (k in 0 until 5) if (box2.offer(notice(c, text = "d$d k$k", t = now - (3 - d) * 86_400_000L, ttl = 7), now) == Offer.Accepted) ok++
        assertEquals(Board.MAX_ALIVE_PER_AUTHOR, ok)
        // deletions have their own daily limit
        val e = LxIdentity.generate()
        val box3 = BoardBox()
        val dels = List(7) { box3.offer(notice(e, text = "", deletes = ByteArray(32) { b -> (b + it).toByte() }, precision = BoardPrecision.NONE), now) }
        assertEquals(Board.DELETIONS_PER_AUTHOR_PER_DAY, dels.count { it == Offer.Accepted })
    }

    @Test
    fun deletionsExpiryHiddenAndQuota() {
        val a = LxIdentity.generate()
        val n = notice(a)
        val del = notice(a, text = "", deletes = n.id, precision = BoardPrecision.NONE)
        // deletion first, the notice later: never accepted
        val box = BoardBox()
        assertEquals(Offer.Accepted, box.offer(del, now))
        assertEquals(Offer.Duplicate, box.offer(n, now))
        assertNull(box.notice(n.id))
        assertTrue(box.syncIds().any { it.contentEquals(n.id) }, "a deleted id is announced as known")
        // the notice first, then its deletion
        val box2 = BoardBox()
        box2.offer(n, now); assertNotNull(box2.notice(n.id))
        box2.offer(del, now); assertNull(box2.notice(n.id))
        // someone else cannot delete it
        val box3 = BoardBox()
        box3.offer(n, now)
        box3.offer(notice(LxIdentity.generate(), text = "", deletes = n.id, precision = BoardPrecision.NONE), now)
        assertNotNull(box3.notice(n.id))
        // expiry
        assertIs<Offer.Rejected>(BoardBox().offer(n, now + 3 * 86_400_000L))
        box3.purgeExpired(today + 3)
        assertEquals(0, box3.size)
        // hidden author: neither accepted nor kept
        val box4 = BoardBox(hiddenAuthors = setOf(a.address.toHex()))
        assertIs<Offer.Rejected>(box4.offer(n, now))
        val box5 = BoardBox(); box5.offer(n, now); box5.hide(a.address.toHex()); assertEquals(0, box5.size)
        // quota: oldest out first, mine never
        val small = BoardBox(quotaBytes = 2_000)
        val mine = notice(a, text = "mío")
        small.addOwn(mine, now)
        val many = List(12) { i -> notice(LxIdentity.generate(), text = "aviso $i", t = now - (i % 3) * 86_400_000L) }
        many.forEach { small.offer(it, now) }
        assertTrue(small.bytes <= 2_000)
        assertNotNull(small.notice(mine.id))
        assertTrue(small.held.none { !it.own && it.env.createdDay == today - 2 }, "the oldest go first")
        assertTrue(many.filter { it.createdDay == today }.all { small.notice(it.id) != null }, "today's stay")
    }

    // ----------------------------------------------------------------- simulator

    private fun spread(sim: MeshSim, rounds: Int) {
        repeat(rounds) {
            val x = sim.phones.random(sim.rnd)
            val y = sim.phones.filter { it !== x }.random(sim.rnd)
            sim.encounter(x, y)
        }
    }

    @Test
    fun noticesSpreadAreDeletedAndExpireAcrossPhones() {
        val sim = MeshSim(8, seed = 4)
        val a = sim.phones[0]
        val n = notice(a.identity, t = sim.now)
        a.node.board.addOwn(n, sim.now)
        // a private message travels at the same time and is unaffected
        val msg = a.send(sim.phones[7], "hola")
        spread(sim, 60)
        assertEquals(8, sim.phones.count { it.node.board.notice(n.id) != null }, "every phone carries the notice")
        assertTrue(sim.phones[7].inbox.any { it.content == "hola" })
        assertTrue(a.delivered(msg.envelope.id.toHex()))
        assertTrue(sim.phones.drop(1).all { p -> p.node.board.held.first { it.id.contentEquals(n.id) }.env.hops >= 1 })
        // the author deletes it: the deletion reaches everyone and the notice is gone everywhere
        val del = notice(a.identity, text = "", t = sim.now, deletes = n.id, precision = BoardPrecision.NONE)
        a.node.board.addOwn(del, sim.now)
        assertNull(a.node.board.notice(n.id))
        spread(sim, 60)
        assertEquals(0, sim.phones.count { it.node.board.notice(n.id) != null }, "deleted everywhere")
        assertEquals(8, sim.phones.count { it.node.board.notice(del.id) != null })
        // a stale copy offered again (a phone that was away) is refused
        assertEquals(Offer.Duplicate, sim.phones[3].node.offer(n.withHops(5), sim.now))
        // three days later everything expired
        val m = notice(sim.phones[2].identity, text = "Peligro: puente caído", cat = BoardCategory.DANGER, t = sim.now, ttl = 1)
        sim.phones[2].node.board.addOwn(m, sim.now)
        spread(sim, 30)
        assertTrue(sim.phones.count { it.node.board.notice(m.id) != null } >= 6)
        sim.advanceDays(3)
        sim.phones.forEach { it.node.board.purgeExpired(MeshDay.of(sim.now)) }
        assertEquals(0, sim.phones.sumOf { it.node.board.size })
        assertIs<Offer.Rejected>(sim.phones[1].node.offer(m, sim.now))
    }

    @Test
    fun spammerIsCappedAcrossTheMesh() {
        val sim = MeshSim(6, seed = 9)
        val spammer = sim.phones[0]
        // a modified app could hold 30 notices of its own: each other phone keeps at most 5 for that day
        repeat(30) { spammer.node.board.addOwn(notice(spammer.identity, text = "spam $it", t = sim.now), sim.now) }
        spread(sim, 40)
        for (p in sim.phones.drop(1)) assertTrue(p.node.board.size <= Board.PER_AUTHOR_PER_DAY, "${p.name} holds ${p.node.board.size}")
        assertTrue(sim.phones.drop(1).all { it.node.board.size == Board.PER_AUTHOR_PER_DAY })
    }

    /** A build from before the Tablón announces no capability: it must never get a notice (it would count it as malformed). */
    @Test
    fun oldPeersGetNoNotices() {
        val sim = MeshSim(2, seed = 2)
        val (a, b) = sim.phones
        a.node.board.addOwn(notice(a.identity, t = sim.now), sim.now)
        a.send(b, "para B")
        val sa = a.node.session(true, SessionConfig())
        val sb = b.node.session(false, SessionConfig(caps = 0))
        val toB = ArrayDeque(sa.start(sim.now)); val toA = ArrayDeque(sb.start(sim.now))
        var guard = 0
        while ((toA.isNotEmpty() || toB.isNotEmpty()) && guard++ < 10_000) {
            toB.removeFirstOrNull()?.let { toA.addAll(sb.onFrame(it, sim.now)) }
            toA.removeFirstOrNull()?.let { toB.addAll(sa.onFrame(it, sim.now)) }
        }
        assertEquals(OamSession.State.COMPLETE, sb.state)
        assertEquals(0, sb.stats.rejected)
        assertEquals(1, sb.stats.forMe)
        assertEquals(0, b.node.board.size)
        assertEquals(0, sa.peerCaps)
    }

    // ----------------------------------------------------------------- F5b / F6e over the mesh

    @Test
    fun sharedPointAndSenderKeyRoundTrip() {
        val sim = MeshSim(3, seed = 6)
        val (a, mule, b) = sim.phones
        val sp = SharedPoint("Alijo norte", "cache", 40.5, -3.6, "yes", now - 86_400_000L, "Bajo la piedra")
        val fields = linkedMapOf<Any, Any?>(
            LxField.CUSTOM_TYPE to "org.offark.point", LxField.CUSTOM_DATA to sp.toField(),
            LxField.CUSTOM_META to linkedMapOf<Any, Any?>(SenderKey.META to a.identity.publicKey),
        )
        val out = MeshCompose.compose(a.identity, b.identity.publicKey, "📦 Alijo norte", sim.now, 14, a.node.settings, a.box.phoneSecret, fields)
        a.box.addOwn(out.envelope, out.ackSecret, sim.now)
        sim.encounter(a, mule)
        sim.encounter(mule, b)
        val m = b.inbox.single()
        val got = SharedPoint.fromField(m.fields[LxField.CUSTOM_DATA.toLong()])
        assertEquals(sp.copy(confirmed = sp.confirmed / 1000 * 1000), got)
        assertContentEquals(a.identity.publicKey, SenderKey.of(m), "the key in the message is the sender's")
        // the receipt (with the ack secret merged into the same meta map) came back
        sim.encounter(b, mule); sim.encounter(mule, a)
        assertTrue(a.delivered(out.envelope.id.toHex()))
        // a key that is not the sender's is ignored
        val liar = MeshCompose.compose(a.identity, b.identity.publicKey, "x", sim.now, 14, a.node.settings, a.box.phoneSecret,
            linkedMapOf(LxField.CUSTOM_META to linkedMapOf<Any, Any?>(SenderKey.META to mule.identity.publicKey)))
        a.box.addOwn(liar.envelope, liar.ackSecret, sim.now)
        sim.encounter(a, b)
        assertNull(SenderKey.of(b.inbox.first { it.content == "x" }))
    }

    @Test
    fun stampCostAtFullDifficulty() {
        Board.stampBits = Board.DEFAULT_STAMP_BITS
        val a = LxIdentity.generate()
        val times = List(3) {
            val t0 = System.nanoTime()
            val env = notice(a, text = "medida $it")
            val ms = (System.nanoTime() - t0) / 1_000_000
            assertTrue(Board.stampValid(env.id, env.stamp))
            ms
        }
        println("Board stamp ${Board.DEFAULT_STAMP_BITS} bits (JVM, this PC): ${times.joinToString()} ms")
        val t0 = System.nanoTime()
        repeat(1000) { Board.stampValid(a.address + ByteArray(16), ByteArray(32)) }
        println("Board stamp check: ${(System.nanoTime() - t0) / 1000 / 1000.0} µs each")
    }
}
