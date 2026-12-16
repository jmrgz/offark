package org.offark.app.data

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/**
 * OffArk/offark-manifest.json, written by builder/make-manifest.mjs.
 * Format: catalog/offark-manifest.schema.json. Design: docs/DISENO_PENDRIVE.md §3.
 * Every field has a default so that a partial or older manifest still loads.
 */
@Serializable
data class DriveManifest(
    val format: Int = 0,
    val generated: String = "",
    val builder: String = "",
    val profile: String = "",
    @SerialName("min_app_version") val minAppVersion: Int = 1,
    @SerialName("volume_label") val volumeLabel: String = "",
    val items: List<DriveItem> = emptyList(),
) {
    /** Items grouped by [DriveSection], in section order; sections without items are left out. */
    val sections: List<Pair<DriveSection, List<DriveItem>>>
        get() = DriveSection.entries.mapNotNull { s -> items.filter { it.section == s }.takeIf { it.isNotEmpty() }?.let { s to it } }

    /**
     * What the person sees as one thing: a translator is six files (both directions) with the same title
     * and shows as one card, with the size of them all. Each group starts with the item that stands for it.
     */
    fun groups(of: List<DriveItem> = items): List<List<DriveItem>> =
        of.groupBy { if (it.type == "mt" && it.title.isNotBlank()) "mt:" + it.title else "id:" + it.id + ":" + it.path }.values.toList()

    val totalBytes: Long get() = items.sumOf { it.size }

    /**
     * Resolves a guide's `usb:` reference (e.g. `zim: ready.gov_es_all`) to an item: by catalogue
     * `name`, by id, or by file name prefix (`ready.gov_es_all_2026-10.zim`).
     */
    fun find(kind: String, ref: String): DriveItem? {
        val r = ref.trim().lowercase()
        if (r.isEmpty()) return null
        val candidates = items.filter { kind.isBlank() || it.type == kind.lowercase() }
        return candidates.firstOrNull { it.name.lowercase() == r }
            ?: candidates.firstOrNull { it.id.lowercase() == r }
            ?: candidates.firstOrNull {
                val f = it.fileName.lowercase()
                // "<name>_YYYY-MM[-DD].<ext>": the rest after the name must be a date, so that
                // "wikipedia_es" never matches "wikipedia_es_medicine_maxi_2026-10.zim".
                f.substringBeforeLast('.') == r ||
                    (f.startsWith(r + "_") && datedSuffix.matches(f.substring(r.length)))
            }
    }

    /** The APK that installs [pkg], if the drive has it. */
    fun apkFor(pkg: String): DriveItem? = items.firstOrNull { it.type == "apk" && it.packageName == pkg }

    /** First APK on the drive for any of the item's "open with" apps (in preference order). */
    fun apkFor(item: DriveItem): DriveItem? = item.openWith.firstNotNullOfOrNull { apkFor(it) }
}

private val datedSuffix = Regex("""_\d{4}-\d{2}(-\d{2})?\.[a-z0-9]+""")

