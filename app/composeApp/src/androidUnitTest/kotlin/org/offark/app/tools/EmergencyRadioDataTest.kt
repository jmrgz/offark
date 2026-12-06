package org.offark.app.tools

import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** F42: the real data/emergency-radio.json parses and every row is usable by the Radio tool. */
class EmergencyRadioDataTest {
    private fun repoFile(rel: String): File {
        var dir: File? = File("").absoluteFile
        while (dir != null) {
            val f = File(dir, rel)
            if (f.exists()) return f
            dir = dir.parentFile
        }
        error("$rel not found")
    }

    private val data = RadioRules.parse(repoFile("data/emergency-radio.json").readText())

    @Test
    fun everyCountryIsComplete() {
        assertTrue(data.countries.size >= 34, "countries: ${data.countries.size}")
        val codes = data.countries.map { it.iso2 }
        assertEquals(codes.size, codes.toSet().size, "duplicated iso2")
        for (c in data.countries) {
            assertTrue(c.iso2.length == 2 && c.iso2 == c.iso2.uppercase(), c.iso2)
            assertTrue(c.nameEs != c.iso2 && c.nameEn != c.iso2, "${c.iso2}: names")
            assertTrue(!c.broadcaster.isNullOrBlank(), "${c.iso2}: broadcaster")
            for (lang in listOf("es", "en")) assertTrue(!c.role(lang).isNullOrBlank(), "${c.iso2}: role $lang")
            assertTrue(!c.source.isNullOrBlank() && c.source!!.startsWith("http"), "${c.iso2}: source")
            assertTrue(c.checked?.matches(Regex("""\d{4}-\d{2}-\d{2}""")) == true, "${c.iso2}: checked")
            // Both languages are filled in where the English has text
            if (c.role != null) assertTrue(c.roleEs != null, "${c.iso2}: emergency_role_es")
            if (c.notes != null) assertTrue(c.notesEs != null, "${c.iso2}: notes_es")
            if (c.other != null) assertTrue(c.otherEs != null, "${c.iso2}: other_es")
            if (c.fm != null) assertTrue(c.fmEn != null, "${c.iso2}: fm_en")
            c.unverified?.forEach { assertTrue(it in setOf("broadcaster", "role", "fm", "mw", "lw", "sw"), "${c.iso2}: $it") }
            if (c.unverified != null) assertTrue(c.uncertain, "${c.iso2}: unverified items but not uncertain")
            // Frequencies inside their band
            c.mwKhz?.forEach { assertTrue(it in 520.0..1710.0, "${c.iso2}: MW $it") }
            c.lwKhz?.forEach { assertTrue(it in 148.0..284.0, "${c.iso2}: LW $it") }
            c.swKhz?.forEach { assertTrue(it in 2300.0..26100.0, "${c.iso2}: SW $it") }
        }
    }

    @Test
    fun everyCountryHasACentreForTheOfflineGuess() {
        for (c in data.countries) assertTrue(c.iso2 in Countries.CENTROIDS, "${c.iso2}: no centroid")
    }
}
