package org.offark.app.kit

import java.io.Closeable
import java.io.IOException
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URI
import java.net.URL

/** HTTP error with its status code. 404/410/403/400 are permanent; 408/429/5xx can be retried. */
class KitHttpException(val code: Int, url: String) : IOException("HTTP $code: $url") {
    val transient: Boolean get() = code == 408 || code == 429 || code >= 500
}

/**
 * The kit engine's only network client (plain HttpURLConnection, no extra dependency). Used ONLY by
 * org.offark.app.kit, when the user prepares a kit (docs/ARQUITECTURA.md, decision of 18 nov 2026).
 *
 * Redirects are followed by hand (download.kiwix.org -> lb -> mirror; GitHub -> objects; Hugging Face ->
 * CDN) so the Range header is sent again on every hop. HTTPS only, except a redirect to plain HTTP when
 * the caller has a SHA-256 to check the result with ([allowHttp]).
 */
class KitHttp(
    private val userAgent: String = "OffArk-kit/0.1 (+https://github.com/jmrgz/offark)",
    private val connectTimeoutMs: Int = 20_000,
    private val readTimeoutMs: Int = 60_000,
    /** Tests only: hosts allowed over plain HTTP (a local test server). */
    private val plainHttpHosts: Set<String> = emptySet(),
) {
    class Response internal constructor(
        val code: Int,
        val finalUrl: String,
        /** Body length (Content-Length), -1 unknown. */
        val length: Long,
        /** For 206: first byte of the body and total size from Content-Range. */
        val rangeStart: Long?,
        val totalSize: Long?,
        val etag: String?,
        val body: InputStream,
        private val conn: HttpURLConnection,
    ) : Closeable {
        override fun close() { runCatching { body.close() }; conn.disconnect() }
    }

    /**
     * GET [url] from byte [from] (to [to] inclusive, if given). The caller must check [Response.code]:
     * 206 = range honoured; 200 = whole file (server ignored the range, or the If-Range validator changed).
     */
    fun open(url: String, from: Long = 0, to: Long? = null, ifRange: String? = null, allowHttp: Boolean = false, head: Boolean = false): Response {
        var current = url
        repeat(MAX_REDIRECTS) {
            val u = URL(current)
            if (u.protocol != "https" && !(u.protocol == "http" && (allowHttp || u.host in plainHttpHosts))) throw IOException("refusing non-HTTPS URL: $current")
            val c = u.openConnection() as HttpURLConnection
            c.instanceFollowRedirects = false
            c.connectTimeout = connectTimeoutMs
            c.readTimeout = readTimeoutMs
            c.useCaches = false
            if (head) c.requestMethod = "HEAD"
            c.setRequestProperty("User-Agent", userAgent)
            c.setRequestProperty("Accept-Encoding", "identity")
            if (from > 0 || to != null) c.setRequestProperty("Range", "bytes=$from-${to ?: ""}")
            if (ifRange != null && from > 0) c.setRequestProperty("If-Range", ifRange)
            val code = try { c.responseCode } catch (e: IOException) { c.disconnect(); throw e }
            if (code in 300..399) {
                val loc = c.getHeaderField("Location")
                c.disconnect()
                if (loc.isNullOrBlank()) throw IOException("redirect without Location: $current")
                current = URI(current).resolve(loc.replace(" ", "%20")).toString()
                return@repeat
            }
            if (code != 200 && code != 206) {
                runCatching { c.errorStream?.close() }
                c.disconnect()
                throw KitHttpException(code, current)
            }
            var start: Long? = null
            var total: Long? = null
            c.getHeaderField("Content-Range")?.let { cr ->
                Regex("""bytes\s+(\d+)-(\d+)/(\d+|\*)""").find(cr)?.let { m ->
                    start = m.groupValues[1].toLong(); total = m.groupValues[3].toLongOrNull()
                }
            }
            if (code == 200) total = c.contentLengthLong.takeIf { it >= 0 }
            return Response(code, current, c.contentLengthLong, start, total, c.getHeaderField("ETag"),
                if (head) java.io.ByteArrayInputStream(ByteArray(0)) else c.inputStream, c)
        }
        throw IOException("too many redirects: $url")
    }

    /** Whole body as text (listings, JSON indexes), at most [max] bytes. */
    fun text(url: String, max: Int = 64 * 1024 * 1024): String = open(url).use { r ->
        String(readUpTo(r.body, max), Charsets.UTF_8)
    }

    /** Exactly [length] bytes at [offset] (PMTiles header and directories). */
    fun range(url: String, offset: Long, length: Int, allowHttp: Boolean = false): ByteArray {
        if (length == 0) return ByteArray(0)
        open(url, offset, offset + length - 1, allowHttp = allowHttp).use { r ->
            if (r.code == 206 && r.rangeStart != offset) throw IOException("bad Content-Range from $url")
            if (r.code == 200) skipFully(r.body, offset)
            val out = ByteArray(length)
            var n = 0
            while (n < length) {
                val k = r.body.read(out, n, length - n)
                if (k < 0) throw IOException("short read from $url ($n of $length)")
                n += k
            }
            return out
        }
    }

    /** Size of the resource (HEAD; falls back to a 1-byte range GET). -1 if unknown. */
    fun size(url: String): Long {
        runCatching { open(url, head = true).use { if (it.length >= 0) return it.length } }
        return open(url, 0, 0).use { it.totalSize ?: -1 }
    }

    companion object {
        private const val MAX_REDIRECTS = 8

        fun readUpTo(input: InputStream, max: Int): ByteArray {
            val out = java.io.ByteArrayOutputStream()
            val buf = ByteArray(64 * 1024)
            while (true) {
                val n = input.read(buf)
                if (n < 0) break
                if (out.size() + n > max) throw IOException("response too large")
                out.write(buf, 0, n)
            }
            return out.toByteArray()
        }

        fun skipFully(input: InputStream, n: Long) {
            var left = n
            val buf = ByteArray(64 * 1024)
            while (left > 0) {
                val k = input.read(buf, 0, minOf(buf.size.toLong(), left).toInt())
                if (k < 0) throw IOException("unexpected end of stream")
                left -= k
            }
        }
    }
}
