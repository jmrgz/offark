package org.offark.app.data

import org.offark.app.markdown.StepPicto
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * French and Portuguese (v1.x) are translations of the Spanish guides: same files, same steps' pictograms,
 * same links to tools, guides and diagrams, same tips, categories and diagram texts; and every UI string
 * exists in every language. (Also checked from the command line: node tools/i18n/check-translation.mjs fr.)
 * What is missing in a language falls back to English in the app, but here nothing may be missing.
 */
class TranslationParityTest {
    private fun repoFile(rel: String): File {
        var dir: File? = File("").absoluteFile
        while (dir != null) {
            val f = File(dir, rel)
            if (f.exists()) return f
            dir = dir.parentFile
        }
        error("$rel not found")
    }

    private val langs = listOf("fr", "pt")
    private val content = repoFile("content")

    private fun guides(lang: String): Map<String, File> =
        File(content, lang).walkTopDown().filter { it.isFile && it.extension == "md" }
            .associateBy { it.relativeTo(File(content, lang)).invariantSeparatorsPath }

    private fun split(text: String): Pair<String, String> {
        val t = text.replace("\r\n", "\n")
        if (!t.startsWith("---\n")) return "" to t
        val end = t.indexOf("\n---", 4)
        return t.substring(4, end) to t.substring(t.indexOf('\n', end + 1) + 1)
    }

    private fun meta(front: String, key: String): String? =
        Regex("^$key:\\s*(.*)$", RegexOption.MULTILINE).find(front)?.groupValues?.get(1)?.trim()

    /** Link and image targets, in order; the `label=` of a tool link is translated, so it is left out. */
    private fun links(body: String): List<String> =
        Regex("""\]\(([^)\s]+)\)""").findAll(body.replace(Regex("<!--[\\s\\S]*?-->"), ""))
            .map { it.groupValues[1].replace(Regex("([?&]label=)[^&]*"), "$1…") }.toList()

    private fun headings(body: String): List<Int> =
        body.replace(Regex("^```[\\s\\S]*?^```", RegexOption.MULTILINE), "").lines()
            .mapNotNull { Regex("^(#{1,6})\\s").find(it)?.groupValues?.get(1)?.length }

    @Test
    fun everyGuideHasTheSameStructureAsTheSpanish() {
        val es = guides("es")
        val problems = mutableListOf<String>()
        for (lang in langs) {
            val tr = guides(lang)
            for (rel in es.keys - tr.keys) problems += "$lang/$rel: missing"
            for (rel in tr.keys - es.keys) problems += "$lang/$rel: not in es"
            for ((rel, f) in es) {
                val t = tr[rel] ?: continue
                val (fa, ba) = split(f.readText())
                val (fb, bb) = split(t.readText())
                for (k in listOf("id", "category", "type", "priority", "review", "review_due")) {
                    if (meta(fa, k) != meta(fb, k)) problems += "$lang/$rel: '$k' is '${meta(fb, k)}', es '${meta(fa, k)}'"
                }
                if (meta(fb, "title").isNullOrBlank()) problems += "$lang/$rel: no title"
                if (StepPicto.explicitIds(f.readText()) != StepPicto.explicitIds(t.readText())) problems += "$lang/$rel: picto markers differ"
                if (links(ba) != links(bb)) problems += "$lang/$rel: links differ: ${links(bb)} vs es ${links(ba)}"
                if (headings(ba) != headings(bb)) problems += "$lang/$rel: headings differ"
            }
        }
        assertTrue(problems.isEmpty(), "translations out of step with es:\n" + problems.joinToString("\n"))
    }

    private fun yamlIds(f: File, re: Regex): List<String> = re.findAll(f.readText().replace("\r\n", "\n")).map { it.groupValues[1] }.toList()

