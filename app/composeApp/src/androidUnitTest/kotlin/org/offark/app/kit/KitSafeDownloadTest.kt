package org.offark.app.kit

import com.sun.net.httpserver.HttpExchange
import com.sun.net.httpserver.HttpServer
import kotlinx.coroutines.runBlocking
import org.offark.app.kit.KitTestSupport.fixture
import java.io.File
import java.net.InetSocketAddress
import java.nio.file.Files
import java.security.MessageDigest
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.random.Random
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/**
 * F37 "descargas seguras": official mirrors and alternative sources in order, resume across mirrors,
 * hash and signer checks per copy, update planning, and the provenance record. Local HTTP server only.
 */
class KitSafeDownloadTest {
    private val body = Random(7).nextBytes(2 * 1024 * 1024 + 77)
    private val sha = MessageDigest.getInstance("SHA-256").digest(body).toHex()
    private val bad = body.copyOf().also { it[1000] = (it[1000] + 1).toByte() }

    private lateinit var server: HttpServer
    private lateinit var dir: File
    /** "<path> <Range or ->" of every GET, in order (HEAD size checks are left out). */
    private val log = CopyOnWriteArrayList<String>()
    /** Path -> what to answer. */
    private val routes = ConcurrentHashMap<String, (HttpExchange) -> Unit>()

    private val base get() = "http://127.0.0.1:${server.address.port}"
    private val http = KitHttp(readTimeoutMs = 2000, plainHttpHosts = setOf("127.0.0.1"))
    private val platform = object : KitPlatform { override val appVersionName = "0.1.0" }

