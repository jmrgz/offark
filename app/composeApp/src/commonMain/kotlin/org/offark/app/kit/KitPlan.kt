package org.offark.app.kit

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** One map zone to cut from the Protomaps planet build. */
@Serializable
data class KitZone(
    /** File-name safe id: maps/<name>_<date>.pmtiles, and the manifest `region`. */
    val name: String,
    val title: String = "",
    /** West, south, east, north in degrees. */
    val bbox: List<Double>,
    val maxzoom: Int = 15,
    /** Estimated size (bytes) known by whoever chose the zone (the world list); a guide until the exact one. */
    val sizeHint: Long? = null,
) {
    val isWorld: Boolean get() = bbox.size == 4 && bbox[0] <= -179.9 && bbox[2] >= 179.9

    companion object {
        private val NAME = Regex("^[a-z0-9][a-z0-9_-]*$")

        /** "Mi zona actual": a square of [radiusKm] around a point (rounded to ~10 m so the same place gives the same file). */
        fun around(lat: Double, lon: Double, radiusKm: Int, title: String, name: String = "mi-zona"): KitZone? {
            fun r(x: Double) = kotlin.math.round(x * 10_000) / 10_000.0
            val dLat = radiusKm / 111.32
            val dLon = radiusKm / (111.32 * kotlin.math.cos(lat * kotlin.math.PI / 180).coerceAtLeast(0.05))
            val bbox = listOf(r((lon - dLon).coerceAtLeast(-180.0)), r((lat - dLat).coerceAtLeast(-85.0)),
                r((lon + dLon).coerceAtMost(180.0)), r((lat + dLat).coerceAtMost(85.0)))
            return custom(name, bbox, 15, title)
        }

        /** Validates a custom zone (same rules as builder/make-maps.mjs --zone). Null if invalid. */
        fun custom(name: String, bbox: List<Double>, maxzoom: Int = 15, title: String = ""): KitZone? {
            val n = name.trim().lowercase()
            if (!NAME.matches(n) || bbox.size != 4 || maxzoom !in 0..15) return null
            val (w, s, e, nn) = bbox
            if (!(w < e && s < nn) || w < -180 || e > 180 || s < -90 || nn > 90) return null
            return KitZone(n, title, bbox, maxzoom)
        }
    }
}

