package org.offark.app.zim

/*
 * Serving a ZIM article to the in-app viewer (Android web view, ZimViewer.android.kt).
 *
 * Every page and resource lives on a fake origin, https://b<book id>.zim.offark.invalid/<path>
 * (".invalid" never resolves). The viewer answers ALL requests itself: this origin from the ZIM file,
 * anything else with an empty 403, so the app stays offline. One host per library keeps relative
 * links ("../-/style.css", "Agua#Usos") inside it.
 */

object ZimUrls {
    private const val SUFFIX = ".zim.offark.invalid"

    fun host(bookId: String) = "b$bookId$SUFFIX"

    /** Book id of a viewer host, or null for any other host. */
    fun bookIdOfHost(host: String?): String? {
        val h = host?.lowercase() ?: return null
        if (!h.startsWith("b") || !h.endsWith(SUFFIX)) return null
        return h.substring(1, h.length - SUFFIX.length).takeIf { id -> id.isNotEmpty() && id.all { it in '0'..'9' || it in 'a'..'f' } }
    }

    /** Path of an entry under the book's host: new files use the C path itself, old ones "<ns>/<path>". */
    fun urlPath(zim: ZimFile, e: ZimEntry): String =
        if (zim.newNamespaces && e.namespace == 'C') e.path else "${e.namespace}/${e.path}"

    fun url(bookId: String, zim: ZimFile, e: ZimEntry): String = url(bookId, urlPath(zim, e))

    fun url(bookId: String, path: String): String = "https://" + host(bookId) + "/" + encodePath(path)

    /**
     * Viewer URL that opens at [anchor] (a heading id), if any. A PDF's page ("page-N") also goes in the query:
     * the pages view, shown first, starts there (the viewer never sees the part after '#').
     */
    fun url(bookId: String, path: String, anchor: String): String {
        val page = anchor.removePrefix("page-").takeIf { anchor.startsWith("page-") && it.isNotEmpty() && it.all(Char::isDigit) }
        return url(bookId, path) + (if (page != null) "?${ZimServer.PDF_AT_QUERY}=$page" else "") +
            (if (anchor.isEmpty()) "" else "#" + encodePath(anchor))
    }

    /** "path#anchor" for the navigation (full-text results open at their section). */
    fun withAnchor(path: String, anchor: String): String = if (anchor.isEmpty()) path else "$path#$anchor"

    /** Splits [withAnchor]'s output; a path that really contains '#' (found in the file) is kept whole. */
    fun splitAnchor(zim: ZimFile, path: String): Pair<String, String> {
        val at = path.lastIndexOf('#')
        if (at < 0 || lookup(zim, path) != null) return path to ""
        return path.substring(0, at) to path.substring(at + 1)
    }

    private const val HEX = "0123456789ABCDEF"
    private fun allowed(c: Int) = c in 'a'.code..'z'.code || c in 'A'.code..'Z'.code || c in '0'.code..'9'.code ||
        c.toChar() in "-._~/!$&'()*+,;=:@"

    fun encodePath(p: String): String = buildString {
        for (b in p.encodeToByteArray()) {
            val c = b.toInt() and 0xFF
            if (allowed(c)) append(c.toChar()) else { append('%'); append(HEX[c shr 4]); append(HEX[c and 15]) }
        }
    }

    /** Percent-decoding as UTF-8; malformed escapes are kept as they are. */
    fun decodePath(p: String): String {
        if ('%' !in p) return p
        val out = ArrayList<Byte>(p.length)
        var i = 0
        while (i < p.length) {
            val c = p[i]
            val h = if (c == '%' && i + 2 <= p.lastIndex && p[i + 1].isHex() && p[i + 2].isHex()) p.substring(i + 1, i + 3).toInt(16) else null
            if (h != null) { out += h.toByte(); i += 3 } else { c.toString().encodeToByteArray().forEach { out += it }; i++ }
        }
        return out.toByteArray().decodeToString()
    }

    private fun Char.isHex() = this in '0'..'9' || this in 'a'..'f' || this in 'A'..'F'

    /** The entry for a decoded URL path ("" = main page), not resolved; null when it is not in the file. */
    fun lookup(zim: ZimFile, path: String): ZimEntry? = runCatching {
        val p = path.removePrefix("/")
        if (p.isEmpty()) return@runCatching zim.mainEntry()
        val nsPath = if (p.length > 2 && p[1] == '/') p[0] to p.substring(2) else null
        if (zim.newNamespaces) zim.find('C', p) ?: nsPath?.let { zim.find(it.first, it.second) }
        else nsPath?.let { zim.find(it.first, it.second) } ?: zim.find('A', p)
    }.getOrNull()
}

