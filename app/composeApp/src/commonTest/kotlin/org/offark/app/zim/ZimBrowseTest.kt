package org.offark.app.zim

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Moving around a library without AI: Project Gutenberg's books, topics, A–Z and words inside titles. */
class ZimBrowseTest {
    private fun open(w: ZimTestWriter) = ZimFile.open(BytesZimSource(w.build()), IdentityCodecs)
    private val style = ZimPageStyle("", { "" }, "<p>404</p>", homeIntro = "%N% libros")

    private fun gutenberg() = open(ZimTestWriter().apply {
        html("Home", "Home", "<select></select>")
        html("Don Quijote.2000", "Don Quijote", "<p>En un lugar</p>")
        html("Don Quijote_cover.2000", "Don Quijote", "card")
        html("Doña Perfecta_cover.15725", "Doña Perfecta", "card, only EPUB")
        html("Miguel de Cervantes.505", "Miguel de Cervantes", "empty shell")
        notFront += listOf("Home", "Don Quijote.2000")
        content('C', "full_by_popularity.js", "", "text/javascript",
            """var json_data = [["Don Quijote : ${'$'}b novela", "Miguel de Cervantes", "110", 2000, "PQ"], ["Do\u00f1a Perfecta", "Benito P\u00e9rez Gald\u00f3s", "010", 15725, "PQ"], ["Perdido", "Anonymous", "110", 9, "PQ"], "roto"];""".encodeToByteArray())
        content('C', "auth_505_by_title.js", "", "text/javascript", """var json_data = [["Don Quijote", "Miguel de Cervantes", "110", 2000, "PQ"]];""".encodeToByteArray())
        main = 'C' to "Home"
    })

    @Test
    fun gutenbergBooksCanBeListedSearchedAndOpened() {
        val z = gutenberg()
        assertTrue(ZimGutenberg.isGutenberg(z))
        val docs = ZimDocTitles.docs(z)
        assertEquals(listOf("Don Quijote: novela", "Doña Perfecta"), docs.map { it.title }, "a book missing from the file is left out")
        assertEquals(listOf("Don Quijote.2000", "Doña Perfecta_cover.15725"), docs.map { it.path }, "the text, or the card when there is none")
        val home = (ZimServer.serve("0123456789abcdef", z, "/Home", true, style) as ZimResponse.Content).bytes.decodeToString()
        assertTrue("Don%20Quijote.2000" in home && "2 libros" in home)
        val s = ZimTitleSearch(z)
        assertEquals(listOf("Don Quijote.2000"), s.search("quijote").map { it.target.path }, "a later word of the title, once")
        assertEquals("Doña Perfecta_cover.15725", s.search("galdos").single().target.path, "by author")
        val author = (ZimServer.serve("0123456789abcdef", z, "/Miguel%20de%20Cervantes.505", true, style) as ZimResponse.Content).bytes.decodeToString()
        assertTrue("href=\"/Don%20Quijote.2000\"" in author)
        assertNull(ZimGutenberg.authorHtml(z, z.find('C', "Don Quijote.2000")!!), "a book is not an author")
        assertNull(ZimBrowse.frontPage(z))
    }

    @Test
    fun topicsIndexAndInsideWords() {
        val z = open(ZimTestWriter().apply {
            html("Portada", "Portada", "x")
            for (t in listOf("Historia", "Ciencias_naturales", "Arte")) html("Portal:$t", "", "x")
            html("Portal:Arte/Imagen", "", "x")
            html("Ábaco", "Ábaco", "x"); html("Bomba_de_agua", "Bomba de agua", "x"); html("Agua", "Agua", "x"); html("Zorro", "Zorro", "x")
            main = 'C' to "Portada"
        })
        assertFalse(ZimGutenberg.isGutenberg(z))
        assertEquals(listOf("Arte", "Ciencias naturales", "Historia"), ZimBrowse.topics(z).map { it.title })
        assertEquals("Portada", ZimBrowse.frontPage(z))
        val idx = assertNotNull(z.titleIndex())
        val cache = assertNotNull(ZimTitleCache.build(z, idx))
        val az = ZimAz(z, idx, cache)
        assertEquals("Ábaco", az.entry(az.positionOf('A'))?.title, "accents in their place")
        assertEquals("Zorro", az.entry(az.positionOf('Z'))?.title)
        assertEquals("Agua", ZimAz(z, idx, null).let { it.entry(it.positionOf('A')) }?.title, "without the cache: byte order")
        val s = ZimTitleSearch(z).also { it.cache = cache }
        assertEquals(listOf("Agua", "Bomba de agua"), s.search("agua").map { it.title })
        assertTrue(s.search("gua").isEmpty(), "whole words only")
    }

    @Test
    fun kiwixSectionIsRemoved() {
        val html = "<section aria-labelledby=\"Ciencia\">a</section><section id=\"m\" aria-labelledby=\"Kiwix\"><h2>Kiwix</h2>\n<p>es un lector</p></section><section>b</section>"
        assertEquals("<section aria-labelledby=\"Ciencia\">a</section><section>b</section>", ZimHtml.withoutKiwixSection(html))
    }
}
