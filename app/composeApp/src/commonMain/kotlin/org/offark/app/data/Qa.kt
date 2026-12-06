package org.offark.app.data

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import org.jetbrains.compose.resources.ExperimentalResourceApi
import org.offark.app.generated.resources.Res
import kotlin.math.ln

/*
 * "Pregunta a OffArk" (F18): answers a question in plain words with the best passages of the guides.
 * No model, no network: tools/build-content.mjs cuts every guide into its "## " sections
 * (files/content/qa-<lang>.json); here they are tokenised (lowercase, no accents, stopwords out,
 * light stemming) and ranked with BM25. Synonyms (data/ia-sinonimos.yaml) widen the question.
 * Evaluated by QaEvalTest against docs/ia/preguntas-eval.yaml.
 */

@Serializable
data class QaChunk(val g: String, val h: String, val t: String, val k: List<List<String>> = emptyList())

@Serializable
data class QaFile(
    val lang: String = "es",
    val syn: List<List<String>> = emptyList(),
    val chunks: List<QaChunk> = emptyList(),
    val warn: Map<String, String> = emptyMap(),
)

/** A tool link found in a guide: `label` as written there, `href` = `tool:…`. */
data class QaTool(val label: String, val href: String)

data class QaPassage(
    val guide: Guide,
    val heading: String,
    /** 2–4 sentences of the section, one per line. */
    val excerpt: String,
    /** The whole section (plain text): the context given to a local model (F19, docs/ia/DISENO_IA.md). */
    val text: String,
    /** Character ranges of [excerpt] that match the question (shown in bold). */
    val highlights: List<IntRange>,
    val tools: List<QaTool>,
    /** Health guide (first aid, "salud", or marked for review): the answer carries the health warning. */
    val medical: Boolean,
    /** Text of the guide's "⚠️" section(s), for health guides only. */
    val warning: String?,
    val score: Double,
)

data class QaAnswer(val passages: List<QaPassage>, val tools: List<QaTool>) {
    val isEmpty get() = passages.isEmpty()
}

