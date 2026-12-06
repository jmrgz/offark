package org.offark.app.kit.receive

import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.os.StatFs
import android.provider.MediaStore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.offark.app.data.DriveManifests
import org.offark.app.data.DriveState
import org.offark.app.data.ManifestParse
import org.offark.app.kit.KitCatalogs
import org.offark.app.kit.KitEngine
import org.offark.app.kit.KitHttp
import org.offark.app.kit.KitManifest
import org.offark.app.kit.KitRunner
import org.offark.app.kit.KitStorage
import org.offark.app.kit.SafKitStorage
import org.offark.app.maps.INTERNAL_VOLUME
import org.offark.app.maps.ImportOutcome
import org.offark.app.maps.MapStore
import org.offark.app.maps.MapZone
import org.offark.app.maps.MapZones
import org.offark.app.maps.mine.Gpx
import org.offark.app.maps.mine.MyMap
import org.offark.app.maps.mine.ReceivedGpx
import org.offark.app.platform.AndroidPlatform
import org.offark.app.platform.UsbDrive
import org.offark.app.share.ReceiveError
import org.offark.app.share.ReceiveItemState
import org.offark.app.share.ReceiveItemStatus
import org.offark.app.share.ReceiveModel
import org.offark.app.share.ReceivePhase
import org.offark.app.share.ReceivePlace
import org.offark.app.share.ReceiveProgress
import org.offark.app.share.ReceiveStatus
import org.offark.app.share.ShareItem
import org.offark.app.share.ShareManifests
import org.offark.app.share.SharePolicy
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream

/**
 * "Recibir de otro móvil" (F36): reads the share manifest of another phone's Wi-Fi page and downloads
 * the chosen items, one after another, also with the screen off or the app in the background
 * ([ReceiveService]: notification, wake and Wi-Fi locks only while a round is running):
 *  - map zones (pmtiles) straight into the map (MapStore, on the storage chosen for maps: phone or card),
 *  - libraries, apps and the rest into the Mi kit folder (same folders as "Preparar Mi kit", manifest
 *    rewritten) when one is chosen with write access, else into Downloads/OffArk,
 *  - "Mis cosas" of the sender: GPX routes and points into my map, marked "Recibidos de <sender>"
 *    (ReceivedGpx), and other files into Downloads/OffArk (never into Mi kit).
 * Partial files are kept, so a cut download resumes; the SHA-256 is checked when the sender knows it.
 * Only private LAN addresses ([LanAddress]).
 */
object ShareReceiver {
    private val ctx: Context get() = AndroidPlatform.appContext
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val client = LanHttpClient()
    private var target: LanTarget? = null
    private var job: Job? = null
    private val main = Handler(Looper.getMainLooper())

    private var rounds = 0
    private val _state = MutableStateFlow(ReceiveStatus())

    /** The same status as [ReceiveModel], for the foreground service (works without any screen). */
    val state: StateFlow<ReceiveStatus> = _state.asStateFlow()

    private fun set(s: ReceiveStatus) { ReceiveModel.status = s; _state.value = s }

    private fun update(f: (ReceiveStatus) -> ReceiveStatus) { main.post { set(f(ReceiveModel.status)) } }

    private fun item(id: String, f: (ReceiveItemState) -> ReceiveItemState) =
        update { s -> s.copy(items = s.items + (id to f(s.items[id] ?: ReceiveItemState()))) }

