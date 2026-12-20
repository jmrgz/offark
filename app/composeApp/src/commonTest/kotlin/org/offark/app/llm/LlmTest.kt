package org.offark.app.llm

import org.offark.app.data.Guide
import org.offark.app.data.QaPassage
import org.offark.app.data.QaRelevance
import org.offark.app.kit.KitCatalog
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** The phone's AI (F19): chat, questions about a text, and everything except the native engine (that needs the phone, see docs/ia/DISENO_IA.md). */
class LlmTest {
    private fun passage(title: String, category: String, heading: String, text: String, medical: Boolean = false, review: Boolean = false) = QaPassage(
        guide = Guide(id = title.lowercase().replace(' ', '-'), category = category, title = title, path = "es/$category/x.md", reviewRequired = review),
        heading = heading, excerpt = text.take(120), text = text, highlights = emptyList(), tools = emptyList(),
        medical = medical, warning = null, score = 1.0,
    )

    private val water = passage(
        "Potabilizar agua", "agua", "Hervir",
        "Hierve el agua 1 minuto (3 minutos a más de 2.000 m). Deja que se enfríe tapada.",
    )
    private val filter = passage("Filtro casero", "agua", "Filtro", "Un filtro casero solo clarifica. Después hay que hervir o usar lejía: 2 gotas por litro.")
    private val bleeding = passage("Hemorragias", "primeros_auxilios", "Presión directa", "Aprieta la herida con un paño limpio 10 minutos.", medical = true)

    // ------------------------------------------------------------------ chat

    @Test
    fun chatPromptInEachLanguageWithRecentTurns() {
        for (lang in listOf("es", "en", "fr", "pt", "de")) {
            val p = LlmPromptBuilder.chat(emptyList(), "  ¿Cuánto tiempo cocer la pasta?  ", lang, 4000)
            assertEquals("¿Cuánto tiempo cocer la pasta?", p.user, "$lang: first message alone")
            assertTrue(p.system.isNotBlank(), lang)
            assertEquals(LlmPromptBuilder.MAX_TOKENS, p.maxTokens)
        }
        assertTrue("Responde en español" in LlmPromptBuilder.chat(emptyList(), "x", "es", 4000).system)
        assertTrue("Answer in German" in LlmPromptBuilder.chat(emptyList(), "x", "de", 4000).system)
        val turns = (1..5).map { ChatTurn("pregunta $it", "respuesta $it") }
        val p = LlmPromptBuilder.chat(turns, "¿y ahora?", "es", 4000)
        assertTrue(p.user.startsWith("CONVERSACIÓN HASTA AHORA:"))
        assertTrue("Persona: pregunta 1\nIA: respuesta 1" in p.user)
        assertTrue(p.user.indexOf("pregunta 1") < p.user.indexOf("pregunta 5"), "oldest first")
        assertTrue(p.user.trimEnd().endsWith("Persona: ¿y ahora?"), "new message last")
        // Too little room: only the most recent turns go in
        val tight = LlmPromptBuilder.chat(turns, "¿y ahora?", "es", 80)
        assertTrue("pregunta 5" in tight.user && "pregunta 1" !in tight.user, tight.user)
        assertEquals("¿y ahora?", LlmPromptBuilder.chat(turns, "¿y ahora?", "es", 5).user, "no room at all: the message alone")
        assertEquals(LlmPromptBuilder.MAX_QUESTION_CHARS, LlmPromptBuilder.chat(emptyList(), "a".repeat(2000), "es", 4000).user.length)
    }

    // ------------------------------------------------------------------ about a text

    private val guideDoc = AiDoc(
        "Potabilizar agua", "es",
        listOf(
            AiSection("Hervir", "Hierve el agua 1 minuto (3 minutos a más de 2.000 m). Deja que se enfríe tapada."),
            AiSection("Lejía", "Usa lejía sin perfume del 5 %: 2 gotas por litro, 4 si el agua está turbia. Espera 30 minutos."),
        ),
    )

