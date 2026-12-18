package org.offark.app.tools

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import org.offark.app.platform.SecurePlanStore
import org.offark.app.platform.nowMillis
import kotlin.io.encoding.Base64
import kotlin.io.encoding.ExperimentalEncodingApi
import kotlin.random.Random

/*
 * "Documentos importantes" (F63): photos of ID cards, passports, insurance, prescriptions, deeds… kept on the
 * phone, encrypted like the family plan (SecurePlanStore: AES-256-GCM, key in the Android Keystore), and wiped
 * with everything else by the panic PIN and the emergency wipe (SecurePlanStore.deleteAll).
 *
 * Stored as one index ("docs-index", JSON) and one entry per page ("doc-<id>-<n>", the JPEG in base64). The
 * platform shrinks each photo before it gets here (DocPicker), so a page is a few hundred KB.
 */

enum class DocCategory { ID, HEALTH, INSURANCE, PROPERTY, MONEY, FAMILY, OTHER;
    companion object { fun of(s: String?) = entries.firstOrNull { it.name == s } ?: OTHER }
}

@Serializable
data class DocMeta(val id: String, val title: String, val category: String, val pages: Int, val added: Long, val note: String = "")

/** Where the vault keeps its text: the encrypted store on the phone; memory in tests. */
interface DocTextStore {
    suspend fun read(id: String): String?
    suspend fun write(id: String, text: String)
    suspend fun delete(id: String)
}

@OptIn(ExperimentalEncodingApi::class)
class DocVault(private val store: DocTextStore, private val now: () -> Long = ::nowMillis) {
    var items by mutableStateOf<List<DocMeta>>(emptyList()); private set
    var loaded by mutableStateOf(false); private set
    private val lock = Mutex()
    private val json = Json { ignoreUnknownKeys = true }

    suspend fun load() = lock.withLock {
        if (loaded) return@withLock
        items = store.read(INDEX)?.let { runCatching { json.decodeFromString(ListSerializer(DocMeta.serializer()), it) }.getOrNull() } ?: emptyList()
        loaded = true
    }

    /** Forgets what is in memory (the store was wiped: "Borrar mis datos", panic PIN). */
    fun reset() { items = emptyList(); loaded = false }

    /** Saves a new document with its [pages] (JPEG bytes); the newest first. Pages are written before the index. */
    suspend fun add(title: String, category: DocCategory, pages: List<ByteArray>, note: String = ""): DocMeta? {
        if (pages.isEmpty()) return null
        load()
        return lock.withLock {
            val id = newId()
            val kept = pages.take(MAX_PAGES)
            kept.forEachIndexed { n, bytes -> store.write(pageKey(id, n), Base64.encode(bytes)) }
            val meta = DocMeta(id, title.trim().take(MAX_TITLE).ifBlank { "?" }, category.name, kept.size, now(), note.trim().take(MAX_NOTE))
            saveIndex(listOf(meta) + items)
            meta
        }
    }

    /** New title, category or note; the pages stay. */
    suspend fun update(meta: DocMeta) = lock.withLock {
        if (items.none { it.id == meta.id }) return@withLock
        saveIndex(items.map { if (it.id == meta.id) meta.copy(title = meta.title.trim().take(MAX_TITLE).ifBlank { it.title }, note = meta.note.trim().take(MAX_NOTE)) else it })
    }

    suspend fun page(id: String, n: Int): ByteArray? {
        if (!isSafeId(id) || n !in 0 until MAX_PAGES) return null
        return store.read(pageKey(id, n))?.let { runCatching { Base64.decode(it) }.getOrNull() }
    }

    /** Removes a document: off the list first (so a cut never shows a document without pages), then its pages. */
    suspend fun delete(id: String) = lock.withLock {
        val meta = items.firstOrNull { it.id == id } ?: return@withLock
        saveIndex(items.filter { it.id != id })
        for (n in 0 until meta.pages) store.delete(pageKey(id, n))
    }

    private suspend fun saveIndex(list: List<DocMeta>) {
        store.write(INDEX, json.encodeToString(ListSerializer(DocMeta.serializer()), list))
        items = list
    }

    private fun newId(): String {
        while (true) {
            val id = Random.nextLong().toULong().toString(16).padStart(16, '0')
            if (items.none { it.id == id }) return id
        }
    }

    companion object {
        const val INDEX = "docs-index"
        const val MAX_PAGES = 20
        const val MAX_TITLE = 80
        const val MAX_NOTE = 500
        fun pageKey(id: String, n: Int) = "doc-$id-$n"
        fun isSafeId(id: String) = id.length == 16 && id.all { it in '0'..'9' || it in 'a'..'f' }

        /** Search by title, note or category name. */
        fun search(items: List<DocMeta>, query: String, names: (DocCategory) -> String): List<DocMeta> {
            val q = query.trim().lowercase()
            if (q.isEmpty()) return items
            return items.filter { q in it.title.lowercase() || q in it.note.lowercase() || q in names(DocCategory.of(it.category)).lowercase() }
        }
    }
}

/** The documents of this phone, in the encrypted store. */
object Documents {
    val vault = DocVault(object : DocTextStore {
        override suspend fun read(id: String) = SecurePlanStore.read(id)
        override suspend fun write(id: String, text: String) = SecurePlanStore.write(id, text)
        override suspend fun delete(id: String) = SecurePlanStore.delete(id)
    })
}
