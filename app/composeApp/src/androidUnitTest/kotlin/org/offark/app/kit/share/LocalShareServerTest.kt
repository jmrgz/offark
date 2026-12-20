package org.offark.app.kit.share

import org.offark.app.share.ShareItem
import org.offark.app.share.ShareManifest
import org.offark.app.share.ShareManifests
import java.io.ByteArrayOutputStream
import java.io.File
import java.net.InetAddress
import java.net.Socket
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** The local download page of "Compartir OffArk" (F36), on loopback. Test code may use client sockets. */
class LocalShareServerTest {
    private val apk = File.createTempFile("offark", ".apk").apply { writeBytes(ByteArray(200_000) { (it % 251).toByte() }) }
    private val zone = File.createTempFile("zone", ".pmtiles").apply { writeBytes(ByteArray(150_000) { (it % 13).toByte() }) }
    private var downloads = mutableListOf<String>()
    private val appSrc = ShareCatalog.appSource(apk, "offark-9.9.apk")
    private val zoneSrc = ShareSource(ShareItem("map-zona", "map", "pmtiles", "Zona", "zona.pmtiles", zone.length()), "application/octet-stream", ShareCatalog.fileOpener(zone))
    @Volatile private var served = listOf(appSrc)
    private val server = LocalShareServer(
        { "<html>hola</html>" },
        { ShareManifests.encode(ShareManifest(version = "9.9", items = served.map { it.item })) },
        { served },
    ) { downloads += it.id }

    @AfterTest
    fun tearDown() { server.stop(); apk.delete(); zone.delete() }

    private fun request(port: Int, raw: String): Pair<String, ByteArray> {
        Socket(InetAddress.getLoopbackAddress(), port).use { s ->
            s.getOutputStream().write(raw.toByteArray()); s.getOutputStream().flush()
            val all = ByteArrayOutputStream().also { s.getInputStream().copyTo(it) }.toByteArray()
            val split = (0 until all.size - 3).first { all[it] == '\r'.code.toByte() && all[it + 1] == '\n'.code.toByte() && all[it + 2] == '\r'.code.toByte() && all[it + 3] == '\n'.code.toByte() }
            return String(all, 0, split) to all.copyOfRange(split + 4, all.size)
        }
    }

    @Test
    fun webPagesAnswerOtherAddressesOnly() {
        val seen = mutableListOf<LocalWebRequest>()
        val web = LocalShareServer({ "<html>hola</html>" }, { "{}" }, { served }, web = { r ->
            seen += r
            when (r.target) {
                "/l/" -> LocalWebReply(200, "text/html; charset=utf-8", "libros".toByteArray())
                "/l" -> LocalWebReply(302, "text/plain", ByteArray(0), location = "/l/\r\nX-Bad: 1")
                "/l/a.png" -> LocalWebReply(200, "image/png", byteArrayOf(1, 2, 3), cacheable = true)
                else -> null
            }
        })
        try {
            val port = web.start(preferredPort = 0, loopbackOnly = true)
            assertEquals("<html>hola</html>", String(request(port, "GET / HTTP/1.1\r\n\r\n").second), "the share page comes first")
            assertContentEquals(apk.readBytes(), request(port, "GET /d/app HTTP/1.1\r\n\r\n").second, "and the offered files")
            val (h1, b1) = request(port, "GET /l/?q=agua+fr%C3%ADa HTTP/1.1\r\nSec-Fetch-Dest: document\r\n\r\n")
            assertTrue(h1.startsWith("HTTP/1.1 200") && "no-store" in h1, h1)
            assertEquals("libros", String(b1))
            assertEquals("q=agua+fr%C3%ADa", seen.last().query)
            assertTrue(seen.last().document)
            val (h2, _) = request(port, "GET /l HTTP/1.1\r\n\r\n")
            assertTrue(h2.startsWith("HTTP/1.1 302") && "Location: /l/X-Bad: 1" in h2 && "\r\nX-Bad" !in h2, "no header injection: $h2")
            val (h3, b3) = request(port, "GET /l/a.png HTTP/1.1\r\nAccept: image/*\r\n\r\n")
            assertTrue("image/png" in h3 && "max-age=3600" in h3, h3)
            assertContentEquals(byteArrayOf(1, 2, 3), b3)
            assertFalse(seen.last().document)
            assertTrue(request(port, "GET /nada HTTP/1.1\r\n\r\n").first.startsWith("HTTP/1.1 404"))
        } finally { web.stop() }
    }