    @Test
    fun textPromptAsksFromTheTextAloneOrSummarises() {
        for (lang in listOf("es", "en", "fr", "pt")) {
            val ask = LlmPromptBuilder.aboutText(guideDoc.title, guideDoc.fullText(), "¿Cuántas gotas?", lang, 4000)
            assertTrue(LlmPromptBuilder.dontKnow(lang) in ask.system, "$lang: fixed refusal sentence")
            assertTrue("2 gotas por litro" in ask.user && "Potabilizar agua" in ask.user, lang)
            assertTrue(ask.user.trimEnd().endsWith("¿Cuántas gotas?"), "$lang: question last")
            val sum = LlmPromptBuilder.aboutText(guideDoc.title, guideDoc.fullText(), null, lang, 4000)
            assertEquals(LlmPromptBuilder.SUMMARY_TOKENS, sum.maxTokens)
            assertTrue(sum.system != ask.system && "2 gotas por litro" in sum.user, lang)
        }
        assertTrue(guideDoc.fullText().startsWith("Hervir\nHierve"), "headings on their own line")
        // A long text is cut at a sentence end to the budget
        val long = (1..400).joinToString(" ") { "Frase número $it." }
        assertTrue(LlmPromptBuilder.wasCut(long, 1000))
        assertFalse(LlmPromptBuilder.wasCut("corto", 1000))
        val body = LlmPromptBuilder.aboutText("T", long, "¿qué?", "es", 1000).user.substringAfter(":\n").substringBefore("\n\nPREGUNTA")
        assertTrue(body.length <= 1000 && body.endsWith("."), body.takeLast(40))
        assertEquals("abc", LlmPromptBuilder.clip("  abc ", 10))
        assertEquals("uno dos…", LlmPromptBuilder.clip("uno dos tres cuatro", 9))
    }

    @Test
    fun textBudgetFollowsTheContextAndLongPagesGoBySection() {
        assertEquals(4044, LlmPromptBuilder.textBudgetChars(2048))
        assertEquals(10188, LlmPromptBuilder.textBudgetChars(4096))
        assertFalse(LlmPromptBuilder.sectionsNeeded(guideDoc, 4000))
        assertTrue(LlmPromptBuilder.sectionsNeeded(guideDoc, 100))
        assertFalse(LlmPromptBuilder.sectionsNeeded(AiDoc("x", "es", listOf(AiSection("", "a".repeat(9000)))), 100), "one section: cut, not picked")
        assertTrue(AiDoc("x", "es", listOf(AiSection("h", " "))).isEmpty)
        assertEquals(LlmModels.SMALL_CONTEXT, LlmModels.contextTokens(spec("qwen25_0_5b").copy(tier = "basica")))
        assertEquals(LlmModels.LARGE_CONTEXT, LlmModels.contextTokens(spec("qwen25_1_5b").copy(tier = "media")))
        assertEquals(LlmModels.LARGE_CONTEXT, LlmModels.contextTokens(spec("llama32_3b").copy(tier = "avanzada")))
        assertEquals(LlmModels.SMALL_CONTEXT, LlmModels.contextTokens(spec("llama32_3b")), "optional and unknown models")
    }

    @Test
    fun guideMarkdownBecomesPlainSections() {
        val md = """
            Intro con **negrita** y un [enlace](otra.md).

            ## Hervir

            1. Hierve el agua **1 minuto**.
            2. Deja enfriar 💧

            ## Lejía

            | Lejía | Gotas por litro |
            |---|---|
            | 5 % | 2 |
        """.trimIndent()
        val doc = LlmDocs.fromMarkdown("Agua", "es", org.offark.app.markdown.MarkdownParser.parse(md))
        assertEquals(listOf("", "Hervir", "Lejía"), doc.sections.map { it.heading })
        assertEquals("Intro con negrita y un enlace.", doc.sections[0].text)
        assertEquals("1. Hierve el agua 1 minuto.\n2. Deja enfriar.", doc.sections[1].text)
        assertTrue("Gotas por litro: 2" in doc.sections[2].text, doc.sections[2].text)
        // A library splits long sections into passages of the same heading: joined back, empty ones dropped
        val merged = LlmDocs.merged(listOf(AiSection("Historia", "a"), AiSection("Historia", "b"), AiSection("Causa", " "), AiSection("Causa", "c"), AiSection("Historia", "d")))
        assertEquals(listOf(AiSection("Historia", "a\nb"), AiSection("Causa", "c"), AiSection("Historia", "d")), merged)
    }