/** How pages look: theme CSS, the attribution footer of each article and the "not found" page. */
class ZimPageStyle(
    val css: String,
    /** HTML of the footer for an article title (already escaped by [ZimHtml.footer]). */
    val footer: (title: String) -> String,
    val notFoundHtml: String,
    /** Shown on the text view of a PDF without text (scanned pages). */
    val pdfNoText: String = "",
    /** Intro of our own home page of a nautilus collection ("%N%" = number of documents). */
    val homeIntro: String = "",
    /** Under a document that the viewer cannot show (not a PDF or a web page). */
    val homeOtherFormat: String = "",
    /** Label of the "see the pages" link of a PDF's text view; empty when the platform cannot draw PDF pages. */
    val pdfPagesLink: String = "",
    /** Added to [css] on the library's own home page only. */
    val homeCss: String = "",
)

/** A PDF opened as a page: the viewer may show its pages as images (Android: ZimPdfPages.android.kt). */
class ZimPdfDoc(val entry: ZimEntry, val title: String, val hasText: Boolean)

sealed interface ZimResponse {
    /** [pdf]: set on the text view of a PDF (main frame), so that the viewer can show its pages instead. */
    class Content(val mime: String, val bytes: ByteArray, val charset: String? = null, val pdf: ZimPdfDoc? = null) : ZimResponse
    /** The path is a redirect: the viewer loads [url] instead (so that relative links work). */
    class Redirect(val url: String) : ZimResponse
    data object NotFound : ZimResponse
}

object ZimServer {
    /** Largest single resource served to the viewer. */
    const val MAX_RESOURCE = 32 * 1024 * 1024
    /** Query of the text view's "see the pages" link ("?offark-pages"): the viewer shows the pages. */
    const val PDF_PAGES_QUERY = "offark-pages"

    fun wantsPdfPages(query: String?): Boolean = query?.split('&')?.any { it.substringBefore('=') == PDF_PAGES_QUERY } == true

    /** Query of a link to one page of a PDF ("?offark-at=12"): the pages view starts at that page. */
    const val PDF_AT_QUERY = "offark-at"

    fun pdfStartPage(query: String?): Int =
        query?.split('&')?.firstOrNull { it.substringBefore('=') == PDF_AT_QUERY }?.substringAfter('=')?.toIntOrNull()?.coerceAtLeast(1) ?: 1

    /**
     * Answers [rawPath] (still percent-encoded, without the query) of book [bookId].
     * [mainFrame]: a redirect becomes [ZimResponse.Redirect]; for images and styles the target is served directly.
     */
    fun serve(bookId: String, zim: ZimFile, rawPath: String, mainFrame: Boolean, style: ZimPageStyle?): ZimResponse {
        val e = ZimUrls.lookup(zim, ZimUrls.decodePath(rawPath)) ?: return notFound(style)
        val target = zim.resolve(e) ?: return notFound(style)
        if (mainFrame && (target.index != e.index || rawPath.trim('/').isEmpty())) {
            return ZimResponse.Redirect(ZimUrls.url(bookId, zim, target))
        }
        val mime = zim.mimeType(target)
        // A PDF opened as a page shows its text, one section per page. Where the platform draws PDF pages
        // (Android) it has a link to see them, and the viewer shows them at once when there is no text.
        if (mainFrame && style != null && ZimPdfText.isPdf(mime)) {
            val link = style.pdfPagesLink.takeIf { it.isNotBlank() }?.let { "?$PDF_PAGES_QUERY" to it }
            // Too big for the text reader (or unreadable): no text, but its pages may still be drawn.
            val pages = runCatching { ZimDocText.pdfPages(zim, target) }.getOrElse { if (link == null) return notFound(style) else emptyList() }
            val title = ZimDocText.title(zim, target, ZimDocTitles.of(zim))
            val html = ZimPdfText.html(title, pages, style.pdfNoText, link)
            val pdf = if (link != null) ZimPdfDoc(target, title, pages.isNotEmpty()) else null
            return ZimResponse.Content("text/html", ZimHtml.inject(html, style.css, style.footer(title)).encodeToByteArray(), "utf-8", pdf)
        }
        // Project Gutenberg's author pages are built by JavaScript too: the author's books, from the same data.
        if (mainFrame && style != null) ZimGutenberg.authorHtml(zim, target)?.let { html ->
            return ZimResponse.Content("text/html", ZimHtml.inject(html, style.css, style.footer(target.title)).encodeToByteArray(), "utf-8")
        }
        // The home page of a nautilus collection is built by JavaScript (blank here): our own list instead.
        if (mainFrame && style != null && ZimHome.isNautilusHome(zim, target)) {
            val html = ZimHome.html(zim, style)
            if (html != null) {
                val title = zim.metadata("Title") ?: target.title
                return ZimResponse.Content("text/html", ZimHtml.inject(html, style.css, style.footer(title)).encodeToByteArray(), "utf-8")
            }
        }
        val max = if (ZimPdfText.isPdf(mime)) maxOf(MAX_RESOURCE, ZimPdfText.MAX_PDF) else MAX_RESOURCE
        val bytes = runCatching { zim.content(target, max) }.getOrElse { return notFound(style) }
        val base = mime.substringBefore(';').trim().lowercase()
        if (base == "text/html" && style != null) {
            val home = mainFrame && target.index == zim.mainEntry()?.let { zim.resolve(it) }?.index
            val html = ZimHtml.decode(bytes, mime).let { if (home) ZimHtml.withoutKiwixSection(it) else it }
            val out = ZimHtml.inject(html, if (home) style.css + style.homeCss else style.css, style.footer(target.title))
            return ZimResponse.Content("text/html", out.encodeToByteArray(), "utf-8")
        }
        val charset = Regex("charset=([\\w-]+)", RegexOption.IGNORE_CASE).find(mime)?.groupValues?.get(1)
        return ZimResponse.Content(base.ifEmpty { "application/octet-stream" }, bytes, charset)
    }

