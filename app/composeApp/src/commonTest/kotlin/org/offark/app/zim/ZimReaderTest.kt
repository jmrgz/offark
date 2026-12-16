package org.offark.app.zim

import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.test.fail

/** The clean-room ZIM reader against small files written by [ZimTestWriter] (also from the spec). */
class ZimReaderTest {
    private val png = ByteArray(300) { (it * 7).toByte() }

    private fun sample(major: Int = 6, minor: Int = 3, legacy: Boolean = false, listing: Boolean = true): ByteArray {
        val w = ZimTestWriter(major, minor)
        val plain = w.cluster(ZimCompression.NONE)
        val packed = w.cluster(ZimCompression.ZSTD)
        val wide = w.cluster(ZimCompression.NONE, extended = true)
        val packedWide = w.cluster(ZimCompression.ZSTD, extended = true)
        w.html("Agua", "Agua", "<h1>Agua</h1><p>Hervir <a href=\"Camión\">camión</a></p><img src=\"img/a.png\">", packed)
        w.html("Camión", "Camión", "<p>Vehículo</p>", packed)
        w.html("Cáncer", "Cáncer", "<p>Enfermedad</p>", packedWide)
        w.html("Ácido_acético", "Ácido acético", "<p>Vinagre</p>", plain)
        w.html("Fiebre", "", "<p>Temperatura</p>", wide)
        w.redirect('C', "Cancer", "Cancer", 'C' to "Cáncer")
        w.redirect('C', "Agua_potable", "Agua potable", 'C' to "Agua")
        w.redirect('C', "Bucle", "Bucle", 'C' to "Bucle")
        w.content('C', "img/a.png", "a.png", "image/png", png, plain)
        w.content('C', "-/style.css", "style.css", "text/css", "body{}".encodeToByteArray(), wide)
        w.meta("Title", "Wikipedia de prueba")
        w.meta("Language", "spa")
        w.meta("Creator", "Wikipedia")
        w.redirect('W', "mainPage", "", 'C' to "Agua")
        w.main = 'C' to "Agua"
        w.withLegacyTitles = legacy
        w.withListing = listing
        return w.build()
    }

    private fun open(bytes: ByteArray = sample()) = ZimFile.open(BytesZimSource(bytes), IdentityCodecs)

    @Test
    fun headerMimeAndMetadata() {
        val z = open()
        assertEquals(6, z.header.major)
        assertEquals(3, z.header.minor)
        assertTrue(z.newNamespaces)
        assertEquals("101112131415161718191a1b1c1d1e1f", z.header.uuidHex)
        assertTrue("text/html" in z.mimeTypes && "image/png" in z.mimeTypes)
        assertEquals("Wikipedia de prueba", z.metadata("Title"))
        assertEquals("spa", z.metadata("Language"))
        assertNull(z.metadata("Nope"))
        assertEquals("Agua", z.mainEntry()?.path)
    }

    @Test
    fun findReadAndRedirects() {
        val z = open()
        for (path in listOf("Agua", "Camión", "Cáncer", "Ácido_acético", "Fiebre")) {
            val e = assertNotNull(z.find('C', path), path)
            assertEquals(path, e.path)
            assertTrue(z.content(e).decodeToString().startsWith("<html>"), path)
        }
        assertEquals("Fiebre", z.find('C', "Fiebre")!!.title, "empty title = path")
        assertTrue(png.contentEquals(z.content(z.find('C', "img/a.png")!!)))
        assertEquals("body{}", z.content(z.find('C', "-/style.css")!!).decodeToString())
        assertNull(z.find('C', "Nada"))
        assertNull(z.find('A', "Agua"))
        val r = z.find('C', "Cancer")!!
        assertTrue(r.isRedirect)
        assertEquals("Cáncer", z.resolve(r)!!.path)
        assertNull(z.resolve(z.find('C', "Bucle")!!), "a redirect loop resolves to nothing")
        assertFailsWith<ZimFormatException> { z.entry(10_000) }
        assertFailsWith<ZimFormatException> { z.content(z.find('C', "Agua")!!, maxBytes = 10) }
    }

    @Test
    fun compressedClustersNeedADecoder() {
        val z = ZimFile.open(BytesZimSource(sample()), ZimCodecs.NONE)
        assertTrue(png.contentEquals(z.content(z.find('C', "img/a.png")!!)), "plain clusters work without decoders")
        assertFailsWith<ZimFormatException> { z.content(z.find('C', "Agua")!!) }
    }

