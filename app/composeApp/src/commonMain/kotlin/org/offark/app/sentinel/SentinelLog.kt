package org.offark.app.sentinel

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

/**
 * One line of the sentinel's history. [kind]: what happened (see [SentinelLog.ALARMS] and the armed/disarmed/link
 * kinds); [detail]: a measure ("+18 dB") or who did it ("guard", "screen", "sched"); [who]: the sentinel's name, on
 * the guard's phone.
 */
@Serializable
data class LogEntry(val at: Long, val kind: String, val detail: String = "", val who: String = "")

/** Where the history is kept: encrypted text by id (SecurePlanStore in the app, a map in tests). */
interface LogTextStore {
    suspend fun read(id: String): String?
    suspend fun write(id: String, text: String)
    suspend fun delete(id: String)
}

/**
 * F46 A: the sentinel's history on one phone, newest first. It survives restarts, kept encrypted (it tells when the
 * house is empty) and wiped with everything else by the panic PIN or "Delete my data". Bounded: the last [max]
 * entries and nothing older than [keepMs].
 */
class SentinelLog(
    private val store: LogTextStore,
    private val id: String,
    private val max: Int = MAX,
    private val keepMs: Long = KEEP_MS,
    private val now: () -> Long = { nowMillis() },
) {
    var entries by mutableStateOf<List<LogEntry>>(emptyList()); private set
    var loaded by mutableStateOf(false); private set
    private val lock = Mutex()

    suspend fun load() = lock.withLock {
        if (loaded) return@withLock
        val saved = runCatching { store.read(id)?.let { json.decodeFromString(LIST, it) } }.getOrNull().orEmpty()
        // Anything added before loading finished stays on top
        val early = entries.isNotEmpty()
        entries = trim(entries + saved)
        loaded = true
        if (early) store.write(id, json.encodeToString(LIST, entries))
    }

    /** Adds [e] on top and saves. */
    suspend fun add(e: LogEntry) = lock.withLock {
        entries = trim(listOf(e) + entries)
        if (loaded) store.write(id, json.encodeToString(LIST, entries))
    }

    suspend fun clear() = lock.withLock {
        entries = emptyList()
        store.delete(id)
    }

    /** Forgets what is in memory (its file was already wiped with everything else). */
    fun reset() { entries = emptyList(); loaded = false }

    private fun trim(list: List<LogEntry>): List<LogEntry> {
        val oldest = now() - keepMs
        return list.filter { it.at >= oldest }.sortedByDescending { it.at }.take(max)
    }

    companion object {
        const val MAX = 500
        const val KEEP_MS = 30L * 24 * 3600_000
        /** Kinds that are an alarm (the rest is arming, disarming and the link coming and going). */
        val ALARMS = setOf("noise", "knock", "motion", "off_restart", "off_local", "mesh", "silent", "link_lost")
        private val json = Json { ignoreUnknownKeys = true }
        private val LIST = ListSerializer(LogEntry.serializer())

        /** The app's store: encrypted, wiped by SecurePlanStore.deleteAll() with everything else. */
        val secure = object : LogTextStore {
            override suspend fun read(id: String) = SecurePlanStore.read(id)
            override suspend fun write(id: String, text: String) = SecurePlanStore.write(id, text)
            override suspend fun delete(id: String) = SecurePlanStore.delete(id)
        }
    }
}
