package org.offark.app.share

import android.Manifest
import android.content.ClipData
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.offark.app.kit.share.LocalHotspot
import org.offark.app.kit.share.LocalShareServer
import org.offark.app.kit.share.LocalWebReply
import org.offark.app.kit.share.LocalWebRequest
import org.offark.app.kit.share.ShareCatalog
import org.offark.app.kit.share.ShareSource
import org.offark.app.kit.receive.ShareReceiver
import org.offark.app.platform.AndroidPlatform
import org.offark.app.platform.appVersion
import org.offark.app.zim.ZimBook
import org.offark.app.zim.ZimLibrary
import org.offark.app.zim.ZimWebLabels
import org.offark.app.zim.ZimWebShare
import java.io.File

actual object AppShare {
    actual val supported: Boolean = true

    /** The installed base APK (readable by the app itself, no permission). */
    internal fun installed(): Pair<File?, Boolean> {
        val info = AndroidPlatform.appContext.applicationInfo
        val split = !info.splitSourceDirs.isNullOrEmpty()
        return File(info.sourceDir).takeIf { it.isFile } to split
    }

    actual suspend fun apkInfo(): ApkInfo = withContext(Dispatchers.IO) {
        val (apk, split) = installed()
        when {
            apk == null -> ApkInfo(ApkStatus.UNAVAILABLE)
            split -> ApkInfo(ApkStatus.SPLIT, apkFileName(appVersion), apk.length(), appVersion)
            else -> ApkInfo(ApkStatus.READY, apkFileName(appVersion), apk.length(), appVersion)
        }
    }

    /** cache/share/offark-<version>.apk, refreshed when the installed APK changed. */
    private fun cachedCopy(): File? {
        val (apk, split) = installed()
        if (apk == null || split) return null
        val dir = File(AndroidPlatform.appContext.cacheDir, "share").apply { mkdirs() }
        val out = File(dir, apkFileName(appVersion))
        dir.listFiles()?.filter { it.name != out.name }?.forEach { it.delete() }
        if (!out.isFile || out.length() != apk.length() || out.lastModified() < apk.lastModified()) {
            val tmp = File(dir, out.name + ".part")
            apk.inputStream().use { i -> tmp.outputStream().use { o -> i.copyTo(o, 256 * 1024) } }
            if (!tmp.renameTo(out)) { out.delete(); tmp.renameTo(out) }
        }
        return out
    }

    actual suspend fun shareApk(chooserTitle: String): Boolean = runCatching {
        val ctx = AndroidPlatform.appContext
        val file = withContext(Dispatchers.IO) { cachedCopy() } ?: return false
        val uri = FileProvider.getUriForFile(ctx, ctx.packageName + ".files", file)
        val send = Intent(Intent.ACTION_SEND).apply {
            type = APK_MIME
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_TITLE, file.name)
            clipData = ClipData.newRawUri(file.name, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        ctx.startActivity(Intent.createChooser(send, chooserTitle).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION))
        true
    }.getOrDefault(false)

    @Composable
    actual fun rememberApkSaver(onResult: (Boolean?) -> Unit): ((fileName: String) -> Unit)? {
        val launcher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument(APK_MIME)) { uri ->
            if (uri == null) { onResult(null); return@rememberLauncherForActivityResult }
            Thread {
                val ok = runCatching {
                    val apk = installed().first!!
                    AndroidPlatform.appContext.contentResolver.openOutputStream(uri, "wt")!!.use { o ->
                        apk.inputStream().use { it.copyTo(o, 256 * 1024) }
                    }
                }.isSuccess
                android.os.Handler(android.os.Looper.getMainLooper()).post { onResult(ok) }
            }.start()
        }
        return remember(launcher) { { name: String -> runCatching { launcher.launch(name) }.onFailure { onResult(false) } } }
    }
}

