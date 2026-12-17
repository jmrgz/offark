package org.offark.app.zim

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.offark.app.data.DriveItem
import org.offark.app.data.DriveState

/*
 * "En tus bibliotecas": the ZIM libraries (Kiwix files) of Mi kit and of the phone, opened with the
 * clean-room reader (ZimFile.kt). Finds article titles for Search / "Pregunta a OffArk" and serves
 * them to the in-app viewer. Full text (phase C, BM25): ZimTextSearch.kt.
 */

/**
 * Where a ZIM file is. [key] is stable for the same file ("file:<abs path>" or "saf:<path in OffArk/>").
 * A split file ("name.zimaa", "name.zimab"…, ZimSplit.kt) has the key of the whole "name.zim" and its
 * pieces in [parts] (same form as the key, without the prefix).
 */
data class ZimLocation(
    val key: String, val fileName: String, val size: Long, val item: DriveItem? = null, val parts: List<String> = emptyList(),
)

/** What the platform provides: finding files, positional reads, cluster decoders, a small cache folder. */
expect object ZimPlatform {
    val supported: Boolean
    val codecs: ZimCodecs
    /** ZIM files in the Mi kit folder (USB drive) and copies on the phone. */
    suspend fun locate(): List<ZimLocation>
    fun open(location: ZimLocation): ZimSource?
    fun readCache(name: String): ByteArray?
    fun writeCache(name: String, data: ByteArray)
    /** The viewer can draw the pages of a PDF as images (scanned books have no text to show). */
    val pdfPages: Boolean
}

class ZimBook internal constructor(val location: ZimLocation, val file: ZimFile) {
    /** First 16 hex digits of the file's UUID (host name of the viewer, ZimWeb.kt). */
    val id: String = file.header.uuidHex.take(16)
    val title: String = file.metadata("Title") ?: location.item?.displayTitle ?: location.fileName.substringBeforeLast('.')
    /** ISO 639-3, possibly a list ("spa", "eng", "spa,eng"). */
    val language: String = file.metadata("Language")?.lowercase() ?: ""
    val name: String = file.metadata("Name") ?: ""
    val creator: String = file.metadata("Creator") ?: ""
    val publisher: String = file.metadata("Publisher") ?: ""
    val source: String = file.metadata("Source") ?: ""
    val date: String = file.metadata("Date") ?: ""
    val license: String = file.metadata("License") ?: location.item?.license.orEmpty()
    val description: String = file.metadata("Description") ?: ""
    val search = ZimTitleSearch(file)

    /** Wikipedia text: CC BY-SA, the footer of each article says so. */
    val isWikipedia: Boolean
        get() = creator.equals("Wikipedia", true) || "wikipedia.org" in source.lowercase() || name.startsWith("wikipedia_")

    fun matchesLanguage(appLang: String): Boolean {
        val want = ZimLibrary.iso3(appLang)
        // "mul": several languages (our survival library, Spanish and English), counted as the reader's own
        return language.split(',', ' ').any { it.trim() == want || it.trim() == appLang || it.trim() == "mul" }
    }
}

class LibraryHit(val book: ZimBook, val hit: ZimTitleHit) {
    val bookId: String get() = book.id
    val path: String get() = ZimUrls.urlPath(book.file, hit.target)
}

object ZimLibrary {
    /** Bumped when the set of libraries changes or a title cache finishes (the UI searches again). */
    var version by mutableIntStateOf(0); private set

    private val mutex = Mutex()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    @kotlin.concurrent.Volatile private var books: List<ZimBook> = emptyList()
    private var driveSignature: String? = null
    private val building = HashSet<String>()

    fun iso3(lang: String): String = when (lang.lowercase()) {
        "es" -> "spa"; "en" -> "eng"; "fr" -> "fra"; "pt" -> "por"; "de" -> "deu"; "it" -> "ita"; "ca" -> "cat"
        "eu" -> "eus"; "gl" -> "glg"; "ar" -> "ara"; "ru" -> "rus"; "zh" -> "zho"; "uk" -> "ukr"; "ro" -> "ron"
        else -> lang.lowercase()
    }

