package org.offark.app.messages

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import org.offark.app.mesh.Board
import org.offark.app.mesh.BoardBox
import org.offark.app.mesh.BoardCategory
import org.offark.app.mesh.BoardNotice
import org.offark.app.mesh.BoardPrecision
import org.offark.app.mesh.Envelope
import org.offark.app.mesh.HeldNotice
import org.offark.app.mesh.MeshDay
import org.offark.app.mesh.MeshPlatform
import org.offark.app.mesh.MeshState
import org.offark.app.platform.nowMillis

/*
 * The Tablón (F11) as the app sees it: the notices held in the Messages document ([Messages.board],
 * so "Borrar mis datos" wipes them and the mesh service picks them up like messages), decoded for the
 * screens, plus writing, deleting and hiding. The mesh side (policy, verification) is mesh/Board.kt.
 */
object Tablon {
    /** A notice ready for the screens. [mine] = I wrote it. */
    class Entry(val item: BoardItem, val notice: BoardNotice, val env: Envelope) {
        val mine: Boolean get() = item.own
        val expiresMillis: Long get() = MeshDay.startMillis(notice.expiryDay + 1) - 1
    }

    private val cache = HashMap<String, Entry?>()

    private fun decode(b: BoardItem): Entry? = cache.getOrPut(b.id) {
        runCatching {
            val env = Envelope.decode(hexToBytes(b.env)!!)
            // Verified when it arrived (or written by me): no need to redo the signature on every draw.
            Entry(b, Board.parse(env, verify = false), env)
        }.getOrNull()
    }

    /** Live notices (not deletions, not expired, not hidden), newest first. */
    fun entries(now: Long = nowMillis()): List<Entry> {
        val today = MeshDay.of(now)
        val hidden = Messages.boardHidden.toSet()
        if (cache.size > 2 * Messages.board.size + 50) cache.keys.retainAll(Messages.board.mapTo(HashSet()) { it.id })
        return Messages.board.mapNotNull { decode(it) }
            .filter { !it.notice.isDeletion && !it.env.isExpired(today) && (it.mine || it.notice.authorHex !in hidden) }
            .sortedWith(compareByDescending<Entry> { it.notice.timestamp })
    }

    fun entry(id: String): Entry? = Messages.board.firstOrNull { it.id == id }?.let { decode(it) }

    /** My notices created today (the board accepts [Board.PER_AUTHOR_PER_DAY] per author and day). */
    fun postedToday(now: Long = nowMillis()): Int {
        val today = MeshDay.of(now)
        return Messages.board.filter { it.own }.mapNotNull { decode(it) }.count { !it.notice.isDeletion && it.notice.createdDay == today }
    }

    val canPost: Boolean get() = postedToday() < Board.PER_AUTHOR_PER_DAY

    fun isContact(n: BoardNotice): Contact? = Messages.contact(n.authorHex)

    /** Publishes a notice: signs it and makes its proof of work (off the main thread, < 1 s). */
    suspend fun post(
        category: BoardCategory, text: String, ttlDays: Int,
        lat: Double?, lon: Double?, precision: BoardPrecision, point: SharedPoint? = null,
        urgent: Boolean = false,
    ): Entry? {
        val me = Messages.identity ?: return null
        if (!canPost) return null
        val now = nowMillis()
        val env = withContext(Dispatchers.Default) {
            Board.create(me, category, text.trim().take(Board.MAX_TEXT_CHARS), now, ttlDays.coerceIn(1, Board.MAX_TTL_DAYS), lat, lon, precision, point = point, urgent = urgent)
        }
        val item = BoardItem(env.id.toHex(), env.encode().toHex(), now, own = true)
        Messages.mutateAndSave { Messages.board.add(0, item) }
        MeshState.engine?.reload()
        return decode(item)
    }

    /**
     * "Sigue vigente": publishes my notice again (same text, place and point) with a fresh life of
     * [BoardCategory.defaultTtlDays] and deletes the old one, so it moves up and lasts longer.
     */
    suspend fun renew(id: String): Entry? = withContext(NonCancellable) {
        val e = entry(id) ?: return@withContext null
        if (!e.mine || !canPost) return@withContext null
        val n = e.notice
        val precision = when {
            n.lat == null || n.lon == null -> BoardPrecision.NONE
            n.decimals >= 5 -> BoardPrecision.EXACT
            else -> BoardPrecision.APPROX
        }
        val fresh = post(n.category, n.text, n.category.defaultTtlDays, n.lat, n.lon, precision, n.point, n.urgent) ?: return@withContext null
        deleteNow(id)
        fresh
    }