actual object LocalShare {
    actual val supported: Boolean = true
    /** F80: the community board is offered while this is set (the sharing phone's language). */
    @Volatile private var communityLang: String? = null
    /** Changes with every run of the app: a form from before a restart, or from another site, cannot post. */
    private val communityToken: String = java.util.UUID.randomUUID().toString().replace("-", "").take(20)
    private var server: LocalShareServer? = null
    private var hotspot: LocalHotspot? = null
    private val main = android.os.Handler(android.os.Looper.getMainLooper())

    /** What the page serves now (read by the server threads): the app and the chosen content, by id. */
    @Volatile private var app: ShareSource? = null
    @Volatile private var available: List<ShareSource> = emptyList()
    @Volatile private var appOn: Boolean = true
    @Volatile private var chosen: Set<String> = emptySet()
    /** "Mis cosas": GPX of what the user ticked, and the files picked in this session (only in memory). */
    @Volatile private var mine: List<ShareSource> = emptyList()
    @Volatile private var files: List<ShareSource> = emptyList()
    /** F62: the libraries a browser can read under "/l/", only while [libraryLabels] is set (off by default). */
    @Volatile private var books: List<ZimBook> = emptyList()
    @Volatile private var libraryLabels: ZimWebLabels? = null

    private fun update(f: (LocalShareStatus) -> LocalShareStatus) {
        main.post {
            LocalShareModel.status = f(LocalShareModel.status)
            // F80: the boards stay open with the screen off while they are open (foreground service).
            org.offark.app.community.BoardsService.sync(LocalShareModel.status)
        }
    }

    private fun urls(port: Int) = LocalShareServer.localAddresses().map { "http://$it:$port/" }

    private fun appSource(): ShareSource? {
        val (apk, split) = AppShare.installed()
        if (apk == null || split) return null
        return ShareCatalog.appSource(apk, apkFileName(appVersion))
    }

    /** Offered now: privacy first, only what the user ticked or picked (the app is ticked by default). */
    private fun served(): List<ShareSource> =
        listOfNotNull(app?.takeIf { appOn }) + available.filter { it.item.id in chosen && !SharePolicy.isPersonal(it.item) } +
            (mine + files).filter { SharePolicy.isPersonal(it.item) }

    private fun manifest(): String {
        val list = served()
        // The phone's name goes along only with "Mis cosas", so received routes say who sent them.
        val from = if (list.any { SharePolicy.isPersonal(it.item) }) PickedFiles.deviceName(AndroidPlatform.appContext).take(60) else ""
        return ShareManifests.encode(ShareManifest(version = appVersion, from = from, items = list.map { it.item }))
    }

    private fun page(): String {
        val list = served()
        val libraries = if (libraryLabels != null) books.size else 0
        return SharePage.html(list.firstOrNull { it.item.kind == SharePolicy.KIND_APP }?.item, appVersion, list.map { it.item }, libraries, communityLang != null)
    }

    actual fun loadContent() {
        val a = appSource()
        app = a
        update { it.copy(app = a?.item) }
        Thread {
            val maps = kotlinx.coroutines.runBlocking { ShareCatalog.mapsOnPhone() }
            val kit = ShareCatalog.kitFolder()
            val all = maps + (kit?.second ?: emptyList())
            val catalog = runCatching { kotlinx.coroutines.runBlocking { org.offark.app.kit.KitCatalogs.bundled() }.items }.getOrDefault(emptyList())
            val restricted = ShareCatalog.restrictedLicenseIds(kit?.second ?: emptyList(), catalog)
            val libs = runCatching { kotlinx.coroutines.runBlocking { ZimLibrary.books() } }.getOrDefault(emptyList())
            books = libs
            available = all
            chosen = chosen.filterTo(HashSet()) { id -> all.any { it.item.id == id } }
            val ch = chosen
            update { it.copy(content = all.map { s -> s.item }, chosen = ch, restricted = restricted, contentLoaded = true, kitName = kit?.first, libraryCount = libs.size) }
        }.start()
    }

    actual fun choose(appOn: Boolean, chosen: Set<String>) {
        this.appOn = appOn
        this.chosen = chosen.filterTo(HashSet()) { id -> available.any { it.item.id == id } }
        val ch = this.chosen
        LocalShareModel.status = LocalShareModel.status.copy(appOn = appOn, chosen = ch)
    }

    actual fun shareLibraries(labels: ZimWebLabels?) {
        libraryLabels = labels?.takeIf { books.isNotEmpty() }
        LocalShareModel.status = LocalShareModel.status.copy(librariesOn = libraryLabels != null)
    }

    actual fun shareCommunity(on: Boolean, hostLang: String) {
        communityLang = if (on) hostLang else null
        val key = if (on) org.offark.app.community.CommunityStore.adminKey() else ""
        Thread {
            val (ch, bo) = runCatching { org.offark.app.community.CommunityStore.counts() }.getOrDefault(0 to 0)
            update { it.copy(communityOn = on, communityKey = key, communityChannels = ch, communityBoards = bo) }
        }.start()
    }

    @Composable
    actual fun rememberCommunityExport(onDone: (Boolean) -> Unit): () -> Unit {
        val cb = androidx.compose.runtime.rememberUpdatedState(onDone)
        val launcher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
            if (uri == null) return@rememberLauncherForActivityResult
            Thread {
                val text = org.offark.app.community.CommunityOps.encode(org.offark.app.community.CommunityStore.data)
                val ok = runCatching { AndroidPlatform.appContext.contentResolver.openOutputStream(uri, "wt")!!.use { it.write(text.encodeToByteArray()) } }.isSuccess
                main.post { cb.value(ok) }
            }.start()
        }
        return remember(launcher) {
            { runCatching { launcher.launch("offark-comunidad-" + java.time.LocalDate.now() + ".json") }; Unit }
        }
    }

    @Composable
    actual fun rememberCommunityImport(onDone: (Boolean) -> Unit): () -> Unit {
        val cb = androidx.compose.runtime.rememberUpdatedState(onDone)
        val launcher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            if (uri == null) return@rememberLauncherForActivityResult
            Thread {
                val max = org.offark.app.community.CommunityLimits.BYTES * 2
                val text = runCatching {
                    AndroidPlatform.appContext.contentResolver.openInputStream(uri)!!.use { input ->
                        // Android 8+: no readNBytes; read at most max + 1 bytes by hand.
                        val out = java.io.ByteArrayOutputStream()
                        val buf = ByteArray(64 * 1024)
                        while (out.size() <= max) { val n = input.read(buf); if (n < 0) break; out.write(buf, 0, n) }
                        if (out.size() > max) null else out.toByteArray().decodeToString()
                    }
                }.getOrNull()
                val d = org.offark.app.community.CommunityOps.decodeCopy(text)
                val store = org.offark.app.community.CommunityStore
                val ok = d != null && store.replace(d)
                if (ok) { val (ch, bo) = store.counts(); update { it.copy(communityChannels = ch, communityBoards = bo) } }
                main.post { cb.value(ok) }
            }.start()
        }
        return remember(launcher) { { runCatching { launcher.launch(arrayOf("application/json", "application/octet-stream", "text/plain", "*/*")) }; Unit } }
    }

    actual fun newCommunityKey() {
        val key = org.offark.app.community.CommunityStore.newAdminKey()
        update { it.copy(communityKey = key) }
    }

    /** "/c/…" while the community board is offered (F80): any browser on the Wi-Fi reads and writes it. */
    private fun community(r: LocalWebRequest): LocalWebReply? {
        val lang = communityLang ?: return null
        if (r.target != "/c" && !r.target.startsWith(org.offark.app.community.CommunityWeb.PREFIX)) return null
        val W = org.offark.app.community.CommunityWeb
        val form = if (r.method == "POST" && r.headers["content-type"]?.startsWith("application/x-www-form-urlencoded") == true)
            W.parseForm(r.body?.decodeToString()) else emptyMap()
        val req = org.offark.app.community.CommunityRequest(
            r.method, r.target, W.parseForm(r.query), form, W.parseCookies(r.headers["cookie"]), r.headers["accept-language"], r.remote,
        )
        val store = org.offark.app.community.CommunityStore
        val reply = W.handle(req, store, store.adminKey(), communityToken, lang, System.currentTimeMillis()) ?: return null
        if (r.method == "POST") {
            val (ch, bo) = store.counts()
            update { it.copy(communityChannels = ch, communityBoards = bo) }
        }
        return LocalWebReply(reply.code, "text/html; charset=utf-8", reply.html.encodeToByteArray(), reply.location, cookies = reply.cookies)
    }

    /** "/l/…" while the libraries are shared; anything else is not ours. */
    private fun web(target: String, query: String?, document: Boolean): LocalWebReply? {
        val labels = libraryLabels ?: return null
        val r = ZimWebShare.handle(target, query, document, books, labels) ?: return null
        return LocalWebReply(r.code, r.mime, r.body, r.location, r.cacheable)
    }

    actual fun setMine(items: List<MineGpx>) {
        val list = items.filter { SharePolicy.isValid(it.item) && it.item.kind != SharePolicy.KIND_FILE }.map { PickedFiles.gpxSource(it) }
        mine = list
        LocalShareModel.status = LocalShareModel.status.copy(mine = list.map { it.item })
    }

    actual fun removeFile(id: String) {
        files = files.filter { it.item.id != id }
        val f = files
        LocalShareModel.status = LocalShareModel.status.copy(files = f.map { it.item })
    }

    @Composable
    actual fun rememberFilePicker(): (() -> Unit)? {
        val launcher = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
            if (uris.isEmpty()) return@rememberLauncherForActivityResult
            Thread {
                // Read now while the pick's temporary grant holds; nothing is persisted.
                var refused = 0
                var list = files
                for (u in uris) {
                    val src = PickedFiles.inspect(AndroidPlatform.appContext, u, list.map { it.item.id }.toSet() + mine.map { it.item.id })
                    if (src == null) refused++ else list = list + src
                }
                files = list
                update { it.copy(files = list.map { s -> s.item }, filesRefused = refused) }
            }.start()
        }
        return remember(launcher) { { runCatching { launcher.launch(arrayOf("*/*")) }; Unit } }
    }

    actual fun startServer() {
        if (app == null) app = appSource()
        Thread {
            val s = server ?: LocalShareServer(
                pageHtml = { page() },
                manifestJson = { manifest() },
                sources = { served() },
                onDownload = { update { it.copy(downloads = it.downloads + 1) } },
                web = { r -> community(r) ?: if (r.method == "POST") null else web(r.target, r.query, r.document) },
            ).also { server = it }
            val port = runCatching { s.start() }.getOrNull()
            if (port == null) { update { it.copy(serving = false, problem = ShareProblem.PORT) }; return@Thread }
            val list = urls(port)
            update { it.copy(serving = true, urls = list, problem = if (list.isEmpty()) ShareProblem.NO_NETWORK else null) }
        }.start()
    }

    actual fun startHotspot() {
        val ctx = AndroidPlatform.appContext
        update { it.copy(hotspotStarting = true, problem = null) }
        val h = hotspot ?: LocalHotspot(ctx).also { hotspot = it }
        h.start { ev ->
            when (ev) {
                is LocalHotspot.Event.Started -> {
                    update { it.copy(hotspotStarting = false, hotspot = HotspotInfo(ev.ssid, ev.passphrase)) }
                    startServer()
                    // The hotspot interface can take a moment to get its address.
                    main.postDelayed({ refresh() }, 1500)
                }
                is LocalHotspot.Event.Failed -> update {
                    it.copy(
                        hotspotStarting = false, hotspot = null,
                        problem = when { ev.unsupported -> ShareProblem.HOTSPOT_UNSUPPORTED; ev.incompatible -> ShareProblem.HOTSPOT_INCOMPATIBLE; else -> ShareProblem.HOTSPOT_FAILED },
                    )
                }
                LocalHotspot.Event.Stopped -> update { it.copy(hotspotStarting = false, hotspot = null) }
            }
        }
    }

    actual fun refresh() {
        val s = server ?: return
        Thread {
            val list = if (s.running) urls(s.port) else emptyList()
            update { it.copy(urls = list, problem = if (s.running && list.isEmpty()) ShareProblem.NO_NETWORK else it.problem.takeUnless { p -> p == ShareProblem.NO_NETWORK }) }
        }.start()
    }

    actual suspend fun boardsSdInfo(): Pair<Boolean, Long> =
        kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { org.offark.app.community.BoardsSdCopy.info() }

    actual suspend fun restoreBoardsFromSd(): Boolean = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
        val ok = org.offark.app.community.BoardsSdCopy.restore()
        if (ok) { val (ch, bo) = org.offark.app.community.CommunityStore.counts(); update { it.copy(communityChannels = ch, communityBoards = bo) } }
        ok
    }

    actual fun leaveShare() {
        if (communityLang == null) { stop(); return }
        // The boards stay open; what this screen offered does not (privacy first, as in stop()).
        appOn = true; chosen = emptySet(); available = emptyList(); mine = emptyList(); files = emptyList()
        libraryLabels = null; books = emptyList()
        update { it.copy(appOn = true, chosen = emptySet(), mine = emptyList(), files = emptyList(), librariesOn = false) }
    }

    actual fun stop() {
        server?.stop(); server = null
        hotspot?.stop(); hotspot = null
        // Privacy first: next time only the app is offered again.
        appOn = true; chosen = emptySet(); available = emptyList(); mine = emptyList(); files = emptyList()
        libraryLabels = null; books = emptyList(); communityLang = null
        LocalShareModel.status = LocalShareStatus()
        org.offark.app.community.BoardsService.sync(LocalShareModel.status)
    }

    private fun hotspotPermission(): String =
        if (Build.VERSION.SDK_INT >= 33) Manifest.permission.NEARBY_WIFI_DEVICES else Manifest.permission.ACCESS_FINE_LOCATION

    @Composable
    actual fun rememberHotspotPermission(onResult: (Boolean) -> Unit): () -> Unit {
        val latest = androidx.compose.runtime.rememberUpdatedState(onResult)
        val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            if (!granted) update { it.copy(problem = ShareProblem.PERMISSION) }
            latest.value(granted)
        }
        return remember(launcher) {
            {
                val p = hotspotPermission()
                if (ContextCompat.checkSelfPermission(AndroidPlatform.appContext, p) == PackageManager.PERMISSION_GRANTED) latest.value(true)
                else runCatching { launcher.launch(p) }.onFailure { latest.value(false) }
            }
        }
    }
}

actual object LocalReceive {
    actual val supported: Boolean = true
    actual fun connect(address: String) = ShareReceiver.connect(address)
    actual fun download(ids: Set<String>) = ShareReceiver.download(ids)
    actual fun pause() = ShareReceiver.pause()
    actual fun reset() = ShareReceiver.reset()
}
