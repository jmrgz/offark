package org.offark.app.llm

import org.offark.app.data.QaText

/*
 * The phone's AI (F19, docs/ia/DISENO_IA.md), two simple uses since 30 nov 2026:
 *  - "Charlar con la IA": a chat on its own screen, from what the model knows, with a warning that it is very
 *    limited and must not be trusted for doses, medicines or emergencies ([LlmPromptBuilder.chat]);
 *  - "Preguntar o resumir con IA" on the text that is open (a guide, or a section of a library article): the
 *    model only sees that text, which stays on screen to check ([LlmPromptBuilder.aboutText]).
 * The old answer over passages searched in every guide ("Respuesta con IA" in "Pregunta a OffArk") is gone:
 * the model mixed passages (bleach for jerrycans given as the drinking-water dose). Pure Kotlin (JVM tests).
 */

/** What is sent to the model; [maxTokens] caps the answer. */
data class LlmPrompt(val system: String, val user: String, val lang: String, val maxTokens: Int = LlmPromptBuilder.MAX_TOKENS)

/** One exchange of the chat: what the person wrote and what the model answered. */
data class ChatTurn(val user: String, val ai: String)

/** A text the AI can be asked about: a guide or a library article, split by its headings. */
data class AiDoc(val title: String, val lang: String, val sections: List<AiSection>) {
    val chars: Int get() = sections.sumOf { it.heading.length + it.text.length + 2 }
    val isEmpty: Boolean get() = sections.all { it.text.isBlank() }

    /** The whole text, headings on their own line. */
    fun fullText(): String = sections.joinToString("\n\n") { s -> if (s.heading.isBlank()) s.text else s.heading + "\n" + s.text }.trim()
}

data class AiSection(val heading: String, val text: String)

/** Why the app does not ask the model at all. */
enum class LlmBlock {
    /** Health or first aid: the app sends to the guides instead. Never generated. */
    MEDICAL,
}

object LlmPromptBuilder {
    const val MAX_TOKENS = 320
    /** Summaries are a little longer. */
    const val SUMMARY_TOKENS = 400
    const val TEMPERATURE = 0.2f
    const val TOP_P = 0.9f
    /** Characters per token, low side for Spanish, French and Portuguese with the Qwen tokenizer (≈ 3.5–4). */
    const val CHARS_PER_TOKEN = 3.0
    /** Tokens of the instructions, the chat template and the question. */
    const val OVERHEAD_TOKENS = 300
    /** Characters of a question or chat message. */
    const val MAX_QUESTION_CHARS = 500

    /** Languages with their own prompt; the rest get the English one, asked to answer in their language. */
    val languages = setOf("es", "en", "fr", "pt")

    /**
     * Characters of text that fit a context of [contextTokens] next to the instructions, the question and the
     * answer: about 4,000 with 2,048 tokens (≈ 650 words), 10,200 with 4,096 (≈ 1,650 words).
     */
    fun textBudgetChars(contextTokens: Int): Int =
        ((contextTokens - SUMMARY_TOKENS - OVERHEAD_TOKENS).coerceAtLeast(256) * CHARS_PER_TOKEN).toInt()

    private fun languageName(lang: String) = when (lang) {
        "de" -> "German"; "it" -> "Italian"; "ca" -> "Catalan"; "ar" -> "Arabic"; "ru" -> "Russian"
        "uk" -> "Ukrainian"; "ro" -> "Romanian"; "zh" -> "Chinese"; "hi" -> "Hindi"
        else -> "English"
    }

    /** The fixed "I don't know" sentence for a question the text does not answer (also detected afterwards). */
    fun dontKnow(lang: String): String = when (lang) {
        "es" -> "No lo sé: no está en este texto."
        "fr" -> "Je ne sais pas : ce n'est pas dans ce texte."
        "pt" -> "Não sei: não está neste texto."
        else -> "I don't know: it is not in this text."
    }

    /**
     * Why not to generate for this question, or null when the model may answer: a health question gets the
     * guides, never a generated answer.
     */
    fun block(question: String, lang: String): LlmBlock? =
        if (LlmHealthWords.mentions(question, lang)) LlmBlock.MEDICAL else null

