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

class PointQrTest {
    @Test
    fun geoLinksRoundTrip() {
        val uri = org.offark.app.maps.mine.PointShare.geoUri(40.4168, -3.7038, "Fuente (plaza) ñ")
        val p = org.offark.app.maps.mine.PointShare.parseGeo(uri)!!
        kotlin.test.assertEquals(40.4168, p.lat, 1e-6); kotlin.test.assertEquals(-3.7038, p.lon, 1e-6)
        kotlin.test.assertEquals("Fuente  plaza  ñ", p.name)
        kotlin.test.assertEquals(-33.5, org.offark.app.maps.mine.PointShare.parseGeo("geo:-33.5,151.2;u=35")!!.lat)
        kotlin.test.assertEquals(null, org.offark.app.maps.mine.PointShare.parseGeo("geo:95,10"))
        kotlin.test.assertEquals(null, org.offark.app.maps.mine.PointShare.parseGeo("lxm://abc"))
    }
}
