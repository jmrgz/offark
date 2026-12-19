package org.offark.app.sentinel

import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** F46 B: photos from the sentinel to the guard in signed pieces. */
class PhotoChunksTest {
    private val id = "0123456789abcdef"
    private val photo = Random(1).nextBytes(100_000)

    @Test
    fun splitAndJoinInAnyOrder() {
        val pieces = PhotoChunks.split(id, photo)
        assertTrue(pieces.size > 30)
        // The channel base64s the body again and adds sequence, type and signature: still under its 4096
        assertTrue(pieces.all { (it.length + 2) / 3 * 4 + 60 < 4_096 }, "lines fit the channel")
        val a = PhotoChunks.Assembler()
        val shuffled = pieces.shuffled(Random(2))
        shuffled.dropLast(1).forEach { assertNull(a.add(it)) }
        // A repeated piece changes nothing
        assertNull(a.add(shuffled.first()))
        val done = assertNotNull(a.add(shuffled.last()))
        assertEquals(id, done.first)
        assertContentEquals(photo, done.second)
    }

    @Test
    fun sealedWithThePairingKey() {
        val key = Random(3).nextBytes(16)
        val sealed = PhotoChunks.seal(key, id, photo)
        assertContentEquals(photo, PhotoChunks.unseal(key, id, sealed))
        assertTrue(sealed.copyOfRange(16, 1_016).contentEquals(photo.copyOfRange(0, 1_000)).not(), "not readable on the way")
        assertNull(PhotoChunks.unseal(Random(4).nextBytes(16), id, sealed), "another key")
        assertNull(PhotoChunks.unseal(key, "fedcba9876543210", sealed), "moved to another photo")
        assertNull(PhotoChunks.unseal(key, id, sealed.copyOf().also { it[100] = (it[100] + 1).toByte() }), "altered")
        assertEquals(16, PhotoChunks.newId().length)
    }

    @Test
    fun badPiecesAndHalfPhotos() {
        assertNull(PhotoChunks.parse("../x|0|1|AAAA"))
        assertNull(PhotoChunks.parse("$id|5|3|AAAA"), "n beyond total")
        assertNull(PhotoChunks.parse("$id|0|99999|AAAA"), "too many pieces")
        assertNull(PhotoChunks.parse("$id|0|1|" + "A".repeat(PhotoChunks.PIECE + 1)))
        val a = PhotoChunks.Assembler(maxOpen = 2)
        // Three photos started, none finished: the oldest is forgotten
        val p1 = PhotoChunks.split("1".repeat(16), photo); val p2 = PhotoChunks.split("2".repeat(16), photo); val p3 = PhotoChunks.split("3".repeat(16), photo)
        a.add(p1[0]); a.add(p2[0]); a.add(p3[0])
        assertNotNull(p2.drop(1).map { a.add(it) }.last(), "a newer one still completes")
        p1.drop(1).forEach { assertNull(a.add(it)) } // its first piece was forgotten: never complete
    }
}
