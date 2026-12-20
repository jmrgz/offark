package org.offark.app.data

import kotlin.test.Test
import kotlin.test.assertTrue

class ErrorReportsTest {
    @Test
    fun theMailLinkIsEncodedAndCarriesTheGuide() {
        val body = ErrorReports.body(listOf(ErrorReport("pa-rcp", "RCP & DEA", "es", "Son 30:2, no 15:2 ñ", 0)), "0.1.6") { "hoy" }
        assertTrue("[pa-rcp, es]" in body && "Son 30:2" in body && "OffArk 0.1.6" in body)
        val link = ErrorReports.mailto("Errores en guías", body)
        assertTrue(link.startsWith("mailto:" + ErrorReports.ADDRESS + "?subject=Errores%20en%20gu%C3%ADas&body="))
        assertTrue(" " !in link && "&" !in link.substringAfter("&body=") && "%C3%B1" in link)
    }
}
