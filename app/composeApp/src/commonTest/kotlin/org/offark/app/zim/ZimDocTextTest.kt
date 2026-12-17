package org.offark.app.zim

import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Libraries that are not Wikipedia-like web pages (F44 phase C): nautilus collections ("zimgit-*": a few
 * PDF books plus one JavaScript page listing them, and a title listing that marks only "home" as an
 * article) and web-site ZIMs whose listing leaves most pages out. Before the fix their index had ONE
 * article (the empty "home" page).
 */
class ZimDocTextTest {
    // ------------------------------------------------------------------ tiny PDFs
    private fun hex(s: String) = ByteArray(s.length / 2) { s.substring(2 * it, 2 * it + 2).toInt(16).toByte() }

    /** zlib stream with one stored (uncompressed) deflate block. */
    private fun zlibStored(data: ByteArray): ByteArray {
        val b = ByteBuf()
        b.u8(0x78); b.u8(0x01); b.u8(0x01)
        b.u16(data.size); b.u16(data.size.inv() and 0xFFFF)
        b.raw(data)
        b.u32(0)
        return b.bytes()
    }

    /** A two-page PDF (no xref table: the reader scans the objects). Page 2 is Flate-compressed. */
    private fun pdf(page1: String, page2: ByteArray, page2Filter: String = "/FlateDecode"): ByteArray {
        val out = ByteBuf()
        fun s(x: String) = out.raw(x.encodeToByteArray())
        s("%PDF-1.4\n")
        s("1 0 obj << /Type /Catalog /Pages 2 0 R >> endobj\n")
        s("2 0 obj << /Type /Pages /Kids [3 0 R 4 0 R] /Count 2 /Resources << /Font << /F1 5 0 R >> >> >> endobj\n")
        s("3 0 obj << /Type /Page /Parent 2 0 R /Contents 6 0 R >> endobj\n")
        s("4 0 obj << /Type /Page /Parent 2 0 R /Contents [7 0 R] >> endobj\n")
        s("5 0 obj << /Type /Font /Subtype /Type1 /BaseFont /Helvetica /Encoding << /Differences [128 /eacute /fi] >> >> endobj\n")
        val c1 = page1.encodeToByteArray()
        s("6 0 obj << /Length ${c1.size} >>\nstream\n"); out.raw(c1); s("\nendstream endobj\n")
        // Wrong /Length on purpose: the reader falls back to "endstream".
        s("7 0 obj << /Length 3 $page2Filter >>\nstream\n"); out.raw(page2); s("\nendstream endobj\n")
        s("trailer << /Root 1 0 R >>\n%%EOF\n")
        return out.bytes()
    }

    private val page1 = "BT /F1 12 Tf 72 700 Td (Knots for sailors and climbers.) Tj 0 -14 Td (The reef knot joins two ropes of equal size.) Tj ET"
    // "bow" + "line" kerned together, "The" and "bowline" apart; \200 = é and \201 = fi through /Differences.
    private val page2 = "BT /F1 12 Tf 72 700 Td [(The)-250(bow)20(line)] TJ ( makes a \\201xed loop at the end of a rope. Caf\\200 rescue.) Tj ET"

    @Test
    fun inflatesStoredFixedAndDynamicBlocks() {
        assertEquals("rope rope rope knot", PdfInflate.zlib(hex("78da2bca2f4855288213d979f92500487d073f"), 1 shl 20).decodeToString())
        assertEquals(
            "Water must boil for one minute to kill germs.",
            PdfInflate.zlib(hex(
                "78da05c1390a80301440c1abbc521b8d69d20b7a820fd68a8944b34096fb3bb30af3beb068c461344629e46638ce660bb1d7c6957dc0e5424e96e8536f9696f97c083cb6c43a8dc8cb263f3f191742",
            ), 1 shl 20).decodeToString().substringAfter("(").substringBefore(")"),
        )
        assertEquals("abc", PdfInflate.zlib(zlibStored("abc".encodeToByteArray()), 100).decodeToString())
        // Truncated: what was decoded so far, no exception.
        val cut = hex("78da73cbac484db15228c94855284a4d4d53c8cecb2fd1c1cbd50300cb7411ae").copyOf(12)
        assertTrue("Fixed: the reef knot, the reef knot, the reef knot.".startsWith(PdfInflate.zlib(cut, 1000).decodeToString()))
    }

