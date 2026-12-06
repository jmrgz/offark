package org.offark.app.kit

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonPrimitive
import kotlin.math.abs
import kotlin.math.floor

/**
 * Writes OffArk/offark-manifest.json exactly like the PC builder (builder/make-manifest.mjs, same
 * field order and number formatting as its JSON.stringify(m, null, 2)), so that a kit prepared on the
 * phone and one prepared on a PC are indistinguishable. Format: catalog/offark-manifest.schema.json.
 * This is a line-by-line port: keep both in sync (KitManifestEqualityTest runs the Node builder on the
 * same fake drive and compares).
 */
object KitManifest {
    const val FORMAT = 1
    const val MIN_APP_VERSION = 1
    const val FILE_NAME = "offark-manifest.json"
    /** Same hash cache file and format as the PC builder: {"<path>":{"key":"<size>:<mtimeMs>","sha256":"…"}}. */
    const val HASH_CACHE = ".offark-hashcache.json"
    private const val FAT32_MAX = 4L * 1024 * 1024 * 1024 - 1

    private val OSMAND = listOf("net.osmand.plus", "net.osmand")
    private val ORGANIC = listOf("app.organicmaps")

    private val DEFAULT_CATEGORY = mapOf(
        "zim" to "saber", "pmtiles" to "mapas", "obf" to "mapas", "gpx" to "mapas", "kml" to "mapas", "gguf" to "ia",
        "apk" to "apps", "pdf" to "documentos", "doc" to "documentos", "lang" to "idiomas", "mt" to "idiomas", "other" to "otros",
    )

    /** PMTiles v3 header facts the builder reads (readPmtilesHeader). Bounds are the raw E7 integers. */
    data class PmtilesFacts(val tileType: Int, val minzoom: Int, val maxzoom: Int, val boundsE7: List<Int>) {
        /** Same rounding as the builder: Math.round(e7 / 10) / 1e6. */
        val bbox: List<Double> get() = boundsE7.map { jsRound(it / 10.0) / 1e6 }

        companion object {
            fun parse(b: ByteArray): PmtilesFacts? {
                if (b.size < 127 || b.decodeToString(0, 7) != "PMTiles" || b[7].toInt() != 3) return null
                fun i32(o: Int) = (b[o].toInt() and 0xff) or ((b[o + 1].toInt() and 0xff) shl 8) or
                    ((b[o + 2].toInt() and 0xff) shl 16) or ((b[o + 3].toInt() and 0xff) shl 24)
                return PmtilesFacts(b[99].toInt() and 0xff, b[100].toInt() and 0xff, b[101].toInt() and 0xff, listOf(i32(102), i32(106), i32(110), i32(114)))
            }
        }
    }

    /** APK facts (aapt2/apksigner on the PC; PackageManager on the phone). */
    data class ApkFacts(val packageName: String? = null, val versionCode: Long? = null, val versionName: String? = null, val signerSha256: List<String> = emptyList())

    /** One file found in OffArk/. [path] is relative and '/'-separated. */
    data class FileFacts(
        val path: String,
        val size: Long,
        val sha256: String? = null,
        val pmtiles: PmtilesFacts? = null,
        val apk: ApkFacts? = null,
    )

    data class Result(val json: String, val itemCount: Int, val totalBytes: Long, val warnings: List<String>)

    /** The builder's walk() filter: hidden files/folders, Windows system folders, *.part, *.tmp and the manifest itself. */
    fun included(rel: String): Boolean {
        val segs = rel.split('/')
        if (segs.any { it.startsWith(".") || it == "System Volume Information" || it == "\$RECYCLE.BIN" }) return false
        if (rel.endsWith(".part") || rel.endsWith(".tmp")) return false
        return rel != FILE_NAME
    }

    fun typeOf(file: String): String {
        val f = file.lowercase()
        return when {
            f.endsWith(".zim") || Regex("\\.zim[a-z]{2}$").containsMatchIn(f) -> "zim"
            f.endsWith(".pmtiles") -> "pmtiles"
            f.endsWith(".obf") || f.endsWith(".obf.zip") -> "obf"
            f.endsWith(".gpx") -> "gpx"
            f.endsWith(".kml") || f.endsWith(".kmz") -> "kml"
            f.endsWith(".gguf") -> "gguf"
            f.endsWith(".apk") -> "apk"
            f.endsWith(".pdf") -> "pdf"
            Regex("\\.(md|txt|html?|epub|odt|docx?)$").containsMatchIn(f) -> "doc"
            else -> "other"
        }
    }

