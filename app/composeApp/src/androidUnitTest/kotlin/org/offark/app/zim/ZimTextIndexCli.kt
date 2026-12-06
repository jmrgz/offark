package org.offark.app.zim

import java.io.File
import kotlin.system.exitProcess

/**
 * PC builder of the full-text index (F44 phase C): the same code as the phone, run on the JVM.
 *
 *   cd app
 *   ./gradlew :composeApp:zimTextIndex --args="build <file.zim> [<index file>]"
 *   ./gradlew :composeApp:zimTextIndex --args="query <file.zim> [--index <file>] <question>…"
 *   ./gradlew :composeApp:zimTextIndex --args="docs <file.zim> [<path prefix>]"   (what the extractor reads, per document)
 *   ./gradlew :composeApp:zimTextIndex --args="bench <file.zim> [--index <file>] <question>…"   (query times without / with the PDF cache)
 *   ./gradlew :composeApp:zimTextIndex --args="titles <file.zim> <prefix>…"   (title search, as in Buscar)
 *   ./gradlew :composeApp:zimTextIndex --args="home <file.zim>"   (the viewer's home page of a nautilus collection)
 *
 * The index is written next to the ZIM as "<file.zim>.offark-idx" (copy it into OffArk/zim/ on Mi kit,
 * beside its library: the app finds it there). Building can be stopped (Ctrl+C) and run again: it continues
 * from the last checkpoint kept in "<file.zim>.offark-idx.work/".
 */
object ZimTextIndexCli {
    @JvmStatic
    fun main(args: Array<String>) {
        if (args.size < 2 || args[0] !in setOf("build", "query", "docs", "bench", "titles", "home")) {
            System.err.println("usage: build <file.zim> [<index file>] | query <file.zim> [--index <file>] <question>… | docs <file.zim> [<prefix>]")
            exitProcess(2)
        }
        val zimFile = File(args[1])
        if (!zimFile.isFile) { System.err.println("not found: $zimFile"); exitProcess(1) }
        when (args[0]) {
            "build" -> {
                val target = File(args.getOrNull(2) ?: (zimFile.path + ZimTextFormat.SUFFIX))
                val r = build(zimFile, target, memoryBudget = 256L * 1024 * 1024) { p ->
                    print("\r  %-8s %5.1f %%".format(p.phase.name.lowercase(), p.overall * 100))
                }
                println()
                if (r !is ZimTextBuildResult.Done) { System.err.println("build failed: $r"); exitProcess(1) }
            }
            "query" -> {
                var rest = args.drop(2)
                var idx = File(zimFile.path + ZimTextFormat.SUFFIX)
                if (rest.firstOrNull() == "--index" && rest.size >= 2) { idx = File(rest[1]); rest = rest.drop(2) }
                for (q in rest) query(zimFile, idx, q, 5).forEach { println(it) }
            }
            "docs" -> docs(zimFile, args.getOrNull(2).orEmpty())
            "bench" -> {
                var rest = args.drop(2)
                var idx = File(zimFile.path + ZimTextFormat.SUFFIX)
                if (rest.firstOrNull() == "--index" && rest.size >= 2) { idx = File(rest[1]); rest = rest.drop(2) }
                bench(zimFile, idx, rest)
            }
            "titles" -> {
                val zim = ZimFile.open(ChannelZimSource.of(zimFile), AndroidZimCodecs)
                val s = ZimTitleSearch(zim)
                for (q in args.drop(2)) {
                    val t0 = System.nanoTime()
                    val hits = s.search(q, 8)
                    println("### $q  (%.1f ms)".format((System.nanoTime() - t0) / 1e6))
                    hits.forEach { println("  ${it.title}  ->  ${it.target.path}${if (it.inside) "  (word inside)" else ""}") }
                }
                zim.close()
            }
            "home" -> {
                val zim = ZimFile.open(ChannelZimSource.of(zimFile), AndroidZimCodecs)
                val style = ZimPageStyle("", { "" }, "", "", "%N% documents", "other format")
                when (val r = ZimServer.serve("b0", zim, "/", true, style)) {
                    is ZimResponse.Redirect -> {
                        val path = r.url.substringAfter(".invalid/")
                        println("main page: /$path")
                        val c = ZimServer.serve("b0", zim, "/$path", true, style)
                        println(if (c is ZimResponse.Content) c.bytes.decodeToString() else c.toString())
                    }
                    else -> println(r)
                }
                zim.close()
            }
        }
    }

    /** Builds [zimFile]'s index into [target] (via a work folder next to it). Prints a summary. */
    fun build(zimFile: File, target: File, memoryBudget: Long, progress: (ZimTextProgress) -> Unit = {}): ZimTextBuildResult {
        val zim = ZimFile.open(ChannelZimSource.of(zimFile), AndroidZimCodecs)
        try {
            val lang = ZimTextLang.of(zim.metadata("Language").orEmpty())
            val work = File(target.path + ".work")
            val dir = FileZimTextDir(work)
            val t0 = System.nanoTime()
            val r = ZimTextBuilder(zim, lang, dir, memoryBudget, progress = progress).build()
            val secs = (System.nanoTime() - t0) / 1e9
            if (r is ZimTextBuildResult.Done) {
                target.delete()
                if (!File(work, ZimTextBuilder.INDEX).renameTo(target)) return ZimTextBuildResult.Failed("cannot move the index to $target")
                work.deleteRecursively()
                println(
                    "\n%s: lang '%s', %d articles, %d passages, %d terms; index %.1f MB = %.1f %% of the ZIM (%.1f MB); %.1f s%s".format(
                        zimFile.name, lang, r.info.articles, r.info.passages, r.info.terms, target.length() / 1e6,
                        100.0 * target.length() / zimFile.length(), zimFile.length() / 1e6, secs, if (r.resumed) " (resumed)" else "",
                    ),
                )
            }
            return r
        } finally {
            zim.close()
        }
    }