    /**
     * Guide categories that never get "Preguntar o resumir con IA": a summary there can turn a figure into a wrong
     * dose (on the test phone the 1.5B model summarised the water guide as "bleach at a dose of 5-6%"; 5-6% is the
     * bleach's strength, the dose is 2 drops per litre). The number check cannot see that: 5-6% is in the text.
     */
    val NO_AI_CATEGORIES = setOf("salud", "primeros_auxilios", "agua", "comida", "vulnerables", "mascotas")

    /**
     * Whether a whole text (a library article) is about health, doses or wild food, so the AI must not summarise
     * or answer about it: the title names a risky subject, a dose per litre/kilo appears, or risky words are
     * frequent (one passing mention in a long history article does not count).
     */
    fun blockText(doc: AiDoc): Boolean {
        if (LlmHealthWords.mentions(doc.title, doc.lang)) return true
        val text = doc.fullText()
        if (DOSE.containsMatchIn(buildString { text.forEach { append(QaText.fold(it)) } })) return true
        val words = QaText.words(text).size
        val hits = LlmHealthWords.count(text)
        return hits >= 5 && hits * 200 >= words
    }

    /** "2 gotas por litro", "5 ml/l", "10 mg per kg", "3 gouttes par litre"… on folded text. */
    private val DOSE = Regex(
        """\d+([.,]\d+)?\s*(gotas?|drops?|gouttes?|ml|mg|mcg|g|gramos?|grams?|cucharad\w*|teaspoons?|tablespoons?|cuilleres?|colheres?)\s*(\w+\s+){0,3}?(por|per|par|a cada|/)\s*(cada\s+)?(\d+\s*)?(litros?|liters?|litres?|l|kg|kilos?|galon\w*|gallons?)\b"""
    )

    // ------------------------------------------------------------------ chat

    private fun chatSystem(lang: String): String = when (lang) {
        "es" -> """Eres la IA sin conexión de OffArk, en un móvil sin internet. Conversa y responde con lo que sabes.
Reglas:
- Responde en español, claro, práctico y corto: 2 a 6 frases o pasos numerados.
- Si no lo sabes seguro, dilo con sencillez. No inventes datos.
- No des consejos médicos, dosis ni medicamentos: di que mire las guías de salud de OffArk.
- No des números de teléfono ni enlaces."""
        "fr" -> """Tu es l'IA hors ligne d'OffArk, sur un téléphone sans internet. Converse et réponds avec ce que tu sais.
Règles :
- Réponds en français, clairement, de façon pratique et brève : 2 à 6 phrases ou étapes numérotées.
- Si tu n'es pas sûr, dis-le simplement. N'invente pas de données.
- Ne donne pas de conseils médicaux, de doses ni de médicaments : dis de consulter les guides santé d'OffArk.
- Ne donne pas de numéros de téléphone ni de liens."""
        "pt" -> """Você é a IA offline do OffArk, num celular sem internet. Converse e responda com o que você sabe.
Regras:
- Responda em português, claro, prático e curto: 2 a 6 frases ou passos numerados.
- Se não tiver certeza, diga isso de forma simples. Não invente dados.
- Não dê conselhos médicos, doses nem remédios: diga para ver os guias de saúde do OffArk.
- Não dê números de telefone nem links."""
        else -> """You are OffArk's offline AI, on a phone without internet. Chat and answer with what you know.
Rules:
- Answer in ${languageName(lang)}, clearly, practically and briefly: 2 to 6 sentences or numbered steps.
- If you are not sure, say so plainly. Do not make up facts.
- Do not give medical advice, doses or medicines: say to check OffArk's health guides.
- Do not give phone numbers or links."""
    }

    private fun chatLabels(lang: String): Triple<String, String, String> = when (lang) {
        "es" -> Triple("CONVERSACIÓN HASTA AHORA", "Persona", "IA")
        "fr" -> Triple("CONVERSATION JUSQU'ICI", "Personne", "IA")
        "pt" -> Triple("CONVERSA ATÉ AGORA", "Pessoa", "IA")
        else -> Triple("CONVERSATION SO FAR", "Person", "AI")
    }