    fun connect(address: String) {
        job?.cancel()
        val t = LanAddress.parse(address)
        if (t == null) { update { ReceiveStatus(ReceivePhase.FAILED, address, ReceiveError.ADDRESS) }; return }
        target = t
        update { ReceiveStatus(ReceivePhase.CONNECTING, t.toString()) }
        job = scope.launch {
            val text = try { client.getText(t, ShareManifests.PATH, ShareManifests.MAX_BYTES) }
            catch (e: LanHttpException) { update { it.copy(phase = ReceivePhase.FAILED, error = ReceiveError.NOT_OFFARK) }; return@launch }
            catch (e: Exception) { if (e is CancellationException) throw e; update { it.copy(phase = ReceivePhase.FAILED, error = ReceiveError.UNREACHABLE) }; return@launch }
            when (val p = ShareManifests.parse(text)) {
                is ShareManifests.Parsed.Ok -> {
                    val kit = withContext(Dispatchers.IO) { writableKit() }
                    val card = MapZones.targetNow() != INTERNAL_VOLUME
                    update {
                        it.copy(
                            phase = ReceivePhase.LISTED, senderVersion = p.manifest.version, offer = p.manifest.items,
                            senderName = ReceivedGpx.cleanFrom(p.manifest.from.ifBlank { t.toString() }),
                            items = emptyMap(), kitName = kit?.name, mapsOnCard = card, error = null,
                        )
                    }
                }
                ShareManifests.Parsed.TooNew -> update { it.copy(phase = ReceivePhase.FAILED, error = ReceiveError.TOO_NEW) }
                ShareManifests.Parsed.NotOffArk -> update { it.copy(phase = ReceivePhase.FAILED, error = ReceiveError.NOT_OFFARK) }
            }
        }
    }

    fun download(ids: Set<String>) {
        val t = target ?: return
        if (job?.isActive == true) return
        val items = ReceiveModel.status.offer.filter { it.id in ids && SharePolicy.isValid(it) }
        if (items.isEmpty()) return
        val round = ++rounds
        val previous = job
        update { s ->
            s.copy(running = true, batch = items.map { it.id }, batchId = round, items = s.items + items.associate { i ->
                val st = s.items[i.id] ?: ReceiveItemState()
                i.id to (if (st.status == ReceiveItemStatus.DONE) st else ReceiveItemState(ReceiveItemStatus.WAITING, st.doneBytes))
            })
        }
        job = scope.launch {
            try {
                previous?.cancelAndJoin() // a paused round may still be closing its file
                for (i in items) {
                    if (ReceiveModel.status.items[i.id]?.status == ReceiveItemStatus.DONE) continue
                    // The Wi-Fi is gone for good (retries used up): the rest waits, paused, for "Descargar".
                    if (ReceiveProgress.stopsTheRest(receiveOne(t, i))) break
                }
            } finally {
                update { s ->
                    if (s.batchId != round) s
                    else s.copy(running = false, items = s.items.mapValues { (_, v) ->
                        if (v.status == ReceiveItemStatus.DOWNLOADING || v.status == ReceiveItemStatus.VERIFYING || v.status == ReceiveItemStatus.WAITING)
                            v.copy(status = ReceiveItemStatus.PAUSED) else v
                    })
                }
            }
        }
        // Keeps the round going with the screen off or in another app (notification, wake and Wi-Fi locks).
        ReceiveService.start(ctx)
    }

    fun pause() { job?.cancel() }

    fun reset() { job?.cancel(); target = null; set(ReceiveStatus()) }

    // ------------------------------------------------------------------ one item

