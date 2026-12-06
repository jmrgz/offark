package org.offark.app.zim

/*
 * Split ZIM files (F44): big libraries are sometimes published (or copied to FAT32 drives, 4 GB limit) in
 * pieces "name.zimaa", "name.zimab", … that are simply the bytes of "name.zim" cut in order (openZIM
 * convention). We read them as one file: the pieces are found together, named after the whole file
 * ("name.zim", so the full-text index sits beside them as "name.zim.offark-idx") and read through
 * [ZimSplitSource].
 */
object ZimSplit {
    private val part = Regex("^(.+\\.zim)([a-z])([a-z])$", RegexOption.IGNORE_CASE)

    /** "wiki.zimaa" -> "wiki.zim"; null if [name] is not a piece. */
    fun baseOf(name: String): String? = part.find(name)?.groupValues?.get(1)

    private fun order(name: String): Int {
        val m = part.find(name) ?: return -1
        val a = m.groupValues[2].lowercase()[0] - 'a'
        val b = m.groupValues[3].lowercase()[0] - 'a'
        return a * 26 + b
    }

    /** A whole file made of pieces: its name ("wiki.zim"), the piece names in order and the total size. */
    class Group(val name: String, val parts: List<String>, val size: Long)

    /**
     * Groups the pieces among [files] (name, size). Only runs that start at "aa" and have no gap are kept
     * (the first missing piece ends the run: later ones cannot be read anyway).
     */
    fun group(files: List<Pair<String, Long>>): List<Group> {
        val byBase = LinkedHashMap<String, MutableList<Pair<String, Long>>>()
        for (f in files) { val b = baseOf(f.first) ?: continue; byBase.getOrPut(b) { ArrayList() } += f }
        val out = ArrayList<Group>()
        for ((base, ps) in byBase) {
            val sorted = ps.sortedBy { order(it.first) }
            val run = ArrayList<Pair<String, Long>>()
            for ((i, p) in sorted.withIndex()) { if (order(p.first) != i) break; run += p }
            if (run.isNotEmpty()) out += Group(base, run.map { it.first }, run.sumOf { it.second })
        }
        return out
    }
}

/** The pieces of a split ZIM read as one file. Takes ownership of [parts] (closed together). */
class ZimSplitSource(private val parts: List<ZimSource>) : ZimSource {
    /** Start offset of each piece, plus the total size at the end. */
    private val starts = LongArray(parts.size + 1).also { s -> for (i in parts.indices) s[i + 1] = s[i] + parts[i].size }
    override val size: Long = starts[parts.size]

    override fun readAt(pos: Long, buf: ByteArray, off: Int, len: Int): Int {
        if (pos < 0 || pos >= size) return -1
        if (len <= 0) return 0
        // The piece holding [pos] (binary search over the start offsets).
        var lo = 0
        var hi = parts.size - 1
        while (lo < hi) { val m = (lo + hi + 1) ushr 1; if (starts[m] <= pos) lo = m else hi = m - 1 }
        var i = lo
        var p = pos
        var done = 0
        // A read across the end of a piece continues in the next one.
        while (done < len && i < parts.size) {
            val local = p - starts[i]
            val avail = parts[i].size - local
            if (avail <= 0) { i++; continue }
            val n = parts[i].readAt(local, buf, off + done, minOf((len - done).toLong(), avail).toInt())
            if (n <= 0) break
            done += n
            p += n
        }
        return if (done == 0) -1 else done
    }

    override fun close() { parts.forEach { runCatching { it.close() } } }
}
