package org.offark.app.kit

import androidx.compose.runtime.Composable
import kotlinx.coroutines.flow.StateFlow
import kotlinx.serialization.Serializable
import org.jetbrains.compose.resources.ExperimentalResourceApi
import org.offark.app.generated.resources.Res

/*
 * "Preparar Mi kit desde el móvil" (docs/BACKLOG.md F4b): the engine, no UI.
 *
 * Mi kit = the OffArk folder the user picked with the system folder picker (USB drive, microSD or
 * internal storage). The engine plans the files of a profile (catalog/manifest.yaml), resolves their
 * URLs, checks free space, downloads them straight into that folder (resumable, verified), cuts map
 * zones from the Protomaps planet on the phone, and writes OffArk/offark-manifest.json like the PC
 * builder. This is the ONLY code in the app that uses the network, and only when the user starts it.
 *
 * Typical UI flow:
 *   KitEngine.folder()            -> NotChosen / NeedsWrite: rememberKitFolderPicker()
 *   KitEngine.network()           -> warn on mobile data (metered)
 *   KitEngine.prepare(request)    -> state READY: files with exact sizes, what is already there, what does not fit
 *   KitEngine.start()             -> RUNNING (foreground service + notification), keepScreenOn hint
 *   KitEngine.pause() / start() / cancel()
 *   state FINISHED                -> manifest written; DriveState.refresh() shows the new kit
 */

enum class KitPhase { IDLE, RESOLVING, READY, RUNNING, PAUSED, FINISHED, FAILED }

enum class KitPauseReason { USER, NO_NETWORK, ERROR, TIME_LIMIT }

enum class KitFileStatus {
    PENDING,
    /** Already in the kit (same name and size, and same SHA-256 when the source publishes one). */
    PRESENT,
    DOWNLOADING,
    /** Hashing what was downloaded before a resume. */
    VERIFYING,
    DONE,
    /** Not enough free space for it: left out (the rest still runs). */
    NO_SPACE,
    /** Its URL could not be found (source down, no matching release...). */
    UNRESOLVED,
    FAILED,
}

@Serializable
data class KitFileState(
    val key: String,
    val catalogId: String,
    val type: String,
    val title: String,
    /** Relative to OffArk/ (zim/…, apk/…, ai/…, maps/…); empty while unresolved. */
    val path: String = "",
    /** Exact bytes, or -1 when the source does not say. */
    val size: Long = -1,
    val done: Long = 0,
    val status: KitFileStatus = KitFileStatus.PENDING,
    /** Version (ZIM date, APK version, map data date). */
    val version: String = "",
    /** Null when the catalogue licence is not reviewed (license_check). */
    val license: String? = null,
    /** True when the source publishes a SHA-256 and the file is checked against it. */
    val verified: Boolean = false,
    /** APK whose signing certificate was checked against the one pinned in the catalogue ("firma verificada"). */
    val signerVerified: Boolean = false,
    val message: String = "",
    /**
     * Host it came from when that was not the main source (an official mirror or an alternative source,
     * F37); empty for the main one. The UI says so plainly.
     */
    val source: String = "",
    /** Copies thrown away because their SHA-256 or signer did not match (damaged or altered on the way). */
    val rejected: Int = 0,
    /** Replaces an older version already in the kit (kept until this one is complete and verified). */
    val update: Boolean = false,
    /** Being looked up right now ("Buscando las últimas versiones…", one at a time). */
    val checking: Boolean = false,
)

/** "Actualizar kit": what a prepared run would change in a kit that already has files (F37). */
data class KitUpdateSummary(
    /** Files that replace an older version in the kit. */
    val updates: Int,
    /** Files the kit did not have. */
    val added: Int,
    /** Files already there and current. */
    val present: Int,
    /** Bytes still to download for updates and new files. */
    val bytes: Long,
) {
    /** The kit already has something and this run only brings what changed. */
    val isUpdate: Boolean get() = present + updates > 0 && updates + added > 0

    companion object {
        fun of(files: List<KitFileState>): KitUpdateSummary {
            val todo = files.filter { it.status == KitFileStatus.PENDING || it.status == KitFileStatus.FAILED }
            return KitUpdateSummary(
                updates = todo.count { it.update },
                added = todo.count { !it.update },
                present = files.count { it.status == KitFileStatus.PRESENT },
                bytes = todo.sumOf { if (it.size >= 0) (it.size - it.done).coerceAtLeast(0) else 0 },
            )
        }
    }
}

data class KitState(
    val phase: KitPhase = KitPhase.IDLE,
    val request: KitRequest? = null,
    val files: List<KitFileState> = emptyList(),
    val unsupported: List<KitUnsupported> = emptyList(),
    /** Bytes still to download for the files that fit. */
    val totalBytes: Long = 0,
    val doneBytes: Long = 0,
    val bytesPerSecond: Long = 0,
    val etaSeconds: Long? = null,
    /** Free bytes in the kit folder (-1 unknown). */
    val freeBytes: Long = -1,
    val pauseReason: KitPauseReason? = null,
    val message: String = "",
    /** Warnings from writing the manifest (missing items, files over 4 GB…). */
    val warnings: List<String> = emptyList(),
    /** Direct map download (MapDownload) only: the copy into Mi kit, null when not asked. */
    val kitCopy: KitCopy? = null,
) {
    /** Hint for the UI: keep the screen on while downloading (FLAG_KEEP_SCREEN_ON). */
    val keepScreenOn: Boolean get() = phase == KitPhase.RUNNING || phase == KitPhase.RESOLVING
    val active: Boolean get() = phase == KitPhase.RUNNING || phase == KitPhase.RESOLVING
}