    /**
     * The chat prompt: the new [message] after the most recent turns of [history] that fit [budgetChars]
     * (the engine takes one system and one user message, so earlier turns go in as a short transcript).
     */
    fun chat(history: List<ChatTurn>, message: String, lang: String, budgetChars: Int): LlmPrompt {
        val msg = message.trim().take(MAX_QUESTION_CHARS)
        val (title, person, ai) = chatLabels(lang)
        val kept = ArrayList<String>()
        var used = msg.length
        for (t in history.asReversed()) {
            val line = "$person: ${t.user.trim()}\n$ai: ${t.ai.trim()}"
            if (used + line.length + 2 > budgetChars) break
            kept += line
            used += line.length + 2
        }
        val user = if (kept.isEmpty()) msg else buildString {
            append(title).append(":\n")
            kept.asReversed().forEach { append(it).append("\n\n") }
            append(person).append(": ").append(msg)
        }
        return LlmPrompt(chatSystem(lang), user, lang)
    }

    // ------------------------------------------------------------------ about a text

    private fun askSystem(lang: String): String = when (lang) {
        "es" -> """Eres la IA sin conexión de OffArk. Responde a la pregunta SOLO con la información del TEXTO que te doy.
Reglas:
- Si el texto no responde a la pregunta, contesta exactamente: "${dontKnow("es")}"
- No inventes datos, dosis ni cifras. Copia las cifras tal como aparecen en el texto.
- Responde en español, claro y corto: 2 a 5 frases o pasos numerados."""
        "fr" -> """Tu es l'IA hors ligne d'OffArk. Réponds à la question UNIQUEMENT avec les informations du TEXTE que je te donne.
Règles :
- Si le texte ne répond pas à la question, réponds exactement : "${dontKnow("fr")}"
- N'invente pas de données, de doses ni de chiffres. Recopie les chiffres tels qu'ils apparaissent dans le texte.
- Réponds en français, clairement et brièvement : 2 à 5 phrases ou étapes numérotées."""
        "pt" -> """Você é a IA offline do OffArk. Responda à pergunta SOMENTE com as informações do TEXTO que eu lhe dou.
Regras:
- Se o texto não responde à pergunta, responda exatamente: "${dontKnow("pt")}"
- Não invente dados, doses nem números. Copie os números exatamente como aparecem no texto.
- Responda em português, claro e curto: 2 a 5 frases ou passos numerados."""
        else -> """You are OffArk's offline AI. Answer the question ONLY with the information in the TEXT I give you.
Rules:
- If the text does not answer the question, reply exactly: "${dontKnow("en")}"
- Do not make up facts, doses or numbers. Copy numbers exactly as they appear in the text.
- Answer in ${languageName(lang)}, clearly and briefly: 2 to 5 sentences or numbered steps."""
    }

    private fun summarySystem(lang: String): String = when (lang) {
        "es" -> """Eres la IA sin conexión de OffArk. Resume el TEXTO que te doy.
Reglas:
- De 3 a 6 puntos cortos, con lo más importante y práctico.
- No añadas nada que no esté en el texto. Copia las cifras tal como aparecen.
- Responde en español."""
        "fr" -> """Tu es l'IA hors ligne d'OffArk. Résume le TEXTE que je te donne.
Règles :
- De 3 à 6 points courts, avec l'essentiel et le plus pratique.
- N'ajoute rien qui ne soit pas dans le texte. Recopie les chiffres tels qu'ils apparaissent.
- Réponds en français."""
        "pt" -> """Você é a IA offline do OffArk. Resuma o TEXTO que eu lhe dou.
Regras:
- De 3 a 6 pontos curtos, com o mais importante e prático.
- Não acrescente nada que não esteja no texto. Copie os números exatamente como aparecem.
- Responda em português."""
        else -> """You are OffArk's offline AI. Summarise the TEXT I give you.
Rules:
- 3 to 6 short points, with the most important and practical things.
- Do not add anything that is not in the text. Copy numbers exactly as they appear.
- Answer in ${languageName(lang)}."""
    }

