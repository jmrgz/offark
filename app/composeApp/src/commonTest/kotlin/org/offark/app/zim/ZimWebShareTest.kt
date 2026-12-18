package org.offark.app.zim

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** F62: the libraries read in a browser through the local share server ("/l/…"). */
class ZimWebShareTest {
    private val png = ByteArray(200) { (it * 3).toByte() }

    private fun book(): ZimBook {
        val w = ZimTestWriter(6, 3)
        val c = w.cluster(ZimCompression.NONE)
        w.html("Agua", "Agua", "<h1>Agua</h1><p><a href=\"Camión\">camión</a> <a href=\"/Fiebre\">fiebre</a> <a href=\"//x.org/y\">fuera</a></p><img src=\"img/a.png\">", c)
        w.html("Camión", "Camión", "<p>Vehículo</p>", c)
        w.html("Fiebre", "Fiebre", "<p>Temperatura</p>", c)
        w.redirect('C', "Agua_potable", "Agua potable", 'C' to "Agua")
        w.content('C', "img/a.png", "a.png", "image/png", png, c)
        w.meta("Title", "Wikipedia de prueba")
        w.meta("Language", "spa")
        w.meta("Creator", "Wikipedia")
        w.redirect('W', "mainPage", "", 'C' to "Agua")
        w.main = 'C' to "Agua"
        val bytes = w.build()
        return ZimBook(ZimLocation("file:/t.zim", "t.zim", bytes.size.toLong()), ZimFile.open(BytesZimSource(bytes), IdentityCodecs))
    }

    private val labels = ZimWebLabels(
        "es", "Texto de Wikipedia: «%TITLE%»", "Biblioteca: %BOOK% (%DATE%)", "Fuente: %WHO%", "Licencia: %LIC%",
        "No está", "Solo imágenes", "%N% documentos", "Otro formato", "Abrir el PDF",
        "Bibliotecas de OffArk", "Toca una", "Buscar en todas", "Buscar", "Nada", "Todas las bibliotecas",
    )

    private fun get(target: String, query: String? = null, document: Boolean = true, books: List<ZimBook> = listOf(b)) =
        ZimWebShare.handle(target, query, document, books, labels)

    private val b = book()

    @Test
    fun indexListsTheLibrariesAndOtherAddressesAreNotOurs() {
        assertNull(get("/"))
        assertNull(get("/d/abc"))
        assertEquals("/l/", get("/l")!!.location)
        val index = get("/l/")!!
        assertEquals(200, index.code)
        val html = index.body.decodeToString()
        assertTrue("Bibliotecas de OffArk" in html)
        assertTrue("href=\"/l/${b.id}/\"" in html && "Wikipedia de prueba" in html)
        assertTrue("action=\"/l/buscar\"" in html)
    }

    @Test
    fun pagesKeepTheirLinksInsideTheLibrary() {
        // The library's root goes to its main page, at its own address under /l/<id>/.
        assertEquals("/l/${b.id}/", get("/l/${b.id}")!!.location)
        assertEquals("/l/${b.id}/Agua", get("/l/${b.id}/")!!.location)
        assertEquals("/l/${b.id}/Agua", get("/l/${b.id}/Agua_potable")!!.location)
        val page = get("/l/${b.id}/Agua")!!
        assertEquals("text/html; charset=utf-8", page.mime)
        val html = page.body.decodeToString()
        assertTrue("href=\"Camión\"" in html, "relative links stay as they are")
        assertTrue("href=\"/l/${b.id}/Fiebre\"" in html, "links from the root go inside the library")
        assertTrue("href=\"//x.org/y\"" in html, "other hosts are not touched")
        assertTrue("Texto de Wikipedia: «Agua»" in html && "Biblioteca: Wikipedia de prueba" in html)
        assertTrue("href=\"/l/\"" in html, "a way back to the list")
    }

    @Test
    fun resourcesSearchAndMissingPages() {
        val img = get("/l/${b.id}/img/a.png", document = false)!!
        assertEquals("image/png", img.mime)
        assertTrue(img.cacheable && png.contentEquals(img.body))
        assertEquals(404, get("/l/0000000000000000/Agua")!!.code)
        assertTrue("No está" in get("/l/${b.id}/Nada")!!.body.decodeToString())
        val found = get("/l/buscar", "q=cami%C3%B3n")!!.body.decodeToString()
        assertTrue("href=\"/l/${b.id}/Cami%C3%B3n\"" in found)
        assertTrue("value=\"camión\"" in found)
        assertTrue("Nada" in get("/l/buscar", "q=zzzz")!!.body.decodeToString())
        assertNotNull(get("/l/", books = emptyList()))
    }

    @Test
    fun helpers() {
        assertEquals("/l/abc/C%C3%A1ncer#x", ZimWebShare.local("abc", "https://babc.zim.offark.invalid/C%C3%A1ncer#x"))
        assertEquals("/l/abc/", ZimWebShare.local("abc", "https://otro/x"))
        assertEquals("agua potable", ZimWebShare.param("a=1&q=agua+potable", "q"))
        assertEquals("", ZimWebShare.param(null, "q"))
        assertEquals("<a href=\"/l/i/x\"><img src=\"/l/i/y.png\"><a href=\"/l/j/z\">", ZimWebShare.rewrite("<a href=\"/x\"><img src='/y.png'>".replace("'", "\"") + "<a href=\"/l/j/z\">", "i"))
    }
}
