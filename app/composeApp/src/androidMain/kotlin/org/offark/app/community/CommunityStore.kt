package org.offark.app.community

import org.offark.app.platform.AndroidPlatform
import org.offark.app.platform.KeyValueStore
import java.io.File
import java.security.SecureRandom

/**
 * The community's data on the sharing phone (F80): one JSON file in the app's private storage, written whole to a
 * temporary file and then renamed (a cut never leaves half a file), with the previous version kept as ".bak".
 * Thread-safe: the share server answers several browsers at once.
 */
object CommunityStore : CommunityRepo {
    private const val KEY_ADMIN = "community.adminKey"
    private const val WRITES_PER_MINUTE = 30
    private val lock = Any()
    private var cached: CommunityData? = null
    private val writes = HashMap<String, ArrayDeque<Long>>()

    private val dir: File get() = File(AndroidPlatform.appContext.filesDir, "community").apply { mkdirs() }
    private val file: File get() = File(dir, "data.json")

    override val data: CommunityData
        get() = synchronized(lock) { cached ?: load().also { cached = it } }

    private fun load(): CommunityData {
        val main = runCatching { file.readText() }.getOrNull()
        val d = CommunityOps.decode(main)
        if (main != null && d == CommunityData()) {
            // Unreadable: try the previous version.
            return CommunityOps.decode(runCatching { File(dir, "data.json.bak").readText() }.getOrNull())
        }
        return d
    }

    override fun update(change: (CommunityData) -> CommunityData?): CommunityUpdate = synchronized(lock) {
        val old = data
        val new = change(old) ?: return CommunityUpdate.NO_CHANGE
        val text = CommunityOps.encode(new)
        if (text.length > CommunityLimits.BYTES && text.length > CommunityOps.encode(old).length) return CommunityUpdate.FULL
        val ok = runCatching {
            val tmp = File(dir, "data.json.tmp")
            tmp.writeText(text)
            if (file.exists()) file.copyTo(File(dir, "data.json.bak"), overwrite = true)
            if (!tmp.renameTo(file)) { file.delete(); check(tmp.renameTo(file)) }
        }.isSuccess
        if (!ok) return CommunityUpdate.NO_CHANGE
        cached = new
        BoardsSdCopy.schedule()
        CommunityUpdate.DONE
    }

    override fun allowWrite(remote: String, now: Long): Boolean = synchronized(lock) {
        val q = writes.getOrPut(remote) { ArrayDeque() }
        while (q.isNotEmpty() && now - q.first() > 60_000) q.removeFirst()
        if (q.size >= WRITES_PER_MINUTE) return false
        q.addLast(now)
        if (writes.size > 500) writes.keys.toList().take(250).forEach { writes.remove(it) }
        true
    }

    /** Six digits, made once and kept: shown on the sharing phone, typed in a browser to administer. */
    fun adminKey(): String = synchronized(lock) {
        KeyValueStore.get(KEY_ADMIN)?.takeIf { it.length == 6 } ?: (100000 + SecureRandom().nextInt(900000)).toString().also { KeyValueStore.put(KEY_ADMIN, it) }
    }

    /** A new key (the old one stops working: whoever had it must type the new one). */
    fun newAdminKey(): String = synchronized(lock) { KeyValueStore.put(KEY_ADMIN, null); adminKey() }

    /** Replaces everything with a restored copy (the current data stays as ".bak"). */
    fun replace(d: CommunityData): Boolean = update { d } == CommunityUpdate.DONE

    fun counts(): Pair<Int, Int> = data.let { it.channels.size to it.boards.size }
}
