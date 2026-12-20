package org.offark.app.kit.share

import org.offark.app.share.ShareItem
import org.offark.app.share.ShareManifests
import org.offark.app.share.SharePolicy
import java.io.BufferedInputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.net.Inet4Address
import java.net.Inet6Address
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.NetworkInterface
import java.net.ServerSocket
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicInteger

/**
 * One thing the page offers: an item of the share manifest and how to read its bytes from [offset].
 * Built only by [ShareCatalog] (the installed APK, zones of the map index, shareable files of Mi kit).
 */
class ShareSource(val item: ShareItem, val mime: String, val open: (offset: Long) -> InputStream)

/** A request the share page does not know, handed to [LocalShareServer]'s web pages (F62: the libraries). */
class LocalWebRequest(
    val target: String,
    val query: String?,
    val headers: Map<String, String>,
    /** GET, HEAD or POST (POST only reaches the web pages: the community board, F80). */
    val method: String = "GET",
    /** A POST's form body (at most [LocalShareServer.MAX_BODY] bytes), null otherwise. */
    val body: ByteArray? = null,
    /** The client's address, for the per-client write limit. */
    val remote: String = "",
) {
    /** The browser is loading a page, not an image or a style (Sec-Fetch-Dest, or what it accepts). */
    val document: Boolean get() = headers["sec-fetch-dest"]?.let { it == "document" || it == "iframe" }
        ?: (headers["accept"]?.contains("text/html") == true)
}

/** Its answer: a redirect when [location] is set. [cacheable]: images and styles may be kept by the browser. */
class LocalWebReply(
    val code: Int, val mime: String, val body: ByteArray, val location: String? = null, val cacheable: Boolean = false,
    /** Set-Cookie values (the community board keeps the visitor's name), already safe to send. */
    val cookies: List<String> = emptyList(),
)

/**
 * "Compartir OffArk" over Wi-Fi (F36): a tiny HTTP server that ONLY LISTENS on the local
 * network and serves:
 *  - the page ("/"), for any browser,
 *  - the manifest ([ShareManifests.PATH]) for a receiving OffArk,
 *  - each offered file as "/d/<id>" (and the app also as "/<its file name>"), with byte ranges so a cut
 *    download resumes,
 *  - optionally, web pages built in memory by [web] (the libraries, F62, read-only; the community board, F80, which
 *    also takes small POST forms of at most [MAX_BODY] bytes); they never name a file.
 * Requests name an id from [sources], never a path: anything else is 404, so no other file of the phone
 * can be reached (path traversal is impossible by construction).
 *
 * Network isolation (docs/ARQUITECTURA.md): it lives in org.offark.app.kit because it needs the INTERNET
 * permission to open a listening socket, but it never opens an outgoing connection (no client sockets,
 * URLs or DNS), and it drops any client whose address is not loopback, link-local or private
 * (10/8, 172.16/12, 192.168/16, fc00::/7). KitNetworkIsolationTest checks the source of this package.
 *
 * At most [MAX_CLIENTS] connections at a time (more are closed at once), idle sockets time out.
 * Runs only while the "Compartir OffArk" screen is open; [stop] closes everything.
 */