/** Text folding, stopwords and light stemming, shared by passages and questions. */
object QaText {
    private val es = setOf(
        "a", "al", "algo", "algun", "alguna", "alguno", "algunos", "ante", "antes", "asi", "aun", "bien", "cada", "como",
        "con", "contra", "cual", "cuales", "cuando", "cuanto", "cuanta", "cuantos", "cuantas", "de", "del", "desde", "donde",
        "dos", "durante", "e", "el", "ella", "ellas", "ellos", "en", "entre", "era", "es", "esa", "esas", "ese", "eso",
        "esos", "esta", "estan", "estar", "estas", "este", "esto", "estos", "estoy", "fue", "ha", "hace", "hacer", "hacia",
        "hago", "han", "hasta", "hay", "he", "la", "las", "le", "les", "lo", "los", "mas", "me", "mi", "mis", "mucho",
        "muy", "nada", "ni", "no", "nos", "nosotros", "o", "os", "otra", "otro", "para", "pero", "poco", "por", "porque",
        "puede", "pueden", "puedo", "que", "quien", "se", "sea", "ser", "si", "sin", "sobre", "son", "su", "sus", "tambien",
        "te", "tengo", "tiene", "tienen", "toda", "todo", "todos", "tu", "tus", "un", "una", "uno", "unos", "unas", "usted",
        "y", "ya", "yo", "debo", "debe", "deberia", "hacemos", "hago", "mejor", "manera", "forma", "alguien", "esta", "mio",
        "mia", "nuestro", "nuestra", "vez", "veces", "pasa", "pasar", "ocurre", "quiero", "necesito", "sirve", "queda",
    )
    private val en = setOf(
        "a", "about", "after", "all", "an", "and", "any", "are", "as", "at", "be", "been", "before", "best", "but", "by",
        "can", "could", "do", "does", "doing", "for", "from", "get", "got", "had", "has", "have", "he", "her", "his", "how",
        "i", "if", "in", "into", "is", "it", "its", "just", "me", "my", "no", "not", "of", "on", "or", "our", "out", "should",
        "she", "so", "some", "someone", "somebody", "than", "that", "the", "their", "them", "then", "there", "these",
        "they", "this", "to", "too", "up", "us", "use", "very", "was", "way", "we", "what", "when", "where", "which",
        "while", "who", "why", "will", "with", "without", "would", "you", "your", "need", "want", "happens", "keep",
        "make", "much", "many", "much", "long", "s", "t", "don", "doesn", "i'm", "im",
    )
    private val fr = setOf(
        "au", "aux", "avec", "ce", "ces", "cet", "cette", "comme", "comment", "dans", "de", "des", "du", "elle", "elles",
        "en", "est", "et", "etre", "eu", "il", "ils", "je", "la", "le", "les", "leur", "leurs", "lui", "ma", "mais", "me",
        "mes", "moi", "mon", "ne", "nous", "on", "ou", "par", "pas", "pour", "qu", "que", "qui", "quoi", "quand", "sa",
        "se", "ses", "si", "son", "sont", "sur", "ta", "te", "tes", "toi", "ton", "tu", "un", "une", "vos", "votre", "vous",
        "faire", "fait", "faut", "dois", "doit", "peut", "peux", "puis", "veux", "avoir", "ai", "as", "avez", "ont", "suis",
        "etes", "y", "ca", "cela", "tres", "plus", "moins", "bien", "tout", "tous", "toute", "toutes", "quel", "quelle",
        "quels", "quelles", "ou", "lorsque", "aussi", "meilleur", "facon", "maniere", "quelqu", "quelque", "chose", "besoin",
    )
    private val pt = setOf(
        "a", "ao", "aos", "as", "com", "como", "da", "das", "de", "do", "dos", "e", "ela", "elas", "ele", "eles", "em",
        "entre", "era", "esta", "estao", "estar", "este", "esse", "essa", "isso", "isto", "eu", "ha", "la", "lhe", "mais",
        "mas", "me", "meu", "minha", "muito", "na", "nas", "nao", "nem", "no", "nos", "num", "numa", "o", "os", "ou",
        "para", "pela", "pelo", "por", "pra", "qual", "quando", "que", "quem", "se", "sem", "ser", "seu", "sua", "so",
        "tambem", "te", "tem", "tenho", "ter", "um", "uma", "uns", "umas", "voce", "voces", "ja", "fazer", "faz", "devo",
        "deve", "pode", "posso", "quero", "preciso", "melhor", "jeito", "forma", "alguem", "algo", "coisa", "acontece",
    )
    private val accents = mapOf(
        'á' to 'a', 'à' to 'a', 'ä' to 'a', 'â' to 'a', 'ã' to 'a', 'é' to 'e', 'è' to 'e', 'ë' to 'e', 'ê' to 'e',
        'í' to 'i', 'ì' to 'i', 'ï' to 'i', 'î' to 'i', 'ó' to 'o', 'ò' to 'o', 'ö' to 'o', 'ô' to 'o', 'õ' to 'o',
        'ú' to 'u', 'ù' to 'u', 'ü' to 'u', 'û' to 'u', 'ñ' to 'n', 'ç' to 'c',
    )

    fun fold(c: Char): Char = c.lowercaseChar().let { accents[it] ?: it }

    /** Words of [s] with their character ranges (letters and digits; everything else separates). */
    fun words(s: String): List<Pair<String, IntRange>> {
        val out = ArrayList<Pair<String, IntRange>>()
        var i = 0
        while (i < s.length) {
            if (!s[i].isLetterOrDigit()) { i++; continue }
            val start = i
            val sb = StringBuilder()
            while (i < s.length && s[i].isLetterOrDigit()) { sb.append(fold(s[i])); i++ }
            out += sb.toString() to (start until i)
        }
        return out
    }

    fun isStop(w: String, lang: String) = w.length < 2 || w in when (lang) { "en" -> en; "fr" -> fr; "pt" -> pt; else -> es }

    /** Term for [w] (already folded) or null for a stopword. */
    fun term(w: String, lang: String): String? = if (isStop(w, lang)) null else stem(w, lang)

