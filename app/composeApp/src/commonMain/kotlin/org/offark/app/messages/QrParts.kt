package org.offark.app.messages

import kotlinx.serialization.Serializable

/*
 * F6b: messages longer than one QR code, shown as N numbered QR codes ("1/N" … "N/N").
 * docs/DISENO_MESH.md §15. OffArk-only: Sideband reads single `lxm://` QR codes, not these parts.
 *
 * What is split is the finished paper message (already encrypted to the recipient and signed), so
 * the parts reveal nothing more than the single `lxm://` QR would. A message that fits one QR
 * (≤ Lxmf.PAPER_MAX bytes) is never split: it stays exactly the standard `lxm://` link.
 *
 * One part, version 1:
 *
 *   "lxmpart://" + base64url-without-padding(
 *       version (1 byte, = 1)
 *       message id (8 bytes) = SHA-256(whole paper message)[0:8]; also the checksum of the whole
 *       index (1 byte, 0-based)
 *       total (1 byte, 2..MAX_PARTS)
 *       data (the index-th slice of the paper message; all slices the same size but the last)
 *   )
 *
 * With PART_BYTES = 720 each link is ≤ 985 characters (v25-M holds 997), so every part fits a version-25 QR at
 * medium error correction (what QrBox prefers): easier to photograph than one huge dense QR.
 */
object QrParts {
    const val SCHEME = "lxmpart"
    const val VERSION = 1
    /** Most QR codes for one message (more is impractical to photograph one by one). */
    const val MAX_PARTS = 10
    /** Bytes of the message in each part (the part adds an 11-byte header). */
    const val PART_BYTES = 720
    /** Largest paper message that can travel in parts. */
    const val MAX_BYTES = MAX_PARTS * PART_BYTES
    const val ID_LEN = 8
    const val HEADER = 1 + ID_LEN + 2

    class Part(val id: ByteArray, val index: Int, val total: Int, val data: ByteArray) {
        val idHex: String get() = id.toHex()
    }

    sealed interface Parsed {
        class Ok(val part: Part) : Parsed
        /** Made by a newer OffArk with a format this one does not know. */
        data object NewerVersion : Parsed
        data object Damaged : Parsed
    }

    /** Number of QR codes for a paper message of [size] bytes (1 = the standard single `lxm://`). */
    fun count(size: Int): Int = if (size <= Lxmf.PAPER_MAX) 1 else (size + PART_BYTES - 1) / PART_BYTES

    /** Whether a paper message of [size] bytes can be shown as QR code(s). */
    fun fits(size: Int): Boolean = size <= MAX_BYTES

    fun idOf(paper: ByteArray): ByteArray = LxCrypto.sha256(paper).copyOf(ID_LEN)

    /**
     * The links to show as QR codes: one `lxm://` (unchanged, Sideband-compatible) if the message
     * fits, otherwise [count] `lxmpart://` links in order. Throws IllegalArgumentException above [MAX_BYTES].
     */
    fun links(paper: ByteArray): List<String> {
        if (paper.size <= Lxmf.PAPER_MAX) return listOf(Lxmf.toUri(paper))
        require(paper.size <= MAX_BYTES) { "too big for $MAX_PARTS QR codes" }
        val n = count(paper.size)
        val chunk = (paper.size + n - 1) / n // even slices: no tiny last part
        val id = idOf(paper)
        return (0 until n).map { i ->
            encode(Part(id, i, n, paper.copyOfRange(i * chunk, minOf((i + 1) * chunk, paper.size))))
        }
    }

    /** Same as [links] from a stored `lxm://` link (sent or carried item). */
    fun linksForUri(uri: String): List<String> = Lxmf.parseUri(uri)?.takeIf { fits(it.size) }?.let(::links) ?: listOf(uri)

    fun encode(p: Part): String {
        require(p.id.size == ID_LEN && p.total in 2..MAX_PARTS && p.index in 0 until p.total && p.data.isNotEmpty())
        val bytes = byteArrayOf(VERSION.toByte()) + p.id + byteArrayOf(p.index.toByte(), p.total.toByte()) + p.data
        return "$SCHEME://" + B64.encode(bytes, url = true, pad = false)
    }

    /** True if [text] looks like a part link (whatever its version). */
    fun isPart(text: String): Boolean = text.trim().startsWith("$SCHEME://", ignoreCase = true)

