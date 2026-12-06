package org.offark.app.ui

import org.offark.app.kit.KitTestSupport
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Settings → Licences gives the full text of every licence NOTICE names. */
class BundledLicensesTest {
    private val dir = File(KitTestSupport.moduleDir, "src/commonMain/composeResources/" + BundledLicenses.DIR)

    @Test
    fun everyListedTextIsBundledAndEveryBundledTextIsListed() {
        val files = dir.listFiles()!!.filter { it.isFile }.map { it.name }.toSet()
        assertEquals(files, BundledLicenses.all.map { it.file }.toSet())
        for (l in BundledLicenses.all) {
            val t = File(dir, l.file).readText()
            assertTrue(t.length > 500, "${l.file} looks like a stub")
            assertTrue("<year>" !in t && "<owner>" !in t && "<copyright holders>" !in t, "${l.file} has a template placeholder")
        }
    }

    @Test
    fun everyLicenceInNoticeHasItsText() {
        val notice = File(KitTestSupport.repoRoot, "NOTICE").readText().replace(Regex("\\s+"), " ")
        val names = BundledLicenses.all.joinToString(" ") { it.name + " " + File(dir, it.file).readText() }
        for (licence in listOf(
            "Apache License 2.0", "MIT License", "BSD 2-Clause", "BSD 3-Clause", "0BSD", "zlib License", "ISC License",
            "Mozilla Public License 2.0", "Open Font License 1.1", "CC BY-SA 4.0", "Open Database License",
        )) {
            assertTrue(licence in notice, "NOTICE no longer names $licence: update this test")
            assertTrue(names.contains(licence, ignoreCase = true), "no bundled text for $licence")
        }
        // Full legal codes, not just a link.
        assertTrue("Creative Commons Corporation" in File(dir, "OpenMoji-CC-BY-SA-4.0.txt").readText())
        assertTrue("Open Data Commons Open Database License" in File(dir, "ODbL-1.0.txt").readText())
    }
}