    /** Returns the error the item failed with, or null (done, or paused by a cancel). */
    private suspend fun receiveOne(t: LanTarget, i: ShareItem): ReceiveError? {
        item(i.id) { it.copy(status = ReceiveItemStatus.DOWNLOADING, error = null) }
        val downloader = ShareDownloader(client)
        val progress: (Long) -> Unit = { done -> item(i.id) { it.copy(doneBytes = done) } }
        val error = try {
            when (i.kind) {
                SharePolicy.KIND_ROUTE, SharePolicy.KIND_POINTS -> {
                    val (routes, points) = receiveGpx(t, i, downloader, progress)
                    item(i.id) { it.copy(status = ReceiveItemStatus.DONE, doneBytes = i.size, place = ReceivePlace.MY_MAP, routes = routes, points = points) }
                    return null
                }
            }
            val place = when {
                i.kind == SharePolicy.KIND_FILE -> toDownloads(t, i, downloader, progress)
                i.type == "pmtiles" -> receiveMap(t, i, downloader, progress)
                else -> receiveFile(t, i, downloader, progress)
            }
            item(i.id) { it.copy(status = ReceiveItemStatus.DONE, doneBytes = i.size, place = place) }
            return null
        } catch (e: CancellationException) {
            item(i.id) { it.copy(status = ReceiveItemStatus.PAUSED) }
            throw e
        } catch (e: Fail) {
            e.error
        } catch (e: ReceiveException) {
            when (e.reason) {
                ReceiveException.Reason.HASH, ReceiveException.Reason.SIZE -> ReceiveError.HASH
                ReceiveException.Reason.GONE -> ReceiveError.GONE
                ReceiveException.Reason.NOT_OFFARK -> ReceiveError.NOT_OFFARK
                ReceiveException.Reason.CUT -> ReceiveError.CUT
            }
        } catch (e: Exception) {
            ReceiveError.WRITE
        }
        item(i.id) { it.copy(status = ReceiveItemStatus.FAILED, error = error) }
        return error
    }

    private class Fail(val error: ReceiveError) : Exception(error.name)

    private fun checkSpace(free: Long, need: Long) { if (free in 0 until need + MARGIN) throw Fail(ReceiveError.NO_SPACE) }

    /** Into the map: staged next to the maps folder of the chosen volume, then installed (renamed). */
    private suspend fun receiveMap(t: LanTarget, i: ShareItem, d: ShareDownloader, progress: (Long) -> Unit): ReceivePlace {
        val volume = MapZones.targetNow()
        val mapsDir = MapStore.dirOf(volume) ?: throw Fail(ReceiveError.WRITE)
        // Not inside maps/ (MapStore cleans unknown files there): a sibling folder on the same volume.
        val staging = (if (volume == INTERNAL_VOLUME) File(ctx.filesDir, "receive") else File(mapsDir.parentFile, "receive")).apply { mkdirs() }
        val sink = FileSink(File(staging, "${i.id}-${i.size}.part"))
        checkSpace(MapStore.freeBytes(volume), i.size - sink.size())
        val sha = d.fetch(t, i, sink, progress)
        item(i.id) { it.copy(status = ReceiveItemStatus.VERIFYING) }
        val title = i.title.ifBlank { MapZone.titleFor(i.file) }
        when (val r = MapStore.installLocal(sink.file.absolutePath, MapZone.idFor(i.file), title, i.date, sha, volume)) {
            is ImportOutcome.Done -> {}
            is ImportOutcome.NotPmtiles -> { sink.discard(); throw Fail(ReceiveError.NOT_MAP) }
            is ImportOutcome.NoSpace -> throw Fail(ReceiveError.NO_SPACE)
            else -> throw Fail(ReceiveError.WRITE)
        }
        runCatching { MapZones.reload() }
        return if (volume == INTERNAL_VOLUME) ReceivePlace.MAPS else ReceivePlace.MAPS_CARD
    }

    /**
     * A route or points of the sender ("Mis cosas"): downloaded to the cache, read, and added to my map
     * marked as received from the sender (never mixed silently with mine). Returns (routes, points).
     */
    private suspend fun receiveGpx(t: LanTarget, i: ShareItem, d: ShareDownloader, progress: (Long) -> Unit): Pair<Int, Int> {
        if (i.size > SharePolicy.MAX_GPX_BYTES) throw Fail(ReceiveError.NOT_GPX)
        val dir = File(ctx.cacheDir, "receive").apply { mkdirs() }
        val sink = FileSink(File(dir, "${i.id}-${i.size}.gpx.part"))
        try {
            d.fetch(t, i, sink, progress)
            item(i.id) { it.copy(status = ReceiveItemStatus.VERIFYING) }
            val data = runCatching { Gpx.parse(sink.file.readText()) }.getOrNull()
            if (data == null || data.isEmpty) throw Fail(ReceiveError.NOT_GPX)
            return MyMap.importReceived(data, i.file, ReceiveModel.status.senderName)
        } finally {
            if (sink.size() >= i.size) sink.discard()
        }
    }

