package org.offark.app.kit

import android.content.ContentResolver
import android.content.Context
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.provider.DocumentsContract
import android.provider.DocumentsContract.Document
import android.system.Os
import java.io.FileNotFoundException
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream

/**
 * Mi kit through the Storage Access Framework: the tree the user picked (USB drive, microSD or a
 * folder of the phone) with a persistable read+write grant. No storage permission.
 * [base] is "" when the picked folder is OffArk/ itself, "OffArk/" when it is its parent.
 * Writes go straight to the document ("rw" file descriptor, positioned at the resume offset).
 */
class SafKitStorage(
    private val ctx: Context,
    private val tree: Uri,
    private val base: String,
    override val name: String,
) : KitStorage {
    private val cr: ContentResolver get() = ctx.contentResolver
    private val rootId: String = DocumentsContract.getTreeDocumentId(tree)
    /** Relative path (to the tree, including [base]) -> document id. */
    private val ids = HashMap<String, String>()

    private fun docUri(id: String) = DocumentsContract.buildDocumentUriUsingTree(tree, id)

    private fun full(path: String): String {
        require(path.isNotBlank() && !path.startsWith("/") && '\\' !in path && path.split('/').none { it == ".." || it == "." || it.isEmpty() }) { "bad path $path" }
        return base + path
    }

    private data class Child(val id: String, val name: String, val mime: String, val size: Long, val mtime: Long)

    private fun children(parentId: String): List<Child> {
        val uri = DocumentsContract.buildChildDocumentsUriUsingTree(tree, parentId)
        val cols = arrayOf(Document.COLUMN_DOCUMENT_ID, Document.COLUMN_DISPLAY_NAME, Document.COLUMN_MIME_TYPE, Document.COLUMN_SIZE, Document.COLUMN_LAST_MODIFIED)
        return cr.query(uri, cols, null, null, null)?.use { c ->
            val out = ArrayList<Child>()
            while (c.moveToNext()) out += Child(c.getString(0), c.getString(1) ?: "", c.getString(2) ?: "", if (c.isNull(3)) 0 else c.getLong(3), if (c.isNull(4)) 0 else c.getLong(4))
            out
        } ?: throw FileNotFoundException("cannot list folder (drive removed?)")
    }

    /** Document id of [rel] (relative to the tree), or null. */
    @Synchronized
    private fun find(rel: String): String? {
        if (rel.isEmpty()) return rootId
        ids[rel]?.let { id -> if (exists(id)) return id else ids.remove(rel) }
        val parent = find(rel.substringBeforeLast('/', "")) ?: return null
        val leaf = rel.substringAfterLast('/')
        val id = children(parent).firstOrNull { it.name == leaf }?.id ?: return null
        ids[rel] = id
        return id
    }

    private fun exists(id: String): Boolean = runCatching {
        cr.query(docUri(id), arrayOf(Document.COLUMN_DOCUMENT_ID), null, null, null)?.use { it.moveToFirst() } == true
    }.getOrDefault(false)

    @Synchronized
    private fun mkdirs(rel: String): String {
        if (rel.isEmpty()) return rootId
        find(rel)?.let { return it }
        val parent = mkdirs(rel.substringBeforeLast('/', ""))
        val uri = DocumentsContract.createDocument(cr, docUri(parent), Document.MIME_TYPE_DIR, rel.substringAfterLast('/'))
            ?: throw IOException("cannot create folder $rel")
        return DocumentsContract.getDocumentId(uri).also { ids[rel] = it }
    }

    @Synchronized
    private fun createFile(rel: String): String {
        val parent = mkdirs(rel.substringBeforeLast('/', ""))
        val leaf = rel.substringAfterLast('/')
        val uri = DocumentsContract.createDocument(cr, docUri(parent), "application/octet-stream", leaf)
            ?: throw IOException("cannot create $rel")
        val id = DocumentsContract.getDocumentId(uri)
        val got = query(id)?.name
        if (got != null && got != leaf) {
            // Some providers add an extension or " (1)": put the exact name back.
            val renamed = runCatching { DocumentsContract.renameDocument(cr, uri, leaf) }.getOrNull()
            if (renamed == null || query(DocumentsContract.getDocumentId(renamed))?.name != leaf) {
                runCatching { DocumentsContract.deleteDocument(cr, renamed ?: uri) }
                throw IOException("the storage renamed $leaf to $got")
            }
            return DocumentsContract.getDocumentId(renamed).also { ids[rel] = it }
        }
        return id.also { ids[rel] = it }
    }

    private fun query(id: String): Child? = runCatching {
        cr.query(docUri(id), arrayOf(Document.COLUMN_DOCUMENT_ID, Document.COLUMN_DISPLAY_NAME, Document.COLUMN_MIME_TYPE, Document.COLUMN_SIZE, Document.COLUMN_LAST_MODIFIED), null, null, null)?.use { c ->
            if (c.moveToFirst()) Child(c.getString(0), c.getString(1) ?: "", c.getString(2) ?: "", if (c.isNull(3)) 0 else c.getLong(3), if (c.isNull(4)) 0 else c.getLong(4)) else null
        }
    }.getOrNull()

    override fun list(): List<KitStorage.Entry> {
        val start = find(base.trimEnd('/')) ?: return emptyList()
        val out = ArrayList<KitStorage.Entry>()
        fun walk(id: String, rel: String) {
            for (c in children(id)) {
                val r = if (rel.isEmpty()) c.name else "$rel/${c.name}"
                if (c.mime == Document.MIME_TYPE_DIR) walk(c.id, r)
                else {
                    synchronized(this) { ids[base + r] = c.id }
                    out += KitStorage.Entry(r, c.size, c.mtime)
                }
            }
        }
        walk(start, "")
        return out
    }

    override fun size(path: String): Long = find(full(path))?.let { query(it) }?.size ?: -1

    override fun openWrite(path: String, offset: Long): OutputStream {
        val rel = full(path)
        val id = find(rel) ?: if (offset == 0L) createFile(rel) else throw IOException("cannot resume $path: missing")
        val uri = docUri(id)
        val pfd = try { cr.openFileDescriptor(uri, "rw") } catch (e: Exception) { null }
        if (pfd != null) {
            val out = FileOutputStream(pfd.fileDescriptor)
            try {
                val ch = out.channel
                if (ch.size() > offset) ch.truncate(offset)
                if (ch.size() < offset) throw IOException("cannot resume $path at $offset: only ${ch.size()} bytes")
                ch.position(offset)
            } catch (e: IOException) { out.close(); pfd.close(); throw e }
            return object : OutputStream() {
                override fun write(b: Int) = out.write(b)
                override fun write(b: ByteArray, off: Int, len: Int) = out.write(b, off, len)
                override fun flush() = out.flush()
                override fun close() { try { out.fd.sync() } catch (_: Exception) {} finally { out.close(); pfd.close() } }
            }
        }
        // Providers without "rw" (not file-backed): truncate or append.
        if (offset == 0L) return cr.openOutputStream(uri, "wt") ?: throw IOException("cannot write $path")
        if (size(path) != offset) throw IOException("cannot resume $path at $offset")
        return cr.openOutputStream(uri, "wa") ?: throw IOException("cannot append to $path")
    }

    override fun openRead(path: String): InputStream {
        val id = find(full(path)) ?: throw FileNotFoundException(path)
        return cr.openInputStream(docUri(id)) ?: throw FileNotFoundException(path)
    }

    /** Read-only file descriptor (PackageManager reads APKs through /proc/self/fd/N). */
    fun openFd(path: String): ParcelFileDescriptor? = find(full(path))?.let { cr.openFileDescriptor(docUri(it), "r") }

    override fun rename(from: String, to: String) {
        val a = full(from); val b = full(to)
        require(a.substringBeforeLast('/', "") == b.substringBeforeLast('/', "")) { "rename only within a folder" }
        val id = find(a) ?: throw FileNotFoundException(from)
        find(b)?.let { old -> if (!DocumentsContract.deleteDocument(cr, docUri(old))) throw IOException("cannot replace $to") }
        synchronized(this) { ids.remove(b) }
        val newName = b.substringAfterLast('/')
        val renamed = DocumentsContract.renameDocument(cr, docUri(id), newName) ?: throw IOException("cannot rename $from")
        val newId = DocumentsContract.getDocumentId(renamed)
        if (query(newId)?.name != newName) throw IOException("the storage renamed $to differently")
        synchronized(this) { ids.remove(a); ids[b] = newId }
    }

    override fun delete(path: String): Boolean {
        val rel = full(path)
        val id = find(rel) ?: return false
        synchronized(this) { ids.remove(rel) }
        return runCatching { DocumentsContract.deleteDocument(cr, docUri(id)) }.getOrDefault(false)
    }

    /** statvfs of the volume, through a small hidden probe file at the top of the tree (deleted after). */
    override fun freeBytes(): Long = runCatching {
        val uri = DocumentsContract.createDocument(cr, docUri(rootId), "application/octet-stream", ".offark-space") ?: return@runCatching -1L
        try {
            cr.openFileDescriptor(uri, "r")?.use { pfd -> Os.fstatvfs(pfd.fileDescriptor).let { it.f_bavail * it.f_frsize } } ?: -1L
        } finally {
            runCatching { DocumentsContract.deleteDocument(cr, uri) }
        }
    }.getOrDefault(-1L)

    companion object {
        /**
         * Opens Mi kit in [tree]: the folder itself when it is called OffArk (or already has the
         * manifest), else its OffArk/ subfolder (created on the first write). No side effects.
         */
        fun open(ctx: Context, tree: Uri): SafKitStorage {
            val cr = ctx.contentResolver
            val rootId = DocumentsContract.getTreeDocumentId(tree)
            val rootUri = DocumentsContract.buildDocumentUriUsingTree(tree, rootId)
            val rootName = cr.query(rootUri, arrayOf(Document.COLUMN_DISPLAY_NAME), null, null, null)?.use {
                if (it.moveToFirst()) it.getString(0) else null
            } ?: throw FileNotFoundException("kit folder not reachable")
            val probe = SafKitStorage(ctx, tree, "", rootName)
            val isOffArk = rootName.equals("OffArk", ignoreCase = true) || probe.size(KitManifest.FILE_NAME) >= 0
            if (isOffArk) return probe
            // Created on the first write if it does not exist yet.
            val sub = probe.children(rootId).firstOrNull { it.mime == Document.MIME_TYPE_DIR && it.name.equals("OffArk", true) }
            val dirName = sub?.name ?: "OffArk"
            return SafKitStorage(ctx, tree, "$dirName/", "$rootName/$dirName")
        }
    }
}
