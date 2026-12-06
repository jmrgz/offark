package org.offark.app.llm

import org.offark.app.kit.KitTestSupport
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * "Respuesta con IA" (F19): the real catalogue and the native libraries of the AI engine (in every build).
 * The engine itself can only run on an arm64 phone (docs/ia/DISENO_IA.md, "Probar en el móvil").
 */
class LlmPackagingTest {
    private val catalog = KitTestSupport.catalog
    private val specs = LlmModels.fromCatalog(catalog)

    @Test
    fun catalogueModelsAndLicences() {
        val ids = specs.map { it.id }
        assertTrue(listOf("qwen25_0_5b", "qwen25_1_5b", "qwen3_4b_2507", "phi4_mini").all { it in ids }, "the free-licence models carry ram_gb: $ids")
        for (s in specs) {
            val item = catalog.item(s.id)!!
            assertTrue(!item.sha256.isNullOrEmpty() && item.revision != null && item.bytes != null, "${s.id}: pinned download")
            if (s.permissive) continue
            // Restrictive licences (Gemma terms, Llama community licence): flagged, never in a ready-made profile.
            assertTrue(item.profiles.isEmpty() && item.optional, "${s.id}: restrictive licence must not be in a profile")
            assertFalse(item.licenseNote.isNullOrBlank(), "${s.id}: license_note explains the restriction")
        }
        assertEquals(setOf("gemma3_1b", "llama32_3b"), specs.filterNot { it.permissive }.map { it.id }.toSet())
        // What a 3, 4, 6 and 8 GB phone is told to get (Android reports ~90 % of the marketed RAM): the AI pack's
        // tiers only, never Phi-4 mini (free, but weak outside English).
        assertEquals("qwen25_0_5b", LlmModels.recommend(specs, 2_760)?.id)
        assertEquals("qwen25_1_5b", LlmModels.recommend(specs, 3_650)?.id)
        assertEquals("qwen25_1_5b", LlmModels.recommend(specs, 5_600)?.id)
        assertEquals("qwen3_4b_2507", LlmModels.recommend(specs, 7_400)?.id)
        assertEquals(null, LlmModels.recommend(specs, 1_800))
        assertEquals(listOf("basica", "media", "avanzada"), specs.mapNotNull { it.tier })
        // "Pregunta a OffArk" uses the biggest installed model that fits the phone, whichever tiers are there
        val installed = specs.filter { it.tier != null }.map { InstalledModel("/m/${it.id}.gguf", it) }
        assertEquals("qwen3_4b_2507", LlmModels.choose(installed, 7_400)?.spec?.id)
        assertEquals("qwen25_1_5b", LlmModels.choose(installed, 3_650)?.spec?.id)
        assertEquals("qwen25_0_5b", LlmModels.choose(installed.take(1), 7_400)?.spec?.id)
        assertEquals("qwen25_1_5b", LlmModels.pick(installed, 7_400, availRamMb = 700).first?.spec?.id, "too little free RAM for the 4B now")
        // Every catalogue GGUF file name is recognised by its own `match`.
        for (s in specs) {
            val file = catalog.item(s.id)!!.file!!
            assertEquals(s.id, LlmModels.identify(file, 1, specs)?.id, file)
        }
    }

    private val module = KitTestSupport.moduleDir
    private val iaLibs = File(module, "src/androidMain/jniLibs/arm64-v8a")

    @Test
    fun engineInTheAppAndWithoutBuildPaths() {
        // One app for everybody: the engine is in src/androidMain (no "OffArk + IA" build any more, no PocketPal).
        assertFalse(File(module, "src/androidIa").exists(), "src/androidIa is gone: the engine lives in src/androidMain")
        val libs = iaLibs.listFiles()?.map { it.name }?.toSet().orEmpty()
        for (need in listOf("liboffark_llm.so", "libllama.so", "libggml.so", "libggml-base.so", "libggml-cpu-android_armv8.0_1.so")) {
            assertTrue(need in libs, "missing $need in ${iaLibs.path} (native/llama-android/build.sh)")
        }
        // No folder of the build machine inside the libraries (build.sh checks it too).
        // (Long enough not to match by chance in ~12 MB of machine code.)
        val forbidden = listOf("c:/jm", "c:\\jm", "/users/", "\\users\\", "/home/", "appdata", "llama-build", "usuario")
        for (f in iaLibs.listFiles().orEmpty()) {
            val text = String(f.readBytes(), Charsets.ISO_8859_1).lowercase()
            for (p in forbidden) assertFalse(p in text, "${f.name} contains \"$p\"")
        }
    }

    @Test
    fun jniNamesMatchTheKotlinBridge() {
        val cpp = File(KitTestSupport.repoRoot, "native/llama-android/offark_llm_jni.cpp").readText()
        for (m in listOf("init", "load", "generate", "cancel", "free", "lastError")) {
            assertTrue("Java_org_offark_app_llm_LlamaNative_$m(" in cpp, "JNI function for LlamaNative.$m")
        }
        assertTrue("\"onPiece\", \"([B)Z\"" in cpp, "Sink.onPiece(ByteArray): Boolean")
        val rules = File(module, "proguard-rules.pro").readText()
        assertTrue("org.offark.app.llm.LlamaNative\$Sink" in rules, "R8 keeps the callback the native code calls by name")
    }
}
