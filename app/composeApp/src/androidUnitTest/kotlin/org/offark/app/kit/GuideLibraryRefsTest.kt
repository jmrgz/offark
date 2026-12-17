package org.offark.app.kit

import java.io.File
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Guides name libraries in their front matter (`usb:` → `zim: <name>`). Only what a pack offers may be
 * named: removed or third-party libraries (ready.gov, Wikivoyage, zimgit-*, Low-tech Magazine…) must not
 * come back. tools/build-content.mjs fails on them; these tests check the guides themselves and that check.
 */
class GuideLibraryRefsTest {
    private val content = File(KitTestSupport.repoRoot, "content")

    private fun usbRefs(file: File): List<Pair<String, String>> {
        val t = file.readText().replace("\r\n", "\n")
        if (!t.startsWith("---\n")) return emptyList()
        val front = t.substring(4, t.indexOf("\n---", 4))
        val block = Regex("^usb:\\n((?:\\s+- .*\\n?)*)", RegexOption.MULTILINE).find(front)?.groupValues?.get(1) ?: return emptyList()
        return Regex("-\\s*([a-z]+):\\s*(\\S+)").findAll(block).map { it.groupValues[1] to it.groupValues[2] }.toList()
    }

    @Test
    fun everyGuideLibraryIsOfferedByAPackInItsLanguage() {
        val problems = mutableListOf<String>()
        var refs = 0
        for (lang in listOf("es", "en", "fr", "pt")) {
            File(content, lang).walkTopDown().filter { it.isFile && it.extension == "md" }.forEach { f ->
                for ((kind, ref) in usbRefs(f)) {
                    refs++
                    if (KitTestSupport.catalog.suggestion(kind, org.offark.app.data.UsbRef(kind, ref).library, lang) == null)
                        problems += "$lang/${f.relativeTo(File(content, lang)).invariantSeparatorsPath}: $kind: $ref"
                }
            }
        }
        assertTrue(refs > 0, "no usb references found")
        assertTrue(problems.isEmpty(), "libraries no pack offers:\n" + problems.joinToString("\n"))
    }

    @Test
    fun buildContentFailsOnALibraryNoPackOffers() {
        val node = KitTestSupport.node() ?: return // no Node: the Gradle build runs the script anyway
        val repo = Files.createTempDirectory("offark-content").toFile()
        try {
            File(repo, "catalog").mkdirs()
            File(KitTestSupport.repoRoot, "catalog/manifest.yaml").copyTo(File(repo, "catalog/manifest.yaml"))
            val guide = File(repo, "content/es/agua/x.md").apply { parentFile.mkdirs() }
            val script = File(KitTestSupport.repoRoot, "tools/build-content.mjs").absolutePath
            fun build(vararg zims: String): Pair<Int, String> {
                guide.writeText("---\nid: agua-x\ncategory: agua\ntitle: X\nusb:\n" + zims.joinToString("") { "  - zim: $it\n" } + "---\n# X\n")
                return KitTestSupport.run(node, script, "--repo", repo.path, "--out", File(repo, "out").path)
            }
            val ok = build("appropedia_en_all_maxi", "wikipedia_es_medicine_maxi")
            assertEquals(0, ok.first, ok.second)
            for (bad in listOf("ready.gov_es_all", "zimgit-water_en", "wikipedia_en_med_typo")) {
                val (code, out) = build(bad)
                assertEquals(1, code, out)
                assertTrue("ERROR" in out && bad in out, out)
            }
        } finally {
            repo.deleteRecursively()
        }
    }
}
