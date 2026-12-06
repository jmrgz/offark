package org.offark.app.zim

import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import kotlin.test.fail

/** In-memory build folder. */
class MemZimTextDir : ZimTextDir {
    val files = LinkedHashMap<String, ByteArray>()
    override fun list() = files.keys.toList()
    override fun exists(name: String) = name in files
    override fun size(name: String) = files[name]?.size?.toLong() ?: 0L
    override fun delete(name: String) { files.remove(name) }
    override fun rename(from: String, to: String): Boolean { val b = files.remove(from) ?: return false; files[to] = b; return true }
    override fun truncate(name: String, size: Long) { files[name]?.let { if (it.size > size) files[name] = it.copyOf(size.toInt()) } }
    override fun read(name: String): ZimSource? = files[name]?.let { BytesZimSource(it) }
    override fun write(name: String, append: Boolean): ZimTextOut {
        val buf = ByteBuf()
        if (append) files[name]?.let { buf.raw(it) }
        return object : ZimTextOut {
            override fun write(b: ByteArray, off: Int, len: Int) = buf.raw(b.copyOfRange(off, off + len))
            override fun close() { files[name] = buf.bytes() }
        }
    }
}

/** Full-text index (F44 phase C): extraction, terms, build, ranking, stale and damaged files, cancel and restart. */
class ZimTextTest {
    private val fever = """
        <h1 class="article-header">Fiebre</h1>
        <table class="infobox"><tr><td>Especialidad: medicina interna y febrícula</td></tr></table>
        <p>La <b>fiebre</b> es una temperatura corporal elevada<sup class="reference">[1]</sup> por encima de 38 &deg;C, casi siempre causada por una infección.</p>
        <script>var fiebre = "no indexar";</script><style>.x{color:red}</style>
        <h2 id="Tratamiento">Tratamiento</h2>
        <p>Beber agua abundante, descansar y tomar paracetamol si hay malestar. Vigilar a los niños pequeños con fiebre alta.</p>
        <div class="navbox">Plantilla de navegación: gripe, catarro, resfriado común</div>
        <h2><span class="mw-headline" id="Cuándo_consultar">Cuándo consultar</span></h2>
        <ul><li>Fiebre de más de tres días seguidos sin mejoría.</li><li>Rigidez de nuca, manchas en la piel o convulsiones.</li></ul>
        <h2 id="Referencias">Referencias</h2>
        <p>Organización Mundial de la Salud, informe sobre la fiebre tifoidea, 2019, página 12.</p>
        <h3 id="Sub">Más notas</h3><p>Texto de una subsección de las referencias que no se indexa nunca jamás.</p>
        <h2 id="Historia">Historia</h2>
        <p>Los médicos griegos describieron la fiebre como un desequilibrio de los humores &amp; del calor.</p>
    """.trimIndent()

    private fun sample(uuidSeed: Int = 0x10, extra: Boolean = false): ByteArray {
        val w = ZimTestWriter()
        val plain = w.cluster(ZimCompression.NONE)
        val packed = w.cluster(ZimCompression.ZSTD)
        val packed2 = w.cluster(ZimCompression.ZSTD, extended = true)
        w.html("Fiebre", "Fiebre", fever, packed)
        w.html("Agua", "Agua", "<p>El agua potable se consigue hirviéndola durante un minuto; el agua de lluvia también sirve si se filtra.</p>" +
            "<h2 id=\"Usos\">Usos</h2><p>Beber, cocinar y lavar heridas con agua limpia y jabón neutro siempre.</p>", plain)
        w.html("Deshidratación", "Deshidratación", "<p>La deshidratación aparece cuando se pierde más agua de la que se bebe; " +
            "los niños con diarrea o fiebre la sufren antes. Suero oral casero: un litro de agua hervida, azúcar y sal.</p>", packed2)
        w.html("Camión", "Camión", "<p>Un camión es un vehículo pesado para transportar mercancías por carretera, con motor diésel.</p>", packed)
        w.html("Hospitales", "Hospitales", "<p>Los hospitales de campaña atienden heridos en catástrofes y conflictos armados en todo el mundo.</p>", packed2)
        if (extra) w.html("Gripe", "Gripe", "<p>La gripe produce fiebre, tos y dolores musculares durante una semana aproximadamente.</p>", plain)
        w.redirect('C', "Calentura", "Calentura", 'C' to "Fiebre")
        w.content('C', "img/a.png", "a.png", "image/png", ByteArray(50) { it.toByte() }, plain)
        w.content('C', "-/style.css", "style.css", "text/css", "p{}".encodeToByteArray(), plain)
        w.meta("Title", "Wikipedia médica de prueba")
        w.meta("Language", "spa")
        w.meta("Name", "wikipedia_es_medicine")
        val bytes = w.build()
        for (k in 0 until 16) bytes[8 + k] = (uuidSeed + k).toByte()
        return bytes
    }

