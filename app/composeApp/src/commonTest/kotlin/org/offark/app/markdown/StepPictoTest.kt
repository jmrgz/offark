package org.offark.app.markdown

import org.offark.app.data.Pictograms
import org.offark.app.data.StepPictoMatcher
import org.offark.app.data.stepMatcher
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** F39 "Lectura fácil": `<!-- picto: id -->` markers and the keyword -> pictogram rules. */
class StepPictoTest {
    private val board = Pictograms.parse(
        """
        {"version":1,
         "guide_steps":{
           "negations":{"es":["no","sin","nunca"],"en":["no","not","don't","never"]},
           "skip":{"es":["más información"],"en":["more in my kit"]},
           "ignore":{"es":["boca arriba","de pie"],"en":["face up","on foot"]},
           "keywords":{
             "bleeding":{"es":["sangr*","hemorragia"],"en":["bleed*","blood"]},
             "hand":{"es":["mano","manos"],"en":["hand","hands"]},
             "water":{"es":["agua","bebe"],"en":["water","drink"]},
             "baby":{"es":["bebé"],"en":["baby"]},
             "mouth":{"es":["boca"],"en":["mouth"]},
             "foot":{"es":["pie"],"en":["foot"]},
             "hospital":{"es":["centro sanitario"],"en":["health centre"]},
             "doctor":{"es":["sanitario"],"en":["health worker"]},
             "ghost":{"es":["fantasma"],"en":["ghost"]}
           }},
         "pictograms":[
          {"id":"bleeding","category":"health"},{"id":"hand","category":"body"},{"id":"water","category":"needs"},
          {"id":"baby","category":"people"},{"id":"mouth","category":"body"},{"id":"foot","category":"body"},
          {"id":"hospital","category":"health"},{"id":"doctor","category":"health"}
         ]}
        """.trimIndent()
    )
    private val es = board.stepMatcher("es")
    private val en = board.stepMatcher("en")

    @Test
    fun markerInAListItemBecomesItsPictogramAndDisappearsFromTheText() {
        val blocks = MarkdownParser.parse(
            """
            1. **Aprieta fuerte** sobre la herida. <!-- picto: bleeding -->
            2. Anota la hora <!--picto:NONE--> en la piel.
            3. Sin marcador.
               <!-- un comentario normal -->
            """.trimIndent()
        )
        val items = (blocks.single() as MdBlock.ListBlock).items
        assertEquals("**Aprieta fuerte** sobre la herida.", items[0].text)
        assertEquals("bleeding", items[0].picto)
        assertEquals("Anota la hora en la piel.", items[1].text)
        assertEquals(StepPicto.NONE, items[1].picto)
        assertEquals("Sin marcador.", items[2].text)
        assertNull(items[2].picto)
    }

    @Test
    fun markerInParagraphsHeadingsAndTables() {
        val blocks = MarkdownParser.parse(
            """
            # Título <!-- picto: water -->

            Bebe agua a menudo, <!-- picto: water -->
            aunque no tengas sed.

            <!-- picto: hand -->

            | A | B <!-- picto: hand --> |
            |---|---|
            | 1 | 2 <!-- picto: hand --> |

            > Cita con marcador. <!-- picto: baby -->
            """.trimIndent()
        )
        assertEquals("Título", (blocks[0] as MdBlock.Heading).text)
        val p = blocks[1] as MdBlock.Paragraph
        assertEquals("Bebe agua a menudo, aunque no tengas sed.", p.text)
        assertEquals("water", p.picto)
        // A marker alone is not an empty paragraph.
        val table = blocks[2] as MdBlock.Table
        assertEquals(listOf("A", "B"), table.header)
        assertEquals(listOf("1", "2"), table.rows.single())
        val quote = blocks[3] as MdBlock.Quote
        assertEquals("baby", (quote.blocks.single() as MdBlock.Paragraph).picto)
        assertEquals(4, blocks.size)
    }

    @Test
    fun explicitIdsAreListedInOrder() {
        assertEquals(
            listOf("bleeding", "none", "hand"),
            StepPicto.explicitIds("a <!-- picto: bleeding --> b <!-- picto: none -->\n- c <!--picto: Hand-->"),
        )
        assertEquals("texto", StepPicto.strip("texto"))
    }

    @Test
    fun keywordsPickThePictogram() {
        assertEquals("bleeding", es.match("Si sigue sangrando, pon un segundo torniquete."))
        assertEquals("hand", es.match("Aprieta fuerte con la mano sobre la herida que sangra"))
        assertEquals("bleeding", en.match("Press on the wound until the bleeding stops"))
        // Accents matter: "bebé" (baby) is not "bebe" (drinks).
        assertEquals("baby", es.match("Coloca al bebé sobre tu antebrazo"))
        assertEquals("water", es.match("Que bebe sorbos a menudo"))
        // Nothing clear: no pictogram.
        assertNull(es.match("Asegúrate de que la zona es segura."))
        assertNull(en.match(""))
    }

    @Test
    fun earliestKeywordWinsAndLongerPhrasesBeatShorterOnes() {
        assertEquals("water", es.match("Agua y luego la mano"))
        assertEquals("hand", es.match("La mano y luego el agua"))
        // "centro sanitario" (hospital) starts before "sanitario" (doctor).
        assertEquals("hospital", es.match("Llévale a un centro sanitario"))
        assertEquals("doctor", es.match("Que le vea un sanitario"))
    }

