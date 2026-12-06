package org.offark.app.kit

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.offark.app.data.DriveManifests
import org.offark.app.data.ManifestParse
import org.offark.app.platform.AndroidPlatform
import org.offark.app.platform.RemoveOutcome
import org.offark.app.platform.UsbDrive

/**
 * "Quitar de mis packs" (owner, 29 nov 2026): deletes files from the packs folder and rewrites
 * offark-manifest.json (same writer as a download, so hashes come from the cache, not recomputed).
 */
internal object PackRemoval {
    suspend fun remove(paths: List<String>): RemoveOutcome = withContext(Dispatchers.IO) {
        val ctx = AndroidPlatform.appContext
        val tree = UsbDrive.kitTree() ?: return@withContext RemoveOutcome.NO_WRITE
        val perm = ctx.contentResolver.persistedUriPermissions.firstOrNull { it.uri == tree }
        if (perm == null || !perm.isWritePermission) return@withContext RemoveOutcome.NO_WRITE
        val kit = runCatching { SafKitStorage.open(ctx, tree) }.getOrNull() ?: return@withContext RemoveOutcome.NO_WRITE
        // Never the manifest or hidden bookkeeping files, never outside OffArk/.
        val safe = paths.filter { p -> p.isNotBlank() && !p.startsWith("/") && !p.startsWith(".") && ".." !in p.split('/') && p != KitManifest.FILE_NAME }
        if (safe.isEmpty()) return@withContext RemoveOutcome.FAILED
        for (p in safe) {
            runCatching { kit.delete("$p.part") }
            if (kit.size(p) >= 0 && !runCatching { kit.delete(p) }.getOrDefault(false)) return@withContext RemoveOutcome.FAILED
        }
        val previous = runCatching { kit.readText(KitManifest.FILE_NAME) }.getOrNull()
            ?.let { (DriveManifests.parse(it) as? ManifestParse.Ok)?.manifest?.profile }
        val catalog = KitCatalogs.bundled()
        runCatching { KitRunner(KitHttp(), kit, catalog, KitEngine.platform).writeManifest(previous?.takeIf { it in catalog.profiles } ?: "custom") }
            .getOrElse { return@withContext RemoveOutcome.FAILED }
        RemoveOutcome.DONE
    }
}