    @BeforeTest
    fun setUp() {
        dir = Files.createTempDirectory("kitsafe").toFile()
        server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/") { ex ->
            if (ex.requestMethod == "GET") log += ex.requestURI.path + " " + (ex.requestHeaders.getFirst("Range") ?: "-")
            val h = routes[ex.requestURI.path]
            if (h == null) { ex.sendResponseHeaders(404, -1); ex.close() } else runCatching { h(ex) }.also { ex.close() }
        }
        server.start()
    }

    @AfterTest
    fun tearDown() { server.stop(0); dir.deleteRecursively() }

    /** Serves [data] with Range support; [cutAt] closes the connection after that many body bytes. */
    private fun serve(path: String, data: ByteArray, cutAt: Int = Int.MAX_VALUE, once: Boolean = false) {
        routes[path] = { ex ->
            if (once) routes.remove(path)
            val from = ex.requestHeaders.getFirst("Range")?.let { Regex("bytes=(\\d+)-").find(it)!!.groupValues[1].toInt() } ?: 0
            val len = data.size - from
            if (from > 0) {
                ex.responseHeaders.add("Content-Range", "bytes $from-${data.size - 1}/${data.size}")
                ex.sendResponseHeaders(206, len.toLong())
            } else ex.sendResponseHeaders(200, len.toLong())
            ex.responseBody.use { o -> o.write(data, from, minOf(len, cutAt)); o.flush() }
        }
    }

    private fun serveText(path: String, text: String) {
        routes[path] = { ex -> val b = text.toByteArray(); ex.sendResponseHeaders(200, b.size.toLong()); ex.responseBody.use { it.write(b) } }
    }

    private fun task(type: String = "zim", source: KitSource = KitSource.Kiwix("x", "test"), signers: List<String> = emptyList(),
                     alternates: List<KitAlternate> = emptyList(), match: String? = null) =
        KitTask("t", "t", type, "Test", null, false, body.size.toLong(), source, match, signers, alternates)

    private fun runner(catalog: KitCatalog = KitCatalog(), p: KitPlatform = platform, endpoints: KitEndpoints = KitEndpoints()) =
        KitRunner(http, FileKitStorage(dir), catalog, p, endpoints)

    // ------------------------------------------------------------------ parsers and catalogue
    @Test
    fun mirrorsByPrefixLongestFirstAndOnlyHttpsFromMeta4() {
        val c = KitTestSupport.catalog
        val url = "https://download.kiwix.org/zim/wikipedia/wikipedia_es_medicine_maxi_2026-10.zim"
        assertEquals(listOf(
            "https://dumps.wikimedia.org/other/kiwix/zim/wikipedia/wikipedia_es_medicine_maxi_2026-10.zim",
            "https://ftp.fau.de/kiwix/zim/wikipedia/wikipedia_es_medicine_maxi_2026-10.zim",
            "https://mirrors.dotsrc.org/kiwix/zim/wikipedia/wikipedia_es_medicine_maxi_2026-10.zim",
            "https://ftp.nluug.nl/pub/kiwix/zim/wikipedia/wikipedia_es_medicine_maxi_2026-10.zim",
        ), c.mirrorsOf(url))
        assertEquals(3, c.mirrorsOf("https://download.kiwix.org/zim/other/x.zim").size, "dumps.wikimedia.org only has Wikimedia projects")
        assertTrue(c.mirrorsOf("https://github.com/x").isEmpty())
        for ((k, v) in c.mirrors) assertTrue(k.startsWith("https://") && v.all { it.startsWith("https://") }, k)
        val m = KitSourceParsers.parseMeta4(fixture("knots.meta4").replace("<url location=\"us\" priority=\"7\">https://", "<url location=\"us\" priority=\"7\">http://"))
        assertEquals(7, m.urls.size, "a plain-HTTP mirror is dropped")
        assertTrue(m.urls.first().startsWith("https://mirror.download.kiwix.org/"), "priority order kept")
    }

    @Test
    fun fdroidApiAndProtomapsBuildsNewestFirst() {
        val a = KitSourceParsers.parseFdroidApi(fixture("fdroid-api-organicmaps.json"), "app.organicmaps", "https://f-droid.org")!!
        assertEquals("https://f-droid.org/repo/app.organicmaps_26111139.apk", a.url)
        assertEquals("2026.11.11-39-FDroid", a.versionName)
        assertEquals(null, KitSourceParsers.parseFdroidApi(fixture("fdroid-api-organicmaps.json"), "other.pkg", "https://f-droid.org"))
        val builds = KitSourceParsers.protomapsBuilds(fixture("protomaps-builds.json"))
        assertEquals("20261117.pmtiles", builds.first())
        assertEquals(builds.sortedDescending(), builds)
        val kiwixApk = KitSourceParsers.newest(KitSourceParsers.listingNames(fixture("kiwix-android-release.html")),
            Regex("""^org\.kiwix\.kiwixmobile\.standalone-v?(\d+(\.\d+)+)\.apk$""", RegexOption.IGNORE_CASE))
        assertNotNull(kiwixApk, "the Kiwix APK listing has the standalone APK")
        assertTrue(kiwixApk.first.startsWith("org.kiwix.kiwixmobile.standalone-"))
    }

    // ------------------------------------------------------------------ mirrors in order
    @Test
    fun goneThenTamperedThenGoodCopy() = runBlocking {
        serve("/m2/f.zim", bad)
        serve("/m3/f.zim", body)
        val r = runner()
        r.useResolved(listOf(KitRunner.Resolved(task(), "$base/main/f.zim", "zim/f.zim", body.size.toLong(), sha, "1", emptyList(),
            mirrors = listOf("$base/m2/f.zim", "$base/m3/f.zim"))))
        r.download()
        val f = r.files.single()
        assertEquals(KitFileStatus.DONE, f.status, f.message)
        assertEquals(1, f.rejected, "the altered copy was thrown away")
        assertEquals(listOf("/main/f.zim", "/m2/f.zim", "/m3/f.zim"), log.map { it.substringBefore(' ') }, "official first, then each mirror in order")
        assertContentEquals(body, File(dir, "zim/f.zim").readBytes())
        assertEquals("127.0.0.1", f.source)
    }

    @Test
    fun resumesOnTheNextMirrorWithRangeWhenTheHashChecksTheResult() = runBlocking {
        serve("/main/f.zim", body, cutAt = 700_000, once = true) // then 404
        serve("/m2/f.zim", body)
        val r = runner()
        r.useResolved(listOf(KitRunner.Resolved(task(), "$base/main/f.zim", "zim/f.zim", body.size.toLong(), sha, "1", emptyList(),
            mirrors = listOf("$base/m2/f.zim"))))
        r.download()
        assertEquals(KitFileStatus.DONE, r.files.single().status, r.files.single().message)
        val m2 = log.filter { it.startsWith("/m2/") }
        assertEquals(1, m2.size, "$log")
        assertTrue(m2.single().endsWith("bytes=700000-"), "continued where the first copy stopped: $log")
        assertContentEquals(body, File(dir, "zim/f.zim").readBytes())
    }

    @Test
    fun withoutAHashTwoCopiesAreNeverMixed() = runBlocking {
        serve("/main/f.zim", body, cutAt = 700_000, once = true)
        serve("/m2/f.zim", body)
        val r = runner()
        r.useResolved(listOf(KitRunner.Resolved(task(), "$base/main/f.zim", "zim/f.zim", body.size.toLong(), null, "1", emptyList(),
            mirrors = listOf("$base/m2/f.zim"))))
        r.download()
        assertEquals(KitFileStatus.DONE, r.files.single().status, r.files.single().message)
        assertEquals("/m2/f.zim -", log.first { it.startsWith("/m2/") }, "started from scratch: $log")
        assertContentEquals(body, File(dir, "zim/f.zim").readBytes())
    }

    @Test
    fun aMirrorWithAnotherSizeIsSkippedWithoutRetries() = runBlocking {
        serve("/main/f.zim", body.copyOf(body.size - 10))
        serve("/m2/f.zim", body)
        val r = runner()
        r.useResolved(listOf(KitRunner.Resolved(task(), "$base/main/f.zim", "zim/f.zim", body.size.toLong(), sha, "1", emptyList(),
            mirrors = listOf("$base/m2/f.zim"))))
        r.download()
        assertEquals(KitFileStatus.DONE, r.files.single().status, r.files.single().message)
        assertEquals(1, log.count { it.startsWith("/main/") }, "stale copy asked once: $log")
    }

    @Test
    fun everyCopyBadMeansFailedAndNothingKept() = runBlocking {
        serve("/main/f.zim", bad)
        serve("/m2/f.zim", bad)
        val r = runner()
        r.useResolved(listOf(KitRunner.Resolved(task(), "$base/main/f.zim", "zim/f.zim", body.size.toLong(), sha, "1", emptyList(),
            mirrors = listOf("$base/m2/f.zim"))))
        r.download()
        val f = r.files.single()
        assertEquals(KitFileStatus.FAILED, f.status)
        assertTrue(f.message.startsWith("SHA-256 mismatch"), f.message)
        assertEquals(3, f.rejected, "two copies, the last one tried twice")
        assertFalse(File(dir, "zim/f.zim").exists() || File(dir, "zim/f.zim.part").exists())
    }

    // ------------------------------------------------------------------ alternative sources
    private val pin = "ab".repeat(32)
    private fun signerPlatform(signerOf: (String) -> String?) = object : KitPlatform {
        override val appVersionName = "0.1.0"
        override fun apkFacts(storage: KitStorage, path: String, sha256: String) =
            KitManifest.ApkFacts("org.test", 1, "1", listOfNotNull(signerOf(sha256)))
    }

    @Test
    fun mainSourceGoneSoTheAlternativeListingIsUsed() = runBlocking {
        // GitHub API answers 404 (repo moved or deleted): the catalogue's `alt` listing is resolved instead.
        serveText("/rel/", """<a href="test-1.0.apk">x</a> <a href="test-1.2.apk">y</a>""")
        serve("/rel/test-1.2.apk", body)
        val alt = KitAlternate(KitSource.Listing("$base/rel/", "^test-(\\d+(\\.\\d+)+)\\.apk$"), listOf(pin))
        val t = task("apk", KitSource.Github("gone/repo", "\\.apk$"), listOf(pin), listOf(alt), match = "test")
        val r = runner(p = signerPlatform { if (it == sha) pin else null }, endpoints = KitEndpoints(githubApi = "$base/gh/"))
        r.resolve(KitPlan(KitRequest("custom"), listOf(t), emptyList()), marginBytes = 0)
        val f = r.files.single()
        assertEquals(KitFileStatus.PENDING, f.status, f.message)
        assertEquals("apk/test-1.2.apk", f.path)
        assertEquals("127.0.0.1", f.source, "the UI says it comes from another place")
        r.download()
        assertEquals(KitFileStatus.DONE, r.files.single().status, r.files.single().message)
        assertTrue(r.files.single().signerVerified)
        assertTrue(log.first().startsWith("/gh/repos/gone/repo/releases"), "main source first: $log")
    }

    @Test
    fun mainSourceResolvesButItsFileIsWrongSoTheAlternativeIsDownloaded() = runBlocking {
        // GitHub lists the asset but every copy is signed by someone else: never kept; the alternative is fetched.
        serveText("/gh/repos/o/r/releases", """[{"tag_name":"v1.2","draft":false,"prerelease":false,"assets":[{"name":"test-1.2.apk","state":"uploaded","size":${body.size},"browser_download_url":"$base/gh-dl/test-1.2.apk","digest":null}]}]""")
        serve("/gh-dl/test-1.2.apk", bad)
        serveText("/rel/", """<a href="test-1.2.apk">y</a>""")
        serve("/rel/test-1.2.apk", body)
        val alt = KitAlternate(KitSource.Listing("$base/rel/", "^test-(\\d+(\\.\\d+)+)\\.apk$"), listOf(pin))
        val t = task("apk", KitSource.Github("o/r", "\\.apk$"), listOf(pin), listOf(alt), match = "test")
        val r = runner(p = signerPlatform { if (it == sha) pin else "cd".repeat(32) }, endpoints = KitEndpoints(githubApi = "$base/gh/"))
        r.resolve(KitPlan(KitRequest("custom"), listOf(t), emptyList()), marginBytes = 0)
        assertEquals("", r.files.single().source, "main source resolved")
        r.download()
        val f = r.files.single()
        assertEquals(KitFileStatus.DONE, f.status, f.message)
        assertEquals(1, f.rejected)
        assertEquals("127.0.0.1", f.source)
        assertContentEquals(body, File(dir, "apk/test-1.2.apk").readBytes())
    }

    // ------------------------------------------------------------------ updates and provenance
    @Test
    fun updateOnlyWhatChangedKeepingTheOldFileUntilVerified() = runBlocking {
        File(dir, "zim").mkdirs()
        File(dir, "zim/test_2025-06.zim").writeText("old version")
        File(dir, "zim/same_2026-01.zim").writeBytes(body)
        // Kiwix main listing is down: the listing comes from the catalogue mirror; the hash still from Kiwix.
        routes["/kiwix/x/"] = { ex -> ex.sendResponseHeaders(503, -1) }
        serveText("/mirror/x/", """<a href="test_2025-06.zim">a</a> <a href="test_2026-01.zim">b</a> <a href="same_2026-01.zim">c</a>""")
        serveText("/kiwix/x/test_2026-01.zim.sha256", "$sha  test_2026-01.zim\n")
        serveText("/kiwix/x/same_2026-01.zim.sha256", "$sha  same_2026-01.zim\n")
        serve("/mirror/x/test_2026-01.zim", body)
        serve("/mirror/x/same_2026-01.zim", body)
        val catalog = KitCatalog(mirrors = mapOf("$base/kiwix/" to listOf("$base/mirror/")))
        val tasks = listOf(task(source = KitSource.Kiwix("x", "test")), task(source = KitSource.Kiwix("x", "same")).copy(key = "s", catalogId = "s"))
        val r = runner(catalog, endpoints = KitEndpoints(kiwix = "$base/kiwix/"))
        r.resolve(KitPlan(KitRequest("custom"), tasks, emptyList()), marginBytes = 0)
        val (upd, same) = r.files
        assertEquals(KitFileStatus.PENDING, upd.status, upd.message)
        assertTrue(upd.update && upd.verified, "$upd")
        assertEquals(KitFileStatus.PRESENT, same.status, "same version already there: not downloaded again")
        val summary = KitUpdateSummary.of(r.files)
        assertTrue(summary.isUpdate)
        assertEquals(KitUpdateSummary(updates = 1, added = 0, present = 1, bytes = body.size.toLong()), summary)

        // The old file stays while the new one downloads, and goes once it is verified.
        serve("/kiwix/x/test_2026-01.zim", body, cutAt = 500_000, once = true) // official copy breaks, then 404
        r.download()
        assertEquals(KitFileStatus.DONE, r.files.first().status, r.files.first().message)
        assertFalse(File(dir, "zim/test_2025-06.zim").exists(), "old version deleted after the new one was verified")
        assertContentEquals(body, File(dir, "zim/test_2026-01.zim").readBytes())
        assertEquals(0, log.count { it.startsWith("/mirror/x/same_") && !it.endsWith("bytes=0-0") }, "nothing fetched for what did not change (only its size asked): $log")

        // The verified hash and where it came from stay in the kit for later copies (phone to phone, USB to phone).
        r.writeManifest("custom")
        val prov = KitRunner.parseProvenance(File(dir, KitRunner.SOURCES_FILE).readText())
        assertEquals(sha, prov["zim/test_2026-01.zim"]?.sha256)
        assertEquals("sha256", prov["zim/test_2026-01.zim"]?.check)
        assertTrue(prov["zim/test_2026-01.zim"]!!.from.contains("/x/test_2026-01.zim"))
        assertTrue(File(dir, "offark-manifest.json").readText().contains(sha))
        assertFalse(File(dir, "offark-manifest.json").readText().contains(KitRunner.SOURCES_FILE), "hidden record is not a kit item")
    }

    @Test
    fun aRecentMapZoneIsKeptAndAnOldOneIsUpdated() = runBlocking {
        serveText("/pm/builds.json", """[{"key":"20261117.pmtiles"},{"key":"20261116.pmtiles"}]""")
        File(dir, "maps").mkdirs()
        val zone = KitZone("madrid-ciudad", "Madrid", listOf(-3.8, 40.36, -3.6, 40.5), 15)
        val t = KitTask("maps_zone:madrid-ciudad", "maps_zone", "pmtiles", "Madrid", "ODbL-1.0", false, 1000, KitSource.Protomaps(zone))
        val ep = KitEndpoints(protomapsBuilds = "$base/pm/builds.json", protomapsBase = "$base/pm/")
        File(dir, "maps/madrid-ciudad_2026-11-01.pmtiles").writeBytes(ByteArray(10))
        val r = runner(endpoints = ep)
        r.resolve(KitPlan(KitRequest("custom"), listOf(t), emptyList()), marginBytes = 0)
        assertEquals(KitFileStatus.PRESENT, r.files.single().status, "16 days old: kept")
        File(dir, "maps/madrid-ciudad_2026-11-01.pmtiles").renameTo(File(dir, "maps/madrid-ciudad_2026-08-01.pmtiles"))
        val r2 = runner(endpoints = ep)
        r2.resolve(KitPlan(KitRequest("custom"), listOf(t), emptyList()), marginBytes = 0)
        // Older than 30 days: a new cut is planned from the newest build, then the one before (both missing here).
        assertTrue(r2.files.single().status != KitFileStatus.PRESENT)
        assertTrue(log.any { it.startsWith("/pm/20261117.pmtiles") } && log.any { it.startsWith("/pm/20261116.pmtiles") }, "$log")
    }
}
