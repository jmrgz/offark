package org.offark.app.data

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import org.jetbrains.compose.resources.ExperimentalResourceApi
import org.offark.app.generated.resources.Res

@Serializable
data class Category(val id: String, val icon: String = "", val name: String = id)

@Serializable
data class UsbRef(val kind: String = "", val ref: String = "") {
    /** The library ("campo_es" in "campo_es#files/inta-gallinas.pdf"). */
    val library: String get() = ref.substringBefore('#').trim()
    /** A document inside it ("files/inta-gallinas.pdf"), or "" for the whole library. */
    val doc: String get() = ref.substringAfter('#', "").trim()
}

@Serializable
data class Guide(
    val id: String,
    val category: String,
    val priority: String = "P2",
    val title: String,
    val tags: List<String> = emptyList(),
    val type: String = "guide",
    @SerialName("read_time") val readTime: Int = 0,
    val review: String = "pending",
    @SerialName("review_required") val reviewRequired: Boolean = false,
    val sources: List<String> = emptyList(),
    val usb: List<UsbRef> = emptyList(),
    val path: String,
    val slug: String = path.substringAfterLast('/').removeSuffix(".md"),
) {
    /** Health-related guides carry a fixed warning banner (no medical reviewer: see docs/BACKLOG.md). */
    val showsHealthWarning: Boolean get() = category == "primeros_auxilios" || reviewRequired

    /** Language the file is written in (first path segment). */
    val lang: String get() = path.substringBefore('/')
}

@Serializable
data class LangIndex(
    val categories: List<Category> = emptyList(),
    val guides: List<Guide> = emptyList(),
    val tips: List<Tip> = emptyList(),
)

@Serializable
data class Tip(val id: String = "", val category: String = "", val text: String)

@Serializable
data class ContentIndex(
    val languages: List<String> = listOf("es", "en", "fr", "pt"),
    val fallback: String = "en",
    val lang: Map<String, LangIndex> = emptyMap(),
)

/** Guides visible for one UI language: native guides + fallback-language guides missing in it. */
class Library(val lang: String, val categories: List<Category>, val guides: List<Guide>, val tips: List<Tip> = emptyList()) {
    private val byId = guides.associateBy { it.id }
    private val byPath = guides.associateBy { it.path }
    fun guide(id: String): Guide? = byId[id]
    fun guidesIn(category: String): List<Guide> =
        guides.filter { it.category == category }.sortedWith(compareBy({ it.priority }, { it.title }))
    fun hasGuides(category: String) = guides.any { it.category == category }
    fun category(id: String): Category? = categories.firstOrNull { it.id == id }

    fun tipsIn(category: String): List<Tip> = tips.filter { it.category == category }

    /** Tip of the day: deterministic for a given local date. */
    fun tipOfTheDay(epochDay: Long): Tip? =
        if (tips.isEmpty()) null else tips[((epochDay % tips.size + tips.size) % tips.size).toInt()]

    /** Guide by id or by file slug (as used in ```decision results), e.g. "evacuar-a-pie". */
    fun resolveSlug(ref: String): Guide? {
        val r = ref.trim().removeSuffix(".md").substringAfterLast('/')
        return byId[r] ?: guides.firstOrNull { it.lang == lang && it.slug == r }
            ?: guides.firstOrNull { it.slug == r } ?: guides.firstOrNull { it.id.endsWith("-$r") }
    }

    /** Resolves a relative Markdown link from [from] (e.g. "rcp-adulto.md", "../agua/x.md"). */
    fun resolveLink(from: Guide, href: String): Guide? {
        val clean = href.substringBefore('#').substringBefore('?')
        if (!clean.endsWith(".md")) return null
        val target = ContentRepository.resolvePath(from.path, clean)
        val rel = target.substringAfter('/') // drop language segment
        return byPath["$lang/$rel"] ?: guides.firstOrNull { it.path.substringAfter('/') == rel }
            ?: guides.firstOrNull { it.path.substringAfterLast('/') == rel.substringAfterLast('/') }
    }
}

data class SearchHit(val guide: Guide, val snippet: String, val score: Int)

@OptIn(ExperimentalResourceApi::class)
object ContentRepository {
    private const val ROOT = "files/content/"
    private val json = Json { ignoreUnknownKeys = true; isLenient = true }
    private var index: ContentIndex? = null
    private val bodies = mutableMapOf<String, String>()
    private val svgCache = mutableMapOf<String, String>()
    private val svgMaps = mutableMapOf<String, JsonObject?>()

    suspend fun index(): ContentIndex =
        index ?: json.decodeFromString<ContentIndex>(Res.readBytes(ROOT + "index.json").decodeToString()).also { index = it }

    suspend fun library(lang: String): Library {
        val idx = index()
        val primary = idx.lang[lang] ?: LangIndex()
        val fb = idx.lang[idx.fallback] ?: LangIndex()
        val ids = primary.guides.map { it.id }.toSet()
        val guides = primary.guides + if (lang == idx.fallback) emptyList() else fb.guides.filter { it.id !in ids }
        val categories = primary.categories.ifEmpty { fb.categories }
        val tips = primary.tips.ifEmpty { fb.tips }
        return Library(lang, categories, guides, tips)
    }

    suspend fun body(guide: Guide): String =
        bodies[guide.path] ?: runCatching { Res.readBytes(ROOT + guide.path).decodeToString() }
            .getOrDefault("").also { bodies[guide.path] = it }

