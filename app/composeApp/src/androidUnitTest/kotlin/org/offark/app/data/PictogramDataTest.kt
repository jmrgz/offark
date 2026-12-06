package org.offark.app.data

import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * F24: data/pictogramas.json against the phrase book (same 12 languages), the generated drawables
 * (tools/pictos/build-pictos.mjs) and the size budget.
 */
class PictogramDataTest {
    private fun repoFile(rel: String): File {
        var dir: File? = File("").absoluteFile
        while (dir != null) {
            val f = File(dir, rel)
            if (f.exists()) return f
            dir = dir.parentFile
        }
        error("$rel not found")
    }

    private val board = Pictograms.parse(repoFile("data/pictogramas.json").readText())
    private val book = Phrases.parse(repoFile("data/frases-emergencia.json").readText())
    private val drawables = repoFile("app/composeApp/src/commonMain/composeResources/drawable")

    @Test
    fun everyPictogramHasAllPhraseBookLanguagesAndAKnownCategory() {
        val langs = book.languages.map { it.code }.toSet()
        assertEquals(12, langs.size)
        assertTrue(board.pictograms.size in 50..110, "about 100 pictograms, got ${board.pictograms.size}")
        assertEquals(board.pictograms.size, board.pictograms.map { it.id }.toSet().size, "duplicated id")
        for (p in board.pictograms) {
            assertTrue(p.category in board.categories, "${p.id}: unknown category ${p.category}")
            assertEquals(langs, p.text.keys, "${p.id}: languages")
            assertTrue(p.text.values.all { it.isNotBlank() }, "${p.id}: blank word")
            assertTrue(p.openmoji.matches(Regex("[0-9A-F]{4,5}(-[0-9A-F]{4,5})*")), "${p.id}: OpenMoji hexcode")
        }
        // Only ES and EN are reviewed; every other language says so.
        assertEquals(langs - setOf("es", "en"), board.review.keys)
    }

    @Test
    fun drawablesMatchTheBoardAndFitTheBudget() {
        val files = drawables.listFiles()!!.filter { it.name.startsWith("picto_") }
        assertEquals(board.pictograms.map { "picto_${it.id}.xml" }.toSet(), files.map { it.name }.toSet())
        val total = files.sumOf { it.length() }
        assertTrue(total <= 340 * 1024, "pictograms take ${total / 1024} KB (budget 340 KB)")
        for (f in files) {
            val xml = f.readText()
            assertTrue("<vector" in xml && "CC BY-SA 4.0" in xml, "${f.name}: vector with attribution")
            assertTrue(!xml.contains("android:fillColor=\"none\""), "${f.name}: bad colour")
        }
    }

    @Test
    fun aliasesPointAtRealPhrasePictograms() {
        val phraseIds = book.phrases.mapNotNull { it.pictogram }.toSet()
        for (p in board.pictograms) for (a in p.aliases) assertTrue(a in phraseIds, "${p.id}: alias $a is not used by any phrase")
        // The urgent phrases get a picture.
        for (id in listOf("help", "need_water", "need_food", "need_doctor", "need_medicine", "where_toilet", "danger", "fire", "pain_here")) {
            val ph = book.phrases.first { it.id == id }
            assertTrue(board.forPhrase(ph.pictogram) != null, "phrase $id has no pictogram")
        }
    }
}
