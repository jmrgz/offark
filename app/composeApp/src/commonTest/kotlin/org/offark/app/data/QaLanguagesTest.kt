package org.offark.app.data

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** "Pregunta a OffArk" in French and Portuguese: stopwords out, singular/plural and verb forms meet. */
class QaLanguagesTest {
    @Test
    fun frenchQuestionWords() {
        assertEquals(listOf("saign", "jamb"), QaText.terms("Que faire si ça saigne à la jambe ?", "fr"))
        assertEquals(QaText.terms("brûlure", "fr"), QaText.terms("brûlures", "fr"))
        assertEquals(listOf("eau"), QaText.terms("l'eau", "fr"))
        assertTrue(QaText.isStop("vous", "fr"))
    }

    @Test
    fun portugueseQuestionWords() {
        assertEquals(QaText.terms("queimadura", "pt"), QaText.terms("queimaduras", "pt"))
        assertEquals(QaText.terms("sangrar", "pt"), QaText.terms("sangrando", "pt"))
        assertTrue(QaText.isStop("voce", "pt"))
        assertEquals(listOf("deix", "agu", "potavel"), QaText.terms("Como deixar a água potável?", "pt"))
    }

    @Test
    fun spanishIrregularVerbsAndJoinedPronouns() {
        val t = { w: String -> QaText.terms(w, "es") }
        assertEquals(t("hervir"), t("hiervo"))
        assertEquals(t("hervir"), t("hierve"))
        assertEquals(t("cocer"), t("cuece"))
        assertEquals(t("encender"), t("enciendo"))
        assertEquals(t("beber"), t("beberla"))
        assertEquals(t("hervir"), t("hervirlo"))
        // Not verbs with a pronoun
        assertEquals(listOf("fuert"), t("fuerte"))
        assertEquals(listOf("muert"), t("muerte"))
    }
}
