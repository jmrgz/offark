package org.offark.app.translate

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class MtModelsTest {
    private val base = "/data/user/0/org.offark.app/files/drive/translate"
    private fun dir(from: String, to: String, lex: Boolean = true) = listOfNotNull(
        "$base/$from-$to/model.$from$to.intgemm.alphas.bin",
        "$base/$from-$to/vocab.$from$to.spm",
        if (lex) "$base/$from-$to/lex.50.50.$from$to.s2t.bin" else null,
    )

    @Test
    fun discoversCompleteDirectionsOnly() {
        val paths = dir("es", "en") + dir("en", "es", lex = false) +
            listOf("$base/fr-en/vocab.fren.spm") + // no model: incomplete
            listOf("$base/en-fr/model.enfr.intgemm.alphas.bin") + // no vocab: incomplete
            listOf("$base/README.txt", "$base/es-en/model.esen.intgemm.alphas.bin.part", "/other/es-en/model.esen.intgemm.alphas.bin")
        val d = MtModels.directions(paths)
        assertEquals(listOf("en-es", "es-en"), d.map { it.key })
        val esEn = d.first { it.key == "es-en" }
        assertEquals("$base/es-en/model.esen.intgemm.alphas.bin", esEn.model)
        assertEquals(esEn.srcVocab, esEn.trgVocab)
        assertEquals("$base/es-en/lex.50.50.esen.s2t.bin", esEn.shortlist)
        assertNull(d.first { it.key == "en-es" }.shortlist, "shortlist is optional")
    }

    @Test
    fun separateVocabulariesAndKitPaths() {
        val d = MtModels.directions(listOf(
            "translate/en-ja/model.enja.intgemm.alphas.bin", "translate/en-ja/srcvocab.enja.spm", "translate/en-ja/trgvocab.enja.spm",
        )).single()
        assertEquals("translate/en-ja/srcvocab.enja.spm", d.srcVocab)
        assertEquals("translate/en-ja/trgvocab.enja.spm", d.trgVocab)
        // Windows separators are accepted (PC builder)
        assertEquals(1, MtModels.directions(listOf("C:\\kit\\OffArk\\translate\\es-en\\model.esen.intgemm.alphas.bin", "C:\\kit\\OffArk\\translate\\es-en\\vocab.esen.spm")).size)
        assertNull(MtModels.split("translations/es-en/model.bin"))
        assertNull(MtModels.split("translate/es-en/sub/model.bin"))
        assertNull(MtModels.split("translate/spanish/model.bin"))
    }

    @Test
    fun routesDirectOrThroughEnglish() {
        val d = MtModels.directions(dir("es", "en") + dir("en", "es") + dir("fr", "en") + dir("en", "fr") + dir("en", "uk"))
        assertEquals(listOf("es-en"), MtModels.route(d, "es", "en")!!.map { it.key })
        assertEquals(listOf("es-en", "en-fr"), MtModels.route(d, "es", "fr")!!.map { it.key })
        assertEquals(listOf("fr-en", "en-uk"), MtModels.route(d, "fr", "uk")!!.map { it.key })
        assertNull(MtModels.route(d, "uk", "es"), "no uk -> en model")
        assertNull(MtModels.route(d, "es", "es"))
        assertNull(MtModels.route(d, "es", "de"))
        assertEquals(listOf("en", "es", "fr", "uk"), MtModels.languages(d))
        assertEquals(listOf("en", "fr", "uk"), MtModels.targets(d, "es"))
        assertEquals(emptyList(), MtModels.targets(d, "uk"))
    }

    @Test
    fun defaultPair() {
        val d = MtModels.directions(dir("es", "en") + dir("en", "es") + dir("en", "fr"))
        assertEquals("es" to "en", MtModels.defaultPair(d, null, "es"))
        assertEquals("en" to "es", MtModels.defaultPair(d, null, "en"))
        assertEquals("es" to "fr", MtModels.defaultPair(d, "es" to "fr", "es"), "last pair kept")
        assertEquals("es" to "en", MtModels.defaultPair(d, "es" to "de", "es"), "last pair gone")
        assertEquals("en" to "es", MtModels.defaultPair(MtModels.directions(dir("en", "es")), null, "de"))
        assertNull(MtModels.defaultPair(emptyList(), "es" to "en", "es"))
    }

    @Test
    fun bergamotConfig() {
        val d = MtModels.directions(dir("es", "en")).single()
        val c = MtModels.config(d)
        assertTrue("models:\n  - \"$base/es-en/model.esen.intgemm.alphas.bin\"\n" in c, c)
        assertTrue("vocabs:\n  - \"$base/es-en/vocab.esen.spm\"\n  - \"$base/es-en/vocab.esen.spm\"\n" in c, c)
        assertTrue("shortlist:\n  - \"$base/es-en/lex.50.50.esen.s2t.bin\"\n  - false\n" in c, c)
        assertTrue("gemm-precision: int8shiftAlphaAll\n" in c)
        assertTrue("beam-size: 1\n" in c)
        val noLex = MtModels.config(d.copy(shortlist = null, model = "C:\\a \"b\"\\model.bin"))
        assertTrue("shortlist" !in noLex)
        assertTrue("  - \"C:\\\\a \\\"b\\\"\\\\model.bin\"\n" in noLex, noLex)
    }

    @Test
    fun kitPairsGroupBothDirections() {
        val items = listOf(
            "translate/es-en/model.esen.intgemm.alphas.bin" to 17140755L, "translate/es-en/lex.50.50.esen.s2t.bin" to 3860888L,
            "translate/es-en/vocab.esen.spm" to 825463L, "translate/en-es/model.enes.intgemm.alphas.bin" to 17140755L,
            "translate/en-es/lex.50.50.enes.s2t.bin" to 3347104L, "translate/en-es/vocab.enes.spm" to 825463L,
            "translate/en-uk/model.enuk.intgemm.alphas.bin" to 31561787L, // vocab missing: not offered
            "zim/x.zim" to 1L,
        )
        val pairs = MtKit.pairs(items)
        assertEquals(1, pairs.size)
        val p = pairs.single()
        assertEquals("es" to "en", p.lang to p.other)
        assertEquals(6, p.paths.size)
        assertEquals(43_140_428L, p.bytes)
        assertEquals("ar" to "en", MtKit.pairKey("en", "ar"))
        assertEquals("es" to "fr", MtKit.pairKey("fr", "es"))
    }
}
