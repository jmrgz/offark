package org.offark.app.maps

import org.offark.app.kit.KitCatalog
import org.offark.app.kit.KitPlanner
import org.offark.app.kit.KitRequest
import org.offark.app.kit.KitSizes
import org.offark.app.kit.KitZone
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class PlacesTest {
    // Same layout as files/maps/places.json (tools/maps/make-places.mjs).
    private val list = PlaceList.parse(
        """
        {"v":1,"p":[
        [0,"todo-el-mundo","Todo el mundo","Whole world",-180,-85,180,85,-1,120000],
        [1,"europe","Europa","Europe",-25,34,45,72,-1,36000],
        [2,"espana","España","Spain",-18.4,27.5,4.41,43.9,-1,3952],
        [2,"france","Francia","France",-5.14,41.36,9.56,51.09,-1,3294],
        [2,"germany","Alemania","Germany",5.85,47.27,15.03,55.07,-1,4685],
        [3,"spain-andalusia","Andalucía","Andalusia",-7.53,36,-1.64,38.73,2,694],
        [3,"comunidad-madrid","Comunidad de Madrid","Madrid",-4.58,39.88,-3.05,41.17,2,121],
        [3,"france-ile-de-france","Isla de Francia","Île-de-France",1.44,48.12,3.56,49.24,3,300],
        [4,"madrid-ciudad","Madrid (ciudad)","Madrid",-3.8,40.36,-3.6,40.5,2,19.4],
        [4,"paris","París","Paris",1.87,48.54,2.84,49.18,3,59.1],
        [4,"seville","Sevilla","Seville",-6.27,37.18,-5.69,37.63,2,39.6],
        [4,"munich","Múnich","Munich",11.25,47.92,11.91,48.36,4,40]
        ]}
        """.trimIndent(),
    )

    @Test
    fun parsesEveryRow() {
        assertEquals(12, list.all.size)
        val paris = list.byId("paris")!!
        assertEquals(PlaceKind.CITY, paris.kind)
        assertEquals("Francia", list.parentOf(paris)!!.nameEs)
        assertEquals("Paris", paris.name("en"))
        assertEquals("París", paris.name("es"))
        // No English name in the file -> the Spanish one.
        assertEquals("Todo el mundo", list.world!!.name("es"))
    }

    @Test
    fun searchIgnoresAccentsAndCaseInBothLanguages() {
        assertEquals("espana", list.search("ESPANA").first().id)
        assertEquals("espana", list.search("spain").first().id)
        assertEquals("paris", list.search("paris").first().id)
        assertEquals("munich", list.search("munich").first().id)
        assertEquals("france-ile-de-france", list.search("ile de").first().id)
        assertEquals("seville", list.search("Sevilla").first().id)
        assertTrue(list.search("zzz").isEmpty())
        assertTrue(list.search("  ").isEmpty())
    }

    @Test
    fun searchRanksWholeNameThenPrefixThenWord() {
        // "madrid": the city and the region are named exactly that in English; the region outranks nothing of a
        // lower kind, and "Comunidad de Madrid" (a word) comes before nothing else.
        val ids = list.search("madrid").map { it.id }
        assertEquals(setOf("comunidad-madrid", "madrid-ciudad"), ids.toSet())
        // "fran": Francia (prefix) before Isla de Francia (a word).
        assertEquals(listOf("france", "france-ile-de-france"), list.search("fran").map { it.id })
    }

    @Test
    fun nearestStartsWithWhatIsAroundThenTheCountryThenTheWorld() {
        // In the middle of Madrid.
        val near = list.nearest(40.42, -3.70)
        assertEquals("madrid-ciudad", near[0].id, "the smallest place around first")
        assertEquals("comunidad-madrid", near[1].id)
        assertEquals("espana", near[2].id)
        assertTrue(near.indexOfFirst { it.id == "seville" } in 3 until near.indexOfFirst { it.kind == PlaceKind.CONTINENT })
        assertTrue(near.none { it.id == "munich" }, "far away and in another country")
        assertEquals("europe", near[near.size - 2].id)
        assertEquals(PlaceKind.WORLD, near.last().kind)
        // In Paris: France, not Spain.
        val paris = list.nearest(48.85, 2.35)
        assertEquals(listOf("paris", "france-ile-de-france", "france"), paris.take(3).map { it.id })
        // Out at sea: only the world (and its continent).
        assertEquals(PlaceKind.WORLD, list.nearest(-40.0, -30.0).single().kind)
    }

    @Test
    fun labelSaysWhereAPointIs() {
        assertEquals("Madrid (ciudad), España", list.label(40.42, -3.70, "es"))
        assertEquals("Paris, France", list.label(48.85, 2.35, "en"))
        assertEquals("España", list.label(43.0, -8.0, "es"), "no region or city around: the country")
        assertEquals(null, list.label(-40.0, -30.0, "es"), "out at sea")
    }

    @Test
    fun countryAtPicksTheSmallestBox() {
        assertEquals("espana", list.countryAt(40.4, -3.7)?.id)
        assertEquals("france", list.countryAt(48.85, 2.35)?.id)
    }

    // ------------------------------------------------------------------ sizes and the phone's limit
    @Test
    fun hugeAreasGetLessDetailOnThePhone() {
        val world = list.world!!.bbox
        assertEquals(12, KitSizes.phoneMaxZoom(world))
        assertTrue(KitSizes.tileCount(world, 12) <= KitSizes.PHONE_MAX_TILES)
        assertTrue(KitSizes.tileCount(world, 13) > KitSizes.PHONE_MAX_TILES)
        assertEquals(15, KitSizes.phoneMaxZoom(list.byId("europe")!!.bbox))
        assertEquals(15, KitSizes.phoneMaxZoom(list.byId("espana")!!.bbox))
        // z0 is one tile, z1 the 4 of the world.
        assertEquals(5L, KitSizes.tileCount(world, 1))
        assertEquals(1_000_000_000L, KitSizes.bytesAtZoom(1_000_000_000L, 15))
        assertTrue(KitSizes.bytesAtZoom(120_000_000_000L, 12) in 5_000_000_000L..20_000_000_000L)
    }

    @Test
    fun theKitPlansADetailedWorldButNotTheBasicOneTwice() {
        val catalog = KitCatalog.parse(
            """{"items":[{"id":"maps_zone","type":"pmtiles","source":"protomaps","per_region":true,"maxzoom":15,"profiles":[]}]}""",
        )
        val world = KitZone("todo-el-mundo", "Todo el mundo", listOf(-180.0, -85.0, 180.0, 85.0), 12, 11_000_000_000L)
        val basic = KitZone("mundo-basico", "Mundo", listOf(-180.0, -85.0, 180.0, 85.0), 6)
        val plan = KitPlanner.plan(catalog, KitRequest("none", emptySet(), listOf(world, basic)))
        val t = plan.tasks.single()
        assertEquals("maps_zone:todo-el-mundo", t.key)
        assertEquals(11_000_000_000L, t.estimatedBytes, "the size hint of the world list")
    }

    @Test
    fun densityEstimateOutsideTheCatalogue() {
        val catalog = KitCatalog()
        val b = listOf(10.0, 50.0, 10.5, 50.5)
        val area = KitSizes.areaKm2(b)
        assertEquals((area * 1_000).toLong(), KitSizes.estimateZoneBytes(catalog, b, 1_000.0))
        assertNotNull(KitSizes.estimateZoneBytes(catalog, b))
    }

    // ------------------------------------------------------------------ zone index and memory cards
    @Test
    fun anOlderIndexMeansEverythingIsInThePhone() {
        // zones.json as written before memory cards (no "volume").
        val old = """[{"id":"madrid-ciudad","title":"Madrid","file":"madrid-ciudad.pmtiles","size":1234,
            "bbox":[-3.8,40.36,-3.6,40.5],"minZoom":0,"maxZoom":15,"date":"2026-11-17","installed":1,"origin":"usb",
            "sha256":null,"license":"ODbL-1.0","someFutureField":true}]"""
        val zs = MapIndex.decode(old)
        assertEquals(1, zs.size)
        assertEquals(INTERNAL_VOLUME, zs[0].volume)
        assertTrue(!zs[0].onCard)
        // Round trip keeps the volume.
        val card = zs[0].copy(id = "paris", file = "paris.pmtiles", volume = "sd:1234-ABCD")
        val back = MapIndex.decode(MapIndex.encode(zs + card))
        assertEquals(listOf(INTERNAL_VOLUME, "sd:1234-ABCD"), back.map { it.volume })
        assertTrue(MapIndex.decode("not json").isEmpty())
    }

    @Test
    fun zonesOnACardThatIsOutAreKeptApart() {
        val a = MapZone("a", "A", "a.pmtiles", 1)
        val b = MapZone("b", "B", "b.pmtiles", 1, volume = "sd:X")
        val (here, away) = MapIndex.split(listOf(a, b), setOf(INTERNAL_VOLUME))
        assertEquals(listOf(a), here)
        assertEquals(listOf(b), away)
        val (all, none) = MapIndex.split(listOf(a, b), setOf(INTERNAL_VOLUME, "sd:X"))
        assertEquals(2, all.size); assertTrue(none.isEmpty())
    }

    @Test
    fun aNewCopyOnAnotherVolumeReplacesTheOldOne() {
        val old = MapZone("a", "A", "a.pmtiles", 1)
        val other = MapZone("b", "B", "b.pmtiles", 1)
        val moved = old.copy(size = 2, volume = "sd:X")
        val (zs, gone) = MapIndex.replace(listOf(old, other), moved)
        assertEquals(listOf(other, moved), zs)
        assertEquals(listOf(old), gone, "the copy in the phone memory goes")
        // Same volume and file: renamed over, nothing else to delete.
        val (_, none) = MapIndex.replace(listOf(old), old.copy(size = 3))
        assertTrue(none.isEmpty())
    }
}
