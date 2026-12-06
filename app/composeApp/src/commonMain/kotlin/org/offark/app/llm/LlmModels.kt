package org.offark.app.llm

import org.offark.app.kit.CatalogItem
import org.offark.app.kit.KitCatalog

/*
 * "Respuesta con IA" (F19, docs/ia/DISENO_IA.md): which local models the app's engine can use, and which one
 * to use or recommend for the RAM of this phone. Pure Kotlin (tested on the JVM).
 *
 * Models are the GGUF items of catalog/manifest.yaml (`type: gguf`) that carry `ram_gb`: they come from Mi kit
 * (USB drive, SD card or the kit downloader) and the engine reads them where they are (LlmSources); `avail_gb` is
 * the free RAM for the context and buffers only, since the weights are memory-mapped.
 */

/** One model the engine knows: from the catalogue, or an unknown GGUF file (sizes estimated from the file). */
data class LlmModelSpec(
    val id: String,
    val title: String,
    val license: String,
    /** Minimum total RAM of the phone, MB. */
    val minRamMb: Long,
    /** Free RAM needed to load it, MB. */
    val availRamMb: Long,
    /** File size, bytes (catalogue or real file). */
    val bytes: Long,
    /** Case-insensitive pattern of the file name (catalogue `match`); null for an unknown file. */
    val match: String? = null,
    /** Short licence explanation (catalogue `license_note`), for restrictive licences. */
    val licenseNote: String? = null,
    /** Level of the local AI pack (catalogue `tier`: basica, media, avanzada); null for optional models. */
    val tier: String? = null,
) {
    /** Free licence (no use restrictions): only these are recommended or picked by default. */
    val permissive: Boolean get() = LlmModels.isPermissive(license)
}

/** A GGUF file on the phone and what it is. */
data class InstalledModel(val path: String, val spec: LlmModelSpec)

/** Does a model fit this phone? */
enum class RamFit {
    OK,
    /** The phone has enough RAM, but not free right now: close other apps. */
    LOW_NOW,
    /** The phone has too little RAM for this model. */
    TOO_SMALL,
}

object LlmModels {
    private const val GB = 1024L

    /** Licences without use restrictions (SPDX ids as written in the catalogue). */
    private val permissiveLicenses = setOf("apache-2.0", "mit", "bsd-2-clause", "bsd-3-clause", "0bsd", "cc0-1.0", "unlicense")

    fun isPermissive(license: String): Boolean = license.trim().lowercase() in permissiveLicenses

    /** The catalogue's models for the engine (GGUF items with `ram_gb`), in catalogue order. */
    fun fromCatalog(catalog: KitCatalog): List<LlmModelSpec> = catalog.items.mapNotNull { spec(it) }

    fun spec(it: CatalogItem): LlmModelSpec? {
        if (it.type != "gguf") return null
        val ram = it.ramGb ?: return null
        val bytes = it.bytes ?: it.estimatedBytes ?: 0L
        return LlmModelSpec(
            id = it.id,
            title = it.title ?: it.id,
            license = it.license ?: "",
            minRamMb = (ram * GB).toLong(),
            availRamMb = ((it.availGb ?: (bytes / 1e9 * 1.3 + 0.3)) * GB).toLong(),
            bytes = bytes,
            match = it.match,
            licenseNote = it.licenseNote,
            tier = it.tier,
        )
    }

    /**
     * What a GGUF file on the phone is: the catalogue model whose `match` is in its name, else an unknown
     * model with RAM estimated from the file (weights are memory-mapped; context and buffers on top).
     * Null for anything that is not a .gguf file.
     */
    fun identify(fileName: String, size: Long, specs: List<LlmModelSpec>): LlmModelSpec? {
        val name = fileName.substringAfterLast('/').substringAfterLast('\\')
        if (!name.endsWith(".gguf", ignoreCase = true)) return null
        specs.firstOrNull { s -> s.match != null && runCatching { Regex(s.match, RegexOption.IGNORE_CASE).containsMatchIn(name) }.getOrDefault(false) }
            ?.let { return it.copy(bytes = if (size > 0) size else it.bytes) }
        val mb = size / (1024 * 1024)
        // The weights are memory-mapped (the file stays on its storage, the system pages it in and out): the
        // free RAM it needs is the context and buffers, about a quarter of the file plus 300 MB.
        val avail = mb / 4 + 300
        return LlmModelSpec(
            id = "file:" + name.lowercase(),
            title = name.removeSuffix(".gguf").removeSuffix(".GGUF"),
            license = "",
            // A phone with about 3x the file size (and at least 3 GB) keeps most of the weights in memory.
            minRamMb = maxOf(3 * GB, (mb * 13 / 10 + 300) * 3),
            availRamMb = avail,
            bytes = size,
        )
    }

