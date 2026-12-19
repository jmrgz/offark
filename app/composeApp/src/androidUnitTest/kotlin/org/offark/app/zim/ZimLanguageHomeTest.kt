package org.offark.app.zim

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class ZimLanguageHomeTest {
    private val plants = setOf("index.html", "es/index.html", "en/index.html", "fr/index.html", "pt/index.html")

    @Test
    fun opensAtTheReadersLanguage() {
        assertEquals("pt/index.html", ZimLanguageHome.pick("pt") { it in plants })
        assertEquals("es/index.html", ZimLanguageHome.pick("es") { it in plants })
    }

    @Test
    fun fallsBackToEnglish() {
        assertEquals("en/index.html", ZimLanguageHome.pick("uk") { it in plants })
    }

    @Test
    fun aLibraryWithoutPagesPerLanguageKeepsItsHome() {
        assertNull(ZimLanguageHome.pick("es") { it == "home.html" })
    }
}
