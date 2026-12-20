package org.offark.app.community

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/*
 * Community board over local Wi-Fi (F80, owner 20 dec 2026): a noticeboard with channels and kanban boards, as
 * configurable as possible (any number of boards, each with its own columns; templates to start from). The phone
 * that shares keeps everything; any browser on its Wi-Fi or hotspot reads and writes through CommunityWeb.
 * This file is the data and every change to it, as pure functions (CommunityOpsTest).
 */

@Serializable
data class CColumn(val id: String, val title: String)

@Serializable
data class CCard(
    val id: String,
    val column: String,
    val title: String,
    val text: String = "",
    /** Who takes care of it (free text). */
    val who: String = "",
    /** Free labels; each gets a colour from its name. */
    val labels: List<String> = emptyList(),
    /** yyyy-mm-dd or empty. */
    val due: String = "",
    val author: String = "",
    val created: Long = 0,
    val updated: Long = 0,
)

@Serializable
data class CBoard(val id: String, val title: String, val columns: List<CColumn>, val cards: List<CCard> = emptyList())

@Serializable
data class CReply(val id: String, val author: String, val text: String, val time: Long)

@Serializable
data class CPost(
    val id: String,
    val author: String,
    val text: String,
    val time: Long,
    val pinned: Boolean = false,
    val replies: List<CReply> = emptyList(),
)

@Serializable
data class CChannel(val id: String, val title: String, val posts: List<CPost> = emptyList())

@Serializable
data class CommunityData(
    val boards: List<CBoard> = emptyList(),
    val channels: List<CChannel> = emptyList(),
    /** Next id; ids are short and never reused. */
    val seq: Long = 1,
)

/** Starting columns of a new board; the titles come from the visitor's language (CommunityText). */
enum class CTemplate(val key: String, val columns: List<String>) {
    NEEDS("needs", listOf("col_need", "col_offer", "col_doing", "col_done")),
    GARDEN("garden", listOf("col_todo", "col_sown", "col_growing", "col_harvested")),
    PROJECT("project", listOf("col_todo", "col_doing", "col_done")),
    SKILLS("skills", listOf("col_can", "col_wanted", "col_matched")),
    MISSING("missing", listOf("col_searched", "col_seen", "col_found")),
    SHIFTS("shifts", listOf("col_uncovered", "col_covered", "col_done")),
    STOCK("stock", listOf("col_have", "col_low", "col_out")),
    BLANK("blank", listOf("col_todo", "col_done"));

    companion object { fun of(key: String?) = entries.firstOrNull { it.key == key } ?: BLANK }
}

object CommunityLimits {
    const val TITLE = 120
    const val TEXT = 3000
    const val NAME = 40
    const val LABELS = 6
    const val LABEL = 30
    const val BOARDS = 60
    const val CHANNELS = 60
    const val COLUMNS = 20
    const val CARDS = 1500
    const val POSTS = 2000
    const val REPLIES = 200
    /** The whole saved file; past it nothing new is accepted (old things can still be removed). */
    const val BYTES = 4 * 1024 * 1024
}

/** Every change, as a function of the data: null when it does not apply (unknown id, empty text, a limit reached). */
object CommunityOps {
    val json = Json { ignoreUnknownKeys = true; encodeDefaults = false }

    /** A copy to restore: null unless it is really a community file (not any JSON). */
    fun decodeCopy(text: String?): CommunityData? {
        if (text.isNullOrBlank() || text.length > CommunityLimits.BYTES * 2) return null
        val d = runCatching { json.decodeFromString(CommunityData.serializer(), text) }.getOrNull() ?: return null
        return d.takeIf { "\"boards\"" in text || "\"channels\"" in text || "\"seq\"" in text }
    }

    fun decode(text: String?): CommunityData = text?.let { runCatching { json.decodeFromString(CommunityData.serializer(), it) }.getOrNull() } ?: CommunityData()
    fun encode(d: CommunityData): String = json.encodeToString(CommunityData.serializer(), d)

    /** Text from a form: trimmed, control characters out (newlines kept when [multiline]), cut to [max]. */
    fun clean(s: String?, max: Int, multiline: Boolean = false): String =
        (s ?: "").replace("\r\n", "\n").filter { it >= ' ' || (multiline && it == '\n') }.trim().take(max)

    fun labels(s: String?): List<String> =
        (s ?: "").split(',').map { clean(it, CommunityLimits.LABEL) }.filter { it.isNotEmpty() }.distinct().take(CommunityLimits.LABELS)

