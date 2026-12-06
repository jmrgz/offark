package org.offark.app.kit.share

import org.offark.app.data.DriveItem
import org.offark.app.data.DriveManifests
import org.offark.app.data.ManifestParse
import org.offark.app.kit.CatalogItem
import org.offark.app.kit.KitManifest
import org.offark.app.kit.KitStorage
import org.offark.app.kit.SafKitStorage
import org.offark.app.maps.MapStore
import org.offark.app.maps.MapZone
import org.offark.app.platform.AndroidPlatform
import org.offark.app.platform.UsbDrive
import org.offark.app.share.ShareItem
import org.offark.app.share.SharePolicy
import java.io.File
import java.io.FileInputStream
import java.io.IOException
import java.io.InputStream

/**
 * What the Wi-Fi page can offer (F36), as a whitelist of [ShareSource]s with opaque ids:
 *  - the installed APK,
 *  - map zones of the map index (MapStore: phone memory or memory card), only their .pmtiles file,
 *  - files of the Mi kit folder whose type is shareable (SharePolicy.typeOf: apk, pmtiles, zim, obf, gguf).
 * Nothing else of the phone is ever listed: no private app files, no Mi plan, messages, points, routes,
 * PIN or settings (none of them is a file of those types, and this code never looks at them).
 */
object ShareCatalog {
    fun appSource(apk: File, fileName: String): ShareSource =
        ShareSource(
            ShareItem(SharePolicy.APP_ID, SharePolicy.KIND_APP, "apk", "OffArk", fileName, apk.length()),
            LocalShareServer.APK_MIME, fileOpener(apk),
        )

    /** Zones whose file is really there, with the size the index says; [dirOf] is MapStore.dirOf. */
    fun mapSources(zones: List<MapZone>, dirOf: (String) -> File?): List<ShareSource> {
        val ids = HashSet<String>()
        return zones.mapNotNull { z ->
            if (!SharePolicy.isSafeFileName(z.file) || SharePolicy.typeOf(z.file) != "pmtiles") return@mapNotNull null
            val dir = dirOf(z.volume) ?: return@mapNotNull null
            val f = File(dir, z.file)
            if (!f.isFile || f.length() != z.size || f.parentFile?.canonicalPath != dir.canonicalPath) return@mapNotNull null
            val id = unique(SharePolicy.slug(SharePolicy.KIND_MAP, z.id), ids)
            ShareSource(
                ShareItem(
                    id, SharePolicy.KIND_MAP, "pmtiles", z.title, z.file, z.size, z.sha256?.lowercase(),
                    date = z.date, bbox = z.bbox, minzoom = z.minZoom, maxzoom = z.maxZoom,
                ),
                "application/octet-stream", fileOpener(f),
            )
        }
    }

    /**
     * Shareable files of Mi kit ([entries] from KitStorage.list()), with title and SHA-256 from the kit
     * manifest when it has them. [open] reads a path of the kit from an offset.
     */
    fun kitSources(entries: List<KitStorage.Entry>, manifestText: String?, open: (path: String, offset: Long) -> InputStream): List<ShareSource> {
        val byPath: Map<String, DriveItem> = manifestText?.let { (DriveManifests.parse(it) as? ManifestParse.Ok)?.manifest?.items }
            ?.associateBy { it.path } ?: emptyMap()
        val ids = HashSet<String>()
        return entries.filter { it.size > 0 && SharePolicy.isShareableKitPath(it.path) }.sortedBy { it.path }.map { e ->
            val file = e.path.substringAfterLast('/')
            val type = SharePolicy.typeOf(file)!!
            val m = byPath[e.path]?.takeIf { it.size == e.size }
            val id = unique(SharePolicy.slug(SharePolicy.KIND_KIT, e.path.substringBeforeLast('.')), ids)
            ShareSource(
                ShareItem(
                    id, SharePolicy.KIND_KIT, type, m?.displayTitle ?: KitManifest.prettyTitle(file).ifBlank { file }, file, e.size,
                    m?.sha256?.lowercase()?.takeIf { Regex("[0-9a-f]{64}").matches(it) }, path = e.path,
                    date = m?.date?.ifBlank { null } ?: m?.versionName ?: "", bbox = m?.bbox ?: emptyList(),
                    minzoom = m?.minzoom ?: 0, maxzoom = m?.maxzoom ?: 0,
                ),
                if (type == "apk") LocalShareServer.APK_MIME else "application/octet-stream",
            ) { offset -> open(e.path, offset) }
        }
    }

    /**
     * Ids of the Mi kit [sources] whose catalogue item has no licence that allows copying it (`license_check`
     * in catalog/manifest.yaml: only the user may download it). They are still offered (the owner's decision):
     * the screen shows a one-line note next to them. Matched like the kit manifest does (KitManifest.matchCatalog).
     */
    fun restrictedLicenseIds(sources: List<ShareSource>, catalog: List<CatalogItem>): Set<String> =
        sources.filter { s ->
            s.item.kind == SharePolicy.KIND_KIT &&
                KitManifest.matchCatalog(s.item.path.ifBlank { s.item.file }, s.item.type, catalog)?.licenseCheck == true
        }.mapTo(HashSet()) { it.item.id }

    private fun unique(base: String, taken: MutableSet<String>): String {
        if (taken.add(base)) return base
        var n = 2
        while (true) { val id = base.take(72).trimEnd('-', '.') + "-" + n++; if (taken.add(id)) return id }
    }

    fun fileOpener(f: File): (Long) -> InputStream = { offset ->
        val input = FileInputStream(f)
        try { input.channel.position(offset) } catch (e: IOException) { input.close(); throw e }
        input
    }

    // ------------------------------------------------------------------ Android

    /** Zones installed on this phone (on the volumes that are in now). */
    suspend fun mapsOnPhone(): List<ShareSource> = runCatching { mapSources(MapStore.list()) { MapStore.dirOf(it) } }.getOrDefault(emptyList())

    /** Name of the Mi kit folder and its shareable files; null when no folder is chosen or it is not reachable. */
    fun kitFolder(): Pair<String, List<ShareSource>>? = runCatching {
        val ctx = AndroidPlatform.appContext
        val tree = UsbDrive.kitTree() ?: return null
        if (ctx.contentResolver.persistedUriPermissions.none { it.uri == tree && it.isReadPermission }) return null
        val kit = SafKitStorage.open(ctx, tree)
        val manifest = runCatching { kit.readText(KitManifest.FILE_NAME) }.getOrNull()
        kit.name to kitSources(kit.list(), manifest) { path, offset -> openKit(kit, path, offset) }
    }.getOrNull()

    /** Reads a file of the kit from [offset]: positioned file descriptor when the provider has one, else skip. */
    private fun openKit(kit: SafKitStorage, path: String, offset: Long): InputStream {
        val pfd = runCatching { kit.openFd(path) }.getOrNull()
        if (pfd != null) {
            val input = android.os.ParcelFileDescriptor.AutoCloseInputStream(pfd)
            if (runCatching { input.channel.position(offset) }.isSuccess) return input
            input.close()
        }
        val input = kit.openRead(path)
        var left = offset
        while (left > 0) {
            val n = input.skip(left)
            if (n <= 0) { if (input.read() < 0) { input.close(); throw IOException("short file") } else left-- } else left -= n
        }
        return input
    }
}