    @Test
    fun pdfPagesGiveTextWithSpacesAndEncodings() {
        val doc = pdf(page1, zlibStored(page2.encodeToByteArray()))
        val pages = ZimPdfText.pages(doc)
        assertEquals(listOf(1, 2), pages.map { it.number })
        assertEquals("Knots for sailors and climbers. The reef knot joins two ropes of equal size.", pages[0].text)
        assertEquals("The bowline makes a fixed loop at the end of a rope. Café rescue.", pages[1].text)
        val ps = ZimPdfText.passages(doc)
        assertEquals(listOf("p. 1", "p. 2"), ps.map { it.heading })
        assertEquals("page-2", ps[1].anchor)
        val html = ZimPdfText.html("Knots", doc, "no text")
        assertTrue("<h2 id=\"page-2\">p. 2</h2>" in html && "Café rescue." in html, html)
        // Scanned PDF (no text operators): no pages, the view says so.
        val scanned = pdf("q 600 0 0 800 0 0 cm /Im1 Do Q", "q Q".encodeToByteArray(), "")
        assertTrue(ZimPdfText.pages(scanned).isEmpty())
        assertTrue("no text" in ZimPdfText.html("Scan", scanned, "no text"))
    }

    @Test
    fun brokenPdfsNeverThrow() {
        val good = pdf(page1, zlibStored(page2.encodeToByteArray()))
        val r = Random(11)
        repeat(300) {
            val b = good.copyOf(r.nextInt(good.size + 1))
            repeat(r.nextInt(8)) { if (b.isNotEmpty()) b[r.nextInt(b.size)] = r.nextInt(256).toByte() }
            ZimPdfText.pages(b)
            ZimPdfText.html("x", b, "")
        }
        for (s in listOf("", "%PDF", "1 0 obj", "1 0 obj <<", "1 0 obj << /Type /Page /Contents 1 0 R >> endobj", "0 0 obj [[[[[[[[")) ZimPdfText.pages(s.encodeToByteArray())
        repeat(200) { PdfInflate.zlib(ByteArray(r.nextInt(64)) { r.nextInt(256).toByte() }, 4096) }
    }

    @Test
    fun nautilusTitles() {
        val js = """var DATABASE = [
            {'_id': '00000', 'ti': 'Encyclopedia of Knots', 'dsc': 'Knots and sutures', 'aut': 'Various', 'fp': ['Knots (1).pdf']},
            {"_id": "00001", "ti": "Take me \"fishing\"", "fp": ["Knots (2).pdf"]},
        ];"""
        assertEquals(mapOf("files/Knots (1).pdf" to "Encyclopedia of Knots", "files/Knots (2).pdf" to "Take me \"fishing\""), ZimDocTitles.parse(js))
    }

    // ------------------------------------------------------------------ whole libraries
    /** Shaped like zimgit-knots: "home" (JavaScript page), database.js, PDFs under files/, assets. */
    private fun nautilusZim(extra: Boolean = false): ByteArray {
        val w = ZimTestWriter()
        val c = w.cluster(ZimCompression.NONE)
        val pdfs = w.cluster(ZimCompression.NONE)
        w.html("home", "home", "<header><form><input placeholder=\"Keywords\"></form></header><div id=\"cards\"></div><script>load()</script>", c)
        w.html("home.html", "home.html", "<div id=\"cards\"></div>", c)
        w.notFront += "home.html"
        w.content('C', "database.js", "database.js", "text/javascript",
            ("var DATABASE = [\n{'_id': '00000', 'ti': 'Encyclopedia of Knots', 'dsc': 'Knots for sailors', 'aut': 'Various', 'fp': ['Knots (1).pdf']},\n" +
                "{'_id': '00001', 'ti': 'Scanned knots', 'dsc': 'Images only', 'aut': 'Various', 'fp': ['Knots (2).pdf']},\n" +
                (if (extra) "{'_id': '00002', 'ti': 'Nudos básicos', 'dsc': '', 'aut': 'Cruz Roja', 'fp': ['nudos.pdf']},\n" +
                    "{'_id': '00003', 'ti': 'Knots on video', 'dsc': 'A film', 'fp': ['video.webm']},\n" +
                    "{'_id': '00004', 'ti': 'Missing book', 'fp': ['gone.pdf']},\n" else "") +
                "];").encodeToByteArray(), c)
        w.content('C', "files/Knots (1).pdf", "", "application/pdf", pdf(page1, zlibStored(page2.encodeToByteArray())), pdfs)
        w.content('C', "files/Knots (2).pdf", "", "application/pdf", pdf("q Q", "q Q".encodeToByteArray(), ""), pdfs)
        if (extra) {
            // A PDF the database leaves out (found by its file name) and an accented title.
            w.content('C', "files/Ropes and cords.pdf", "", "application/pdf", pdf(page1, zlibStored(page2.encodeToByteArray())), pdfs)
            w.content('C', "files/nudos.pdf", "", "application/pdf", pdf(page1, zlibStored(page2.encodeToByteArray())), pdfs)
            w.content('C', "files/video.webm", "", "video/webm", ByteArray(10), pdfs)
        }
        w.content('C', "vendors/x.css.map", "", "text/plain", "{\"version\":3}".encodeToByteArray(), c)
        w.content('C', "favicon.png", "", "image/png", ByteArray(20), c)
        w.meta("Language", "eng")
        w.meta("Title", "A Library of Knots")
        w.main = 'C' to "home"
        return w.build()
    }