    private fun CommunityData.next(): Pair<String, CommunityData> = seq.toString(36) to copy(seq = seq + 1)

    // ---------------------------------------------------------------- boards
    fun addBoard(d: CommunityData, title: String, columnTitles: List<String>): CommunityData? {
        val t = clean(title, CommunityLimits.TITLE)
        if (t.isEmpty() || d.boards.size >= CommunityLimits.BOARDS) return null
        var data = d
        val (id, d1) = data.next(); data = d1
        val cols = columnTitles.map { c -> val (cid, d2) = data.next(); data = d2; CColumn(cid, clean(c, CommunityLimits.TITLE)) }
        return data.copy(boards = data.boards + CBoard(id, t, cols))
    }

    private fun board(d: CommunityData, id: String, f: (CBoard) -> CBoard?): CommunityData? {
        val b = d.boards.firstOrNull { it.id == id } ?: return null
        val nb = f(b) ?: return null
        return d.copy(boards = d.boards.map { if (it.id == id) nb else it })
    }

    fun renameBoard(d: CommunityData, id: String, title: String): CommunityData? {
        val t = clean(title, CommunityLimits.TITLE).ifEmpty { return null }
        return board(d, id) { it.copy(title = t) }
    }

    fun deleteBoard(d: CommunityData, id: String): CommunityData? =
        if (d.boards.none { it.id == id }) null else d.copy(boards = d.boards.filter { it.id != id })

    fun moveBoard(d: CommunityData, id: String, up: Boolean): CommunityData? {
        val i = d.boards.indexOfFirst { it.id == id }
        val j = if (up) i - 1 else i + 1
        if (i < 0 || j !in d.boards.indices) return null
        return d.copy(boards = d.boards.toMutableList().apply { add(j, removeAt(i)) })
    }

    fun addColumn(d: CommunityData, board: String, title: String): CommunityData? {
        val t = clean(title, CommunityLimits.TITLE).ifEmpty { return null }
        val b = d.boards.firstOrNull { it.id == board } ?: return null
        if (b.columns.size >= CommunityLimits.COLUMNS) return null
        val (id, d1) = d.next()
        return board(d1, board) { it.copy(columns = it.columns + CColumn(id, t)) }
    }

    fun renameColumn(d: CommunityData, board: String, column: String, title: String): CommunityData? {
        val t = clean(title, CommunityLimits.TITLE).ifEmpty { return null }
        return board(d, board) { b -> if (b.columns.none { it.id == column }) null else b.copy(columns = b.columns.map { if (it.id == column) it.copy(title = t) else it }) }
    }

    fun moveColumn(d: CommunityData, board: String, column: String, left: Boolean): CommunityData? = board(d, board) { b ->
        val i = b.columns.indexOfFirst { it.id == column }
        val j = if (left) i - 1 else i + 1
        if (i < 0 || j !in b.columns.indices) null else b.copy(columns = b.columns.toMutableList().apply { add(j, removeAt(i)) })
    }

    /** Removing a column keeps its cards: they go to the first remaining column. The last column stays. */
    fun deleteColumn(d: CommunityData, board: String, column: String): CommunityData? = board(d, board) { b ->
        if (b.columns.size <= 1 || b.columns.none { it.id == column }) return@board null
        val rest = b.columns.filter { it.id != column }
        b.copy(columns = rest, cards = b.cards.map { if (it.column == column) it.copy(column = rest.first().id) else it })
    }

    // ---------------------------------------------------------------- cards
    fun addCard(d: CommunityData, board: String, column: String, title: String, text: String, who: String, labels: String, due: String, author: String, now: Long): CommunityData? {
        val t = clean(title, CommunityLimits.TITLE).ifEmpty { return null }
        val b = d.boards.firstOrNull { it.id == board } ?: return null
        if (b.columns.none { it.id == column } || b.cards.size >= CommunityLimits.CARDS) return null
        val (id, d1) = d.next()
        val card = CCard(id, column, t, clean(text, CommunityLimits.TEXT, true), clean(who, CommunityLimits.NAME), labels(labels), date(due), clean(author, CommunityLimits.NAME), now, now)
        return board(d1, board) { it.copy(cards = it.cards + card) }
    }

    fun editCard(d: CommunityData, board: String, card: String, title: String, text: String, who: String, labels: String, due: String, column: String?, now: Long): CommunityData? {
        val t = clean(title, CommunityLimits.TITLE).ifEmpty { return null }
        return board(d, board) { b ->
            val c = b.cards.firstOrNull { it.id == card } ?: return@board null
            val col = column?.takeIf { id -> b.columns.any { it.id == id } } ?: c.column
            val nc = c.copy(title = t, text = clean(text, CommunityLimits.TEXT, true), who = clean(who, CommunityLimits.NAME), labels = labels(labels), due = date(due), column = col, updated = now)
            b.copy(cards = b.cards.map { if (it.id == card) nc else it })
        }
    }

