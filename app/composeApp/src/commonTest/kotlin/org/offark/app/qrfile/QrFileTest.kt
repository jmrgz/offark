package org.offark.app.qrfile

import org.offark.app.messages.QrCode
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class QrFileTest {
    private val file = Random(7).nextBytes(5_000)

    @Test fun anyOrderWithRepeats() {
        val frames = QrFile.frames("plano refugio.pdf", file)
        assertEquals(QrFile.count("plano refugio.pdf", file.size), frames.size)
        val c = QrFile.Collector()
        // the screen loops; the camera misses some and sees others twice
        val seen = frames.shuffled(Random(3)).drop(3) + frames.take(5) + frames.reversed()
        var got: QrFile.Received? = null
        for (f in seen) { got = c.add(f) ?: got; if (got != null) break }
        assertNotNull(got)
        assertEquals("plano refugio.pdf", got.name)
        assertContentEquals(file, got.bytes)
    }

    @Test fun eachFrameFitsAnEasyQr() {
        for (f in QrFile.frames("x".repeat(200), file)) {
            val qr = QrCode.encode(f, QrCode.Ecc.L, maxVersion = 16)
            assertNotNull(qr, "${f.length} characters")
        }
        assertEquals(QrFile.MAX_NAME, QrFile.safeName("a".repeat(300)).length)
        assertEquals("passwd", QrFile.safeName("../../etc/passwd"))
    }

    @Test fun anotherFileStartsAgainAndDamageIsCaught() {
        val c = QrFile.Collector()
        val a = QrFile.frames("a.txt", file)
        val b = QrFile.frames("b.txt", "hola".encodeToByteArray())
        c.add(a[0]); c.add(a[1])
        assertEquals(2, c.got)
        val r = c.add(b.single())
        assertEquals("b.txt", r?.name)
        // a slice that changed in the air: the file is not given
        val bad = QrFile.frames("c.txt", file).toMutableList()
        val p = QrFile.parse(bad[3])!!
        p.data[10] = (p.data[10] + 1).toByte()
        bad[3] = QrFile.PREFIX + org.offark.app.messages.B64.encode(
            bad[3].substring(QrFile.PREFIX.length).let { org.offark.app.messages.B64.decode(it)!! }.copyOf(8) + p.data, url = true, pad = false)
        val c2 = QrFile.Collector()
        assertNull(bad.map { c2.add(it) }.lastOrNull { it != null })
        assertTrue(c2.damaged)
        assertNull(QrFile.parse("lxm://whatever"))
        assertNull(QrFile.parse("oaq1:!!!"))
    }
}
