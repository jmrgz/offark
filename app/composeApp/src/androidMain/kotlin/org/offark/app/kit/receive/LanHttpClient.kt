package org.offark.app.kit.receive

import java.io.BufferedInputStream
import java.io.Closeable
import java.io.IOException
import java.io.InputStream
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Socket

/**
 * Address of another phone's "Compartir OffArk" page: a literal private IPv4 address and a port.
 * Host names are never accepted (no DNS lookup can happen) and neither is any public address.
 */
class LanTarget internal constructor(private val ip: ByteArray, val port: Int) {
    fun bytes(): ByteArray = ip.copyOf()
    val host: String get() = ip.joinToString(".") { (it.toInt() and 0xff).toString() }
    override fun toString(): String = "$host:$port"
    override fun equals(other: Any?): Boolean = other is LanTarget && other.ip.contentEquals(ip) && other.port == port
    override fun hashCode(): Int = ip.contentHashCode() * 31 + port
}

object LanAddress {
    const val DEFAULT_PORT = 8080

    /**
     * "192.168.43.1", "192.168.43.1:8080", "http://192.168.43.1:8080/" (the sender's QR) → target, or
     * null for anything that is not a private LAN address. [allowLoopback] only for unit tests.
     */
    fun parse(text: String, allowLoopback: Boolean = false): LanTarget? {
        var s = text.trim()
        if (s.isEmpty() || s.length > 200) return null
        val scheme = s.substringBefore("://", "")
        if (s.contains("://")) {
            if (!scheme.equals("http", ignoreCase = true)) return null
            s = s.substringAfter("://")
        }
        val hostPort = s.substringBefore('/').substringBefore('?').substringBefore('#')
        if ('@' in hostPort) return null
        val host = hostPort.substringBefore(':')
        val portText = hostPort.substringAfter(':', "")
        val port = if (portText.isEmpty()) DEFAULT_PORT else portText.takeIf { it.length <= 5 && it.all(Char::isDigit) }?.toInt() ?: return null
        if (port !in 1..65535) return null
        val parts = host.split('.')
        if (parts.size != 4) return null
        val ip = ByteArray(4)
        for ((i, p) in parts.withIndex()) {
            if (p.isEmpty() || p.length > 3 || !p.all(Char::isDigit) || (p.length > 1 && p[0] == '0')) return null
            val v = p.toInt()
            if (v > 255) return null
            ip[i] = v.toByte()
        }
        return if (isPrivate(ip, allowLoopback)) LanTarget(ip, port) else null
    }

    /** 10/8, 172.16/12, 192.168/16 and link-local 169.254/16 (127/8 only when [allowLoopback]). */
    fun isPrivate(ip: ByteArray, allowLoopback: Boolean = false): Boolean {
        if (ip.size != 4) return false
        val a = ip[0].toInt() and 0xff
        val b = ip[1].toInt() and 0xff
        return when {
            a == 10 -> true
            a == 172 && b in 16..31 -> true
            a == 192 && b == 168 -> true
            a == 169 && b == 254 -> true
            a == 127 -> allowLoopback
            else -> false
        }
    }
}

class LanHttpException(val code: Int, message: String) : IOException(message)

/**
 * The receiving side of "Compartir OffArk" (F36): a minimal HTTP/1.1 GET client that can only talk to
 * a [LanTarget] (private LAN address, checked again right before connecting). No DNS, no redirects,
 * no proxies, no cleartext-policy exceptions needed (plain socket). Lives in org.offark.app.kit like
 * every piece of network code (KitNetworkIsolationTest).
 */
class LanHttpClient(
    private val allowLoopback: Boolean = false,
    private val connectTimeoutMs: Int = 6_000,
    private val readTimeoutMs: Int = 20_000,
) {
    class Response(val code: Int, val headers: Map<String, String>, val body: InputStream, private val socket: Socket) : Closeable {
        val contentLength: Long get() = headers["content-length"]?.toLongOrNull() ?: -1
        override fun close() { runCatching { socket.close() } }
    }

    private val pathRe = Regex("/[A-Za-z0-9._~/-]*")

    /** GET [path] from [target], from byte [from] (Range) when > 0. The caller closes the response. */
    fun get(target: LanTarget, path: String, from: Long = 0): Response {
        val ip = target.bytes()
        if (!LanAddress.isPrivate(ip, allowLoopback)) throw SecurityException("not a private LAN address")
        require(pathRe.matches(path) && ".." !in path) { "bad path" }
        val addr = InetAddress.getByAddress(ip) // literal bytes: no name lookup
        val socket = Socket()
        try {
            socket.soTimeout = readTimeoutMs
            socket.connect(InetSocketAddress(addr, target.port), connectTimeoutMs)
            val req = buildString {
                append("GET $path HTTP/1.1\r\nHost: ${target.host}:${target.port}\r\nUser-Agent: OffArk\r\nAccept-Encoding: identity\r\nConnection: close\r\n")
                if (from > 0) append("Range: bytes=$from-\r\n")
                append("\r\n")
            }
            socket.getOutputStream().apply { write(req.encodeToByteArray()); flush() }
            val input = BufferedInputStream(socket.getInputStream(), 64 * 1024)
            val head = readHead(input) ?: throw IOException("no response")
            val lines = head.split("\r\n", "\n").filter { it.isNotEmpty() }
            val status = lines.first().split(' ')
            if (status.size < 2 || !status[0].startsWith("HTTP/1.")) throw IOException("not HTTP")
            val code = status[1].toIntOrNull() ?: throw IOException("not HTTP")
            val headers = lines.drop(1).mapNotNull { l -> l.indexOf(':').takeIf { it > 0 }?.let { l.substring(0, it).trim().lowercase() to l.substring(it + 1).trim() } }.toMap()
            if (headers["transfer-encoding"]?.contains("chunked", true) == true) throw IOException("chunked not supported")
            val len = headers["content-length"]?.toLongOrNull()
            val body = if (len != null) Bounded(input, len) else input
            return Response(code, headers, body, socket)
        } catch (e: Throwable) {
            runCatching { socket.close() }
            throw e
        }
    }

    /** Small text body (the manifest), at most [max] bytes. */
    fun getText(target: LanTarget, path: String, max: Int): String = get(target, path).use { r ->
        if (r.code != 200) throw LanHttpException(r.code, "HTTP ${r.code}")
        if (r.contentLength > max) throw IOException("too large")
        val out = java.io.ByteArrayOutputStream()
        val buf = ByteArray(16 * 1024)
        while (true) {
            val n = r.body.read(buf)
            if (n < 0) break
            out.write(buf, 0, n)
            if (out.size() > max) throw IOException("too large")
        }
        out.toString(Charsets.UTF_8.name())
    }

    private fun readHead(input: InputStream): String? {
        val sb = StringBuilder()
        var last4 = 0
        while (sb.length < 16 * 1024) {
            val b = input.read()
            if (b < 0) return null
            sb.append(b.toChar())
            last4 = (last4 shl 8) or b
            if (last4 == 0x0d0a0d0a || sb.endsWith("\n\n")) return sb.toString()
        }
        return null
    }

    private class Bounded(private val input: InputStream, private var left: Long) : InputStream() {
        override fun read(): Int = if (left <= 0) -1 else input.read().also { if (it >= 0) left-- }
        override fun read(b: ByteArray, off: Int, len: Int): Int {
            if (left <= 0) return -1
            val n = input.read(b, off, minOf(len.toLong(), left).toInt())
            if (n > 0) left -= n
            return n
        }
    }
}
