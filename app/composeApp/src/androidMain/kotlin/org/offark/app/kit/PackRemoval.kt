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

    /**
     * Files added or deleted outside the app (the system file manager, a PC) left Packs out of date until the next
     * download (owner, 19 dec 2026, F79): when what is in the folder no longer matches offark-manifest.json, the
     * manifest is written again. True when it was rewritten. Needs write access; a new big file gets hashed once.
     */
    suspend fun reindexIfChanged(): Boolean = withContext(Dispatchers.IO) {
        val ctx = AndroidPlatform.appContext
        val tree = UsbDrive.kitTree() ?: return@withContext false
        val perm = ctx.contentResolver.persistedUriPermissions.firstOrNull { it.uri == tree }
        if (perm == null || !perm.isWritePermission) return@withContext false
        val kit = runCatching { SafKitStorage.open(ctx, tree) }.getOrNull() ?: return@withContext false
        val text = runCatching { kit.readText(KitManifest.FILE_NAME) }.getOrNull() ?: return@withContext false
        val manifest = (DriveManifests.parse(text) as? ManifestParse.Ok)?.manifest ?: return@withContext false
        val onDisk = runCatching { kit.list() }.getOrNull()?.filter { KitManifest.included(it.path) } ?: return@withContext false
        if (!PackIndex.changed(manifest.items.associate { it.path to it.size }, onDisk.associate { it.path to it.size })) return@withContext false
        val catalog = KitCatalogs.bundled()
        runCatching { KitRunner(KitHttp(), kit, catalog, KitEngine.platform).writeManifest(manifest.profile.takeIf { it in catalog.profiles } ?: "custom") }.isSuccess
    }
}
