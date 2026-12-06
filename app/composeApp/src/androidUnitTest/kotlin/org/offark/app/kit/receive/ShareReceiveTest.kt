package org.offark.app.kit.receive

import kotlinx.coroutines.runBlocking
import org.offark.app.kit.share.LocalShareServer
import org.offark.app.kit.share.ShareCatalog
import org.offark.app.kit.share.ShareSource
import org.offark.app.share.ShareItem
import org.offark.app.share.ShareManifest
import org.offark.app.share.ShareManifests
import java.io.File
import java.nio.file.Files
import java.security.MessageDigest
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** "Recibir de otro móvil" (F36): LAN-only client, resume, SHA-256, against the real server on loopback. */
class ShareReceiveTest {
    private val dir = Files.createTempDirectory("offark-recv").toFile()
    private val data = ByteArray(700_000) { ((it * 31) % 251).toByte() }
    private val src = File(dir, "wiki.zim").apply { writeBytes(data) }
    private val sha = MessageDigest.getInstance("SHA-256").digest(data).joinToString("") { "%02x".format(it) }
    private val item = ShareItem("kit-zim-wiki", "kit", "zim", "Wiki", "wiki.zim", data.size.toLong(), sha, path = "zim/wiki.zim")
    private var served = listOf(ShareSource(item, "application/octet-stream", ShareCatalog.fileOpener(src)))
    private val server = LocalShareServer({ "<html></html>" }, { ShareManifests.encode(ShareManifest(version = "1", items = served.map { it.item })) }, { served })
    private val client = LanHttpClient(allowLoopback = true, connectTimeoutMs = 2_000, readTimeoutMs = 5_000)

    @AfterTest
    fun cleanup() { server.stop(); dir.deleteRecursively() }

    private fun target(): LanTarget = assertNotNull(LanAddress.parse("127.0.0.1:${server.start(0, loopbackOnly = true)}", allowLoopback = true))

    @Test
    fun onlyPrivateLanAddressesAreAccepted() {
        for (ok in listOf("192.168.43.1", "192.168.43.1:8080", "http://192.168.43.1:8080/", "HTTP://10.0.0.7:9000", "172.16.0.1", "172.31.255.254:1", "169.254.1.2", " 192.168.1.20:8080/x?y "))
            assertNotNull(LanAddress.parse(ok), ok)
        assertEquals(8080, LanAddress.parse("192.168.43.1")!!.port)
        assertEquals("10.0.0.7:9000", LanAddress.parse("http://10.0.0.7:9000")!!.toString())
        for (bad in listOf(
            "8.8.8.8", "1.1.1.1:80", "172.32.0.1", "172.15.0.1", "100.64.0.1", "192.169.0.1", "0.0.0.0", "255.255.255.255",
            "127.0.0.1", "localhost", "offark.org", "example.com:8080", "https://192.168.1.1/", "ftp://192.168.1.1", "file:///etc/passwd",
            "192.168.1.1@8.8.8.8", "user@192.168.1.1", "192.168.1", "192.168.1.1.5", "192.168.1.256", "0300.0250.1.1", "192.168.01.1",
            "0xC0.168.1.1", "3232235777", "[fd00::1]", "192.168.1.1:0", "192.168.1.1:65536", "192.168.1.1:abc", "", "   ",
        )) assertNull(LanAddress.parse(bad), bad)
        assertNotNull(LanAddress.parse("127.0.0.1:1", allowLoopback = true))
        assertFalse(LanAddress.isPrivate(byteArrayOf(8, 8, 8, 8)))
        assertFalse(LanAddress.isPrivate(byteArrayOf(127, 0, 0, 1)))
    }

    @Test
    fun theClientRefusesNonLanTargetsEvenIfBuiltByHand() {
        // The constructor is internal; even so, get() checks the address again before connecting.
        val public = LanTarget(byteArrayOf(8, 8, 8, 8), 80)
        assertFailsWith<SecurityException> { LanHttpClient().get(public, "/offark-share.json") }
        val loop = LanTarget(byteArrayOf(127, 0, 0, 1), 9)
        assertFailsWith<SecurityException> { LanHttpClient().get(loop, "/offark-share.json") }
        assertFailsWith<IllegalArgumentException> { client.get(LanTarget(byteArrayOf(192.toByte(), 168.toByte(), 0, 1), 9), "http://evil/") }
    }

    @Test
    fun readsTheManifestAndDownloadsWithHashCheck() = runBlocking {
        val t = target()
        val m = assertIs<ShareManifests.Parsed.Ok>(ShareManifests.parse(client.getText(t, ShareManifests.PATH, ShareManifests.MAX_BYTES))).manifest
        assertEquals(listOf(item), m.items)
        val sink = FileSink(File(dir, "out/wiki.zim.part"))
        var last = 0L
        val got = ShareDownloader(client, retryDelayMs = 10).fetch(t, m.items.single(), sink) { last = it }
        assertEquals(sha, got)
        assertEquals(data.size.toLong(), last)
        assertContentEquals(data, sink.file.readBytes())
    }

    @Test
    fun resumesACutDownload() = runBlocking {
        val t = target()
        val sink = FileSink(File(dir, "out/wiki.zim.part"))
        sink.file.parentFile.mkdirs()
        sink.file.writeBytes(data.copyOf(300_000)) // what arrived before the cut
        val starts = mutableListOf<Long>()
        val got = ShareDownloader(client, retryDelayMs = 10).fetch(t, item, sink) { if (starts.isEmpty()) starts += it }
        assertEquals(sha, got)
        assertEquals(300_000L, starts.first())
        assertContentEquals(data, sink.file.readBytes())
    }

    @Test
    fun aDamagedFileIsDiscarded() = runBlocking {
        val t = target()
        val sink = FileSink(File(dir, "out/wiki.zim.part"))
        sink.file.parentFile.mkdirs()
        sink.file.writeBytes(ByteArray(300_000)) // wrong bytes before the cut
        val e = assertFailsWith<ReceiveException> { ShareDownloader(client, retryDelayMs = 10).fetch(t, item, sink) }
        assertEquals(ReceiveException.Reason.HASH, e.reason)
        assertFalse(sink.file.exists())
        // Again from zero: fine.
        assertEquals(sha, ShareDownloader(client, retryDelayMs = 10).fetch(t, item, sink))
    }

    @Test
    fun anItemNoLongerOfferedIsGone() = runBlocking {
        val t = target()
        served = emptyList()
        val e = assertFailsWith<ReceiveException> { ShareDownloader(client, retryDelayMs = 10).fetch(t, item, FileSink(File(dir, "x.part"))) }
        assertEquals(ReceiveException.Reason.GONE, e.reason)
        assertTrue(!File(dir, "x.part").exists() || File(dir, "x.part").length() == 0L)
    }

    @Test
    fun aDeadSenderEndsAsCut() = runBlocking {
        val t = target()
        server.stop()
        val e = assertFailsWith<ReceiveException> { ShareDownloader(client, retryDelayMs = 1).fetch(t, item, FileSink(File(dir, "y.part"))) }
        assertEquals(ReceiveException.Reason.CUT, e.reason)
    }
}