    private fun open(bytes: ByteArray) = ZimFile.open(BytesZimSource(bytes), IdentityCodecs)

    private fun build(zim: ZimFile, dir: ZimTextDir = MemZimTextDir(), budget: Long = 1L shl 30, cancel: () -> Boolean = { false }) =
        ZimTextBuilder(zim, "es", dir, budget, cancel).build()

    private fun index(dir: MemZimTextDir, zim: ZimFile): ZimTextIndex =
        (ZimTextIndex.open(dir.read(ZimTextBuilder.INDEX)!!, ZimTextBinding.of(zim)) as ZimTextOpen.Ready).index

    // ------------------------------------------------------------------ extraction and terms
    @Test
    fun extractsSectionsAndDropsNoise() {
        val ps = ZimHtmlText.passages(fever)
        val all = ps.joinToString("\n") { it.text }
        assertTrue("temperatura corporal elevada por encima de 38 °C" in all, all)
        for (bad in listOf("[1]", "no indexar", "color:red", "Especialidad", "Plantilla", "tifoidea", "subsección")) assertFalse(bad in all, "kept: $bad")
        assertTrue("humores & del calor" in all)
        val byHeading = ps.associateBy { it.heading }
        assertEquals("", ps.first().heading)
        assertEquals("Tratamiento", byHeading["Tratamiento"]?.anchor)
        assertEquals("Cuándo_consultar", byHeading["Cuándo consultar"]?.anchor, ps.toString())
        assertTrue("Rigidez de nuca" in byHeading.getValue("Cuándo consultar").text)
        assertEquals("Historia", ps.last().heading)
    }

    @Test
    fun extractionSurvivesBrokenHtml() {
        val inputs = listOf("", "<", "<p", "<p>texto sin cerrar con varias palabras aquí", "</div></div><p>uno dos tres cuatro cinco</p>",
            "<sup>sin cerrar <p>nada</p>", "<!-- sin fin", "<script>nunca acaba", "&#99999999; &#x110000; &bogus; & ; &amp",
            "<h2 id=x>Título sin cerrar <p>uno dos tres cuatro cinco seis</p>", "<" + "div>".repeat(5000) + "palabra uno dos tres cuatro")
        for (h in inputs) ZimHtmlText.passages(h) // must not throw
        val r = Random(7)
        repeat(200) {
            val s = buildString { repeat(r.nextInt(400)) { append("<>/=\"' &;#xpah2divtable".random(r)) } }
            ZimHtmlText.passages(s)
        }
        val long = "<p>" + "palabra. ".repeat(2000) + "</p>"
        val ps = ZimHtmlText.passages(long)
        assertTrue(ps.size > 10 && ps.all { it.text.split(' ').size <= 260 })
    }

    @Test
    fun termsFoldStemAndDropStopwords() {
        assertEquals(ZimTextTerms.terms("camión", "es"), ZimTextTerms.terms("CAMION", "es"))
        assertEquals(ZimTextTerms.terms("fiebres", "es"), ZimTextTerms.terms("fiebre", "es"))
        assertEquals(ZimTextTerms.terms("diseases", "en"), ZimTextTerms.terms("disease", "en"))
        assertEquals(emptyList(), ZimTextTerms.terms("de la que el en y", "es"))
        assertEquals(emptyList(), ZimTextTerms.terms("the of and with", "en"))
        assertEquals(listOf("uber", "straße"), ZimTextTerms.terms("Über Straße", ""))
        assertEquals("es", ZimTextLang.of("spa")); assertEquals("en", ZimTextLang.of("eng,spa")); assertEquals("", ZimTextLang.of("fra"))
        // Pinned stems: if these change, bump ZimTextTerms.VERSION (old indexes must be rebuilt).
        assertEquals(listOf("hidrat", "her", "vend", "fiebr", "nin"), ZimTextTerms.terms("hidratación heridas vendado fiebres niños", "es"))
        assertEquals(listOf("bleed", "wound", "stop", "infection", "burn"), ZimTextTerms.terms("bleeding wounds stopping infections burns", "en"))
    }

