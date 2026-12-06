package org.offark.app.messages

import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals

class MsgPackTest {
    @Test
    fun smallestEncodings() {
        assertEquals("00", MsgPack.pack(0).toHex())
        assertEquals("7f", MsgPack.pack(127).toHex())
        assertEquals("ccfb", MsgPack.pack(0xFB).toHex())
        assertEquals("cd0100", MsgPack.pack(256).toHex())
        assertEquals("ce692d8340", MsgPack.pack(1764590400L).toHex())
        assertEquals("ff", MsgPack.pack(-1).toHex())
        assertEquals("d080", MsgPack.pack(-128).toHex())
        assertEquals("cb41da46c390100000", MsgPack.pack(1763380800.25).toHex())
        assertEquals("c400", MsgPack.pack(ByteArray(0)).toHex())
        assertEquals("a3616263", MsgPack.pack("abc").toHex())
        assertEquals("d920" + "61".repeat(32), MsgPack.pack("a".repeat(32)).toHex())
    }

    @Test
    fun roundTrip() {
        val v = listOf(1.5, "t".encodeToByteArray(), "ñ", linkedMapOf<Any, Any?>(0xFB to "x", 2 to listOf(true, null, -5L)))
        val back = MsgPack.unpack(MsgPack.pack(v)) as List<*>
        assertEquals(1.5, back[0])
        assertContentEquals("t".encodeToByteArray(), back[1] as ByteArray)
        assertEquals("ñ", back[2])
        val m = back[3] as Map<*, *>
        assertEquals("x", m[0xFBL])
        assertEquals(listOf(true, null, -5L), m[2L])
    }

    @Test
    fun arrayLayoutFindsElementEnds() {
        val bytes = MsgPack.pack(listOf(1, "ab", ByteArray(3), emptyMap<Any, Any>(), 7))
        val (header, ends) = MsgPack.arrayLayout(bytes)
        assertEquals(1, header)
        assertEquals(listOf(2, 5, 10, 11, 12), ends)
    }

    @Test
    fun base64() {
        val data = ByteArray(256) { it.toByte() }
        for (n in 0..10) {
            val d = data.copyOf(n)
            assertContentEquals(d, B64.decode(B64.encode(d, url = true, pad = false)))
            assertContentEquals(d, B64.decode(B64.encode(d)))
        }
        assertEquals("-_8", B64.encode(byteArrayOf(-5, -1), url = true, pad = false))
        assertEquals("+/8=", B64.encode(byteArrayOf(-5, -1)))
    }
}
