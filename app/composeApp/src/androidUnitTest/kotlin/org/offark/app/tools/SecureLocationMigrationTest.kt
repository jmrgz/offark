package org.offark.app.tools

import kotlinx.coroutines.runBlocking
import org.offark.app.maps.mine.SecretDocs
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** One-time move of the old plain location keys into the encrypted document, and "Borrar mis datos". */
class SecureLocationMigrationTest {
    private class MemDocs : SecretDocs {
        val docs = HashMap<String, String>()
        var failWrites = false
        override suspend fun read(id: String) = docs[id]
        override suspend fun write(id: String, text: String) { if (failWrites) error("disk full"); docs[id] = text }
        override suspend fun delete(id: String) { docs.remove(id) }
    }

    private class MemKeys(vararg pairs: Pair<String, String>) : PlainKeys {
        val map = HashMap(pairs.toMap())
        override fun get(key: String) = map[key]
        override fun put(key: String, value: String?) { if (value == null) map.remove(key) else map[key] = value }
    }

    private val us = "\u001F"
    private val oldStore = SecureLocation.store
    private val oldPlain = SecureLocation.plain

    @BeforeTest fun reset() = SecureLocation.resetForTest()

    @AfterTest fun restore() {
        SecureLocation.resetForTest(); SecureLocation.store = oldStore; SecureLocation.plain = oldPlain
    }

    @Test
    fun movesEveryOldPlainKeyIntoTheEncryptedDocumentAndDeletesThem() = runBlocking {
        val docs = MemDocs()
        val keys = MemKeys(
            SecureLocation.OLD_MARK to listOf(40.1, -3.1, 1000L).joinToString(us),
            SecureLocation.OLD_PLACE to listOf(41.2, -2.4, "Casa del pueblo", 2000L).joinToString(us),
            SecureLocation.OLD_FIX to listOf(40.4, -3.7, 5.0, 600.0, 3000L).joinToString(us),
            SecureLocation.OLD_CAMERA to "40.42,-3.7,14.5",
            "tools.trueNorth" to "1",
        )
        SecureLocation.store = docs; SecureLocation.plain = keys
        SecureLocation.ensureLoaded()

        assertEquals(MarkedPoint(40.1, -3.1, 1000L), SecureLocation.mark)
        assertEquals(ManualPlace(41.2, -2.4, "Casa del pueblo", 2000L), SecureLocation.place)
        assertEquals(GeoFix(40.4, -3.7, 5.0, 600.0, 3000L), SecureLocation.fix)
        assertEquals(SavedCamera(40.42, -3.7, 14.5), SecureLocation.camera)
        // plain copies gone, other preferences untouched
        for (k in SecureLocation.OLD_KEYS) assertNull(keys.get(k), k)
        assertEquals("1", keys.get("tools.trueNorth"))
        // encrypted document holds all of it, and nothing in clear text in the plain keys
        val doc = docs.docs[SecureLocation.DOC]!!
        val snap = SecureLocation.decodeAll(doc)
        assertEquals(SecureLocation.mark, snap.mark); assertEquals(SecureLocation.place, snap.place)
        assertTrue(keys.map.values.none { "40.1" in it || "Casa" in it })
    }

    @Test
    fun keepsThePlainKeysWhenTheEncryptedWriteFails() = runBlocking {
        val docs = MemDocs().apply { failWrites = true }
        val mark = listOf(40.1, -3.1, 1000L).joinToString(us)
        val keys = MemKeys(SecureLocation.OLD_MARK to mark)
        SecureLocation.store = docs; SecureLocation.plain = keys
        SecureLocation.ensureLoaded()
        assertEquals(MarkedPoint(40.1, -3.1, 1000L), SecureLocation.mark)
        assertEquals(mark, keys.get(SecureLocation.OLD_MARK), "not lost: migrated on the next start")
    }

    @Test
    fun theEncryptedCopyIsReadWithoutPlainKeys() = runBlocking {
        val docs = MemDocs()
        docs.docs[SecureLocation.DOC] = SecureLocation.encode(null, null, MarkedPoint(1.0, 2.0, 3), ManualPlace(4.0, 5.0, "x", 6))
        val keys = MemKeys()
        SecureLocation.store = docs; SecureLocation.plain = keys
        SecureLocation.ensureLoaded()
        assertEquals(MarkedPoint(1.0, 2.0, 3), SecureLocation.mark)
        assertEquals(ManualPlace(4.0, 5.0, "x", 6), SecureLocation.place)
        assertTrue(keys.map.isEmpty(), "nothing written in clear text")
    }

    @Test
    fun forgetWipesMemoryTheDocumentAndAnyPlainCopy() = runBlocking {
        val docs = MemDocs()
        docs.docs[SecureLocation.DOC] = SecureLocation.encode(null, null, MarkedPoint(1.0, 2.0, 3), ManualPlace(4.0, 5.0, "x", 6))
        val keys = MemKeys()
        SecureLocation.store = docs; SecureLocation.plain = keys
        SecureLocation.ensureLoaded()
        keys.put(SecureLocation.OLD_MARK, "1${us}2${us}3") // e.g. written by an old version restored from a backup
        SecureLocation.forget()
        assertNull(SecureLocation.mark); assertNull(SecureLocation.place)
        assertNull(docs.docs[SecureLocation.DOC])
        assertNull(keys.get(SecureLocation.OLD_MARK))
    }
}