    /** Libraries, apps, models: into Mi kit if it can be written, else Downloads/OffArk. */
    private suspend fun receiveFile(t: LanTarget, i: ShareItem, d: ShareDownloader, progress: (Long) -> Unit): ReceivePlace {
        val kit = writableKit()
        if (kit != null) {
            val path = SharePolicy.kitPathFor(i)
            val sink = KitSink(kit, "$path.part")
            checkSpace(kit.freeBytes(), i.size - sink.size())
            val sha = d.fetch(t, i, sink, progress)
            item(i.id) { it.copy(status = ReceiveItemStatus.VERIFYING) }
            kit.rename("$path.part", path)
            rewriteKitManifest(kit, path, sha)
            return ReceivePlace.KIT
        }
        return toDownloads(t, i, d, progress)
    }

    /** Into Downloads/OffArk (MediaStore on Android 10+, the app's own Download folder before). */
    private suspend fun toDownloads(t: LanTarget, i: ShareItem, d: ShareDownloader, progress: (Long) -> Unit): ReceivePlace {
        val key = "${i.file}|${i.size}|${i.sha256 ?: ""}"
        if (Build.VERSION.SDK_INT >= 29) {
            val mime = when {
                i.type == "apk" -> "application/vnd.android.package-archive"
                i.kind == SharePolicy.KIND_FILE && i.mime.isNotEmpty() -> i.mime
                else -> "application/octet-stream"
            }
            val sink = MediaStoreSink(ctx, key, i.file, mime)
            checkSpace(runCatching { StatFs(Environment.getExternalStorageDirectory().absolutePath).availableBytes }.getOrDefault(-1L), i.size - sink.size())
            d.fetch(t, i, sink, progress)
            item(i.id) { it.copy(status = ReceiveItemStatus.VERIFYING) }
            sink.publish()
        } else {
            val dir = File(ctx.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS) ?: throw Fail(ReceiveError.WRITE), "OffArk").apply { mkdirs() }
            val sink = FileSink(File(dir, i.file + ".part"))
            checkSpace(dir.usableSpace, i.size - sink.size())
            d.fetch(t, i, sink, progress)
            val dest = File(dir, i.file)
            dest.delete()
            if (!sink.file.renameTo(dest)) throw Fail(ReceiveError.WRITE)
        }
        return ReceivePlace.DOWNLOADS
    }

    /** Mi kit with write access (same rule as "Preparar Mi kit"), or null. */
    private fun writableKit(): SafKitStorage? = runCatching {
        val tree = UsbDrive.kitTree() ?: return null
        if (ctx.contentResolver.persistedUriPermissions.none { it.uri == tree && it.isWritePermission }) return null
        SafKitStorage.open(ctx, tree)
    }.getOrNull()

    private suspend fun rewriteKitManifest(kit: SafKitStorage, path: String, sha: String) {
        runCatching {
            val previous = runCatching { kit.readText(KitManifest.FILE_NAME) }.getOrNull()
                ?.let { (DriveManifests.parse(it) as? ManifestParse.Ok)?.manifest?.profile }
            val catalog = KitCatalogs.bundled()
            // KitHttp is only constructed (the manifest writer's signature); it never connects here.
            val writer = KitRunner(KitHttp(), kit, catalog, KitEngine.platform)
            writer.seedSha(path, sha)
            writer.writeManifest(previous?.takeIf { it in catalog.profiles } ?: "custom")
        }
        runCatching { DriveState.refresh() }
    }

    private const val MARGIN = 50L * 1024 * 1024
}

