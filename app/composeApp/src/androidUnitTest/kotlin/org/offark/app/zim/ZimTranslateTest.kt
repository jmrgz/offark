package org.offark.app.zim

import kotlinx.coroutines.runBlocking
import org.offark.app.translate.TranslateOutcome
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ZimTranslateTest {
    private val labels = ZimTranslate.Labels("Traducción automática.", "Ver original", "Lo que sigue no está traducido.", "Traducir lo que sigue")

    @Test fun blocksAreInnermostTextWithLetters() {
        val html = "<html><head><title>T</title></head><body><h1>Raising <i>hens</i></h1>" +
            "<ul><li>Feed &amp; water<sup>[1]</sup></li><li>Shelter<ul><li>Roof</li></ul></li></ul>" +
            "<p>  12  </p><table><tr><td>Eggs per day</td></tr></table><script>var p='<p>no</p>'</script></body></html>"
        assertEquals(listOf("Raising hens", "Feed & water", "Roof", "Eggs per day"), ZimTranslate.blocksOfForTest(html))
    }

    @Test fun translatesInBatchesAndRendersWithNoticeAndMoreLink() = runBlocking {
        val body = (1..45).joinToString("") { "<p class=\"x\">Line $it</p>" }
        val html = "<html><body>$body</body></html>"
        val fake: suspend (String) -> TranslateOutcome = { TranslateOutcome.Done("Línea " + it.removePrefix("Line "), 1, false) }
        val seen = mutableListOf<Pair<Int, Int>>()
        assertNull(ZimTranslate.rendered("b", "A/x", "es", labels))
        assertNull(ZimTranslate.translateNext("b", "A/x", html, "en", "es", fake) { d, t -> seen += d to t })
        assertEquals(40 to 40, seen.last())
        assertEquals(5, ZimTranslate.remaining("b", "A/x", "es"))
        val first = assertNotNull(ZimTranslate.rendered("b", "A/x", "es", labels))
        assertTrue("Traducción automática." in first && "href=\"?\"" in first)
        assertTrue("<p class=\"x\">Línea 40</p>" in first && ZimTranslate.AT !in first)
        // The untranslated rest stays original, after the "translate what follows" box
        val box = first.indexOf("offark-tr-more")
        assertTrue(box > first.indexOf("Línea 40") && box < first.indexOf("<p class=\"x\">Line 41</p>"))
        assertNull(ZimTranslate.translateNext("b", "A/x", html, "en", "es", fake) { _, _ -> })
        val all = assertNotNull(ZimTranslate.rendered("b", "A/x", "es", labels))
        assertTrue("Línea 45" in all && "offark-tr-more" !in all && "Line " !in all)
        assertTrue(all.indexOf(ZimTranslate.AT) in all.indexOf("Línea 40") until all.indexOf("Línea 41"))
        assertEquals(0, ZimTranslate.remaining("b", "A/x", "es"))
    }

    @Test fun failureStopsAndKeepsWhatWasDone() = runBlocking {
        val html = "<body><p>One</p><p>Two</p></body>"
        var n = 0
        val r = ZimTranslate.translateNext("b", "A/y", html, "en", "es", { if (n++ == 0) TranslateOutcome.Done("Uno", 1, false) else TranslateOutcome.NotInstalled }) { _, _ -> }
        assertEquals(TranslateOutcome.NotInstalled, r)
        assertTrue("<p>Uno</p>" in assertNotNull(ZimTranslate.rendered("b", "A/y", "es", labels)))
    }

    @Test fun longBlocksAreCutBetweenSentences() {
        val s = "This is a sentence about hens. ".repeat(120)
        val parts = ZimTranslate.chunks(s)
        assertTrue(parts.size > 1 && parts.all { it.length <= 1900 && it.endsWith(".") })
        assertEquals(s.trim().replace(" ", ""), parts.joinToString("").replace(" ", ""))
    }

    @Test fun ourLinksStayAndHeadingsAreSoftened() {
        val html = "<body><h1>Practical Poultry Raising</h1><p><a id=\"offark-pdf-pages\" href=\"?offark-pages\">See pages</a></p><p>FEED AND WATER</p><p>Hens need water.</p></body>"
        assertEquals(listOf("Practical Poultry Raising", "FEED AND WATER", "Hens need water."), ZimTranslate.blocksOfForTest(html))
        assertEquals("Practical poultry raising", ZimTranslate.softCase("Practical Poultry Raising"))
        assertEquals("Feed and water", ZimTranslate.softCase("FEED AND WATER"))
        assertEquals("Hens need water.", ZimTranslate.softCase("Hens need water."))
    }

    @Test fun webAddressesKeepTheirOriginalName() {
        assertEquals("1 Ready.gov", ZimTranslate.keepDomains("1 Ready.gov", "1 Listo.gov"))
        assertEquals("Ve a Ready.gov o a fema.gov.", ZimTranslate.keepDomains("Go to Ready.gov or fema.gov.", "Ve a Listo.gov o a fema.gov."))
        // Not the same number of addresses: left as the translator wrote it
        assertEquals("Listo.gov y Listo.gov", ZimTranslate.keepDomains("Ready.gov", "Listo.gov y Listo.gov"))
        assertEquals("Todo estado de EE.UU. está en riesgo.", ZimTranslate.keepDomains("Every U.S. state is at risk.", "Todo estado de EE.UU. está en riesgo."))
    }

    @Test fun libraryLanguages() {
        assertEquals("en", ZimTranslate.langOf("eng"))
        assertEquals("es", ZimTranslate.langOf("spa,eng"))
        assertNull(ZimTranslate.langOf("mul"))
    }
}
