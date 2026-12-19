package org.offark.app.tools

import org.offark.app.tools.algo.WifiSign
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class WifiSignTest {
    private val valid = Regex("^DIRECT-[a-zA-Z0-9]{2}.*")

    @Test fun startsWithTwoLettersKeepsTheNotice() {
        val n = WifiSign.networkName("SOS 2 heridos portal 3")
        assertEquals("DIRECT-SOS 2 heridos portal 3", n)
        assertTrue(valid.matches(n))
        assertEquals("SOS 2 heridos portal 3", WifiSign.shown(n))
    }

    @Test fun otherStartsGetAFiller() {
        assertEquals("DIRECT-Agua aqui!", WifiSign.networkName("¡Agua aquí!"))
        val n = WifiSign.networkName("+ Agua aquí")
        assertEquals("DIRECT-OA + Agua aqui", n)
        assertTrue(valid.matches(n))
        assertEquals("+ Agua aqui", WifiSign.shown(n))
        assertTrue(valid.matches(WifiSign.networkName("1")))
    }

    @Test fun fitsInThirtyTwoBytes() {
        val long = "Necesito médico urgente en el portal número 3, segundo piso"
        val n = WifiSign.networkName(long)
        assertTrue(n.encodeToByteArray().size <= WifiSign.MAX_BYTES, n)
        assertTrue(valid.matches(n))
        assertTrue(WifiSign.left(long) < 0)
        assertEquals(25 - "SOS".length, WifiSign.left("SOS"))
    }

    @Test fun cleansAccentsEmojiAndLines() {
        assertEquals("Nino perdido cana", WifiSign.clean("Niño  perdido\ncaña 😀").trimEnd())
        assertEquals("", WifiSign.networkName("   😀  "))
    }
}