    // ------------------------------------------------------------------ health block

    @Test
    fun healthWordsInTheQuestionInEveryLanguage() {
        assertNull(LlmPromptBuilder.block("¿Cuánto hiervo el agua?", "es"))
        assertEquals(LlmBlock.MEDICAL, LlmPromptBuilder.block("me quemé la mano", "es"))
        val blocked = listOf(
            "es" to "Mi hijo tiene fiebre", "es" to "¿Qué hago si alguien sangra?", "es" to "Dosis de ibuprofeno", "es" to "Se ha cortado: herida en el brazo",
            "en" to "How do I treat a burn?", "en" to "someone is bleeding", "en" to "CPR steps", "en" to "my leg hurts",
            "fr" to "Il a une blessure à la jambe", "fr" to "Quelle dose de médicament ?", "fr" to "premiers secours",
            "pt" to "Ele está com febre", "pt" to "Como parar o sangramento?", "pt" to "Sinto dor no peito",
        )
        for ((lang, q) in blocked) {
            assertEquals(LlmBlock.MEDICAL, LlmPromptBuilder.block(q, lang), "$lang: $q")
        }
        val allowed = listOf(
            "es" to "¿Cómo hago un filtro de agua?", "es" to "¿Cómo encuentro el norte de noche?", "es" to "Quiero dormir abrigado", "es" to "¿Es seguro beber agua de lluvia?", "en" to "Where do I put my pillow?",
            "en" to "How do I start a fire in the rain?", "fr" to "Comment trouver le nord ?", "pt" to "Como guardar comida sem geladeira?",
        )
        for ((lang, q) in allowed) assertNull(LlmPromptBuilder.block(q, lang), "$lang: $q")
    }

    @Test
    fun riskyTextsGetNoSummary() {
        fun doc(title: String, text: String, lang: String = "es") = AiDoc(title, lang, listOf(AiSection("", text)))
        assertTrue(LlmPromptBuilder.blockText(doc("Potabilizar agua", "Si no puedes hervir, usa lejía sin perfume.")))
        assertTrue(LlmPromptBuilder.blockText(doc("Depósitos", "Añade 2 gotas por litro y espera 30 minutos.")))
        assertTrue(LlmPromptBuilder.blockText(doc("Tank", "Use 8 drops of bleach per gallon.", "en")))
        assertTrue(LlmPromptBuilder.blockText(doc("Paracetamol", "Analgésico y antipirético.")))
        assertFalse(LlmPromptBuilder.blockText(doc("Historia de Roma", "La ciudad fue fundada hace siglos. " + "Tiene catedral, universidad y un casco antiguo. ".repeat(20) + "Hubo una epidemia de fiebre en 1599.")))
        assertFalse(LlmPromptBuilder.blockText(doc("Nudo as de guía", "Haz una gaza fija que no se corre. Sirve para atar una cuerda a un poste.")))
        assertTrue("agua" in LlmPromptBuilder.NO_AI_CATEGORIES && "salud" in LlmPromptBuilder.NO_AI_CATEGORIES)
    }

    @Test
    fun waterTreatmentAndWildFoodAreBlockedToo() {
        val blocked = listOf(
            "es" to "Cuantas gotas de lejia por litro para beber", "es" to "¿Cómo potabilizo el agua con cloro?", "es" to "¿Esta seta se puede comer?", "es" to "plantas comestibles del monte",
            "en" to "How much bleach per gallon of water?", "en" to "how many drops of iodine", "en" to "Is this mushroom edible?",
            "fr" to "Combien de gouttes d'eau de Javel ?", "fr" to "Ce champignon est-il bon ?",
            "pt" to "Quanta água sanitária por litro?", "pt" to "Posso comer este cogumelo?",
        )
        for ((lang, q) in blocked) assertEquals(LlmBlock.MEDICAL, LlmPromptBuilder.block(q, lang), "$lang: $q")
        val allowed = listOf("es" to "Tengo una gotera en el techo", "es" to "¿Qué hago con la nevera sin luz?", "en" to "Where is the dropdown menu?", "fr" to "Comment trouver le nord ?")
        for ((lang, q) in allowed) assertNull(LlmPromptBuilder.block(q, lang), "$lang: $q")
    }