enum class KitCopy { DONE, NO_FOLDER, NO_SPACE, FAILED }

data class KitNetwork(
    val connected: Boolean,
    val wifi: Boolean,
    /** Mobile data or a metered hotspot: the UI should warn before starting. */
    val metered: Boolean,
)

sealed interface KitFolder {
    data object NotChosen : KitFolder
    /** Chosen, but only with read access (picked before the kit existed): pick it again to grant writing. */
    data class NeedsWrite(val name: String) : KitFolder
    /** Chosen before but not reachable (unplugged, permission revoked). */
    data object Unavailable : KitFolder
    /**
     * [removable]: on a USB drive or memory card (may be FAT32), not the phone's own storage. [sdCard]: that
     * removable volume is a memory card inside this phone, so what goes there (the local AI) is for this phone.
     */
    data class Ready(val name: String, val freeBytes: Long, val hasManifest: Boolean, val removable: Boolean = false,
                     val sdCard: Boolean = false) : KitFolder {
        /** The kit is for this phone (its memory or its SD card), not a drive to take to other phones. */
        val forThisPhone: Boolean get() = !removable || sdCard
    }
}

/** What kind of removable volume a kit folder is on (KitEngine.android). Pure: tested on the JVM. */
object KitVolumes {
    /** Block device majors of memory cards: MMC/SD (179) and "blkext" (259, some SD card readers). */
    private val SD_MAJORS = setOf(179, 259)
    /** SCSI disks: USB drives (8, 65–71, 128–135). */
    private val USB_MAJORS = setOf(8) + (65..71) + (128..135)
    private val VOLD = Regex("public:(\\d+),\\d+")
    private val MOUNTINFO = Regex("^\\d+ \\d+ (\\d+):\\d+ ")
    private val CARD_WORDS = Regex("\\bsd\\b|microsd|sdcard|tarjeta|carte|cartão|cartao|memory card")

    /**
     * True when the volume [uuid] is a memory card in the phone. First from the mount table ([mounts]: the text
     * of /proc/self/mountinfo and /proc/self/mounts): its block device says MMC or SCSI. When the table does not
     * tell, from Android's [description] of the volume ("SanDisk SD card", "USB drive"…). Unknown: not a card
     * (a drive for other phones).
     */
    fun isSdCard(uuid: String, mounts: String, description: String?): Boolean {
        val id = uuid.trim().lowercase()
        if (id.isNotEmpty()) {
            for (line in mounts.lineSequence()) {
                val l = line.lowercase()
                if (!l.contains("/$id ") && !l.endsWith("/$id")) continue
                // /proc/self/mounts: "/dev/block/vold/public:179,129 /mnt/media_rw/1234-abcd vfat …"
                val major = VOLD.find(l)?.groupValues?.get(1)?.toIntOrNull()
                    // /proc/self/mountinfo: "id parent 179:129 / /mnt/media_rw/1234-abcd …" (FUSE views are 0:n)
                    ?: MOUNTINFO.find(l)?.groupValues?.get(1)?.toIntOrNull()?.takeIf { it != 0 }
                    ?: continue
                if (major in SD_MAJORS) return true
                if (major in USB_MAJORS) return false
            }
        }
        val d = description?.lowercase() ?: return false
        if ("usb" in d) return false
        return CARD_WORDS.containsMatchIn(d)
    }
}

expect object KitEngine {
    /** False in the browser preview: the UI shows the screen as "solo Android". */
    val supported: Boolean
    val state: StateFlow<KitState>

    fun network(): KitNetwork
    suspend fun folder(): KitFolder

    /** Plans and resolves (network): sizes, versions, what is already there, what does not fit. */
    suspend fun prepare(request: KitRequest)
    /** Starts or resumes the download of the prepared kit (foreground service). */
    fun start()
    /** Stops after the current read; partial files are kept for resuming. */
    fun pause()
    /** Stops and deletes the partial files; back to IDLE. Finished files stay. */
    fun cancel()
    /** Back to IDLE after FINISHED/FAILED. */
    fun reset()

    /** Runtime permission to request before start() so the progress notification is visible (Android 13+), or null. */
    fun notificationPermissionNeeded(): String?

    /** Battery level and charger, for the "plug in the charger" advice; null when unknown. */
    fun battery(): KitBattery?
}

data class KitBattery(val percent: Int, val charging: Boolean)

/** Asks for [KitEngine.notificationPermissionNeeded] (Android 13+); [onResult] is true when granted. */
@Composable
expect fun rememberNotificationPermissionRequest(onResult: (Boolean) -> Unit): () -> Unit

/** Opens the system folder picker for Mi kit with read AND write access; [onResult] is true when a folder was chosen. */
@Composable
expect fun rememberKitFolderPicker(onResult: (Boolean) -> Unit): () -> Unit

object KitCatalogs {
    private var cached: KitCatalog? = null

    /** The catalogue bundled with the app (generated from catalog/manifest.yaml at build time). */
    @OptIn(ExperimentalResourceApi::class)
    suspend fun bundled(): KitCatalog =
        cached ?: KitCatalog.parse(Res.readBytes("files/kit/catalog.json").decodeToString()).also { cached = it }
}
