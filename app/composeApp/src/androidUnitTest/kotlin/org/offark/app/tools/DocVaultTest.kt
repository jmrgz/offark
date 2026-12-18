package org.offark.app.tools

import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** F63: important documents, kept as an index and one entry per page. */
class DocVaultTest {
    private class Memory : DocTextStore {
        val map = HashMap<String, String>()
        override suspend fun read(id: String) = map[id]
        override suspend fun write(id: String, text: String) { map[id] = text }
        override suspend fun delete(id: String) { map.remove(id) }
    }

    private val jpeg1 = ByteArray(1000) { (it % 256).toByte() }
    private val jpeg2 = ByteArray(500) { 7 }

    @Test
    fun addReadAndDelete() = runBlocking {
        val m = Memory()
        val v = DocVault(m) { 42L }
        v.load()
        assertTrue(v.items.isEmpty())
        val dni = v.add("  DNI de Ana  ", DocCategory.ID, listOf(jpeg1, jpeg2), "caduca 2030")!!
        assertEquals("DNI de Ana", dni.title)
        assertEquals(2, dni.pages)
        assertEquals(42L, dni.added)
        assertTrue(DocVault.isSafeId(dni.id))
        assertContentEquals(jpeg2, v.page(dni.id, 1))
        assertNull(v.page(dni.id, 2))
        assertNull(v.page("../x", 0), "only our own ids")
        val seguro = v.add("Seguro del coche", DocCategory.INSURANCE, listOf(jpeg2))!!
        assertEquals(listOf(seguro.id, dni.id), v.items.map { it.id }, "newest first")

        // Another vault on the same store (the app opened again) sees the same
        val again = DocVault(m)
        again.load()
        assertEquals(listOf("Seguro del coche", "DNI de Ana"), again.items.map { it.title })

        v.update(dni.copy(title = "DNI Ana", note = "renovar"))
        assertEquals("DNI Ana", v.items.first { it.id == dni.id }.title)
        v.delete(dni.id)
        assertEquals(listOf(seguro.id), v.items.map { it.id })
        assertTrue(m.map.keys.none { it.startsWith("doc-${dni.id}-") }, "its pages are gone")
        assertNull(v.add("Vacío", DocCategory.OTHER, emptyList()), "a document needs a page")
    }

    @Test
    fun limitsSearchAndReset() = runBlocking {
        val v = DocVault(Memory())
        val big = v.add("x".repeat(200), DocCategory.OTHER, List(30) { jpeg2 })!!
        assertEquals(DocVault.MAX_TITLE, big.title.length)
        assertEquals(DocVault.MAX_PAGES, big.pages)
        v.add("Receta insulina", DocCategory.HEALTH, listOf(jpeg1))
        val names: (DocCategory) -> String = { if (it == DocCategory.HEALTH) "Salud" else "Otros" }
        assertEquals(listOf("Receta insulina"), DocVault.search(v.items, "insul", names).map { it.title })
        assertEquals(listOf("Receta insulina"), DocVault.search(v.items, "salud", names).map { it.title })
        assertEquals(2, DocVault.search(v.items, " ", names).size)
        assertEquals(DocCategory.OTHER, DocCategory.of("nope"))
        v.reset()
        assertTrue(v.items.isEmpty() && !v.loaded)
    }
}