    @Test
    fun servesThePageTheManifestAndTheApk() {
        val port = server.start(preferredPort = 0, loopbackOnly = true)
        assertTrue(server.running && port > 0)

        val (h1, b1) = request(port, "GET / HTTP/1.1\r\nHost: x\r\n\r\n")
        assertTrue(h1.startsWith("HTTP/1.1 200"), h1)
        assertTrue("text/html" in h1)
        assertEquals("<html>hola</html>", String(b1))

        val (hm, bm) = request(port, "GET /offark-share.json HTTP/1.1\r\n\r\n")
        assertTrue(hm.startsWith("HTTP/1.1 200") && "application/json" in hm, hm)
        val m = (ShareManifests.parse(String(bm)) as ShareManifests.Parsed.Ok).manifest
        assertEquals(listOf("app"), m.items.map { it.id })

        for (path in listOf("/offark-9.9.apk", "/d/app")) {
            val (h2, b2) = request(port, "GET $path HTTP/1.1\r\n\r\n")
            assertTrue(h2.startsWith("HTTP/1.1 200"), h2)
            assertTrue("application/vnd.android.package-archive" in h2 && "Content-Length: 200000" in h2 && "attachment" in h2 && "Accept-Ranges: bytes" in h2)
            assertContentEquals(apk.readBytes(), b2)
        }
        Thread.sleep(100)
        assertEquals(listOf("app", "app"), downloads)

        val (h3, b3) = request(port, "HEAD /offark-9.9.apk HTTP/1.1\r\n\r\n")
        assertTrue(h3.startsWith("HTTP/1.1 200")); assertEquals(0, b3.size)

        assertTrue(request(port, "POST / HTTP/1.1\r\nContent-Length: 0\r\n\r\n").first.startsWith("HTTP/1.1 405"))
        assertTrue(request(port, "garbage\r\n\r\n").first.startsWith("HTTP/1.1 400"))
        assertEquals(2, downloads.size)
    }

    @Test
    fun onlyChosenItemsAreServedByIdNeverByPath() {
        val port = server.start(preferredPort = 0, loopbackOnly = true)
        // Not chosen yet: 404.
        assertTrue(request(port, "GET /d/map-zona HTTP/1.1\r\n\r\n").first.startsWith("HTTP/1.1 404"))
        served = listOf(appSrc, zoneSrc)
        val (h, b) = request(port, "GET /d/map-zona HTTP/1.1\r\n\r\n")
        assertTrue(h.startsWith("HTTP/1.1 200"), h)
        assertContentEquals(zone.readBytes(), b)
        val traversal = listOf(
            "/../../etc/passwd", "/offark-9.9.apk/..", "/data", "/%2e%2e/x", "/OFFARK-9.9.APK", "/d/../d/app", "/d/MAP-ZONA",
            "/d/map-zona/../app", "/d/" + zone.name, "/" + zone.name, zone.absolutePath, "/d/", "/d", "/d/%2e%2e", "/files/plans/plan.enc",
            "/shared_prefs/offark.xml", "/maps/zones.json", "/d/map-zona%00", "/d/./app",
        )
        for (path in traversal) assertTrue(request(port, "GET $path HTTP/1.1\r\n\r\n").first.startsWith("HTTP/1.1 404"), path)
        // Unticked again: gone.
        served = listOf(appSrc)
        assertTrue(request(port, "GET /d/map-zona HTTP/1.1\r\n\r\n").first.startsWith("HTTP/1.1 404"))
    }

    @Test
    fun rangesResumeACutDownload() {
        val port = server.start(preferredPort = 0, loopbackOnly = true)
        val (h, b) = request(port, "GET /d/app HTTP/1.1\r\nRange: bytes=150000-\r\n\r\n")
        assertTrue(h.startsWith("HTTP/1.1 206"), h)
        assertTrue("Content-Range: bytes 150000-199999/200000" in h && "Content-Length: 50000" in h, h)
        assertContentEquals(apk.readBytes().copyOfRange(150_000, 200_000), b)
        assertTrue(request(port, "GET /d/app HTTP/1.1\r\nRange: bytes=200000-\r\n\r\n").first.startsWith("HTTP/1.1 416"))
        assertTrue(request(port, "GET /d/app HTTP/1.1\r\nRange: bytes=0-\r\n\r\n").first.startsWith("HTTP/1.1 200"))
        assertEquals(0L, LocalShareServer.parseRangeStart("bytes=-500", 1000))
        assertEquals(10L, LocalShareServer.parseRangeStart("bytes=10-20", 1000))
        assertEquals(null, LocalShareServer.parseRangeStart("bytes=1000-", 1000))
    }