    private fun open(bytes: ByteArray) = ZimFile.open(BytesZimSource(bytes), IdentityCodecs)

    private fun buildIndex(zim: ZimFile, lang: String = "en"): ZimTextIndex {
        val dir = MemZimTextDir()
        assertIs<ZimTextBuildResult.Done>(ZimTextBuilder(zim, lang, dir).build())
        return (ZimTextIndex.open(dir.read(ZimTextBuilder.INDEX)!!, ZimTextBinding.of(zim)) as ZimTextOpen.Ready).index
    }

    @Test
    fun nautilusCollectionIndexesItsPdfs() {
        val zim = open(nautilusZim())
        val idx = buildIndex(zim)
        // home + the two PDFs (home.html is not a front article and the listing has most pages).
        assertEquals(3, idx.info.articles)
        assertTrue(idx.info.passages >= 2, "passages: ${idx.info.passages}")
        val hit = idx.search(ZimTextQuery.words("bowline loop", "en"), 5).first()
        assertEquals("files/Knots (1).pdf", zim.entry(hit.entry).path)

        val book = ZimBook(ZimLocation("mem", "knots.zim", zim.size), zim)
        val p = ZimTextQuery.passages(book, idx, ZimTextQuery.words("bowline", "en"), "en", 5, false).first()
        assertEquals("Encyclopedia of Knots", p.title)
        assertEquals("p. 2", p.heading)
        assertTrue("bowline" in p.excerpt)
        assertEquals("files/Knots (1).pdf" to "page-2", ZimUrls.splitAnchor(zim, p.path))
        // Title words count too.
        assertEquals("files/Knots (1).pdf", zim.entry(idx.search(ZimTextQuery.words("encyclopedia", "en"), 5).first().entry).path)

        // Opened in the viewer: a text page with one section per PDF page.
        val style = ZimPageStyle("body{}", { ZimHtml.footer(listOf("F: $it")) }, "<p>404</p>", "Only images")
        val page = ZimServer.serve("b1", zim, "/files/Knots%20(1).pdf", true, style) as ZimResponse.Content
        assertEquals("text/html", page.mime)
        val html = page.bytes.decodeToString()
        assertTrue("id=\"page-2\"" in html && "Encyclopedia of Knots" in html && "F: Encyclopedia of Knots" in html, html)
        val scan = (ZimServer.serve("b1", zim, "/files/Knots%20(2).pdf", true, style) as ZimResponse.Content).bytes.decodeToString()
        assertTrue("Only images" in scan && "Scanned knots" in scan)
        // Without a page renderer (browser preview) there is no link to the pages and no PDF to draw.
        assertTrue("offark-pdf-pages" !in html && page.pdf == null)
        // As a sub-resource (or without a style) the PDF itself is served.
        assertEquals("application/pdf", (ZimServer.serve("b1", zim, "/files/Knots%20(1).pdf", false, null) as ZimResponse.Content).mime)
    }

