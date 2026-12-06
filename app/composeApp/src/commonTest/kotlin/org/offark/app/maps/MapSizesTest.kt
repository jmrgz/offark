package org.offark.app.maps

import org.offark.app.kit.KitSizes
import org.offark.app.kit.KitZone
import kotlin.math.pow
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Map sizes from the measured world list (tools/maps/measure-sizes.mjs) and the estimator for zones around the user. */
class MapSizesTest {
    // v2 layout of files/maps/places.json: ..., parent, mb, q(1 measured)(, phone zoom, MB at it).
    private val list = PlaceList.parse(
        """
        {"v":2,"build":"20261117","p":[
        [0,"todo-el-mundo","Todo el mundo","Whole world",-180,-85,180,85,-1,139545,1,12,17834],
        [2,"france","Francia","France",-5.14,41.36,9.56,51.09,-1,9460,1],
        [2,"nowhere","Ninguna","",20,10,30,20,-1,500,0],
        [3,"france-ile-de-france","Isla de Francia","Île-de-France",1.44,48.12,3.56,49.24,1,540,1],
        [4,"paris","París","Paris",1.87,48.54,2.84,49.18,1,186,1],
        [2,"russia","Rusia","Russia",26.94,41.19,180,81.86,-1,18619,1,14,9739]
        ]}
        """.trimIndent(),
    )
    private fun p(id: String) = list.byId(id)!!

    @Test
    fun readsTheMeasuredFlagAndThePhoneZoomSize() {
        assertTrue(p("france").measured)
        assertNull(p("france").phoneZoom)
        assertFalse(p("nowhere").measured)
        assertEquals(12, list.world!!.phoneZoom)
        assertEquals(17834.0, list.world!!.phoneMb)
        // v1 rows (no flag) still parse, as estimates.
        val old = PlaceList.parse("""{"v":1,"p":[[2,"x","X","",0,0,1,1,-1,10]]}""")
        assertFalse(old.all.single().measured)
    }

    @Test
    fun placeSizeUsesTheMeasurementAtTheZoomThePhoneCuts() {
        val france = MapSizes.placeSize(p("france"))
        assertEquals(PlaceSize(9_460_000_000L, 15, true), france)
        // The world: cut at z12 by the phone, measured at z12 (not 45 % per level of the z15 size).
        val world = MapSizes.placeSize(list.world!!)
        assertEquals(12, world.maxZoom)
        assertEquals(17_834_000_000L, world.bytes)
        assertTrue(world.measured)
        assertEquals(14, MapSizes.placeSize(p("russia")).maxZoom)
        assertEquals(9_739_000_000L, MapSizes.placeSize(p("russia")).bytes)
        // A model estimate stays an estimate.
        assertFalse(MapSizes.placeSize(p("nowhere")).measured)
        // The catalogue's dry-run size wins for the same box.
        assertEquals(PlaceSize(9_000_000_000L, 15, true), MapSizes.placeSize(p("france"), catalogZ15Mb = 9000.0))
    }

    @Test
    fun withoutAPhoneZoomSizeTheMeasuredZoomRatiosAreUsed() {
        val unmeasured = list.world!!.copy(phoneZoom = null, phoneMb = null)
        val s = MapSizes.placeSize(unmeasured)
        assertEquals(12, s.maxZoom)
        assertFalse(s.measured)
        // 139.5 GB × 0.495 × 0.522 × 0.494 ≈ 17.8 GB: the measured ratios reproduce the measured z12 size.
        assertTrue(s.bytes in 17_000_000_000L..18_700_000_000L, "${s.bytes}")
        assertEquals(1_000_000_000L, KitSizes.bytesAtZoom(1_000_000_000L, 15))
        assertTrue(KitSizes.bytesAtZoom(1_000_000_000L, 14) in 494_000_000L..496_000_000L)
        assertEquals(1_000_000L, KitSizes.bytesAtZoom(1_000_000L, 6), "never below 1 MB")
    }