    @Test
    fun stopsAndRestarts() {
        val p = server.start(preferredPort = 0, loopbackOnly = true)
        server.stop()
        assertFalse(server.running)
        val p2 = server.start(preferredPort = 0, loopbackOnly = true)
        assertTrue(server.running && p2 > 0)
        assertTrue(request(p2, "GET / HTTP/1.0\r\n\r\n").first.startsWith("HTTP/1.1 200"))
        assertTrue(p > 0)
    }

    @Test
    fun acceptsOnlyLocalNetworkClients() {
        fun a(s: String) = InetAddress.getByName(s) // literal addresses: no DNS lookup
        listOf("127.0.0.1", "192.168.43.12", "10.0.0.5", "172.20.1.1", "169.254.3.4", "::1", "fe80::1", "fd12:3456::1")
            .forEach { assertTrue(LocalShareServer.isLocalAddress(a(it)), it) }
        listOf("8.8.8.8", "172.32.0.1", "100.64.0.1", "2001:4860:4860::8888", "1.1.1.1")
            .forEach { assertFalse(LocalShareServer.isLocalAddress(a(it)), it) }
        assertFalse(LocalShareServer.isLocalAddress(null))
    }
}

class LocalShareServerPostTest {
    @Test
    fun aSmallFormReachesTheWebPagesAndABigOneDoesNot() {
        var got: org.offark.app.kit.share.LocalWebRequest? = null
        val server = LocalShareServer({ "" }, { "{}" }, { emptyList() }, web = { r ->
            if (r.target.startsWith("/c/")) { got = r; LocalWebReply(303, "text/html", ByteArray(0), "/c/", cookies = listOf("ofk_name=Ana; Path=/c/")) } else null
        })
        val out = java.io.ByteArrayOutputStream()
        val body = "a=b"
        server.handle(java.io.ByteArrayInputStream("POST /c/x HTTP/1.1\r\nContent-Length: ${body.length}\r\nContent-Type: application/x-www-form-urlencoded\r\n\r\n$body".toByteArray()), out, "192.168.1.9")
        val head = out.toString()
        kotlin.test.assertTrue(head.startsWith("HTTP/1.1 303"), head)
        kotlin.test.assertTrue("Set-Cookie: ofk_name=Ana; Path=/c/" in head)
        kotlin.test.assertEquals("a=b", got!!.body!!.decodeToString())
        kotlin.test.assertEquals("192.168.1.9", got!!.remote)
        val big = java.io.ByteArrayOutputStream()
        server.handle(java.io.ByteArrayInputStream("POST /c/x HTTP/1.1\r\nContent-Length: ${LocalShareServer.MAX_BODY + 1}\r\n\r\n".toByteArray()), big)
        kotlin.test.assertTrue(big.toString().startsWith("HTTP/1.1 413"))
        val none = java.io.ByteArrayOutputStream()
        server.handle(java.io.ByteArrayInputStream("POST /c/x HTTP/1.1\r\n\r\n".toByteArray()), none)
        kotlin.test.assertTrue(none.toString().startsWith("HTTP/1.1 411"))
    }
}

class LocalAddressesTest {
    @Test
    fun mobileDataAndVpnInterfacesAreNotOffered() {
        listOf("wlan0", "wlan1", "ap0", "swlan0", "eth0", "rndis0", "usb0").forEach { kotlin.test.assertTrue(LocalShareServer.servesNeighbours(it), it) }
        listOf("rmnet_data0", "rmnet1", "ccmni0", "v4-rmnet_data0", "clat4", "tun0", "ppp0", "dummy0", null).forEach { kotlin.test.assertFalse(LocalShareServer.servesNeighbours(it), "$it") }
    }
}
