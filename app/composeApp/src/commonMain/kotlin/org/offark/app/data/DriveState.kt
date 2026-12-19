package org.offark.app.data

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.jetbrains.compose.resources.ExperimentalResourceApi
import org.offark.app.generated.resources.Res
import org.offark.app.platform.CopyOutcome
import org.offark.app.platform.DriveAccess
import org.offark.app.platform.KeyValueStore
import org.offark.app.platform.UsbDrive

enum class DriveStatus { LOADING, NOT_CONFIGURED, UNAVAILABLE, NO_MANIFEST, INVALID, TOO_NEW, READY, DEMO }

/** Verification result of one item (on demand). */
enum class VerifyResult { OK, MISMATCH, ERROR }

/**
 * App-wide state of the USB drive: shared by the Pendrive tab and the "More on the USB drive"
 * card of guides. Copies and checks run in an app scope so they survive navigation.
 */
object DriveState {
    var status by mutableStateOf(DriveStatus.LOADING); private set
    /** The current manifest; when the drive is UNAVAILABLE, the last one seen (to open copies on the phone). */
    var manifest by mutableStateOf<DriveManifest?>(null); private set
    var folderName by mutableStateOf(""); private set
    var detail by mutableStateOf(""); private set
    /** Bumped when copies on the phone change, so the UI re-reads them. */
    var localVersion by mutableIntStateOf(0); private set

    val copying = mutableStateMapOf<String, Float>()
    val verifying = mutableStateMapOf<String, Float>()
    val verified = mutableStateMapOf<String, VerifyResult>()

    /** The drive is connected and readable (not the cached manifest, not the web demo). */
    val live: Boolean get() = status == DriveStatus.READY

    private const val KEY_LAST = "usb.lastManifest"
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val mutex = Mutex()
    private var loaded = false
    private var reindexing = false

    suspend fun ensureLoaded() { if (!loaded) refresh() }

    suspend fun refresh(): Unit = mutex.withLock {
        loaded = true
        if (!UsbDrive.supported) { loadDemo(); return@withLock }
        when (val a = UsbDrive.read()) {
            DriveAccess.NotConfigured -> set(DriveStatus.NOT_CONFIGURED, null)
            is DriveAccess.Unavailable -> set(DriveStatus.UNAVAILABLE, cached(), if (a.permissionLost) "permission" else "")
            is DriveAccess.NoManifest -> { folderName = a.folderName; set(DriveStatus.NO_MANIFEST, null) }
            is DriveAccess.Manifest -> {
                folderName = a.folderName
                when (val p = DriveManifests.parse(a.text)) {
                    is ManifestParse.Ok -> {
                        KeyValueStore.put(KEY_LAST, a.text); set(DriveStatus.READY, p.manifest)
                        // Changed outside the app (file manager, PC)? Rewrite the manifest and show it (F79).
                        if (!reindexing) { reindexing = true; scope.launch { try { if (runCatching { UsbDrive.reindexIfChanged() }.getOrDefault(false)) refresh() } finally { reindexing = false } } }
                    }
                    is ManifestParse.TooNew -> set(DriveStatus.TOO_NEW, null, p.format.toString())
                    is ManifestParse.Invalid -> set(DriveStatus.INVALID, null, p.reason)
                }
            }
        }
    }

    private fun set(s: DriveStatus, m: DriveManifest?, d: String = "") {
        if (manifest != m) verified.clear()
        manifest = m; detail = d; status = s
    }

    private fun cached(): DriveManifest? =
        KeyValueStore.get(KEY_LAST)?.let { (DriveManifests.parse(it) as? ManifestParse.Ok)?.manifest }

    @OptIn(ExperimentalResourceApi::class)
    private suspend fun loadDemo() {
        val text = runCatching { Res.readBytes("files/drive/sample-manifest.json").decodeToString() }.getOrNull()
        val m = text?.let { (DriveManifests.parse(it) as? ManifestParse.Ok)?.manifest }
        folderName = "OffArk"
        set(DriveStatus.DEMO, m)
    }

    fun forget() {
        UsbDrive.forget()
        KeyValueStore.put(KEY_LAST, null)
        scope.launch { refresh() }
    }