    private fun notFound(style: ZimPageStyle?): ZimResponse =
        if (style == null) ZimResponse.NotFound
        else ZimResponse.Content("text/html", ZimHtml.inject(style.notFoundHtml, style.css, "").encodeToByteArray(), "utf-8")
}

object ZimHtml {
    fun escape(s: String): String = buildString(s.length) {
        for (c in s) when (c) {
            '<' -> append("&lt;"); '>' -> append("&gt;"); '&' -> append("&amp;"); '"' -> append("&quot;"); '\'' -> append("&#39;")
            else -> append(c)
        }
    }

    /** UTF-8 unless the MIME type says ISO-8859-1 / Latin-1 (old files). */
    fun decode(bytes: ByteArray, mime: String): String {
        val m = mime.lowercase()
        return if ("iso-8859-1" in m || "latin1" in m || "windows-1252" in m) {
            buildString(bytes.size) { bytes.forEach { append((it.toInt() and 0xFF).toChar()) } }
        } else bytes.decodeToString()
    }

    private val kiwixSection = Regex("<section[^>]*aria-labelledby=\"Kiwix\"[^>]*>.*?</section>", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))

    /** Wikipedia's offline home page has a section about the Kiwix app, which OffArk does not use. */
    fun withoutKiwixSection(html: String): String = kiwixSection.replace(html, "")

    /** Adds the theme CSS at the end of <head> and the footer at the end of <body>. */
    fun inject(html: String, css: String, footer: String): String {
        val style = if (css.isBlank()) "" else "<style id=\"offark-theme\">$css</style>"
        val viewport = if (Regex("<meta[^>]+name=[\"']?viewport", RegexOption.IGNORE_CASE).containsMatchIn(html)) ""
        else "<meta name=\"viewport\" content=\"width=device-width, initial-scale=1\">"
        val head = viewport + style
        val headEnd = Regex("</head\\s*>", RegexOption.IGNORE_CASE).find(html)
        var out = if (headEnd != null) html.substring(0, headEnd.range.first) + head + html.substring(headEnd.range.first) else head + html
        if (footer.isNotEmpty()) {
            val bodyEnd = Regex("</body\\s*>", RegexOption.IGNORE_CASE).findAll(out).lastOrNull()
            out = if (bodyEnd != null) out.substring(0, bodyEnd.range.first) + footer + out.substring(bodyEnd.range.first) else out + footer
        }
        return out
    }

    /** Attribution footer: one or two lines of text (escaped here), in a quiet box. */
    fun footer(lines: List<String>): String =
        "<footer id=\"offark-attribution\" style=\"margin:2em 0 1em;padding:.8em 1em;border-top:1px solid #8884;" +
            "font-size:.85em;line-height:1.4;opacity:.85\">" +
            lines.filter { it.isNotBlank() }.joinToString("<br>") { escape(it) } + "</footer>"
}

