package org.offark.app.data

import org.offark.app.markdown.MarkdownParser
import org.offark.app.markdown.MdBlock
import org.offark.app.markdown.SpeechText
import org.offark.app.markdown.StepPicto
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * F39 "Lectura fácil" on the real guides: every `<!-- picto: id -->` names a real pictogram, the hand-checked
 * emergency guides carry the same explicit pictograms in ES and EN, and the keyword rules point at real
 * pictograms. Also writes build/reports/step-pictos/<lang>.txt (every step of the P0 guides and the pictogram
 * it gets) so a person can check the automatic choices after changing data/pictogramas.json or a guide.
 */
class GuideStepPictosTest {
    private fun repoFile(rel: String): File {
        var dir: File? = File("").absoluteFile
        while (dir != null) {
            val f = File(dir, rel)
            if (f.exists()) return f
            dir = dir.parentFile
        }
        error("$rel not found")
    }

    /** ES is the source; EN, FR and PT must show the same pictogram on every step. */
    private val LANGS = listOf("es", "en", "fr", "pt")
    private val TRANSLATIONS = LANGS - "es"

    private fun firstWord(plain: String, lang: String): String? =
        StepPictoMatcher.tokens(plain, elision = lang in StepPictoMatcher.ELIDING).firstOrNull()

    private val board = Pictograms.parse(repoFile("data/pictogramas.json").readText())
    private val known = board.pictograms.map { it.id }.toSet()
    private val content = repoFile("content")

    private fun guides(lang: String): List<File> =
        File(content, lang).walkTopDown().filter { it.isFile && it.extension == "md" }.sortedBy { it.path }.toList()

    private fun body(md: String): String {
        val t = md.replace("\r\n", "\n")
        if (!t.startsWith("---\n")) return t
        val end = t.indexOf("\n---", 4)
        return if (end < 0) t else t.substring(t.indexOf('\n', end + 1).let { if (it < 0) t.length else it + 1 })
    }

    private data class Step(val text: String, val explicit: String?, val auto: Boolean)

    /** Every paragraph and list item, in reading order, with its marker and whether it may get an automatic one. */
    private fun steps(blocks: List<MdBlock>, m: StepPictoMatcher): List<Step> = buildList {
        val allowed = m.autoAllowed(blocks)
        fun walk(b: MdBlock, auto: Boolean) {
            when (b) {
                is MdBlock.Paragraph -> add(Step(b.text, b.picto, auto))
                is MdBlock.ListBlock -> b.items.forEach { add(Step(it.text, it.picto, auto)); it.children.forEach { c -> walk(c, auto) } }
                is MdBlock.Quote -> b.blocks.forEach { walk(it, auto) }
                else -> Unit
            }
        }
        blocks.forEachIndexed { i, b -> walk(b, allowed[i]) }
    }

    /** Guides whose every step was checked by hand (explicit marker or reviewed automatic choice). */
    private val handChecked = listOf(
        "primeros_auxilios/rcp-adulto.md", "primeros_auxilios/hemorragias.md",
        "primeros_auxilios/atragantamiento.md", "primeros_auxilios/quemaduras.md",
    ) + File(content, "es/emergencia").list()!!.filter { it.endsWith(".md") }.sorted().map { "emergencia/$it" }

    @Test
    fun keywordRulesNameRealPictograms() {
        val rules = board.guideSteps
        assertTrue(rules.keywords.size >= 40, "keyword rules for most pictograms")
        for ((id, byLang) in rules.keywords) {
            assertTrue(id in known, "keywords for unknown pictogram $id")
            for (lang in LANGS) assertTrue(byLang[lang].orEmpty().isNotEmpty(), "$id: no $lang keywords")
        }
        for (lang in LANGS) assertTrue(rules.negations[lang].orEmpty().isNotEmpty(), "$lang negations")
    }

    @Test
    fun everyMarkerInEveryGuideIsARealPictogram() {
        for (lang in LANGS) for (f in guides(lang)) {
            for (id in StepPicto.explicitIds(f.readText())) {
                assertTrue(id == StepPicto.NONE || id in known, "${f.path}: unknown pictogram '$id'")
            }
        }
    }

    @Test
    fun handCheckedGuidesHaveTheSameMarkersInEveryLanguage() {
        for (rel in handChecked) {
            val es = StepPicto.explicitIds(File(content, "es/$rel").readText())
            assertTrue(es.size >= 3, "$rel: only ${es.size} explicit pictograms")
            for (lang in TRANSLATIONS) {
                val other = StepPicto.explicitIds(File(content, "$lang/$rel").readText())
                assertEquals(es, other, "$rel: ES and ${lang.uppercase()} pictograms differ")
            }
        }
    }