    /** Opened libraries, re-scanned when Mi kit changes (other drive, new copy on the phone…). */
    suspend fun books(): List<ZimBook> {
        if (!ZimPlatform.supported) return emptyList()
        return withContext(Dispatchers.Default) {
            mutex.withLock {
                DriveState.ensureLoaded()
                val sig = "${DriveState.status}|${DriveState.manifest?.generated}|${DriveState.manifest?.items?.size}|${DriveState.localVersion}"
                if (sig != driveSignature) {
                    driveSignature = sig
                    reopen(runCatching { ZimPlatform.locate() }.getOrDefault(emptyList()))
                }
                books
            }
        }
    }

    /** Forgets the open files (the drive was unplugged): the next [books] call scans again. */
    suspend fun reset() = mutex.withLock { driveSignature = null }

    private fun reopen(locations: List<ZimLocation>) {
        // A file found loose in the folder and catalogued later is opened again: UsbScreen finds it by its item.
        val keep = books.filter { b ->
            locations.any { it.key == b.location.key && it.size == b.location.size && it.item?.path == b.location.item?.path }
        }
        books.filterNot { it in keep }.forEach { it.file.close() }
        val opened = ArrayList(keep)
        for (loc in locations) {
            if (opened.any { it.location.key == loc.key }) continue
            val src = runCatching { ZimPlatform.open(loc) }.getOrNull() ?: continue
            val book = runCatching { ZimBook(loc, ZimFile.open(src, ZimPlatform.codecs)) }.getOrNull()
            if (book == null) { runCatching { src.close() }; continue }
            // The same file on the drive and copied to the phone: keep one (locate() lists phone copies first).
            if (opened.any { it.id == book.id }) { book.file.close(); continue }
            opened += book
        }
        books = opened
        version++
        opened.forEach { prepareCache(it) }
        // Full-text indexes (phase C): found next to each file or in the app's storage.
        scope.launch { runCatching { ZimTextSearch.refresh(opened) } }
        // An index build waiting for its USB drive may continue now (F44 phase C, automatic resume).
        ZimTextJobs.onLibrariesChanged()
    }

    /** Loads the normalized title cache, or builds it in the background (once per file). */
    private fun prepareCache(book: ZimBook) {
        val index = book.search.index ?: return
        if (book.search.cache != null || index.count > ZimTitleCache.MAX_TITLES) return
        val name = "titles-${book.file.header.uuidHex}-${index.count}.bin"
        if (!building.add(name)) return
        scope.launch {
            try {
                val cached = runCatching { ZimPlatform.readCache(name) }.getOrNull()?.let { ZimTitleCache.parse(it) }
                val cache = cached ?: ZimTitleCache.build(book.file, index) { book !in books }?.also { c ->
                    runCatching { ZimPlatform.writeCache(name, c.serialize()) }
                }
                if (cache != null && book in books) { book.search.cache = cache; version++ }
            } catch (_: Throwable) {
                // A damaged file keeps the plain binary search.
            } finally {
                building.remove(name)
            }
        }
    }

    fun book(id: String): ZimBook? = books.firstOrNull { it.id == id }

    /**
     * Article titles starting with [query] in every library: libraries in the app language first,
     * then exact titles first. At most [perBook] per library and [limit] in total.
     */
    suspend fun search(query: String, appLang: String, limit: Int = 12, perBook: Int = 6): List<LibraryHit> {
        if (query.trim().length < 2) return emptyList()
        val all = books()
        if (all.isEmpty()) return emptyList()
        return withContext(Dispatchers.Default) {
            val ordered = all.sortedByDescending { it.matchesLanguage(appLang) }
            val hits = ordered.flatMap { b -> runCatching { b.search.search(query, perBook) }.getOrDefault(emptyList()).map { LibraryHit(b, it) } }
            hits.sortedWith(compareBy({ !it.hit.exact }, { !it.book.matchesLanguage(appLang) })).take(limit)
        }
    }
}
