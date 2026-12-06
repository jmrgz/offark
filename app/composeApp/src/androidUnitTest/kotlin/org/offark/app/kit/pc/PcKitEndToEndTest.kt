package org.offark.app.kit.pc

import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import org.offark.app.kit.CatalogItem
import org.offark.app.kit.FileKitStorage
import org.offark.app.kit.KitCatalog
import org.offark.app.kit.KitEndpoints
import org.offark.app.kit.KitHttp
import org.offark.app.kit.KitManifest
import org.offark.app.kit.KitPlatform
import org.offark.app.kit.KitProfile
import org.offark.app.kit.KitRunner
import org.offark.app.kit.KitStorage
import org.offark.app.kit.MapRegion
import org.offark.app.kit.PmtilesExtractTest
import org.offark.app.zim.ZimTestWriter
import org.offark.app.zim.ZimTextFormat
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.PrintStream
import java.nio.file.Files
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * The PC kit builder end to end, through its command line: a fake catalogue and a local HTTP server
 * standing for Kiwix, GitHub and the Protomaps builds. Writes a small kit to a temp folder, checks the
 * downloads, signatures, provenance, the full-text index of the ZIM and that the manifest is exactly the
 * one the phone would write for the same folder; then "Actualizar kit" (nothing changed / a newer ZIM).
 */
class PcKitEndToEndTest {
    private lateinit var http: FakeHttp
    private lateinit var dir: File
    private lateinit var key: PcTestSupport.Key
    private lateinit var apk: File
    private lateinit var offark: File
    private lateinit var catalogFile: File

    private val env get() = PcEnv(
        KitHttp(readTimeoutMs = 5000, plainHttpHosts = setOf("127.0.0.1")),
        KitEndpoints(kiwix = "${http.base}/kiwix/", githubApi = "${http.base}/gh/", protomapsBuilds = "${http.base}/pm/builds.json", protomapsBase = "${http.base}/pm/"),
        online = { true },
    )

    private fun zim(articles: Int, tag: String): ByteArray {
        val w = ZimTestWriter()
        w.meta("Language", "spa")
        w.meta("Title", "Biblioteca de prueba $tag")
        for (i in 0 until articles) w.html("articulo_$i", "Artículo $i",
            "<h2>Agua</h2><p>Para potabilizar el agua hierve el agua durante un minuto, artículo $i $tag.</p><h2>Fuego</h2><p>Encender fuego con yesca seca.</p>")
        w.main = 'C' to "articulo_0"
        return w.build()
    }

    @BeforeTest
    fun setUp() {
        http = FakeHttp()
        dir = Files.createTempDirectory("pckit").toFile()
        key = PcTestSupport.signingKey(dir)
        apk = PcTestSupport.signedApk(dir, key, "testapp-1.2.apk")
        offark = PcTestSupport.signedApk(dir, key, "offark-release.apk", payload = "offark", packageName = "org.offark.app", versionName = "0.3.0")
        val catalog = KitCatalog(
            profiles = mapOf("esencial" to KitProfile(1.0)),
            items = listOf(
                CatalogItem("testlib_es", "zim", lang = "es", category = "saber", profiles = listOf("esencial"), name = "testlib_es_all",
                    title = "Biblioteca de prueba", license = "CC0-1.0", kiwixDir = "x", sizeGb = 0.001),
                CatalogItem("testlib_en", "zim", lang = "en", profiles = listOf("esencial"), name = "testlib_en_all", title = "Test library (EN)",
                    license = "CC0-1.0", kiwixDir = "x"),
                CatalogItem("offark_apk", "apk", category = "apps", profiles = listOf("esencial"), title = "OffArk", match = "^offark",
                    packageName = "org.offark.app", license = "Apache-2.0", source = "self"),
                CatalogItem("testapp_apk", "apk", category = "apps", profiles = listOf("esencial"), title = "Test app", match = "testapp",
                    license = "MIT", source = "github", repo = "o/r", asset = "testapp.*\\.apk$", signerSha256 = listOf(key.certSha256)),
                CatalogItem("maps_world_basic", "pmtiles", category = "mapas", profiles = listOf("esencial"), name = "mundo-basico",
                    title = "Mundo (básico)", maxzoom = 6, license = "ODbL-1.0", source = "protomaps"),
                CatalogItem("maps_zone", "pmtiles", category = "mapas", profiles = listOf("esencial"), perRegion = true, maxzoom = 15,
                    license = "ODbL-1.0", source = "protomaps"),
            ),
            mapRegions = listOf(MapRegion("mundo-basico", "Mundo (básico)", listOf(-180.0, -85.0, 180.0, 85.0), 6, 45.0)),
        )
        catalogFile = File(dir, "catalog.json").apply { writeText(Json.encodeToString(KitCatalog.serializer(), catalog)) }

        val z = zim(30, "oct")
        http.text("/kiwix/x/", """<a href="testlib_es_all_2026-09.zim">a</a> <a href="testlib_es_all_2026-10.zim">b</a>""")
        http.bytes("/kiwix/x/testlib_es_all_2026-10.zim", z)
        http.text("/kiwix/x/testlib_es_all_2026-10.zim.sha256", PcTestSupport.sha256(z) + "  testlib_es_all_2026-10.zim\n")
        val apkBytes = apk.readBytes()
        http.text("/gh/repos/o/r/releases", """[{"tag_name":"v1.2","draft":false,"prerelease":false,"assets":[{"name":"testapp-1.2.apk","state":"uploaded","size":${apkBytes.size},"browser_download_url":"${http.base}/dl/testapp-1.2.apk","digest":"sha256:${PcTestSupport.sha256(apkBytes)}"}]}]""")
        http.bytes("/dl/testapp-1.2.apk", apkBytes)
        http.text("/pm/builds.json", """[{"key":"20261116.pmtiles"},{"key":"20261117.pmtiles"}]""")
        http.bytes("/pm/20261117.pmtiles", PmtilesExtractTest.syntheticArchive(maxZoom = 6).readBytes())
    }

