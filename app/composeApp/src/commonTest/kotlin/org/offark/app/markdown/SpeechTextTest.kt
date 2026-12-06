package org.offark.app.markdown

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class SpeechTextTest {
    @Test
    fun stripsMarkdownAndEmoji() {
        assertEquals("Llama al 112 y sigue la guía RCP.", SpeechText.plain("**Llama** al *112* y sigue la guía [RCP](rcp-adulto.md)."))
        assertEquals("No hagas", SpeechText.plain("⚠️ No hagas"))
        assertEquals("Salud de la familia", SpeechText.plain("🩺 Salud de la familia"))
        assertEquals("snake_case stays", SpeechText.plain("snake_case stays"))
        assertEquals("code and strike", SpeechText.plain("`code` and ~~strike~~"))
        assertEquals("", SpeechText.plain("![diagrama](../_assets/x.svg)"))
    }

    @Test
    fun chunksBlocksSkippingCode() {
        val md = """
            # 🩺 Título

            Primer párrafo con **negrita**.

            - Uno
            - [ ] Dos

            | Qué | Cuánto |
            |---|---|
            | Agua | 3 L |

            ```calculator
            {"x": 1}
            ```
        """.trimIndent()
        val chunks = SpeechText.chunks(MarkdownParser.parse(md))
        assertEquals(listOf("Título.", "Primer párrafo con negrita.", "Uno.", "Dos.", "Agua, Cuánto: 3 L."), chunks)
        assertFalse(chunks.any { it.contains("*") || it.contains("#") || it.contains("{") })
    }

    @Test
    fun splitsLongParagraphs() {
        val long = (1..80).joinToString(" ") { "Frase número $it." }
        val chunks = SpeechText.chunks(listOf(MdBlock.Paragraph(long)))
        assertTrue(chunks.size > 1)
        assertTrue(chunks.all { it.length <= 600 })
        assertEquals(long, chunks.joinToString(" "))
    }
}
