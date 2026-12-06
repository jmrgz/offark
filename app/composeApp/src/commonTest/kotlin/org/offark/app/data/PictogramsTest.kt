package org.offark.app.data

import org.offark.app.tools.ui.pictoColumns
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** F24 pictogram board, F23 phrase search / favourites and F39 text size (pure logic). */
class PictogramsTest {
    private val board = Pictograms.parse(
        """
        {"version":1,"review":{"fr":"machine"},
         "categories":{"basic":{"es":"Básico","en":"Basics"},"health":{"es":"Salud","en":"Health"}},
         "unknown_field": true,
         "pictograms":[
          {"id":"danger","category":"basic","openmoji":"26A0","aliases":["danger"],"text":{"es":"¡Peligro!","en":"Danger!","zh":"危险！"}},
          {"id":"pain","category":"health","openmoji":"1F915","aliases":["pain"],"text":{"es":"Dolor","en":"Pain","zh":"疼"}},
          {"id":"belly","category":"health","openmoji":"E313","aliases":["body-belly"],"text":{"es":"Barriga","en":"Belly","zh":"肚子"}},
          {"id":"where","category":"basic","openmoji":"2753","text":{"es":"¿Dónde?","en":"Where?"}}
         ]}
        """.trimIndent()
    )

    @Test
    fun parsesBoard() {
        assertEquals(4, board.pictograms.size)
        assertEquals("Salud", board.categoryName("health", "es"))
        assertEquals(listOf("pain", "belly"), board.inCategory("health").map { it.id })
        assertTrue(board.needsReview("fr"))
        assertTrue(!board.needsReview("es"))
        // Missing language falls back to English.
        assertEquals("Where?", board.byId("where")!!.textIn("sw"))
    }

    @Test
    fun phrasePictogramsResolveByIdOrAlias() {
        assertEquals("pain", board.forPhrase("pain")?.id)
        assertEquals("belly", board.forPhrase("body-belly")?.id)
        assertNull(board.forPhrase("nothing"))
        assertNull(board.forPhrase(null))
    }

    @Test
    fun sentenceJoinsWordsAndKeepsOnlyTheLastPunctuation() {
        assertEquals("", board.sentence(emptyList(), "es"))
        assertEquals("¡Peligro!", board.sentence(listOf("danger"), "es"))
        assertEquals("Dolor Barriga", board.sentence(listOf("pain", "belly"), "es"))
        assertEquals("Peligro ¿Dónde?", board.sentence(listOf("danger", "where"), "es"))
        assertEquals("Danger Pain", board.sentence(listOf("danger", "pain"), "en"))
        // Chinese: no spaces between words.
        assertEquals("疼肚子", board.sentence(listOf("pain", "belly"), "zh"))
        assertEquals("Pain", board.sentence(listOf("pain", "missing"), "en"))
    }

    @Test
    fun sentenceLayoutUsesTheSpaceWell() {
        assertEquals(1, pictoColumns(1, 360f, 500f, 30f))
        // Portrait, two pictures: side by side would be 180 wide; stacked is limited by height (500-60)/2=220 -> stacked.
        assertEquals(1, pictoColumns(2, 360f, 500f, 30f))
        // Landscape: side by side.
        assertEquals(2, pictoColumns(2, 700f, 300f, 30f))
        assertEquals(2, pictoColumns(6, 360f, 500f, 30f))
    }

    private val book = Phrases.parse(
        """
        {"languages":[{"code":"es"},{"code":"en"},{"code":"fr"}],
         "categories":{"basic":{"es":"Básico","en":"Basics"}},
         "phrases":[
          {"id":"need_water","category":"basic","text":{"es":"Necesito agua","en":"I need water","fr":"J'ai besoin d'eau"}},
          {"id":"need_doctor","category":"basic","text":{"es":"Necesito un médico","en":"I need a doctor","fr":"J'ai besoin d'un médecin"}},
          {"id":"where_hospital","category":"basic","text":{"es":"¿Dónde está el hospital?","en":"Where is the hospital?"}}
         ]}
        """.trimIndent()
    )

    @Test
    fun phraseSearchIgnoresCaseAndAccentsAndNeedsEveryWord() {
        assertEquals(emptyList(), book.search("  ", listOf("es")))
        assertEquals(listOf("need_doctor"), book.search("MEDICO", listOf("es")).map { it.id })
        assertEquals(listOf("need_water", "need_doctor"), book.search("necesito", listOf("es")).map { it.id })
        assertEquals(listOf("need_doctor"), book.search("necesito médico", listOf("es")).map { it.id })
        // Searches every given language (mine, theirs, English).
        assertEquals(listOf("where_hospital"), book.search("hospital?", listOf("fr", "en")).map { it.id })
        assertEquals(listOf("need_doctor"), book.search("medecin", listOf("es", "fr")).map { it.id })
        assertEquals(emptyList(), book.search("zzz", listOf("es", "en")))
    }

    @Test
    fun favouritesEncodeInOrderWithoutDuplicates() {
        assertEquals(emptyList(), Phrases.decodeFavs(null))
        assertEquals(listOf("a", "b"), Phrases.decodeFavs(" a, b ,a,,"))
        assertNull(Phrases.encodeFavs(emptyList()))
        assertEquals("help,need_water", Phrases.encodeFavs(listOf("help", "need_water")))
    }

    @Test
    fun textScaleAcceptsOnlyTheOfferedSizes() {
        assertEquals(1f, parseTextScale(null))
        assertEquals(1f, parseTextScale("abc"))
        assertEquals(1.25f, parseTextScale("1.25"))
        assertEquals(1.5f, parseTextScale("1.5"))
        assertEquals(1f, parseTextScale("3.0"))
    }
}