    @Test
    fun tipsAndCategoriesMatchTheSpanish() {
        val tipRe = Regex("""^\s*-\s*id:\s*(\S+)\s*\n\s*category:\s*(\S+)""", RegexOption.MULTILINE)
        val catRe = Regex("""^([a-z_]+):""", RegexOption.MULTILINE)
        val i18n = repoFile("i18n")
        val esTips = tipRe.findAll(File(content, "es/tips.yaml").readText().replace("\r\n", "\n")).map { it.value.replace(Regex("\\s+"), " ").trim() }.toList()
        assertTrue(esTips.size >= 40)
        for (lang in langs) {
            val tips = tipRe.findAll(File(content, "$lang/tips.yaml").readText().replace("\r\n", "\n")).map { it.value.replace(Regex("\\s+"), " ").trim() }.toList()
            assertEquals(esTips, tips, "$lang/tips.yaml: ids/categories differ from es")
            assertEquals(yamlIds(File(i18n, "categories.es.yaml"), catRe), yamlIds(File(i18n, "categories.$lang.yaml"), catRe), "categories.$lang.yaml")
        }
    }

    /** `<lang>:` section of a diagram text map -> its keys. */
    private fun svgKeys(text: String, lang: String): List<String> {
        val lines = text.replace("\r\n", "\n").lines()
        val start = lines.indexOfFirst { it.trimEnd() == "$lang:" }
        if (start < 0) return emptyList()
        return lines.drop(start + 1).takeWhile { it.isEmpty() || it.startsWith(" ") || it.startsWith("#") }
            .mapNotNull { Regex("""^\s+([A-Za-z0-9_]+):""").find(it)?.groupValues?.get(1) }
    }

    @Test
    fun everyDiagramHasItsTextsInFrenchAndPortuguese() {
        val maps = File(content, "_assets").walkTopDown().filter { it.isFile && it.name.endsWith(".i18n.yaml") }.toList()
        assertTrue(maps.isNotEmpty())
        val problems = mutableListOf<String>()
        for (f in maps) {
            val text = f.readText()
            val es = svgKeys(text, "es")
            for (lang in langs) if (svgKeys(text, lang) != es) problems += "${f.name}: $lang keys differ from es"
        }
        assertTrue(problems.isEmpty(), problems.joinToString("\n"))
    }

    private fun names(f: File): List<String> =
        Regex("""<(string|plurals)\s+name="([^"]+)"""").findAll(f.readText()).map { it.groupValues[2] }.toList()

    @Test
    fun everyUiStringExistsInEveryLanguage() {
        val problems = mutableListOf<String>()
        for (res in listOf("composeApp/src/commonMain/composeResources", "composeApp/src/androidMain/res")) {
            val dir = repoFile("app/$res")
            val base = File(dir, "values").listFiles { f -> f.extension == "xml" }!!.filter { names(it).isNotEmpty() }
            for (lang in listOf("es") + langs) for (f in base) {
                val want = names(f).filter { it != "app_name" }.toSet()
                val tf = File(dir, "values-$lang/${f.name}")
                if (!tf.exists()) { problems += "$res/values-$lang/${f.name}: missing"; continue }
                val got = names(tf).toSet()
                (want - got).forEach { problems += "$res/values-$lang/${f.name}: no '$it'" }
                (got - want - "app_name").forEach { problems += "$res/values-$lang/${f.name}: '$it' not in values/" }
            }
        }
        assertTrue(problems.isEmpty(), "UI strings missing:\n" + problems.joinToString("\n"))
    }

    @Test
    fun formatArgumentsAreKeptInTranslations() {
        val argRe = Regex("""%\d+\$[sd]""")
        val strRe = Regex("""<string\s+name="([^"]+)"[^>]*>([\s\S]*?)</string>""")
        val dir = repoFile("app/composeApp/src/commonMain/composeResources")
        val problems = mutableListOf<String>()
        for (f in File(dir, "values").listFiles { x -> x.extension == "xml" }!!) {
            val en = strRe.findAll(f.readText()).associate { it.groupValues[1] to argRe.findAll(it.groupValues[2]).map { a -> a.value }.toSortedSet() }
            for (lang in langs) {
                val tf = File(dir, "values-$lang/${f.name}").takeIf { it.exists() } ?: continue
                for (m in strRe.findAll(tf.readText())) {
                    val args = argRe.findAll(m.groupValues[2]).map { it.value }.toSortedSet()
                    val want = en[m.groupValues[1]] ?: continue
                    if (args != want) problems += "$lang/${f.name} ${m.groupValues[1]}: $args, en $want"
                }
            }
        }
        assertTrue(problems.isEmpty(), problems.joinToString("\n"))
    }
}
