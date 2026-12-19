package org.offark.app.platform

import android.content.ActivityNotFoundException
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.hardware.usb.UsbConstants
import android.hardware.usb.UsbManager
import android.net.Uri
import android.os.Environment
import android.os.storage.StorageManager
import android.provider.DocumentsContract
import android.provider.DocumentsContract.Document
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import org.offark.app.data.DriveItem
import org.offark.app.data.DriveManifests
import java.io.File
import java.io.InputStream
import java.security.MessageDigest
import kotlin.coroutines.coroutineContext

/**
 * SAF-based access to the OffArk folder of a USB drive (docs/DISENO_PENDRIVE.md §1, §4–§6).
 * No storage permission: the user picks the folder once (ACTION_OPEN_DOCUMENT_TREE) and we keep a
 * persistable read grant. Files are handed to other apps as content:// URIs with
 * FLAG_GRANT_READ_URI_PERMISSION; copies on the phone live in filesDir/drive/ and are shared
 * through a FileProvider.
 */
actual object UsbDrive {
    private const val KEY_TREE = "usb.tree"
    private const val KEY_BASE = "usb.base"
    private const val EXTERNAL_AUTHORITY = "com.android.externalstorage.documents"
    private const val MAX_MANIFEST = 8L * 1024 * 1024
    private const val SPACE_MARGIN = 100L * 1024 * 1024
    private val DOCUMENTS_UI = listOf("com.google.android.documentsui", "com.android.documentsui")

    private val ctx: Context get() = AndroidPlatform.appContext
    private val docCache = HashMap<String, Uri>()

    actual val supported: Boolean = true

    private fun tree(): Uri? = KeyValueStore.get(KEY_TREE)?.let(Uri::parse)
    /** "" when the chosen folder is OffArk/ itself, "OffArk/" when the user chose the drive root. */
    private fun base(): String = KeyValueStore.get(KEY_BASE) ?: ""

    /** The chosen tree (Mi kit), for the kit engine (org.offark.app.kit), which writes into it. */
    internal fun kitTree(): Uri? = tree()

    /**
     * Called by the picker with the chosen tree. Keeps write access too when the system grants it
     * (ACTION_OPEN_DOCUMENT_TREE does): "Preparar Mi kit" downloads into this folder.
     */
    internal fun onPicked(uri: Uri) {
        val cr = ctx.contentResolver
        val rw = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
        runCatching { cr.takePersistableUriPermission(uri, rw) }
            .onFailure { runCatching { cr.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION) } }
        cr.persistedUriPermissions.filter { it.uri != uri }.forEach {
            val flags = (if (it.isReadPermission) Intent.FLAG_GRANT_READ_URI_PERMISSION else 0) or
                (if (it.isWritePermission) Intent.FLAG_GRANT_WRITE_URI_PERMISSION else 0)
            runCatching { cr.releasePersistableUriPermission(it.uri, flags) }
        }
        KeyValueStore.put(KEY_TREE, uri.toString())
        KeyValueStore.put(KEY_BASE, null)
        synchronized(docCache) { docCache.clear() }
    }

    actual fun forget() {
        tree()?.let { t ->
            val p = ctx.contentResolver.persistedUriPermissions.firstOrNull { it.uri == t }
            val flags = Intent.FLAG_GRANT_READ_URI_PERMISSION or (if (p?.isWritePermission == true) Intent.FLAG_GRANT_WRITE_URI_PERMISSION else 0)
            runCatching { ctx.contentResolver.releasePersistableUriPermission(t, flags) }
        }
        KeyValueStore.put(KEY_TREE, null)
        KeyValueStore.put(KEY_BASE, null)
        synchronized(docCache) { docCache.clear() }
    }

    actual suspend fun read(): DriveAccess = withContext(Dispatchers.IO) {
        val tree = tree() ?: return@withContext DriveAccess.NotConfigured
        val granted = ctx.contentResolver.persistedUriPermissions.any { it.uri == tree && it.isReadPermission }
        if (!granted) return@withContext DriveAccess.Unavailable(permissionLost = true)
        synchronized(docCache) { docCache.clear() }
        val rootDoc = DocumentsContract.buildDocumentUriUsingTree(tree, DocumentsContract.getTreeDocumentId(tree))
        val rootName = displayName(rootDoc) ?: return@withContext DriveAccess.Unavailable()
        val base = listOf("", "OffArk/").firstOrNull { findDoc(tree, it + DriveManifests.FILE_NAME) != null }
            ?: return@withContext DriveAccess.NoManifest(rootName)
        KeyValueStore.put(KEY_BASE, base)
        val uri = findDoc(tree, base + DriveManifests.FILE_NAME)!!
        val text = runCatching {
            ctx.contentResolver.openInputStream(uri)!!.use { String(readLimited(it, MAX_MANIFEST), Charsets.UTF_8) }
        }.getOrNull() ?: return@withContext DriveAccess.Unavailable()
        DriveAccess.Manifest(text, if (base.isEmpty()) rootName else "$rootName/OffArk")
    }

    private fun readLimited(input: InputStream, max: Long): ByteArray {
        val out = java.io.ByteArrayOutputStream()
        val buf = ByteArray(64 * 1024)
        var total = 0L
        while (true) {
            val n = input.read(buf)
            if (n < 0) break
            total += n
            require(total <= max) { "manifest too large" }
            out.write(buf, 0, n)
        }
        return out.toByteArray()
    }

    private fun displayName(doc: Uri): String? = runCatching {
        ctx.contentResolver.query(doc, arrayOf(Document.COLUMN_DISPLAY_NAME), null, null, null)?.use {
            if (it.moveToFirst()) it.getString(0) ?: "" else null
        }
    }.getOrNull()

    /**
     * Document URI of [rel] (relative to the chosen tree). Fast path for the external-storage
     * provider (ids are "<volume>:<path>", which covers USB drives and shared storage); otherwise
     * walks the tree one segment at a time.
     */
    private fun findDoc(tree: Uri, rel: String): Uri? {
        synchronized(docCache) { docCache[rel]?.let { return it } }
        val rootId = DocumentsContract.getTreeDocumentId(tree)
        val cr = ctx.contentResolver
        val found: Uri? = run {
            if (tree.authority == EXTERNAL_AUTHORITY) {
                val id = if (rootId.endsWith(":")) rootId + rel else "$rootId/$rel"
                val u = DocumentsContract.buildDocumentUriUsingTree(tree, id)
                if (displayName(u) != null) return@run u
            }
            var parent = rootId
            for (seg in rel.split('/')) {
                val children = DocumentsContract.buildChildDocumentsUriUsingTree(tree, parent)
                parent = runCatching {
                    cr.query(children, arrayOf(Document.COLUMN_DOCUMENT_ID, Document.COLUMN_DISPLAY_NAME), null, null, null)?.use { c ->
                        var r: String? = null
                        while (c.moveToNext()) if (c.getString(1) == seg) { r = c.getString(0); break }
                        r
                    }
                }.getOrNull() ?: return@run null
            }
            DocumentsContract.buildDocumentUriUsingTree(tree, parent)
        }
        if (found != null) synchronized(docCache) { docCache[rel] = found }
        return found
    }

    private fun driveUri(item: DriveItem): Uri? {
        if (!DriveManifests.isSafePath(item.path)) return null
        val tree = tree() ?: return null
        return runCatching { findDoc(tree, base() + item.path) }.getOrNull()
    }

    /** Stream of an item on the drive (used by the map zone import), null if the drive or the file is gone. */
    internal fun openDriveInput(item: DriveItem): InputStream? =
        driveUri(item)?.let { runCatching { ctx.contentResolver.openInputStream(it) }.getOrNull() }

    // ---------------------------------------------------------------- ZIM libraries (org.offark.app.zim)
    /** Document of [path] (relative to OffArk/) in the chosen folder, or null. */
    internal fun driveDocUri(path: String): Uri? {
        if (!DriveManifests.isSafePath(path)) return null
        val tree = tree() ?: return null
        return runCatching { findDoc(tree, base() + path) }.getOrNull()
    }

    /** Read-only file descriptor of [path] (relative to OffArk/), for positional reads; null if gone. */
    internal fun openDriveFile(path: String): android.os.ParcelFileDescriptor? =
        driveDocUri(path)?.let { runCatching { ctx.contentResolver.openFileDescriptor(it, "r") }.getOrNull() }

    /** Files (name, size) directly inside [folder] (relative to OffArk/), e.g. "zim". */
    internal fun listDriveFolder(folder: String): List<Pair<String, Long>> {
        val tree = tree() ?: return emptyList()
        val dir = runCatching { findDoc(tree, base() + folder) }.getOrNull() ?: return emptyList()
        val children = DocumentsContract.buildChildDocumentsUriUsingTree(tree, DocumentsContract.getDocumentId(dir))
        return runCatching {
            ctx.contentResolver.query(children, arrayOf(Document.COLUMN_DISPLAY_NAME, Document.COLUMN_SIZE, Document.COLUMN_MIME_TYPE), null, null, null)?.use { c ->
                buildList {
                    while (c.moveToNext()) {
                        if (c.getString(2) == Document.MIME_TYPE_DIR) continue
                        add((c.getString(0) ?: continue) to (if (c.isNull(1)) 0L else c.getLong(1)))
                    }
                }
            }
        }.getOrNull() ?: emptyList()
    }

    /**
     * Writes [from] as [path] (relative to OffArk/) in the chosen folder, replacing an older file of that
     * name: the full-text index of a library goes next to it (org.offark.app.zim). The copy goes to
     * "<name>.part" first and takes the real name only when complete, so a drive pulled out half way never
     * leaves a cut file under that name. False when the drive is read-only, gone or full (the partial file
     * is removed).
     */
    internal fun writeDriveFile(path: String, from: File): Boolean {
        if (!DriveManifests.isSafePath(path) || !from.isFile) return false
        val tree = tree() ?: return false
        val cr = ctx.contentResolver
        val name = path.substringAfterLast('/')
        val rel = base() + path
        val relTmp = "$rel.part"
        var tmp: Uri? = null
        fun forget() = synchronized(docCache) { docCache.remove(rel); docCache.remove(relTmp) }
        try {
            val parentRel = path.substringBeforeLast('/', "")
            val parent = if (base().isEmpty() && parentRel.isEmpty())
                DocumentsContract.buildDocumentUriUsingTree(tree, DocumentsContract.getTreeDocumentId(tree))
            else findDoc(tree, (base() + parentRel).trimEnd('/')) ?: return false
            // A temp file left by an earlier attempt goes first (else the provider would pick another name).
            findDoc(tree, relTmp)?.let { DocumentsContract.deleteDocument(cr, it) }
            forget()
            val t = DocumentsContract.createDocument(cr, parent, "application/octet-stream", "$name.part") ?: return false
            tmp = t
            (cr.openOutputStream(t, "wt") ?: return false).use { out -> from.inputStream().use { it.copyTo(out, 256 * 1024) } }
            findDoc(tree, rel)?.let { DocumentsContract.deleteDocument(cr, it) }
            forget()
            DocumentsContract.renameDocument(cr, t, name) ?: return false
            tmp = null
            return true
        } catch (e: Exception) {
            return false
        } finally {
            tmp?.let { u -> runCatching { DocumentsContract.deleteDocument(cr, u) } }
            forget()
        }
    }

    /** Copy of [item] on the phone, if complete. */
    internal fun localCopy(item: DriveItem): File? = if (hasLocalCopy(item)) localFile(item) else null

    // ---------------------------------------------------------------- copies on the phone
    private fun localFile(item: DriveItem) = File(File(ctx.filesDir, "drive"), item.path)

    actual fun hasLocalCopy(item: DriveItem): Boolean =
        DriveManifests.isSafePath(item.path) && localFile(item).let { it.isFile && it.length() == item.size }

    actual fun deleteLocalCopy(item: DriveItem) {
        if (!DriveManifests.isSafePath(item.path)) return
        localFile(item).delete()
        // Its full-text index (org.offark.app.zim, ZimTextFormat.SUFFIX), if it was built next to it.
        File(localFile(item).path + ".offark-idx").delete()
    }

    private fun localUri(item: DriveItem): Uri? = if (hasLocalCopy(item))
        FileProvider.getUriForFile(ctx, ctx.packageName + ".files", localFile(item)) else null

    actual suspend fun freeBytes(): Long = withContext(Dispatchers.IO) {
        runCatching {
            ctx.getSystemService(StorageManager::class.java).getAllocatableBytes(StorageManager.UUID_DEFAULT)
        }.getOrElse { ctx.filesDir.usableSpace }
    }

    actual fun requestSpace(bytes: Long) {
        val i = Intent(StorageManager.ACTION_MANAGE_STORAGE)
            .putExtra(StorageManager.EXTRA_REQUESTED_BYTES, bytes)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        runCatching { ctx.startActivity(i) }
    }

    actual suspend fun copyToPhone(item: DriveItem, progress: (Float) -> Unit): CopyOutcome = withContext(Dispatchers.IO) {
        val src = driveUri(item) ?: return@withContext CopyOutcome.Failed("not found")
        val free = freeBytes()
        if (item.size + SPACE_MARGIN > free) return@withContext CopyOutcome.NoSpace(item.size + SPACE_MARGIN, free)
        val dest = localFile(item)
        dest.parentFile?.mkdirs()
        val part = File(dest.path + ".part")
        val md = MessageDigest.getInstance("SHA-256")
        try {
            var copied = 0L
            ctx.contentResolver.openInputStream(src)!!.use { input ->
                java.io.FileOutputStream(part).use { out ->
                    // Reserve the space up front so a full disk fails now, not halfway.
                    runCatching { ctx.getSystemService(StorageManager::class.java).allocateBytes(out.fd, item.size) }
                    val buf = ByteArray(1024 * 1024)
                    while (true) {
                        coroutineContext.ensureActive()
                        val n = input.read(buf)
                        if (n < 0) break
                        out.write(buf, 0, n)
                        md.update(buf, 0, n)
                        copied += n
                        if (item.size > 0) progress((copied.toFloat() / item.size).coerceAtMost(1f))
                    }
                    out.fd.sync()
                }
            }
            if (item.size > 0 && copied != item.size) { part.delete(); return@withContext CopyOutcome.Failed("size $copied != ${item.size}") }
            val hex = md.digest().toHex()
            if (item.sha256 != null && !hex.equals(item.sha256, true)) { part.delete(); return@withContext CopyOutcome.HashMismatch }
            dest.delete()
            if (!part.renameTo(dest)) { part.delete(); return@withContext CopyOutcome.Failed("rename") }
            CopyOutcome.Done
        } catch (e: Throwable) {
            part.delete()
            if (e is kotlinx.coroutines.CancellationException) throw e
            CopyOutcome.Failed(e.message ?: e.javaClass.simpleName)
        }
    }

    actual suspend fun removeFromPacks(paths: List<String>): RemoveOutcome = org.offark.app.kit.PackRemoval.remove(paths)
    actual suspend fun reindexIfChanged(): Boolean = org.offark.app.kit.PackRemoval.reindexIfChanged()

    actual suspend fun sha256(item: DriveItem, progress: (Float) -> Unit): String? = withContext(Dispatchers.IO) {
        val uri = driveUri(item) ?: localUri(item) ?: return@withContext null
        runCatching {
            val md = MessageDigest.getInstance("SHA-256")
            var done = 0L
            ctx.contentResolver.openInputStream(uri)!!.use { input ->
                val buf = ByteArray(1024 * 1024)
                while (true) {
                    coroutineContext.ensureActive()
                    val n = input.read(buf)
                    if (n < 0) break
                    md.update(buf, 0, n)
                    done += n
                    if (item.size > 0) progress((done.toFloat() / item.size).coerceAtMost(1f))
                }
            }
            md.digest().toHex()
        }.getOrNull()
    }

    private fun ByteArray.toHex() = joinToString("") { "%02x".format(it) }

    // ---------------------------------------------------------------- other apps
    actual fun isInstalled(pkg: String): Boolean = runCatching {
        ctx.packageManager.getPackageInfo(pkg, 0); true
    }.getOrDefault(false)

    actual fun installedApp(packages: List<String>): String? = packages.firstOrNull { isInstalled(it) }

    actual fun launchApp(pkg: String): Boolean {
        val i = ctx.packageManager.getLaunchIntentForPackage(pkg) ?: return false
        return runCatching { ctx.startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); true }.getOrDefault(false)
    }

    actual fun open(item: DriveItem): OpenOutcome {
        val uri = driveUri(item) ?: localUri(item) ?: return OpenOutcome.NOT_FOUND
        val pm = ctx.packageManager
        fun view(mime: String) = Intent(Intent.ACTION_VIEW).setDataAndType(uri, mime)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)

        if (item.openWith.isEmpty()) {
            return try {
                ctx.startActivity(Intent.createChooser(view(item.mime), item.displayTitle).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                OpenOutcome.OPENED
            } catch (_: ActivityNotFoundException) { OpenOutcome.NO_APP }
        }
        for (pkg in item.openWith) {
            if (!isInstalled(pkg)) continue
            for (mime in listOf(item.mime, "application/octet-stream", "*/*").distinct()) {
                val i = view(mime).setPackage(pkg)
                if (pm.queryIntentActivities(i, PackageManager.MATCH_DEFAULT_ONLY).isEmpty()) continue
                try { ctx.startActivity(i); return OpenOutcome.OPENED } catch (_: Exception) { /* next */ }
            }
            // Installed but no "open file" entry point (PocketPal): launch it, the UI explains the steps.
            if (launchApp(pkg)) return OpenOutcome.LAUNCHED
        }
        return OpenOutcome.NO_APP
    }

    actual fun share(item: DriveItem): Boolean {
        val uri = driveUri(item) ?: localUri(item) ?: return false
        val send = Intent(Intent.ACTION_SEND).setType(item.mime.ifBlank { "application/octet-stream" })
            .putExtra(Intent.EXTRA_STREAM, uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        return runCatching {
            ctx.startActivity(Intent.createChooser(send, item.displayTitle)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION)); true
        }.getOrDefault(false)
    }

    actual fun openFilesApp(folder: String): Boolean {
        val tree = tree()
        val dir = tree?.let { t ->
            runCatching { findDoc(t, (base() + folder).trimEnd('/')) }.getOrNull()
                ?: DocumentsContract.buildDocumentUriUsingTree(t, DocumentsContract.getTreeDocumentId(t))
        }
        val attempts = buildList {
            if (dir != null) {
                add(Intent(Intent.ACTION_VIEW).setDataAndType(dir, Document.MIME_TYPE_DIR))
                add(Intent(Intent.ACTION_VIEW).setDataAndType(dir, "vnd.android.document/root"))
            }
            DOCUMENTS_UI.forEach { p -> ctx.packageManager.getLaunchIntentForPackage(p)?.let { add(it) } }
            // AOSP Files app entry point (DocumentsUI), also present when it has no launcher icon
            add(Intent(Intent.ACTION_VIEW).setDataAndType(
                DocumentsContract.buildRootsUri(EXTERNAL_AUTHORITY), "vnd.android.document/root"))
        }
        for (i in attempts) {
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION)
            if (runCatching { ctx.startActivity(i); true }.getOrDefault(false)) return true
        }
        return false
    }

    // ---------------------------------------------------------------- hardware
    actual fun usbHardware(): UsbHardware = runCatching {
        val sm = ctx.getSystemService(StorageManager::class.java)
        val mounted = sm.storageVolumes.any { it.isRemovable && it.state == Environment.MEDIA_MOUNTED }
        if (mounted) return@runCatching UsbHardware.MOUNTED
        val um = ctx.getSystemService(UsbManager::class.java)
        val massStorage = um?.deviceList?.values?.any { d ->
            (0 until d.interfaceCount).any { d.getInterface(it).interfaceClass == UsbConstants.USB_CLASS_MASS_STORAGE }
        } == true
        if (massStorage) UsbHardware.ATTACHED_NOT_MOUNTED else UsbHardware.NONE
    }.getOrDefault(UsbHardware.UNKNOWN)

    /** Picker start: the OffArk folder of the first mounted removable volume (API 26+ accepts EXTRA_INITIAL_URI). */
    internal fun initialPickerUri(): Uri? = runCatching {
        val sm = ctx.getSystemService(StorageManager::class.java)
        val vol = sm.storageVolumes.firstOrNull { it.isRemovable && it.state == Environment.MEDIA_MOUNTED && it.uuid != null }
        vol?.let { DocumentsContract.buildDocumentUri(EXTERNAL_AUTHORITY, "${it.uuid}:OffArk") } ?: tree()
    }.getOrNull()
}