    fun terms(s: String, lang: String): List<String> = words(s).mapNotNull { term(it.first, lang) }

    fun stem(w: String, lang: String): String = when (lang) {
        "en" -> stemEn(w)
        "fr" -> stemSuffix(w, frSuffixes)
        "pt" -> stemSuffix(w, ptSuffixes)
        else -> stemEs(w)
    }

    /** Languages with their own stopwords and stemming (others: fold only, Spanish rules as before). */
    val analysed = setOf("es", "en", "fr", "pt")

    // Light suffix stripping, like [stemEs]: plural, gender and the commonest verb/noun endings
    private val frSuffixes = listOf(
        "issements", "issement", "ations", "ation", "ements", "ement", "ments", "ment", "euses", "euse", "eux",
        "antes", "ante", "ants", "ant", "ees", "ee", "es", "er", "ez", "ir", "e", "s", "x",
    )
    private val ptSuffixes = listOf(
        "amentos", "imentos", "amento", "imento", "acoes", "icoes", "acao", "icao", "mente",
        "ando", "endo", "indo", "adas", "idas", "ados", "idos", "ada", "ida", "ado", "ido",
        "ar", "er", "ir", "as", "es", "os", "a", "e", "o", "s",
    )

    private fun stemSuffix(w: String, suffixes: List<String>): String {
        if (w.any { it.isDigit() }) return w
        for (suf in suffixes) if (w.endsWith(suf) && w.length - suf.length >= 3) return w.dropLast(suf.length)
        return w
    }

    private val esSuffixes = listOf(
        "amientos", "imientos", "amiento", "imiento", "aciones", "iciones", "acion", "icion", "mente",
        "ando", "iendo", "adas", "idas", "ados", "idos", "ada", "ida", "ado", "ido",
        "ar", "er", "ir", "as", "es", "os", "a", "e", "o", "s",
    )

    /**
     * Stem-changing verbs common in survival questions ("¿cómo hiervo…?", "se cuece", "no enciende"): their
     * irregular forms share no stem with the infinitive the guides use, so they are mapped to it first.
     */
    private val esIrregular: Map<String, String> = buildMap {
        fun add(inf: String, vararg stems: String) {
            for (st in stems) for (end in listOf("o", "a", "as", "an", "e", "es", "en")) put(st + end, inf)
        }
        add("hervir", "hierv")
        add("cocer", "cuez", "cuec")
        add("encender", "enciend")
        add("calentar", "calient")
        add("perder", "pierd")
        add("cerrar", "cierr")
        add("mover", "muev")
        add("dormir", "duerm")
        add("morder", "muerd")
        add("soltar", "suelt")
        add("colgar", "cuelg")
        add("probar", "prueb")
    }

    private val esEnclitic = Regex("^(.+(?:ar|er|ir))(?:selas|selos|sela|selo|las|los|les|nos|la|lo|le|se|me|te)$")

    /**
     * [w] before stemming, with Spanish irregular verb forms and joined pronouns resolved ("hiervo" -> hervir,
     * "beberla" -> beber); other languages as is.
     */
    fun base(w: String, lang: String): String = if (lang in setOf("en", "fr", "pt")) w else baseEs(w)

    private fun baseEs(w: String): String {
        val s = esIrregular[w] ?: w
        // Pronouns joined to an infinitive: "beberla", "hervirlo", "quitarse" -> beber, hervir, quitar
        val m = esEnclitic.find(s) ?: return s
        return if (m.groupValues[1].length >= 5) m.groupValues[1] else s
    }

    private fun stemEs(w: String): String {
        if (w.any { it.isDigit() }) return w
        var s = baseEs(w)
        if (s.endsWith("ces") && s.length > 4) s = s.dropLast(3) + "z"
        for (suf in esSuffixes) if (s.endsWith(suf) && s.length - suf.length >= 3) return s.dropLast(suf.length)
        return s
    }

