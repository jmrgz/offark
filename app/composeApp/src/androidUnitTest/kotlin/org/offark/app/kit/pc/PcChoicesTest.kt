package org.offark.app.kit.pc

import org.offark.app.kit.FileKitStorage
import org.offark.app.kit.KitManifest
import org.offark.app.kit.KitRequest
import org.offark.app.kit.KitTestSupport
import org.offark.app.maps.PlaceList
import java.io.BufferedReader
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.PrintStream
import java.io.StringReader
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** PC kit builder: options, zones, requests and the questions (no network). */
class PcChoicesTest {
    private val catalog = KitTestSupport.catalog
    private val places: PlaceList = PcData.places(File(KitTestSupport.moduleDir, "src/commonMain/composeResources/files/maps/places.json").path)!!

    @Test
    fun parsesSpanishAndEnglishFlags() {
        val o = PcOptions.parse(listOf("E:\\", "--perfil", "completo", "--idiomas=es,EN", "--zona", "madrid-ciudad", "--zona=pueblo=-4.1,40.6,-3.9,40.75:14",
            "--alrededor", "40.4,-3.7,25", "--anadir", "knots_en,water_en", "--quitar", "gemma3_1b", "--sin-indices", "--si", "--lang", "es"))
        assertEquals("E:\\", o.target)
        assertEquals("completo", o.profile)
        assertEquals(setOf("es", "en"), o.languages)
        assertEquals(listOf("madrid-ciudad", "pueblo=-4.1,40.6,-3.9,40.75:14"), o.zones)
        assertEquals(listOf("40.4,-3.7,25"), o.around)
        assertEquals(setOf("knots_en", "water_en"), o.add)
        assertEquals(setOf("gemma3_1b"), o.remove)
        assertFalse(o.index); assertTrue(o.yes); assertTrue(o.es); assertFalse(o.interactive)
        val en = PcOptions.parse(listOf("/media/usb", "--profile", "none", "--world", "--dry-run", "--lang=en"))
        assertEquals("none", en.profile); assertEquals(true, en.world); assertTrue(en.dryRun); assertFalse(en.es)
        assertTrue(PcOptions.parse(emptyList()).interactive)
        assertTrue(PcOptions.parse(listOf("--lang", "en")).interactive)
        assertFailsWith<PcOptions.Companion.BadArgs> { PcOptions.parse(listOf("E:\\", "--perfil", "gigante")) }
        assertFailsWith<PcOptions.Companion.BadArgs> { PcOptions.parse(listOf("E:\\", "--velocidad", "9")) }
        assertFailsWith<PcOptions.Companion.BadArgs> { PcOptions.parse(listOf("E:\\", "F:\\")) }
        assertFailsWith<PcOptions.Companion.BadArgs> { PcOptions.parse(listOf("E:\\", "--actualizar", "--perfil", "completo")) }
        // "total" was merged into "completo" (29 nov 2026): old scripts still work
        assertEquals("completo", PcOptions.parse(listOf("E:\\", "--perfil", "total")).profile)
    }

    @Test
    fun zonesAreTheSameAsOnThePhone() {
        // Catalogue region: its own box and measured size (KitPlanner uses size_mb)
        val madrid = PcChoices.zone("madrid-ciudad", catalog, places, true)
        assertEquals(catalog.region("madrid-ciudad")!!.bbox, madrid.bbox)
        assertEquals(15, madrid.maxzoom)
        // A place by id and by its Spanish or English name: same zone as the phone's PlacePickerUi
        val fr = PcChoices.zone("france", catalog, places, true)
        assertEquals(fr, PcChoices.zone("Francia", catalog, places, true))
        assertEquals(fr.copy(title = "France"), PcChoices.zone("FRANCE", catalog, places, false))
        assertEquals(places.byId("france")!!.bbox, fr.bbox)
        assertNotNull(fr.sizeHint)
        // The whole world: less detail, as on the phone
        val world = PcChoices.zone("todo-el-mundo", catalog, places, true)
        assertTrue(world.maxzoom < 15 && world.isWorld)
        // Custom box and "Mi zona"
        val custom = PcChoices.zone("pueblo=-4.1,40.6,-3.9,40.75:14", catalog, places, true)
        assertEquals(listOf(-4.1, 40.6, -3.9, 40.75), custom.bbox); assertEquals(14, custom.maxzoom)
        val near = PcChoices.around("40.42,-3.70,50", catalog, places, true)
        assertEquals("mi-zona", near.name)
        assertEquals(KitManifestZone.around(40.42, -3.70, 50), near.bbox)
        assertTrue((near.sizeHint ?: 0) > 1_000_000)
        assertFailsWith<PcChoices.BadZone> { PcChoices.zone("Xyzzyland", catalog, places, true) }
        assertFailsWith<PcChoices.BadZone> { PcChoices.zone("Mal Nombre=1,2,3,4", catalog, places, true) }
        assertFailsWith<PcChoices.BadZone> { PcChoices.around("200,0", catalog, places, true) }
    }

