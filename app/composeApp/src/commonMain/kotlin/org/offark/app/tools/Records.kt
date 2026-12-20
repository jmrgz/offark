package org.offark.app.tools

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.KSerializer
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import org.offark.app.maps.mine.SecretDocs
import org.offark.app.maps.mine.SecurePlanDocs
import org.offark.app.tools.algo.Angles

/**
 * A list of records kept ENCRYPTED in the "Mi plan" store (one JSON document [doc]): the pantry (F33)
 * and the diary (F34). Compose state for the UI; writes are serialised and run in an app scope, so
 * leaving the screen never loses a save. "Borrar mis datos" wipes the store (SecurePlanStore.deleteAll)
 * and calls [reset]; the generation counter stops a save queued before the wipe from writing back.
 */
class SecureRecordList<T>(private val doc: String, private val serializer: KSerializer<T>, private val onChange: (List<T>) -> Unit = {}) {
    internal var store: SecretDocs = SecurePlanDocs
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = false }
    private val lock = Mutex()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var generation = 0

    var loaded by mutableStateOf(false); private set
    var items by mutableStateOf<List<T>>(emptyList()); private set

    internal fun encode(list: List<T>): String = json.encodeToString(ListSerializer(serializer), list)
    internal fun decode(text: String?): List<T> =
        text?.let { runCatching { json.decodeFromString(ListSerializer(serializer), it) }.getOrNull() }.orEmpty()

    suspend fun ensureLoaded() {
        if (loaded) return
        lock.withLock {
            if (loaded) return
            items = decode(runCatching { store.read(doc) }.getOrNull())
            loaded = true
            onChange(items) // data saved before the reminders existed
        }
    }

    /** Applies [change] to the list and saves it encrypted. */
    fun update(change: (List<T>) -> List<T>) {
        val gen = generation
        scope.launch {
            ensureLoaded()
            lock.withLock {
                if (gen != generation) return@withLock
                val next = change(items)
                items = next
                if (next.isEmpty()) runCatching { store.delete(doc) } else store.write(doc, encode(next))
                onChange(next)
            }
        }
    }

    /** Suspending variant for tests. */
    internal suspend fun updateNow(change: (List<T>) -> List<T>) {
        ensureLoaded()
        lock.withLock {
            val next = change(items)
            items = next
            if (next.isEmpty()) runCatching { store.delete(doc) } else store.write(doc, encode(next))
        }
    }

    /** After "Borrar mis datos" (the document itself is wiped with the whole store). */
    fun reset() {
        generation++
        items = emptyList()
        loaded = false
        onChange(emptyList())
    }
}

/** Calendar helpers on epoch days (days since 1970-01-01), no platform date API. */
object Days {
    data class Ymd(val y: Int, val m: Int, val d: Int)

    fun ymd(epochDay: Long): Ymd {
        val z = epochDay + 719468
        val era = (if (z >= 0) z else z - 146096) / 146097
        val doe = z - era * 146097
        val yoe = (doe - doe / 1460 + doe / 36524 - doe / 146096) / 365
        val y = yoe + era * 400
        val doy = doe - (365 * yoe + yoe / 4 - yoe / 100)
        val mp = (5 * doy + 2) / 153
        val d = doy - (153 * mp + 2) / 5 + 1
        val m = if (mp < 10) mp + 3 else mp - 9
        return Ymd((if (m <= 2) y + 1 else y).toInt(), m.toInt(), d.toInt())
    }

    fun of(y: Int, m: Int, d: Int): Long = Angles.daysFromCivil(y.toLong(), m, d)

    /** Same day [months] later (clamped to the month's last day). */
    fun plusMonths(epochDay: Long, months: Int): Long {
        val (y, m, d) = ymd(epochDay)
        val total = y * 12 + (m - 1) + months
        val ny = total / 12; val nm = total % 12 + 1
        val last = (of(if (nm == 12) ny + 1 else ny, if (nm == 12) 1 else nm + 1, 1) - of(ny, nm, 1)).toInt()
        return of(ny, nm, minOf(d, last))
    }

    /** "17/11/2026" (es) or "2026-11-17" (others: ISO, unambiguous). */
    fun format(epochDay: Long, lang: String): String {
        val (y, m, d) = ymd(epochDay)
        val mm = m.toString().padStart(2, '0'); val dd = d.toString().padStart(2, '0')
        return if (org.offark.app.data.dayFirstDates(lang)) "$dd/$mm/$y" else "$y-$mm-$dd"
    }

    /** Parses "17/11/2026", "17-11-2026", "2026-11-17" or "11/2026" (= last day of that month). */
    fun parse(text: String): Long? {
        val parts = text.trim().split('/', '-', '.', ' ').filter { it.isNotEmpty() }.map { it.toIntOrNull() ?: return null }
        val (y, m, d) = when (parts.size) {
            3 -> if (parts[0] > 31) Triple(parts[0], parts[1], parts[2]) else Triple(parts[2], parts[1], parts[0])
            2 -> Triple(parts[1], parts[0], 0)
            else -> return null
        }
        val year = if (y < 100) 2000 + y else y
        if (m !in 1..12 || year !in 1970..2200) return null
        val nextMonth = if (m == 12) of(year + 1, 1, 1) else of(year, m + 1, 1)
        val last = (nextMonth - of(year, m, 1)).toInt()
        if (d == 0) return of(year, m, last)
        if (d !in 1..last) return null
        return of(year, m, d)
    }
}

