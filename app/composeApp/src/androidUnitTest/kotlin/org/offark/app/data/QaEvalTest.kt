package org.offark.app.data

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.add
import kotlinx.serialization.json.addJsonObject
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * "Pregunta a OffArk" (F18): retrieval quality on docs/ia/preguntas-eval.yaml, using the passages the
 * app ships (composeResources/files/content/qa-<lang>.json, written by tools/build-content.mjs).
 * Target: the expected guide in the top 3 for >= 85 % of the questions.
 */
class QaEvalTest {
    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    private fun repoFile(rel: String): File {
        var dir: File? = File("").absoluteFile
        while (dir != null) {
            val f = File(dir, rel)
            if (f.exists()) return f
            dir = dir.parentFile
        }
        error("$rel not found (run ./gradlew :composeApp:buildContent)")
    }

    private val contentDir = "app/composeApp/src/commonMain/composeResources/files/content"

    private fun library(lang: String): Library {
        val idx = json.decodeFromString<ContentIndex>(repoFile("$contentDir/index.json").readText())
        val li = idx.lang.getValue(lang)
        return Library(lang, li.categories, li.guides, li.tips)
    }

    private fun qaFile(lang: String) = json.decodeFromString<QaFile>(repoFile("$contentDir/qa-$lang.json").readText())

    private val indexes = HashMap<String, QaIndex>()
    private fun index(lang: String) = indexes.getOrPut(lang) { QaIndex(library(lang), listOf(qaFile(lang))) }

    data class EvalQ(val q: String, val lang: String, val expect: List<String>)

    /** The eval file is a fixed, simple YAML shape: `- q: "…"`, `  lang: es`, `  expect: [a, b]`. */
    private fun evalSet(): List<EvalQ> {
        val out = ArrayList<EvalQ>()
        var q: String? = null
        var lang: String? = null
        for (raw in repoFile("docs/ia/preguntas-eval.yaml").readLines()) {
            val line = raw.substringBefore(" #").trimEnd()
            Regex("""^- q:\s*"(.*)"$""").find(line)?.let { q = it.groupValues[1]; lang = null }
            Regex("""^\s+lang:\s*(\w+)""").find(line)?.let { lang = it.groupValues[1] }
            Regex("""^\s+expect:\s*\[(.*)]""").find(line)?.let { m ->
                out += EvalQ(q!!, lang!!, m.groupValues[1].split(',').map { it.trim() }.filter { it.isNotEmpty() })
            }
        }
        return out
    }

    @Test
    fun evalSetIsValid() {
        val set = evalSet()
        assertTrue(set.count { it.expect.isNotEmpty() } >= 60, "about 60 questions (got ${set.size})")
        for (lang in listOf("es", "en")) {
            val ids = library(lang).guides.map { it.id }.toSet()
            for (e in set.filter { it.lang == lang }) for (id in e.expect) assertTrue(id in ids, "unknown guide '$id' in \"${e.q}\"")
        }
    }

    @Test
    fun topThreeHitRate() {
        val set = evalSet().filter { it.expect.isNotEmpty() } // out-of-scope questions are for the model runs
        var hits = 0
        val misses = ArrayList<String>()
        for (e in set) {
            val top = index(e.lang).rankGuides(e.q, 3)
            if (top.any { it in e.expect }) hits++ else misses += "[${e.lang}] ${e.q}\n    expected ${e.expect}\n    got      $top"
        }
        val rate = hits * 100.0 / set.size
        println("QA eval: top-3 hit rate ${"%.1f".format(rate)} % ($hits/${set.size})")
        misses.forEach { println("  miss $it") }
        assertTrue(rate >= 85.0, "top-3 hit rate ${"%.1f".format(rate)} % < 85 %")
    }