    @Test
    fun negatedStepsNeverGetAnAutomaticPictogram() {
        for (lang in LANGS) {
            val m = board.stepMatcher(lang)
            val neg = board.guideSteps.negations[lang].orEmpty().toSet()
            for (f in guides(lang)) for ((text, explicit) in steps(MarkdownParser.parse(body(f.readText())), m)) {
                if (explicit != null) continue
                val first = firstWord(org.offark.app.markdown.SpeechText.plain(text), lang)
                if (first in neg) assertEquals(null, m.forStep(text, null), "${f.path}: '$text'")
            }
        }
    }

    /** Pictogram of every step of every guide in [lang]: guide path -> (pictogram or null, plain text) per step. */
    private fun resolved(lang: String): Map<String, List<Pair<String?, String>>> {
        val m = board.stepMatcher(lang)
        return guides(lang).associate { f ->
            f.relativeTo(File(content, lang)).invariantSeparatorsPath to
                steps(MarkdownParser.parse(body(f.readText())), m).map { (text, explicit, auto) ->
                    m.forStep(text, explicit, auto) to SpeechText.plain(text)
                }
        }
    }

    @Test
    fun everyGuideShowsTheSamePictogramsInEveryLanguage() {
        val es = resolved("es")
        val diffs = mutableListOf<String>()
        for (lang in TRANSLATIONS) {
            val other = resolved(lang)
            val up = lang.uppercase()
            for ((rel, a) in es) {
                val b = other[rel] ?: continue
                if (a.size != b.size) { diffs += "$rel: ${a.size} steps in ES, ${b.size} in $up"; continue }
                for (i in a.indices) if (a[i].first != b[i].first) {
                    diffs += "$rel step ${i + 1}: ES ${a[i].first} '${a[i].second.take(50)}' / $up ${b[i].first} '${b[i].second.take(50)}'"
                }
            }
        }
        assertTrue(diffs.isEmpty(), "pictograms differ from ES (fix with <!-- picto: id -->):\n" + diffs.joinToString("\n"))
    }

    /**
     * Steps checked by hand where the pictogram's word only appears after a negation but the picture is still right
     * (the negation scope runs to the end of the clause, so "no le dejes solo y busca ayuda" counts "ayuda" as negated).
     * Key: "<lang>/<guide>#<step>:<id>".
     */
    private val negatedButRight = setOf(
        "es/salud_mental/ansiedad-y-calma.md#2:help", // "...no le dejes solo y busca ayuda"
        "en/salud_mental/ansiedad-y-calma.md#2:help", // "...don't leave them alone and get help"
        "en/primeros_auxilios/picaduras-mordeduras.md#5:time", // "No better after 5 minutes: ..." = if not better
        "en/salud/parto-de-emergencia.md#21:baby", // "...Don't leave the baby alone." (the step is about the baby)
        "es/primeros_auxilios/quemaduras.md#7:water", // "Sin grifo: agua embotellada..." = if there is no tap
        "en/primeros_auxilios/quemaduras.md#7:water", // "No tap: cool bottled water..."
        "en/primeros_auxilios/quemaduras.md#10:water", // "Can't manage 20 minutes? Any cooling is better than none."
        "es/higiene/lavarse-sin-agua-corriente.md#1:wash", // "Sin agua del grifo, las manos limpias evitan..."
        "en/higiene/lavarse-sin-agua-corriente.md#1:wash", // "Without tap water, clean hands prevent..."
        // FR / PT: the same steps as above, and two "if it does not get better" conditions
        "fr/salud_mental/ansiedad-y-calma.md#2:help", "pt/salud_mental/ansiedad-y-calma.md#2:help",
        "fr/primeros_auxilios/quemaduras.md#7:water", "pt/primeros_auxilios/quemaduras.md#7:water",
        "fr/higiene/lavarse-sin-agua-corriente.md#1:wash", "pt/higiene/lavarse-sin-agua-corriente.md#1:wash",
        "fr/salud/parto-de-emergencia.md#20:heart", // "...vous ne sentez pas de battement cardiaque" = check the heartbeat
        "fr/primeros_auxilios/picaduras-mordeduras.md#7:breathe", // "Si elle ne respire plus normalement : RCP" = if not breathing
        "fr/primeros_auxilios/picaduras-mordeduras.md#26:breathe",
        "fr/primeros_auxilios/shock.md#9:breathe", // "S'il ne répond plus mais respire…"
    )

    /** Pictures of things to take or do: never on a step that starts with "no"/"don't" or sits in a "don't" section. */
    private val actionPictos = setOf("water", "food", "bread", "baby_milk", "medicine", "fire", "wash", "sleep", "light")

