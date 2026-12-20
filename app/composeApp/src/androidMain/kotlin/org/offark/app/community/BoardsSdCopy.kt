package org.offark.app.community

import org.offark.app.kit.SafKitStorage
import org.offark.app.platform.AndroidPlatform
import org.offark.app.platform.KeyValueStore
import org.offark.app.platform.UsbDrive
import java.util.concurrent.Executors
import java.util.concurrent.ScheduledFuture
import java.util.concurrent.TimeUnit

/**
 * F80: an automatic copy of the boards in the OffArk/ folder of the microSD card or USB drive chosen in Packs, so
 * another phone can take over (same card) or nothing is lost if this phone breaks. A hidden file, written a few
 * seconds after the last change: it is not listed in Packs, «Quitar» never touches it, and the pack index ignores it.
 */
object BoardsSdCopy {
    const val FILE = ".tableros-copia.json"
    private const val KEY_AT = "community.sdCopyAt"
    private const val DELAY_S = 15L
    private val exec = Executors.newSingleThreadScheduledExecutor { r -> Thread(r, "boards-sd").apply { isDaemon = true } }
    private var pending: ScheduledFuture<*>? = null

    private fun storage(): SafKitStorage? {
        val ctx = AndroidPlatform.appContext
        val tree = UsbDrive.kitTree() ?: return null
        val perm = ctx.contentResolver.persistedUriPermissions.firstOrNull { it.uri == tree } ?: return null
        if (!perm.isWritePermission) return null
        return runCatching { SafKitStorage.open(ctx, tree) }.getOrNull()
    }

    /** After every change: one write once things calm down (a busy board does not hammer the card). */
    @Synchronized
    fun schedule() {
        pending?.cancel(false)
        pending = exec.schedule({ copyNow() }, DELAY_S, TimeUnit.SECONDS)
    }

    /** Writes the copy now; false when there is no card or it cannot be written. Call off the main thread. */
    fun copyNow(): Boolean {
        val kit = storage() ?: return false
        val text = CommunityOps.encode(CommunityStore.data)
        val ok = runCatching { kit.writeText(FILE, text) }.isSuccess
        if (ok) KeyValueStore.put(KEY_AT, System.currentTimeMillis().toString())
        return ok
    }

    /** (card chosen and writable, time of the last copy on it or 0 if none). Call off the main thread. */
    fun info(): Pair<Boolean, Long> {
        val kit = storage() ?: return false to 0L
        if (kit.size(FILE) < 0) return true to 0L
        return true to (KeyValueStore.get(KEY_AT)?.toLongOrNull() ?: 1L)
    }

    /** Replaces the boards with the copy on the card; false if there is none or it is not a boards copy. */
    fun restore(): Boolean {
        val text = runCatching { storage()?.readText(FILE) }.getOrNull() ?: return false
        val d = CommunityOps.decodeCopy(text) ?: return false
        return CommunityStore.replace(d)
    }
}