    private object KitManifestZone {
        fun around(lat: Double, lon: Double, km: Int) = org.offark.app.kit.KitZone.around(lat, lon, km, "")!!.bbox
    }

    @Test
    fun requestFollowsThePhoneWizard() {
        val r = KitRequest.of(catalog, "esencial", setOf("es"), emptyList(), wantWorld = false)
        assertEquals(setOf(KitRequest.WORLD_MAP), r.exclude)
        assertEquals("custom", r.manifestProfile(catalog.profiles.keys))
        val none = KitRequest.of(catalog, "none", setOf("es"), emptyList(), wantWorld = true, include = setOf("knots_en"))
        assertEquals(setOf(KitRequest.WORLD_MAP, "knots_en"), none.include)
        assertEquals("esencial", KitRequest.of(catalog, "esencial", setOf("es"), emptyList(), true).manifestProfile(catalog.profiles.keys))

        // Flags: a maps-only kit has no world map unless asked; a pack keeps it
        val c = PcConsole(PrintStream(ByteArrayOutputStream()), true)
        val tmp = Files.createTempDirectory("pcspec").toFile()
        try {
            val maps = PcKitCli.specOf(PcOptions.parse(listOf(tmp.path, "--perfil", "ninguno", "--zona", "canarias")), c, catalog, places)!!
            assertTrue(KitRequest.WORLD_MAP !in maps.request.include)
            assertEquals(listOf("canarias"), maps.request.zones.map { it.name })
            assertEquals(File(tmp, "OffArk"), maps.kitDir)
            val pack = PcKitCli.specOf(PcOptions.parse(listOf(File(tmp, "OffArk").path, "--perfil", "esencial", "--quitar", "readygov_es")), c, catalog, places)!!
            assertEquals(setOf("readygov_es"), pack.request.exclude)
            assertEquals(File(tmp, "OffArk"), pack.kitDir)
            // --ocio adds the Leisure pack in the chosen languages, like the phone's switch
            val ocio = PcKitCli.specOf(PcOptions.parse(listOf(tmp.path, "--perfil", "esencial", "--idiomas", "es", "--ocio")), c, catalog, places)!!
            assertEquals(setOf("gutenberg_es"), org.offark.app.kit.KitPlanner.plan(catalog, ocio.request).tasks
                .map { it.catalogId }.filter { id -> KitRequest.leisureItems(catalog).any { it.id == id } }.toSet())
            assertTrue(PcOptions.parse(listOf(tmp.path, "--leisure")).leisure)
            // --ia adds the separate local AI pack: one tier, or the three for phones of every size
            val ia = PcKitCli.specOf(PcOptions.parse(listOf(tmp.path, "--perfil", "completo", "--ia", "media")), c, catalog, places)!!
            assertEquals(listOf("qwen25_1_5b"), org.offark.app.kit.KitPlanner.plan(catalog, ia.request).tasks.filter { it.type == "gguf" }.map { it.catalogId })
            val all = PcKitCli.specOf(PcOptions.parse(listOf(tmp.path, "--ai=all")), c, catalog, places)!!
            assertEquals("none", all.request.profile, "--ai alone is a choice: an AI-only kit")
            assertEquals(setOf("qwen25_0_5b", "qwen25_1_5b", "qwen3_4b_2507"), org.offark.app.kit.KitPlanner.plan(catalog, all.request).tasks
                .filter { it.type == "gguf" }.map { it.catalogId }.toSet())
            assertEquals("avanzada", PcOptions.parse(listOf(tmp.path, "--ia", "avanzada")).ai)
            assertEquals(KitRequest.AI_ALL, PcOptions.parse(listOf(tmp.path, "--ia", "todas")).ai)
            assertFailsWith<PcOptions.Companion.BadArgs> { PcOptions.parse(listOf(tmp.path, "--ia", "maxima")) }
            // Without --ia: no AI in any pack
            val completo = PcKitCli.specOf(PcOptions.parse(listOf(tmp.path, "--perfil", "completo")), c, catalog, places)!!
            assertTrue(org.offark.app.kit.KitPlanner.plan(catalog, completo.request).tasks.none { it.type == "gguf" })
            // Nothing chosen and no kit there: nothing to update
            assertNull(PcKitCli.specOf(PcOptions.parse(listOf(tmp.path, "--actualizar")), c, catalog, places))
        } finally { tmp.deleteRecursively() }
    }