    @Test
    fun titleIndexAndSearch() {
        val z = open()
        val idx = assertNotNull(z.titleIndex())
        assertTrue(idx.fromListing)
        val titles = (0 until idx.count).map { z.entry(idx[it]).title }
        assertEquals(titles.sortedWith { a, b -> compareBytes(a.encodeToByteArray(), b.encodeToByteArray()) }, titles)
        val s = ZimTitleSearch(z)
        assertEquals(listOf("Agua"), s.search("agua").map { it.title }, "Agua potable redirects to Agua: one hit")
        assertEquals("Agua", s.search("agua").first().target.path)
        assertTrue(s.search("agua").first().exact)
        // Without the cache: case variants only.
        assertEquals("Cáncer", s.search("cancer").single().target.path, "redirect and article: one hit")
        assertTrue(s.search("camion").isEmpty(), "accents need the cache")
        // With the normalized cache: accent- and case-insensitive.
        s.cache = assertNotNull(ZimTitleCache.build(z, idx))
        assertEquals(listOf("Camión"), s.search("CAMION").map { it.title })
        assertEquals(listOf("Ácido acético"), s.search("acido ac").map { it.title })
        assertEquals("Cáncer", s.search("cánc").single().target.path)
        assertTrue(s.search("zzz").isEmpty())
        assertTrue(s.search("  ").isEmpty())
    }

    @Test
    fun titleCacheRoundTrip() {
        val z = open()
        val c = ZimTitleCache.build(z, z.titleIndex()!!)!!
        val back = assertNotNull(ZimTitleCache.parse(c.serialize()))
        assertEquals(c.count, back.count)
        assertEquals(c.prefix("agua", 10), back.prefix("agua", 10))
        assertNull(ZimTitleCache.parse(ByteArray(40)))
        assertNull(ZimTitleCache.parse(c.serialize().copyOf(30)))
    }

    @Test
    fun legacyTitlePointerListAndOldNamespaces() {
        // v6.3 without the v1 listing: the header's title pointer list, restricted to C.
        val z = open(sample(legacy = true, listing = false))
        val idx = assertNotNull(z.titleIndex())
        assertFalse(idx.fromListing)
        assertTrue((0 until idx.count).all { z.entry(idx[it]).namespace == 'C' })
        assertEquals("Agua", ZimTitleSearch(z).search("Agua").first().title)
        // v5 file: old namespace scheme (articles in A).
        val w = ZimTestWriter(5, 0)
        w.content('A', "Agua.html", "Agua", "text/html", "<p>a</p>".encodeToByteArray())
        w.content('I', "m/a.png", "", "image/png", png)
        w.withListing = false
        w.withLegacyTitles = true
        w.main = 'A' to "Agua.html"
        val old = open(w.build())
        assertFalse(old.newNamespaces)
        assertEquals('A', old.articleNamespace)
        assertEquals("Agua.html", ZimUrls.lookup(old, "A/Agua.html")?.path)
        assertEquals("m/a.png", ZimUrls.lookup(old, "I/m/a.png")?.path)
        assertEquals("Agua", ZimTitleSearch(old).search("agua").single().title)
        assertNull(ZimTitleSearch(open(sample(listing = false))).index, "no listing, no legacy list")
    }

    @Test
    fun urlsAndServer() {
        val z = open()
        val id = "0123456789abcdef"
        assertEquals("b$id.zim.offark.invalid", ZimUrls.host(id))
        assertEquals(id, ZimUrls.bookIdOfHost("B$id.ZIM.offark.invalid"))
        assertNull(ZimUrls.bookIdOfHost("example.com"))
        assertNull(ZimUrls.bookIdOfHost("bxyz.zim.offark.invalid"))
        assertEquals("https://b$id.zim.offark.invalid/Cami%C3%B3n", ZimUrls.url(id, z, z.find('C', "Camión")!!))
        assertEquals("Camión", ZimUrls.decodePath("Cami%C3%B3n"))
        assertEquals("100%_seguro %zz", ZimUrls.decodePath("100%25_seguro %zz"))
        assertEquals("a%3Fb%23c%20d", ZimUrls.encodePath("a?b#c d"))

        val style = ZimPageStyle("body{color:red}", { t -> ZimHtml.footer(listOf("Texto de Wikipedia: «$t»")) }, "<html><head></head><body>no</body></html>")
        val page = ZimServer.serve(id, z, "/Agua", mainFrame = true, style) as ZimResponse.Content
        val html = page.bytes.decodeToString()
        assertEquals("text/html", page.mime)
        assertTrue("<style id=\"offark-theme\">body{color:red}</style></head>" in html)
        assertTrue("Texto de Wikipedia: «Agua»</footer></body>" in html)
        assertTrue("name=\"viewport\"" in html)
        // Redirects: a page goes to the article's own URL; resources are served directly.
        assertEquals("https://b$id.zim.offark.invalid/C%C3%A1ncer", (ZimServer.serve(id, z, "/Cancer", true, style) as ZimResponse.Redirect).url)
        assertEquals("https://b$id.zim.offark.invalid/Agua", (ZimServer.serve(id, z, "/", true, style) as ZimResponse.Redirect).url)
        assertTrue(ZimServer.serve(id, z, "/Cancer", false, style) is ZimResponse.Content)
        val img = ZimServer.serve(id, z, "/img/a.png", false, style) as ZimResponse.Content
        assertEquals("image/png", img.mime)
        assertTrue(png.contentEquals(img.bytes))
        val missing = ZimServer.serve(id, z, "/Nada", true, style) as ZimResponse.Content
        assertTrue("no" in missing.bytes.decodeToString())
        assertEquals(ZimResponse.NotFound, ZimServer.serve(id, z, "/Nada", false, null))
        assertEquals("C%C3%A1ncer", ZimUrls.encodePath(ZimUrls.urlPath(z, z.find('C', "Cáncer")!!)))
    }