    fun defaultOpenWith(type: String): List<String> = when (type) {
        "obf" -> OSMAND
        "gpx", "kml" -> OSMAND + ORGANIC
        else -> emptyList()
    }

    private fun basename(p: String) = p.substringAfterLast('/')

    fun prettyTitle(file: String): String {
        var b = basename(file).replace(Regex("\\.(obf\\.zip|[a-z0-9]+)$", RegexOption.IGNORE_CASE), "")
        b = b.replace(Regex("[_-]\\d{4}-\\d{2}(-\\d{2})?$"), "")
        return b.replace(Regex("_+"), " ").replace(Regex("\\s+"), " ").trim()
    }

    /** Relief of a zone (F5): catalogue item and file-name suffix ("maps/<zone>-relieve_<date>.pmtiles"). */
    const val RELIEF_ITEM = "maps_relief"
    const val RELIEF_SUFFIX = "-relieve"

    fun mapName(rel: String): String =
        basename(rel).lowercase().replace(Regex("\\.pmtiles$"), "").replace(Regex("[_-]\\d{4}-\\d{2}(-\\d{2})?$"), "")

    private fun mapTitle(name: String): String {
        val t = name.replace(Regex("[_-]+"), " ").trim()
        return if (t.isEmpty()) t else t.substring(0, 1).uppercase() + t.substring(1)
    }

    fun matchCatalog(rel: String, type: String, catalog: List<CatalogItem>): CatalogItem? {
        val base = basename(rel).lowercase()
        return when (type) {
            "zim" -> {
                var best: CatalogItem? = null
                for (it in catalog) {
                    if (it.type != "zim" || it.name.isNullOrEmpty()) continue
                    val n = it.name.lowercase()
                    if ((base == "$n.zim" || base.startsWith(n + "_")) && (best == null || n.length > best.name!!.length)) best = it
                }
                best
            }
            "apk", "gguf" -> catalog.firstOrNull { it.type == type && !it.match.isNullOrEmpty() && Regex(it.match, RegexOption.IGNORE_CASE).containsMatchIn(base) }
            "obf" -> catalog.firstOrNull { it.type == "obf" && it.perRegion }
            "mt" -> {
                // "translate/es-en/model.esen…" -> the translator item of the non-English language (mt_es_en).
                val parts = (rel.split('/').getOrNull(1) ?: "").split('-')
                val a = parts[0]
                val b = parts.getOrNull(1)
                val lang = if (a == "en") b else if (b == "en") a else null
                if (lang == null) null else catalog.firstOrNull { it.type == "mt" && it.lang == lang }
            }
            "pmtiles" -> {
                val n = mapName(rel)
                // "<zone>-relieve_<date>.pmtiles": elevation tiles of a zone (relief, F5).
                (if (n.endsWith(RELIEF_SUFFIX)) catalog.firstOrNull { it.id == RELIEF_ITEM } else null)
                    ?: catalog.firstOrNull { it.type == "pmtiles" && !it.name.isNullOrEmpty() && it.name.lowercase() == n }
                    ?: catalog.firstOrNull { it.type == "pmtiles" && it.perRegion && it.id != RELIEF_ITEM }
            }
            else -> null
        }
    }