    /**
     * Desktop runs of local models (docs/ia/DISENO_IA.md): with OFFARK_QA_DUMP=<file.json> this writes,
     * for every eval question, the passages the app would give the model. Not part of the normal run.
     */
    @Test
    fun dumpPassagesForModelEval() {
        val path = System.getenv("OFFARK_QA_DUMP") ?: return
        val out = buildJsonArray {
            for (e in evalSet()) addJsonObject {
                put("q", e.q); put("lang", e.lang)
                putJsonArray("expect") { e.expect.forEach { add(it) } }
                putJsonArray("passages") {
                    for (p in index(e.lang).ask(e.q, limit = 3).passages) addJsonObject {
                        put("guide", p.guide.id); put("title", p.guide.title); put("heading", p.heading)
                        put("text", p.text); put("health", p.medical)
                        p.warning?.let { put("warning", it) }
                    }
                }
            }
        }
        File(path).writeText(out.toString())
        println("QA dump: $path")
    }

    @Test
    fun answersCarrySourceToolsAndWarnings() {
        val a = index("es").ask("¿Cómo paro una hemorragia en la pierna?")
        val first = a.passages.first()
        assertEquals("primeros_auxilios-hemorragias", first.guide.id)
        assertTrue(first.medical && first.warning != null, "first aid: health warning + the guide's own warning")
        assertTrue(a.passages.filter { it.medical }.all { it.warning != null || it.guide.id !in warnedGuides() })
        assertTrue(index("es").ask("Tiene mucha fiebre y no hay médico").passages.filter { it.guide.category == "salud" }.let { it.isNotEmpty() && it.all { p -> p.medical } }, "\"salud\" guides count as medical")
        assertTrue(a.tools.any { it.href == "tool:torniquete" }, "related tool from the guide")
        assertTrue(first.excerpt.isNotBlank() && first.excerpt.length <= 520)
        assertTrue(first.highlights.isNotEmpty())
        // max two passages per guide
        assertTrue(a.passages.groupBy { it.guide.id }.values.all { it.size <= 2 })
    }

    private fun warnedGuides() = qaFile("es").warn.keys

    /** A one-word question that names a category ("agua") answers first with that category's guides. */
    @Test
    fun categoryWordRanksItsCategoryFirst() {
        for ((lang, q) in listOf("es" to "agua", "en" to "water", "es" to "¿Qué hago con el agua?")) {
            val a = index(lang).ask(q)
            println("[$lang] $q -> " + a.passages.joinToString { "${it.guide.id} / ${it.heading}" })
            assertEquals("agua", a.passages.first().guide.category, "[$lang] \"$q\": ${a.passages.first().guide.id} / ${a.passages.first().heading}")
            val top = index(lang).rankGuides(q, 3)
            assertTrue(library(lang).guide(top.first())?.category == "agua", "[$lang] \"$q\" ranks $top")
        }
        // Guide search: same score ("agua" in the title and tags) -> the Agua category goes first
        for ((lang, q) in listOf("es" to "agua", "en" to "water")) {
            val lib = library(lang)
            val hits = lib.guides.filter { q in ContentRepository.normalize(it.title) }.reversed().map { SearchHit(it, "", 16) }
            val first = ContentRepository.rankHits(lib, hits, listOf(q)).first().guide
            assertEquals("agua", first.category, "[$lang] search \"$q\": ${first.id}")
        }
    }

    @Test
    fun nonsenseFindsNothing() {
        assertTrue(index("es").ask("de la que el").isEmpty)
        assertTrue(index("en").ask("xyzzy qwerty").isEmpty)
    }

    @Test
    fun foldingAndStemming() {
        assertEquals(QaText.terms("hemorragias", "es"), QaText.terms("Hemorragia", "es"))
        assertEquals(QaText.terms("sangrar", "es"), QaText.terms("sangrado", "es"))
        assertEquals(QaText.terms("CORAZÓN", "es"), QaText.terms("corazon", "es"))
        assertEquals(listOf("bleed"), QaText.terms("bleeding", "en"))
        assertEquals(listOf("bleed"), QaText.terms("bleeds", "en"))
        assertEquals(listOf("stop"), QaText.terms("stopping", "en"))
        assertTrue(QaText.terms("¿Cómo lo hago?", "es").isEmpty())
    }

    @Test
    fun synonymsWidenTheQuestion() {
        val q = index("es").queryTerms("sangra")
        assertTrue(QaText.stem("hemorragia", "es") in q.keys, "sangrar ~ hemorragia: $q")
        assertEquals(1.0, q.getValue(QaText.stem("sangra", "es")))
    }
}
