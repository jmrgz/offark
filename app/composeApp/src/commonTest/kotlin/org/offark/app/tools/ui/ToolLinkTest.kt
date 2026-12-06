package org.offark.app.tools.ui

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ToolLinkTest {
    @Test
    fun parsesGuideDeepLinks() {
        assertEquals(ToolId.TIMERS to mapOf("min" to "30"), ToolLink.parse("tool:temporizador?min=30"))
        assertEquals(ToolId.CPR, ToolLink.parse("tool:metronomo")?.first)
        assertEquals(ToolId.COMPASS, ToolLink.parse("tool:brujula")?.first)
        assertEquals(ToolId.FLASHLIGHT, ToolLink.parse("tool:linterna")?.first)
        assertEquals(ToolId.GPS, ToolLink.parse("TOOL:gps")?.first)
        assertEquals(ToolId.CPR, ToolLink.parse("tool:cpr?mode=30:2")?.first)
        assertEquals("AYUDA 2", ToolLink.parse("tool:sos?text=AYUDA%202")?.second?.get("text"))
        assertEquals("Lejía", ToolLink.parse("tool:temporizador?min=30&label=Lej%C3%ADa")?.second?.get("label"))
        assertEquals(ToolId.PHRASES, ToolLink.parse("tool:frases")?.first)
        assertEquals(ToolId.PHRASES, ToolLink.parse("tool:phrases")?.first)
        // F22: "traducir" is the translator now, not the phrase book
        assertEquals(ToolId.TRANSLATE, ToolLink.parse("tool:traducir")?.first)
        assertEquals(ToolId.TRANSLATE, ToolLink.parse("tool:translate")?.first)
        assertEquals("hola", ToolLink.parse("tool:traducir?from=es&to=en&text=hola")?.second?.get("text"))
        assertNull(ToolLink.parse("tool:nope"))
        assertNull(ToolLink.parse("rcp-adulto.md"))
        assertTrue(ToolLink.isTool(" tool:gps"))
    }
}