    @Test
    fun negationsIgnoredPhrasesAndSkipNeverMislead() {
        // A "don't" step never shows the thing it forbids.
        assertNull(es.match("No uses agua helada"))
        assertNull(en.match("Don't give anything to drink"))
        assertNull(en.match("Never leave a baby alone"))
        // Words right after a negation inside a step are skipped too.
        assertNull(es.match("Hazlo sin agua"))
        assertEquals("hand", es.match("Hazlo sin agua ni nada, con la mano"))
        // Fixed phrases that are not about the body part.
        assertNull(es.match("Ponle boca arriba"))
        assertNull(es.match("Mantente de pie"))
        assertNull(en.match("Lay them face up"))
        assertEquals("mouth", es.match("Mira dentro de la boca"))
        // "More in My kit" lines get nothing.
        assertNull(es.match("Más información en Mi kit: Agua y ready.gov"))
        assertNull(en.match("More in My kit: Water"))
    }

    @Test
    fun explicitMarkerWinsAndUnknownIdsShowNothing() {
        assertEquals("hand", es.forStep("Anota la hora", "hand"))
        assertNull(es.forStep("Bebe agua", StepPicto.NONE))
        assertNull(es.forStep("Bebe agua", "no_such_picto"))
        assertEquals("water", es.forStep("**Bebe** [agua](x.md)", null))
        assertNull(es.forStep("Bebe agua", null, auto = false))
        assertEquals("hand", es.forStep("Bebe agua", "hand", auto = false))
        // Keywords for a pictogram that does not exist are never used.
        assertNull(es.match("Un fantasma"))
    }

    @Test
    fun dontSectionsGetNoAutomaticPictograms() {
        assertTrue(es.isDontHeading("⚠️ No"))
        assertTrue(es.isDontHeading("⚠️ Nunca"))
        assertTrue(en.isDontHeading("⚠️ Don't"))
        assertTrue(en.isDontHeading("### ⚠️ With snakes, DON'T"))
        assertTrue(es.isDontHeading("No"))
        assertFalse(es.isDontHeading("4. No pares hasta que"))
        assertFalse(es.isDontHeading("⚠️ Peligro"))
        assertFalse(es.isDontHeading("1. Aprieta"))

        val blocks = MarkdownParser.parse(
            """
            ## 1. Aprieta
            - Con la mano.
            ## ⚠️ No
            - Agua helada.
            ### Detalle
            - Más agua.
            ## Después
            - Bebe agua.
            """.trimIndent()
        )
        assertEquals(listOf(true, true, false, false, false, false, true, true), es.autoAllowed(blocks).toList())
    }

    @Test
    fun tokensKeepApostrophesAndStars() {
        assertEquals(listOf("don't", "stop", "now"), StepPictoMatcher.tokens("Don’t STOP — now!"))
        assertEquals(listOf("sangr*"), StepPictoMatcher.tokens("sangr*"))
        assertEquals(listOf("5", "7", "cm"), StepPictoMatcher.tokens("5–7 cm"))
        assertEquals(listOf("no", "", "agua", "", "luego"), StepPictoMatcher.tokens("No, agua — luego.", clauses = true))
        assertEquals(listOf("a", "", "b"), StepPictoMatcher.tokens("a - b", clauses = true))
    }

    @Test
    fun aNegationCoversTheRestOfItsClause() {
        // Mid-step negations: everything up to the end of the clause is skipped, however far.
        assertNull(es.match("Tápale y no le des absolutamente nada de agua"))
        assertNull(en.match("Keep them still and do not give them anything at all to drink"))
        assertNull(en.match("Lay them down, never give water"))
        // ...but only up to the clause break.
        assertEquals("hand", en.match("Do not wait: press with your hand"))
        assertEquals("water", es.match("Si no respira bien; dale agua"))
    }

    @Test
    fun mentionsTellsWhenAPictogramOnlyAppearsNegated() {
        assertEquals(StepPictoMatcher.Mention.ONLY_NEGATED, es.mentions("No le des agua", "water"))
        assertEquals(StepPictoMatcher.Mention.ONLY_NEGATED, en.mentions("Never give a drink to an unconscious person", "water"))
        assertEquals(StepPictoMatcher.Mention.FREE, es.mentions("Sin grifo: agua embotellada", "water"))
        assertEquals(StepPictoMatcher.Mention.NONE, es.mentions("Comprime el pecho", "water"))
    }

    @Test
    fun frenchAndPortugueseSplitWordsAtTheApostrophe() {
        val b = Pictograms.parse(
            """
            {"version":1,
             "guide_steps":{
               "negations":{"fr":["ne","pas"],"pt":["não","sem"]},
               "keywords":{"water":{"fr":["eau","boire"],"pt":["água","beber"]},"hand":{"fr":["main"],"pt":["mão"]}}},
             "pictograms":[{"id":"water","category":"needs"},{"id":"hand","category":"body"}]}
            """.trimIndent()
        )
        val fr = b.stepMatcher("fr")
        val pt = b.stepMatcher("pt")
        assertEquals(listOf("l", "eau", "d", "abord"), StepPictoMatcher.tokens("L'eau d’abord", elision = true))
        assertEquals(listOf("don't"), StepPictoMatcher.tokens("Don’t"))
        assertEquals("water", fr.match("Donnez de l'eau à petites gorgées"))
        assertNull(fr.match("N'utilisez pas d'eau chaude")) // "eau" comes after "pas"
        assertEquals("hand", fr.match("Lavez-vous la main, puis ne buvez pas l'eau du robinet"))
        assertEquals(StepPictoMatcher.Mention.ONLY_NEGATED, fr.mentions("Couvrez-la et ne lui donnez pas d'eau", "water"))
        assertNull(pt.match("Não dê água"))
        assertEquals("water", pt.match("Beba água aos poucos"))
        assertTrue(fr.isDontHeading("⚠️ À ne pas faire"))
        assertTrue(pt.isDontHeading("⚠️ Não faça"))
    }
}