    /** Loads an SVG referenced from a guide and replaces its data-i18n texts for [lang]. */
    suspend fun translatedSvg(fromGuide: Guide, src: String, lang: String): String? {
        // "_assets" is published as "assets" (Android packaging drops "_" directories)
        val path = resolvePath(fromGuide.path, src).let { if (it.startsWith("_assets/")) "assets/" + it.removePrefix("_assets/") else it }
        val raw = svgCache[path] ?: runCatching { Res.readBytes(ROOT + path).decodeToString() }.getOrNull()
            ?.also { svgCache[path] = it } ?: return null
        val mapPath = path.removeSuffix(".svg") + ".i18n.json"
        val map = if (svgMaps.containsKey(mapPath)) svgMaps[mapPath] else runCatching {
            json.parseToJsonElement(Res.readBytes(ROOT + mapPath).decodeToString()).jsonObject
        }.getOrNull().also { svgMaps[mapPath] = it }
        return translateSvg(raw, map, lang)
    }

    fun translateSvg(svg: String, map: JsonObject?, lang: String): String {
        if (map == null) return svg
        fun lookup(l: String, key: String) =
            (map[l] as? JsonObject)?.get(key)?.let { (it as? JsonPrimitive)?.contentOrNull }
        val textRe = Regex("""(<text\b[^>]*\bdata-i18n="([^"]+)"[^>]*>)([\s\S]*?)(</text>)""")
        return textRe.replace(svg) { m ->
            val key = m.groupValues[2]
            val value = lookup(lang, key) ?: lookup("en", key)
            if (value == null) m.value else m.groupValues[1] + escapeXml(value) + m.groupValues[4]
        }
    }

    private fun escapeXml(s: String) =
        s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")

    /** Resolves [rel] against the directory of [from] (both relative to the content root). */
    fun resolvePath(from: String, rel: String): String {
        val parts = from.split('/').dropLast(1).toMutableList()
        for (seg in rel.split('/')) when (seg) {
            "", "." -> {}
            ".." -> if (parts.isNotEmpty()) parts.removeAt(parts.lastIndex)
            else -> parts += seg
        }
        return parts.joinToString("/")
    }

    suspend fun search(library: Library, query: String): List<SearchHit> {
        val q = normalize(query.trim())
        if (q.length < 2) return emptyList()
        val terms = q.split(' ').filter { it.isNotBlank() }
        val hits = mutableListOf<SearchHit>()
        for (g in library.guides) {
            val title = normalize(g.title)
            val tags = normalize(g.tags.joinToString(" "))
            val bodyRaw = plainText(body(g))
            val body = normalize(bodyRaw)
            var score = 0
            var allFound = true
            for (t in terms) {
                val s = (if (title.contains(t)) 10 else 0) + (if (tags.contains(t)) 5 else 0) + (if (body.contains(t)) 1 else 0)
                if (s == 0) allFound = false
                score += s
            }
            if (!allFound) continue
            hits += SearchHit(g, snippet(bodyRaw, body, terms.first()), score)
        }
        return rankHits(library, hits, terms)
    }

    /**
     * Order of search hits: score, then guides whose category the query names ("agua" -> the Agua
     * guides before "Corte de agua"), then priority. [terms] are normalized query words.
     */
    fun rankHits(library: Library, hits: List<SearchHit>, terms: List<String>): List<SearchHit> {
        val catWords = library.categories.associate { c -> c.id to normalize(c.name).split(Regex("[^a-z0-9]+")).filter { it.isNotEmpty() }.toSet() }
        fun namesCategory(g: Guide) = terms.count { it in catWords[g.category].orEmpty() }
        return hits.sortedWith(
            compareByDescending<SearchHit> { it.score }.thenByDescending { namesCategory(it.guide) }.thenBy { it.guide.priority },
        )
    }

    private fun snippet(raw: String, norm: String, term: String): String {
        val i = norm.indexOf(term)
        if (i < 0 || raw.length != norm.length) return raw.take(120)
        val start = (i - 50).coerceAtLeast(0)
        val end = (i + term.length + 70).coerceAtMost(raw.length)
        return (if (start > 0) "…" else "") + raw.substring(start, end).trim() + (if (end < raw.length) "…" else "")
    }

    /** Markdown -> rough plain text for search (keeps one char per char where possible). */
    private fun plainText(md: String): String =
        md.replace(Regex("<!--[\\s\\S]*?-->"), " ")
            .replace(Regex("```[\\s\\S]*?```"), " ")
            .replace(Regex("!\\[[^\\]]*]\\([^)]*\\)"), " ")
            .replace(Regex("\\[([^\\]]*)]\\([^)]*\\)"), "$1")
            .replace(Regex("""(?m)^\s*([-*+]|\d+[.)])\s+(\[[ xX]]\s+)?"""), "")
            .replace(Regex("""(?m)^\s*\|?\s*:?-{2,}.*$"""), " ")
            .replace(Regex("[#*_>|`]"), " ")
            .replace(Regex("\\s+"), " ")

    private val accents = mapOf(
        'á' to 'a', 'à' to 'a', 'ä' to 'a', 'â' to 'a', 'ã' to 'a', 'é' to 'e', 'è' to 'e', 'ë' to 'e', 'ê' to 'e',
        'í' to 'i', 'ì' to 'i', 'ï' to 'i', 'î' to 'i', 'ó' to 'o', 'ò' to 'o', 'ö' to 'o', 'ô' to 'o', 'õ' to 'o',
        'ú' to 'u', 'ù' to 'u', 'ü' to 'u', 'û' to 'u', 'ñ' to 'n', 'ç' to 'c',
    )

    /** Lowercase + strip common Latin diacritics; length-preserving. */
    fun normalize(s: String): String = buildString(s.length) {
        for (c in s.lowercase()) append(accents[c] ?: c)
    }
}