/** A partial file inside Mi kit ("zim/x.zim.part"; the kit manifest ignores *.part). */
private class KitSink(private val kit: KitStorage, private val part: String) : ReceiveSink {
    override fun size(): Long = kit.size(part).coerceAtLeast(0)
    override fun openRead(): InputStream = kit.openRead(part)
    override fun openWrite(offset: Long): OutputStream = kit.openWrite(part, if (kit.size(part) < 0) 0 else offset)
    override fun discard() { runCatching { kit.delete(part) } }
}

/**
 * Downloads/OffArk/<file> through MediaStore (Android 10+, no storage permission): a pending entry
 * that is written in place (resumable: its uri is remembered in files/receive/downloads.txt) and
 * published at the end.
 */
private class MediaStoreSink(private val ctx: Context, private val key: String, private val fileName: String, private val mime: String) : ReceiveSink {
    private val record = File(File(ctx.filesDir, "receive").apply { mkdirs() }, "downloads.txt")
    private var uri: Uri? = load()

    private fun records(): MutableMap<String, String> =
        runCatching { record.readLines().mapNotNull { l -> l.split('\t').takeIf { it.size == 2 }?.let { it[0] to it[1] } }.toMap().toMutableMap() }
            .getOrDefault(mutableMapOf())

    private fun save(map: Map<String, String>) {
        runCatching { record.writeText(map.entries.joinToString("") { "${it.key.replace('\t', ' ')}\t${it.value}\n" }) }
    }

    private fun load(): Uri? = records()[key]?.let(Uri::parse)?.takeIf { u ->
        runCatching { ctx.contentResolver.openFileDescriptor(u, "r")?.use { true } }.getOrNull() == true
    }

    override fun size(): Long = uri?.let { u -> runCatching { ctx.contentResolver.openFileDescriptor(u, "r")?.use { it.statSize } }.getOrNull() } ?: 0L

    override fun openRead(): InputStream = ctx.contentResolver.openInputStream(uri ?: throw IOException("no file")) ?: throw IOException("no file")

    override fun openWrite(offset: Long): OutputStream {
        val u = uri ?: create().also { uri = it }
        val pfd = ctx.contentResolver.openFileDescriptor(u, "rw") ?: throw IOException("cannot write")
        val out = FileOutputStream(pfd.fileDescriptor)
        try {
            val ch = out.channel
            if (ch.size() > offset) ch.truncate(offset)
            if (ch.size() < offset) throw IOException("cannot resume")
            ch.position(offset)
        } catch (e: IOException) { out.close(); pfd.close(); throw e }
        return object : OutputStream() {
            override fun write(b: Int) = out.write(b)
            override fun write(b: ByteArray, off: Int, len: Int) = out.write(b, off, len)
            override fun flush() = out.flush()
            override fun close() { try { out.fd.sync() } catch (_: Exception) {} finally { out.close(); pfd.close() } }
        }
    }

    private fun create(): Uri {
        if (Build.VERSION.SDK_INT < 29) throw IOException("MediaStore downloads need Android 10")
        val v = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, fileName)
            put(MediaStore.MediaColumns.MIME_TYPE, mime)
            put(MediaStore.MediaColumns.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS + "/OffArk")
            put(MediaStore.MediaColumns.IS_PENDING, 1)
        }
        val u = ctx.contentResolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, v) ?: throw IOException("cannot create download")
        save(records().apply { put(key, u.toString()) })
        return u
    }

    fun publish() {
        val u = uri ?: return
        if (Build.VERSION.SDK_INT >= 29) ctx.contentResolver.update(u, ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }, null, null)
        save(records().apply { remove(key) })
    }

    override fun discard() {
        uri?.let { runCatching { ctx.contentResolver.delete(it, null, null) } }
        uri = null
        save(records().apply { remove(key) })
    }
}
