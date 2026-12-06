package org.offark.app.kit

import com.sun.net.httpserver.HttpServer
import kotlinx.coroutines.runBlocking
import org.offark.app.kit.KitTestSupport.catalog
import org.offark.app.maps.relief.ReliefData
import java.io.File
import java.net.InetSocketAddress
import java.nio.file.Files
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Relief (F5) in "Preparar Mi kit" and "Descargar mi zona": the catalogue item, the plan (only when asked,
 * never for the world), the extract from Mapterhorn's planet.pmtiles (local server here) and the manifest.
 */
class KitReliefTest {
    private lateinit var server: HttpServer
    private lateinit var dir: File
    private lateinit var archive: ByteArray
    private val http = KitHttp(readTimeoutMs = 2000, plainHttpHosts = setOf("127.0.0.1"))
    private val platform = object : KitPlatform { override val appVersionName = "0.1.0" }
    private val base get() = "http://127.0.0.1:${server.address.port}"

    @BeforeTest
    fun setUp() {
        dir = Files.createTempDirectory("kitrelief").toFile()
        archive = PmtilesExtractTest.syntheticArchive(8).readBytes()
        server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/planet.pmtiles") { ex ->
            val m = ex.requestHeaders.getFirst("Range")?.let { Regex("bytes=(\\d+)-(\\d*)").find(it) }
            val from = m?.groupValues?.get(1)?.toInt() ?: 0
            val to = m?.groupValues?.get(2)?.takeIf { it.isNotEmpty() }?.toInt()?.coerceAtMost(archive.size - 1) ?: (archive.size - 1)
            val len = to - from + 1
            if (m != null) {
                ex.responseHeaders.add("Content-Range", "bytes $from-$to/${archive.size}")
                ex.sendResponseHeaders(206, if (ex.requestMethod == "HEAD") -1 else len.toLong())
            } else ex.sendResponseHeaders(200, if (ex.requestMethod == "HEAD") -1 else archive.size.toLong())
            if (ex.requestMethod != "HEAD") ex.responseBody.use { it.write(archive, from, len) }
            ex.close()
        }
        server.start()
    }

    @AfterTest
    fun tearDown() { server.stop(0); dir.deleteRecursively() }

    private val madrid = catalog.region("madrid-ciudad")!!.let { KitZone(it.name, it.title, it.bbox, it.maxzoom) }
    private val world = KitZone("mundo", "Mundo", listOf(-180.0, -85.0, 180.0, 85.0), 8)

    @Test
    fun reliefIsOptionalAndNeverForTheWorld() {
        val item = catalog.item(KitManifest.RELIEF_ITEM)!!
        assertEquals("mapterhorn", item.source)
        assertTrue(item.perRegion && item.profiles.isEmpty(), "in no pack: only when asked")
        assertEquals(ReliefData.LICENSE, item.license)
        assertTrue(catalog.mirrorsOf(ReliefData.URL).single().startsWith("https://data.source.coop/"), "official mirror")

        for (p in catalog.profiles.keys) {
            val plan = KitPlanner.plan(catalog, KitRequest(p, setOf("es", "en"), listOf(madrid)))
            assertTrue(plan.tasks.none { it.catalogId == item.id }, "not in $p by default")
        }
        val plan = KitPlanner.plan(catalog, KitRequest("esencial", setOf("es", "en"), listOf(madrid, world), include = setOf(item.id)))
        val relief = plan.tasks.filter { it.catalogId == item.id }
        assertEquals(listOf("maps_relief:madrid-ciudad"), relief.map { it.key })
        val src = relief.single().source as KitSource.Mapterhorn
        assertEquals("madrid-ciudad-relieve", src.zone.name)
        assertEquals(12, src.zone.maxzoom)
        assertEquals(madrid.bbox, src.zone.bbox)
        assertTrue(relief.single().estimatedBytes!! in 1_000_000..10_000_000, "≈3 MB measured")
        assertTrue(relief.single().title.endsWith("(relieve)"))
    }

    @Test
    fun onlyTheReliefForAZoneAlreadyOnThePhone() {
        // "Añadir relieve" in the zone manager: MapDownload asks for the relief and leaves the map out.
        val req = KitRequest("custom", emptySet(), listOf(madrid), exclude = setOf("maps_zone"), include = setOf(KitManifest.RELIEF_ITEM))
        assertEquals(listOf("maps_relief:madrid-ciudad"), KitPlanner.plan(catalog, req).tasks.map { it.key })
        val both = KitRequest("custom", emptySet(), listOf(madrid), include = setOf("maps_zone", KitManifest.RELIEF_ITEM))
        assertEquals(setOf("maps_zone:madrid-ciudad", "maps_relief:madrid-ciudad"), KitPlanner.plan(catalog, both).tasks.map { it.key }.toSet())
    }

    @Test
    fun extractedFromThePlanetAndKeptOnceThere() = runBlocking {
        val zone = KitZone("pueblo-relieve", "Pueblo (relieve)", listOf(-4.1, 40.6, -3.9, 40.75), 7)
        val t = KitTask("maps_relief:pueblo", "maps_relief", "pmtiles", "Pueblo (relieve)", ReliefData.LICENSE, false, 1000, KitSource.Mapterhorn(zone))
        val ep = KitEndpoints(relief = "$base/planet.pmtiles")
        val r = KitRunner(http, FileKitStorage(dir), KitCatalog(), platform, ep)
        r.resolve(KitPlan(KitRequest("custom"), listOf(t), emptyList()), marginBytes = 0)
        val f = r.files.single()
        assertEquals(KitFileStatus.PENDING, f.status, f.message)
        assertTrue(Regex("maps/pueblo-relieve_\\d{4}-\\d{2}-\\d{2}\\.pmtiles").matches(f.path), f.path)
        r.download()
        val out = File(dir, f.path)
        assertEquals(f.size, out.length())
        val h = Pmtiles3.parseHeader(out.readBytes().copyOf(Pmtiles3.HEADER_LEN))
        assertEquals(7, h.maxZoom)
        // A copy cut on another day stays: elevation does not change.
        out.renameTo(File(dir, "maps/pueblo-relieve_2025-01-01.pmtiles"))
        val r2 = KitRunner(http, FileKitStorage(dir), KitCatalog(), platform, ep)
        r2.resolve(KitPlan(KitRequest("custom"), listOf(t), emptyList()), marginBytes = 0)
        assertEquals(KitFileStatus.PRESENT, r2.files.single().status)
    }

    @Test
    fun manifestKnowsReliefFiles() {
        assertEquals(KitManifest.RELIEF_ITEM, KitManifest.matchCatalog("maps/madrid-ciudad-relieve_2026-11-19.pmtiles", "pmtiles", catalog.items)?.id)
        assertEquals("maps_zone", KitManifest.matchCatalog("maps/madrid-ciudad_2026-11-17.pmtiles", "pmtiles", catalog.items)?.id)
    }
}