    @Test
    fun pdfPagesViewIsOfferedWhereThePlatformDrawsPages() {
        val zim = open(nautilusZim())
        val style = ZimPageStyle("body{}", { "" }, "<p>404</p>", "Only images", pdfPagesLink = "View the pages")
        val text = ZimServer.serve("b1", zim, "/files/Knots%20(1).pdf", true, style) as ZimResponse.Content
        val html = text.bytes.decodeToString()
        assertTrue("href=\"?${ZimServer.PDF_PAGES_QUERY}\"" in html && "View the pages" in html, html)
        val doc = assertNotNull(text.pdf)
        assertTrue(doc.hasText)
        assertEquals("files/Knots (1).pdf", doc.entry.path)
        assertEquals("Encyclopedia of Knots", doc.title)
        // A scanned PDF: no text, the viewer shows its pages at once.
        val scan = assertNotNull((ZimServer.serve("b1", zim, "/files/Knots%20(2).pdf", true, style) as ZimResponse.Content).pdf)
        assertFalse(scan.hasText)
        // Other pages are not PDFs.
        assertNull((ZimServer.serve("b1", zim, "/home", true, style) as? ZimResponse.Content)?.pdf)
        assertTrue(ZimServer.wantsPdfPages("offark-pages") && ZimServer.wantsPdfPages("a=1&offark-pages=1"))
        assertFalse(ZimServer.wantsPdfPages(null) || ZimServer.wantsPdfPages("offark-pagesx"))

        // The PDF is copied out of the file piece by piece, byte for byte.
        val e = zim.resolve(zim.find(zim.articleNamespace, "files/Knots (1).pdf")!!)!!
        val copy = ArrayList<Byte>()
        val n = zim.copyContent(e, Long.MAX_VALUE) { b, off, len -> for (i in off until off + len) copy += b[i] }
        assertEquals(n, copy.size.toLong())
        assertContentEquals(zim.content(e, ZimPdfText.MAX_PDF), copy.toByteArray())
        assertFailsWith<ZimFormatException> { zim.copyContent(e, 10) { _, _, _ -> } }
    }

    @Test
    fun pdfPagePicturesStayWithinTheirMemoryCap() {
        // A4 on a 1080 px screen: as wide as the screen.
        assertEquals(1080 to 1528, ZimPdfRaster.size(595, 842, 1080))
        // A tablet: never wider than MAX_WIDTH.
        assertEquals(ZimPdfRaster.MAX_WIDTH, ZimPdfRaster.size(595, 842, 2560).first)
        // A very long page is drawn narrower, within MAX_PIXELS.
        val (w, h) = ZimPdfRaster.size(100, 5000, 1080)
        assertTrue(w < 1080 && w.toLong() * h <= ZimPdfRaster.MAX_PIXELS, "$w x $h")
        // Broken sizes never give an empty picture.
        val (w0, h0) = ZimPdfRaster.size(0, 0, 0)
        assertTrue(w0 >= 1 && h0 >= 1)
    }

    @Test
    fun webPagesOutsideAnAlmostEmptyListingAreIndexed() {
        // A web-site ZIM whose listing marks only the home page as an article.
        val w = ZimTestWriter()
        w.html("index.html", "Water", "<p>Welcome to the water site with guides about safe drinking water.</p>")
        w.html("boil.html", "Boiling", "<p>Boil water for one full minute to kill germs, three minutes at high altitude.</p>")
        w.html("filter.html", "Filters", "<div>Ceramic filters and sand filters remove dirt and most bacteria from water.</div>")
        w.notFront += listOf("boil.html", "filter.html")
        w.meta("Language", "eng")
        val zim = open(w.build())
        val idx = buildIndex(zim)
        assertEquals(3, idx.info.articles)
        assertEquals("boil.html", zim.entry(idx.search(ZimTextQuery.words("altitude", "en"), 3).first().entry).path)

        // A Wikipedia-like ZIM: a non-front leftover page (MathML namespace page) stays out.
        val v = ZimTestWriter()
        for (k in 1..4) v.html("Article_$k", "Article $k", "<p>Article number $k about first aid, bandages and splints for broken bones.</p>")
        v.html("_assets_/mathml", "null", "<p>MathML namespace document for the mathematical markup language.</p>")
        v.notFront += "_assets_/mathml"
        val zim2 = open(v.build())
        val idx2 = buildIndex(zim2)
        assertEquals(4, idx2.info.articles)
        assertTrue(idx2.search(ZimTextQuery.words("mathml", "en"), 3).isEmpty())
    }

