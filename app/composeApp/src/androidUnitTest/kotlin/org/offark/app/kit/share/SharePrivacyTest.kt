package org.offark.app.kit.share

import org.offark.app.kit.FileKitStorage
import org.offark.app.kit.KitTestSupport
import org.offark.app.maps.INTERNAL_VOLUME
import org.offark.app.maps.MapZone
import org.offark.app.share.MineGpx
import org.offark.app.share.MineSelection
import org.offark.app.share.MyThings
import org.offark.app.share.PickedFiles
import org.offark.app.share.ShareForbidden
import org.offark.app.share.ShareItem
import org.offark.app.share.ShareManifest
import org.offark.app.share.ShareManifests
import org.offark.app.share.SharePolicy
import org.offark.app.maps.mine.MyPoint
import org.offark.app.maps.mine.PointType
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.file.Files
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * F36, privacy first: the content the Wi-Fi page can offer is built only from the map zone index and
 * the shareable files of Mi kit, whatever files sit next to it. Personal things ("Mis cosas": my routes
 * and points as GPX, files picked from the phone) are allowed ONLY when the user selects them one by
 * one (MyThingsTest covers the selection rules). The forbidden set — PIN/lock data, identity keys,
 * message stores (mine and the mule's), settings and backups — stays impossible to serve: the share
 * code never reads those stores, and picked files inside app storage are refused.
 */
class SharePrivacyTest {
    private val root = Files.createTempDirectory("offark-share").toFile()

    @AfterTest
    fun cleanup() { root.deleteRecursively() }

    private fun file(rel: String, size: Int = 10): File = File(root, rel).apply { parentFile.mkdirs(); writeBytes(ByteArray(size) { 1 }) }

    @Test
    fun miKitOffersOnlyLibrariesMapsAppsAndModels() {
        val kitDir = File(root, "OffArk")
        val shareable = listOf("zim/wikipedia_es_medicine_2026-10.zim", "maps/madrid_2026-11-17.pmtiles", "apk/kiwix.apk", "ai/model.gguf", "maps/spain.obf")
        val personal = listOf(
            "mi-plan.json", "plans/mi_plan-salud-familia.enc", "messages/inbox.db", "maps/mis-puntos.gpx", "maps/ruta.kml", "pin.txt",
            "backup/offark-backup.zip", "docs/ficha-medica.pdf", "notas.txt", "zim/wiki.zim.part", ".offark-hashcache.json",
            "offark-manifest.json", ".hidden/x.zim", "lang/es.lang", "fotos/familia.jpg", "shared_prefs/offark.xml",
        )
        (shareable + personal).forEach { file("OffArk/$it") }
        val kit = FileKitStorage(kitDir)
        val sources = ShareCatalog.kitSources(kit.list(), null) { p, off -> kit.openRead(p).also { it.skip(off) } }
        assertEquals(shareable.sorted(), sources.map { it.item.path }.sorted())
        assertTrue(sources.all { SharePolicy.isValid(it.item) && it.item.kind == SharePolicy.KIND_KIT })
        assertEquals(sources.size, sources.map { it.item.id }.toSet().size, "ids are unique")
    }

    @Test
    fun mapsOfferOnlyZoneFilesOfTheIndex() {
        val maps = File(root, "files/maps").apply { mkdirs() }
        val zone = file("files/maps/madrid.pmtiles", 1000)
        file("files/maps/zones.json"); file("files/maps/mine.enc"); file("files/maps/home-preview.png")
        file("files/plans/mi_plan.enc"); file("files/secret.pmtiles", 1000)
        val zones = listOf(
            MapZone("madrid", "Madrid", "madrid.pmtiles", 1000, volume = INTERNAL_VOLUME),
            // A corrupted index entry must not open anything else.
            MapZone("evil", "Evil", "../plans/mi_plan.enc", 10),
            MapZone("evil2", "Evil", "../secret.pmtiles", 1000),
            MapZone("wrong-size", "X", "home-preview.png", 10),
            MapZone("away", "Card", "madrid.pmtiles", 1000, volume = "sd:1234"),
        )
        val sources = ShareCatalog.mapSources(zones) { v -> if (v == INTERNAL_VOLUME) maps else null }
        assertEquals(listOf("map-madrid"), sources.map { it.item.id })
        assertEquals(zone.length(), sources.single().item.size)
    }

    /**
     * The share package never touches personal stores: it may not import or name the code that keeps
     * Mi plan, messages, my points and routes, the PIN or the settings, nor the app's private files.
     */
    @Test
    fun sharePackageNeverReadsPersonalData() {
        val dir = File(KitTestSupport.moduleDir, "src/androidMain/kotlin/org/offark/app/kit/share")
        val forbidden = Regex(
            """(org\.offark\.app\.(lock|messages|mesh|maps\.mine)|SecurePlanStore|KeyValueStore|SecureLocation|PlanStore|filesDir|dataDir|getSharedPreferences|shared_prefs|Keystore)"""
        )
        val offenders = dir.walkTopDown().filter { it.isFile && it.extension == "kt" }.flatMap { f ->
            f.readLines().mapIndexedNotNull { i, l -> if (forbidden.containsMatchIn(l.substringBefore("//"))) "${f.name}:${i + 1}: ${l.trim()}" else null }
        }.toList()
        assertTrue(offenders.isEmpty(), "personal data reachable from kit/share:\n" + offenders.joinToString("\n"))
    }

    /**
     * The code that builds "Mis cosas" sources only sees my points and routes (MyThings) and the
     * documents the user picks (PickedFiles): it may not touch the lock, messages, mesh identities,
     * the encrypted plan store, settings or the Keystore.
     */
    @Test
    fun misCosasNeverReadsTheForbiddenStores() {
        val files = listOf(
            File(KitTestSupport.moduleDir, "src/androidMain/kotlin/org/offark/app/share/PickedFiles.kt"),
            File(KitTestSupport.moduleDir, "src/commonMain/kotlin/org/offark/app/share/MyThings.kt"),
            File(KitTestSupport.moduleDir, "src/commonMain/kotlin/org/offark/app/share/ShareForbidden.kt"),
        )
        val forbidden = Regex(
            """(org\.offark\.app\.(lock|messages|mesh)|SecurePlanStore|SecureLocation|KeyValueStore|PlanStore|SecretDocs|getSharedPreferences|shared_prefs\.|Keystore|openFileInput|getDatabasePath)"""
        )
        val offenders = files.flatMap { f ->
            assertTrue(f.isFile, f.path)
            f.readLines().mapIndexedNotNull { i, l ->
                val code = l.substringBefore("//").trim()
                if (code.startsWith("*") || code.startsWith("/*")) null
                else if (forbidden.containsMatchIn(code)) "${f.name}:${i + 1}: ${l.trim()}" else null
            }
        }
        assertTrue(offenders.isEmpty(), "Mis cosas reaches a forbidden store:\n" + offenders.joinToString("\n"))
        assertTrue(ShareForbidden.CATEGORIES.size == 4)
        // The picker checks both the address and the real path of what it opens.
        val picked = files[0].readText()
        assertTrue("ShareForbidden.pickedUriRejected(uri.toString(), ctx.packageName)" in picked)
        assertTrue("ShareForbidden.isInsideAppStorage(" in picked && "/proc/self/fd/" in picked)
        assertTrue("takePersistableUriPermission" !in picked, "picked files are held only for the session")
    }

    /** Ticked GPX are served by opaque id, with ranges; nothing ticked = nothing personal in the manifest. */
    @Test
    fun personalItemsAreServedOnlyWhenSelected() {
        val pts = listOf(
            MyPoint("a", "Fuente", PointType.OTHER.key, 40.0, -3.0),
            MyPoint("b", "Alijo", PointType.CACHE.key, 41.0, -3.0),
        )
        var mine: List<MineGpx> = MyThings.build(MineSelection(), pts, emptyList(), "Mis puntos", 0)
        assertTrue(mine.isEmpty())
        mine = MyThings.build(MineSelection(points = setOf("a"), warned = true), pts, emptyList(), "Mis puntos", 0)
        assertEquals(listOf(MyThings.POINTS_ID), mine.map { it.item.id })
        val sources = mine.map { PickedFiles.gpxSource(it) }
        val server = LocalShareServer({ "" }, { ShareManifests.encode(ShareManifest(items = sources.map { it.item })) }, { sources })
        fun get(req: String): String {
            val out = ByteArrayOutputStream()
            server.handle(req.byteInputStream(), out)
            return out.toString("UTF-8")
        }
        val crlf = "\r\n"
        val whole = get("GET /d/${MyThings.POINTS_ID} HTTP/1.1$crlf$crlf")
        assertTrue(whole.startsWith("HTTP/1.1 200") && "Fuente" in whole && "Alijo" !in whole)
        val part = get("GET /d/${MyThings.POINTS_ID} HTTP/1.1${crlf}Range: bytes=10-$crlf$crlf")
        val size = mine[0].bytes.size
        assertTrue(part.startsWith("HTTP/1.1 206") && "Content-Range: bytes 10-${size - 1}/$size" in part)
        assertTrue(part.endsWith(mine[0].bytes.decodeToString().substring(10)))
        assertTrue(get("GET /d/mine-pt-alijo HTTP/1.1$crlf$crlf").startsWith("HTTP/1.1 404"))
        assertTrue(get("GET /d/../files/plans HTTP/1.1$crlf$crlf").startsWith("HTTP/1.1 404"))
    }
}
