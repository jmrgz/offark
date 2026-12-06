package org.offark.app.kit

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import java.io.File
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Real end-to-end run on a PC (JVM), opt-in because it downloads ~40 MB:
 *   OFFARK_KIT_NET=1 [PMTILES=<go-pmtiles>] [OFFARK_KIT_OUT=<folder to keep>] ./gradlew :composeApp:testDebugUnitTest --tests '*KitLiveIntegrationTest*'
 * Resolves real sources (Kiwix listing + meta4, Protomaps builds.json, GitHub, F-Droid, OsmAnd listing),
 * downloads zimgit-knots_en (pausing and resuming it half way), cuts a map zone from the Protomaps
 * planet, writes the manifest, and compares the zone tile by tile with `pmtiles extract`.
 */
class KitLiveIntegrationTest {
    private val enabled = System.getenv("OFFARK_KIT_NET") == "1"
    private val platform = object : KitPlatform { override val appVersionName = "0.1.0" }

    @Test
    fun resolveEverySourceOfTheCatalogue(): Unit = runBlocking {
        if (!enabled) return@runBlocking println("OFFARK_KIT_NET not set: live test skipped")
        val dir = Files.createTempDirectory("kitlive").toFile()
        val zone = KitZone("madrid-ciudad", "Madrid (ciudad)", listOf(-3.80, 40.36, -3.60, 40.50), 14)
        val plan = KitPlanner.plan(KitTestSupport.catalog, KitRequest("completo", setOf("es", "en"), listOf(zone), include = setOf("gutenberg_en_tech")))
        val r = KitRunner(KitHttp(), FileKitStorage(dir), KitTestSupport.catalog, platform)
        val t0 = System.currentTimeMillis()
        r.resolve(plan.copy(tasks = plan.tasks.filter { it.source != KitSource.Self }))
        println("resolved ${r.files.size} files in ${System.currentTimeMillis() - t0} ms")
        for (f in r.files) println("  %-20s %-11s %12d %-5s %-12s %s".format(f.key.take(20), f.status, f.size, if (f.verified) "sha" else "-", f.version.take(12), f.path + " " + f.message))
        val unresolved = r.files.filter { it.status == KitFileStatus.UNRESOLVED }
        assertTrue(unresolved.isEmpty(), "unresolved: $unresolved")
        dir.deleteRecursively()
    }

    /** Exact size of every catalogue map region (catalog/manifest.yaml `size_mb`), from the newest Protomaps build. */
    @Test
    fun mapRegionSizes(): Unit = runBlocking {
        if (!enabled) return@runBlocking println("OFFARK_KIT_NET not set: live test skipped")
        val http = KitHttp()
        val key = KitSourceParsers.latestProtomapsBuild(http.text(KitSourceParsers.PROTOMAPS_BUILDS))!!
        val src = HttpRangeSource(http, KitSourceParsers.PROTOMAPS_BASE + key)
        for (r in KitTestSupport.catalog.mapRegions) {
            val z = KitZone(r.name, r.title, r.bbox, r.maxzoom)
            val plan = PmtilesExtractPlan.plan(src, if (z.isWorld) null else z.bbox, 0, z.maxzoom)
            println("REGION %-22s z%-2d %10.1f MB".format(r.name, r.maxzoom, plan.totalSize / 1e6))
        }
    }

    @Test
    fun downloadPauseResumeExtractAndManifest(): Unit = runBlocking {
        if (!enabled) return@runBlocking println("OFFARK_KIT_NET not set: live test skipped")
        val out = System.getenv("OFFARK_KIT_OUT")?.let { File(it, "OffArk").apply { deleteRecursively(); mkdirs() } }
            ?: Files.createTempDirectory("kitlive").toFile()
        val storage = FileKitStorage(out)
        val zone = KitZone("madrid-centro", "Madrid centro", listOf(-3.72, 40.40, -3.68, 40.43), 14)
        val plan = KitPlanner.plan(KitTestSupport.catalog, KitRequest("none", setOf("en"), listOf(zone), include = setOf("knots_en", "maps_zone")))
        assertEquals(listOf("knots_en", "maps_zone:madrid-centro"), plan.tasks.map { it.key })

        val r = KitRunner(KitHttp(), storage, KitTestSupport.catalog, platform)
        r.resolve(plan)
        r.files.forEach { println("  ${it.key}: ${it.status} ${it.path} ${it.size} B sha=${it.verified} ${it.version}") }
        assertTrue(r.files.all { it.status == KitFileStatus.PENDING })

        // Pause after ~5 MB, then resume with a new runner (as after the app was closed)
        val t0 = System.currentTimeMillis()
        val job = async(Dispatchers.IO) { r.download() }
        val zim = r.files.first().path
        while (storage.size("$zim.part") < 5_000_000 && !job.isCompleted) delay(50)
        job.cancel(); runCatching { job.await() }
        val kept = storage.size("$zim.part")
        println("paused with $kept bytes of $zim")
        assertTrue(kept > 0)

        val r2 = KitRunner(KitHttp(), storage, KitTestSupport.catalog, platform)
        r2.resolve(plan)
        assertEquals(kept, r2.files.first().done, "the resume starts where the pause left it")
        r2.download()
        val secs = (System.currentTimeMillis() - t0) / 1000.0
        r2.files.forEach { println("  ${it.key}: ${it.status} ${it.done}/${it.size} ${it.message}") }
        assertTrue(r2.files.all { it.status == KitFileStatus.DONE })
        println("downloaded %.1f MB in %.1f s".format(r2.files.sumOf { it.size } / 1e6, secs))

        val result = r2.writeManifest("custom")
        println(result.json)
        assertEquals(2, result.itemCount)

        // Zone: compare with go-pmtiles extract of the same bbox, tile by tile
        val map = File(out, r2.files.last().path)
        val cli = KitTestSupport.pmtilesCli()
        if (cli != null) {
            PmtilesExtractTest.pmtilesVerify(map)
            val key = Regex("_(\\d{4})-(\\d{2})-(\\d{2})").find(map.name)!!.destructured.toList().joinToString("")
            val ref = File(out.parentFile, "go-${map.name}")
            val (code, log) = KitTestSupport.run(cli, "extract", "https://build.protomaps.com/$key.pmtiles", ref.absolutePath,
                "--bbox=${zone.bbox.joinToString(",")}", "--maxzoom=${zone.maxzoom}")
            println(log.lines().takeLast(6).joinToString("\n"))
            assertEquals(0, code, log)
            val a = PmtilesReader(FileRangeSource(map)); val b = PmtilesReader(FileRangeSource(ref))
            println("ours: ${map.length()} B, ${a.header.addressedTiles} tiles, ${a.header.tileContents} contents; go-pmtiles: ${ref.length()} B, ${b.header.addressedTiles} tiles, ${b.header.tileContents} contents")
            val eb = b.entries()
            var compared = 0
            for (i in 0 until eb.size) for (k in 0 until eb.runs[i]) {
                val (z, x, y) = Pmtiles3.idToZxy(eb.ids[i] + k)
                assertContentEquals(b.tile(z, x, y), a.tile(z, x, y), "tile $z/$x/$y")
                compared++
            }
            assertEquals(b.header.addressedTiles, a.header.addressedTiles)
            println("all $compared tiles of go-pmtiles' extract are identical in ours")
            if (System.getenv("OFFARK_KIT_OUT") == null) ref.delete()
        }
        if (System.getenv("OFFARK_KIT_OUT") == null) out.deleteRecursively()
    }
}