    // ------------------------------------------------------------------ F44 leftovers: titles, home page, PDF text cache
    @Test
    fun nautilusDatabaseGivesDescriptionsAndAuthors() {
        val docs = ZimDocTitles.parseDocs(
            "var DATABASE = [{'ti': 'Knots', 'dsc': 'For \\'sailors\\'', 'aut': 'Various', 'fp': ['a.pdf', 'b.pdf']}, {'ti': 'Dup', 'fp': ['a.pdf']}, {'ti': 'No file'}];",
        )
        assertEquals(1, docs.size)
        assertEquals("files/a.pdf", docs[0].path)
        assertEquals("For 'sailors'", docs[0].description)
        assertEquals("Various", docs[0].author)
        assertEquals("", docs[0].lang)
    }

    @Test
    fun aLibraryInSeveralLanguagesGivesEachDocumentItsOwn() {
        // tools/campo/build.py writes "lg" (ISO 639-3) for the survival library ("mul"): the translator reads it per page
        val docs = ZimDocTitles.parseDocs(
            "var DATABASE = [{\"ti\": \"¿Está preparado?\", \"fp\": [\"fema-es.pdf\"], \"lg\": \"spa\"},\n{\"ti\": \"Survival\", \"fp\": [\"fm.pdf\"], \"lg\": \"eng\"}];",
        )
        assertEquals(listOf("spa", "eng"), docs.map { it.lang })
        assertEquals(listOf("es", "en"), docs.map { ZimTranslate.langOf(it.lang) })
    }

    @Test
    fun titleSearchFindsTheBooksOfACollection() {
        val zim = open(nautilusZim(extra = true))
        val s = ZimTitleSearch(zim)
        // Start of the title, from database.js.
        val enc = s.search("encyc")
        assertEquals(listOf("Encyclopedia of Knots"), enc.map { it.title })
        assertEquals("files/Knots (1).pdf", enc[0].target.path)
        // Start of a later word: after the titles that start with the query.
        val knots = s.search("knots")
        assertEquals(listOf("Knots on video", "Scanned knots", "Encyclopedia of Knots"), knots.map { it.title })
        assertTrue(knots.first { it.title == "Encyclopedia of Knots" }.inside)
        assertTrue(!knots.first().inside)
        // Accents and case folded; a PDF missing from the database by its file name.
        assertEquals("Nudos básicos", s.search("NUDOS BASI").single().title)
        assertTrue(s.search("nudos basicos").single().exact)
        assertEquals("files/Ropes and cords.pdf", s.search("ropes").single().target.path)
        assertEquals("Ropes and cords", s.search("ropes").single().title)
        // By a word of the description, last, shown with it.
        val sailors = s.search("sailor").single()
        assertEquals("Encyclopedia of Knots · Knots for sailors", sailors.title)
        assertTrue(sailors.inDescription)
        // Listed but not in the file: nothing.
        assertTrue(s.search("missing").isEmpty())
        // The library search (Buscar / Pregunta a OffArk) goes through the same code.
        val book = ZimBook(ZimLocation("mem", "knots.zim", zim.size), zim)
        assertEquals("Encyclopedia of Knots", book.search.search("encyclopedia").single().title)
        // Other libraries are unchanged: no database, no documents.
        val w = ZimTestWriter()
        w.html("Knot", "Knot", "<p>x</p>")
        assertEquals(listOf("Knot"), ZimTitleSearch(open(w.build())).search("kno").map { it.title })
    }

