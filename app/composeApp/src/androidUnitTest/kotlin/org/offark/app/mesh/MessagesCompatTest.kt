package org.offark.app.mesh

import kotlinx.serialization.json.Json
import org.offark.app.messages.CarriedItem
import org.offark.app.messages.LxIdentity
import org.offark.app.messages.Lxmf
import org.offark.app.messages.MessagesMesh
import org.offark.app.messages.SentItem
import org.offark.app.messages.toHex
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** CarriedItem as stored by builds before the mesh. */
@kotlinx.serialization.Serializable
private data class OldCarried(val tid: String, val dest: String, val uri: String, val receivedAt: Long, val expires: Long)

/** The Messages JSON stays readable both ways: old files by this build, new files by old builds. */
class MessagesCompatTest {
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = false }
    private val a = LxIdentity.generate()
    private val b = LxIdentity.generate()
    private val now = MeshSim.START

    private fun paper(): ByteArray = Lxmf.paper(Lxmf.pack(a, b.address, now / 1000.0, "hola"), b.publicKey)

    @Test
    fun oldCarriedItemsLoadAndGetAnEnvelope() {
        val uri = Lxmf.toUri(paper())
        val old = """{"tid":"ab","dest":"cd","uri":"$uri","receivedAt":$now,"expires":${now + 90 * 86_400_000L}}"""
        val c = json.decodeFromString(CarriedItem.serializer(), old)
        assertNull(c.createdDay); assertEquals(0, c.hops); assertNull(c.bytes)
        val env = MessagesMesh.envelopeOf(c)!!
        assertEquals(MeshDay.of(now), env.createdDay)
        assertEquals(90, env.ttlDays) // keeps its old lifetime
        // what an old build would see of a new item: the same five fields
        val fresh = MessagesMesh.carriedItem(Envelope.message(paper(), MeshDay.of(now), 14, sketch = Sketch.empty()), now)
        val text = json.encodeToString(CarriedItem.serializer(), fresh)
        val seenByOld = json.decodeFromString(OldCarried.serializer(), text)
        assertEquals(fresh.tid, seenByOld.tid)
        assertEquals(MessagesMesh.expiresMillis(MessagesMesh.envelopeOf(fresh)!!), seenByOld.expires)
        // round trip of the envelope through the JSON item
        val back = MessagesMesh.envelopeOf(json.decodeFromString(CarriedItem.serializer(), text))!!
        assertContentEquals(MessagesMesh.envelopeOf(fresh)!!.encode(), back.encode())
        assertEquals(back.encodedSize, fresh.bytes)
    }

    @Test
    fun oldSentItemsLoad() {
        val uri = Lxmf.toUri(paper())
        val old = """{"id":"11","to":"22","kind":"text","text":"hola","sentAt":$now,"uri":"$uri","expires":${now + 14 * 86_400_000L},"handed":2}"""
        val s = json.decodeFromString(SentItem.serializer(), old)
        assertEquals(2, s.handed); assertNull(s.tid); assertNull(s.deliveredAt)
        val env = MessagesMesh.envelopeOf(s)!!
        assertEquals(14, env.ttlDays)
        assertNull(env.ackHash) // no receipt was asked for
        assertEquals(org.offark.app.messages.LxCrypto.sha256(Lxmf.parseUri(uri)!!).toHex(), env.id.toHex())
        val delivered = s.copy(deliveredAt = now)
        assertNull(MessagesMesh.envelopeOf(delivered))
        val withAck = s.copy(ackSecret = Receipts.newSecret().toHex(), createdDay = MeshDay.of(now), ttlDays = 3)
        assertNotNull(MessagesMesh.envelopeOf(withAck)!!.ackHash)
        assertTrue(json.encodeToString(SentItem.serializer(), withAck).contains("ackSecret"))
    }
}