    private fun stemEn(w: String): String {
        if (w.any { it.isDigit() }) return w
        var s = w
        when {
            s.endsWith("ies") && s.length > 4 -> s = s.dropLast(3) + "y"
            s.endsWith("ied") && s.length > 4 -> s = s.dropLast(3) + "y"
            s.endsWith("sses") -> s = s.dropLast(2)
            s.endsWith("ches") || s.endsWith("shes") || s.endsWith("xes") -> s = s.dropLast(2)
            s.endsWith("s") && !s.endsWith("ss") && !s.endsWith("us") && s.length > 3 -> s = s.dropLast(1)
        }
        var verb = false
        when {
            s.endsWith("ing") && s.length > 5 -> { s = s.dropLast(3); verb = true }
            s.endsWith("ed") && s.length > 4 && !s.endsWith("eed") -> { s = s.dropLast(2); verb = true }
            s.endsWith("ly") && s.length > 5 -> s = s.dropLast(2)
        }
        // stopping -> stopp -> stop (not after vowels: bleed, and not -ll/-ss/-zz)
        if (verb && s.length > 3 && s[s.lastIndex] == s[s.lastIndex - 1] && s.last() !in "aeiouylsz") s = s.dropLast(1)
        if (s.endsWith("e") && s.length > 4) s = s.dropLast(1)
        return s
    }
}

/** BM25 over the guide sections of one language (plus fallback-language guides). */
class QaIndex(private val library: Library, files: List<QaFile>) {
    private class Doc(val chunk: QaChunk, val guide: Guide, val tf: Map<String, Int>, val len: Int, val lang: String)

    private val docs: List<Doc>
    private val df = HashMap<String, Int>()
    private val avgLen: Double
    private val synonyms = HashMap<String, MutableSet<String>>()
    private val warnings = HashMap<String, String>()
    private val guideTools = HashMap<String, MutableList<QaTool>>()
    /** Head term of each category's name ("Agua" -> {agua}): a question naming the category leans to its guides. */
    private val categoryTerms: Map<String, Set<String>>

    init {
        val byLang = files.associateBy { it.lang }
        val list = ArrayList<Doc>()
        for (f in files) {
            val lang = f.lang
            for (grp in f.syn) {
                val stems = grp.mapNotNull { w -> QaText.words(w).firstOrNull()?.first?.let { QaText.stem(it, lang) } }.toSet()
                for (s in stems) synonyms.getOrPut("$lang:$s") { mutableSetOf() } += stems - s
            }
        }
        for (g in library.guides) {
            val file = byLang[g.lang] ?: continue
            file.warn[g.id]?.let { warnings[g.id] = it }
        }
        val guidesByLang = library.guides.associateBy { it.lang + ":" + it.id }
        for (f in files) for (c in f.chunks) {
            val g = guidesByLang[f.lang + ":" + c.g] ?: continue
            // Fields: guide title ×3, tags ×2, section heading ×2, text ×1 (a cheap BM25F)
            val tf = HashMap<String, Int>()
            var len = 0
            fun add(text: String, weight: Int) {
                for (t in QaText.terms(text, f.lang)) { tf[t] = (tf[t] ?: 0) + weight; len += weight }
            }
            add(g.title, 3); add(g.tags.joinToString(" "), 2); add(c.h, 2); add(c.t, 1)
            list += Doc(c, g, tf, len, f.lang)
            for (t in tf.keys) df[t] = (df[t] ?: 0) + 1
            for (k in c.k) if (k.size >= 2) {
                val tools = guideTools.getOrPut(g.id) { mutableListOf() }
                if (tools.none { it.href == k[1] }) tools += QaTool(k[0], k[1])
            }
        }
        docs = list
        val qLang = library.lang.takeIf { it in QaText.analysed } ?: "es"
        // Only the head word: "Fire, heat & power" is about fire; "power is out" belongs to the blackout guide.
        categoryTerms = library.categories.associate { it.id to QaText.terms(it.name, qLang).take(1).toSet() }
        avgLen = if (list.isEmpty()) 1.0 else list.sumOf { it.len }.toDouble() / list.size
    }

    val size get() = docs.size

