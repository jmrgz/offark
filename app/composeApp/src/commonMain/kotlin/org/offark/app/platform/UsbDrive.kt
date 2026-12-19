package org.offark.app.platform

import androidx.compose.runtime.Composable
import org.offark.app.data.DriveItem

/** What the platform found when it looked for the OffArk folder. */
sealed interface DriveAccess {
    data object NotConfigured : DriveAccess
    /** A folder was chosen before but cannot be reached now (unplugged, or the permission was lost). */
    data class Unavailable(val permissionLost: Boolean = false) : DriveAccess
    /** The folder is there but has no OffArk/offark-manifest.json. */
    data class NoManifest(val folderName: String) : DriveAccess
    data class Manifest(val text: String, val folderName: String) : DriveAccess
}

enum class OpenOutcome {
    /** Handed to an app with ACTION_VIEW. */
    OPENED,
    /** The app is installed but has no "open file" entry point (PocketPal): it was launched; show the steps. */
    LAUNCHED,
    /** None of the item's apps is installed (and no other app accepts it). */
    NO_APP,
    /** The file is not on the drive (or the drive is gone) and there is no copy on the phone. */
    NOT_FOUND,
}

sealed interface CopyOutcome {
    data object Done : CopyOutcome
    data class NoSpace(val needed: Long, val free: Long) : CopyOutcome
    data object HashMismatch : CopyOutcome
    data class Failed(val reason: String) : CopyOutcome
}

/** USB hardware as far as the system tells us (no permission needed). */
enum class UsbHardware {
    /** A removable volume is mounted. */
    MOUNTED,
    /** A USB mass-storage device is attached but no volume is mounted: likely an unsupported file system (exFAT on some phones). */
    ATTACHED_NOT_MOUNTED,
    NONE,
    UNKNOWN,
}

/**
 * Access to the OffArk USB drive (docs/DISENO_PENDRIVE.md).
 * Android: Storage Access Framework tree (ACTION_OPEN_DOCUMENT_TREE + persistable read permission),
 * no storage permission. Browser preview: not supported (the UI shows a bundled sample).
 * Paths are relative to the chosen OffArk/ folder.
 */
expect object UsbDrive {
    val supported: Boolean
    suspend fun read(): DriveAccess
    /** Forgets the chosen folder and releases its permission. */
    fun forget()
    fun usbHardware(): UsbHardware

    /** First of [packages] that is installed, or null. */
    fun installedApp(packages: List<String>): String?
    fun isInstalled(pkg: String): Boolean
    fun launchApp(pkg: String): Boolean
    /** Opens the item from the drive (or from its copy on the phone) with the first installed app of `open_with`. */
    fun open(item: DriveItem): OpenOutcome
    /** Opens the system Files app, at [folder] (relative to OffArk/) when the device allows it. */
    fun openFilesApp(folder: String): Boolean
    /** Shares a file of the packs with another app (Documents, F79); false if it is not there. */
    fun share(item: DriveItem): Boolean

    fun hasLocalCopy(item: DriveItem): Boolean
    fun deleteLocalCopy(item: DriveItem)
    /** Bytes the app may still use on internal storage (StorageManager.getAllocatableBytes). */
    suspend fun freeBytes(): Long
    /** Asks the system to free [bytes] (ACTION_MANAGE_STORAGE). */
    fun requestSpace(bytes: Long)
    /** Copies the item to the app's private storage (atomic: *.part then rename; SHA-256 checked while copying). */
    suspend fun copyToPhone(item: DriveItem, progress: (Float) -> Unit): CopyOutcome
    /** SHA-256 of the file on the drive (or of the local copy if the drive is gone), lower-case hex; null on error. */
    suspend fun sha256(item: DriveItem, progress: (Float) -> Unit): String?
    /**
     * "Quitar de mis packs" (owner, 29 nov 2026): deletes [paths] (relative to OffArk/) from the packs folder
     * and rewrites offark-manifest.json without them. Needs write access to the folder.
     */
    suspend fun removeFromPacks(paths: List<String>): RemoveOutcome
    /** Rewrites the manifest when the folder changed outside the app (F79); true if it did. */
    suspend fun reindexIfChanged(): Boolean
}

enum class RemoveOutcome { DONE, NO_WRITE, FAILED }

/** Returns a function that opens the system folder picker; [onResult] is true when a folder was chosen. */
@Composable
expect fun rememberDriveFolderPicker(onResult: (Boolean) -> Unit): () -> Unit

/** Calls [onChange] when a volume is mounted/unmounted or the app comes back to the foreground. */
@Composable
expect fun ObserveDriveChanges(onChange: () -> Unit)
