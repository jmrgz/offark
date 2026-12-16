package org.offark.app.zim

import kotlin.random.Random

/*
 * Moving around a library without knowing what to search for (tester feedback, 16 dec 2026): its topics
 * (portals or categories), the list of every title from A to Z and a random article. Works on any ZIM
 * file; nothing is read until it is shown.
 */

class ZimTopic(val title: String, val path: String)

/** Every title of a library in order, read one by one as the list scrolls (Wikipedia has millions). */
class ZimAz(private val zim: ZimFile, private val index: ZimTitleIndex, private val cache: ZimTitleCache?) {
    val count: Int = cache?.count ?: index.count

    fun entry(i: Int): ZimEntry? = runCatching { zim.entry(cache?.entryAt(i) ?: index[i]) }.getOrNull()

    /**
     * Where titles starting with [letter] begin ('#': the first title, numbers and symbols). With the
     * normalized cache accents and case do not matter; without it (very large libraries) titles are in
     * byte order, so this is where the capital letter begins.
     */
    fun positionOf(letter: Char): Int {
        if (letter == '#' || count == 0) return 0
        val pos = if (cache != null) cache.lowerBound(letter.lowercase()) else {
            val key = letter.uppercase().encodeToByteArray()
            var lo = 0
            var hi = count
            while (lo < hi) {
                val mid = (lo + hi) ushr 1
                val t = entry(mid)?.title?.encodeToByteArray() ?: ByteArray(0)
                if (compareBytes(t, key) < 0) lo = mid + 1 else hi = mid
            }
            lo
        }
        return pos.coerceIn(0, count - 1)
    }

    companion object {
        const val LETTERS = "#ABCDEFGHIJKLMNOPQRSTUVWXYZ"

        fun of(book: ZimBook): ZimAz? = book.search.index?.takeIf { it.count > 0 }?.let { ZimAz(book.file, it, book.search.cache) }
    }
}

object ZimBrowse {
    private val topicPrefixes = listOf(
        "Portal:", "Portail:", "Categoría:", "Category:", "Catégorie:", "Categoria:",
    )

    /** Portals, or else categories, of a wiki library, by title; empty when the file has none. */
    fun topics(zim: ZimFile, max: Int = 400): List<ZimTopic> {
        val ns = zim.articleNamespace
        for (prefix in topicPrefixes) {
            val out = ArrayList<ZimTopic>()
            var i = zim.lowerBound(ns, prefix)
            while (i < zim.header.entryCount && out.size < max) {
                val e = runCatching { zim.entry(i) }.getOrNull() ?: break
                if (e.namespace != ns || !e.path.startsWith(prefix)) break
                // Subpages ("Portal:Ciencia/Imagen") are pieces of a portal, not topics.
                if (!e.isRedirect && '/' !in e.path) out += ZimTopic(e.path.removePrefix(prefix).replace('_', ' '), ZimUrls.urlPath(zim, e))
                i++
            }
            if (out.size >= 3) return out.sortedBy { ZimText.normalize(it.title) }
        }
        return emptyList()
    }

    /** The library's own front page; null when it is an empty shell (collections built by JavaScript). */
    fun frontPage(zim: ZimFile): String? {
        val main = runCatching { zim.mainEntry() }.getOrNull() ?: return null
        return if (ZimHome.isNautilusHome(zim, main)) null else ZimUrls.urlPath(zim, main)
    }

    /** A random article (not a redirect); null when there is no title list. */
    fun random(book: ZimBook, rnd: Random = Random.Default): String? {
        val docs = ZimDocTitles.docs(book.file)
        if (docs.isNotEmpty()) return docs.random(rnd).path.let { p -> book.file.find(book.file.articleNamespace, p) }?.let { ZimUrls.urlPath(book.file, it) }
        val az = ZimAz.of(book) ?: return null
        repeat(30) {
            val e = az.entry(rnd.nextInt(az.count))
            if (e != null && !e.isRedirect && ZimDocText.isHtml(book.file.mimeType(e))) return ZimUrls.urlPath(book.file, e)
        }
        return null
    }
}
