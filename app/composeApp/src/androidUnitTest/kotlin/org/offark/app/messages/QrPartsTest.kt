package org.offark.app.messages

import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** F6b: long messages in several QR codes (QrParts framing + PartsCollector). */
class QrPartsTest {
    private val a = LxIdentity.generate()
    private val b = LxIdentity.generate()
    private val now = 1_790_000_000_000L

    private fun paper(chars: Int, seed: Int = 1): ByteArray {
        val text = buildString { var x = seed; repeat(chars) { x = x * 1103515245 + 12345; append('a' + ((x ushr 16) and 15)) } }
        return Lxmf.paper(Lxmf.pack(a, b.address, now / 1000.0, text), b.publicKey)
    }

    private fun parts(links: List<String>) = links.map { (QrParts.parse(it) as QrParts.Parsed.Ok).part }

    @Test
    fun singleQrStaysTheStandardLink() {
        val p = paper(1500)
        assertTrue(p.size <= Lxmf.PAPER_MAX)
        assertEquals(listOf(Lxmf.toUri(p)), QrParts.links(p))
        assertEquals(1, QrParts.count(p.size))
        assertNull(QrParts.parse(Lxmf.toUri(p)))
    }

    @Test
    fun roundTripAndEveryPartFitsAMediumQr() {
        val p = paper(5000)
        val links = QrParts.links(p)
        assertEquals(QrParts.count(p.size), links.size)
        assertTrue(links.size in 2..QrParts.MAX_PARTS)
        links.forEach { link ->
            assertTrue(link.startsWith("lxmpart://"))
            val qr = assertNotNull(QrCode.encode(link, QrCode.Ecc.M, maxVersion = 25), "part should fit v25-M: ${link.length}")
            assertTrue(qr.version <= 25)
        }
        val ps = parts(links)
        ps.forEachIndexed { i, part -> assertEquals(i, part.index); assertEquals(links.size, part.total) }
        val joined = QrParts.join(ps[0].id, ps.size, ps.associate { it.index to it.data })
        assertContentEquals(p, joined)
        // and the joined message opens for the recipient
        assertIs<LxReadResult.Mine>(Lxmf.read(joined!!, b) { null })
    }

    @Test
    fun largestMessageUsesTheCapAndBiggerIsRefused() {
        val max = ByteArray(QrParts.MAX_BYTES) { it.toByte() }
        assertEquals(QrParts.MAX_PARTS, QrParts.links(max).size)
        QrParts.links(max).forEach { assertNotNull(QrCode.encode(it, QrCode.Ecc.M, maxVersion = 25)) }
        assertFailsWith<IllegalArgumentException> { QrParts.links(ByteArray(QrParts.MAX_BYTES + 1)) }
        assertTrue(!QrParts.fits(QrParts.MAX_BYTES + 1))
        // a header claiming more parts than the cap is refused
        val bad = byteArrayOf(1) + ByteArray(8) + byteArrayOf(0, (QrParts.MAX_PARTS + 1).toByte()) + ByteArray(10)
        assertIs<QrParts.Parsed.Damaged>(QrParts.parse("lxmpart://" + B64.encode(bad, url = true, pad = false)))
    }

    @Test
    fun anyOrderWithDuplicates() {
        val p = paper(6000)
        val ps = parts(QrParts.links(p))
        val list = mutableListOf<PartialItem>()
        val order = ps.indices.reversed().toList().let { listOf(it[1], it[0]) + it.drop(2) }
        var last: PartsCollector.Result? = null
        order.forEachIndexed { k, i ->
            last = PartsCollector.add(list, ps[i], now + k)
            if (k < ps.size - 1) {
                val pr = assertIs<PartsCollector.Result.Progress>(last)
                assertEquals(k + 1, pr.item.got)
                assertEquals(false, pr.duplicate)
                // the same QR again is ignored
                val dup = assertIs<PartsCollector.Result.Progress>(PartsCollector.add(list, ps[i], now + k))
                assertTrue(dup.duplicate); assertEquals(k + 1, dup.item.got)
            }
        }
        val done = assertIs<PartsCollector.Result.Complete>(last)
        assertContentEquals(p, done.paper)
        assertTrue(list.isEmpty())
    }

