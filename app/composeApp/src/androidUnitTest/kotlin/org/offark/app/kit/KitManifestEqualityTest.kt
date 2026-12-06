package org.offark.app.kit

import kotlinx.coroutines.runBlocking
import org.offark.app.data.DriveManifests
import org.offark.app.data.ManifestParse
import java.io.File
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * The phone must write the same OffArk/offark-manifest.json as the PC builder. Builds one fake kit,
 * runs builder/make-manifest.mjs (Node) on one copy and KitRunner.writeManifest on another, and
 * compares the JSON text (only `generated` and `builder` may differ).
 */
class KitManifestEqualityTest {
    private fun fakeKit(root: File) {
        fun put(p: String, bytes: ByteArray) = File(root, p).apply { parentFile.mkdirs(); writeBytes(bytes) }
        fun put(p: String, text: String) = put(p, text.toByteArray())
        for (p in listOf(
            "zim/wikipedia_es_medicine_maxi_2026-10.zim", "zim/wikipedia_es_all_nopic_2026-10.zim", "zim/zimgit-knots_en_2024-08.zim",
            "zims/zimgit-water_en_2024-08.zim", "zim/unknown-thing_2025-01.zim", "apk/kiwix-v3.14.1.apk", "apk/offark-0.1.0.apk",
            "apk/net.osmand-5.5.0.apk", "apk/random.apk", "ai/qwen2.5-1.5b-instruct-q4_k_m.gguf", "ai/google_gemma-3-1b-it-Q4_K_M.gguf",
            "maps/broken.pmtiles", "maps/osmand/Spain_europe_2.obf", "maps/gpx/ruta.gpx", "docs/guia.pdf", "docs/notas.txt",
            "lang/es.json", "translate/es-en/model.esen.intgemm.alphas.bin", "translate/es-en/vocab.esen.spm",
            "translate/en-es/lex.50.50.enes.s2t.bin", "translate/fr-de/model.frde.intgemm.alphas.bin", "translate/notes.txt", "critical/agua.pdf", "otros/Ñandú ü.bin", "a b.txt", "x.zim.part", "y.tmp", ".hidden/x.txt", ".secret",
        )) put(p, "content of $p\n")
        put("docs/big.pdf", ByteArray(21 * 1024 * 1024))
        // Real PMTiles headers (extracts of a synthetic archive): madrid-ciudad, world, a custom zone
        val src = PmtilesExtractTest.syntheticArchive(maxZoom = 6)
        for ((name, bbox) in listOf("madrid-ciudad_2026-11-17" to listOf(-3.80, 40.36, -3.60, 40.50), "mundo-basico_2026-11-17" to null,
            "pueblo_2026-11-17" to listOf(-4.1234567, 40.6, -3.9, 40.75))) {
            val plan = PmtilesExtractPlan.plan(FileRangeSource(src), bbox, 0, 6)
            File(root, "maps/$name.pmtiles").outputStream().use { plan.write(FileRangeSource(src), it, 0) }
        }
    }

    @Test
    fun phoneManifestEqualsPcBuilder() = runBlocking {
        val node = KitTestSupport.node() ?: return@runBlocking println("node not found: manifest equality skipped")
        val tmp = Files.createTempDirectory("kitmf").toFile()
        try {
            val pc = File(tmp, "pc/OffArk").apply { mkdirs() }
            val phone = File(tmp, "phone/OffArk").apply { mkdirs() }
            fakeKit(pc); pc.copyRecursively(phone)
            val (code, log) = KitTestSupport.run(node, File(KitTestSupport.repoRoot, "builder/make-manifest.mjs").absolutePath,
                pc.absolutePath, "--profile", "esencial")
            assertEquals(0, code, log)
            val expected = File(pc, "offark-manifest.json").readText()

            val platform = object : KitPlatform { override val appVersionName = "0.1.0" }
            val runner = KitRunner(KitHttp(), FileKitStorage(phone), KitTestSupport.catalog, platform)
            val result = runner.writeManifest("esencial")
            val actual = File(phone, "offark-manifest.json").readText()
            assertEquals(result.json, actual)

            fun norm(s: String) = s.lines().filterNot { it.trimStart().startsWith("\"generated\"") || it.trimStart().startsWith("\"builder\"") }.joinToString("\n")
            assertEquals(norm(expected), norm(actual))
            assertTrue("\"builder\": \"offark-app 0.1.0\"" in actual)
            // Same warnings as the PC (missing items of the profile, unknown files...)
            val pcWarnings = log.lines().filter { it.trimStart().startsWith("! ") }.map { it.trim().removePrefix("! ") }
            assertEquals(pcWarnings.sorted(), runner.warnings.sorted())
            // Same hash cache format (the next PC run reuses the phone's hashes and vice versa)
            assertEquals(KitManifest.parseHashCache(File(pc, ".offark-hashcache.json").readText()).mapValues { it.value.sha256 },
                KitManifest.parseHashCache(File(phone, ".offark-hashcache.json").readText()).mapValues { it.value.sha256 })
            // And the app reads it
            val parsed = DriveManifests.parse(actual)
            assertTrue(parsed is ManifestParse.Ok && parsed.manifest.items.size == result.itemCount, "$parsed")
            println("manifest equal to the PC builder: ${result.itemCount} items, ${runner.warnings.size} warnings")
        } finally { tmp.deleteRecursively() }
    }

    @Test
    fun jsNumbers() {
        assertEquals("-3.8", JsJson.number(-3.8))
        assertEquals("40", JsJson.number(40.0))
        assertEquals("0.000001", JsJson.number(0.000001))
        assertEquals("-0.0001", JsJson.number(-0.0001))
        assertEquals("-4.123457", JsJson.number(KitManifest.jsRound(-41234567 / 10.0) / 1e6))
    }
}
