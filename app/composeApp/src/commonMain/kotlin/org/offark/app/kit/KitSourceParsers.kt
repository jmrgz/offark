package org.offark.app.kit

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull

/**
 * Pure parsers for the places the kit engine resolves files from (no network here: the Android
 * engine fetches the text and hands it over; tests use saved fixtures in androidUnitTest/resources/kit).
 */
object KitSourceParsers {
    const val KIWIX_BASE = "https://download.kiwix.org/zim/"
    const val PROTOMAPS_BUILDS = "https://build-metadata.protomaps.dev/builds.json"
    const val PROTOMAPS_BASE = "https://build.protomaps.com/"

    private val json = Json { ignoreUnknownKeys = true; isLenient = true }
    private val HREF = Regex("""href\s*=\s*["']([^"'#?]+)["']""", RegexOption.IGNORE_CASE)
    private val SHA256 = Regex("^[0-9a-f]{64}$")

    /** File names linked from an HTML directory listing (nginx/Apache autoindex), URL-decoded, last path segment. */
    fun listingNames(html: String): List<String> = HREF.findAll(html)
        .map { percentDecode(it.groupValues[1]).trimEnd('/').substringAfterLast('/') }
        .filter { it.isNotEmpty() }
        .distinct().toList()

    /** Regex for a Kiwix ZIM named "<name>_YYYY-MM.zim" (the date must follow the name directly). */
    fun kiwixPattern(name: String): Regex = Regex("^" + escapeRegex(name) + "_(\\d{4}-\\d{2})\\.zim$", RegexOption.IGNORE_CASE)

    /** Newest name matching [pattern] (group 1 = version, compared number by number). Null if none. */
    fun newest(names: List<String>, pattern: Regex): Pair<String, String>? = names
        .mapNotNull { n -> pattern.find(n)?.let { m -> n to (m.groupValues.getOrNull(1)?.takeIf { it.isNotEmpty() } ?: n) } }
        .maxWithOrNull { a, b -> compareVersions(a.second, b.second) }

    /** "2026-10" vs "2026-07", "5.5.0" vs "5.4.11": numeric parts compared as numbers. */
    fun compareVersions(a: String, b: String): Int {
        val pa = a.split(Regex("[^0-9]+")).filter { it.isNotEmpty() }
        val pb = b.split(Regex("[^0-9]+")).filter { it.isNotEmpty() }
        for (i in 0 until maxOf(pa.size, pb.size)) {
            val x = pa.getOrNull(i)?.trimStart('0')?.ifEmpty { "0" } ?: return -1
            val y = pb.getOrNull(i)?.trimStart('0')?.ifEmpty { "0" } ?: return 1
            if (x.length != y.length) return x.length - y.length
            val c = x.compareTo(y)
            if (c != 0) return c
        }
        return a.compareTo(b)
    }

    data class Meta4(val size: Long?, val sha256: String?, val urls: List<String>)

    /** Kiwix/MirrorBrain metalink (<file>.meta4): exact size, SHA-256 and mirror URLs. */
    fun parseMeta4(xml: String): Meta4 {
        val size = Regex("<size>\\s*(\\d+)\\s*</size>").find(xml)?.groupValues?.get(1)?.toLongOrNull()
        val sha = Regex("""<hash\s+type="sha-256">\s*([0-9a-fA-F]{64})\s*</hash>""").find(xml)?.groupValues?.get(1)?.lowercase()
        // In priority order; plain-HTTP or FTP mirrors are dropped (the kit only downloads over HTTPS).
        // Only the <file> block: the <publisher> also has a <url> (kiwix.org), which is not a copy of the file.
        val file = xml.substringAfter("<file", "").substringBefore("</file>")
        val urls = Regex("""<url[^>]*>\s*([^<\s]+)\s*</url>""").findAll(file).map { it.groupValues[1] }
            .filter { it.startsWith("https://") }.distinct().toList()
        return Meta4(size, sha, urls)
    }

    /** "<hex>  <file>" (sha256sum format); the first hash if the file name is not listed. */
    fun parseSha256File(text: String, fileName: String): String? {
        val lines = text.lineSequence().map { it.trim() }.filter { it.isNotEmpty() }.toList()
        val pick = lines.firstOrNull { it.substringAfter(' ').trim().trimStart('*') == fileName } ?: lines.firstOrNull()
        return pick?.substringBefore(' ')?.lowercase()?.takeIf { SHA256.matches(it) }
    }

    data class GithubAsset(val tag: String, val name: String, val size: Long, val url: String, val sha256: String?)

    /**
     * GitHub "list releases" JSON: newest non-draft, non-prerelease release (in API order) with an
     * asset whose name matches [assetPattern]. `digest` ("sha256:<hex>") is set by GitHub for assets.
     */
    fun parseGithubReleases(text: String, assetPattern: Regex): GithubAsset? {
        val arr = json.parseToJsonElement(text) as? JsonArray ?: return null
        for (r in arr) {
            val o = r as? JsonObject ?: continue
            if (o["draft"]?.jsonPrimitive?.booleanOrNull == true || o["prerelease"]?.jsonPrimitive?.booleanOrNull == true) continue
            val tag = o["tag_name"]?.jsonPrimitive?.contentOrNull ?: continue
            val assets = o["assets"]?.jsonArray ?: continue
            val a = assets.mapNotNull { it as? JsonObject }.firstOrNull { a ->
                val n = a["name"]?.jsonPrimitive?.contentOrNull ?: ""
                assetPattern.containsMatchIn(n) && (a["state"]?.jsonPrimitive?.contentOrNull ?: "uploaded") == "uploaded"
            } ?: continue
            val digest = a["digest"]?.jsonPrimitive?.contentOrNull
            val sha = digest?.takeIf { it.startsWith("sha256:") }?.removePrefix("sha256:")?.lowercase()?.takeIf { SHA256.matches(it) }
            return GithubAsset(
                tag = tag,
                name = a["name"]!!.jsonPrimitive.content,
                size = a["size"]?.jsonPrimitive?.longOrNull ?: -1,
                url = a["browser_download_url"]?.jsonPrimitive?.contentOrNull ?: continue,
                sha256 = sha,
            )
        }
        return null
    }