    // ------------------------------------------------------------------ build and search
    @Test
    fun buildsAndRanks() {
        val zim = open(sample())
        val dir = MemZimTextDir()
        val r = build(zim, dir)
        assertIs<ZimTextBuildResult.Done>(r)
        assertEquals(listOf(ZimTextBuilder.INDEX), dir.list(), "only the index is left")
        val idx = index(dir, zim)
        assertEquals(5, idx.info.articles)
        assertEquals("es", idx.info.lang)
        assertTrue(idx.info.passages >= 8, "passages: ${idx.info.passages}")
        assertEquals(0, idx.df("tifoide"), "the references section is not indexed")
        assertEquals(0, idx.df("navegacion"))

        fun top(q: String) = idx.search(ZimTextQuery.words(q, "es"), 10).map { zim.entry(it.entry).title to it.number }
        // Plural / accents / stemming find the singular.
        assertEquals("Fiebre", top("fiebres")[0].first)
        assertEquals("Camión", top("camiones")[0].first)
        // Title weight: the "Agua" article wins over others that mention water.
        assertEquals("Agua", top("agua")[0].first)
        // Both words beat one word.
        assertEquals("Deshidratación", top("suero diarrea")[0].first)
        assertTrue(top("zzzz").isEmpty())

        val book = ZimBook(ZimLocation("mem", "t.zim", zim.size), zim)
        val ps = ZimTextQuery.passages(book, idx, ZimTextQuery.words("rigidez de nuca", "es"), "es", 5, true)
        val p = ps.first()
        assertEquals("Fiebre", p.title)
        assertEquals("Cuándo consultar", p.heading)
        assertEquals("Fiebre#Cuándo_consultar", p.path)
        assertTrue(p.medical)
        assertTrue(p.highlights.isNotEmpty() && "Rigidez" in p.excerpt)
        assertEquals("Fiebre" to "Cuándo_consultar", ZimUrls.splitAnchor(zim, p.path))
        assertEquals("Agua" to "", ZimUrls.splitAnchor(zim, "Agua"))
        // Synonyms widen the question (weight < 1).
        val syn = ZimTextQuery.synonyms(listOf(listOf("calentura", "fiebre")), "es")
        val words = ZimTextQuery.words("calentura", "es", syn)
        assertEquals("Fiebre", idx.search(words, 3).map { zim.entry(it.entry).title }.first())
    }

    @Test
    fun staleIndexIsDetected() {
        val zim = open(sample())
        val dir = MemZimTextDir()
        build(zim, dir)
        val bytes = dir.files.getValue(ZimTextBuilder.INDEX)
        // Another file (other UUID), same content.
        val other = open(sample(uuidSeed = 0x40))
        assertIs<ZimTextOpen.Stale>(ZimTextIndex.open(BytesZimSource(bytes), ZimTextBinding.of(other)))
        // Same UUID but a different file (size): stale too.
        val bigger = open(sample(extra = true))
        assertIs<ZimTextOpen.Stale>(ZimTextIndex.open(BytesZimSource(bytes), ZimTextBinding.of(bigger)))
        // Older extraction rules: stale.
        val old = bytes.copyOf()
        ZimTextIndex.put16(old, 8, ZimTextFormat.EXTRACTOR + 1)
        ZimTextIndex.put32(old, 124, Crc32.of(old, 0, 124))
        assertIs<ZimTextOpen.Stale>(ZimTextIndex.open(BytesZimSource(old), ZimTextBinding.of(zim)))
        // A rebuild for the new file replaces the stale index in the same folder.
        val r = build(bigger, dir)
        assertIs<ZimTextBuildResult.Done>(r)
        assertEquals(6, r.info.articles)
        assertIs<ZimTextOpen.Ready>(ZimTextIndex.open(dir.read(ZimTextBuilder.INDEX)!!, ZimTextBinding.of(bigger)))
    }

