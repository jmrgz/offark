package org.offark.app.tools

import kotlinx.coroutines.runBlocking
import org.offark.app.maps.mine.SecretDocs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** Encrypted record list (pantry, diary) against a fake store (JVM: runBlocking). */
class SecureRecordListTest {
    private class FakeDocs : SecretDocs {
        val docs = mutableMapOf<String, String>()
        override suspend fun read(id: String) = docs[id]
        override suspend fun write(id: String, text: String) { docs[id] = text }
        override suspend fun delete(id: String) { docs.remove(id) }
    }

    private val today = Days.of(2026, 11, 17)
    private fun item(id: Long, name: String, expiry: Long?) = PantryItem(id, name, expiry = expiry)

    @Test
    fun encryptedStore() = runBlocking {
        val docs = FakeDocs()
        val list = SecureRecordList(Pantry.DOC, PantryItem.serializer()).apply { store = docs }
        list.updateNow { it + item(1, "Arroz", today) }
        assertTrue(docs.docs.getValue(Pantry.DOC).contains("Arroz"))
        // a fresh instance reads it back
        val again = SecureRecordList(Pantry.DOC, PantryItem.serializer()).apply { store = docs }
        again.ensureLoaded()
        assertEquals(listOf("Arroz"), again.items.map { it.name })
        // emptying the list deletes the document
        again.updateNow { emptyList() }
        assertFalse(Pantry.DOC in docs.docs)
        // reset (after "Borrar mis datos") forgets memory and reloads on next use
        again.updateNow { it + item(2, "Pasta", null) }
        again.reset()
        assertEquals(emptyList(), again.items)
        assertFalse(again.loaded)
        assertEquals(emptyList(), list.decode("not json"))
    }
}
