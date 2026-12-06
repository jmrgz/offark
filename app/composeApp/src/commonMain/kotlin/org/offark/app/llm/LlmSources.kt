package org.offark.app.llm

import org.offark.app.data.DriveItem
import org.offark.app.data.DriveState
import org.offark.app.platform.UsbDrive

/**
 * Where the models the engine can use are (F19): copies on the phone and the models of the connected packs,
 * which the engine reads where they are (SD card, pendrive or the phone's storage): nothing to "install".
 * A model in the packs has the path "drive:<path in the packs>" ([LocalLlm] opens it through the packs folder).
 */
object LlmSources {
    const val DRIVE = "drive:"

    fun isDrive(m: InstalledModel): Boolean = m.path.startsWith(DRIVE)

    /** The models usable now: phone copies first (the packs may be unplugged), then those in the packs. */
    suspend fun available(specs: List<LlmModelSpec>): List<InstalledModel> {
        val phone = LocalLlm.installed(specs)
        val manifest = DriveState.manifest
        if (!DriveState.live || manifest == null) return phone
        val drive = manifest.items.filter { it.type == "gguf" && !UsbDrive.hasLocalCopy(it) }
            .mapNotNull { item -> LlmModels.identify(item.fileName, item.size, specs)?.let { InstalledModel(DRIVE + item.path, it) } }
        return phone + drive
    }

    /** The packs list a model but they are not connected now (unplugged pendrive or card). */
    fun inUnpluggedPacks(): Boolean {
        val manifest = DriveState.manifest ?: return false
        return !DriveState.live && manifest.items.any { it.type == "gguf" && !UsbDrive.hasLocalCopy(it) }
    }

    /** The packs item of a model read from the packs (to copy it to the phone when reading in place fails). */
    fun driveItem(m: InstalledModel): DriveItem? =
        if (!isDrive(m)) null else DriveState.manifest?.items?.firstOrNull { it.path == m.path.removePrefix(DRIVE) }
}
