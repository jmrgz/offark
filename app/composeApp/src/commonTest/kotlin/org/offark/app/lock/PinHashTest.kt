package org.offark.app.lock

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

class PinHashTest {
    private fun hex(b: ByteArray) = b.joinToString("") { (it.toInt() and 0xff).toString(16).padStart(2, '0') }

    @Test
    fun sha256MatchesFipsVectors() {
        assertEquals("ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad", hex(Sha256.digest("abc".encodeToByteArray())))
        assertEquals("e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855", hex(Sha256.digest(ByteArray(0))))
        assertEquals(
            "248d6a61d20638b8e5c026930c3e6039a33ce45964ff2167f6ecedd419db06c1",
            hex(Sha256.digest("abcdbcdecdefdefgefghfghighijhijkijkljklmklmnlmnomnopnopq".encodeToByteArray())),
        )
    }

    @Test
    fun hmacMatchesRfc4231() {
        assertEquals(
            "5bdcc146bf60754e6a042426089575c75a003f089d2739839dec58b964ec3843",
            hex(HmacSha256("Jefe".encodeToByteArray()).mac("what do ya want for nothing?".encodeToByteArray())),
        )
        // Case 6: key longer than the block size
        assertEquals(
            "60e431591ee0b67f0d8a26aacbf5b77f8e0bc6213728c5140546040f0ee37f54",
            hex(HmacSha256(ByteArray(131) { 0xaa.toByte() }).mac("Test Using Larger Than Block-Size Key - Hash Key First".encodeToByteArray())),
        )
    }

    @Test
    fun pbkdf2MatchesPublishedVectors() {
        // RFC 7914 §11
        assertEquals(
            "55ac046e56e3089fec1691c22544b605f94185216dde0465e68b9d57c20dacbc49ca9cccf179b645991664b39d77ef317c71b845b1e30bd509112041d3a19783",
            hex(PinHash.pbkdf2("passwd".encodeToByteArray(), "salt".encodeToByteArray(), 1, 64)),
        )
        assertEquals(
            "c5e478d59288c841aa530db6845c4c8d962893a001ce4e11a4963873aa98134a",
            hex(PinHash.pbkdf2("password".encodeToByteArray(), "salt".encodeToByteArray(), 4096, 32)),
        )
    }

    @Test
    fun storedHashVerifiesOnlyTheRightPin() {
        val h = PinHash.create("2468", iterations = 1000)
        assertTrue(h.startsWith("pbkdf2-sha256$1000$"))
        assertTrue(PinHash.verify("2468", h))
        assertFalse(PinHash.verify("2469", h))
        assertFalse(PinHash.verify("2468", null))
        assertFalse(PinHash.verify("2468", "garbage"))
        assertFalse(PinHash.verify("2468", h.substringBeforeLast('$') + "\$AAAA"))
        assertNotEquals(h, PinHash.create("2468", iterations = 1000), "random salt")
    }
}
