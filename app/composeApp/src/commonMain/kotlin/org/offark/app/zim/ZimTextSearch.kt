package org.offark.app.zim

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.offark.app.data.QaIndex
import org.offark.app.data.QaRepository
import org.offark.app.data.QaText

/*
 * Full-text search in the libraries (F44, phase C): which libraries have an index, the search itself
 * (passages in the same shape as the guide passages of "Pregunta a OffArk", always shown after them),
 * and the platform hooks of the background build queue (ZimTextJobs.kt).
 */

/** What the platform provides for full-text indexes. */
expect object ZimTextPlatform {
    val supported: Boolean
    /** Build folder of [book] in the app's own storage. */
    fun workDir(book: ZimBook): ZimTextDir?
    /** Index files that may belong to [book]: next to the ZIM first, then the app's storage. */
    fun indexSources(book: ZimBook): List<ZimSource>
    /** After a build: moves the index next to the ZIM when that folder is writable (else it stays). */
    fun install(book: ZimBook, dir: ZimTextDir)
    /** Starts (or wakes) the background service that runs [ZimTextJobs.runQueue]. */
    fun startService(): Boolean
    fun isCharging(): Boolean
    /** Free bytes in the app's storage, or -1 if unknown. */
    fun freeBytes(): Long
    /** RAM for postings during a build (depends on the phone). */
    fun memoryBudget(): Long
    /** Battery level 0..100, or -1 if unknown. */
    fun batteryPercent(): Int
    /** May the background service be started right now (see [ZimTextResume.foregroundAllowed])? */
    fun foregroundAllowed(): Boolean
    /** Schedules (or with null cancels) the system job that continues pending builds while the app is closed. */
    fun scheduleResume(plan: ZimTextResume.JobPlan?)
}

/** A passage of a library article: same fields as a guide passage (QaPassage), plus where to open it. */
class ZimPassage(
    val book: ZimBook,
    val article: ZimEntry,
    val title: String,
    val heading: String,
    val anchor: String,
    val excerpt: String,
    val text: String,
    val highlights: List<IntRange>,
    /** From a health library: shown with the health warning. */
    val medical: Boolean,
    val score: Double,
) {
    val bookId: String get() = book.id
    /** Path for the viewer, with "#anchor" when the passage is in a section. */
    val path: String get() = ZimUrls.withAnchor(ZimUrls.urlPath(book.file, article), anchor)
}

/** Question -> words with their terms (pure; tests use it directly). */
object ZimTextQuery {
    /** Synonym groups of the guides (data/ia-sinonimos.yaml) as stem -> other stems. */
    fun synonyms(groups: List<List<String>>, lang: String): Map<String, Set<String>> {
        val out = HashMap<String, MutableSet<String>>()
        for (grp in groups) {
            val stems = grp.mapNotNull { w -> QaText.words(w).firstOrNull()?.first?.let { QaText.stem(it, lang) } }.toSet()
            for (s in stems) out.getOrPut(s) { mutableSetOf() } += stems - s
        }
        return out
    }

    fun words(question: String, lang: String, synonyms: Map<String, Set<String>> = emptyMap()): List<Map<String, Double>> {
        val terms = ZimTextTerms.terms(question, lang).distinct()
        return terms.map { t ->
            val alts = LinkedHashMap<String, Double>()
            alts[t] = 1.0
            for (s in synonyms[t].orEmpty()) if (s !in terms) alts[s] = QaIndex.SYN_WEIGHT
            alts
        }
    }