    private fun textLabels(lang: String): Pair<String, String> = when (lang) {
        "es" -> "TEXTO" to "PREGUNTA"
        "fr" -> "TEXTE" to "QUESTION"
        "pt" -> "TEXTO" to "PERGUNTA"
        else -> "TEXT" to "QUESTION"
    }

    /**
     * Prompt about [text] (titled [title]): answers [question] from it alone, or summarises it when [question]
     * is null. [text] is cut to [budgetChars] at a sentence end ([clip]); [wasCut] says whether it will be.
     */
    fun aboutText(title: String, text: String, question: String?, lang: String, budgetChars: Int): LlmPrompt {
        val (label, q) = textLabels(lang)
        val user = buildString {
            append(label)
            if (title.isNotBlank()) append(" (").append(title.trim()).append(')')
            append(":\n").append(clip(text, budgetChars)).append('\n')
            if (question != null) append('\n').append(q).append(": ").append(question.trim().take(MAX_QUESTION_CHARS))
        }
        return if (question == null) LlmPrompt(summarySystem(lang), user, lang, SUMMARY_TOKENS) else LlmPrompt(askSystem(lang), user, lang)
    }

    /** [text] does not fit [budgetChars] and [aboutText] will use only its beginning. */
    fun wasCut(text: String, budgetChars: Int): Boolean = text.trim().length > budgetChars

    /** [text] cut at about [max] characters, at a sentence or word end. */
    fun clip(text: String, max: Int): String {
        val t = text.trim()
        if (t.length <= max) return t
        val cut = t.take(max)
        val sentence = cut.lastIndexOfAny(charArrayOf('.', '\n', '!', '?'))
        return if (sentence > max / 2) cut.substring(0, sentence + 1).trim() else cut.substringBeforeLast(' ').trim() + "…"
    }

    /** [doc] does not fit [budgetChars] whole: the person picks one of its sections. */
    fun sectionsNeeded(doc: AiDoc, budgetChars: Int): Boolean = doc.chars > budgetChars && doc.sections.size > 1
}

/**
 * Health words in the question itself (the passages may come from a non-health guide, e.g. "cut" in a tools
 * guide while the person asks about a cut on the arm). Folded like the Q&A index (lowercase, no accents) and
 * matched by word prefix, in the four app languages: any hit blocks generation.
 */
object LlmHealthWords {
    private val prefixes = listOf(
        // es
        "herid", "sangr", "hemorrag", "quemad", "fractur", "hueso", "dolor", "fiebre", "medic", "pastill", "dosis",
        "infecc", "vomit", "diarre", "desmay", "inconscien", "respir", "rcp", "reanim", "infart", "ictus", "convuls",
        "alergi", "picadur", "mordedur", "venen", "intoxic", "embaraz", "parto", "bebe", "hipotermi", "golpe de calor",
        "deshidrat", "suero", "antibiot", "insulin", "diabet", "asma", "torniquet", "venda", "atragant", "ahog",
        "salud", "enferm", "sintom", "primeros auxilios", "ibuprof", "paracetam", "aspirin",
        "me queme", "se quemo", "me he quemado", "me corte", "se corto", "me he cortado",
        // en
        "wound", "bleed", "blood", "burn", "fractur", "broken bone", "pain", "fever", "medicin", "pill", "dose",
        "infect", "vomit", "diarrh", "faint", "unconscious", "breath", "cpr", "heart attack", "stroke", "seizure",
        "allerg", "sting", "bite", "poison", "pregnan", "labor", "baby", "hypotherm", "heatstroke", "heat stroke",
        "dehydrat", "antibiot", "diabet", "asthma", "tourniquet", "bandage", "chok", "drown", "health", "sick",
        "symptom", "first aid", "injur", "hurt",
        // fr
        "bless", "saign", "brulur", "douleur", "fievre", "medica", "comprim", "inconscient", "respir", "crise card",
        "avc", "convuls", "allergi", "piqur", "morsur", "empoison", "enceinte", "accouch", "bebe", "hypotherm",
        "deshydrat", "garrot", "pansement", "etouff", "noye", "sante", "malad", "symptom", "premiers secours",
        // pt
        "ferid", "sangr", "hemorrag", "queimad", "fratur", "dor", "febre", "remedi", "medica", "comprimid",
        "desmai", "inconscien", "respir", "infart", "avc", "convuls", "alergi", "picad", "mordid", "venen",
        "intoxic", "gravid", "parto", "bebe", "hipoterm", "desidrat", "soro", "torniquet", "curativ", "engasg",
        "afog", "saude", "doen", "sintom", "primeiros socorros",
        // Doses that are not medicine but where a wrong number poisons: water treatment (bleach, chlorine, iodine,
        // drops per litre) and wild food (mushrooms, edible plants). A 1.5B model mixed these up on the test phone.
        "lejia", "clor", "hipoclorit", "yodo", "potabiliz", "gota", "seta", "hongo", "comestibl",
        "bleach", "chlorin", "iodin", "hypochlor", "purif", "drop", "mushroom", "toadstool", "edible",
        "javel", "chlore", "iode", "potabilis", "goutte", "champignon",
        "lixivia", "agua sanitaria", "iodo", "cogumel", "comestiv",
    ).distinct()