/** What the user asked for on the "Preparar Mi kit" screen. */
@Serializable
data class KitRequest(
    /** esencial or completo (catalog profiles), or "none"; an old "total" counts as completo ([canonicalProfile]). */
    val profile: String,
    /** ISO 639-1 codes. Items in other languages are left out; `mul` and items without a language are kept. */
    val languages: Set<String> = setOf("es", "en"),
    /** Map zones with detail (maps_zone). The basic world map comes with every profile. */
    val zones: List<KitZone> = emptyList(),
    /** Catalogue ids the user unticked. */
    val exclude: Set<String> = emptySet(),
    /** Catalogue ids added on top of the profile. */
    val include: Set<String> = emptySet(),
) {
    /**
     * The `profile` written in the manifest: ticked one by one ("Avanzado"), maps only or no libraries
     * ("Ninguna") is "custom", so the manifest does not list the profile's unticked items as missing.
     */
    fun manifestProfile(profiles: Set<String>): String =
        canonicalProfile(profile).let { p -> if (exclude.isEmpty() && include.isEmpty() && p in profiles) p else "custom" }

    /** The same request with an old profile name replaced by today's one. */
    fun normalized(): KitRequest = canonicalProfile(profile).let { p -> if (p == profile) this else copy(profile = p) }

    companion object {
        /**
         * Profiles that no longer exist and what they mean now. "total" (completo + the English Gutenberg
         * technical books) was merged into "completo" on 29 nov 2026; those books are an optional item now.
         * Old saved choices, kit manifests and `--perfil total` keep working as completo.
         */
        val LEGACY_PROFILES: Map<String, String> = mapOf("total" to "completo")

        fun canonicalProfile(profile: String): String = LEGACY_PROFILES[profile] ?: profile

        /** Catalogue id of the basic world map (z0-6), which follows the "Mapas" choice whatever the pack says. */
        const val WORLD_MAP = "maps_world_basic"

        /** Languages with a real set of libraries in the catalogue (KitPlanAndSourcesTest keeps it in step with it). */
        val LIBRARY_LANGUAGES = setOf("es", "en", "fr", "pt")

        /** The separate Leisure pack (free books and novels): `profiles: [ocio]`, added on top of any pack. */
        const val LEISURE = "ocio"

        fun leisureItems(catalog: KitCatalog): List<CatalogItem> = catalog.items.filter { LEISURE in it.profiles }

        /**
         * The separate local AI pack (`profiles: [ia]`, 23 nov 2026): one model per level of [AI_TIERS], chosen
         * on its own card (phone) or with --ia (PC), never part of esencial/completo.
         */
        const val AI = "ia"

        /** Levels of the AI pack, smallest first (catalogue `tier`). */
        val AI_TIERS = listOf("basica", "media", "avanzada")

        /** AI choices besides a tier: no AI, or every tier (a drive for other phones). */
        const val AI_NONE = "none"
        const val AI_ALL = "all"

        /** The AI pack's models, one per tier, smallest first. */
        fun aiItems(catalog: KitCatalog): List<CatalogItem> =
            AI_TIERS.mapNotNull { t -> catalog.items.firstOrNull { AI in it.profiles && it.tier == t } }

        /**
         * The tier to offer first on this phone: the biggest whose minimum RAM in GB [fits]. Null when none
         * fits: then no AI is downloaded unless the user picks one.
         */
        fun recommendedAiTier(catalog: KitCatalog, fits: (Double) -> Boolean): String? =
            aiItems(catalog).lastOrNull { it.ramGb != null && fits(it.ramGb) }?.tier

        /** Catalogue ids of an AI choice: [AI_NONE], one tier or [AI_ALL]. */
        fun aiIds(catalog: KitCatalog, choice: String): Set<String> = aiItems(catalog)
            .filter { choice == AI_ALL || it.tier == choice }.map { it.id }.toSet()

        /** An AI choice as typed (Spanish or English, with or without accents); null when unknown. */
        fun aiChoice(text: String): String? = when (text.trim().lowercase()) {
            "basica", "básica", "basic", "small" -> "basica"
            "media", "medium" -> "media"
            "avanzada", "advanced", "large" -> "avanzada"
            "todas", "todos", "todo", "all" -> AI_ALL
            "ninguna", "ninguno", "no", "none" -> AI_NONE
            else -> null
        }

        /**
         * Languages ticked at first: the app language alone, so an English speaker does not also get the
         * Spanish medical Wikipedia; plus English when the app language has almost no libraries yet.
         */
        fun defaultLanguages(app: String): Set<String> = if (app in LIBRARY_LANGUAGES) setOf(app) else setOf(app, "en")

        /** [item] is in one of [languages] (no language, `mul` or no languages chosen: always). */
        fun inLanguages(item: CatalogItem, languages: Set<String>): Boolean {
            val lang = item.lang?.lowercase() ?: return true
            return lang == "mul" || languages.isEmpty() || lang in languages.map { it.lowercase() }
        }

        /** The whole English Wikipedia (full text or summaries), offered next to Completo when English is chosen. */
        fun englishWikipedia(catalog: KitCatalog, languages: Set<String>): List<CatalogItem> =
            listOf("wikipedia_en_nopic", "wikipedia_en_mini").mapNotNull { catalog.item(it) }.filter { languages.isNotEmpty() && inLanguages(it, languages) }

        /**
         * A translator added by hand is kept whatever the languages: its language is the one spoken by the
         * people you talk to (Ukrainian, Arabic…), not one you read.
         */
        fun keptByHand(item: CatalogItem, include: Set<String>): Boolean = (item.type == "mt" || isFarming(item)) && item.id in include

        /**
         * Farming and livestock libraries (owner, 16 dec 2026): offered in every language, since the best ones
         * exist only in English and are worth having anyway.
         */
        fun isFarming(item: CatalogItem): Boolean = item.category == "cultivar" && item.type == "zim" && !item.thirdParty

        fun farmingItems(catalog: KitCatalog): List<CatalogItem> = catalog.items.filter { isFarming(it) }

        /**
         * [item] comes with [profile] whatever the languages: its type is in the profile's `any_language`
         * (completo carries every translator: they are for talking to others, not for reading).
         */
        fun anyLanguage(catalog: KitCatalog?, profile: String, item: CatalogItem): Boolean =
            canonicalProfile(profile).let { p -> p in item.profiles && catalog?.profiles?.get(p)?.anyLanguage?.contains(item.type) == true }

        /** What the plan will take of [item] ("Avanzado" ticks): the same rules as [KitPlanner.plan]. */
        fun picked(item: CatalogItem, profile: String, languages: Set<String>, include: Set<String>, exclude: Set<String>,
                   catalog: KitCatalog? = null): Boolean =
            item.id !in exclude && (keptByHand(item, include) || anyLanguage(catalog, profile, item) ||
                ((canonicalProfile(profile) in item.profiles || item.id in include) && inLanguages(item, languages)))

        /**
         * The request for the choices of "Preparar Mi kit" (phone wizard and PC builder): [wantWorld] adds or
         * removes the basic world map against what the pack has.
         */
        fun of(catalog: KitCatalog, profile: String, languages: Set<String>, zones: List<KitZone>, wantWorld: Boolean,
               exclude: Set<String> = emptySet(), include: Set<String> = emptySet()): KitRequest {
            val profile = canonicalProfile(profile)
            val worldInPack = catalog.item(WORLD_MAP)?.profiles?.contains(profile) == true
            val inc = (include - WORLD_MAP) + if (wantWorld && !worldInPack) setOf(WORLD_MAP) else emptySet()
            val exc = (exclude - WORLD_MAP) + if (!wantWorld && worldInPack) setOf(WORLD_MAP) else emptySet()
            return KitRequest(profile, languages, zones, exc, inc)
        }
    }
}