    /**
     * builder/make-manifest.mjs buildManifest(): [files] are all files under OffArk/ (they are
     * filtered with [included] and sorted here). [generated] is "YYYY-MM-DDTHH:MM:SSZ".
     */
    fun build(
        files: List<FileFacts>,
        catalog: KitCatalog,
        profile: String,
        builder: String,
        generated: String,
        label: String = "OFFARK",
        hash: Boolean = true,
    ): Result {
        val items = mutableListOf<LinkedHashMap<String, Any>>()
        val usedIds = HashSet<String>()
        val warnings = mutableListOf<String>()
        val cats = catalog.items
        var total = 0L
        for (f in files.filter { included(it.path) }.sortedWith { a, b -> a.path.compareTo(b.path) }) {
            val rel = f.path
            val type = if (rel.startsWith("lang/")) "lang" else if (rel.startsWith("translate/")) "mt" else typeOf(rel)
            val cat = matchCatalog(rel, type, cats)
            val inCritical = rel.startsWith("critical/")
            var id = if (cat != null && !cat.perRegion && !inCritical) cat.id else "file:$rel"
            if (id in usedIds) id = "file:$rel"
            usedIds += id

            val it = LinkedHashMap<String, Any>()
            it["id"] = id; it["type"] = type; it["path"] = rel; it["size"] = f.size
            if (hash) it["sha256"] = f.sha256 ?: ""
            if (type == "zim" && !cat?.name.isNullOrEmpty()) it["name"] = cat!!.name!!
            it["title"] = if (!cat?.title.isNullOrEmpty() && !cat!!.perRegion) cat.title!! else prettyTitle(rel)
            if (!cat?.lang.isNullOrEmpty()) it["lang"] = cat!!.lang!!
            it["category"] = cat?.category ?: DEFAULT_CATEGORY[type] ?: "otros"
            if (type == "obf") {
                val r = prettyTitle(rel).replace(Regex(" (europe|asia|africa|northamerica|southamerica|oceania|centralamerica)( \\d+)?$", RegexOption.IGNORE_CASE), "")
                it["title"] = r; it["region"] = r
            }
            if (type == "pmtiles") {
                val n = mapName(rel)
                val relief = n.endsWith(RELIEF_SUFFIX)
                val base = n.removeSuffix(RELIEF_SUFFIX)
                if (cat == null || cat.perRegion) it["title"] = (catalog.mapRegions.firstOrNull { r -> r.name == base }?.title ?: mapTitle(base)) +
                    if (relief) " (relieve)" else ""
                it["region"] = n
                val h = f.pmtiles
                if (h == null) warnings += "$rel: not a PMTiles v3 archive"
                else {
                    // Maps are vector tiles (1); a relief is PNG (2) or WebP (4) elevation tiles.
                    if (h.tileType != 1 && !(relief && (h.tileType == 2 || h.tileType == 4)))
                        warnings += "$rel: tile type ${h.tileType}; the app reads vector maps and PNG/WebP relief (<zone>-relieve_<date>.pmtiles)"
                    it["bbox"] = h.bbox; it["minzoom"] = h.minzoom; it["maxzoom"] = h.maxzoom
                }
                Regex("[_-](\\d{4}-\\d{2}(-\\d{2})?)\\.pmtiles$", RegexOption.IGNORE_CASE).find(rel)?.let { m -> it["date"] = m.groupValues[1] }
                if (it["license"] == null) it["license"] = "ODbL-1.0"
            }
            if (!cat?.license.isNullOrEmpty()) it["license"] = cat!!.license!!
            val ow = defaultOpenWith(type)
            if (ow.isNotEmpty()) it["open_with"] = ow
            if (type == "gguf" || type == "obf") it["needs_copy"] = true
            if (cat?.critical == true || inCritical || ((type == "gpx" || type == "kml" || type == "pdf") && f.size <= 20L * 1048576)) it["critical"] = true
            if (type == "apk") {
                val a = f.apk ?: ApkFacts()
                val pkg = a.packageName ?: cat?.packageName
                if (pkg != null) it["package"] = pkg
                if (a.versionCode != null) it["version_code"] = a.versionCode
                if (!a.versionName.isNullOrEmpty()) it["version_name"] = a.versionName
                if (a.signerSha256.isNotEmpty()) it["signer_sha256"] = a.signerSha256.distinct()
                if (cat?.packageName != null && a.packageName != null && a.packageName != cat.packageName)
                    warnings += "$rel: package ${a.packageName}, catalogue expects ${cat.packageName}"
            }
            if (f.size > FAT32_MAX) warnings += "$rel: ${fmt1(f.size / 1073741824.0)} GB > 4 GB: needs exFAT (does not fit FAT32)"
            if (cat == null && type !in setOf("other", "lang", "pdf", "doc", "gpx", "kml", "pmtiles") && !inCritical)
                warnings += "$rel: not in catalog/manifest.yaml"
            items += it
            total += f.size
        }
        if (profile != "custom") {
            for (c in cats) {
                if (profile !in c.profiles || c.perRegion) continue
                if (items.none { it["id"] == c.id }) warnings += "missing for profile '$profile': ${c.id}"
            }
        }
        val manifest = LinkedHashMap<String, Any>()
        manifest["format"] = FORMAT
        manifest["generated"] = generated
        manifest["builder"] = builder
        manifest["profile"] = profile
        manifest["min_app_version"] = MIN_APP_VERSION
        manifest["volume_label"] = label
        manifest["items"] = items
        return Result(JsJson.stringify(manifest, 2) + "\n", items.size, total, warnings)
    }

    // ------------------------------------------------------------------ hash cache
    data class CacheEntry(val key: String, val sha256: String)

    fun cacheKey(size: Long, mtimeMs: Long) = "$size:$mtimeMs"