    /**
     * Best passages of one library: at most [limit], two per article, none far below the best one.
     * Extracts each chosen article again to get the passage text.
     */
    fun passages(
        book: ZimBook, index: ZimTextIndex, words: List<Map<String, Double>>, lang: String, limit: Int, medical: Boolean,
        /** Called before extracting each article (PDFs are heavy): throws to stop a search nobody waits for. */
        checkCancelled: () -> Unit = {},
    ): List<ZimPassage> {
        val hits = index.search(words, limit * 12)
        val top = hits.firstOrNull()?.score ?: return emptyList()
        val maxMatched = hits.maxOf { it.matched }
        val perArticle = HashMap<Int, Int>()
        val picked = ArrayList<ZimTextHit>()
        for (h in hits) {
            if (picked.size >= limit || h.score < top * 0.35) break
            // With several question words, a passage must match at least half of the best match.
            if (maxMatched >= 2 && h.matched * 2 < maxMatched) continue
            val n = perArticle[h.entry] ?: 0
            if (n >= 2) continue
            perArticle[h.entry] = n + 1
            picked += h
        }
        val terms = words.flatMap { it.keys }.toSet()
        val articles = HashMap<Int, Pair<ZimEntry, List<ZimTextPassage>>?>()
        val titles by lazy { ZimDocTitles.of(book.file) }
        return picked.mapNotNull { h ->
            checkCancelled()
            val (entry, ps) = articles.getOrPut(h.entry) {
                runCatching {
                    val e = book.file.entry(h.entry)
                    e to ZimDocText.passages(book.file, e, cached = true)
                }.getOrNull()
            } ?: return@mapNotNull null
            val p = ps.getOrNull(h.number) ?: return@mapNotNull null
            val (excerpt, marks) = if (lang == "es" || lang == "en") QaIndex.excerpt(p.text, terms, lang)
            else (if (p.text.length > 420) p.text.take(420).substringBeforeLast(' ') + "…" else p.text) to emptyList()
            val title = if (ZimPdfText.isPdf(book.file.mimeType(entry))) ZimDocText.title(book.file, entry, titles) else entry.title
            ZimPassage(book, entry, title, p.heading, p.anchor, excerpt, p.text, marks, medical, h.score)
        }
    }
}

enum class ZimTextStatus { NONE, PARTIAL, STALE, READY, DAMAGED }

object ZimTextSearch {
    /** Bumped when an index appears, disappears or a build moves on (the UI reads the status again). */
    var version by mutableIntStateOf(0); private set

    private class Loaded(val key: String, val index: ZimTextIndex)
    // The maps below are only touched while holding [mutex]; readers on other threads (the UI) get the
    // immutable copies published by [publish].
    private val mutex = Mutex()
    private val loaded = HashMap<String, Loaded>()
    private val status = HashMap<String, ZimTextStatus>()
    private val partial = HashMap<String, Float>()
    @kotlin.concurrent.Volatile private var statusView: Map<String, ZimTextStatus> = emptyMap()
    @kotlin.concurrent.Volatile private var partialView: Map<String, Float> = emptyMap()
    @kotlin.concurrent.Volatile private var infoView: Map<String, ZimTextInfo> = emptyMap()
    private val synonymMutex = Mutex()
    private val synonymCache = HashMap<String, Map<String, Set<String>>>()
    /** One heavy search at a time: a search for an older query stops at its next check and the new one waits. */
    private val searchMutex = Mutex()

    fun status(book: ZimBook): ZimTextStatus = statusView[book.id] ?: ZimTextStatus.NONE
    /** Fraction done of an unfinished build (checkpoint), or null. */
    fun partial(book: ZimBook): Float? = partialView[book.id]
    fun info(book: ZimBook): ZimTextInfo? = infoView[book.id]

    /** Call with [mutex] held, after changing the maps. */
    private fun publish() {
        statusView = HashMap(status)
        partialView = HashMap(partial)
        infoView = loaded.mapValues { it.value.index.info }
        version++
    }

    /** Health libraries (WikiMed, medicine, first aid…): their passages carry the health warning. */
    fun isMedical(book: ZimBook): Boolean {
        val s = ZimText.normalize(listOf(book.name, book.title, book.description, book.location.fileName).joinToString(" "))
        return listOf("medic", "wikimed", "salud", "health", "first aid", "primeros auxilios", "enfermer", "nursing", "farmac", "pharma", "anatom")
            .any { it in s }
    }

    private fun locKey(book: ZimBook) = book.location.key + "|" + book.location.size