@Serializable
data class DriveItem(
    val id: String = "",
    val type: String = "other",
    val path: String = "",
    val size: Long = 0,
    val sha256: String? = null,
    val name: String = "",
    val title: String = "",
    val lang: String = "",
    val category: String = "",
    val region: String = "",
    val license: String = "",
    @SerialName("open_with") val openWith: List<String> = emptyList(),
    @SerialName("needs_copy") val needsCopy: Boolean = false,
    val critical: Boolean = false,
    @SerialName("package") val packageName: String = "",
    @SerialName("version_code") val versionCode: Long = 0,
    @SerialName("version_name") val versionName: String = "",
    @SerialName("signer_sha256") val signerSha256: List<String> = emptyList(),
    /** Map zones (type `pmtiles`): minLon, minLat, maxLon, maxLat. */
    val bbox: List<Double> = emptyList(),
    val minzoom: Int = 0,
    val maxzoom: Int = 0,
    /** Map zones: date of the OpenStreetMap data ("2026-11-17"). */
    val date: String = "",
) {
    val fileName: String get() = path.substringAfterLast('/')
    val displayTitle: String get() = title.ifBlank { fileName.substringBeforeLast('.').replace('_', ' ') }
    val section: DriveSection get() = DriveSection.of(type)

    /** MIME type used for ACTION_VIEW. Kiwix and OsmAnd filter by file extension, not by MIME. */
    val mime: String
        get() = when (type) {
            "gpx" -> "application/gpx+xml"
            "kml" -> if (fileName.endsWith(".kmz", true)) "application/vnd.google-earth.kmz" else "application/vnd.google-earth.kml+xml"
            "pdf" -> "application/pdf"
            "apk" -> "application/vnd.android.package-archive"
            "doc" -> when (fileName.substringAfterLast('.').lowercase()) {
                "txt", "md" -> "text/plain"
                "html", "htm" -> "text/html"
                "epub" -> "application/epub+zip"
                else -> "*/*"
            }
            else -> "application/octet-stream"
        }
}

/** How the Pendrive tab groups content. */
enum class DriveSection {
    LIBRARIES, TRANSLATE, MAPS, AI, APPS, DOCS, OTHER;

    companion object {
        fun of(type: String) = when (type) {
            "zim" -> LIBRARIES
            "obf", "gpx", "kml", "pmtiles" -> MAPS
            "gguf" -> AI
            "apk" -> APPS
            "mt" -> TRANSLATE
            "pdf", "doc", "lang" -> DOCS
            else -> OTHER
        }
    }
}

sealed interface ManifestParse {
    data class Ok(val manifest: DriveManifest) : ManifestParse
    /** Written by a newer builder: "update OffArk (the APK is in apk/)". */
    data class TooNew(val format: Int, val minAppVersion: Int) : ManifestParse
    data class Invalid(val reason: String) : ManifestParse
}

object DriveManifests {
    const val FORMAT = 1
    /** This app's manifest compatibility level (compared with `min_app_version`). */
    const val APP_LEVEL = 1
    const val FILE_NAME = "offark-manifest.json"

    private val json = Json { ignoreUnknownKeys = true; isLenient = true; coerceInputValues = true }

    fun parse(text: String): ManifestParse {
        val m = try {
            json.decodeFromString<DriveManifest>(text.removePrefix("﻿"))
        } catch (e: Exception) {
            return ManifestParse.Invalid(e.message?.lineSequence()?.firstOrNull() ?: "invalid JSON")
        }
        if (m.format < 1) return ManifestParse.Invalid("missing 'format'")
        if (m.format > FORMAT || m.minAppVersion > APP_LEVEL) return ManifestParse.TooNew(m.format, m.minAppVersion)
        // Drop entries that could escape the OffArk/ folder or that cannot be opened.
        val safe = m.items.filter { isSafePath(it.path) }.distinctBy { it.id.ifBlank { it.path } }
        // Drives made with the old "total" pack (merged into "completo", 29 nov 2026) read as completo.
        return ManifestParse.Ok(m.copy(items = safe, profile = org.offark.app.kit.KitRequest.canonicalProfile(m.profile)))
    }

    fun isSafePath(p: String): Boolean =
        p.isNotBlank() && !p.startsWith("/") && '\\' !in p && p.split('/').none { it == ".." || it == "." || it.isEmpty() }
}

/** "1.8 GB", "470 MB", "12 KB": one decimal below 10, none above. */
fun formatBytes(bytes: Long, lang: String = "es"): String {
    val units = listOf("B", "KB", "MB", "GB", "TB")
    var v = bytes.toDouble()
    var u = 0
    while (v >= 1024 && u < units.lastIndex) { v /= 1024; u++ }
    val s = when {
        u == 0 -> bytes.toString()
        v < 10 -> (kotlin.math.round(v * 10) / 10).toString().removeSuffix(".0")
        else -> v.toLong().toString()
    }
    return localDecimal(s, lang) + " " + units[u]
}