    fun copy(item: DriveItem, onDone: (CopyOutcome) -> Unit) {
        if (item.id in copying) return
        copying[item.id] = 0f
        scope.launch {
            val r = runCatching { UsbDrive.copyToPhone(item) { copying[item.id] = it } }
                .getOrElse { CopyOutcome.Failed(it.message ?: "") }
            copying.remove(item.id)
            localVersion++
            onDone(r)
        }
    }

    fun deleteCopy(item: DriveItem) { UsbDrive.deleteLocalCopy(item); localVersion++ }

    /**
     * The files that make up [item] as one thing to remove: a translator is several files (both directions,
     * model, vocabulary…) listed one by one with the same title; anything else is its own file.
     */
    fun packGroup(item: DriveItem): List<DriveItem> {
        val all = manifest?.items.orEmpty()
        return if (item.type == "mt" && item.title.isNotBlank()) all.filter { it.type == "mt" && it.title == item.title }.ifEmpty { listOf(item) }
        else listOf(item)
    }

    /** "Quitar de mis packs": removes [items] from the packs folder (and their copies on the phone). */
    fun removeFromPacks(items: List<DriveItem>, onDone: (org.offark.app.platform.RemoveOutcome) -> Unit) {
        scope.launch {
            val r = runCatching { UsbDrive.removeFromPacks(items.map { it.path }) }
                .getOrElse { org.offark.app.platform.RemoveOutcome.FAILED }
            if (r == org.offark.app.platform.RemoveOutcome.DONE) {
                items.forEach { runCatching { UsbDrive.deleteLocalCopy(it) } }
                localVersion++
            }
            refresh()
            onDone(r)
        }
    }

    fun verify(item: DriveItem) {
        val expected = item.sha256 ?: return
        if (item.id in verifying) return
        verifying[item.id] = 0f
        verified.remove(item.id)
        scope.launch {
            val h = runCatching { UsbDrive.sha256(item) { verifying[item.id] = it } }.getOrNull()
            verifying.remove(item.id)
            verified[item.id] = when {
                h == null -> VerifyResult.ERROR
                h.equals(expected, ignoreCase = true) -> VerifyResult.OK
                else -> VerifyResult.MISMATCH
            }
        }
    }
}

/** Summary of "Mi kit" for Home and the tab badge (Home v2). */
enum class KitState {
    /** Still reading, or a state Home should not comment on (catalogue for a newer app). */
    UNKNOWN,
    /** No OffArk folder chosen, folder without catalogue, damaged catalogue, or never seen. */
    NOT_READY,
    /** A catalogue was read (now, or the last one seen when the kit is not connected). */
    READY,
}

object Kit {
    /** After this many months Home says "Revisa tu kit". */
    const val STALE_MONTHS = 6

    val state: KitState
        get() = when (DriveState.status) {
            DriveStatus.LOADING, DriveStatus.TOO_NEW -> KitState.UNKNOWN
            DriveStatus.READY, DriveStatus.DEMO -> KitState.READY
            DriveStatus.UNAVAILABLE -> if (DriveState.manifest != null) KitState.READY else KitState.NOT_READY
            DriveStatus.NOT_CONFIGURED, DriveStatus.NO_MANIFEST, DriveStatus.INVALID -> KitState.NOT_READY
        }

    /** Whole months between the catalogue's `generated` date (ISO 8601) and [todayEpochDay]; null if unknown. */
    fun ageMonths(generated: String, todayEpochDay: Long): Int? {
        val day = isoDateToEpochDay(generated) ?: return null
        return (((todayEpochDay - day).coerceAtLeast(0)) / 30).toInt()
    }

    /** "2026-11-17[T…]" → days since 1970-01-01 (proleptic Gregorian), or null. */
    fun isoDateToEpochDay(s: String): Long? {
        val m = Regex("""^(\d{4})-(\d{2})-(\d{2})""").find(s.trim()) ?: return null
        val (y0, mo, d) = m.destructured.toList().map { it.toLong() }
        if (mo !in 1..12 || d !in 1..31) return null
        // Howard Hinnant's days_from_civil.
        val y = if (mo <= 2) y0 - 1 else y0
        val era = (if (y >= 0) y else y - 399) / 400
        val yoe = y - era * 400
        val doy = (153 * (if (mo > 2) mo - 3 else mo + 9) + 2) / 5 + d - 1
        val doe = yoe * 365 + yoe / 4 - yoe / 100 + doy
        return era * 146097 + doe - 719468
    }
}