    /** Reads a part link; null if [text] is not one. Tolerates whitespace and stray slashes, like `lxm://`. */
    fun parse(text: String): Parsed? {
        if (!isPart(text)) return null
        val body = text.trim().substring(SCHEME.length + 3).replace("/", "").filterNot { it.isWhitespace() }
        val b = B64.decode(body) ?: return Parsed.Damaged
        if (b.isEmpty()) return Parsed.Damaged
        val version = b[0].toInt() and 0xff
        if (version != VERSION) return if (version > VERSION) Parsed.NewerVersion else Parsed.Damaged
        if (b.size <= HEADER) return Parsed.Damaged
        val index = b[1 + ID_LEN].toInt() and 0xff
        val total = b[2 + ID_LEN].toInt() and 0xff
        val data = b.copyOfRange(HEADER, b.size)
        if (total !in 2..MAX_PARTS || index >= total || data.size > MAX_BYTES) return Parsed.Damaged
        return Parsed.Ok(Part(b.copyOfRange(1, 1 + ID_LEN), index, total, data))
    }

    /** Joins the slices 0..total-1 and checks the message id (checksum); null if missing or wrong. */
    fun join(id: ByteArray, total: Int, slices: Map<Int, ByteArray>): ByteArray? {
        if ((0 until total).any { it !in slices }) return null
        val out = ArrayList<Byte>(slices.values.sumOf { it.size })
        for (i in 0 until total) slices.getValue(i).forEach { out += it }
        val paper = out.toByteArray()
        return paper.takeIf { idOf(it).contentEquals(id) }
    }
}

/** Parts of a long message received so far (kept in the Messages store until complete). */
@Serializable
data class PartialItem(
    /** Message id (hex, 8 bytes). */
    val id: String,
    val total: Int,
    /** index (0-based) -> slice, base64. */
    val parts: Map<Int, String>,
    val firstAt: Long,
    val lastAt: Long,
) {
    val got: Int get() = parts.size
    /** Missing parts, numbered from 1 as shown on the sender's screen. */
    val missing: List<Int> get() = (0 until total).filter { it !in parts }.map { it + 1 }
}

/**
 * The collection of incomplete long messages: add parts in any order, ignore repeats, keep a bounded
 * number of messages for a bounded time. Pure (no storage), so it can be tested; Messages persists the list.
 */
object PartsCollector {
    /** At most this many long messages half-received at once (the least recently touched go first). */
    const val MAX_PARTIALS = 5
    /** A half-received message is forgotten this long after its last part arrived. */
    const val MAX_AGE_MS = 7L * 24 * 3600 * 1000

    sealed interface Result {
        /**
         * Part stored (or already had it: [duplicate]). [other] = another long message that was being
         * received when this part (of a different message) arrived; it is kept, not mixed.
         */
        data class Progress(val item: PartialItem, val duplicate: Boolean, val other: PartialItem?) : Result
        /** All parts arrived and the checksum matches. The partial is removed. */
        class Complete(val paper: ByteArray) : Result
        /** All parts arrived but they do not add up (checksum): the message's parts are dropped. */
        data object Mismatch : Result
        /** Same message id but a different number of parts: ignored. */
        data object Inconsistent : Result
    }

    fun add(list: MutableList<PartialItem>, part: QrParts.Part, now: Long): Result {
        purge(list, now)
        val id = part.idHex
        val i = list.indexOfFirst { it.id == id }
        val current = list.maxByOrNull { it.lastAt }?.takeIf { it.id != id }
        if (i >= 0) {
            val p = list[i]
            if (p.total != part.total) return Result.Inconsistent
            val known = p.parts[part.index]
            if (known != null) {
                // Same slice again. A different slice with the same index cannot be right: ignore it too.
                list[i] = p.copy(lastAt = now)
                return Result.Progress(list[i], duplicate = true, other = current)
            }
        }
        val p = (if (i >= 0) list[i] else PartialItem(id, part.total, emptyMap(), now, now))
        val updated = p.copy(parts = p.parts + (part.index to B64.encode(part.data)), lastAt = now)
        if (updated.got == updated.total) {
            if (i >= 0) list.removeAt(i)
            val slices = updated.parts.mapValues { B64.decode(it.value) ?: ByteArray(0) }
            val paper = QrParts.join(part.id, part.total, slices) ?: return Result.Mismatch
            return Result.Complete(paper)
        }
        if (i >= 0) list[i] = updated else list.add(updated)
        purge(list, now)
        return Result.Progress(updated, duplicate = false, other = current?.takeIf { c -> list.any { it.id == c.id } })
    }

    /** Drops old partials and keeps at most [MAX_PARTIALS] (the most recently touched). True if any went. */
    fun purge(list: MutableList<PartialItem>, now: Long): Boolean {
        val before = list.size
        list.removeAll { it.lastAt + MAX_AGE_MS < now }
        if (list.size > MAX_PARTIALS) {
            val keep = list.sortedByDescending { it.lastAt }.take(MAX_PARTIALS).mapTo(HashSet()) { it.id }
            list.removeAll { it.id !in keep }
        }
        return list.size != before
    }
}