    @AfterTest
    fun tearDown() { http.close(); dir.deleteRecursively() }

    private fun cli(vararg args: String): Pair<Int, String> {
        val out = ByteArrayOutputStream()
        val code = PcKitCli.run(args.toList() + listOf("--catalogo", catalogFile.path, "--lang", "es"), PrintStream(out, true, "UTF-8"), null, env, installHook = false)
        return code to out.toString("UTF-8")
    }

    private val kit get() = File(dir, "usb/OffArk")

    /** Body downloads (size probes "bytes=0-0" left out). */
    private fun downloads() = http.log.filter { l -> listOf(".zim ", ".apk ", ".pmtiles ").any { it in l } && !l.endsWith("bytes=0-0") }

    @Test
    fun preparesAKitLikeThePhoneAndUpdatesIt() {
        val (code, log) = cli(File(dir, "usb").path, "--perfil", "esencial", "--idiomas", "es", "--zona", "pueblo=-4.1,40.6,-3.9,40.75:6",
            "--apk-offark", offark.path, "--si")
        assertEquals(0, code, log)
        val names = kit.walkTopDown().filter { it.isFile }.map { it.relativeTo(kit).invariantSeparatorsPath }.toSet()
        for (p in listOf("zim/testlib_es_all_2026-10.zim", "zim/testlib_es_all_2026-10.zim" + ZimTextFormat.SUFFIX, "apk/testapp-1.2.apk",
            "apk/offark-0.3.0.apk", "maps/mundo-basico_2026-11-17.pmtiles", "maps/pueblo_2026-11-17.pmtiles", KitManifest.FILE_NAME,
            KitManifest.HASH_CACHE, KitRunner.SOURCES_FILE, PcSaved.FILE)) assertTrue(p in names, "$p missing in $names\n$log")
        assertFalse(names.any { it.endsWith(".part") || it.startsWith(".offark-work") }, "$names")
        assertFalse(names.any { "testlib_en" in it }, "English library left out by --idiomas es")
        assertTrue("firma comprobada" in log && ", comprobado" in log, log)
        assertTrue("Búsqueda lista" in log, log)

        // The full-text index is valid for that exact ZIM
        assertTrue(PcIndexes(kit, PcConsole(PrintStream(ByteArrayOutputStream()), true)).scan().all { it.state == PcIndexes.State.READY })

        // Provenance: what vouched for each download
        val sources = KitRunner.parseProvenance(File(kit, KitRunner.SOURCES_FILE).readText())
        assertEquals("sha256", sources["zim/testlib_es_all_2026-10.zim"]?.check)
        assertEquals("sha256", sources["apk/testapp-1.2.apk"]?.check)
        assertEquals("self", sources["apk/offark-0.3.0.apk"]?.check)

        // Manifest: exactly what the phone writes for the same folder (only "generated" and "builder" differ)
        val manifest = File(kit, KitManifest.FILE_NAME).readText()
        assertTrue("\"builder\": \"offark-builder-pc " in manifest, manifest)
        assertTrue("\"profile\": \"esencial\"" in manifest, manifest)
        assertTrue(key.certSha256 in manifest, "APK signer in the manifest")
        val phone = File(dir, "phone/OffArk").apply { parentFile.mkdirs() }
        kit.copyRecursively(phone)
        File(phone, KitManifest.FILE_NAME).delete()
        val phonePlatform = object : KitPlatform {
            override val appVersionName = "0.1.0"
            // What PackageManager reads on the phone, for these test APKs
            override fun apkFacts(storage: KitStorage, path: String, sha256: String) = storage.readablePath(path)?.let { PcApk.facts(File(it)) }
        }
        val phoneJson = runBlocking { KitRunner(KitHttp(), FileKitStorage(phone), KitCatalog.parse(catalogFile.readText()), phonePlatform).writeManifest("esencial").json }
        fun norm(s: String) = s.lines().filterNot { it.trimStart().startsWith("\"generated\"") || it.trimStart().startsWith("\"builder\"") }
        assertEquals(norm(phoneJson), norm(manifest))

        // "Actualizar kit" with nothing new: nothing downloaded, the index is not rebuilt
        val idx = File(kit, "zim/testlib_es_all_2026-10.zim" + ZimTextFormat.SUFFIX)
        val idxTime = idx.lastModified()
        val before = downloads().size
        val (code2, log2) = cli(kit.path, "--actualizar", "--si")
        assertEquals(0, code2, log2)
        assertEquals(before, downloads().size, "nothing downloaded again:\n${downloads()}")
        assertTrue("ya está" in log2, log2)
        assertEquals(idxTime, idx.lastModified())

        // A newer library is published: only it is fetched; the old one and its index go, a new index is built
        val z2 = zim(40, "nov")
        http.text("/kiwix/x/", """<a href="testlib_es_all_2026-10.zim">b</a> <a href="testlib_es_all_2026-11.zim">c</a>""")
        http.bytes("/kiwix/x/testlib_es_all_2026-11.zim", z2)
        http.text("/kiwix/x/testlib_es_all_2026-11.zim.sha256", PcTestSupport.sha256(z2) + "  testlib_es_all_2026-11.zim\n")
        val (code3, log3) = cli(kit.path, "--actualizar", "--si")
        assertEquals(0, code3, log3)
        assertTrue("actualizar" in log3, log3)
        assertEquals(listOf("/kiwix/x/testlib_es_all_2026-11.zim -"), downloads().drop(before), log3)
        assertFalse(File(kit, "zim/testlib_es_all_2026-10.zim").exists())
        assertFalse(idx.exists(), "the old index goes with its ZIM")
        assertTrue(File(kit, "zim/testlib_es_all_2026-11.zim" + ZimTextFormat.SUFFIX).isFile)
        assertTrue("testlib_es_all_2026-11.zim" in File(kit, KitManifest.FILE_NAME).readText())
    }

