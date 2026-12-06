package org.offark.app.kit

import android.content.Context
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.offark.app.data.DriveManifests
import org.offark.app.data.DriveState
import org.offark.app.data.ManifestParse
import org.offark.app.maps.INTERNAL_VOLUME
import org.offark.app.maps.ImportOutcome
import org.offark.app.maps.MapStore
import org.offark.app.maps.MapZone
import org.offark.app.maps.MapZones
import org.offark.app.platform.AndroidPlatform
import org.offark.app.platform.UsbDrive
import java.io.File
import java.io.IOException

/**
 * Android direct map download: KitRunner over a private staging folder (files/kit-maps/, a plain
 * [FileKitStorage]), then MapStore.installLocal moves the finished PMTiles into the map storage.
 * The same foreground service as the kit (KitService) keeps it alive in the background.
 */
actual object MapDownload {
    actual val supported: Boolean = true

    private val _state = MutableStateFlow(KitState())
    actual val state: StateFlow<KitState> = _state.asStateFlow()

    private val ctx: Context get() = AndroidPlatform.appContext
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var job: Job? = null
    private var runner: KitRunner? = null
    private var alsoToKit = false
    private var volume = INTERNAL_VOLUME
    @Volatile private var pendingPauseReason: KitPauseReason? = null

    /** Staging folder on the destination volume (a memory card that went out falls back to the phone). */
    private val staging: File get() = MapStore.stagingDirOf(volume) ?: File(ctx.filesDir, "kit-maps").also { it.mkdirs() }

    /** The kit's platform: the Mi kit manifest needs the APK facts of the APKs already there. */
    private val platform: KitPlatform get() = KitEngine.platform

    private fun publish(r: KitRunner, phase: KitPhase, reason: KitPauseReason? = null, message: String = "", kitCopy: KitCopy? = _state.value.kitCopy) {
        _state.update {
            it.copy(phase = phase, files = r.files.toList(), totalBytes = r.totalBytes, doneBytes = r.doneBytes,
                bytesPerSecond = r.bytesPerSecond, etaSeconds = r.etaSeconds, freeBytes = r.freeBytes,
                pauseReason = reason, message = message, kitCopy = kitCopy)
        }
    }

    actual suspend fun prepare(zone: KitZone, alsoToKit: Boolean, volume: String, map: Boolean, relief: Boolean) {
        if (_state.value.active || KitEngine.state.value.active) return
        this.alsoToKit = alsoToKit
        this.volume = if (MapStore.dirOf(volume) != null) volume else INTERNAL_VOLUME
        val catalog = KitCatalogs.bundled()
        // Only the zone (and/or its relief, F5): no profile, no languages, nothing else.
        val request = KitRequest(
            "custom", emptySet(), listOf(zone),
            exclude = if (map) emptySet() else setOf("maps_zone"),
            include = setOfNotNull(if (map) "maps_zone" else null, if (relief) KitManifest.RELIEF_ITEM else null),
        )
        val plan = KitPlanner.plan(catalog, request)
        _state.value = KitState(KitPhase.RESOLVING, request)
        val r = KitRunner(KitHttp(), FileKitStorage(staging), catalog, platform) { runner ->
            val p = _state.value.phase
            if (p == KitPhase.RESOLVING || p == KitPhase.RUNNING) publish(runner, p)
        }
        runner = r
        val j = scope.launch {
            try {
                KitService.start(ctx)
                r.resolve(plan)
                publish(r, KitPhase.READY)
            } catch (e: CancellationException) {
                publish(r, KitPhase.IDLE)
            } catch (e: KitNoNetworkException) {
                publish(r, KitPhase.FAILED, KitPauseReason.NO_NETWORK, "no network")
            } catch (e: Exception) {
                publish(r, KitPhase.FAILED, KitPauseReason.ERROR, e.message ?: e.javaClass.simpleName)
            }
        }
        job = j
        j.join()
    }

    actual fun start() {
        val r = runner ?: return
        val phase = _state.value.phase
        if (phase != KitPhase.READY && phase != KitPhase.PAUSED) return
        publish(r, KitPhase.RUNNING)
        KitService.start(ctx)
        job = scope.launch {
            try {
                r.download()
                val copy = install(r)
                publish(r, KitPhase.FINISHED, kitCopy = copy)
            } catch (e: CancellationException) {
                if (_state.value.phase == KitPhase.RUNNING) publish(r, KitPhase.PAUSED, pendingPauseReason ?: KitPauseReason.USER)
            } catch (e: KitNoNetworkException) {
                publish(r, KitPhase.PAUSED, KitPauseReason.NO_NETWORK, "no network")
            } catch (e: KitStorageException) {
                publish(r, KitPhase.PAUSED, KitPauseReason.ERROR, e.message ?: "storage error")
            } catch (e: Exception) {
                publish(r, KitPhase.FAILED, KitPauseReason.ERROR, e.message ?: e.javaClass.simpleName)
            } finally {
                pendingPauseReason = null
            }
        }
    }

    /** Finished zone -> (optional copy to Mi kit) -> map storage. Returns the kit copy result. */
    private suspend fun install(r: KitRunner): KitCopy? {
        val ready = r.files.filter { it.status == KitFileStatus.DONE || it.status == KitFileStatus.PRESENT }
        if (ready.isEmpty()) throw IOException(r.files.firstOrNull()?.message?.ifBlank { null } ?: "not downloaded")
        var copy: KitCopy? = null
        for (f in ready) {
            val file = File(staging, f.path)
            if (!file.isFile) throw IOException("missing ${f.path}")
            val sha = r.knownSha(f.path)
            if (alsoToKit) {
                publish(r, KitPhase.RUNNING, message = MAP_DOWNLOAD_COPYING)
                copy = runCatching { copyToKit(file, f.path, sha) }.getOrElse { e -> if (e is CancellationException) throw e else KitCopy.FAILED }
            }
            val outcome = MapStore.installLocal(file.absolutePath, MapZone.idFor(file.name), f.title, f.version, sha,
                if (MapStore.dirOf(volume) != null) volume else INTERNAL_VOLUME)
            if (outcome !is ImportOutcome.Done) throw IOException("install: $outcome")
        }
        staging.listFiles()?.forEach { it.deleteRecursively() }
        MapZones.reload()
        return copy
    }

    /** Copies the zone into Mi kit (maps/), drops older copies of it and rewrites the kit manifest. */
    private suspend fun copyToKit(file: File, path: String, sha: String?): KitCopy = withContext(Dispatchers.IO) {
        val tree = UsbDrive.kitTree() ?: return@withContext KitCopy.NO_FOLDER
        val perm = ctx.contentResolver.persistedUriPermissions.firstOrNull { it.uri == tree }
        if (perm == null || !perm.isWritePermission) return@withContext KitCopy.NO_FOLDER
        val kit = runCatching { SafKitStorage.open(ctx, tree) }.getOrNull() ?: return@withContext KitCopy.NO_FOLDER
        if (kit.size(path) != file.length()) {
            val free = kit.freeBytes()
            if (free >= 0 && free < file.length() + 64L * 1024 * 1024) return@withContext KitCopy.NO_SPACE
            kit.openWrite("$path.part", 0).use { out ->
                file.inputStream().use { input ->
                    val buf = ByteArray(1024 * 1024)
                    while (true) {
                        currentCoroutineContext().ensureActive()
                        val n = input.read(buf)
                        if (n < 0) break
                        out.write(buf, 0, n)
                    }
                }
            }
            kit.rename("$path.part", path)
        }
        // Older dated copies of the same zone ("mi-zona_2026-10-01.pmtiles").
        val zone = KitManifest.mapName(path)
        for (e in kit.list()) {
            if (e.path != path && e.path.startsWith("maps/") && e.path.endsWith(".pmtiles") && KitManifest.mapName(e.path) == zone)
                runCatching { kit.delete(e.path) }
        }
        val previous = runCatching { kit.readText(KitManifest.FILE_NAME) }.getOrNull()
            ?.let { (DriveManifests.parse(it) as? ManifestParse.Ok)?.manifest?.profile }
        val catalog = KitCatalogs.bundled()
        val writer = KitRunner(KitHttp(), kit, catalog, platform)
        if (sha != null) writer.seedSha(path, sha)
        writer.writeManifest(previous?.takeIf { it in catalog.profiles } ?: "custom")
        runCatching { DriveState.refresh() }
        KitCopy.DONE
    }

    actual fun pause() = pauseWith(KitPauseReason.USER)

    internal fun pauseWith(reason: KitPauseReason) {
        val r = runner ?: return
        if (_state.value.phase != KitPhase.RUNNING) return
        pendingPauseReason = reason
        job?.cancel()
        publish(r, KitPhase.PAUSED, reason)
    }

    actual fun cancel() {
        job?.cancel()
        val r = runner
        scope.launch { r?.deleteParts() }
        runner = null
        _state.value = KitState()
    }

    actual fun reset() {
        if (_state.value.active) return
        runner = null
        _state.value = KitState()
    }
}