/** Where a file comes from and how its URL is found (resolved later, with network). */
@Serializable
sealed interface KitSource {
    /** download.kiwix.org/zim/<dir>/<name>_YYYY-MM.zim, newest date. */
    @Serializable @SerialName("kiwix")
    data class Kiwix(val dir: String, val name: String) : KitSource

    /** Latest stable GitHub release of [repo] with an asset matching [asset]. */
    @Serializable @SerialName("github")
    data class Github(val repo: String, val asset: String) : KitSource

    /** Own F-Droid repository (index-v2.json): highest versionCode of [packageName]. */
    @Serializable @SerialName("fdroid")
    data class Fdroid(val repo: String, val packageName: String) : KitSource

    /** HTML directory listing at [url]: newest file matching [pattern] (group 1 = version). */
    @Serializable @SerialName("listing")
    data class Listing(val url: String, val pattern: String) : KitSource

    /** Hugging Face file pinned to a commit. */
    @Serializable @SerialName("hf")
    data class HuggingFace(val repo: String, val file: String, val revision: String, val bytes: Long?, val sha256: String?) : KitSource

    /** Extract of [zone] cut from the Protomaps daily planet build with HTTP range requests. */
    @Serializable @SerialName("protomaps")
    data class Protomaps(val zone: KitZone) : KitSource

    /**
     * Relief (F5): extract of [zone] (its name already "<zone>-relieve", its maxzoom the relief's) cut from
     * Mapterhorn's planet.pmtiles (elevation, terrarium WebP) with HTTP range requests, like [Protomaps].
     */
    @Serializable @SerialName("mapterhorn")
    data class Mapterhorn(val zone: KitZone) : KitSource

    /**
     * The official F-Droid repository through its small per-package API (the full index is > 70 MB):
     * `<repo>/api/v1/packages/<pkg>` -> `<repo>/repo/<pkg>_<versionCode>.apk`. No hash: needs pinned signers.
     */
    @Serializable @SerialName("fdroid_api")
    data class FdroidApi(val packageName: String, val repo: String = "https://f-droid.org") : KitSource

    /**
     * A file at a fixed official URL, pinned by size and SHA-256, stored at [path] (relative to OffArk/).
     * Translation models (`source: mozilla`): one task per file of the catalogue item.
     */
    @Serializable @SerialName("pinned")
    data class Pinned(val url: String, val path: String, val bytes: Long, val sha256: String, val version: String = "") : KitSource

    /** This app's own installed APK (no network). */
    @Serializable @SerialName("self")
    data object Self : KitSource
}

/** Edition date at the end of our own libraries' file names ("campo_es_2026-12.zim" -> 2026-12). */
internal val ZIM_DATE = Regex("_(\\d{4}-\\d{2})\\.zim$")

/** One file the kit should have. */
@Serializable
data class KitTask(
    /** Unique in the plan: the catalogue id, or "maps_zone:<zone>" for zones. */
    val key: String,
    val catalogId: String,
    val type: String,
    val title: String,
    /** Null when the catalogue has no reviewed licence (license_check): the UI should say so. */
    val license: String?,
    val critical: Boolean,
    /** From the catalogue (size_gb); the exact size comes with resolution. */
    val estimatedBytes: Long?,
    val source: KitSource,
    /** File name regex the PC builder uses for this item (APK/GGUF `match`), so names stay recognisable. */
    val match: String? = null,
    /** APK: pinned signer certificate SHA-256 (catalogue `signer_sha256`); the APK is rejected if it differs. */
    val signers: List<String> = emptyList(),
    /** Other sources, in order, used when [source] is gone or every copy from it fails (catalogue `alt`). */
    val alternates: List<KitAlternate> = emptyList(),
)

