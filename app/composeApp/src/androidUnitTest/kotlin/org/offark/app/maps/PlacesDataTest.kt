package org.offark.app.maps

import org.offark.app.kit.KitSizes
import org.offark.app.kit.KitTestSupport
import org.offark.app.kit.KitZone
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/** The bundled world list (files/maps/places.json, tools/maps/make-places.mjs). */
class PlacesDataTest {
    private val file = File(System.getProperty("user.dir"), "src/commonMain/composeResources/files/maps/places.json")
    private val list = PlaceList.parse(file.readText())

    @Test
    fun smallAndComplete() {
        assertTrue(file.length() < 400 * 1024, "places.json is ${file.length() / 1024} KB")
        assertEquals(1, list.all.count { it.kind == PlaceKind.WORLD })
        assertEquals(6, list.all.count { it.kind == PlaceKind.CONTINENT })
        assertTrue(list.all.count { it.kind == PlaceKind.COUNTRY } > 240)
        assertTrue(list.all.count { it.kind == PlaceKind.REGION } > 2000)
        assertTrue(list.all.count { it.kind == PlaceKind.CITY } > 800)
        assertEquals(list.all.size, list.all.map { it.id }.toSet().size, "ids are unique")
        for (p in list.all) {
            // Every place is a valid kit/download zone.
            assertNotNull(KitZone.custom(p.id, p.bbox), p.id)
            assertTrue(p.mb > 0, p.id)
            if (p.kind == PlaceKind.REGION || p.kind == PlaceKind.CITY) assertEquals(PlaceKind.COUNTRY, list.parentOf(p)?.kind, p.id)
        }
    }

    @Test
    fun theMeasuredCatalogueRegionsAreInTheListWithTheirBox() {
        for (r in KitTestSupport.catalog.mapRegions.filter { it.name != "mundo-basico" }) {
            val p = list.byId(r.name)
            assertNotNull(p, r.name)
            assertEquals(r.bbox, p.bbox, r.name)
            assertEquals(r.sizeMb, p.mb, r.name)
        }
    }

    @Test
    fun findsPlacesAllOverTheWorld() {
        for ((q, id) in listOf("espana" to "espana", "Japón" to "japan", "japan" to "japan", "Mexico" to "mexico", "ALEMANIA" to "germany")) {
            assertEquals(id, list.search(q).firstOrNull()?.id, q)
        }
        // The state first (a region), then the city.
        assertEquals(listOf("united-states-of-america-new-york", "new-york-city"), list.search("Nueva York").take(2).map { it.id })
        assertEquals("europe", list.search("europa").first().id)
        assertEquals("todo-el-mundo", list.search("mundo").first().id)
    }

    @Test
    fun nearestOutsideSpainIsTheCountryYouAreIn() {
        // Lyon: France and its regions, not Barcelona or Valencia.
        val near = list.nearest(45.76, 4.84)
        val country = near.first { it.kind == PlaceKind.COUNTRY }
        assertEquals("france", country.id)
        assertTrue(near.take(6).none { list.parentOf(it)?.id == "espana" })
        assertEquals(PlaceKind.WORLD, near.last().kind)
        // Nairobi.
        assertEquals("kenya", list.nearest(-1.29, 36.82).first { it.kind == PlaceKind.COUNTRY }.id)
    }

    @Test
    fun sizesAreMeasured() {
        // Every place measured on the Protomaps build (tools/maps/measure-sizes.mjs), planet ≈ 140 GB at z15.
        assertTrue(list.all.all { it.measured }, "unmeasured: " + list.all.filter { !it.measured }.take(5).map { it.id })
        assertTrue(list.world!!.mb in 120_000.0..170_000.0, "world ${list.world!!.mb} MB")
        val europe = list.byId("europe")!!.mb
        assertTrue(europe in 30_000.0..70_000.0, "Europe $europe MB")
        // Boxes overlap (Europe and Asia, the Americas…), but no continent is bigger than the planet.
        assertTrue(list.continents.all { it.mb < list.world!!.mb })
        // Countries checked with `pmtiles extract --dry-run` (build 20261117), within 10 %.
        for ((id, mb) in listOf("germany" to 7_200.0, "nigeria" to 1_300.0, "chile" to 1_100.0, "paris" to 186.0, "lagos" to 54.0, "tokyo" to 235.0)) {
            val p = list.byId(id)!!.mb
            assertTrue(p in mb * 0.9..mb * 1.1, "$id: $p MB, dry-run $mb MB")
        }
    }

    @Test
    fun hugePlacesCarryTheirMeasuredSizeAtThePhonesZoom() {
        // Russia and the world are cut with less detail on the phone, and the list knows that size too.
        for (id in listOf("russia", "todo-el-mundo", "canada")) {
            val p = list.byId(id)!!
            val z = KitSizes.phoneMaxZoom(p.bbox)
            assertTrue(z < 15, id)
            assertEquals(z, p.phoneZoom, id)
            val size = MapSizes.placeSize(p)
            assertEquals(z, size.maxZoom)
            assertTrue(size.measured && size.bytes < p.bytes, id)
        }
        // The whole world at z12: ≈ 18 GB measured.
        assertTrue(MapSizes.placeSize(list.world!!).bytes in 14_000_000_000L..22_000_000_000L)
        // Places the phone cuts at z15 carry no second size.
        assertEquals(null, list.byId("france")!!.phoneZoom)
    }

    @Test
    fun zonesAroundTheUserAreEstimatedFromTheMeasuredListAllOverTheWorld() {
        // 50 km around: measured with tools/maps/measure-sizes.mjs (build 20261117), in MB.
        val measured = listOf(
            Triple(6.45, 3.39, 66.3), Triple(48.85, 2.35, 239.0), Triple(-33.45, -70.66, 44.5), Triple(35.68, 139.69, 310.8),
            Triple(-1.29, 36.82, 35.9), Triple(40.4168, -3.7038, 89.5), Triple(45.76, 4.84, 179.7),
        )
        for ((lat, lon, mb) in measured) {
            val est = MapSizes.estimateZone(list, KitZone.around(lat, lon, 50, "")!!.bbox)!! / 1e6
            assertTrue(est in mb / 2.5..mb * 2.5, "$lat,$lon: estimate $est MB, measured $mb MB")
        }
        // Empty countryside far from towns is overestimated (the safe side for the free-space check):
        // the middle of Nebraska, 3.6 MB measured, ≈ 19 MB estimated from the whole state.
        val rural = MapSizes.estimateZone(list, KitZone.around(42.0, -100.0, 50, "")!!.bbox)!! / 1e6
        assertTrue(rural in 3.6..3.6 * 6, "rural: $rural MB")
        // Out at sea: no place around, the caller falls back to the catalogue estimate.
        assertEquals(null, MapSizes.estimateZone(list, KitZone.around(30.0, -45.0, 50, "")!!.bbox))
        // No region box goes round the world (groups across the antimeridian are left out).
        assertTrue(list.all.none { it.kind == PlaceKind.REGION && it.bbox[2] - it.bbox[0] > 180 })
    }
}
