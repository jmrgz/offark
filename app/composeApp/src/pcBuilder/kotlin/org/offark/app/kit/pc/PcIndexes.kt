package org.offark.app.kit.pc

import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.isActive
import org.offark.app.kit.KitManifest
import org.offark.app.zim.AndroidZimCodecs
import org.offark.app.zim.ChannelZimSource
import org.offark.app.zim.FileZimTextDir
import org.offark.app.zim.ZimFile
import org.offark.app.zim.ZimTextBinding
import org.offark.app.zim.ZimTextBuildResult
import org.offark.app.zim.ZimTextBuilder
import org.offark.app.zim.ZimTextFormat
import org.offark.app.zim.ZimTextIndex
import org.offark.app.zim.ZimTextLang
import org.offark.app.zim.ZimTextOpen
import java.io.File

/**
 * Search inside the libraries' text (F44 phase C) prepared on the PC, so phones do not have to: the
 * same ZimTextBuilder as the phone and :composeApp:zimTextIndex, writing "<file>.zim.offark-idx" next to
 * each ZIM of the kit (where the app looks for it). Resumable: the work folder (checkpoint after every
 * segment) is OffArk/.offark-work/idx/<file>/, hidden so no manifest lists it.
 */
class PcIndexes(private val root: File, private val c: PcConsole) {
    enum class State { READY, MISSING, STALE, NOT_A_ZIM }

    data class Lib(val zim: File, val rel: String, val state: State)

    /** PC speed measured with Wikipedia Médica ES and WikiMed EN (0.18-0.36 s per MB of ZIM). */
    fun estimateSeconds(libs: List<Lib>): Long = libs.filter { it.state == State.MISSING || it.state == State.STALE }
        .sumOf { (it.zim.length() / 1_000_000.0 * SECONDS_PER_MB).toLong() }

    /** Every ZIM of the kit and whether its index is current. */
    fun scan(): List<Lib> = root.walkTopDown()
        .onEnter { d -> d == root || !d.name.startsWith(".") }
        .filter { it.isFile && it.name.endsWith(".zim", true) }
        .map { f -> f.relativeTo(root).invariantSeparatorsPath to f }
        .filter { (rel, _) -> KitManifest.included(rel) }
        .sortedBy { it.first }
        .map { (rel, f) -> Lib(f, rel, state(f)) }
        .toList()

    private fun indexOf(zim: File) = File(zim.path + ZimTextFormat.SUFFIX)

    /** The ZIM, or null if it is not a usable one; never leaves the file open (on Windows it would stay locked). */
    private fun openZim(f: File): ZimFile? {
        val src = runCatching { ChannelZimSource.of(f) }.getOrNull() ?: return null
        return runCatching { ZimFile.open(src, AndroidZimCodecs) }.onFailure { runCatching { src.close() } }.getOrNull()
    }

    private fun state(zim: File): State {
        val z = openZim(zim) ?: return State.NOT_A_ZIM
        try {
            val idx = indexOf(zim)
            if (!idx.isFile) return State.MISSING
            return when (val o = runCatching { ZimTextIndex.open(ChannelZimSource.of(idx), ZimTextBinding.of(z)) }.getOrNull()) {
                is ZimTextOpen.Ready -> { o.index.close(); State.READY }
                else -> State.STALE
            }
        } finally { z.close() }
    }

    /** Indexes left behind by a ZIM that is gone (replaced by a newer one on another PC or phone). */
    fun deleteOrphans(): Int {
        var n = 0
        root.walkTopDown().onEnter { d -> d == root || !d.name.startsWith(".") }
            .filter { it.isFile && it.name.endsWith(".zim" + ZimTextFormat.SUFFIX, true) }
            .forEach { idx -> if (!File(idx.path.removeSuffix(ZimTextFormat.SUFFIX)).isFile && idx.delete()) n++ }
        return n
    }

    /** Builds the missing or stale indexes. Returns how many were built; throws CancellationException when stopped. */
    suspend fun build(libs: List<Lib>, memoryBudget: Long = defaultBudget()): Int {
        var built = 0
        val todo = libs.filter { it.state == State.MISSING || it.state == State.STALE }
        for ((i, lib) in todo.withIndex()) {
            currentCoroutineContext().ensureActive()
            val ctx = currentCoroutineContext()
            val work = File(root, "$WORK/${lib.zim.name}")
            val zim = openZim(lib.zim) ?: continue
            val t0 = System.nanoTime()
            val result = try {
                val lang = ZimTextLang.of(zim.metadata("Language").orEmpty())
                if (work.isDirectory) c.line(c.t("  Continuando: ${lib.rel}", "  Resuming: ${lib.rel}"))
                ZimTextBuilder(zim, lang, FileZimTextDir(work), memoryBudget, cancelled = { !ctx.isActive }) { p ->
                    c.status(c.t("  Búsqueda en el texto [${i + 1}/${todo.size}] ", "  Text search [${i + 1}/${todo.size}] ") +
                        "${lib.zim.name}  %.0f %%".format(p.overall * 100))
                }.build()
            } finally { zim.close() }
            when (result) {
                is ZimTextBuildResult.Done -> {
                    val target = indexOf(lib.zim)
                    val made = File(work, ZimTextBuilder.INDEX)
                    target.delete()
                    if (!made.renameTo(target)) made.copyTo(target, overwrite = true)
                    work.deleteRecursively()
                    built++
                    val secs = (System.nanoTime() - t0) / 1_000_000_000L
                    c.line(c.t("  Búsqueda lista: ${lib.rel} (${result.info.articles} artículos, datos de búsqueda ${c.bytes(target.length())}, ${c.duration(secs)})",
                        "  Search ready: ${lib.rel} (${result.info.articles} articles, search data ${c.bytes(target.length())}, ${c.duration(secs)})"))
                }
                is ZimTextBuildResult.Cancelled -> { currentCoroutineContext().ensureActive(); return built }
                is ZimTextBuildResult.Failed -> c.problem(c.t("No se pudo preparar la búsqueda de ${lib.rel}.", "Could not prepare the search of ${lib.rel}."), result.reason, indent = "  ")
            }
        }
        File(root, WORK).let { w -> if (w.isDirectory && w.walkTopDown().none { it.isFile }) w.deleteRecursively() }
        File(root, ".offark-work").let { w -> if (w.isDirectory && w.walkTopDown().none { it.isFile }) w.deleteRecursively() }
        return built
    }

    companion object {
        const val WORK = ".offark-work/idx"
        const val SECONDS_PER_MB = 0.3

        /** Like ZimTextIndexCli (256 MB), less on a small heap. */
        fun defaultBudget(): Long = minOf(256L * 1024 * 1024, Runtime.getRuntime().maxMemory() / 4)
    }
}
