package org.offark.app.mesh

import org.offark.app.messages.LxIdentity
import org.offark.app.messages.Lxmf
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class EnvelopeAndGcsTest {
    private val rnd = Random(7)
    private fun bytes(n: Int) = ByteArray(n).also { rnd.nextBytes(it) }
    /** A structurally valid LXMF paper body (dest + eph + iv + k blocks + mac). */
    private fun paper(blocks: Int = 10) = bytes(16 + 32 + 16 + 16 * blocks + 32)

    // ----------------------------------------------------------------- envelope

    @Test
    fun envelopeRoundTripAndSizes() {
        val body = paper()
        val e = Envelope(Envelope.TYPE_MESSAGE, 2512, 14, 3, bytes(16), bytes(16), null, body)
        val enc = e.encode()
        assertEquals(e.encodedSize, enc.size)
        // header 6 + ack 16 + sketch 16 + len 2 = 40 bytes around the LXMF bytes
        assertEquals(40, enc.size - body.size)
        val d = Envelope.decode(enc)
        assertEquals(2512, d.createdDay); assertEquals(14, d.ttlDays); assertEquals(3, d.hops)
        assertContentEquals(e.ackHash, d.ackHash); assertContentEquals(e.sketch, d.sketch); assertContentEquals(body, d.body)
        assertContentEquals(org.offark.app.messages.LxCrypto.sha256(body), d.id) // = LXMF transient_id
        assertContentEquals(enc, d.encode())
        // bare envelope (QR arrival): 8 bytes of overhead
        assertEquals(8, Envelope.message(body, 1, 14).encodedSize - body.size)
        // receipt: 6 + 2 + 48 = 56 bytes on the wire
        val r = Envelope.receipt(bytes(32), bytes(16), 2512, 14)
        assertEquals(56, r.encode().size)
        assertEquals(Envelope.TYPE_RECEIPT, Envelope.decode(r.encode()).type)
        // largest: still fits a QR-sized message
        val big = Envelope(Envelope.TYPE_MESSAGE, 1, 90, 0, bytes(16), bytes(16), bytes(32), bytes(16 + 32 + 16 + 16 * 132 + 32))
        assertTrue(big.body.size <= Lxmf.PAPER_MAX && big.encode().size <= Envelope.MAX_ENCODED)
    }

    @Test
    fun envelopeDecoderIsStrict() {
        val good = Envelope.message(paper(), 2500, 14).encode()
        fun bad(mut: (ByteArray) -> ByteArray) = assertFailsWith<MeshFormatException> { Envelope.decode(mut(good.copyOf())) }
        bad { it[0] = 9; it } // unknown type
        bad { it[0] = 3; it } // board: not in v1
        bad { it[1] = 0x08; it } // unknown flag
        bad { it[4] = 0; it } // ttl 0
        bad { it[4] = (Envelope.MAX_TTL_DAYS + 1).toByte(); it } // ttl > max
        bad { it[5] = 33; it } // hops > 32
        bad { it + 0 } // trailing byte
        bad { it.copyOf(it.size - 1) } // truncated
        bad { it.copyOf(7) }
        bad { ByteArray(0) }
        // body length not a whole number of AES blocks
        val odd = ByteWriter().u8(1).u8(0).u16(1).u8(1).u8(0).u16(Envelope.MESSAGE_MIN + 1).bytes(bytes(Envelope.MESSAGE_MIN + 1)).toByteArray()
        assertFailsWith<MeshFormatException> { Envelope.decode(odd) }
        // receipt with wrong size
        val rec = Envelope.receipt(bytes(32), bytes(16), 1, 1).encode()
        assertFailsWith<MeshFormatException> { Envelope.decode(rec.copyOf(rec.size - 1).also { it[7] = 47 }) }
    }

    @Test
    fun envelopeDates() {
        val e = Envelope.message(paper(), 100, 14)
        assertEquals(114, e.expiryDay)
        assertTrue(e.datesValid(100)); assertTrue(e.datesValid(114)); assertFalse(e.datesValid(115))
        assertTrue(e.datesValid(99)); assertFalse(e.datesValid(98)) // created more than a day in the future
        assertEquals(0, MeshDay.of(1_577_836_800_000L)) // 2020-01-01 UTC
        assertEquals(1_577_836_800_000L, MeshDay.startMillis(0))
    }

    @Test
    fun envelopeFuzzOnlyThrowsFormatErrors() {
        val base = Envelope(Envelope.TYPE_MESSAGE, 2500, 14, 1, bytes(16), bytes(16), bytes(32), paper()).encode()
        repeat(20_000) { i ->
            val b = if (i % 2 == 0) bytes(rnd.nextInt(0, 400)) else base.copyOf().also { m ->
                repeat(rnd.nextInt(1, 4)) { m[rnd.nextInt(m.size)] = rnd.nextInt(256).toByte() }
            }
            try { Envelope.decode(b) } catch (_: MeshFormatException) { }
        }
    }

    // ----------------------------------------------------------------- GCS

    @Test
    fun gcsSizeAndFalsePositiveRate() {
        val ids = List(5_000) { bytes(32) }
        val salt = bytes(32)
        val f = Gcs.build(ids, salt)
        println("GCS P=10: 5000 ids -> ${f.size} bytes")
        assertTrue(f.size in 7_000..7_600, "5,000 ids ~ 7.2-7.5 KB, was ${f.size}")
        val filter = Gcs.decode(f, salt)
        assertTrue(ids.all { filter.mightContain(it) }, "no false negatives")
        val trials = 200_000
        val fp = (0 until trials).count { filter.mightContain(bytes(32)) }
        val rate = fp.toDouble() / trials
        println("GCS P=10: false positive rate ${"%.4f".format(rate * 100)} % ($fp / $trials)")
        assertTrue(rate in 0.0005..0.0015, "FPR ~ 0.1 %, was $rate")
        // 5 MB quota ~ 12,000 messages: still one record
        val big = Gcs.build(List(12_000) { bytes(32) }, salt)
        println("GCS P=10: 12000 ids -> ${big.size} bytes")
        assertTrue(big.size < Gcs.MAX_BYTES)
        // P = 7 (1 %), the doc's other figure
        println("GCS P=7: 5000 ids -> ${Gcs.build(ids, salt, p = 7).size} bytes")
    }

    @Test
    fun gcsSaltChangesFalsePositives() {
        val ids = List(2_000) { bytes(32) }
        val others = List(20_000) { bytes(32) }
        val s1 = bytes(32); val s2 = bytes(32)
        val f1 = Gcs.decode(Gcs.build(ids, s1), s1)
        val f2 = Gcs.decode(Gcs.build(ids, s2), s2)
        val fp1 = others.filter { f1.mightContain(it) }.toSet()
        val fp2 = others.filter { f2.mightContain(it) }.toSet()
        assertTrue(fp1.intersect(fp2).size <= 1, "a message hidden once passes next time")
        assertEquals(2_000, f1.n)
    }

    @Test
    fun gcsEdgeCasesAndCap() {
        val salt = bytes(32)
        val empty = Gcs.decode(Gcs.build(emptyList(), salt), salt)
        assertFalse(empty.mightContain(bytes(32)))
        val one = bytes(32)
        assertTrue(Gcs.decode(Gcs.build(listOf(one), salt), salt).mightContain(one))
        // cap: only the first ids fit
        val ids = List(4_000) { bytes(32) }
        val capped = Gcs.build(ids, salt, maxBytes = 2_000)
        assertTrue(capped.size <= 2_000)
        val f = Gcs.decode(capped, salt)
        assertTrue(f.n < 4_000 && ids.take(f.n).all { f.mightContain(it) })
    }

    @Test
    fun gcsDecoderSurvivesGarbage() {
        val salt = bytes(32)
        val good = Gcs.build(List(300) { bytes(32) }, salt)
        repeat(5_000) { i ->
            val b = when (i % 3) {
                0 -> bytes(rnd.nextInt(0, 600))
                1 -> good.copyOf().also { m -> repeat(3) { m[rnd.nextInt(m.size)] = rnd.nextInt(256).toByte() } }
                else -> good.copyOf(rnd.nextInt(good.size))
            }
            try { Gcs.decode(b, salt) } catch (_: MeshFormatException) { }
        }
        // a claim of 65,535 items with no data fails fast
        assertFailsWith<MeshFormatException> { Gcs.decode(ByteWriter().varint(65_535).u8(10).toByteArray(), salt) }
        assertFailsWith<MeshFormatException> { Gcs.decode(ByteWriter().varint(70_000).u8(10).toByteArray(), salt) }
        // all ones: quotient bound
        assertFailsWith<MeshFormatException> { Gcs.decode(ByteWriter().varint(2).u8(10).bytes(ByteArray(500) { -1 }).toByteArray(), salt) }
    }

    // ----------------------------------------------------------------- receipts, sketch, ids

    @Test
    fun receiptsAndSketch() {
        val secret = Receipts.newSecret()
        val tid = bytes(32)
        val r = Envelope.receipt(tid, secret, 1, 14)
        assertTrue(Receipts.matches(r, tid, Receipts.hashOf(secret)))
        assertFalse(Receipts.matches(r, tid, Receipts.hashOf(Receipts.newSecret())))
        assertFalse(Receipts.matches(r, bytes(32), Receipts.hashOf(secret)))
        assertFalse(Receipts.matches(r, tid, null))
        assertEquals(0, Sketch.estimate(Sketch.empty()))
        // estimate with n random phones
        for (n in listOf(1, 5, 20, 60)) {
            var s = Sketch.empty()
            repeat(n) { s = Sketch.withBit(s, Sketch.bitFor(bytes(32), tid)) }
            val est = Sketch.estimate(s)
            println("sketch: $n phones -> estimate $est")
            assertTrue(est in (n * 0.6).toInt()..(n * 1.5 + 2).toInt())
        }
        assertEquals(621, Sketch.estimate(ByteArray(16) { -1 }))
    }

    @Test
    fun ephemeralIdsAndAdvert() {
        val ids = EphemeralIds()
        val a = ids.current(0)
        assertContentEquals(a, ids.current(14 * 60_000L))
        val b = ids.current(15 * 60_000L)
        assertFalse(a.contentEquals(b))
        assertTrue(ids.rotated(a, 15 * 60_000L + 1))
        assertFalse(ids.rotated(b, 15 * 60_000L + 1))
        assertTrue(EphemeralIds.iConnect(byteArrayOf(1), byteArrayOf(2)) != EphemeralIds.iConnect(byteArrayOf(2), byteArrayOf(1)))
        val adv = MeshAdvert(1, 0, b, MeshAdvert.summary(listOf(bytes(32), bytes(32))))
        val enc = adv.encode()
        assertEquals(13, enc.size)
        val back = MeshAdvert.decode(enc)!!
        assertContentEquals(b, back.ephemeralId)
        assertNull(MeshAdvert.decode(enc.copyOf(12)))
        val x = bytes(32); val y = bytes(32)
        assertContentEquals(MeshAdvert.summary(listOf(x, y)), MeshAdvert.summary(listOf(y, x)))
    }

    @Test
    fun ackSecretTravelsInsideLxmf() {
        val a = LxIdentity.generate(); val b = LxIdentity.generate()
        val out = MeshCompose.compose(a, b.publicKey, "hola", 1_763_380_800_000L, 14, MeshSettings(), bytes(32),
            fields = linkedMapOf(org.offark.app.messages.LxField.CUSTOM_META to linkedMapOf<Any, Any?>("expires" to 5L)))
        val r = Lxmf.read(out.envelope.body, b) { null } as org.offark.app.messages.LxReadResult.Mine
        assertContentEquals(out.ackSecret, MeshCompose.ackSecretOf(r.message))
        assertEquals(5L, (r.message.fields[0xFDL] as Map<*, *>)["expires"])
        assertContentEquals(Receipts.hashOf(out.ackSecret!!), out.envelope.ackHash)
        assertEquals(1, Sketch.popCount(out.envelope.sketch!!))
        // switches off: no secret, no sketch
        val off = MeshCompose.compose(a, b.publicKey, "hola", 1_763_380_800_000L, 14, MeshSettings(receipts = false, counter = false), bytes(32))
        assertNull(off.envelope.ackHash); assertNull(off.envelope.sketch); assertNull(off.ackSecret)
    }
}
