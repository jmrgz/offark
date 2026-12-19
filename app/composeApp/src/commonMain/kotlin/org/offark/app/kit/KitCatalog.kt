package org.offark.app.kit

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/**
 * catalog/manifest.yaml as JSON (tools/build-catalog.mjs -> composeResources/files/kit/catalog.json).
 * The YAML is the single source of truth, shared with the PC builder (builder/make-manifest.mjs).
 * Download fields (kiwix_dir, source, repo, asset, pattern, url, file, revision, bytes, sha256) are
 * documented at the top of the YAML.
 */
@Serializable
data class KitCatalog(
    val profiles: Map<String, KitProfile> = emptyMap(),
    val items: List<CatalogItem> = emptyList(),
    @SerialName("map_regions") val mapRegions: List<MapRegion> = emptyList(),
    /** Short plain description of each item by language ({"es": …, "en": …, "fr": …, "pt": …}). */
    @SerialName("item_text") val itemText: Map<String, Map<String, String>> = emptyMap(),
    /** Visible title by language, for the items whose `title` depends on it (the rest keep `title`). */
    @SerialName("item_title") val itemTitle: Map<String, Map<String, String>> = emptyMap(),
    /** Licence note shown to the user, by language (`license_note` is the internal, Spanish one). */
    @SerialName("license_text") val licenseText: Map<String, Map<String, String>> = emptyMap(),
    /** Visible name of each map zone by language ({"espana": {"es": "España", "fr": "Espagne", …}}). */
    @SerialName("region_title") val regionTitle: Map<String, Map<String, String>> = emptyMap(),
    /** Official mirrors by URL prefix (F37): a URL starting with a key can also be fetched from each value + the rest. */
    val mirrors: Map<String, List<String>> = emptyMap(),
) {
    /**
     * The same file or listing on the official mirrors, in catalogue order, longest prefix first.
     * Never [url] itself. HTTPS is enforced by tools/build-catalog.mjs and by KitHttp.
     */
    fun mirrorsOf(url: String): List<String> = mirrors.entries
        .filter { url.startsWith(it.key) }
        .sortedByDescending { it.key.length }
        .flatMap { (prefix, list) -> list.map { it + url.substring(prefix.length) } }
        .filter { it != url }
        .distinct()

    fun item(id: String): CatalogItem? = items.firstOrNull { it.id == id }

    /** Description of [id] in [lang] (English, then Spanish as fallback), or null. */
    fun text(id: String, lang: String): String? = itemText[id]?.let { it[lang] ?: it["en"] ?: it["es"] }

    /** Visible title of [item] in [lang]: `item_title`, else the catalogue `title` (brands), else name or id. */
    fun title(item: CatalogItem, lang: String): String =
        itemTitle[item.id]?.let { it[lang] ?: it["en"] } ?: item.title ?: item.name ?: item.id

    /**
     * Title of a planned task or file in [lang]: the task title starts with the catalogue `title` (translation
     * models add " (1/6)"), so that part is swapped for the visible one and the rest kept.
     */
    fun taskTitle(catalogId: String, title: String, lang: String): String {
        val item = item(catalogId) ?: return title
        val base = item.title ?: return title
        return if (title.startsWith(base)) title(item, lang) + title.substring(base.length) else title
    }

    /** The catalogue item a guide's `usb:` reference names (`zim: <name>`, or an id), if any. */
    fun forRef(kind: String, ref: String): CatalogItem? {
        val r = ref.trim().lowercase()
        return items.firstOrNull { (kind.isBlank() || it.type == kind.lowercase()) && (it.name?.lowercase() == r || it.id == r) }
    }

    /**
     * The item a guide may suggest when the packs do not have it: one a pack (or the Leisure pack) offers,
     * in [lang] or English, or one of the optional farming libraries (Packs → Agricultura y ganadería).
     * Removed items and third-party content are never suggested.
     */
    fun suggestion(kind: String, ref: String, lang: String): CatalogItem? = forRef(kind, ref)
        ?.takeIf { (it.profiles.isNotEmpty() || KitRequest.isFarming(it)) && !it.thirdParty && KitRequest.inLanguages(it, setOf(lang, "en")) }

    /** Licence note shown to the user in [lang]; the internal Spanish `license_note` only to Spanish readers. */
    fun licenseText(item: CatalogItem, lang: String): String? =
        licenseText[item.id]?.let { it[lang] ?: it["en"] } ?: item.licenseNote?.takeIf { lang == "es" }
    fun region(name: String): MapRegion? = mapRegions.firstOrNull { it.name == name.lowercase() }

    /** Visible name of the catalogue zone [name] in [lang] (English as fallback), else its `title`; null if unknown. */
    fun regionTitle(name: String, lang: String): String? {
        val r = region(name) ?: return null
        return regionTitle[r.name]?.let { it[lang] ?: it["en"] } ?: r.title.ifBlank { null }
    }

    companion object {
        private val json = Json { ignoreUnknownKeys = true; isLenient = true; coerceInputValues = true }
        fun parse(text: String): KitCatalog = json.decodeFromString(serializer(), text.removePrefix("﻿"))
    }
}

