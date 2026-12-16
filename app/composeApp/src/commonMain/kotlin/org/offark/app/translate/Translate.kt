package org.offark.app.translate

/*
 * "Traducir" (F22, docs/DISENO_TRADUCCION.md): offline text translation with Bergamot (bergamot-translator,
 * MPL-2.0) and Mozilla's Firefox Translations models (MPL-2.0), both used unmodified.
 *
 * Models come from Mi kit (catalogue items `type: mt`): one folder per direction,
 *   OffArk/translate/<from>-<to>/model.<fromto>.intgemm.alphas.bin
 *                                lex.50.50.<fromto>.s2t.bin        (shortlist, optional but much faster)
 *                                vocab.<fromto>.spm                (or srcvocab.* + trgvocab.*)
 * and are copied to the phone ("Instalar en el móvil", the app's files/drive/translate/…) because the
 * engine needs real files. Pairs without English (es -> fr) go through English in two steps, like Firefox.
 * This file is pure Kotlin (tested on the JVM); the engine is [Translator] (Android: JNI, browser: none).
 */

/** One installed direction: the files of translate/<from>-<to>/ (paths as the platform reads them). */
data class MtDirection(
    val from: String,
    val to: String,
    val model: String,
    val srcVocab: String,
    val trgVocab: String,
    /** Lexical shortlist; null when missing (translation still works, slower). */
    val shortlist: String?,
) {
    val key: String get() = "$from-$to"
}

object MtModels {
    /** Folder of the models in Mi kit and, under files/drive/, on the phone. */
    const val ROOT = "translate"
    const val PIVOT = "en"

    private val DIR = Regex("^[a-z]{2,3}-[a-z]{2,3}$")
    private val MODEL = Regex("^model\\.[a-z]+\\.intgemm\\.alphas\\.bin$")
    private val LEX = Regex("^lex\\..*\\.s2t\\.bin$")
    private val VOCAB = Regex("^vocab\\..*\\.spm$")
    private val SRC_VOCAB = Regex("^srcvocab\\..*\\.spm$")
    private val TRG_VOCAB = Regex("^trgvocab\\..*\\.spm$")

    /** "translate/es-en/model.esen.intgemm.alphas.bin" -> ("es-en", "model…"); null for anything else. */
    fun split(path: String): Pair<String, String>? {
        val p = path.replace('\\', '/').trimStart('/')
        val i = p.indexOf("$ROOT/")
        if (i < 0 || (i > 0 && p[i - 1] != '/')) return null
        val parts = p.substring(i + ROOT.length + 1).split('/')
        if (parts.size != 2 || !DIR.matches(parts[0]) || parts[1].isEmpty()) return null
        return parts[0] to parts[1]
    }

    /**
     * Complete directions among [paths] (files of the phone or of Mi kit, any prefix before translate/):
     * a model and its vocabulary are required, the shortlist is used when present. Sorted by key.
     */
    fun directions(paths: Collection<String>): List<MtDirection> {
        val byDir = LinkedHashMap<String, MutableList<String>>()
        for (p in paths) {
            val (dir, _) = split(p) ?: continue
            byDir.getOrPut(dir) { mutableListOf() } += p.replace('\\', '/')
        }
        return byDir.mapNotNull { (dir, files) ->
            fun pick(r: Regex) = files.filter { r.matches(it.substringAfterLast('/')) }.minOrNull()
            val model = pick(MODEL) ?: return@mapNotNull null
            val vocab = pick(VOCAB)
            val src = pick(SRC_VOCAB) ?: vocab ?: return@mapNotNull null
            val trg = pick(TRG_VOCAB) ?: vocab ?: return@mapNotNull null
            val (from, to) = dir.split('-')
            if (from == to) return@mapNotNull null
            MtDirection(from, to, model, src, trg, pick(LEX))
        }.sortedBy { it.key }
    }

    /** [installed] plus the directions that are only in the packs (copied to the phone when first used). */
    fun withPacks(installed: List<MtDirection>, packs: List<MtDirection>): List<MtDirection> =
        installed + packs.filter { p -> installed.none { it.key == p.key } }