    /** Looks for the index of each library (cheap: header and trailer only). */
    suspend fun refresh(books: List<ZimBook>) {
        if (!ZimTextPlatform.supported) return
        withContext(Dispatchers.Default) {
            mutex.withLock {
                val ids = books.map { it.id }.toSet()
                loaded.keys.filter { it !in ids }.forEach { loaded.remove(it)?.index?.close() }
                for (b in books) {
                    val cur = loaded[b.id]
                    if (cur != null && cur.key == locKey(b)) continue
                    cur?.index?.close(); loaded.remove(b.id)
                    val expected = ZimTextBinding.of(b.file)
                    var st = ZimTextStatus.NONE
                    for (src in runCatching { ZimTextPlatform.indexSources(b) }.getOrDefault(emptyList())) {
                        if (loaded[b.id] != null) { runCatching { src.close() }; continue }
                        when (val r = ZimTextIndex.open(src, expected)) {
                            is ZimTextOpen.Ready -> { loaded[b.id] = Loaded(locKey(b), r.index); st = ZimTextStatus.READY }
                            is ZimTextOpen.Stale -> if (st == ZimTextStatus.NONE) st = ZimTextStatus.STALE
                            is ZimTextOpen.Damaged -> if (st == ZimTextStatus.NONE) st = ZimTextStatus.DAMAGED
                        }
                    }
                    if (st != ZimTextStatus.READY) {
                        val cp = runCatching { ZimTextPlatform.workDir(b)?.let { ZimTextCheckpoint.read(it) } }.getOrNull()
                        if (cp != null && cp.binding.matches(expected)) { st = ZimTextStatus.PARTIAL; partial[b.id] = cp.fraction } else partial.remove(b.id)
                    } else partial.remove(b.id)
                    status[b.id] = st
                }
                publish()
            }
        }
    }

    /** Forgets [book]'s index (a build finished or it was found damaged) and looks again. */
    suspend fun reload(book: ZimBook) {
        mutex.withLock { loaded.remove(book.id)?.index?.close(); publish() }
        refresh(listOf(book))
    }

    private suspend fun synonyms(lang: String): Map<String, Set<String>> = synonymMutex.withLock {
        synonymCache[lang]?.let { return@withLock it }
        val groups = runCatching { QaRepository.file(lang).syn }.getOrDefault(emptyList())
        ZimTextQuery.synonyms(groups, lang).also { synonymCache[lang] = it }
    }

    /**
     * Passages for [question] in every library with an index: libraries in the app language first,
     * then by score. At most [limit] in total.
     */
    suspend fun search(question: String, appLang: String, limit: Int = 5, onlyBook: String? = null): List<ZimPassage> {
        if (!ZimTextPlatform.supported || question.trim().length < 3) return emptyList()
        val books = ZimLibrary.books()
        if (infoView.isEmpty() && statusView.isEmpty()) refresh(books)
        val synApp = synonyms(appLang)
        return searchMutex.withLock { withContext(Dispatchers.Default) {
            val job = coroutineContext[Job]
            val ready = mutex.withLock { books.filter { onlyBook == null || it.id == onlyBook }.mapNotNull { b -> loaded[b.id]?.let { b to it.index } } }
            val out = ArrayList<Pair<Boolean, ZimPassage>>()
            for ((b, idx) in ready) {
                ensureActive()
                val lang = idx.info.lang
                val words = ZimTextQuery.words(question, lang, if (lang == appLang) synApp else emptyMap())
                if (words.isEmpty()) continue
                val res = try {
                    ZimTextQuery.passages(b, idx, words, lang, limit, isMedical(b)) { job?.ensureActive() }
                } catch (e: ZimFormatException) {
                    mutex.withLock { loaded.remove(b.id)?.index?.close(); status[b.id] = ZimTextStatus.DAMAGED; publish() }
                    emptyList()
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    emptyList()
                }
                res.forEach { out += b.matchesLanguage(appLang) to it }
            }
            out.sortedWith(compareBy<Pair<Boolean, ZimPassage>> { !it.first }.thenByDescending { it.second.score })
                .take(limit).map { it.second }
        } }
    }
}
