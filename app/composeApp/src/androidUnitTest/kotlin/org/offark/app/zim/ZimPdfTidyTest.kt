package org.offark.app.zim

import kotlin.test.Test
import kotlin.test.assertEquals

class ZimPdfTidyTest {
    private fun page(n: Int, vararg blocks: String) = ZimPdfPage(n, blocks.joinToString("\n\n"))

    @Test
    fun runningHeadsAndPageNumbersGo() {
        val pages = (1..6).map { n ->
            page(n, "FM 5-125", "Text of page $n.", if (n % 2 == 0) "$n-2 Knots, Splices and Ladders" else "Knots, Splices and Ladders $n-2")
        }
        assertEquals((1..6).map { "Text of page $it." }, ZimPdfText.tidy(pages).map { it.text })
    }

    @Test
    fun aLoneWordHeadingStays() {
        val pages = (1..6).map { n -> page(n, "NOTE", "Body $n.") }
        assertEquals("NOTE\n\nBody 1.", ZimPdfText.tidy(pages).first().text)
    }

    @Test
    fun wordsSplitByTheScanAreJoined() {
        val t = ZimPdfText.tidy(listOf(page(1, "for pro¬ tecting sore spots, an in¬ stantaneous mender.")))
        assertEquals("for protecting sore spots, an instantaneous mender.", t.single().text)
    }

    @Test
    fun aSentenceCutByAPageEndsInOneParagraph() {
        val t = ZimPdfText.tidy(listOf(page(1, "Use an overhand knot to prevent"), page(2, "the end of a rope from untwisting.", "Next.")))
        assertEquals("Use an overhand knot to prevent the end of a rope from untwisting.", t[0].text)
        assertEquals("Next.", t[1].text)
    }

    @Test
    fun listItemsAndFinishedSentencesStayApart() {
        val t = ZimPdfText.tidy(listOf(page(1, "3-5. First Aid for Chest Wounds", "a. Evaluate the casualty.", "(1) Look.", "Done.", "then more")))
        assertEquals(listOf("3-5. First Aid for Chest Wounds", "a. Evaluate the casualty.", "(1) Look.", "Done.", "then more"), t.single().text.split("\n\n"))
    }
}
