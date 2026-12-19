package org.offark.app.ui

import kotlin.test.Test
import kotlin.test.assertEquals

class PacksTitlesTest {
    @Test
    fun aBundleDropsTheWordsItsTitleAlreadySays() {
        assertEquals("Europa", shortTitle("Plantas y setas peligrosas · Europa"))
        assertEquals("Australia y Nueva Zelanda", shortTitle("Plantas y setas peligrosas · Australia y Nueva Zelanda"))
        assertEquals("Árabe ↔ inglés", shortTitle("Traductor árabe ↔ inglés"))
        assertEquals("Spanish ↔ English", shortTitle("Spanish ↔ English translator"))
        assertEquals("Français ↔ anglais", shortTitle("Traducteur français ↔ anglais"))
        assertEquals("Português ↔ inglês", shortTitle("Tradutor português ↔ inglês"))
    }

    @Test
    fun aTitleWithNothingElseIsKept() {
        assertEquals("Traductor", shortTitle("Traductor"))
        assertEquals("Wikipedia", shortTitle("Wikipedia"))
    }
}