    @Test
    fun aZoneAroundTheUserScalesThePlaceWithTheClosestArea() {
        // 25 km around central Paris: the city box (≈ 71 × 71 km) is the closest in area.
        val zone = KitZone.around(48.85, 2.35, 25, "")!!.bbox
        val est = MapSizes.estimateZone(list, zone)!!
        val parisBox = KitSizes.areaKm2(p("paris").bbox)
        val expected = 186e6 * (KitSizes.areaKm2(zone) / parisBox).pow(MapSizes.SMALLER_EXPONENT)
        assertEquals(expected.toLong(), est)
        // Measured: 143 MB; the estimate is within ×1.5.
        assertTrue(est / 1e6 in 143.0 / 1.5..143.0 * 1.5, "${est / 1e6} MB")
        // 120 km around: the region (Île-de-France) is closest; bigger than it -> linear.
        val big = KitZone.around(48.7, 2.5, 120, "")!!.bbox
        val r = p("france-ile-de-france")
        val ratio = KitSizes.areaKm2(big) / KitSizes.areaKm2(r.bbox)
        assertTrue(ratio > 1)
        assertEquals((r.bytes * ratio).toLong(), MapSizes.estimateZone(list, big))
        // Out at sea: nothing around.
        assertNull(MapSizes.estimateZone(list, KitZone.around(-40.0, -30.0, 50, "")!!.bbox))
        // Never below 1 MB.
        assertNotNull(MapSizes.estimateZone(list, listOf(25.0, 15.0, 25.001, 15.001)))
        assertEquals(1_000_000L, MapSizes.estimateZone(list, listOf(25.0, 15.0, 25.001, 15.001)))
    }

    @Test
    fun theFreeSpaceCheckIsHonestAboutApproximateSizes() {
        val gb = 1_000_000_000L
        // Measured (±5 %): 1 GB fits in 1.1 GB, not in 0.9 GB; in between it may not.
        assertEquals(MapSizes.Fit.FITS, MapSizes.fit(gb, measured = true, freeBytes = 1_100_000_000L))
        assertEquals(MapSizes.Fit.MAYBE, MapSizes.fit(gb, measured = true, freeBytes = 1_000_000_000L))
        assertEquals(MapSizes.Fit.NO, MapSizes.fit(gb, measured = true, freeBytes = 900_000_000L))
        // An estimate (×1.5 either way) needs more room to say "fits", and much less to say "does not".
        assertEquals(MapSizes.Fit.MAYBE, MapSizes.fit(gb, measured = false, freeBytes = 1_100_000_000L))
        assertEquals(MapSizes.Fit.FITS, MapSizes.fit(gb, measured = false, freeBytes = 1_600_000_000L))
        assertEquals(MapSizes.Fit.MAYBE, MapSizes.fit(gb, measured = false, freeBytes = 900_000_000L))
        assertEquals(MapSizes.Fit.NO, MapSizes.fit(gb, measured = false, freeBytes = 600_000_000L))
        // The margin counts; unknown free space (no volume info) is not blocked.
        assertEquals(MapSizes.Fit.MAYBE, MapSizes.fit(gb, measured = true, freeBytes = 1_100_000_000L, margin = 100_000_000L))
        assertEquals(MapSizes.Fit.FITS, MapSizes.fit(500 * gb, measured = true, freeBytes = -1))
        // The same rule for the SD card: the check takes whichever volume's free space is chosen.
        val card = MapVolume("card-1", removable = true, freeBytes = 20 * gb)
        assertEquals(MapSizes.Fit.FITS, MapSizes.fit(MapSizes.placeSize(list.world!!).bytes, true, card.freeBytes))
        assertEquals(MapSizes.Fit.NO, MapSizes.fit(MapSizes.placeSize(p("france")).bytes, true, 4 * gb))
    }
}
