package org.offark.app.share

import org.offark.app.ui.KitLink
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ShareTest {
    @Test
    fun apkFileNameIsSafe() {
        assertEquals("offark-0.1.0.apk", apkFileName("0.1.0"))
        assertEquals("offark-1.2_beta_.apk", apkFileName("1.2 beta/"))
        assertEquals("offark-app.apk", apkFileName(""))
    }

    @Test
    fun wifiQrEscapesSpecialCharacters() {
        assertEquals("WIFI:T:WPA;S:AndroidShare_1234;P:abc123xyz;;", wifiQr("AndroidShare_1234", "abc123xyz"))
        assertEquals("WIFI:T:WPA;S:a\\;b;P:p\\:q\\\\r\\\"s\\,t;;", wifiQr("a;b", "p:q\\r\"s,t"))
        assertEquals("WIFI:T:nopass;S:Open;;", wifiQr("Open", null))
    }

    @Test
    fun pageIsSelfContainedAndLinksTheApk() {
        val html = SharePage.html("offark-0.1.0.apk", 31_400_000, "0.1.0<x>")
        assertTrue("href=\"/d/app\" download=\"offark-0.1.0.apk\"" in html)
        assertTrue("31.4 MB" in html)
        assertTrue("&lt;x&gt;" in html && "0.1.0<x>" !in html)
        // nothing external: no scripts, no remote URLs
        assertFalse("<script" in html)
        assertFalse(Regex("(src|href)=\"?(https?:)?//").containsMatchIn(html))
        assertFalse("112" in html || "911" in html)
    }

    @Test
    fun receiverInstructionsInBothLanguages() {
        assertTrue("Instalar apps desconocidas" in receiverInstructions("es", "offark-1.apk"))
        assertTrue("Install unknown apps" in receiverInstructions("en", "offark-1.apk"))
    }

    @Test
    fun kitDeepLinks() {
        assertEquals(KitLink.Target.KIT, KitLink.parse("tool:kit"))
        assertEquals(KitLink.Target.KIT, KitLink.parse(" TOOL:Kit "))
        assertEquals(KitLink.Target.PREPARE, KitLink.parse("tool:kit?v=preparar"))
        assertEquals(KitLink.Target.PREPARE, KitLink.parse("tool:mikit?x=1&v=prepare"))
        assertEquals(KitLink.Target.SHARE, KitLink.parse("tool:kit?v=compartir"))
        assertEquals(KitLink.Target.KIT, KitLink.parse("tool:kit?v=otra"))
        assertNull(KitLink.parse("tool:brujula"))
        assertNull(KitLink.parse("prepara-tu-kit.md"))
        assertNull(KitLink.parse("tool:kitchen"))
    }
}