    fun parseHashCache(text: String?): Map<String, CacheEntry> {
        if (text.isNullOrBlank()) return emptyMap()
        return runCatching {
            val o = Json.parseToJsonElement(text) as JsonObject
            o.mapNotNull { (k, v) ->
                val e = v as? JsonObject ?: return@mapNotNull null
                val key = e["key"]?.jsonPrimitive?.contentOrNull ?: return@mapNotNull null
                val sha = e["sha256"]?.jsonPrimitive?.contentOrNull ?: return@mapNotNull null
                k to CacheEntry(key, sha)
            }.toMap()
        }.getOrDefault(emptyMap())
    }

    /** Compact, like JSON.stringify(cache). */
    fun hashCacheJson(cache: Map<String, CacheEntry>): String =
        JsJson.stringify(cache.entries.associateTo(LinkedHashMap()) { (k, v) -> k to linkedMapOf<String, Any>("key" to v.key, "sha256" to v.sha256) }, 0)

    /** JS Math.round: halves go towards +infinity. */
    internal fun jsRound(x: Double): Double = floor(x + 0.5)

    private fun fmt1(v: Double): String = (jsRound(v * 10) / 10).let { r -> if (r == floor(r)) "${r.toLong()}.0" else r.toString() }
}

/** The subset of JavaScript's JSON.stringify(value, null, indent) the manifest needs. */
internal object JsJson {
    fun stringify(v: Any?, indent: Int): String = StringBuilder().also { write(it, v, indent, "") }.toString()

    private fun write(sb: StringBuilder, v: Any?, indent: Int, cur: String) {
        when (v) {
            null -> sb.append("null")
            is String -> string(sb, v)
            is Boolean -> sb.append(v)
            is Int -> sb.append(v)
            is Long -> sb.append(v)
            is Double -> sb.append(number(v))
            is Map<*, *> -> {
                if (v.isEmpty()) { sb.append("{}"); return }
                val inner = cur + " ".repeat(indent)
                sb.append('{')
                var first = true
                for ((k, value) in v) {
                    if (!first) sb.append(',')
                    first = false
                    if (indent > 0) sb.append('\n').append(inner)
                    string(sb, k.toString()); sb.append(':'); if (indent > 0) sb.append(' ')
                    write(sb, value, indent, inner)
                }
                if (indent > 0) sb.append('\n').append(cur)
                sb.append('}')
            }
            is List<*> -> {
                if (v.isEmpty()) { sb.append("[]"); return }
                val inner = cur + " ".repeat(indent)
                sb.append('[')
                v.forEachIndexed { i, value ->
                    if (i > 0) sb.append(',')
                    if (indent > 0) sb.append('\n').append(inner)
                    write(sb, value, indent, inner)
                }
                if (indent > 0) sb.append('\n').append(cur)
                sb.append(']')
            }
            else -> string(sb, v.toString())
        }
    }

    /** JS number to string for the values we write (integers and short decimals). */
    fun number(d: Double): String {
        if (d.isNaN() || d.isInfinite()) return "null"
        if (d == floor(d) && abs(d) < 1e21) return d.toLong().toString()
        val s = d.toString()
        if ('E' !in s && 'e' !in s) return s
        // Kotlin uses exponents below 1e-3; JS only below 1e-6. Expand by hand.
        val mantissa = s.substringBefore('E').substringBefore('e')
        val exp = s.substringAfter('E', s.substringAfter('e')).toInt()
        val neg = mantissa.startsWith('-')
        val digits = mantissa.removePrefix("-").replace(".", "")
        val pointPos = mantissa.removePrefix("-").indexOf('.').let { if (it < 0) mantissa.removePrefix("-").length else it } + exp
        val plain = when {
            pointPos <= 0 -> "0." + "0".repeat(-pointPos) + digits
            pointPos >= digits.length -> digits + "0".repeat(pointPos - digits.length)
            else -> digits.substring(0, pointPos) + "." + digits.substring(pointPos)
        }.trimEnd('0').trimEnd('.')
        return (if (neg) "-" else "") + plain
    }

    private fun string(sb: StringBuilder, s: String) {
        sb.append('"')
        for (c in s) {
            when (c) {
                '"' -> sb.append("\\\"")
                '\\' -> sb.append("\\\\")
                '\b' -> sb.append("\\b")
                '\u000C' -> sb.append("\\f")
                '\n' -> sb.append("\\n")
                '\r' -> sb.append("\\r")
                '\t' -> sb.append("\\t")
                else -> if (c < ' ') sb.append("\\u").append(c.code.toString(16).padStart(4, '0')) else sb.append(c)
            }
        }
        sb.append('"')
    }
}
