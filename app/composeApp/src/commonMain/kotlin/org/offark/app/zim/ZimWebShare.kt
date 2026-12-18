package org.offark.app.zim

import org.offark.app.zim.ui.READER_CSS
import org.offark.app.zim.ui.READER_HOME_CSS

/*
 * "Biblioteca compartida" (F62): the libraries of this phone read in ANY browser (iPhone, laptop…) that
 * joins its Wi-Fi. The local share server (org.offark.app.kit.share.LocalShareServer) hands over every
 * request under [ZimWebShare.PREFIX]; this file turns it into a page with the same reader as the app
 * ([ZimServer.serve]). Nothing here opens a socket: it only builds bytes.
 *
 * Addresses: "/l/" lists the libraries, "/l/<book id>/<path>" is a page or resource of one library, so the
 * relative links of a ZIM ("../-/style.css", "Agua#Usos") stay inside it, as under the app's own host.
 * Links that start with "/" (our home page of a collection) are rewritten to that prefix.
 */

/**
 * Texts of the shared pages, in the sharing phone's language (built by the UI from its strings).
 * Placeholders: %TITLE% (article), %BOOK% and %DATE% (library), %WHO% (source), %LIC% (licence), %N%.
 */
class ZimWebLabels(
    val lang: String,
    val wikipedia: String,
    val library: String,
    val source: String,
    val license: String,
    val notFound: String,
    val pdfNoText: String,
    val homeIntro: String,
    val homeOther: String,
    /** Link under a PDF's text: opens the PDF itself (the browser draws its pages). */
    val pdfOpen: String,
    val indexTitle: String,
    val indexIntro: String,
    val search: String,
    val searchButton: String,
    val noResults: String,
    val back: String,
)

/** An HTTP answer for the share server: [location] makes it a redirect. */
class ZimWebReply(val code: Int, val mime: String, val body: ByteArray, val location: String? = null, val cacheable: Boolean = false)

object ZimWebShare {
    const val PREFIX = "/l/"
    private const val SEARCH = "buscar"
    private const val MAX_RESULTS = 40

    /**
     * Answers [target] (path still percent-encoded, without the query) or returns null when it is not a library
     * address. [document]: the browser is loading a page (not an image or a style), as the viewer's main frame.
     */
    fun handle(target: String, query: String?, document: Boolean, books: List<ZimBook>, labels: ZimWebLabels): ZimWebReply? {
        if (target == "/l") return redirect(PREFIX)
        if (!target.startsWith(PREFIX)) return null
        val rest = target.removePrefix(PREFIX)
        if (rest.isEmpty() || rest == "index.html") return html(200, index(books, labels))
        if (rest == SEARCH) return html(200, results(param(query, "q"), books, labels))
        val id = rest.substringBefore('/')
        val book = books.firstOrNull { it.id == id } ?: return html(404, notFound(labels))
        if ('/' !in rest) return redirect("$PREFIX$id/")
        val path = "/" + rest.substringAfter('/')
        // "?offark-pages" under a PDF's text: the PDF itself, the browser shows its pages.
        val main = document && !ZimServer.wantsPdfPages(query)
        val r = runCatching { ZimServer.serve(id, book.file, path, main, style(book, labels)) }.getOrNull() ?: return html(404, notFound(labels))
        return when (r) {
            is ZimResponse.Redirect -> redirect(local(id, r.url))
            ZimResponse.NotFound -> html(404, notFound(labels))
            is ZimResponse.Content -> {
                val type = r.mime + (r.charset?.let { "; charset=$it" } ?: "")
                if (r.mime == "text/html") ZimWebReply(200, "text/html; charset=utf-8", rewrite(ZimHtml.decode(r.bytes, type), id).encodeToByteArray())
                else ZimWebReply(200, type, r.bytes, cacheable = true)
            }
        }
    }

    /** Same look and footer as the app's reader, in the browser's own colours. */
    fun style(book: ZimBook, l: ZimWebLabels): ZimPageStyle {
        val library = l.library.replace("%BOOK%", book.title).replace("%DATE%", book.date.ifBlank { "?" })
        val who = listOf(book.creator, book.publisher).filter { it.isNotBlank() }.distinct().joinToString(", ")
        val source = if (who.isNotBlank()) l.source.replace("%WHO%", who) else ""
        val license = if (book.license.isNotBlank()) l.license.replace("%LIC%", book.license) else ""
        val back = "<nav style=\"margin:0 0 .5em;font:14px sans-serif\"><a href=\"$PREFIX\">← ${ZimHtml.escape(l.back)}</a></nav>"
        return ZimPageStyle(
            READER_CSS, { title ->
                ZimHtml.footer(if (book.isWikipedia) listOf(l.wikipedia.replace("%TITLE%", title), library) else listOf(source, license, library)) + back
            },
            page(l.lang, l.notFound, "<p>${ZimHtml.escape(l.notFound)}</p><p><a href=\"$PREFIX\">${ZimHtml.escape(l.back)}</a></p>"),
            l.pdfNoText, l.homeIntro, l.homeOther, l.pdfOpen, READER_HOME_CSS,
        )
    }