    @Test
    fun kitStartedOnThePhoneIsContinuedWithItsChoices() {
        val tmp = Files.createTempDirectory("pcfromkit").toFile()
        try {
            val kit = File(tmp, "OffArk")
            fun put(p: String, b: ByteArray) = File(kit, p).apply { parentFile.mkdirs(); writeBytes(b) }
            put("zim/wikipedia_es_medicine_maxi_2026-10.zim", "x".toByteArray())
            put("zim/zimgit-knots_en_2024-08.zim", "k".toByteArray())
            // A real PMTiles header for a zone cut on the phone
            val src = org.offark.app.kit.PmtilesExtractTest.syntheticArchive(maxZoom = 6)
            val plan = org.offark.app.kit.PmtilesExtractPlan.plan(org.offark.app.kit.FileRangeSource(src), listOf(-4.1, 40.6, -3.9, 40.75), 0, 6)
            File(kit, "maps").mkdirs()
            File(kit, "maps/pueblo_2026-11-17.pmtiles").outputStream().use { plan.write(org.offark.app.kit.FileRangeSource(src), it, 0) }
            val storage = FileKitStorage(kit)
            kotlinx.coroutines.runBlocking {
                org.offark.app.kit.KitRunner(org.offark.app.kit.KitHttp(), storage, catalog, object : org.offark.app.kit.KitPlatform { override val appVersionName = "0.1.0" })
                    .writeManifest("esencial")
            }
            val r = PcChoices.fromKit(storage, catalog)!!
            assertEquals("esencial", r.profile)
            assertEquals(setOf("knots_en"), r.include)
            assertEquals(setOf("es", "en"), r.languages)
            assertEquals(listOf("pueblo"), r.zones.map { it.name })
            assertEquals(6, r.zones.single().maxzoom)
            assertTrue(KitRequest.WORLD_MAP in r.exclude, "no world map in that kit")
            assertTrue(KitManifest.FILE_NAME in kit.list()!!)
        } finally { tmp.deleteRecursively() }
    }

    @Test
    fun guidedQuestions() {
        val tmp = Files.createTempDirectory("pcwiz").toFile()
        try {
            // target given; pack 1 (esencial); languages "es"; world map no; place "Soria" -> pick 1; then Enter;
            // extras: none; leisure pack: Enter (no); local AI: Enter (none); APK: Enter; indexes: n
            val answers = listOf("1", "es", "n", "Soria", "1", "", "", "", "", "", "n").joinToString("\n") + "\n"
            val out = ByteArrayOutputStream()
            val c = PcConsole(PrintStream(out, true, "UTF-8"), true, BufferedReader(StringReader(answers)), tty = false)
            val spec = PcWizard(c, catalog, places, PcOptions.parse(listOf("--guiado", tmp.path, "--lang", "es"))).run()!!
            assertEquals(File(tmp, "OffArk"), spec.kitDir)
            assertEquals("esencial", spec.request.profile)
            assertEquals(setOf("es"), spec.request.languages)
            assertEquals(setOf(KitRequest.WORLD_MAP), spec.request.exclude)
            assertTrue(spec.request.zones.single().name.contains("soria"), "${spec.request.zones}")
            assertFalse(spec.index)
            assertNull(spec.offarkApk)
            assertTrue(spec.request.include.none { it in KitRequest.leisureItems(catalog).map { l -> l.id } })
            val text = out.toString("UTF-8")
            assertTrue("¿Qué pack de bibliotecas y apps?" in text, text)
            assertTrue("¿Añadir el pack de Ocio?" in text, text)
            assertTrue("¿Añadir la IA local?" in text && "Qwen3 4B" in text, text)
            assertTrue(spec.request.include.none { it in KitRequest.aiIds(catalog, KitRequest.AI_ALL) }, "no AI by default")
            assertTrue("todo el catálogo" !in text, "Total is not the whole catalogue")
        } finally { tmp.deleteRecursively() }
    }

    @Test
    fun bytesAreWrittenAsDrivesAreSold() {
        assertEquals("1,2 GB", PcConsole.formatBytes(1_234_000_000, true))
        assertEquals("19.4 MB", PcConsole.formatBytes(19_400_000, false))
        assertEquals("1 KB", PcConsole.formatBytes(10, false))
    }
}