class LocalShareServer(
    private val pageHtml: () -> String,
    private val manifestJson: () -> String,
    private val sources: () -> List<ShareSource>,
    /** Pages for any other address (null: not this one). Called on the server's threads. */
    private val web: (LocalWebRequest) -> LocalWebReply? = { null },
    private val onDownload: (ShareItem) -> Unit = {},
) {
    private var server: ServerSocket? = null
    private var pool: ExecutorService = Executors.newFixedThreadPool(MAX_CLIENTS)
    private val active = AtomicInteger(0)

    val port: Int get() = server?.localPort ?: -1
    val running: Boolean get() = server?.isClosed == false

    /**
     * Binds to [preferredPort] (or any free port if it is taken) on all local interfaces.
     * [loopbackOnly] is for unit tests. Returns the port.
     */
    @Synchronized
    fun start(preferredPort: Int = DEFAULT_PORT, loopbackOnly: Boolean = false): Int {
        server?.let { if (!it.isClosed) return it.localPort }
        val bindAddr: InetAddress? = if (loopbackOnly) InetAddress.getLoopbackAddress() else null
        val ss = runCatching { ServerSocket().apply { reuseAddress = true; bind(InetSocketAddress(bindAddr, preferredPort), 16) } }
            .getOrElse { ServerSocket().apply { reuseAddress = true; bind(InetSocketAddress(bindAddr, 0), 16) } }
        if (pool.isShutdown) pool = Executors.newFixedThreadPool(MAX_CLIENTS)
        server = ss
        val pool = pool
        Thread({ acceptLoop(ss, pool) }, "offark-share").apply { isDaemon = true }.start()
        return ss.localPort
    }

    @Synchronized
    fun stop() {
        runCatching { server?.close() }
        server = null
        pool.shutdownNow()
    }

    private fun acceptLoop(ss: ServerSocket, pool: ExecutorService) {
        while (!ss.isClosed) {
            val client = try { ss.accept() } catch (_: IOException) { break }
            if (!isLocalAddress(client.inetAddress) || active.get() >= MAX_CLIENTS) { runCatching { client.close() }; continue }
            active.incrementAndGet()
            runCatching {
                pool.execute {
                    try {
                        client.soTimeout = READ_TIMEOUT_MS
                        client.use { handle(it.getInputStream(), it.getOutputStream(), it.inetAddress?.hostAddress ?: "") }
                    } catch (_: Exception) {
                    } finally { active.decrementAndGet() }
                }
            }.onFailure { active.decrementAndGet(); runCatching { client.close() } }
        }
    }

    /** One request (no keep-alive). Internal for tests. */
    internal fun handle(input: InputStream, output: OutputStream, remote: String = "") {
        val bin = BufferedInputStream(input)
        val head = readHead(bin) ?: return respond(output, 400, "Bad Request")
        val lines = head.lines()
        val parts = lines.first().split(' ')
        if (parts.size < 3) return respond(output, 400, "Bad Request")
        val (method, target) = parts[0] to parts[1].substringBefore('?').substringBefore('#')
        val query = parts[1].substringBefore('#').substringAfter('?', "").ifEmpty { null }
        val headers = lines.drop(1).mapNotNull { l -> l.indexOf(':').takeIf { it > 0 }?.let { l.substring(0, it).trim().lowercase() to l.substring(it + 1).trim() } }.toMap()
        if (method == "POST") {
            // Only for the web pages (the community board, F80): a small form, never a file.
            val length = headers["content-length"]?.toIntOrNull()
            if (length == null || length < 0) return respond(output, 411, "Length Required")
            if (length > MAX_BODY) return respond(output, 413, "Payload Too Large")
            val data = ByteArray(length)
            var read = 0
            while (read < length) { val n = bin.read(data, read, length - read); if (n < 0) break; read += n }
            if (read < length) return respond(output, 400, "Bad Request")
            val page = runCatching { web(LocalWebRequest(target, query, headers, "POST", data, remote)) }.getOrNull()
                ?: return respond(output, 405, "Method Not Allowed", extra = "Allow: GET, HEAD\r\n")
            page(output, page, true)
            output.flush()
            return
        }
        if (method != "GET" && method != "HEAD") return respond(output, 405, "Method Not Allowed", extra = "Allow: GET, HEAD, POST\r\n")
        val body = method == "GET"
        val range = lines.drop(1).firstOrNull { it.startsWith("range:", ignoreCase = true) }?.substringAfter(':')?.trim()
        when (target) {
            "/", "/index.html" -> text(output, pageHtml(), "text/html; charset=utf-8", body)
            ShareManifests.PATH -> text(output, manifestJson(), "application/json; charset=utf-8", body)
            else -> {
                val src = find(target)
                if (src != null) file(output, src, range, body)
                else {
                    val page = runCatching { web(LocalWebRequest(target, query, headers, method, null, remote)) }.getOrNull() ?: return respond(output, 404, "Not Found")
                    page(output, page, body)
                }
            }
        }
        output.flush()
    }

    /** "/d/<id>" of an offered item, or the app by its file name. Never a path. */
    private fun find(target: String): ShareSource? {
        val list = sources()
        if (target.startsWith("/d/")) {
            val id = target.removePrefix("/d/")
            if (!SharePolicy.isSafeId(id)) return null
            return list.firstOrNull { it.item.id == id }
        }
        val app = list.firstOrNull { it.item.kind == SharePolicy.KIND_APP } ?: return null
        return app.takeIf { target == "/" + it.item.file }
    }

    private fun page(out: OutputStream, p: LocalWebReply, body: Boolean) {
        val reason = when (p.code) { 200 -> "OK"; 301 -> "Moved Permanently"; 302 -> "Found"; 303 -> "See Other"; 400 -> "Bad Request"; 403 -> "Forbidden"; 404 -> "Not Found"; 429 -> "Too Many Requests"; else -> "Error" }
        val extra = (p.location?.let { "Location: " + it.filter { c -> c >= ' ' } + "\r\n" } ?: "") +
            p.cookies.joinToString("") { "Set-Cookie: " + it.filter { c -> c >= ' ' } + "\r\n" }
        header(out, p.code, reason, p.mime, p.body.size.toLong(), extra, cache = p.cacheable)
        if (body) out.write(p.body)
    }

    private fun text(out: OutputStream, s: String, type: String, body: Boolean) {
        val bytes = s.encodeToByteArray()
        header(out, 200, "OK", type, bytes.size.toLong())
        if (body) out.write(bytes)
    }

    private fun file(out: OutputStream, src: ShareSource, range: String?, body: Boolean) {
        val size = src.item.size
        val disposition = "Content-Disposition: attachment; filename=\"${src.item.file}\"\r\nAccept-Ranges: bytes\r\n"
        val from = parseRangeStart(range, size)
            ?: return respond(out, 416, "Range Not Satisfiable", extra = "Content-Range: bytes */$size\r\n")
        if (from > 0) header(out, 206, "Partial Content", src.mime, size - from, disposition + "Content-Range: bytes $from-${size - 1}/$size\r\n")
        else header(out, 200, "OK", src.mime, size, disposition)
        if (!body) return
        var sent = 0L
        val want = size - from
        src.open(from).use { input ->
            val buf = ByteArray(64 * 1024)
            while (sent < want) {
                val n = input.read(buf, 0, minOf(buf.size.toLong(), want - sent).toInt())
                if (n < 0) break
                out.write(buf, 0, n)
                sent += n
            }
        }
        out.flush()
        if (sent == want) onDownload(src.item)
    }

    private fun readHead(input: InputStream): String? {
        val buf = StringBuilder()
        var last4 = 0
        while (buf.length < MAX_HEAD) {
            val b = input.read()
            if (b < 0) return null
            buf.append(b.toChar())
            last4 = (last4 shl 8) or b
            if (last4 == 0x0d0a0d0a || buf.endsWith("\n\n")) return buf.toString().trimEnd()
        }
        return null
    }

    private fun header(out: OutputStream, code: Int, reason: String, type: String, length: Long, extra: String = "", cache: Boolean = false) {
        val control = if (cache) "private, max-age=3600" else "no-store"
        out.write(
            ("HTTP/1.1 $code $reason\r\nContent-Type: $type\r\nContent-Length: $length\r\n$extra" +
                "Cache-Control: $control\r\nX-Content-Type-Options: nosniff\r\nConnection: close\r\n\r\n").encodeToByteArray()
        )
    }

    private fun respond(out: OutputStream, code: Int, reason: String, extra: String = "") {
        val body = "$code $reason\n".encodeToByteArray()
        header(out, code, reason, "text/plain; charset=utf-8", body.size.toLong(), extra)
        out.write(body); out.flush()
    }

    companion object {
        const val DEFAULT_PORT = 8080
        const val APK_MIME = "application/vnd.android.package-archive"
        const val MAX_CLIENTS = 12
        private const val MAX_HEAD = 8 * 1024
        /** Largest POST body: a form of the community board (F80). */
        const val MAX_BODY = 32 * 1024
        private const val READ_TIMEOUT_MS = 30_000

        /**
         * Start of a "Range: bytes=N-" / "bytes=N-M" request (the server always sends to the end, which
         * the receiver expects). 0 without a usable Range, null when N is at or past the end (416).
         */
        fun parseRangeStart(range: String?, size: Long): Long? {
            val m = range?.let { Regex("""bytes\s*=\s*(\d{1,18})\s*-\s*\d*""", RegexOption.IGNORE_CASE).matchEntire(it.trim()) } ?: return 0
            val n = m.groupValues[1].toLong()
            return when {
                n == 0L -> 0
                n >= size -> null
                else -> n
            }
        }

        /** Loopback, link-local or private (RFC 1918 / unique local) only: phones on the same Wi-Fi. */
        fun isLocalAddress(a: InetAddress?): Boolean = when (a) {
            null -> false
            is Inet4Address, is Inet6Address -> a.isLoopbackAddress || a.isLinkLocalAddress || a.isSiteLocalAddress ||
                (a is Inet6Address && (a.address[0].toInt() and 0xfe) == 0xfc)
            else -> false
        }

        /**
         * This phone's own IPv4 addresses on local networks (hotspot or Wi-Fi), hotspot-like interfaces
         * first. Read from the interfaces; nothing is sent.
         */
        /**
         * Interfaces other devices can reach us on: Wi-Fi, the hotspot, Ethernet, USB tethering. Not the mobile
         * data ones (rmnet, ccmni…: carrier addresses nobody nearby can open), nor VPNs or IPv6 translation.
         */
        fun servesNeighbours(name: String?): Boolean {
            val n = name?.lowercase() ?: return false
            return listOf("rmnet", "ccmni", "pdp", "v4-", "clat", "tun", "ppp", "dummy", "ims", "seth", "rev_rmnet").none { n.startsWith(it) }
        }

        fun localAddresses(): List<String> = runCatching {
            NetworkInterface.getNetworkInterfaces().toList()
                .filter { it.isUp && !it.isLoopback && servesNeighbours(it.name) }
                .flatMap { nif -> nif.inetAddresses.toList().filterIsInstance<Inet4Address>().filter { it.isSiteLocalAddress }.map { nif.name to it.hostAddress } }
                .sortedBy { (name, _) -> when { name.startsWith("ap") || name.startsWith("swlan") || name.startsWith("softap") -> 0; name.startsWith("wlan") -> 1; else -> 2 } }
                .mapNotNull { it.second }
                .distinct()
        }.getOrDefault(emptyList())
    }
}
