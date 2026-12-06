package org.offark.app.kit

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberUpdatedState
import androidx.core.content.ContextCompat
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.offark.app.platform.AndroidPlatform
import org.offark.app.platform.UsbDrive
import java.io.File
import java.security.MessageDigest

/**
 * Android kit engine: SAF storage + HttpURLConnection + a dataSync foreground service while running.
 * The network is used only between prepare()/start() and the end of the run, at the user's request.
 */
actual object KitEngine {
    actual val supported: Boolean = true

    private val _state = MutableStateFlow(KitState())
    actual val state: StateFlow<KitState> = _state.asStateFlow()

    private val ctx: Context get() = AndroidPlatform.appContext
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var job: Job? = null
    private var runner: KitRunner? = null
    private var request: KitRequest? = null
    private var profiles: Set<String> = emptySet()

    /** Also used by MapDownload (the manifest of Mi kit needs the APK facts). */
    internal val platform = object : KitPlatform {
        override val appVersionName: String
            get() = runCatching { ctx.packageManager.getPackageInfo(ctx.packageName, 0).versionName }.getOrNull() ?: "0"

        // A split install (Play bundle) is not copied: its base apk alone lacks the native libraries.
        override fun selfApk(): File? = ctx.applicationInfo.takeIf { it.splitSourceDirs.isNullOrEmpty() }
            ?.let { File(it.sourceDir) }?.takeIf { it.canRead() }

        override fun apkFacts(storage: KitStorage, path: String, sha256: String): KitManifest.ApkFacts? =
            apkFactsCached(storage, path, sha256)

        override fun online(): Boolean = network().connected
    }

    actual fun network(): KitNetwork {
        val cm = ctx.getSystemService(ConnectivityManager::class.java) ?: return KitNetwork(false, false, false)
        val caps = runCatching { cm.getNetworkCapabilities(cm.activeNetwork) }.getOrNull()
            ?: return KitNetwork(connected = false, wifi = false, metered = false)
        val connected = caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
        val wifi = caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) || caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET)
        return KitNetwork(connected, wifi, metered = runCatching { cm.isActiveNetworkMetered }.getOrDefault(!wifi))
    }

    /**
     * Debug harness only (src/androidDebug): a folder of its own, in memory, so testing never changes
     * the folder the app has chosen (nor its grant).
     */
    @Volatile internal var debugTree: android.net.Uri? = null

    private fun tree(): android.net.Uri? = debugTree ?: UsbDrive.kitTree()

    private fun storage(): SafKitStorage? {
        val tree = tree() ?: return null
        val perm = ctx.contentResolver.persistedUriPermissions.firstOrNull { it.uri == tree } ?: return null
        if (!perm.isWritePermission) return null
        return runCatching { SafKitStorage.open(ctx, tree) }.getOrNull()
    }

    actual suspend fun folder(): KitFolder = withContext(Dispatchers.IO) {
        val tree = tree() ?: return@withContext KitFolder.NotChosen
        val perm = ctx.contentResolver.persistedUriPermissions.firstOrNull { it.uri == tree } ?: return@withContext KitFolder.Unavailable
        val s = runCatching { SafKitStorage.open(ctx, tree) }.getOrNull() ?: return@withContext KitFolder.Unavailable
        if (!perm.isWritePermission) return@withContext KitFolder.NeedsWrite(s.name)
        // Tree ids of the phone's own storage start with "primary:"; USB drives and cards use their volume uuid.
        val volume = runCatching { android.provider.DocumentsContract.getTreeDocumentId(tree).substringBefore(':') }.getOrDefault("primary")
        val removable = volume != "primary"
        KitFolder.Ready(s.name, s.freeBytes(), s.size(KitManifest.FILE_NAME) >= 0, removable, removable && isSdCard(volume))
    }

    /** The removable volume [uuid] is a memory card in this phone, not a USB drive (KitVolumes.isSdCard). */
    private fun isSdCard(uuid: String): Boolean {
        val mounts = listOf("/proc/self/mountinfo", "/proc/self/mounts")
            .joinToString("\n") { runCatching { File(it).readText() }.getOrDefault("") }
        val description = runCatching {
            ctx.getSystemService(android.os.storage.StorageManager::class.java).storageVolumes
                .firstOrNull { it.uuid.equals(uuid, ignoreCase = true) }?.getDescription(ctx)
        }.getOrNull()
        return KitVolumes.isSdCard(uuid, mounts, description)
    }

    private fun publish(r: KitRunner, phase: KitPhase, reason: KitPauseReason? = null, message: String = "") {
        _state.update {
            it.copy(phase = phase, files = r.files.toList(), totalBytes = r.totalBytes, doneBytes = r.doneBytes,
                bytesPerSecond = r.bytesPerSecond, etaSeconds = r.etaSeconds, freeBytes = r.freeBytes,
                pauseReason = reason, message = message, warnings = r.warnings)
        }
    }

    actual suspend fun prepare(request: KitRequest) {
        if (_state.value.active || MapDownload.state.value.active) return
        val storage = withContext(Dispatchers.IO) { storage() }
        if (storage == null) { _state.value = KitState(KitPhase.FAILED, request, message = "no kit folder with write access"); return }
        val catalog = KitCatalogs.bundled()
        val plan = KitPlanner.plan(catalog, request)
        this.request = request
        profiles = catalog.profiles.keys
        _state.value = KitState(KitPhase.RESOLVING, request, unsupported = plan.unsupported)
        val r = KitRunner(KitHttp(), storage, catalog, platform) { runner ->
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
        // Ticked one by one ("Avanzado"), maps only or no libraries ("Ninguna"): the manifest says custom.
        val profile = request?.manifestProfile(profiles) ?: "custom"
        publish(r, KitPhase.RUNNING)
        KitService.start(ctx)
        job = scope.launch {
            try {
                r.download()
                r.writeManifest(profile)
                publish(r, KitPhase.FINISHED)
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

    @Volatile private var pendingPauseReason: KitPauseReason? = null

    actual fun pause() = pauseWith(KitPauseReason.USER)

    /** Android 15+ limits dataSync services to 6 h a day: the service calls this on timeout. */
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

    actual fun notificationPermissionNeeded(): String? =
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(ctx, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) Manifest.permission.POST_NOTIFICATIONS else null

    actual fun battery(): KitBattery? = runCatching {
        val bm = ctx.getSystemService(android.os.BatteryManager::class.java) ?: return null
        val pct = bm.getIntProperty(android.os.BatteryManager.BATTERY_PROPERTY_CAPACITY)
        KitBattery(pct.coerceIn(0, 100), bm.isCharging)
    }.getOrNull()

    /**
     * PackageManager only parses APKs from a file path. SAF documents have none (reopening
     * /proc/self/fd/N is denied on Android 16), so the APK is copied to the cache once and its
     * facts are remembered by SHA-256 (files/kit-apk-facts.json): later manifests need no copy.
     */
    private fun apkFactsCached(storage: KitStorage, path: String, sha256: String): KitManifest.ApkFacts? {
        val cacheFile = File(ctx.filesDir, "kit-apk-facts.json")
        val json = kotlinx.serialization.json.Json { ignoreUnknownKeys = true }
        val ser = kotlinx.serialization.builtins.MapSerializer(kotlinx.serialization.serializer<String>(), ApkFactsJson.serializer())
        val cache = runCatching { json.decodeFromString(ser, cacheFile.readText()) }.getOrDefault(emptyMap())
        cache[sha256]?.let { return KitManifest.ApkFacts(it.p, it.c, it.n, it.s) }
        val facts = storage.readablePath(path)?.let { apkFactsOf(ctx, it) } ?: run {
            val size = storage.size(path)
            if (size <= 0 || ctx.cacheDir.usableSpace < size + 50L * 1024 * 1024) return null
            val tmp = File(ctx.cacheDir, "kit-apk-check.apk")
            try {
                storage.openRead(path).use { i -> tmp.outputStream().use { o -> i.copyTo(o, 1 shl 20) } }
                apkFactsOf(ctx, tmp.absolutePath)
            } finally { tmp.delete() }
        } ?: return null
        runCatching {
            val all = cache + (sha256 to ApkFactsJson(facts.packageName, facts.versionCode, facts.versionName, facts.signerSha256))
            cacheFile.writeText(json.encodeToString(ser, all))
        }
        return facts
    }

    @kotlinx.serialization.Serializable
    private data class ApkFactsJson(val p: String? = null, val c: Long? = null, val n: String? = null, val s: List<String> = emptyList())

    internal fun apkFactsOf(ctx: Context, file: String): KitManifest.ApkFacts? {
        val pm = ctx.packageManager
        @Suppress("DEPRECATION")
        val flags = if (Build.VERSION.SDK_INT >= 28) PackageManager.GET_SIGNING_CERTIFICATES else PackageManager.GET_SIGNATURES
        val info = runCatching { pm.getPackageArchiveInfo(file, flags) }.getOrNull() ?: return null
        @Suppress("DEPRECATION")
        // Current signer(s), as `apksigner verify --print-certs` prints them on the PC.
        val certs = if (Build.VERSION.SDK_INT >= 28) info.signingInfo?.apkContentsSigners else info.signatures
        val sha = certs.orEmpty().map { c -> MessageDigest.getInstance("SHA-256").digest(c.toByteArray()).toHex() }
        @Suppress("DEPRECATION")
        val code = if (Build.VERSION.SDK_INT >= 28) info.longVersionCode else info.versionCode.toLong()
        return KitManifest.ApkFacts(info.packageName, code, info.versionName, sha)
    }
}

@Composable
actual fun rememberNotificationPermissionRequest(onResult: (Boolean) -> Unit): () -> Unit {
    val cb = rememberUpdatedState(onResult)
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted -> cb.value(granted) }
    return {
        val perm = KitEngine.notificationPermissionNeeded()
        if (perm == null) cb.value(true) else runCatching { launcher.launch(perm) }.onFailure { cb.value(false) }
    }
}

@Composable
actual fun rememberKitFolderPicker(onResult: (Boolean) -> Unit): () -> Unit {
    val cb = rememberUpdatedState(onResult)
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) UsbDrive.onPicked(uri)
        cb.value(uri != null)
    }
    return { runCatching { launcher.launch(UsbDrive.initialPickerUri()) }.onFailure { cb.value(false) } }
}