    /** The models to use for [from] -> [to]: the direct one, or two through English; null if not installed. */
    fun route(dirs: List<MtDirection>, from: String, to: String): List<MtDirection>? {
        if (from == to) return null
        dirs.firstOrNull { it.from == from && it.to == to }?.let { return listOf(it) }
        if (from == PIVOT || to == PIVOT) return null
        val a = dirs.firstOrNull { it.from == from && it.to == PIVOT } ?: return null
        val b = dirs.firstOrNull { it.from == PIVOT && it.to == to } ?: return null
        return listOf(a, b)
    }

    /** Every language that can be translated from or to with what is installed. */
    fun languages(dirs: List<MtDirection>): List<String> = dirs.flatMap { listOf(it.from, it.to) }.distinct().sorted()

    /** Languages [from] can be translated into (directly or through English). */
    fun targets(dirs: List<MtDirection>, from: String): List<String> =
        languages(dirs).filter { it != from && route(dirs, from, it) != null }

    /**
     * The pair to show when the tool opens: the last one used if still possible, else [preferred] (the app's
     * language) to another language, else the first direction installed. Null when nothing is installed.
     */
    fun defaultPair(dirs: List<MtDirection>, last: Pair<String, String>?, preferred: String): Pair<String, String>? {
        if (last != null && route(dirs, last.first, last.second) != null) return last
        targets(dirs, preferred).let { t -> if (t.isNotEmpty()) return preferred to (if (PIVOT in t) PIVOT else t.first()) }
        return dirs.firstOrNull()?.let { it.from to it.to }
    }

    /**
     * Bergamot configuration of one direction (the options Firefox Translations uses for these models:
     * greedy search, int8 matrices with the precomputed alphas, shortlist). Paths are written as they are,
     * quoted for YAML.
     */
    fun config(d: MtDirection): String = buildString {
        fun q(s: String) = "\"" + s.replace("\\", "\\\\").replace("\"", "\\\"") + "\""
        appendLine("models:")
        appendLine("  - ${q(d.model)}")
        appendLine("vocabs:")
        appendLine("  - ${q(d.srcVocab)}")
        appendLine("  - ${q(d.trgVocab)}")
        if (d.shortlist != null) {
            appendLine("shortlist:")
            appendLine("  - ${q(d.shortlist)}")
            appendLine("  - false")
        }
        appendLine("beam-size: 1")
        appendLine("normalize: 1.0")
        appendLine("word-penalty: 0")
        appendLine("max-length-break: 128")
        appendLine("mini-batch-words: 1024")
        appendLine("workspace: 128")
        appendLine("max-length-factor: 2.0")
        appendLine("skip-cost: true")
        appendLine("cpu-threads: 0")
        appendLine("quiet: true")
        appendLine("quiet-translation: true")
        appendLine("gemm-precision: int8shiftAlphaAll")
    }

    /** Longest text translated at once (the engine splits it into sentences; this keeps a tap under a few seconds). */
    const val MAX_CHARS = 2000
}

/**
 * Mi kit side: the `type: mt` items of the USB drive manifest, grouped by language pair. A pair is the
 * set of files of one catalogue item (both directions), e.g. "es" <-> "en".
 */
data class MtKitPair(
    /** The non-English language (or the first one, for a pair without English). */
    val lang: String,
    val other: String,
    /** Manifest paths (translate/…). */
    val paths: List<String>,
    val bytes: Long,
)

object MtKit {
    /** Groups manifest items ([path] to [size]) of `translate/` into pairs; only pairs with a complete direction. */
    fun pairs(items: List<Pair<String, Long>>): List<MtKitPair> {
        val dirs = MtModels.directions(items.map { it.first })
        val byPair = LinkedHashMap<Pair<String, String>, MutableList<Pair<String, Long>>>()
        for ((path, size) in items) {
            val (dir, _) = MtModels.split(path) ?: continue
            val (a, b) = dir.split('-')
            if (dirs.none { it.from == a && it.to == b }) continue
            val key = pairKey(a, b)
            byPair.getOrPut(key) { mutableListOf() } += path to size
        }
        return byPair.map { (k, files) -> MtKitPair(k.first, k.second, files.map { it.first }.sorted(), files.sumOf { it.second }) }
            .sortedBy { it.lang }
    }

    /** (es, en) and (en, es) are the same pair: the non-English language first. */
    fun pairKey(a: String, b: String): Pair<String, String> = when {
        b == MtModels.PIVOT -> a to b
        a == MtModels.PIVOT -> b to a
        else -> if (a < b) a to b else b to a
    }
}