    @Test
    fun dontStepsNeverShowSomethingToTakeOrDo() {
        val bad = mutableListOf<String>()
        for (lang in LANGS) {
            val m = board.stepMatcher(lang)
            val neg = board.guideSteps.negations[lang].orEmpty().toSet()
            for (f in guides(lang)) {
                val rel = f.relativeTo(File(content, lang)).invariantSeparatorsPath
                steps(MarkdownParser.parse(body(f.readText())), m).forEachIndexed { i, (text, explicit, auto) ->
                    val id = m.forStep(text, explicit, auto) ?: return@forEachIndexed
                    if (id !in actionPictos || "$lang/$rel#${i + 1}:$id" in negatedButRight) return@forEachIndexed
                    val first = firstWord(SpeechText.plain(text), lang)
                    if (!auto || first in neg) bad += "$lang/$rel step ${i + 1}: '$id' on '${SpeechText.plain(text).take(80)}'"
                }
            }
        }
        assertTrue(bad.isEmpty(), "'don't' step with a picture of the thing:\n" + bad.joinToString("\n"))
    }

    @Test
    fun noStepShowsWhatItForbids() {
        val bad = mutableListOf<String>()
        for (lang in LANGS) {
            val m = board.stepMatcher(lang)
            for ((rel, list) in resolved(lang)) list.forEachIndexed { i, (id, text) ->
                if ("$lang/$rel#${i + 1}:$id" in negatedButRight) return@forEachIndexed
                if (id != null && m.mentions(text, id) == StepPictoMatcher.Mention.ONLY_NEGATED) {
                    bad += "$lang/$rel step ${i + 1}: '$id' on '${text.take(80)}'"
                }
            }
        }
        assertTrue(bad.isEmpty(), "pictogram of something the step says not to do:\n" + bad.joinToString("\n"))
    }

    /**
     * Dump of every step of every guide in ES and EN: build/reports/step-pictos/all-<lang>.tsv (guide, step number,
     * pictogram, why: "fijo" = `<!-- picto -->` marker, "auto" = keyword rule, "no-sec" = inside a "don't" section,
     * "-" = none; then the text) and es-en.tsv (steps whose pictogram differs between ES and EN, paired by position
     * in the same guide). Run alone: ./gradlew :composeApp:testDebugUnitTest --tests '*GuideStepPictosTest*'
     */
    @Test
    fun writeReportOfAllGuides() {
        val out = File("build/reports/step-pictos").apply { mkdirs() }
        val byLang = mutableMapOf<String, Map<String, List<Pair<String?, String>>>>()
        for (lang in LANGS) {
            val m = board.stepMatcher(lang)
            val sb = StringBuilder("guide\tstep\tpicto\twhy\ttext\n")
            val guidesOut = linkedMapOf<String, List<Pair<String?, String>>>()
            var withPicto = 0
            var total = 0
            for (f in guides(lang)) {
                val rel = f.relativeTo(File(content, lang)).invariantSeparatorsPath
                val list = mutableListOf<Pair<String?, String>>()
                steps(MarkdownParser.parse(body(f.readText())), m).forEachIndexed { n, (text, explicit, auto) ->
                    val id = m.forStep(text, explicit, auto)
                    val plain = SpeechText.plain(text).replace('\t', ' ').replace('\n', ' ')
                    total++
                    if (id != null) withPicto++
                    val why = when { explicit != null -> "fijo"; id != null -> "auto"; !auto -> "no-sec"; else -> "-" }
                    sb.append(rel).append('\t').append(n + 1).append('\t').append(id ?: "-").append('\t').append(why)
                        .append('\t').append(plain).append('\n')
                    list += id to plain
                }
                guidesOut[rel] = list
            }
            File(out, "all-$lang.tsv").writeText(sb.toString())
            File(out, "summary-$lang.txt").writeText("$withPicto/$total pasos con pictograma\n")
            byLang[lang] = guidesOut
            assertTrue(total > 0)
        }
        for (lang in TRANSLATIONS) {
            val diff = StringBuilder("guide\tstep\tes\t$lang\tes_text\t${lang}_text\n")
            for ((rel, es) in byLang.getValue("es")) {
                val en = byLang.getValue(lang)[rel]
                if (en == null) { diff.append(rel).append("\t-\tmissing in $lang\n"); continue }
                if (es.size != en.size) { diff.append(rel).append("\t-\tsteps ${es.size} vs ${en.size}\n"); continue }
                for (i in es.indices) if (es[i].first != en[i].first) {
                    diff.append(rel).append('\t').append(i + 1).append('\t').append(es[i].first ?: "-").append('\t')
                        .append(en[i].first ?: "-").append('\t').append(es[i].second.take(90)).append('\t')
                        .append(en[i].second.take(90)).append('\n')
                }
            }
            File(out, "es-$lang.tsv").writeText(diff.toString())
        }
    }
}