    // ------------------------------------------------------------------ checks after generating

    @Test
    fun numbersNotInTheTextAreFlagged() {
        val text = guideDoc.fullText()
        val ok = "1. Hierve el agua 1 minuto.\n2. A más de 2.000 m, 3 minutos."
        assertEquals(emptyList(), LlmCheck.unsupportedNumbers(ok, text))
        assertEquals(listOf("5"), LlmCheck.unsupportedNumbers("Hierve el agua 5 minutos.", "Hierve el agua 1 minuto."))
        assertEquals(emptyList(), LlmCheck.unsupportedNumbers("Usa 2 gotas por litro y espera 30 minutos.", text))
        assertEquals(emptyList(), LlmCheck.unsupportedNumbers("Sin cifras.", text))
        assertEquals(listOf("6"), LlmCheck.unsupportedNumbers("Usa 6 gotas por litro.", text))
        assertEquals(listOf("1.5"), LlmCheck.numbers("1,5"))
    }

    @Test
    fun refusal() {
        assertTrue(LlmCheck.isRefusal("No lo sé: no está en este texto.", "es"))
        assertTrue(LlmCheck.isRefusal("I don't know: it is not in this text.", "en"))
        assertTrue(LlmCheck.isRefusal("Não sei: não está neste texto.", "pt"))
        assertTrue(LlmCheck.isRefusal("Je ne sais pas : ce n'est pas dans ce texte.", "fr"))
        assertFalse(LlmCheck.isRefusal("Hierve el agua 1 minuto.", "es"))
    }

    // ------------------------------------------------------------------ "Pregunta a OffArk": related passages

    @Test
    fun unrelatedPassagesAreFoldedAway() {
        val boil = "¿Cuánto tiempo hay que hervir el agua?"
        assertTrue(QaRelevance.covers(boil, water, "es"))
        // "Pasta" also appears in a health guide (toothpaste): that passage is not about it
        val toothpaste = passage("Higiene", "salud", "Dientes", "Lávate los dientes con pasta y agua hervida.", medical = true)
        val pasta = "¿Cuánto tiempo cocer la pasta italiana?"
        assertFalse(QaRelevance.covers(pasta, toothpaste, "es"))
        assertFalse(QaRelevance.covers("x", water, "es"), "no terms")
        // Same stem, different word: "pasta" and "pastos" (goats guide) both stem to "past"
        val goats = passage("Cabras", "huerto", "Pasto", "Sácalas a los pastos poco tiempo y vigílalas.")
        assertFalse(QaRelevance.covers(pasta, goats, "es"))
        assertTrue(QaRelevance.covers("hervir el agua", passage("Agua", "agua", "Hervir", "Hierve las aguas y la hervida guárdala tapada."), "es"))
    }

    // ------------------------------------------------------------------ models and RAM