    /**
     * Short words that must match whole (a prefix would catch too much: "dor" in "dormir", "bebe" in "beber",
     * "bite" in "bitumen", "pill" in "pillow", "drop" in "dropdown", "gota" in "gotas" is fine but not "gotera").
     */
    private val whole = setOf("dor", "avc", "rcp", "cpr", "pill", "pain", "sick", "hurt", "bite", "soro", "dose", "parto", "labor", "bebe", "drop", "gota", "iode", "iodo", "yodo", "seta")

    /** How many words of [text] are health, dose or wild-food words (same rules as [mentions]). */
    fun count(text: String): Int {
        val words = QaText.words(text).map { it.first }
        var n = 0
        for ((i, w) in words.withIndex()) {
            val next = words.getOrNull(i + 1)
            if (prefixes.any { p ->
                    if (' ' in p) next != null && "$w $next".startsWith(p)
                    else if (p in whole) w == p || w == p + "s"
                    else w.startsWith(p)
                }) n++
        }
        return n
    }

    fun mentions(question: String, lang: String): Boolean {
        val words = QaText.words(question).map { it.first }
        if (words.isEmpty()) return false
        val joined = " " + words.joinToString(" ") + " "
        for (p in prefixes) {
            if (' ' in p) {
                if (joined.contains(" $p")) return true
            } else if (p in whole) {
                if (words.any { it == p || it == p + "s" }) return true
            } else if (words.any { it.startsWith(p) }) return true
        }
        return false
    }
}

/** Checks of a finished answer about a text: hide it when it fails. */
object LlmCheck {
    /** The model said it does not know (the fixed sentence, or a close variant). */
    fun isRefusal(answer: String, lang: String): Boolean {
        val a = fold(answer)
        val fixed = fold(LlmPromptBuilder.dontKnow(lang)).substringBefore(':').trim()
        return a.startsWith(fixed) || listOf("no lo se", "i don't know", "i dont know", "je ne sais pas", "nao sei").any { a.startsWith(it) }
    }

    /**
     * Numbers in [answer] that are not in [source] (doses, drops per litre, minutes...): the typical invention
     * of small models. List numbers ("1." "2)") at the start of a line are ignored.
     */
    fun unsupportedNumbers(answer: String, source: String): List<String> {
        val known = numbers(source).toHashSet()
        val body = answer.lines().joinToString("\n") { line ->
            line.replace(Regex("""^\s*\d{1,2}\s*[.)]\s+"""), "").replace(Regex("""\[\d{1,2}]"""), "")
        }
        return numbers(body).filter { it !in known }.distinct()
    }

    private val number = Regex("""\d+(?:[.,]\d+)?""")

    /** Numbers of [text], normalised ("1,5" = "1.5"). */
    fun numbers(text: String): List<String> = number.findAll(text).map { it.value.replace(',', '.').trimEnd('.') }.toList()

    private fun fold(s: String): String = buildString { s.trim().forEach { append(QaText.fold(it)) } }.replace('’', '\'')
}