    @Test
    fun homePageHasItsOwnStyle() {
        val z = open()
        val style = ZimPageStyle("body{color:red}", { "" }, "", homeCss = "table{display:block}")
        fun css(path: String) = (ZimServer.serve("0123456789abcdef", z, path, mainFrame = true, style) as ZimResponse.Content)
            .bytes.decodeToString().substringAfter("<style id=\"offark-theme\">").substringBefore("</style>")
        assertEquals("body{color:red}table{display:block}", css("/Agua"))
        assertEquals("body{color:red}", css("/C%C3%A1ncer"))
    }

    @Test
    fun htmlHelpers() {
        assertEquals("&lt;b&gt; &amp; &quot;x&quot;", ZimHtml.escape("<b> & \"x\""))
        assertEquals("<meta name=\"viewport\" content=\"width=device-width, initial-scale=1\"><style id=\"offark-theme\">x</style><p>a</p>f",
            ZimHtml.inject("<p>a</p>", "x", "f"))
        assertEquals("ñ", ZimHtml.decode(byteArrayOf(0xF1.toByte()), "text/html; charset=iso-8859-1"))
        assertEquals("ñ", ZimHtml.decode("ñ".encodeToByteArray(), "text/html"))
        assertEquals("camion acido acetilsalicilico", ZimText.normalize("  Camión_(ácido-acetilsalicílico) "))
    }

    @Test
    fun notAZimFile() {
        assertFailsWith<ZimFormatException> { ZimFile.open(BytesZimSource(ByteArray(10))) }
        assertFailsWith<ZimFormatException> { ZimFile.open(BytesZimSource(ByteArray(200))) }
        val bad = sample().copyOf()
        bad[4] = 9 // major version 9
        assertFailsWith<ZimFormatException> { ZimFile.open(BytesZimSource(bad)) }
    }

    /** Truncated and randomly damaged files: only ZimFormatException, never a crash or a hang. */
    @Test
    fun damagedFilesFailCleanly() {
        val good = sample()
        val rnd = Random(42)
        fun exercise(bytes: ByteArray) {
            val z = try { ZimFile.open(BytesZimSource(bytes), IdentityCodecs) } catch (_: ZimFormatException) { return }
            for (i in 0 until minOf(z.header.entryCount, 64)) {
                try {
                    val e = z.entry(i)
                    z.resolve(e)?.let { z.content(it, 1 shl 20) }
                } catch (_: ZimFormatException) {
                }
            }
            try { z.find('C', "Agua"); z.mainEntry(); z.metadata("Title") } catch (_: ZimFormatException) {}
            try {
                val s = ZimTitleSearch(z)
                s.search("agua"); s.search("c")
                z.titleIndex()?.let { ZimTitleCache.build(z, it) }
            } catch (_: ZimFormatException) {}
        }
        for (len in listOf(0, 79, 80, 120, good.size / 3, good.size / 2, good.size - 17, good.size - 1)) {
            runCatchingOnlyFormat { exercise(good.copyOf(len)) }
        }
        repeat(400) {
            val b = good.copyOf()
            repeat(1 + rnd.nextInt(6)) { b[rnd.nextInt(b.size)] = rnd.nextInt(256).toByte() }
            runCatchingOnlyFormat { exercise(b) }
        }
    }

    private fun runCatchingOnlyFormat(block: () -> Unit) {
        try { block() } catch (e: ZimFormatException) { } catch (e: Throwable) { fail("unexpected ${e::class.simpleName}: ${e.message}") }
    }
}