    data class FdroidApk(val fileName: String, val url: String, val size: Long, val sha256: String?, val versionName: String?, val versionCode: Long)

    /** F-Droid index-v2.json: the highest versionCode of [pkg]. [repo] is the repo URL (".../fdroid/repo"). */
    fun parseFdroidIndexV2(text: String, pkg: String, repo: String): FdroidApk? {
        val root = json.parseToJsonElement(text).jsonObject
        val versions = root["packages"]?.jsonObject?.get(pkg)?.jsonObject?.get("versions")?.jsonObject ?: return null
        val best = versions.values.mapNotNull { it as? JsonObject }.maxByOrNull {
            it["manifest"]?.jsonObject?.get("versionCode")?.jsonPrimitive?.longOrNull ?: -1
        } ?: return null
        val file = best["file"]?.jsonObject ?: return null
        val name = file["name"]?.jsonPrimitive?.contentOrNull ?: return null
        val manifest = best["manifest"]?.jsonObject
        return FdroidApk(
            fileName = name.trimStart('/'),
            url = repo.trimEnd('/') + "/" + name.trimStart('/'),
            size = file["size"]?.jsonPrimitive?.longOrNull ?: -1,
            sha256 = file["sha256"]?.jsonPrimitive?.contentOrNull?.lowercase()?.takeIf { SHA256.matches(it) },
            versionName = manifest?.get("versionName")?.jsonPrimitive?.contentOrNull,
            versionCode = manifest?.get("versionCode")?.jsonPrimitive?.longOrNull ?: 0,
        )
    }

    /** builds.json of Protomaps: key of the newest daily planet build ("20261117.pmtiles"). */
    fun latestProtomapsBuild(text: String): String? = protomapsBuilds(text).firstOrNull()

    /** Every daily planet build of builds.json, newest first (an older one is the fallback if the newest fails). */
    fun protomapsBuilds(text: String): List<String> {
        val arr = json.parseToJsonElement(text) as? JsonArray ?: return emptyList()
        return arr.mapNotNull { (it as? JsonObject)?.get("key")?.jsonPrimitive?.contentOrNull }
            .filter { Regex("^\\d{8}\\.pmtiles$").matches(it) }
            .distinct().sortedDescending()
    }

    data class FdroidApiApk(val fileName: String, val url: String, val versionName: String?, val versionCode: Long)

    /**
     * f-droid.org `api/v1/packages/<pkg>`: {"packageName", "suggestedVersionCode", "packages": [{versionName, versionCode}]}.
     * The suggested version, served as `<repo>/repo/<pkg>_<versionCode>.apk`. This API gives no hash.
     */
    fun parseFdroidApi(text: String, pkg: String, repo: String): FdroidApiApk? {
        val o = json.parseToJsonElement(text) as? JsonObject ?: return null
        if (o["packageName"]?.jsonPrimitive?.contentOrNull != pkg) return null
        val versions = (o["packages"] as? JsonArray).orEmpty().mapNotNull { it as? JsonObject }
        val vc = o["suggestedVersionCode"]?.jsonPrimitive?.longOrNull
            ?: versions.mapNotNull { it["versionCode"]?.jsonPrimitive?.longOrNull }.maxOrNull() ?: return null
        val name = versions.firstOrNull { it["versionCode"]?.jsonPrimitive?.longOrNull == vc }?.get("versionName")?.jsonPrimitive?.contentOrNull
        val file = "${pkg}_$vc.apk"
        return FdroidApiApk(file, repo.trimEnd('/') + "/repo/" + file, name, vc)
    }

    /** "20261117.pmtiles" -> "2026-11-17" (date of the OSM data, used in maps/<zone>_<date>.pmtiles). */
    fun buildDate(key: String): String? = Regex("(\\d{4})(\\d{2})(\\d{2})").find(key)?.destructured?.let { (y, m, d) -> "$y-$m-$d" }

    fun huggingFaceUrl(repo: String, revision: String, file: String): String =
        "https://huggingface.co/$repo/resolve/$revision/" + file.split('/').joinToString("/") { percentEncode(it) }

    // ------------------------------------------------------------------ helpers
    fun escapeRegex(s: String): String = buildString { for (c in s) { if (c in "\\^$.|?*+()[]{}") append('\\'); append(c) } }

    fun percentDecode(s: String): String {
        if ('%' !in s) return s
        val out = ArrayList<Byte>()
        var i = 0
        while (i < s.length) {
            val c = s[i]
            if (c == '%' && i + 2 < s.length + 0 && i + 2 <= s.lastIndex) {
                val v = s.substring(i + 1, i + 3).toIntOrNull(16)
                if (v != null) { out += v.toByte(); i += 3; continue }
            }
            c.toString().encodeToByteArray().forEach { out += it }
            i++
        }
        return out.toByteArray().decodeToString()
    }

    private fun percentEncode(s: String): String = buildString {
        for (b in s.encodeToByteArray()) {
            val c = b.toInt() and 0xff
            if (c.toChar().isLetterOrDigit() && c < 128 || c.toChar() in "-._~") append(c.toChar())
            else { append('%'); append("0123456789ABCDEF"[c shr 4]); append("0123456789ABCDEF"[c and 15]) }
        }
    }
}