    fun moveCard(d: CommunityData, board: String, card: String, column: String, now: Long): CommunityData? = board(d, board) { b ->
        val c = b.cards.firstOrNull { it.id == card } ?: return@board null
        if (b.columns.none { it.id == column } || c.column == column) return@board null
        // To the end of its new column.
        b.copy(cards = b.cards.filter { it.id != card } + c.copy(column = column, updated = now))
    }

    fun deleteCard(d: CommunityData, board: String, card: String): CommunityData? = board(d, board) { b ->
        if (b.cards.none { it.id == card }) null else b.copy(cards = b.cards.filter { it.id != card })
    }

    /** yyyy-mm-dd from a date field, or empty. */
    fun date(s: String?): String = s?.trim()?.takeIf { Regex("""\d{4}-\d{2}-\d{2}""").matches(it) } ?: ""

    // ---------------------------------------------------------------- noticeboard
    fun addChannel(d: CommunityData, title: String): CommunityData? {
        val t = clean(title, CommunityLimits.TITLE).ifEmpty { return null }
        if (d.channels.size >= CommunityLimits.CHANNELS) return null
        val (id, d1) = d.next()
        return d1.copy(channels = d1.channels + CChannel(id, t))
    }

    private fun channel(d: CommunityData, id: String, f: (CChannel) -> CChannel?): CommunityData? {
        val c = d.channels.firstOrNull { it.id == id } ?: return null
        val nc = f(c) ?: return null
        return d.copy(channels = d.channels.map { if (it.id == id) nc else it })
    }

    fun renameChannel(d: CommunityData, id: String, title: String): CommunityData? {
        val t = clean(title, CommunityLimits.TITLE).ifEmpty { return null }
        return channel(d, id) { it.copy(title = t) }
    }

    fun deleteChannel(d: CommunityData, id: String): CommunityData? =
        if (d.channels.none { it.id == id }) null else d.copy(channels = d.channels.filter { it.id != id })

    fun moveChannel(d: CommunityData, id: String, up: Boolean): CommunityData? {
        val i = d.channels.indexOfFirst { it.id == id }
        val j = if (up) i - 1 else i + 1
        if (i < 0 || j !in d.channels.indices) return null
        return d.copy(channels = d.channels.toMutableList().apply { add(j, removeAt(i)) })
    }

    fun addPost(d: CommunityData, channel: String, text: String, author: String, now: Long): CommunityData? {
        val t = clean(text, CommunityLimits.TEXT, true).ifEmpty { return null }
        val c = d.channels.firstOrNull { it.id == channel } ?: return null
        if (c.posts.size >= CommunityLimits.POSTS) return null
        val (id, d1) = d.next()
        return channel(d1, channel) { it.copy(posts = it.posts + CPost(id, clean(author, CommunityLimits.NAME), t, now)) }
    }

    fun reply(d: CommunityData, channel: String, post: String, text: String, author: String, now: Long): CommunityData? {
        val t = clean(text, CommunityLimits.TEXT, true).ifEmpty { return null }
        val (id, d1) = d.next()
        return channel(d1, channel) { c ->
            val p = c.posts.firstOrNull { it.id == post } ?: return@channel null
            if (p.replies.size >= CommunityLimits.REPLIES) return@channel null
            c.copy(posts = c.posts.map { if (it.id == post) it.copy(replies = it.replies + CReply(id, clean(author, CommunityLimits.NAME), t, now)) else it })
        }
    }

    fun pin(d: CommunityData, channel: String, post: String): CommunityData? = channel(d, channel) { c ->
        if (c.posts.none { it.id == post }) null else c.copy(posts = c.posts.map { if (it.id == post) it.copy(pinned = !it.pinned) else it })
    }

    fun deletePost(d: CommunityData, channel: String, post: String, reply: String?): CommunityData? = channel(d, channel) { c ->
        val p = c.posts.firstOrNull { it.id == post } ?: return@channel null
        if (reply == null) c.copy(posts = c.posts.filter { it.id != post })
        else if (p.replies.none { it.id == reply }) null
        else c.copy(posts = c.posts.map { if (it.id == post) it.copy(replies = it.replies.filter { r -> r.id != reply }) else it })
    }
}