    private val catalogJson = """
        {"items":[
          {"id":"qwen25_0_5b","type":"gguf","size_gb":0.49,"license":"Apache-2.0","title":"Qwen2.5 0.5B Instruct","match":"qwen2[._-]?5-0[._]5b","ram_gb":3,"avail_gb":0.9,"bytes":491400032},
          {"id":"qwen25_1_5b","type":"gguf","size_gb":1.12,"license":"Apache-2.0","title":"Qwen2.5 1.5B Instruct","match":"qwen2[._-]?5-1[._]5b","ram_gb":4,"avail_gb":1.7,"bytes":1117320736},
          {"id":"gemma3_1b","type":"gguf","size_gb":0.81,"license":"Gemma-terms","license_note":"restrictive","title":"Gemma 3 1B","match":"gemma-?3-1b","ram_gb":4,"avail_gb":1.4},
          {"id":"llama32_3b","type":"gguf","size_gb":2.02,"license":"Llama-3.2-community","title":"Llama 3.2 3B","match":"llama-?3[._]2-3b","ram_gb":6,"avail_gb":3.1,"bytes":2019377696},
          {"id":"old_gguf","type":"gguf","size_gb":4.0,"license":"MIT","title":"PocketPal only","match":"old"},
          {"id":"kiwix_apk","type":"apk","license":"GPL-3.0","ram_gb":3}
        ]}
    """.trimIndent()
    private val specs = LlmModels.fromCatalog(KitCatalog.parse(catalogJson))
    private fun spec(id: String) = specs.first { it.id == id }
    private fun installed(vararg ids: String) = ids.map { InstalledModel("/m/$it.gguf", spec(it)) }

    @Test
    fun catalogueParsing() {
        assertEquals(listOf("qwen25_0_5b", "qwen25_1_5b", "gemma3_1b", "llama32_3b"), specs.map { it.id }, "only GGUF items with ram_gb")
        val q = spec("qwen25_1_5b")
        assertEquals(4096L, q.minRamMb)
        assertEquals((1.7 * 1024).toLong(), q.availRamMb)
        assertEquals(1117320736L, q.bytes)
        assertTrue(q.permissive)
        assertFalse(spec("gemma3_1b").permissive)
        assertEquals("restrictive", spec("gemma3_1b").licenseNote)
        assertEquals(810_000_000L, spec("gemma3_1b").bytes, "size_gb when bytes is missing")
        assertFalse(spec("llama32_3b").permissive)
    }

    @Test
    fun identifyFilesByCatalogueOrSize() {
        assertEquals("qwen25_1_5b", LlmModels.identify("drive/ia/qwen2.5-1.5b-instruct-q4_k_m.gguf", 1_117_320_736, specs)?.id)
        assertEquals("qwen25_0_5b", LlmModels.identify("Qwen2.5-0.5B-Instruct-Q8_0.gguf", 675_710_816, specs)?.id)
        assertEquals(675_710_816L, LlmModels.identify("Qwen2.5-0.5B-Instruct-Q8_0.gguf", 675_710_816, specs)?.bytes, "real file size")
        assertEquals("llama32_3b", LlmModels.identify("Llama-3.2-3B-Instruct-Q4_K_M.gguf", 2_019_377_696, specs)?.id)
        assertNull(LlmModels.identify("notes.txt", 10, specs))
        val unknown = assertNotNull(LlmModels.identify("phi-mini.GGUF", 2L * 1024 * 1024 * 1024, specs))
        assertTrue(unknown.id.startsWith("file:"))
        assertFalse(unknown.permissive, "unknown licence is never treated as free")
        // Memory-mapped weights: the free RAM is the context and buffers (a quarter of the file + 300 MB)
        assertEquals(2048L / 4 + 300, unknown.availRamMb)
        assertTrue(unknown.minRamMb >= 3 * 1024)
    }

    @Test
    fun modelChoiceByRam() {
        val all = installed("qwen25_0_5b", "qwen25_1_5b", "gemma3_1b", "llama32_3b")
        // Android reports less than the marketed RAM: a "4 GB" phone says ~3.6 GB, a "3 GB" one ~2.7 GB.
        assertEquals("qwen25_0_5b", LlmModels.choose(all, 2_760)?.spec?.id)
        assertEquals("qwen25_1_5b", LlmModels.choose(all, 3_650)?.spec?.id, "free licence before Gemma")
        assertEquals("qwen25_1_5b", LlmModels.choose(all, 7_500)?.spec?.id, "free licence before the bigger Llama")
        assertEquals("llama32_3b", LlmModels.choose(installed("qwen25_0_5b", "llama32_3b").filter { !it.spec.permissive }, 7_500)?.spec?.id)
        assertNull(LlmModels.choose(all, 1_900), "2 GB phone: none")
        assertEquals("gemma3_1b", LlmModels.choose(installed("gemma3_1b"), 3_650)?.spec?.id, "a restrictive model the user installed is still used")
        assertEquals(listOf("qwen25_1_5b", "qwen25_0_5b", "llama32_3b", "gemma3_1b"), LlmModels.ranked(all, 7_500).map { it.spec.id })
    }