/** An alternative source of a task, with the signers that source's APK must carry. */
@Serializable
data class KitAlternate(val source: KitSource, val signers: List<String> = emptyList())

/** A catalogue item of the profile that the phone cannot fetch (yet). */
@Serializable
data class KitUnsupported(val catalogId: String, val title: String, val reason: String) {
    /** [reason] codes: the app and the PC console turn them into plain sentences. */
    companion object {
        /** Placeholder for something this version cannot use yet (`planned`). */
        const val NOT_YET = "not_yet"
        /** OsmAnd maps (.obf): the phone does not download them yet. */
        const val OBF = "obf"
        /** The catalogue gives no place to download it from. */
        const val NO_SOURCE = "no_source"
    }
}

@Serializable
data class KitPlan(
    val request: KitRequest,
    val tasks: List<KitTask>,
    val unsupported: List<KitUnsupported>,
) {
    val estimatedBytes: Long get() = tasks.sumOf { it.estimatedBytes ?: 0L }
}

/**
 * Plan: catalogue + profile + languages + zones -> files to fetch (no network).
 * Order: small essentials first (critical, then the rest in catalogue order, maps after the
 * libraries they complement), so that when space runs out the important things are already there.
 */
object KitPlanner {
    /** Larger zones get no relief (a continent's would be tens of GB): about the size of a big country. */
    const val RELIEF_MAX_KM2 = 2_500_000.0

    /** Ends the title of each zone's relief task (the screen shows it translated). */
    const val RELIEF_TAG = " (relieve)"

    /** Folder of the translation models in OffArk/ (org.offark.app.translate.MtModels.ROOT). */
    const val MT_DIR = "translate/"

    fun plan(catalog: KitCatalog, request: KitRequest): KitPlan {
        val tasks = mutableListOf<KitTask>()
        val unsupported = mutableListOf<KitUnsupported>()
        val langs = request.languages.map { it.lowercase() }.toSet()
        val profile = KitRequest.canonicalProfile(request.profile)
        for (it in catalog.items) {
            // Zones asked for are always cut (maps only, with no library pack, is a valid kit).
            val inProfile = profile in it.profiles || (it.perRegion && it.source == "protomaps" && request.zones.isNotEmpty())
            if (!(inProfile || it.id in request.include) || it.id in request.exclude) continue
            if (!KitRequest.inLanguages(it, langs) && !KitRequest.keptByHand(it, request.include) &&
                !KitRequest.anyLanguage(catalog, profile, it)) continue
            val title = it.title ?: it.name ?: it.id
            if (it.planned) {
                unsupported += KitUnsupported(it.id, title, KitUnsupported.NOT_YET)
                continue
            }
            val license = it.license?.takeIf { l -> l.isNotBlank() && !it.licenseCheck }
            if (it.perRegion) {
                if (it.source == "mapterhorn") {
                    // Relief of each zone (F5): not for the world (or a continent), the relief would be huge.
                    for (z in request.zones.filterNot { z -> z.isWorld || KitSizes.areaKm2(z.bbox) > RELIEF_MAX_KM2 }) {
                        val zoom = minOf(it.maxzoom ?: 12, org.offark.app.maps.relief.ReliefData.zoomFor(z.bbox))
                        val name = org.offark.app.maps.relief.ReliefData.nameFor(z.name)
                        val zoneTitle = z.title.ifBlank { catalog.region(z.name)?.title ?: z.name }
                        tasks += KitTask("${it.id}:${z.name}", it.id, it.type, zoneTitle + RELIEF_TAG, license, false,
                            org.offark.app.maps.relief.ReliefData.estimateBytes(z.bbox, zoom),
                            KitSource.Mapterhorn(KitZone(name, zoneTitle + RELIEF_TAG, z.bbox, zoom)))
                    }
                } else if (it.source == "protomaps") {
                    // The basic world map (z0-6) is its own catalogue item; a detailed world (the world list) is a zone.
                    for (z in request.zones.filterNot { z -> z.isWorld && z.maxzoom <= 6 }) {
                        val zone = z.copy(maxzoom = minOf(z.maxzoom, it.maxzoom ?: 15))
                        // Catalogue regions carry a measured size (size_mb); custom zones an estimate (KitSizes),
                        // both replaced by the exact size when the engine plans the extract.
                        val estimate = catalog.region(zone.name)?.takeIf { r -> r.bbox == zone.bbox && r.maxzoom == zone.maxzoom }
                            ?.sizeMb?.let { mb -> (mb * 1_000_000).toLong() }
                            ?: zone.sizeHint
                            ?: KitSizes.estimateZoneBytes(catalog, zone.bbox).takeIf { zone.maxzoom == 15 }
                        tasks += KitTask("${it.id}:${zone.name}", it.id, it.type, zone.title.ifBlank { catalog.region(zone.name)?.title ?: zone.name },
                            license, false, estimate, KitSource.Protomaps(zone))
                    }
                } else if (it.type == "obf" && request.zones.isNotEmpty()) {
                    unsupported += KitUnsupported(it.id, title, KitUnsupported.OBF)
                }
                continue
            }
            if (it.source == "mozilla" && it.type == "mt") {
                // One task per pinned file, all under the item (translate/<from>-<to>/<file>).
                if (it.files.isEmpty()) { unsupported += KitUnsupported(it.id, title, KitUnsupported.NO_SOURCE); continue }
                for ((i, f) in it.files.withIndex()) {
                    tasks += KitTask("${it.id}:${f.path}", it.id, it.type, "$title (${i + 1}/${it.files.size})", license, it.critical, f.bytes,
                        KitSource.Pinned(f.url, MT_DIR + f.path, f.bytes, f.sha256.lowercase(), f.sha256.take(7).lowercase()))
                }
                continue
            }
            val source = sourceOf(catalog, it)
            if (source == null) {
                unsupported += KitUnsupported(it.id, title, KitUnsupported.NO_SOURCE)
                continue
            }
            val signers = it.signerSha256.map { s -> normSigner(s) }
            val alternates = it.alt.mapNotNull { a ->
                val src = sourceFrom(a.source, it.type, a.repo, a.asset, a.packageName ?: it.packageName, a.url, a.pattern) ?: return@mapNotNull null
                val pins = a.signerSha256.map { s -> normSigner(s) }.ifEmpty { signers }
                // A source without a published hash is only usable for an APK with a pinned signer.
                if (pins.isEmpty() && (src is KitSource.FdroidApi || src is KitSource.Listing) && it.type == "apk") null
                else KitAlternate(src, pins)
            }
            tasks += KitTask(it.id, it.id, it.type, title, license, it.critical, it.bytes ?: it.estimatedBytes, source, it.match,
                signers, alternates)
        }
        // Critical first; otherwise keep the catalogue order (stable sort).
        val ordered = tasks.sortedBy { if (it.critical || it.source is KitSource.Self) 0 else 1 }
        return KitPlan(request, ordered, unsupported)
    }