    /**
     * The phone has [needMb] of RAM as sold: Android reports less than the marketed size (kernel, GPU and modem
     * carve-outs: a "4 GB" phone says ~3.6 GB), so 85 % is enough. Unknown RAM (0) counts as enough.
     */
    fun phoneHas(totalRamMb: Long, needMb: Long): Boolean = totalRamMb <= 0 || totalRamMb * 100 >= needMb * 85

    fun fit(spec: LlmModelSpec, totalRamMb: Long, availRamMb: Long): RamFit = when {
        !phoneHas(totalRamMb, spec.minRamMb) -> RamFit.TOO_SMALL
        availRamMb in 1 until spec.availRamMb -> RamFit.LOW_NOW
        else -> RamFit.OK
    }

    /**
     * The installed models that fit a phone with [totalRamMb], best first: free licences first, then the
     * biggest (more capable).
     */
    fun ranked(installed: List<InstalledModel>, totalRamMb: Long): List<InstalledModel> =
        installed.filter { phoneHas(totalRamMb, it.spec.minRamMb) }
            .sortedWith(compareByDescending<InstalledModel> { it.spec.permissive }.thenByDescending { it.spec.bytes })

    /** The installed model to use on a phone with [totalRamMb]; null when none fits. */
    fun choose(installed: List<InstalledModel>, totalRamMb: Long): InstalledModel? = ranked(installed, totalRamMb).firstOrNull()

    /**
     * The model to load now: the best one ([ranked]) that also has enough free RAM, else a smaller installed
     * one that does. The [RamFit] says why there is none: TOO_SMALL (no model fits this phone) or LOW_NOW
     * (they fit, but too little RAM is free right now).
     */
    fun pick(installed: List<InstalledModel>, totalRamMb: Long, availRamMb: Long): Pair<InstalledModel?, RamFit> {
        val r = ranked(installed, totalRamMb)
        if (r.isEmpty()) return null to RamFit.TOO_SMALL
        val ok = r.firstOrNull { fit(it.spec, totalRamMb, availRamMb) == RamFit.OK }
        return if (ok != null) ok to RamFit.OK else null to RamFit.LOW_NOW
    }

    /**
     * The model to get for a phone with [totalRamMb]: the biggest tier of the AI pack that fits (free licences
     * only), or null when the phone is too small for all of them. Optional models (Gemma, Llama: restrictive
     * licences; Phi-4 mini: weak outside English) are never recommended.
     */
    fun recommend(specs: List<LlmModelSpec>, totalRamMb: Long): LlmModelSpec? {
        val pack = specs.filter { it.tier != null }.ifEmpty { specs }
        return pack.filter { it.permissive && phoneHas(totalRamMb, it.minRamMb) }.maxWithOrNull(compareBy<LlmModelSpec>({ it.minRamMb }, { it.bytes }))
    }

    /** Smallest RAM any catalogue model needs, MB (for "este móvil tiene poca RAM"). */
    fun minimumRamMb(specs: List<LlmModelSpec>): Long = specs.minOfOrNull { it.minRamMb } ?: (3 * GB)

    /** Context of the Básica and of unknown models, tokens: about 700 words of text next to the answer. */
    const val SMALL_CONTEXT = 2048
    /** Context of the Media and Avanzada: about 1,700 words (their `avail_gb` counts its memory). */
    const val LARGE_CONTEXT = 4096

    /** Tokens of context the engine opens [spec] with: more text only where the model makes use of it. */
    fun contextTokens(spec: LlmModelSpec): Int = if (spec.tier == "media" || spec.tier == "avanzada") LARGE_CONTEXT else SMALL_CONTEXT

    /** Threads for generation: the big cores (half of them, 2 to 4). */
    fun threads(cores: Int): Int = (cores / 2).coerceIn(2, 4)
}