    @Test
    fun pickChecksFreeRamAndFallsBack() {
        val two = installed("qwen25_0_5b", "qwen25_1_5b")
        assertEquals("qwen25_1_5b", LlmModels.pick(two, 3_650, 2_000).first?.spec?.id)
        assertEquals("qwen25_0_5b" to RamFit.OK, LlmModels.pick(two, 3_650, 1_200).let { it.first?.spec?.id to it.second }, "smaller one when little is free")
        assertEquals(null to RamFit.LOW_NOW, LlmModels.pick(two, 3_650, 500).let { it.first to it.second }, "close other apps")
        assertEquals(null to RamFit.TOO_SMALL, LlmModels.pick(two, 1_900, 1_500).let { it.first to it.second })
        assertEquals(RamFit.OK, LlmModels.fit(spec("qwen25_1_5b"), 0, 0), "unknown RAM: try")
        assertEquals(RamFit.TOO_SMALL, LlmModels.fit(spec("llama32_3b"), 3_650, 3_000))
    }

    @Test
    fun recommendationIsAlwaysAFreeLicence() {
        assertEquals("qwen25_0_5b", LlmModels.recommend(specs, 2_760)?.id)
        assertEquals("qwen25_1_5b", LlmModels.recommend(specs, 3_650)?.id)
        assertEquals("qwen25_1_5b", LlmModels.recommend(specs, 11_000)?.id, "never Llama or Gemma, however much RAM")
        assertNull(LlmModels.recommend(specs, 1_900))
        assertEquals(3072L, LlmModels.minimumRamMb(specs))
        assertEquals(4, LlmModels.threads(8))
        assertEquals(2, LlmModels.threads(2))
    }

    // ------------------------------------------------------------------ streaming and watchdog

    @Test
    fun utf8StreamJoinsSplitCharacters() {
        val bytes = "Hervir 1 min · niño 💧 fin".encodeToByteArray()
        for (cut in 1 until bytes.size) {
            val s = Utf8Stream()
            val out = s.feed(bytes.copyOfRange(0, cut)) + s.feed(bytes.copyOfRange(cut, bytes.size)) + s.finish()
            assertEquals("Hervir 1 min · niño 💧 fin", out, "cut at $cut")
        }
        val s = Utf8Stream()
        val one = StringBuilder()
        bytes.forEach { one.append(s.feed(byteArrayOf(it))) }
        assertEquals("Hervir 1 min · niño 💧 fin", one.toString() + s.finish(), "byte by byte")
    }

    @Test
    fun watchdogStopsSlowAnswers() {
        val w = LlmWatch(0)
        assertFalse(w.tooSlow(60_000), "still reading the prompt")
        // A long text gets more time to be read before the first word
        val long = LlmWatch(0, promptChars = 10_000)
        assertFalse(long.tooSlow(LlmWatch.FIRST_PIECE_MS + 200_000))
        assertTrue(long.tooSlow(LlmWatch.FIRST_PIECE_MS + 10_000 * LlmWatch.MS_PER_PROMPT_CHAR + 1))
        assertTrue(w.tooSlow(LlmWatch.FIRST_PIECE_MS + 1), "no first word in time")
        val fast = LlmWatch(0)
        fast.onPiece(10_000)
        for (i in 1..60) fast.onPiece(10_000L + i * 500)
        assertFalse(fast.tooSlow(40_000))
        val slow = LlmWatch(0)
        slow.onPiece(10_000)
        for (i in 1..5) slow.onPiece(10_000L + i * 4_000)
        assertFalse(slow.tooSlow(25_000), "grace period")
        assertTrue(slow.tooSlow(40_000), "fewer than ${LlmWatch.MIN_PIECES_PER_S} pieces/s")
        assertTrue(fast.tooSlow(LlmWatch.MAX_MS + 1), "hard limit")
    }
}