    @Test
    fun anApkWithAnotherSignerIsNeverKept() {
        val other = PcTestSupport.signingKey(dir, "other")
        val bad = PcTestSupport.signedApk(dir, other, "testapp-1.3.apk").readBytes()
        http.text("/gh/repos/o/r/releases", """[{"tag_name":"v1.3","draft":false,"prerelease":false,"assets":[{"name":"testapp-1.3.apk","state":"uploaded","size":${bad.size},"browser_download_url":"${http.base}/dl/testapp-1.3.apk","digest":"sha256:${PcTestSupport.sha256(bad)}"}]}]""")
        http.bytes("/dl/testapp-1.3.apk", bad)
        val (code, log) = cli(File(dir, "usb").path, "--perfil", "esencial", "--idiomas", "es", "--sin-mapa-mundo", "--sin-indices", "--si")
        assertEquals(PcKitJob.EXIT_PARTIAL, code, log)
        assertTrue("Falló: Test app" in log && "firma" in log, log)
        assertFalse(File(kit, "apk/testapp-1.3.apk").exists())
        assertFalse(File(kit, "apk/testapp-1.3.apk.part").exists())
        assertTrue(File(kit, "zim/testlib_es_all_2026-10.zim").isFile, "the rest is still done")
    }

    @Test
    fun dryRunWritesNothing() {
        val (code, log) = cli(File(dir, "usb").path, "--perfil", "esencial", "--simular")
        assertEquals(0, code, log)
        assertTrue("Por descargar" in log && "Simulación" in log, log)
        assertTrue("falta el instalador de OffArk" in log, log)
        assertFalse(File(dir, "usb").exists(), "a dry run creates nothing")
    }
}