    /** Prints each web page / PDF whose path starts with [prefix]: passages, words and the start of the text. */
    fun docs(zimFile: File, prefix: String) {
        val zim = ZimFile.open(ChannelZimSource.of(zimFile), AndroidZimCodecs)
        try {
            val titles = ZimDocTitles.of(zim)
            var docs = 0; var withText = 0; var words = 0L
            for (i in 0 until zim.header.entryCount) {
                val e = runCatching { zim.entry(i) }.getOrNull() ?: continue
                if (e.kind != ZimEntryKind.CONTENT || e.namespace != zim.articleNamespace || !e.path.startsWith(prefix)) continue
                val mime = zim.mimeType(e)
                if (!ZimDocText.isHtml(mime) && !ZimPdfText.isPdf(mime)) continue
                val t0 = System.nanoTime()
                val ps = runCatching { ZimDocText.passages(zim, e) }.getOrElse { println("  ${e.path}: ERROR $it"); continue }
                val ms = (System.nanoTime() - t0) / 1e6
                val w = ps.sumOf { p -> p.text.split(' ').count { it.isNotBlank() } }
                docs++; if (ps.isNotEmpty()) withText++; words += w
                println("%s | %s | %d passages, %d words, %.0f ms | %s".format(e.path, ZimDocText.title(zim, e, titles), ps.size, w, ms,
                    ps.firstOrNull()?.text?.replace('\n', ' ')?.take(160).orEmpty()))
            }
            println("$docs documents, $withText with text, $words words")
        } finally {
            zim.close()
        }
    }

    /**
     * Query times on [questions]: "cold" empties the PDF text cache before each query (what every query
     * cost before the cache), "warm" runs the same questions again three times with the cache.
     */
    fun bench(zimFile: File, indexFile: File, questions: List<String>) {
        val zim = ZimFile.open(ChannelZimSource.of(zimFile), AndroidZimCodecs)
        val idx = (ZimTextIndex.open(ChannelZimSource.of(indexFile), ZimTextBinding.of(zim)) as? ZimTextOpen.Ready)?.index
            ?: return println("index not usable")
        val book = ZimBook(ZimLocation("file:" + zimFile.path, zimFile.name, zimFile.length()), zim)
        fun run(q: String): Double {
            val t0 = System.nanoTime()
            ZimTextQuery.passages(book, idx, ZimTextQuery.words(q, idx.info.lang), idx.info.lang, 5, false)
            return (System.nanoTime() - t0) / 1e6
        }
        // JIT warm-up (not counted).
        questions.forEach { ZimPdfCache.clear(); run(it) }
        val cold = questions.map { ZimPdfCache.clear(); run(it) }
        ZimPdfCache.clear()
        questions.forEach { run(it) } // first pass fills the cache
        val warm = (1..3).flatMap { questions.map { q -> run(q) } }
        fun stats(l: List<Double>) = l.sorted().let { "median %.0f ms, max %.0f ms".format(it[it.size / 2], it.last()) }
        println("%s: %d questions; no cache: %s; with cache: %s; cache %d docs, %.1f M chars".format(
            zimFile.name, questions.size, stats(cold), stats(warm), ZimPdfCache.count, ZimPdfCache.size / 1e6))
        idx.close()
        zim.close()
    }

    /** Question -> printable lines with timing. */
    fun query(zimFile: File, indexFile: File, question: String, limit: Int): List<String> {
        val zim = ZimFile.open(ChannelZimSource.of(zimFile), AndroidZimCodecs)
        try {
            val idx = when (val o = ZimTextIndex.open(ChannelZimSource.of(indexFile), ZimTextBinding.of(zim))) {
                is ZimTextOpen.Ready -> o.index
                else -> return listOf("index not usable: $o")
            }
            try {
                val book = ZimBook(ZimLocation("file:" + zimFile.path, zimFile.name, zimFile.length()), zim)
                val t0 = System.nanoTime()
                val words = ZimTextQuery.words(question, idx.info.lang)
                val ps = ZimTextQuery.passages(book, idx, words, idx.info.lang, limit, false)
                val ms = (System.nanoTime() - t0) / 1e6
                return listOf("### $question  (%.0f ms)".format(ms)) + ps.map { p ->
                    "  %6.2f  %s › %s :: %s".format(p.score, p.title, p.heading.ifEmpty { "-" }, p.excerpt.replace('\n', ' ').take(140))
                }
            } finally {
                idx.close()
            }
        } finally {
            zim.close()
        }
    }
}