    @Test
    fun missingListIsOneBased() {
        val ps = parts(QrParts.links(paper(6000)))
        val list = mutableListOf<PartialItem>()
        val r = assertIs<PartsCollector.Result.Progress>(PartsCollector.add(list, ps[1], now))
        assertEquals((1..ps.size).filter { it != 2 }, r.item.missing)
    }

    @Test
    fun corruptionIsDetected() {
        val ps = parts(QrParts.links(paper(4000)))
        val list = mutableListOf<PartialItem>()
        val broken = ps[0].data.copyOf().also { it[5] = (it[5].toInt() xor 1).toByte() }
        PartsCollector.add(list, QrParts.Part(ps[0].id, 0, ps[0].total, broken), now)
        for (i in 1 until ps.size) {
            val r = PartsCollector.add(list, ps[i], now)
            if (i == ps.size - 1) assertIs<PartsCollector.Result.Mismatch>(r)
        }
        assertTrue(list.isEmpty()) // dropped: photograph them all again
        // damaged text and unknown versions
        assertIs<QrParts.Parsed.Damaged>(QrParts.parse("lxmpart://***"))
        assertIs<QrParts.Parsed.Damaged>(QrParts.parse("lxmpart://AQ"))
        val newer = byteArrayOf(2) + ByteArray(20)
        assertIs<QrParts.Parsed.NewerVersion>(QrParts.parse("lxmpart://" + B64.encode(newer, url = true, pad = false)))
        assertNull(QrParts.parse("hola"))
    }

    @Test
    fun mixedMessagesAreKeptApart() {
        val p1 = paper(4000, seed = 1)
        val p2 = paper(4500, seed = 2)
        val a1 = parts(QrParts.links(p1))
        val a2 = parts(QrParts.links(p2))
        val list = mutableListOf<PartialItem>()
        PartsCollector.add(list, a1[0], now)
        val r = assertIs<PartsCollector.Result.Progress>(PartsCollector.add(list, a2[0], now + 1))
        assertEquals(a1[0].idHex, r.other?.id) // plain notice: this QR is from a different message
        assertEquals(2, list.size)
        // same id, different number of parts: ignored
        val wrong = QrParts.Part(a1[0].id, 1, a1[0].total + 1, a1[1].data)
        assertIs<PartsCollector.Result.Inconsistent>(PartsCollector.add(list, wrong, now + 2))
        var res1: PartsCollector.Result? = null
        var res2: PartsCollector.Result? = null
        for (i in 1 until maxOf(a1.size, a2.size)) {
            if (i < a1.size) res1 = PartsCollector.add(list, a1[i], now + 10 + i)
            if (i < a2.size) res2 = PartsCollector.add(list, a2[i], now + 20 + i)
        }
        assertContentEquals(p1, assertIs<PartsCollector.Result.Complete>(res1).paper)
        assertContentEquals(p2, assertIs<PartsCollector.Result.Complete>(res2).paper)
        assertTrue(list.isEmpty())
    }

    @Test
    fun partialsAreBoundedAndExpire() {
        val list = mutableListOf<PartialItem>()
        repeat(PartsCollector.MAX_PARTIALS + 2) { k ->
            val ps = parts(QrParts.links(ByteArray(3000) { (it * (k + 3)).toByte() }))
            PartsCollector.add(list, ps[0], now + k)
        }
        assertEquals(PartsCollector.MAX_PARTIALS, list.size)
        assertTrue(list.none { it.lastAt < now + 2 }) // the two least recent went
        assertTrue(PartsCollector.purge(list, now + PartsCollector.MAX_AGE_MS + 100))
        assertTrue(list.isEmpty())
    }

    @Test
    fun partialsSurviveTheStoreJson() {
        val list = mutableListOf<PartialItem>()
        val ps = parts(QrParts.links(paper(4000)))
        PartsCollector.add(list, ps[2], now)
        val json = kotlinx.serialization.json.Json
        val back = json.decodeFromString(PartialItem.serializer(), json.encodeToString(PartialItem.serializer(), list[0]))
        assertEquals(list[0], back)
        val restored = mutableListOf(back)
        ps.indices.filter { it != 2 }.forEach { PartsCollector.add(restored, ps[it], now + 1) }
        assertTrue(restored.isEmpty())
    }
}
