package org.offark.app.platform

import javax.crypto.KeyGenerator
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals

/**
 * The file format of SecurePlanStore (my points, routes, Mi plan…), with a software AES-256 key
 * instead of the Keystore one (the Keystore is not available in JVM tests).
 */
class PlanCipherTest {
    private fun key() = KeyGenerator.getInstance("AES").apply { init(256) }.generateKey()

    private val doc = """[{"id":"1","name":"Alijo bajo el puente","type":"cache","lat":40.4168,"lon":-3.7038}]"""

    @Test
    fun roundTrip() {
        val k = key()
        val sealed = PlanCipher.seal(k, "mymap.points", doc)
        assertEquals(PlanCipher.FORMAT, sealed[0])
        assertEquals(1 + 12 + doc.toByteArray().size + 16, sealed.size)
        assertEquals(doc, PlanCipher.open(k, "mymap.points", sealed))
        // Fresh IV every time: the same document never gives the same bytes.
        assertFalse(sealed.contentEquals(PlanCipher.seal(k, "mymap.points", doc)))
    }

    @Test
    fun noPlaintextOnDisk() {
        val sealed = PlanCipher.seal(key(), "mymap.points", doc)
        val asText = String(sealed, Charsets.ISO_8859_1)
        for (needle in listOf("Alijo", "40.4168", "cache")) assertFalse(needle in asText, needle)
    }

    @Test
    fun tamperWrongIdOrKeyFail() {
        val k = key()
        val sealed = PlanCipher.seal(k, "mymap.route.abc", doc)
        val flipped = sealed.copyOf().also { it[20] = (it[20].toInt() xor 1).toByte() }
        assertFailsWith<Exception> { PlanCipher.open(k, "mymap.route.abc", flipped) }
        // The id is authenticated: a file copied under another name does not decrypt.
        assertFailsWith<Exception> { PlanCipher.open(k, "mymap.route.xyz", sealed) }
        assertFailsWith<Exception> { PlanCipher.open(key(), "mymap.route.abc", sealed) }
        assertNotEquals(doc, runCatching { PlanCipher.open(k, "mymap.points", sealed) }.getOrNull())
    }
}
