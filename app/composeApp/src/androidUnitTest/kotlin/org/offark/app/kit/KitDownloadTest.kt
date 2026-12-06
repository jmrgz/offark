package org.offark.app.kit

import com.sun.net.httpserver.HttpServer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import java.io.File
import java.net.InetSocketAddress
import java.nio.file.Files
import java.security.MessageDigest
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicInteger
import kotlin.random.Random
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** Downloader against a tiny local HTTP server (JDK com.sun.net.httpserver, no extra dependency). */
class KitDownloadTest {
    private val body = Random(42).nextBytes(3 * 1024 * 1024 + 123)
    private val sha = MessageDigest.getInstance("SHA-256").digest(body).toHex()
    private lateinit var server: HttpServer
    private lateinit var dir: File
    private val ranges = CopyOnWriteArrayList<String>()
    /** Requests that will be cut after this many body bytes (one value per request, consumed in order). */
    private val drops = CopyOnWriteArrayList<Int>()
    private val ignoreRange = AtomicInteger(0)
    private val slowMs = AtomicInteger(0)

    private val base get() = "http://127.0.0.1:${server.address.port}"
    private val http = KitHttp(readTimeoutMs = 2000, plainHttpHosts = setOf("127.0.0.1"))
    private val platform = object : KitPlatform { override val appVersionName = "0.1.0" }