    /** "https://b<id>.zim.offark.invalid/<path>" of the reader → "/l/<id>/<path>" here. */
    internal fun local(id: String, url: String): String {
        val host = "https://" + ZimUrls.host(id)
        return if (url.startsWith("$host/")) PREFIX + id + url.removePrefix(host) else "$PREFIX$id/"
    }

    private val rootLink = Regex("""(\s(?:href|src|action)\s*=\s*["'])/(?!/|l/)""", RegexOption.IGNORE_CASE)

    /** Links from the root of the library ("/Agua") point inside it here ("/l/<id>/Agua"). */
    internal fun rewrite(html: String, id: String): String = rootLink.replace(html) { it.groupValues[1] + PREFIX + id + "/" }

    private fun index(books: List<ZimBook>, l: ZimWebLabels): String {
        val esc = ZimHtml::escape
        val body = StringBuilder()
        body.append("<h1>").append(esc(l.indexTitle)).append("</h1><p>").append(esc(l.indexIntro)).append("</p>")
        body.append(searchForm("", l))
        body.append("<ul class=\"libs\">")
        for (b in books.sortedBy { it.title.lowercase() }) {
            body.append("<li><a href=\"").append(PREFIX).append(b.id).append("/\">").append(esc(b.title)).append("</a>")
            val meta = listOf(b.description, b.language.uppercase()).filter { it.isNotBlank() }.joinToString(" · ")
            if (meta.isNotEmpty()) body.append("<div class=\"m\">").append(esc(meta)).append("</div>")
            body.append("</li>")
        }
        body.append("</ul>")
        return page(l.lang, l.indexTitle, body.toString())
    }

    private fun results(q: String, books: List<ZimBook>, l: ZimWebLabels): String {
        val esc = ZimHtml::escape
        val body = StringBuilder("<p><a href=\"$PREFIX\">← ${esc(l.back)}</a></p>")
        body.append(searchForm(q, l))
        val hits = if (q.trim().length < 2) emptyList() else books.flatMap { b ->
            runCatching { b.search.search(q, 10) }.getOrDefault(emptyList()).map { b to it }
        }.sortedBy { !it.second.exact }.take(MAX_RESULTS)
        if (hits.isEmpty() && q.isNotBlank()) body.append("<p>").append(esc(l.noResults)).append("</p>")
        body.append("<ul class=\"libs\">")
        for ((b, h) in hits) {
            val href = PREFIX + b.id + "/" + ZimUrls.encodePath(ZimUrls.urlPath(b.file, h.target))
            body.append("<li><a href=\"").append(esc(href)).append("\">").append(esc(h.title)).append("</a><div class=\"m\">")
                .append(esc(b.title)).append("</div></li>")
        }
        body.append("</ul>")
        return page(l.lang, l.search, body.toString())
    }

    private fun searchForm(q: String, l: ZimWebLabels): String {
        val esc = ZimHtml::escape
        return "<form action=\"$PREFIX$SEARCH\" method=\"get\" class=\"s\"><input type=\"search\" name=\"q\" value=\"${esc(q)}\" " +
            "placeholder=\"${esc(l.search)}\" aria-label=\"${esc(l.search)}\"><button>${esc(l.searchButton)}</button></form>"
    }

    /** A value of an "a=b&c=d" query, decoded ('+' is a space in forms). */
    internal fun param(query: String?, name: String): String =
        query?.split('&')?.firstOrNull { it.substringBefore('=') == name }?.substringAfter('=', "")
            ?.replace('+', ' ')?.let { ZimUrls.decodePath(it) }?.take(200) ?: ""

    private fun page(lang: String, title: String, body: String): String =
        "<!doctype html><html lang=\"${ZimHtml.escape(lang)}\"><head><meta charset=\"utf-8\">" +
            "<meta name=\"viewport\" content=\"width=device-width,initial-scale=1\"><title>${ZimHtml.escape(title)}</title><style>" +
            "body{font-family:sans-serif;margin:0 auto;max-width:44em;padding:12px 16px;line-height:1.45;background:#f6f3ec;color:#1c1b19}" +
            "@media (prefers-color-scheme:dark){body{background:#151816;color:#e8e4dc}a{color:#7cc8d2}}" +
            "h1{color:#0E5A66}ul.libs{list-style:none;padding:0}ul.libs li{border:1px solid #8885;border-radius:12px;padding:10px 14px;margin:10px 0}" +
            "ul.libs a{font-weight:bold;font-size:1.1em;text-decoration:none;display:block}.m{font-size:.85em;opacity:.75;overflow-wrap:anywhere}" +
            "form.s{display:flex;gap:8px;margin:12px 0}form.s input{flex:1;font-size:1.05em;padding:10px;border-radius:10px;border:1px solid #8888}" +
            "form.s button{font-size:1.05em;padding:10px 16px;border-radius:10px;border:0;background:#0E5A66;color:#fff}" +
            "</style></head><body>$body</body></html>"

    private fun notFound(l: ZimWebLabels) =
        page(l.lang, l.notFound, "<p>${ZimHtml.escape(l.notFound)}</p><p><a href=\"$PREFIX\">${ZimHtml.escape(l.back)}</a></p>")

    private fun html(code: Int, s: String) = ZimWebReply(code, "text/html; charset=utf-8", s.encodeToByteArray())

    private fun redirect(to: String) = ZimWebReply(302, "text/plain; charset=utf-8", ByteArray(0), location = to)
}
