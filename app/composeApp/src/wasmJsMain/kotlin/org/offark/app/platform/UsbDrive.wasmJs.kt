package org.offark.app.platform

import androidx.compose.runtime.Composable
import org.offark.app.data.DriveItem

/** Browser preview: no USB access. The Pendrive tab shows a bundled sample manifest instead. */
actual object UsbDrive {
    actual val supported: Boolean = false
    actual suspend fun read(): DriveAccess = DriveAccess.NotConfigured
    actual fun forget() {}
    actual fun usbHardware(): UsbHardware = UsbHardware.UNKNOWN
    actual fun installedApp(packages: List<String>): String? = null
    actual fun isInstalled(pkg: String): Boolean = false
    actual fun launchApp(pkg: String): Boolean = false
    actual fun open(item: DriveItem): OpenOutcome = OpenOutcome.NOT_FOUND
    actual fun openFilesApp(folder: String): Boolean = false
    actual fun share(item: DriveItem): Boolean = false
    actual fun hasLocalCopy(item: DriveItem): Boolean = false
    actual fun deleteLocalCopy(item: DriveItem) {}
    actual suspend fun removeFromPacks(paths: List<String>): RemoveOutcome = RemoveOutcome.FAILED
    actual suspend fun reindexIfChanged(): Boolean = false
    actual suspend fun freeBytes(): Long = 0
    actual fun requestSpace(bytes: Long) {}
    actual suspend fun copyToPhone(item: DriveItem, progress: (Float) -> Unit): CopyOutcome = CopyOutcome.Failed("browser")
    actual suspend fun sha256(item: DriveItem, progress: (Float) -> Unit): String? = null
}

@Composable
actual fun rememberDriveFolderPicker(onResult: (Boolean) -> Unit): () -> Unit = { onResult(false) }

@Composable
actual fun ObserveDriveChanges(onChange: () -> Unit) {}