// -----------------------------------------------------------------------------------------------
// Pantry (F33)
// -----------------------------------------------------------------------------------------------

enum class PantryCategory { WATER, CANNED, DRY, FRESH, MEDICINE, BATTERIES, HYGIENE, OTHER }

@Serializable
data class PantryItem(
    val id: Long,
    val name: String,
    val qty: String = "",
    val cat: String = PantryCategory.OTHER.name,
    /** Best-before / expiry date (epoch day), or null if it does not expire. */
    val expiry: Long? = null,
    val added: Long = 0,
) {
    val category: PantryCategory get() = PantryCategory.entries.firstOrNull { it.name == cat } ?: PantryCategory.OTHER
}

object Pantry {
    const val DOC = "tools.pantry"
    /** "Rota esto pronto": expired or expiring within this many days. */
    const val SOON_DAYS = 30

    val list = SecureRecordList(DOC, PantryItem.serializer()) { items -> org.offark.app.reminders.Reminders.setPantryExpiries(items.mapNotNull { it.expiry }) }

    enum class Status { EXPIRED, SOON, OK, NO_DATE }

    fun status(item: PantryItem, today: Long): Status = when {
        item.expiry == null -> Status.NO_DATE
        item.expiry < today -> Status.EXPIRED
        item.expiry <= today + SOON_DAYS -> Status.SOON
        else -> Status.OK
    }

    /** By expiry (soonest first; no date last), then by name. */
    fun sorted(items: List<PantryItem>): List<PantryItem> =
        items.sortedWith(compareBy<PantryItem>({ it.expiry ?: Long.MAX_VALUE }, { it.name.lowercase() }))

    /** Expired or expiring soon, soonest first. */
    fun rotateSoon(items: List<PantryItem>, today: Long): List<PantryItem> =
        sorted(items).filter { status(it, today) == Status.EXPIRED || status(it, today) == Status.SOON }

    /** Plain-text export, one line per item: "Arroz · 2 kg · 17/11/2026". */
    fun toText(title: String, items: List<PantryItem>, lang: String, catName: (PantryCategory) -> String, noDate: String): String = buildString {
        appendLine(title)
        sorted(items).groupBy { it.category }.entries.sortedBy { it.key.ordinal }.forEach { (cat, list) ->
            appendLine()
            appendLine(catName(cat))
            list.forEach { i ->
                val parts = listOfNotNull(i.name, i.qty.takeIf { it.isNotBlank() }, i.expiry?.let { Days.format(it, lang) } ?: noDate)
                appendLine("- " + parts.joinToString(" · "))
            }
        }
    }.trimEnd()
}

// -----------------------------------------------------------------------------------------------
// Diary (F34)
// -----------------------------------------------------------------------------------------------

enum class DiaryCategory { INCIDENT, SYMPTOM, MEDICATION, NOTE }

@Serializable
data class DiaryEntry(
    val id: Long,
    val time: Long,
    val cat: String = DiaryCategory.NOTE.name,
    val text: String,
) {
    val category: DiaryCategory get() = DiaryCategory.entries.firstOrNull { it.name == cat } ?: DiaryCategory.NOTE
}

object Diary {
    const val DOC = "tools.diary"
    val list = SecureRecordList(DOC, DiaryEntry.serializer())

    private fun fold(s: String): String = buildString {
        for (c in s.lowercase()) append(
            when (c) {
                'á', 'à', 'ä', 'â' -> 'a'; 'é', 'è', 'ë', 'ê' -> 'e'; 'í', 'ì', 'ï', 'î' -> 'i'
                'ó', 'ò', 'ö', 'ô' -> 'o'; 'ú', 'ù', 'ü', 'û' -> 'u'; 'ñ' -> 'n'; 'ç' -> 'c'
                else -> c
            }
        )
    }

    /** Newest first; [query] matches words anywhere (case and accent insensitive); [cat] filters. */
    fun search(entries: List<DiaryEntry>, query: String, cat: DiaryCategory? = null): List<DiaryEntry> {
        val words = fold(query).split(' ').filter { it.isNotBlank() }
        return entries.filter { e ->
            (cat == null || e.category == cat) && fold(e.text).let { t -> words.all { it in t } }
        }.sortedByDescending { it.time }
    }

    /** Plain-text export, oldest first so it reads as a log: "17/11/2026 14:32 · Síntoma · fiebre 38,5". */
    fun toText(title: String, entries: List<DiaryEntry>, stamp: (Long) -> String, catName: (DiaryCategory) -> String): String = buildString {
        appendLine(title)
        entries.sortedBy { it.time }.forEach { e -> appendLine("${stamp(e.time)} · ${catName(e.category)} · ${e.text}") }
    }.trimEnd()
}