@Serializable
data class KitProfile(
    @SerialName("max_gb") val maxGb: Double = 0.0,
    /** Item types this profile takes in every language (completo: `mt`, every translator). */
    @SerialName("any_language") val anyLanguage: List<String> = emptyList(),
)

@Serializable
data class CatalogItem(
    val id: String,
    val type: String,
    val lang: String? = null,
    val category: String? = null,
    @SerialName("size_gb") val sizeGb: Double? = null,
    val profiles: List<String> = emptyList(),
    val name: String? = null,
    val title: String? = null,
    val license: String? = null,
    @SerialName("license_check") val licenseCheck: Boolean = false,
    val critical: Boolean = false,
    val match: String? = null,
    @SerialName("package") val packageName: String? = null,
    @SerialName("per_region") val perRegion: Boolean = false,
    val maxzoom: Int? = null,
    // Download fields
    @SerialName("kiwix_dir") val kiwixDir: String? = null,
    val source: String? = null,
    val repo: String? = null,
    val asset: String? = null,
    val url: String? = null,
    val pattern: String? = null,
    val file: String? = null,
    val revision: String? = null,
    val bytes: Long? = null,
    val sha256: String? = null,
    /**
     * APK: SHA-256 of the signing certificate(s) the downloaded APK must carry (`apksigner verify
     * --print-certs`). Pinned for sources that publish no file hash (OsmAnd), so the file is checked anyway.
     */
    @SerialName("signer_sha256") val signerSha256: List<String> = emptyList(),
    /** Placeholder for something the app cannot use yet (F22 translation models): never planned. */
    val planned: Boolean = false,
    /** In no profile: the user adds it by hand ("Avanzado"). */
    val optional: Boolean = false,
    /** Third-party content with a non-free or unclear licence (docs/LICENCIAS_CATALOGO.md, option B): only for the user's own use. */
    @SerialName("third_party") val thirdParty: Boolean = false,
    /** Short licence explanation for the app and the builder. */
    @SerialName("license_note") val licenseNote: String? = null,
    /** Region of a regional pack (plant guides: eu, na, la, oc); the phone ticks only its own (PlantAreas). */
    val area: String? = null,
    /** APK: alternative sources, in order, when the main one is gone or fails (F37). */
    val alt: List<CatalogAlt> = emptyList(),
    /** Several pinned files making up one item (translation models, `source: mozilla`). */
    val files: List<CatalogFile> = emptyList(),
    /** GGUF usable by "Respuesta con IA" (F19): minimum total RAM of the phone, GB. Null = the engine does not use it. */
    @SerialName("ram_gb") val ramGb: Double? = null,
    /** GGUF: free RAM needed when loading it, GB. */
    @SerialName("avail_gb") val availGb: Double? = null,
    /** GGUF of the local AI pack (`profiles: [ia]`): basica, media or avanzada (KitRequest.AI_TIERS). */
    val tier: String? = null,
) {
    /** Estimated size from the catalogue (`size_gb`, decimal GB as written by hand). */
    val estimatedBytes: Long? get() = sizeGb?.let { (it * 1_000_000_000L).toLong() }
}

/**
 * One pinned file of a multi-file item (`files:` in catalog/manifest.yaml): [path] is relative to the item's
 * folder in OffArk/ (translation models: translate/), fetched from [url] and checked by size and SHA-256.
 */
@Serializable
data class CatalogFile(val path: String, val url: String, val bytes: Long, val sha256: String)

/** One alternative source of a catalogue item (`alt:` in catalog/manifest.yaml). */
@Serializable
data class CatalogAlt(
    val source: String,
    val repo: String? = null,
    val asset: String? = null,
    val url: String? = null,
    val pattern: String? = null,
    @SerialName("package") val packageName: String? = null,
    /** Pinned signer of this source; empty = the item's own `signer_sha256`. */
    @SerialName("signer_sha256") val signerSha256: List<String> = emptyList(),
)

@Serializable
data class MapRegion(
    val name: String,
    val title: String = "",
    /** West, south, east, north in degrees. */
    val bbox: List<Double> = emptyList(),
    val maxzoom: Int = 15,
    /** Measured size of the extract (MB) for the newest build when it was written down; a guide for the UI. */
    @SerialName("size_mb") val sizeMb: Double? = null,
)
