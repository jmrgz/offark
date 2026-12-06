package org.offark.app.data

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class PhrasesAndCardTest {
    private val json = """
        {"version":1,"languages":[{"code":"es","name":"Español","dir":"ltr"},{"code":"ar","name":"العربية","dir":"rtl"}],
         "categories":{"basic":{"es":"Básico","en":"Basics"},"numbers":{"es":"Números","en":"Numbers"}},
         "phrases":[
           {"id":"help","category":"basic","pictogram":"help","text":{"es":"¡Ayuda!","en":"Help!","ar":"النجدة!"},"review":{"ar":"machine — needs native speaker review"}},
           {"id":"num_7","category":"numbers","digit":"7","text":{"es":"siete","en":"seven"}}
         ]}
    """.trimIndent()

    @Test
    fun parsesPhraseBook() {
        val b = Phrases.parse(json)
        assertEquals(listOf("basic", "numbers"), b.categories.keys.toList())
        assertTrue(b.language("ar")!!.rtl)
        assertFalse(b.language("es")!!.rtl)
        assertEquals("النجدة!", b.phrases[0].textIn("ar"))
        assertEquals("seven", b.phrases[1].textIn("ar")) // falls back to English
        assertTrue(b.needsReview("ar"))
        assertFalse(b.needsReview("es"))
        assertEquals("Números", b.categoryName("numbers", "es"))
        assertEquals("7", b.phrasesIn("numbers").single().digit)
    }

    @Test
    fun buildsMedicalCardFromPlans() {
        val health = StoredPlan(
            updated = 10,
            lists = mapOf("list:name" to listOf(
                mapOf("name" to "Ana", "blood_type" to "A+", "allergies" to "Penicilina", "meds_cold" to "true"),
                mapOf("name" to " ", "meds_cold" to "false"), // empty entry: dropped
            )),
        )
        val contacts = StoredPlan(
            updated = 20,
            values = mapOf("emergency_number" to "112"),
            lists = mapOf("list:name" to listOf(mapOf("name" to "Marta", "relation" to "Hija", "phone" to "600"))),
        )
        val card = MedicalCardData.build(health, contacts)
        assertEquals(1, card.people.size)
        assertEquals("A+", card.people[0].bloodType)
        assertTrue(card.people[0].medsCold)
        assertEquals("600", card.contacts.single().phone)
        assertEquals("112", card.emergencyNumber)
        assertEquals(20L, card.updated)
        assertTrue(MedicalCardData.build(null, null).isEmpty)
    }
}