    @Test
    fun nautilusHomeIsOurOwnList() {
        val zim = open(nautilusZim(extra = true))
        val style = ZimPageStyle("body{}", { ZimHtml.footer(listOf("F: $it")) }, "<p>404</p>", "Only images", "%N% documents here", "Cannot be shown in OffArk")
        // "/" goes to the main page, which is the JavaScript shell: we answer our own list.
        assertIs<ZimResponse.Redirect>(ZimServer.serve("b1", zim, "/", true, style))
        val home = (ZimServer.serve("b1", zim, "/home", true, style) as ZimResponse.Content).bytes.decodeToString()
        assertTrue("<h1>A Library of Knots</h1>" in home, home)
        assertTrue("4 documents here" in home, home)
        assertTrue("href=\"/files/Knots%20(1).pdf\">Encyclopedia of Knots</a>" in home, home)
        assertTrue("Knots for sailors" in home && "Various · PDF" in home && "Cruz Roja · PDF" in home, home)
        // Not readable here: listed without a link and with the note; a missing file is left out.
        assertTrue("<strong>Knots on video</strong>" in home && "Cannot be shown in OffArk" in home, home)
        assertTrue("Missing book" !in home && "<script" !in home, home)
        assertTrue("F: A Library of Knots" in home)
        // The links work: they open the text view of the PDF.
        val pdf = ZimServer.serve("b1", zim, "/files/Knots%20(1).pdf", true, style) as ZimResponse.Content
        assertTrue("id=\"page-2\"" in pdf.bytes.decodeToString())
        // Without a style (sub-resource) the original page is served.
        val raw = (ZimServer.serve("b1", zim, "/home", false, null) as ZimResponse.Content).bytes.decodeToString()
        assertTrue("<script>" in raw)
        // A library without database.js keeps its own home page.
        val w = ZimTestWriter()
        w.html("home", "home", "<p>Welcome</p>")
        w.main = 'C' to "home"
        val plain = (ZimServer.serve("b1", open(w.build()), "/home", true, style) as ZimResponse.Content).bytes.decodeToString()
        assertTrue("Welcome" in plain && "offark-docs" !in plain)
    }

    @Test
    fun pdfTextIsCachedForSearchesAndTheViewer() {
        ZimPdfCache.clear()
        val zim = open(nautilusZim())
        val idx = buildIndex(zim)
        assertEquals(0, ZimPdfCache.count, "the builder does not fill the cache")
        val book = ZimBook(ZimLocation("mem", "knots.zim", zim.size), zim)
        val first = ZimTextQuery.passages(book, idx, ZimTextQuery.words("bowline", "en"), "en", 5, false)
        assertEquals(1, ZimPdfCache.count)
        val again = ZimTextQuery.passages(book, idx, ZimTextQuery.words("bowline", "en"), "en", 5, false)
        assertEquals(first.map { it.excerpt }, again.map { it.excerpt })
        // The viewer's text page uses the same pages.
        ZimServer.serve("b1", zim, "/files/Knots%20(1).pdf", true, ZimPageStyle("", { "" }, "", ""))
        assertEquals(1, ZimPdfCache.count)
        ZimPdfCache.clear()
    }

    @Test
    fun pdfCacheIsBounded() {
        ZimPdfCache.clear()
        fun pages(chars: Int) = listOf(ZimPdfPage(1, "x".repeat(chars)))
        // By the number of documents.
        for (i in 0 until ZimPdfCache.MAX_DOCS + 5) ZimPdfCache.put("d$i", pages(10))
        assertEquals(ZimPdfCache.MAX_DOCS, ZimPdfCache.count)
        assertEquals(null, ZimPdfCache.get("d0"))
        // By the text held: the least recently used go first.
        ZimPdfCache.clear()
        val big = (ZimPdfCache.MAX_DOC_CHARS - 100).toInt()
        ZimPdfCache.put("a", pages(big))
        ZimPdfCache.put("b", pages(big))
        ZimPdfCache.get("a") // "a" is now the most recent
        ZimPdfCache.put("c", pages(big))
        assertTrue(ZimPdfCache.size <= ZimPdfCache.MAX_CHARS)
        assertTrue(ZimPdfCache.get("a") != null && ZimPdfCache.get("c") != null)
        assertEquals(null, ZimPdfCache.get("b"))
        // A document too big for the cache is not kept (and pushes nothing out).
        ZimPdfCache.put("huge", pages((ZimPdfCache.MAX_DOC_CHARS + 1).toInt()))
        assertEquals(null, ZimPdfCache.get("huge"))
        assertEquals(2, ZimPdfCache.count)
        ZimPdfCache.clear()
    }
}
