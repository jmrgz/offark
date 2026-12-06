package org.offark.app.kit.pc

import com.android.apksig.ApkSigner
import com.sun.net.httpserver.HttpExchange
import com.sun.net.httpserver.HttpServer
import org.offark.app.kit.KitTestSupport
import java.io.File
import java.net.InetSocketAddress
import java.security.KeyStore
import java.security.MessageDigest
import java.security.PrivateKey
import java.security.cert.X509Certificate
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArrayList
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/** Local HTTP server with Range support and a request log (JDK com.sun.net.httpserver). */
class FakeHttp : AutoCloseable {
    val server: HttpServer = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
    val routes = ConcurrentHashMap<String, (HttpExchange) -> Unit>()
    /** "<path> <Range or ->" of every GET. */
    val log = CopyOnWriteArrayList<String>()
    val base get() = "http://127.0.0.1:${server.address.port}"

    init {
        server.createContext("/") { ex ->
            if (ex.requestMethod == "GET") log += ex.requestURI.path + " " + (ex.requestHeaders.getFirst("Range") ?: "-")
            val h = routes[ex.requestURI.path]
            if (h == null) { ex.sendResponseHeaders(404, -1); ex.close() } else runCatching { h(ex) }.also { ex.close() }
        }
        server.start()
    }

    fun bytes(path: String, data: ByteArray) {
        routes[path] = { ex ->
            val m = ex.requestHeaders.getFirst("Range")?.let { Regex("bytes=(\\d+)-(\\d*)").find(it) }
            val from = m?.groupValues?.get(1)?.toLong() ?: 0L
            val to = m?.groupValues?.get(2)?.takeIf { it.isNotEmpty() }?.toLong()?.coerceAtMost(data.size - 1L) ?: (data.size - 1L)
            val len = (to - from + 1).coerceAtLeast(0)
            if (ex.requestMethod == "HEAD") { ex.responseHeaders.add("Content-Length", data.size.toString()); ex.sendResponseHeaders(200, -1) }
            else {
                if (m != null) {
                    ex.responseHeaders.add("Content-Range", "bytes $from-$to/${data.size}")
                    ex.sendResponseHeaders(206, len)
                } else ex.sendResponseHeaders(200, data.size.toLong())
                ex.responseBody.use { it.write(data, from.toInt(), len.toInt()) }
            }
        }
    }

    fun text(path: String, t: String) = bytes(path, t.toByteArray())

    override fun close() = server.stop(0)
}

object PcTestSupport {
    fun sha256(b: ByteArray) = MessageDigest.getInstance("SHA-256").digest(b).joinToString("") { "%02x".format(it) }

    class Key(val key: PrivateKey, val cert: X509Certificate) { val certSha256 get() = sha256(cert.encoded) }

    /** A throwaway signing key, made with the JDK's keytool (no extra library). */
    fun signingKey(dir: File, alias: String = "test"): Key {
        val ks = File(dir, "$alias.p12")
        val keytool = File(System.getProperty("java.home"), "bin/" + if (File.separatorChar == '\\') "keytool.exe" else "keytool")
        val (code, out) = KitTestSupport.run(keytool.path, "-genkeypair", "-alias", alias, "-keyalg", "RSA", "-keysize", "2048",
            "-validity", "3650", "-dname", "CN=OffArk test $alias", "-storetype", "PKCS12", "-keystore", ks.path,
            "-storepass", "testpass", "-keypass", "testpass")
        check(code == 0) { out }
        val store = KeyStore.getInstance("PKCS12").apply { ks.inputStream().use { load(it, "testpass".toCharArray()) } }
        return Key(store.getKey(alias, "testpass".toCharArray()) as PrivateKey, store.getCertificate(alias) as X509Certificate)
    }

    /** A small APK-shaped zip signed with [key] (v1+v2+v3, as apksigner does). */
    fun signedApk(dir: File, key: Key, name: String = "app.apk", payload: String = "hello",
                  packageName: String = "org.offark.test", versionCode: Int = 12, versionName: String = "1.2"): File {
        val raw = File(dir, "$name.unsigned")
        ZipOutputStream(raw.outputStream()).use { z ->
            z.putNextEntry(ZipEntry("AndroidManifest.xml")); z.write(binaryManifest(packageName, versionCode, versionName)); z.closeEntry()
            z.putNextEntry(ZipEntry("classes.dex")); z.write(payload.toByteArray()); z.closeEntry()
            z.putNextEntry(ZipEntry("res/raw/a.txt")); z.write(ByteArray(4096) { (it % 251).toByte() }); z.closeEntry()
        }
        val out = File(dir, name)
        val signer = ApkSigner.SignerConfig.Builder("test", key.key, listOf(key.cert)).build()
        ApkSigner.Builder(listOf(signer)).setInputApk(raw).setOutputApk(out).setMinSdkVersion(26).build().sign()
        raw.delete()
        return out
    }

    /**
     * A minimal binary AndroidManifest.xml (Android's compiled XML, written by hand from the format):
     * <manifest package=… android:versionCode=… android:versionName=…><uses-sdk android:minSdkVersion="26"/></manifest>
     */
    fun binaryManifest(pkg: String, versionCode: Int, versionName: String): ByteArray {
        val strings = listOf("versionCode", "versionName", "minSdkVersion", "package", "manifest", "uses-sdk",
            "http://schemas.android.com/apk/res/android", pkg, versionName)
        val ids = intArrayOf(0x0101021b, 0x0101021c, 0x0101020c)
        val android = 6
        fun le(vararg v: Int, size: Int = 4) = java.nio.ByteBuffer.allocate(v.size * size).order(java.nio.ByteOrder.LITTLE_ENDIAN)
            .apply { v.forEach { if (size == 4) putInt(it) else putShort(it.toShort()) } }.array()
        fun u16(vararg v: Int) = le(*v, size = 2)
        // String pool (UTF-8)
        val data = java.io.ByteArrayOutputStream(); val offsets = mutableListOf<Int>()
        for (s in strings) { offsets += data.size(); val b = s.toByteArray(); data.write(s.length); data.write(b.size); data.write(b); data.write(0) }
        while (data.size() % 4 != 0) data.write(0)
        val poolHeader = 28; val poolSize = poolHeader + 4 * strings.size + data.size()
        val pool = u16(0x0001, poolHeader) + le(poolSize, strings.size, 0, 0x100, poolHeader + 4 * strings.size, 0) +
            le(*offsets.toIntArray()) + data.toByteArray()
        val resMap = u16(0x0180, 8) + le(8 + 4 * ids.size) + le(*ids)
        fun attr(ns: Int, name: Int, raw: Int, type: Int, value: Int) = le(ns, name, raw) + u16(8) + byteArrayOf(0, type.toByte()) + le(value)
        fun start(name: Int, attrs: List<ByteArray>): ByteArray {
            val body = le(-1, name) + u16(20, 20, attrs.size, 0, 0, 0) + attrs.fold(ByteArray(0)) { a, b -> a + b }
            return u16(0x0102, 16) + le(16 + body.size, 1, -1) + body
        }
        fun end(name: Int) = u16(0x0103, 16) + le(24, 1, -1, -1, name)
        val xml = start(4, listOf(attr(android, 0, -1, 0x10, versionCode), attr(android, 1, 8, 0x03, 8), attr(-1, 3, 7, 0x03, 7))) +
            start(5, listOf(attr(android, 2, -1, 0x10, 26))) + end(5) + end(4)
        val body = pool + resMap + xml
        return u16(0x0003, 8) + le(8 + body.size) + body
    }
}