    /** Notices whose text contains every word of [query] (no case, no accents): to find a name. */
    fun search(query: String, list: List<Entry> = entries()): List<Entry> {
        val words = fold(query).split(' ').filter { it.isNotBlank() }
        if (words.isEmpty()) return list
        return list.filter { e -> val t = fold(e.notice.text + " " + (e.notice.point?.name ?: "")); words.all { it in t } }
    }

    internal fun fold(s: String): String = buildString {
        for (ch in s.lowercase()) append(
            when (ch) {
                'á', 'à', 'â', 'ä', 'ã' -> 'a'; 'é', 'è', 'ê', 'ë' -> 'e'; 'í', 'ì', 'î', 'ï' -> 'i'
                'ó', 'ò', 'ô', 'ö', 'õ' -> 'o'; 'ú', 'ù', 'û', 'ü' -> 'u'; 'ñ' -> 'n'; 'ç' -> 'c'
                else -> if (ch.isLetterOrDigit()) ch else ' '
            },
        )
    }

    /**
     * Deletes one of my notices everywhere: a signed deletion ("lápida") travels like a notice and every
     * phone that holds the notice drops it. Lives as long as the notice would have.
     */
    suspend fun delete(id: String) = withContext(NonCancellable) { deleteNow(id) }

    /** Runs to the end even if the screen that asked goes away during the proof of work (~1–10 s). */
    private suspend fun deleteNow(id: String) {
        val e = entry(id) ?: return
        if (!e.mine) return
        val me = Messages.identity ?: return
        val now = nowMillis()
        val left = (e.notice.expiryDay - MeshDay.of(now)).coerceIn(1, Board.MAX_TTL_DAYS)
        val env = withContext(Dispatchers.Default) {
            Board.create(me, e.notice.category, "", now, left, precision = BoardPrecision.NONE, deletes = e.notice.id)
        }
        val tomb = BoardItem(env.id.toHex(), env.encode().toHex(), now, own = true)
        Messages.mutateAndSave {
            Messages.board.removeAll { it.id == id }
            Messages.board.add(0, tomb)
        }
        MeshState.engine?.reload()
    }

    /** "Ocultar a este autor": not shown and not carried any more by this phone. */
    suspend fun hide(author: String) {
        Messages.mutateAndSave {
            if (author !in Messages.boardHidden) Messages.boardHidden.add(author)
            Messages.board.removeAll { b -> !b.own && decode(b)?.notice?.authorHex == author }
        }
        MeshState.engine?.reload()
    }

    suspend fun unhideAll() {
        Messages.mutateAndSave { Messages.boardHidden.clear() }
        MeshState.engine?.reload()
    }

    // ------------------------------------------------------------------ mesh bridge

    /** Loads the stored notices into a box for the mesh (MessagesMesh.open). */
    internal fun boxFromStore(now: Long): BoardBox {
        val box = BoardBox(hiddenAuthors = Messages.boardHidden.toSet())
        for (b in Messages.board) {
            val e = decode(b) ?: continue
            box.restore(HeldNotice(e.env, e.notice, b.receivedAt, b.own))
        }
        box.purgeExpired(MeshDay.of(now))
        return box
    }

    /**
     * Notices after a mesh commit: what the box holds now, minus what the app removed since the snapshot
     * ([base] = ids then), plus what the app added; then deletions and hidden authors are applied again.
     */
    internal fun merged(box: BoardBox, base: Set<String>): List<BoardItem> {
        val current = Messages.board.associateBy { it.id }
        val fromBox = box.held.map { h -> h.id.toHex().let { id -> current[id] ?: BoardItem(id, h.env.encode().toHex(), h.receivedAt, h.own) } }
            .filter { it.id !in base || it.id in current }
        val ids = fromBox.mapTo(HashSet()) { it.id }
        val added = Messages.board.filter { it.id !in base && it.id !in ids }
        return normalize(fromBox + added, Messages.boardHidden.toSet())
    }

    /** Drops notices deleted by their author and notices of hidden authors (mine always stay). */
    fun normalize(items: List<BoardItem>, hidden: Set<String>): List<BoardItem> {
        val decoded = items.mapNotNull { b -> decode(b)?.let { b to it } }
        val deleted = decoded.mapNotNull { (_, e) -> e.notice.deletes?.let { it.toHex() to e.notice.authorHex } }.toSet()
        return decoded.filter { (b, e) -> (b.own || e.notice.authorHex !in hidden) && (e.notice.idHex to e.notice.authorHex) !in deleted }
            .sortedByDescending { it.first.receivedAt }.map { it.first }
    }

    /** Whether the mesh can spread a notice right now (else it waits on this phone). */
    val meshOn: Boolean get() = org.offark.app.mesh.MeshPrefs.enabled && MeshPlatform.supported
}