    /**
     * Question words, each with the terms that count for it: the word itself (weight 1.0) and its
     * synonyms ([SYN_WEIGHT]). A word scores once, through its best term, so a long synonym group cannot
     * outweigh the other words of the question.
     */
    fun queryWords(question: String): List<Map<String, Double>> {
        val lang = library.lang.takeIf { it in QaText.analysed } ?: "es"
        val words = QaText.terms(question, lang).distinct()
        return words.map { t ->
            val alts = LinkedHashMap<String, Double>()
            alts[t] = 1.0
            for (s in synonyms["$lang:$t"].orEmpty()) if (s !in words) alts[s] = SYN_WEIGHT
            alts
        }
    }

    /** All terms searched for [question], with their weights (for tests and highlighting). */
    fun queryTerms(question: String): Map<String, Double> {
        val out = LinkedHashMap<String, Double>()
        for (w in queryWords(question)) for ((t, v) in w) out[t] = maxOf(out[t] ?: 0.0, v)
        return out
    }

    private fun idf(t: String): Double {
        val n = df[t] ?: return 0.0
        return ln(1.0 + (docs.size - n + 0.5) / (n + 0.5))
    }

    private fun scoreAll(q: List<Map<String, Double>>): List<Pair<Doc, Double>> {
        val k1 = 1.2
        val b = 0.6
        val idfs = HashMap<String, Double>()
        for (w in q) for (t in w.keys) idfs[t] = idf(t)
        val res = ArrayList<Pair<Doc, Double>>()
        for (d in docs) {
            var s = 0.0
            var matched = 0
            val norm = k1 * (1 - b + b * d.len / avgLen)
            for (w in q) {
                var best = 0.0
                var direct = false
                for ((t, weight) in w) {
                    val f = d.tf[t] ?: continue
                    val v = weight * idfs.getValue(t) * (f * (k1 + 1)) / (f + norm)
                    if (v > best) best = v
                    if (weight >= 1.0) direct = true
                }
                if (direct) matched++
                s += best
            }
            if (s <= 0) continue
            // Words that name the guide's category ("agua" -> Agua): a short question about a topic should
            // open with that topic's guides, not with a short section elsewhere that repeats the word
            // ("Agua reutilizada" in the garden guide). Scaled by the share of such words in the question.
            val cat = categoryTerms[d.guide.category].orEmpty()
            val catWords = if (cat.isEmpty()) 0 else q.count { w -> w.keys.first() in cat }
            res += d to s * (1.0 + 0.15 * matched) * (1.0 + CATEGORY_BOOST * catWords / q.size)
        }
        res.sortByDescending { it.second }
        return res
    }

    /** Guides ranked for [question] (best section first): what the eval set measures. */
    fun rankGuides(question: String, limit: Int = 3): List<String> {
        val ranked = scoreAll(queryWords(question))
        val best = LinkedHashMap<String, Double>()
        val second = HashMap<String, Double>()
        for ((d, s) in ranked) {
            val id = d.guide.id
            if (id !in best) best[id] = s else if (id !in second) second[id] = s
        }
        return best.entries.map { it.key to it.value + 0.25 * (second[it.key] ?: 0.0) }
            .sortedByDescending { it.second }.take(limit).map { it.first }
    }

    /** Best passages for [question]: at most [limit], two per guide, and none far below the best one. */
    fun ask(question: String, limit: Int = 5): QaAnswer {
        val words = queryWords(question)
        if (words.isEmpty()) return QaAnswer(emptyList(), emptyList())
        val q = queryTerms(question)
        val ranked = scoreAll(words)
        val top = ranked.firstOrNull()?.second ?: return QaAnswer(emptyList(), emptyList())
        val perGuide = HashMap<String, Int>()
        val picked = ArrayList<Pair<Doc, Double>>()
        for ((d, s) in ranked) {
            if (picked.size >= limit || s < top * 0.35) break
            val n = perGuide[d.guide.id] ?: 0
            if (n >= 2) continue
            perGuide[d.guide.id] = n + 1
            picked += d to s
        }
        val passages = picked.map { (d, s) ->
            val (excerpt, marks) = excerpt(d.chunk.t, q.keys, d.lang)
            QaPassage(
                guide = d.guide,
                heading = d.chunk.h,
                excerpt = excerpt,
                text = d.chunk.t,
                highlights = marks,
                tools = d.chunk.k.filter { it.size >= 2 }.map { QaTool(it[0], it[1]) },
                medical = isMedical(d.guide),
                warning = if (isMedical(d.guide)) warnings[d.guide.id] else null,
                score = s,
            )
        }
        val tools = LinkedHashMap<String, QaTool>()
        for (p in passages) for (t in p.tools) tools.getOrPut(t.href) { t }
        for (p in passages) for (t in guideTools[p.guide.id].orEmpty()) tools.getOrPut(t.href) { t }
        return QaAnswer(passages, tools.values.take(6))
    }