    @BeforeTest
    fun setUp() {
        dir = Files.createTempDirectory("kit").toFile()
        server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/redirect") { ex ->
            ex.responseHeaders.add("Location", "/file"); ex.sendResponseHeaders(302, -1); ex.close()
        }
        server.createContext("/file") { ex ->
            val range = ex.requestHeaders.getFirst("Range")
            ranges += range ?: "-"
            var from = 0
            if (range != null && ignoreRange.get() == 0) from = Regex("bytes=(\\d+)-").find(range)!!.groupValues[1].toInt()
            else if (range != null) ignoreRange.decrementAndGet()
            val len = body.size - from
            if (from > 0) {
                ex.responseHeaders.add("Content-Range", "bytes $from-${body.size - 1}/${body.size}")
                ex.sendResponseHeaders(206, len.toLong())
            } else ex.sendResponseHeaders(200, len.toLong())
            val cut = if (drops.isNotEmpty()) drops.removeAt(0) else Int.MAX_VALUE
            runCatching {
                ex.responseBody.use { o ->
                    var p = from
                    while (p < body.size) {
                        val n = minOf(64 * 1024, body.size - p)
                        if (p - from + n > cut) { o.write(body, p, cut - (p - from)); o.flush(); throw java.io.IOException("drop") }
                        o.write(body, p, n); p += n
                        if (slowMs.get() > 0) Thread.sleep(slowMs.get().toLong())
                    }
                }
            }
            ex.close()
        }
        server.start()
    }

    @AfterTest
    fun tearDown() { server.stop(0); dir.deleteRecursively() }

    private fun resolved(path: String = "zim/test_2026-01.zim", sha256: String? = sha, url: String = "$base/file", replaces: List<String> = emptyList()) =
        KitRunner.Resolved(KitTask("t", "t", "zim", "Test", null, false, body.size.toLong(), KitSource.Kiwix("x", "test")),
            url, path, body.size.toLong(), sha256, "2026-01", replaces)

    private fun runner(storage: KitStorage = FileKitStorage(dir)) = KitRunner(http, storage, KitCatalog(), platform)

    @Test
    fun downloadsVerifiesAndRenames() = runBlocking {
        File(dir, "zim").mkdirs(); File(dir, "zim/test_2025-06.zim").writeText("old")
        val r = runner()
        r.useResolved(listOf(resolved(url = "$base/redirect", replaces = listOf("zim/test_2025-06.zim"))))
        r.download()
        assertEquals(KitFileStatus.DONE, r.files.single().status, r.files.single().message)
        assertContentEquals(body, File(dir, "zim/test_2026-01.zim").readBytes())
        assertFalse(File(dir, "zim/test_2026-01.zim.part").exists())
        assertFalse(File(dir, "zim/test_2025-06.zim").exists(), "older version replaced")
        assertEquals(body.size.toLong(), r.doneBytes)
    }

    /** OsmAnd publishes no hash: the catalogue pins its signer certificate, and an APK signed by anyone else is not kept. */
    @Test
    fun pinnedApkSignerIsChecked() = runBlocking {
        val good = "d192f4fffff2fae37f2821e4ca44f4cbe2483e7ffa24a8472043f685dd5bed27"
        fun apkTask() = KitTask("osmand_apk", "osmand_apk", "apk", "OsmAnd", "GPL-3.0", false, body.size.toLong(),
            KitSource.Listing("$base/", "x"), signers = listOf(good))
        for ((signer, ok) in listOf(good to true, "00".repeat(32) to false, null to false)) {
            val seen = mutableListOf<String>()
            val p = object : KitPlatform {
                override val appVersionName = "0.1.0"
                override fun apkFacts(storage: KitStorage, path: String, sha256: String): KitManifest.ApkFacts? {
                    seen += path
                    return signer?.let { KitManifest.ApkFacts("net.osmand", 1, "5.5.0", listOf(it)) }
                }
            }
            val r = KitRunner(http, FileKitStorage(dir), KitCatalog(), p)
            r.useResolved(listOf(KitRunner.Resolved(apkTask(), "$base/file", "apk/net.osmand-5.5.0.apk", body.size.toLong(), null, "5.5.0", emptyList())))
            r.download()
            val f = r.files.single()
            assertEquals(listOf("apk/net.osmand-5.5.0.apk.part"), seen, "checked before it gets its final name")
            if (ok) {
                assertEquals(KitFileStatus.DONE, f.status, f.message)
                assertTrue(f.signerVerified)
                assertTrue(File(dir, "apk/net.osmand-5.5.0.apk").isFile)
            } else {
                assertEquals(KitFileStatus.FAILED, f.status)
                assertTrue(f.message.startsWith("signature"), f.message)
                assertFalse(f.signerVerified)
                assertFalse(File(dir, "apk/net.osmand-5.5.0.apk").exists() || File(dir, "apk/net.osmand-5.5.0.apk.part").exists(), "a wrong APK is never kept")
            }
            File(dir, "apk").deleteRecursively()
        }
    }

    @Test
    fun resumesFromPartWithRange() = runBlocking {
        File(dir, "zim").mkdirs()
        File(dir, "zim/test_2026-01.zim.part").writeBytes(body.copyOf(1_000_000))
        val r = runner()
        r.useResolved(listOf(resolved()))
        assertEquals(1_000_000L, r.files.single().done)
        r.download()
        assertEquals(KitFileStatus.DONE, r.files.single().status, r.files.single().message)
        assertEquals(listOf("bytes=1000000-"), ranges)
        assertContentEquals(body, File(dir, "zim/test_2026-01.zim").readBytes())
    }

    @Test
    fun retriesDroppedConnectionsFromWhereTheyStopped() = runBlocking {
        drops += listOf(500_000, 700_000)
        val r = runner()
        r.useResolved(listOf(resolved()))
        r.download()
        assertEquals(KitFileStatus.DONE, r.files.single().status, r.files.single().message)
        assertEquals(3, ranges.size)
        assertEquals("-", ranges[0])
        assertTrue(ranges[1].startsWith("bytes=") && ranges[2].startsWith("bytes="), "$ranges")
        assertContentEquals(body, File(dir, "zim/test_2026-01.zim").readBytes())
    }

    @Test
    fun serverIgnoringRangeRestartsFromZero() = runBlocking {
        File(dir, "zim").mkdirs()
        File(dir, "zim/test_2026-01.zim.part").writeBytes(ByteArray(800_000) { 7 }) // garbage: must be thrown away
        ignoreRange.set(1)
        val r = runner()
        r.useResolved(listOf(resolved(sha256 = null)))
        r.download()
        assertEquals(KitFileStatus.DONE, r.files.single().status)
        assertContentEquals(body, File(dir, "zim/test_2026-01.zim").readBytes())
    }

    @Test
    fun shaMismatchFailsAndLeavesNothing() = runBlocking {
        val r = runner()
        r.useResolved(listOf(resolved(sha256 = "0".repeat(64))))
        r.download()
        val f = r.files.single()
        assertEquals(KitFileStatus.FAILED, f.status)
        assertTrue(f.message.startsWith("SHA-256 mismatch"), f.message)
        assertEquals(2, ranges.size, "one retry from scratch")
        assertFalse(File(dir, "zim/test_2026-01.zim").exists()); assertFalse(File(dir, "zim/test_2026-01.zim.part").exists())
    }

    @Test
    fun pauseKeepsThePartAndResumeFinishes() = runBlocking {
        slowMs.set(30)
        val r = runner()
        r.useResolved(listOf(resolved()))
        val job = async(Dispatchers.IO) { r.download() }
        val part = File(dir, "zim/test_2026-01.zim.part")
        while (part.length() < 300_000) delay(20)
        job.cancel(); runCatching { job.await() }
        val kept = part.length()
        assertTrue(kept in 300_000 until body.size, "kept $kept")
        slowMs.set(0)
        val r2 = runner()
        r2.useResolved(listOf(resolved()))
        r2.download()
        assertEquals(KitFileStatus.DONE, r2.files.single().status, r2.files.single().message)
        assertTrue(ranges.last().startsWith("bytes="), "resumed with Range: $ranges")
        assertContentEquals(body, File(dir, "zim/test_2026-01.zim").readBytes())
    }

    @Test
    fun filesThatDoNotFitAreLeftOutInOrder() {
        val small = object : KitStorage by FileKitStorage(dir) { override fun freeBytes() = 5L * 1024 * 1024 }
        val r = runner(small)
        r.useResolved(listOf(resolved("zim/a_2026-01.zim"), resolved("zim/b_2026-01.zim")).mapIndexed { i, x ->
            KitRunner.Resolved(x.task.copy(key = "k$i"), x.url, x.path, x.size, x.sha256, x.version, x.replaces)
        })
        r.fitInFreeSpace(marginBytes = 0)
        assertEquals(listOf(KitFileStatus.PENDING, KitFileStatus.NO_SPACE), r.files.map { it.status })
    }
}