@Composable
actual fun rememberDriveFolderPicker(onResult: (Boolean) -> Unit): () -> Unit {
    val cb = rememberUpdatedState(onResult)
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) UsbDrive.onPicked(uri)
        cb.value(uri != null)
    }
    return { runCatching { launcher.launch(UsbDrive.initialPickerUri()) }.onFailure { cb.value(false) } }
}

/** Incremented by MainActivity.onResume. */
object AppResumes {
    var count by mutableIntStateOf(0)
}

@Composable
actual fun ObserveDriveChanges(onChange: () -> Unit) {
    val cb = rememberUpdatedState(onChange)
    LaunchedEffect(AppResumes.count) { cb.value() }
    DisposableEffect(Unit) {
        val ctx = AndroidPlatform.appContext
        // Runtime-only receivers (never in the manifest: the app must not start on its own).
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(c: Context?, i: Intent?) { cb.value() }
        }
        val media = IntentFilter().apply {
            listOf(Intent.ACTION_MEDIA_MOUNTED, Intent.ACTION_MEDIA_UNMOUNTED, Intent.ACTION_MEDIA_REMOVED,
                Intent.ACTION_MEDIA_EJECT, Intent.ACTION_MEDIA_BAD_REMOVAL).forEach(::addAction)
            addDataScheme("file")
        }
        val usb = IntentFilter().apply {
            addAction(UsbManager.ACTION_USB_DEVICE_ATTACHED)
            addAction(UsbManager.ACTION_USB_DEVICE_DETACHED)
        }
        ContextCompat.registerReceiver(ctx, receiver, media, ContextCompat.RECEIVER_EXPORTED)
        val usbReceiver = object : BroadcastReceiver() {
            override fun onReceive(c: Context?, i: Intent?) { cb.value() }
        }
        ContextCompat.registerReceiver(ctx, usbReceiver, usb, ContextCompat.RECEIVER_EXPORTED)
        onDispose {
            runCatching { ctx.unregisterReceiver(receiver) }
            runCatching { ctx.unregisterReceiver(usbReceiver) }
        }
    }
}
