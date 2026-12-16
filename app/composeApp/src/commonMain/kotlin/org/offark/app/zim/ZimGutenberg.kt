package org.offark.app.zim

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull

/*
 * Project Gutenberg libraries (gutenberg_*). Their home, shelf and author pages are empty shells that
 * JavaScript fills from "full_by_popularity.js" and "auth_<id>_by_title.js", and the viewer runs no
 * JavaScript (tester feedback, 16 dec 2026: "no veo nada, ni puedo navegar ni buscar"). The same data
 * files are read here instead: each is `var json_data = [[title, author, formats, book id, shelf], …];`.
 * A book is "<title>.<id>" (its text) with a card at "<title>_cover.<id>".
 */
object ZimGutenberg {
    private const val DATA = "full_by_popularity.js"
    private const val MAX_DATA = 16 * 1024 * 1024
    private val cover = Regex("_cover\\.(\\d+)$")
    private val numbered = Regex("\\.(\\d+)$")

    /** A row of the data files. */
    internal data class Row(val title: String, val author: String, val id: String)

    fun isGutenberg(zim: ZimFile): Boolean = runCatching { zim.findIndex(zim.articleNamespace, DATA) >= 0 }.getOrDefault(false)

    /** A book's card ("…_cover.71413"), not its text. */
    fun isCover(path: String): Boolean = cover.containsMatchIn(path)

    /** The books, most read first, as the documents of a collection; empty for other libraries. */
    fun docs(zim: ZimFile): List<ZimDoc> {
        if (!isGutenberg(zim)) return emptyList()
        val rows = rows(zim, DATA)
        if (rows.isEmpty()) return emptyList()
        val covers = HashMap<String, String>()
        val index = zim.titleIndex() ?: return emptyList()
        for (i in 0 until index.count) {
            val p = runCatching { zim.entry(index[i]).path }.getOrNull() ?: continue
            cover.find(p)?.let { covers[it.groupValues[1]] = p }
        }
        return rows.mapNotNull { r ->
            val card = covers[r.id] ?: return@mapNotNull null
            // Straight to the text; the card only when the book has no web version (EPUB or PDF).
            val text = card.substring(0, card.length - "_cover.${r.id}".length) + ".${r.id}"
            val path = if (zim.findIndex(zim.articleNamespace, text) >= 0) text else card
            ZimDoc(path = path, title = r.title, description = "", author = r.author)
        }
    }

    /** The page of an author ("José Martí.7847"): their books. Null for any other page. */
    fun authorHtml(zim: ZimFile, e: ZimEntry): String? {
        val id = numbered.find(e.path)?.groupValues?.get(1) ?: return null
        if (isCover(e.path) || !isGutenberg(zim)) return null
        val docs = ZimDocTitles.docs(zim)
        if (docs.any { it.path == e.path }) return null // a book whose number is also an author's
        val titles = rows(zim, "auth_${id}_by_title.js").map { it.id }.toSet()
        val own = docs.filter { numbered.find(it.path)?.groupValues?.get(1) in titles }
        if (own.isEmpty()) return null
        val esc = ZimHtml::escape
        return buildString {
            append("<!DOCTYPE html><html><head><meta charset=\"utf-8\"><title>").append(esc(e.title)).append("</title></head>")
            append("<body style=\"font-family:sans-serif;padding:0 16px\"><h1>").append(esc(e.title)).append("</h1><ul>")
            for (d in own) append("<li style=\"margin:.8em 0\"><a href=\"/").append(ZimUrls.encodePath(d.path)).append("\">").append(esc(d.title)).append("</a></li>")
            append("</ul></body></html>")
        }
    }

    private fun rows(zim: ZimFile, path: String): List<Row> = runCatching {
        val e = zim.find(zim.articleNamespace, path) ?: return emptyList()
        parse(zim.content(e, MAX_DATA).decodeToString())
    }.getOrElse { emptyList() }

    internal fun parse(js: String): List<Row> = runCatching {
        val a = js.indexOf('[')
        val b = js.lastIndexOf(']')
        if (a < 0 || b <= a) return emptyList()
        (Json.parseToJsonElement(js.substring(a, b + 1)) as JsonArray).mapNotNull { row ->
            fun at(i: Int) = ((row as? JsonArray)?.getOrNull(i) as? JsonPrimitive)?.contentOrNull?.trim().orEmpty()
            val id = at(3)
            if (at(0).isEmpty() || id.isEmpty() || !id.all { it.isDigit() }) null else Row(clean(at(0)), at(1).takeIf { it != "Anonymous" }.orEmpty(), id)
        }
    }.getOrElse { emptyList() }

    /** Library-card marks left in some titles: "Historia…, Tomo 2 : $b Época de Carlos V". */
    private fun clean(title: String) = title.replace(Regex("\\s*[:;,]?\\s*\\$[a-z]\\s+"), ": ").replace(Regex("\\s+"), " ").trim()
}