    companion object {
        private const val MAX_EXCERPT = 420

        /** Guides whose passages always carry the health warning (and their own "⚠️" lines). */
        fun isMedical(g: Guide) = g.showsHealthWarning || g.category == "salud"
        const val SYN_WEIGHT = 0.7
        /** Extra weight (at most) for sections of the category the question names; see [scoreAll]. */
        const val CATEGORY_BOOST = 0.5

        /** 2–4 consecutive sentences of [text] with the most question terms, and the ranges to highlight. */
        fun excerpt(text: String, terms: Set<String>, lang: String): Pair<String, List<IntRange>> {
            val units = text.split('\n').flatMap { line -> splitSentences(line) }.filter { it.isNotBlank() }
            if (units.isEmpty()) return "" to emptyList()
            val unitTerms = units.map { u -> QaText.words(u).mapNotNull { QaText.term(it.first, lang) }.filter { it in terms }.toSet() }
            var bestStart = 0
            var bestEnd = 0
            var bestScore = -1.0
            for (start in units.indices) {
                var len = 0
                val seen = HashSet<String>()
                for (end in start until minOf(units.size, start + 4)) {
                    len += units[end].length
                    if (end > start && len > MAX_EXCERPT) break
                    seen += unitTerms[end]
                    // distinct terms first; a bit for each extra sentence (up to 2) so a lone line is not preferred
                    val score = seen.size * 10.0 + unitTerms[start].size + (if (end - start < 2) (end - start) * 0.5 else 0.0)
                    if (score > bestScore) { bestScore = score; bestStart = start; bestEnd = end }
                }
            }
            var out = units.subList(bestStart, bestEnd + 1).joinToString("\n")
            if (out.length > MAX_EXCERPT + 80) out = out.take(MAX_EXCERPT).substringBeforeLast(' ') + "…"
            val marks = QaText.words(out).filter { (w, _) -> QaText.term(w, lang)?.let { it in terms } == true }.map { it.second }
            return out to marks
        }

        private fun splitSentences(line: String): List<String> {
            if (line.length < 160) return listOf(line.trim())
            val out = ArrayList<String>()
            var start = 0
            var i = 0
            while (i < line.length) {
                val c = line[i]
                if ((c == '.' || c == '!' || c == '?') && i + 1 < line.length && line[i + 1] == ' ' &&
                    i + 2 < line.length && line[i + 2].isUpperCase()
                ) {
                    out += line.substring(start, i + 1).trim()
                    start = i + 2
                }
                i++
            }
            if (start < line.length) out += line.substring(start).trim()
            return out
        }
    }
}

@OptIn(ExperimentalResourceApi::class)
object QaRepository {
    private val json = Json { ignoreUnknownKeys = true }
    private val files = HashMap<String, QaFile>()
    private var cached: Pair<Library, QaIndex>? = null

    suspend fun file(lang: String): QaFile =
        files[lang] ?: runCatching {
            json.decodeFromString<QaFile>(Res.readBytes("files/content/qa-$lang.json").decodeToString())
        }.getOrDefault(QaFile(lang)).also { files[lang] = it }

    /** Index for [library]: its language plus the fallback language if some guides come from it. */
    suspend fun index(library: Library): QaIndex {
        cached?.let { (lib, idx) -> if (lib === library) return idx }
        val langs = library.guides.map { it.lang }.distinct()
        val idx = QaIndex(library, langs.map { file(it) })
        cached = library to idx
        return idx
    }
}