/**
 * Home page of a nautilus collection (zimgit-* libraries). Theirs is an empty shell that JavaScript fills
 * from "database.js", and the viewer runs no JavaScript: we list the same documents ourselves (title,
 * description, author), each opening its text view.
 */
object ZimHome {
    /** Home pages of nautilus ("home", or its main page) when the file has a document database. */
    fun isNautilusHome(zim: ZimFile, target: ZimEntry): Boolean {
        if (!ZimDocText.isHtml(zim.mimeType(target))) return false
        val main = runCatching { zim.mainEntry()?.let { zim.resolve(it) } }.getOrNull()
        val homeLike = target.index == main?.index || target.path == "home" || target.path == "home.html"
        return homeLike && ZimDocTitles.docs(zim).isNotEmpty()
    }

    /** Longest list on the page (the app's own home screen of the library has them all). */
    private const val MAX_LISTED = 1500

    /** Our home page, or null when no listed document is in the file. */
    fun html(zim: ZimFile, style: ZimPageStyle): String? {
        val ns = zim.articleNamespace
        val gutenberg = ZimGutenberg.isGutenberg(zim)
        val docs = ZimDocTitles.docs(zim).mapNotNull { d ->
            val e = runCatching { zim.find(ns, d.path)?.let { zim.resolve(it) } }.getOrNull() ?: return@mapNotNull null
            d to e
        }
        if (docs.isEmpty()) return null
        val title = zim.metadata("Title") ?: ""
        val description = zim.metadata("LongDescription") ?: zim.metadata("Description") ?: ""
        val esc = ZimHtml::escape
        val sb = StringBuilder()
        sb.append("<!DOCTYPE html><html><head><meta charset=\"utf-8\"><meta name=\"viewport\" content=\"width=device-width,initial-scale=1\">")
        sb.append("<title>").append(esc(title)).append("</title><style>")
        sb.append("body{font-family:sans-serif;margin:0 auto;max-width:48em;padding:0 16px 1em;line-height:1.4}")
        sb.append("ul.offark-docs{list-style:none;padding:0;margin:0}")
        sb.append("ul.offark-docs li{border:1px solid #ccc;border-radius:12px;padding:10px 14px;margin:10px 0}")
        sb.append("ul.offark-docs a{font-weight:bold;font-size:1.1em;text-decoration:none;display:block;padding:4px 0}")
        sb.append(".offark-meta{font-size:.85em;opacity:.75}.offark-dsc{margin:4px 0}")
        sb.append("</style></head><body>")
        if (title.isNotBlank()) sb.append("<h1>").append(esc(title)).append("</h1>")
        if (description.isNotBlank()) sb.append("<p>").append(esc(description)).append("</p>")
        if (style.homeIntro.isNotBlank()) sb.append("<p class=\"offark-meta\">").append(esc(style.homeIntro.replace("%N%", docs.size.toString()))).append("</p>")
        sb.append("<ul class=\"offark-docs\">")
        for ((d, e) in docs.take(MAX_LISTED)) {
            val mime = zim.mimeType(e)
            val readable = ZimPdfText.isPdf(mime) || ZimDocText.isHtml(mime)
            val ext = if (gutenberg) "" else d.path.substringAfterLast('.', "").uppercase().take(6)
            sb.append("<li>")
            if (readable) sb.append("<a href=\"/").append(ZimUrls.encodePath(ZimUrls.urlPath(zim, e))).append("\">").append(esc(d.title)).append("</a>")
            else sb.append("<strong>").append(esc(d.title)).append("</strong>")
            if (d.description.isNotBlank() && d.description != d.title) sb.append("<div class=\"offark-dsc\">").append(esc(d.description)).append("</div>")
            val meta = listOf(d.author, ext).filter { it.isNotBlank() }.joinToString(" · ")
            if (meta.isNotEmpty()) sb.append("<div class=\"offark-meta\">").append(esc(meta)).append("</div>")
            if (!readable && style.homeOtherFormat.isNotBlank()) sb.append("<div class=\"offark-meta\">").append(esc(style.homeOtherFormat)).append("</div>")
            sb.append("</li>")
        }
        sb.append("</ul></body></html>")
        return sb.toString()
    }
}
