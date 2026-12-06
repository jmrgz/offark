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

/**
 * "Compartir OffArk" over Wi-Fi (F36): a tiny read-only HTTP server that ONLY LISTENS on the local
 * network and serves:
 *  - the page ("/"), for any browser,
 *  - the manifest ([ShareManifests.PATH]) for a receiving OffArk,
 *  - each offered file as "/d/<id>" (and the app also as "/<its file name>"), with byte ranges so a cut
 *    download resumes.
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
                        client.use { handle(it.getInputStream(), it.getOutputStream()) }
                    } catch (_: Exception) {
                    } finally { active.decrementAndGet() }
                }
            }.onFailure { active.decrementAndGet(); runCatching { client.close() } }
        }
    }

    /** One request (no keep-alive). Internal for tests. */
    internal fun handle(input: InputStream, output: OutputStream) {
        val head = readHead(BufferedInputStream(input)) ?: return respond(output, 400, "Bad Request")
        val lines = head.lines()
        val parts = lines.first().split(' ')
        if (parts.size < 3) return respond(output, 400, "Bad Request")
        val (method, target) = parts[0] to parts[1].substringBefore('?').substringBefore('#')
        if (method != "GET" && method != "HEAD") return respond(output, 405, "Method Not Allowed", extra = "Allow: GET, HEAD\r\n")
        val body = method == "GET"
        val range = lines.drop(1).firstOrNull { it.startsWith("range:", ignoreCase = true) }?.substringAfter(':')?.trim()
        when (target) {
            "/", "/index.html" -> text(output, pageHtml(), "text/html; charset=utf-8", body)
            ShareManifests.PATH -> text(output, manifestJson(), "application/json; charset=utf-8", body)
            else -> {
                val src = find(target) ?: return respond(output, 404, "Not Found")
                file(output, src, range, body)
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

    private fun header(out: OutputStream, code: Int, reason: String, type: String, length: Long, extra: String = "") {
        out.write(
            ("HTTP/1.1 $code $reason\r\nContent-Type: $type\r\nContent-Length: $length\r\n$extra" +
                "Cache-Control: no-store\r\nX-Content-Type-Options: nosniff\r\nConnection: close\r\n\r\n").encodeToByteArray()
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
        const val MAX_CLIENTS = 6
        private const val MAX_HEAD = 8 * 1024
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
        fun localAddresses(): List<String> = runCatching {
            NetworkInterface.getNetworkInterfaces().toList()
                .filter { it.isUp && !it.isLoopback }
                .flatMap { nif -> nif.inetAddresses.toList().filterIsInstance<Inet4Address>().filter { it.isSiteLocalAddress }.map { nif.name to it.hostAddress } }
                .sortedBy { (name, _) -> when { name.startsWith("ap") || name.startsWith("swlan") || name.startsWith("softap") -> 0; name.startsWith("wlan") -> 1; else -> 2 } }
                .mapNotNull { it.second }
                .distinct()
        }.getOrDefault(emptyList())
    }
}