    private fun normSigner(s: String) = s.lowercase().replace(":", "")

    /** Network sources described by plain fields (main source or an `alt` entry). */
    private fun sourceFrom(source: String?, type: String, repo: String?, asset: String?, pkg: String?, url: String?, pattern: String?): KitSource? = when {
        source == "github" && repo != null && asset != null -> KitSource.Github(repo, asset)
        source == "fdroid" && repo != null && pkg != null -> KitSource.Fdroid(repo, pkg)
        source == "fdroid_api" && pkg != null && type == "apk" -> KitSource.FdroidApi(pkg, repo ?: "https://f-droid.org")
        source == "listing" && url != null && pattern != null -> KitSource.Listing(url, pattern)
        else -> null
    }

    private fun sourceOf(catalog: KitCatalog, it: CatalogItem): KitSource? = when {
        it.type == "zim" && it.kiwixDir != null && it.name != null -> KitSource.Kiwix(it.kiwixDir, it.name)
        it.source == "self" -> KitSource.Self
        // Our own libraries (Biblioteca del campo): one file at a fixed URL, pinned by size and SHA-256.
        it.type == "zim" && it.source == "pinned" && it.url != null && it.file != null && it.bytes != null && it.sha256 != null ->
            KitSource.Pinned(it.url, "zim/" + it.file, it.bytes, it.sha256.lowercase(), ZIM_DATE.find(it.file)?.groupValues?.get(1).orEmpty())
        it.source in setOf("github", "fdroid", "fdroid_api", "listing") ->
            sourceFrom(it.source, it.type, it.repo, it.asset, it.packageName, it.url, it.pattern)
        it.source == "hf" && it.repo != null && it.file != null && it.revision != null ->
            KitSource.HuggingFace(it.repo, it.file, it.revision, it.bytes, it.sha256?.lowercase())
        it.source == "protomaps" && it.type == "pmtiles" -> {
            val r = it.name?.let { n -> catalog.region(n) }
            val bbox = r?.bbox?.takeIf { b -> b.size == 4 } ?: listOf(-180.0, -85.0, 180.0, 85.0)
            KitSource.Protomaps(KitZone(it.name ?: "mundo-basico", it.title ?: r?.title ?: "", bbox, it.maxzoom ?: r?.maxzoom ?: 6))
        }
        else -> null
    }
}