    @Test
    fun damagedIndexNeverCrashes() {
        val zim = open(sample())
        val dir = MemZimTextDir()
        build(zim, dir)
        val good = dir.files.getValue(ZimTextBuilder.INDEX)
        val binding = ZimTextBinding.of(zim)
        val words = ZimTextQuery.words("fiebre agua camión niños", "es")
        val r = Random(42)
        var ready = 0
        repeat(400) { n ->
            val bad = when (n % 4) {
                0 -> good.copyOf(r.nextInt(good.size))
                1 -> good.copyOf().also { b -> repeat(1 + r.nextInt(8)) { b[r.nextInt(b.size)] = r.nextInt(256).toByte() } }
                2 -> good.copyOf().also { b -> // flip bytes in the body only (header and trailer checksums still pass)
                    repeat(1 + r.nextInt(16)) { b[ZimTextFormat.HEADER + r.nextInt(b.size - ZimTextFormat.HEADER - ZimTextFormat.TRAILER)] = r.nextInt(256).toByte() }
                }
                else -> ByteArray(r.nextInt(400)) { r.nextInt(256).toByte() }
            }
            when (val o = ZimTextIndex.open(BytesZimSource(bad), binding)) {
                is ZimTextOpen.Ready -> {
                    ready++
                    try {
                        o.index.search(words, 20).forEach { h -> assertTrue(h.passage in 0 until o.index.info.passages) }
                    } catch (_: ZimFormatException) {
                    } catch (e: Throwable) {
                        fail("damaged index #$n crashed with ${e::class.simpleName}: ${e.message}")
                    }
                }
                is ZimTextOpen.Damaged, is ZimTextOpen.Stale -> {}
            }
        }
        assertTrue(ready > 0, "some body-only damage still opens (and is caught when searching)")
    }

    @Test
    fun cancelAndRestartGiveTheSameIndex() {
        val zim = open(sample(extra = true))
        val reference = MemZimTextDir()
        assertIs<ZimTextBuildResult.Done>(build(zim, reference))
        val want = reference.files.getValue(ZimTextBuilder.INDEX)

        // Tiny memory budget: one segment per article or so; cancel after a few checks, several times.
        val dir = MemZimTextDir()
        var rounds = 0
        var result: ZimTextBuildResult
        do {
            var calls = 0
            result = build(zim, dir, budget = 64) { ++calls > 1 + rounds }
            rounds++
            if (result is ZimTextBuildResult.Cancelled) {
                assertNotNull(ZimTextCheckpoint.read(dir), "a checkpoint is left")
                assertFalse(dir.exists(ZimTextBuilder.INDEX))
            }
        } while (result !is ZimTextBuildResult.Done && rounds < 50)
        assertIs<ZimTextBuildResult.Done>(result)
        assertTrue(rounds > 2, "it was really interrupted ($rounds rounds)")
        assertTrue(result.resumed)
        assertContentEquals(want, dir.files.getValue(ZimTextBuilder.INDEX), "same bytes as an uninterrupted build")
    }

    @Test
    fun restartAfterACrashOrABrokenCheckpoint() {
        val zim = open(sample(extra = true))
        val reference = MemZimTextDir()
        build(zim, reference)
        val want = reference.files.getValue(ZimTextBuilder.INDEX)

        // "Crash": stop half-way, then leave junk a killed process could leave behind.
        val dir = MemZimTextDir()
        var calls = 0
        assertIs<ZimTextBuildResult.Cancelled>(build(zim, dir, budget = 64) { ++calls > 4 })
        dir.files["passages.tmp"] = (dir.files["passages.tmp"] ?: ByteArray(0)) + ByteArray(13) { 7 }
        dir.files["seg-99"] = ByteArray(10)
        dir.files["index.tmp"] = ByteArray(100)
        assertIs<ZimTextBuildResult.Done>(build(zim, dir, budget = 64))
        assertContentEquals(want, dir.files.getValue(ZimTextBuilder.INDEX))

        // Damaged checkpoint: starts again from scratch, same result.
        val dir2 = MemZimTextDir()
        calls = 0
        build(zim, dir2, budget = 64) { ++calls > 4 }
        dir2.files[ZimTextCheckpoint.FILE] = dir2.files.getValue(ZimTextCheckpoint.FILE).also { it[20] = (it[20] + 1).toByte() }
        val r = build(zim, dir2, budget = 64)
        assertIs<ZimTextBuildResult.Done>(r)
        assertFalse(r.resumed)
        assertContentEquals(want, dir2.files.getValue(ZimTextBuilder.INDEX))

        // Cancelled while merging: the next build only merges again.
        val dir3 = MemZimTextDir()
        var merging = false
        val r3 = ZimTextBuilder(zim, "es", dir3, 64, cancelled = { merging }, progress = { if (it.phase == ZimTextPhase.MERGING) merging = true }).build()
        assertIs<ZimTextBuildResult.Cancelled>(r3)
        assertEquals(r3.articlesTotal, r3.articlesDone)
        assertIs<ZimTextBuildResult.Done>(build(zim, dir3, budget = 64))
        assertContentEquals(want, dir3.files.getValue(ZimTextBuilder.INDEX))
    }
}
