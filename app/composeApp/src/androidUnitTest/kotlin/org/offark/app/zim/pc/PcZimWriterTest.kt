package org.offark.app.zim.pc

import org.offark.app.zim.AndroidZimCodecs
import org.offark.app.zim.ChannelZimSource
import org.offark.app.zim.ZimDocTitles
import org.offark.app.zim.ZimFile
import org.offark.app.zim.ZimHome
import java.io.File
import java.nio.file.Files
import java.security.MessageDigest
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/** Our ZIM writer, read back with the app's own reader. */
class PcZimWriterTest {
    private fun dir() = Files.createTempDirectory("zimw").toFile()

    @Test
    fun collectionOfDocumentsReadsBackLikeANautilusLibrary() {
        val d = dir()
        val pdf = File(d, "a.pdf").apply { writeBytes(ByteArray(9_000_000) { (it * 31 % 253).toByte() }) }
        val pdf2 = File(d, "b.pdf").apply { writeBytes("%PDF-1.4 tiny".encodeToByteArray()) }
        val w = PcZimWriter()
        w.meta("Title", "Biblioteca del campo")
        w.meta("Language", "spa")
        w.meta("Description", "Manuales de huerto y animales")
        w.add(PcZimWriter.Entry("home.html", "Biblioteca del campo", "text/html",
            "<html><body><a href=\"files/a.pdf\">A</a></body></html>".encodeToByteArray(), front = true))
        w.add(PcZimWriter.Entry("database.js", "", "application/javascript",
            ("var DATABASE = [{\"ti\": \"Gallinas\", \"dsc\": \"Avicultura\", \"aut\": \"INTA\", \"fp\": [\"a.pdf\"]}," +
                "{\"ti\": \"Huerta\", \"dsc\": \"\", \"aut\": \"FAO\", \"fp\": [\"b.pdf\"]}];").encodeToByteArray()))
        w.add(PcZimWriter.Entry("files/a.pdf", "Gallinas", "application/pdf", file = pdf))
        w.add(PcZimWriter.Entry("files/b.pdf", "Huerta", "application/pdf", file = pdf2))
        w.mainPath = "home.html"
        val out = File(d, "campo.zim")
        val md5 = w.write(out, ByteArray(16) { it.toByte() })

        val all = out.readBytes()
        val expected = MessageDigest.getInstance("MD5").digest(all.copyOf(all.size - 16))
        assertContentEquals(expected, all.copyOfRange(all.size - 16, all.size))
        assertEquals(expected.joinToString("") { "%02x".format(it) }, md5)

        val zim = ZimFile.open(ChannelZimSource.of(out), AndroidZimCodecs)
        assertEquals("Biblioteca del campo", zim.metadata("Title"))
        assertEquals("spa", zim.metadata("Language"))
        val main = assertNotNull(zim.mainEntry()?.let { zim.resolve(it) })
        assertEquals("home.html", main.path)
        assertTrue(ZimHome.isNautilusHome(zim, main))
        assertEquals(listOf("Gallinas", "Huerta"), ZimDocTitles.docs(zim).map { it.title })
        val a = assertNotNull(zim.find(zim.articleNamespace, "files/a.pdf")?.let { zim.resolve(it) })
        assertEquals("application/pdf", zim.mimeType(a))
        assertContentEquals(pdf.readBytes(), zim.content(a, 20_000_000))
        val b = assertNotNull(zim.find(zim.articleNamespace, "files/b.pdf"))
        assertContentEquals(pdf2.readBytes(), zim.content(b))
        assertContentEquals(expected, zim.storedChecksum())
        val w2 = assertNotNull(zim.find('W', "mainPage")?.let { zim.resolve(it) })
        assertEquals("home.html", w2.path)
    }

    @Test
    fun pathsAndTitlesSortByUtf8Bytes() {
        assertTrue(PcZimWriter.compare("Z", "a") < 0)
        assertTrue(PcZimWriter.compare("a", "á") < 0)
        assertTrue(PcZimWriter.compare("ab", "abc") < 0)
    }
}
