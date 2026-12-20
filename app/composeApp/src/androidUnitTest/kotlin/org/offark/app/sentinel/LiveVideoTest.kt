package org.offark.app.sentinel

import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** F46 D: live pictures travel as sealed photo pieces; a newer frame overtaking an older one must not mix them. */
class LiveVideoTest {
    private val key = Random(1).nextBytes(32)

    @Test
    fun framesComeBackWholeEvenInterleaved() {
        val a = Random(2).nextBytes(40_000)
        val b = Random(3).nextBytes(35_000)
        val ida = PhotoChunks.newId(); val idb = PhotoChunks.newId()
        val pa = PhotoChunks.split(ida, PhotoChunks.seal(key, ida, a))
        val pb = PhotoChunks.split(idb, PhotoChunks.seal(key, idb, b))
        assertTrue(pa.all { it.length < 4_000 }, "each piece fits a channel line")
        val asm = PhotoChunks.Assembler(maxOpen = 2)
        val got = mutableListOf<ByteArray>()
        // Interleaved, as two frames on a slow link
        for (i in 0 until maxOf(pa.size, pb.size)) {
            pa.getOrNull(i)?.let { p -> asm.add(p)?.let { (id, s) -> got += PhotoChunks.unseal(key, id, s)!! } }
            pb.getOrNull(i)?.let { p -> asm.add(p)?.let { (id, s) -> got += PhotoChunks.unseal(key, id, s)!! } }
        }
        assertTrue(got.any { it.contentEquals(a) } && got.any { it.contentEquals(b) })
    }

    @Test
    fun anotherPairingCannotSeeTheFrames() {
        val f = Random(4).nextBytes(20_000)
        val id = PhotoChunks.newId()
        val sealed = PhotoChunks.seal(key, id, f)
        assertNull(PhotoChunks.unseal(Random(5).nextBytes(32), id, sealed))
        assertContentEquals(f, PhotoChunks.unseal(key, id, sealed))
    }
}
