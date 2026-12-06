package org.offark.app.maps.poi

import org.offark.app.maps.mine.PointType
import org.offark.app.maps.ui.encodeParam
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Builds tiny MVT tiles for the tests (protobuf by hand: the app has no encoder). */
internal object MvtBuilder {
    class Out { val b = ArrayList<Byte>()
        fun varint(v0: Long) { var v = v0; while (v >= 0x80 || v < 0) { b += ((v and 0x7f) or 0x80).toByte(); v = v ushr 7 }; b += v.toByte() }
        fun key(f: Int, w: Int) = varint(((f shl 3) or w).toLong())
        fun bytes(f: Int, x: ByteArray) { key(f, 2); varint(x.size.toLong()); x.forEach { b += it } }
        fun str(f: Int, s: String) = bytes(f, s.encodeToByteArray())
        fun toArray() = b.toByteArray()
    }
    private fun msg(block: Out.() -> Unit) = Out().apply(block).toArray()
    private fun zz(v: Int) = ((v shl 1) xor (v shr 31)).toLong()

    data class F(val px: Int, val py: Int, val props: Map<String, String>)

    fun layer(name: String, features: List<F>, extent: Int = 4096): ByteArray {
        val keys = features.flatMap { it.props.keys }.distinct()
        val values = features.flatMap { it.props.values }.distinct()
        return msg {
            varint(((15 shl 3) or 0).toLong()); varint(2) // version
            str(1, name)
            features.forEach { f ->
                bytes(2, msg {
                    key(3, 0); varint(1) // POINT
                    bytes(2, msg { f.props.forEach { (k, v) -> varint(keys.indexOf(k).toLong()); varint(values.indexOf(v).toLong()) } })
                    bytes(4, msg { varint(((1 and 7) or (1 shl 3)).toLong()); varint(zz(f.px)); varint(zz(f.py)) })
                })
            }
            keys.forEach { str(3, it) }
            values.forEach { v -> bytes(4, msg { str(1, v) }) }
            key(5, 0); varint(extent.toLong())
        }
    }

    fun tile(vararg layers: ByteArray): ByteArray = msg { layers.forEach { bytes(3, it) } }
}

class PoiTest {
    private fun poi(kind: String, name: String? = null, px: Int = 2048, py: Int = 2048, es: String? = null) =
        MvtBuilder.F(px, py, buildMap { put("kind", kind); name?.let { put("name", it) }; es?.let { put("name:es", it) }; put("min_zoom", "15") })

    @Test
    fun groupsCoverEveryKindOnce() {
        val all = PoiGroup.entries.flatMap { it.kinds }
        assertEquals(all.size, all.toSet().size)
        assertEquals(PoiGroup.PHARMACY, PoiGroup.ofKind("pharmacy"))
        assertEquals(PoiGroup.HEALTH, PoiGroup.ofKind("hospital"))
        assertNull(PoiGroup.ofKind("fountain"), "a fountain may not be drinkable: not in the water layer")
        assertEquals(PointType.WATER, PoiGroup.WATER.pointType)
        assertEquals(PointType.MEDS, PoiGroup.PHARMACY.pointType)
        NearCategory.entries.forEach { c -> c.kinds.forEach { assertEquals(c.group, PoiGroup.ofKind(it)) } }
    }

    @Test
    fun readsThePoisLayerOnly() {
        val z = 15; val x = 16046; val y = 12354 // Madrid centre
        val t = MvtBuilder.tile(
            MvtBuilder.layer("roads", listOf(MvtBuilder.F(1, 1, mapOf("kind" to "hospital")))),
            MvtBuilder.layer("pois", listOf(
                poi("pharmacy", "Farmacia Sol", 0, 0),
                poi("hospital", "General Hospital", 4096, 4096, es = "Hospital General"),
                poi("cafe", "Café"),
                poi("drinking_water"),
            )),
        )
        val all = PoiMvt.pois(t, z, x, y, null, "es")
        assertEquals(4, all.size)
        val wanted = PoiMvt.pois(t, z, x, y, setOf("pharmacy", "hospital", "drinking_water"), "es")
        assertEquals(listOf("pharmacy", "hospital", "drinking_water"), wanted.map { it.kind })
        assertEquals("Hospital General", wanted[1].name, "name:<lang> first")
        assertEquals("General Hospital", PoiMvt.pois(t, z, x, y, setOf("hospital"), "fr").single().name)
        assertNull(wanted[2].name)
        // (0,0) of the tile = its north-west corner; (4096,4096) = the south-east one
        assertTrue(abs(wanted[0].lon - TileMath.xToLon(x.toDouble(), z)) < 1e-9)
        assertTrue(abs(wanted[0].lat - TileMath.yToLat(y.toDouble(), z)) < 1e-9)
        assertTrue(abs(wanted[1].lon - TileMath.xToLon(x + 1.0, z)) < 1e-9)
        assertTrue(abs(wanted[1].lat - TileMath.yToLat(y + 1.0, z)) < 1e-9)
        assertEquals(PoiGroup.PHARMACY, wanted[0].group)
    }

    @Test
    fun badTilesAreSkippedNotThrown() {
        assertTrue(PoiMvt.pois(byteArrayOf(0x1a, 0x7f, 1, 2), 14, 0, 0, null, "es").isEmpty())
        assertTrue(PoiMvt.pois(ByteArray(0), 14, 0, 0, null, "es").isEmpty())
    }

    @Test
    fun tileMathRoundTrips() {
        val z = 14
        val x = TileMath.lonToX(-3.7038, z); val y = TileMath.latToY(40.4168, z)
        assertEquals(8023, x); assertEquals(6177, y)
        assertTrue(TileMath.xToLon(x.toDouble(), z) <= -3.7038 && TileMath.xToLon(x + 1.0, z) > -3.7038)
        assertTrue(TileMath.yToLat(y.toDouble(), z) >= 40.4168 && TileMath.yToLat(y + 1.0, z) < 40.4168)
        assertEquals(8, PoiSearch.ring(5, 5, 1).size)
        assertEquals(16, PoiSearch.ring(5, 5, 2).toSet().size)
    }

    /** A zone made of tiles in memory. */
    private class FakeZone(override val maxZoom: Int, override val bbox: List<Double>, val tiles: Map<Triple<Int, Int, Int>, ByteArray>) : PoiTiles {
        var reads = 0
        override fun tile(z: Int, x: Int, y: Int): ByteArray? { reads++; return tiles[Triple(z, x, y)] }
    }

    @Test
    fun nearestSearchesRingsAndStopsEarly() {
        val z = 15
        val lat = 40.4168; val lon = -3.7038
        val cx = TileMath.lonToX(lon, z); val cy = TileMath.latToY(lat, z)
        val tiles = HashMap<Triple<Int, Int, Int>, ByteArray>()
        fun put(dx: Int, dy: Int, vararg f: MvtBuilder.F) { tiles[Triple(z, cx + dx, cy + dy)] = MvtBuilder.tile(MvtBuilder.layer("pois", f.toList())) }
        put(0, 0, poi("pharmacy", "Cerca"), poi("supermarket", "Super"))
        put(1, 0, poi("pharmacy", "Al lado"), poi("hospital", "Hospital lejos 1"))
        put(3, 3, poi("pharmacy", "Lejos"))
        put(-6, 0, poi("hospital", "Hospital lejos 2"), poi("drinking_water"))
        put(0, -9, poi("shelter", "Refugio"))
        val zone = FakeZone(15, listOf(-3.9, 40.2, -3.5, 40.6), tiles)
        val r = PoiSearch.nearest(listOf(zone), lat, lon, NearCategory.entries, "es", perCategory = 1)
        assertEquals("Cerca", r.getValue(NearCategory.PHARMACY).single().poi.name)
        assertEquals("Hospital lejos 1", r.getValue(NearCategory.HOSPITAL).single().poi.name)
        assertEquals("drinking_water", r.getValue(NearCategory.WATER).single().poi.kind)
        assertEquals("Refugio", r.getValue(NearCategory.SHELTER).single().poi.name)
        assertTrue(r.getValue(NearCategory.CLINIC).isEmpty())
        // a clinic is never found, so the search goes on up to the 25 km radius (~22 rings at z15), but no further
        assertTrue(zone.reads in 1..(2 * 23 + 1) * (2 * 23 + 1), "looked up ${zone.reads} tiles")

        // Everything within one ring: it stops after ring 1 instead of reading the whole radius.
        val small = FakeZone(15, emptyList(), mapOf(Triple(z, cx, cy) to MvtBuilder.tile(MvtBuilder.layer("pois", listOf(poi("hospital", "H"))))))
        val r2 = PoiSearch.nearest(listOf(small), lat, lon, listOf(NearCategory.HOSPITAL), "es", perCategory = 1)
        assertEquals("H", r2.getValue(NearCategory.HOSPITAL).single().poi.name)
        assertTrue(small.reads <= 9 + 16, "read ${small.reads} tiles")
    }

    @Test
    fun overlappingZonesDoNotRepeatAPlace() {
        val z = 14
        val lat = 40.4168; val lon = -3.7038
        val key = Triple(z, TileMath.lonToX(lon, z), TileMath.latToY(lat, z))
        val t = MvtBuilder.tile(MvtBuilder.layer("pois", listOf(poi("hospital", "H"))))
        val a = FakeZone(14, emptyList(), mapOf(key to t)); val b = FakeZone(14, emptyList(), mapOf(key to t))
        val r = PoiSearch.nearest(listOf(a, b), lat, lon, listOf(NearCategory.HOSPITAL), "es")
        assertEquals(1, r.getValue(NearCategory.HOSPITAL).size)
    }

    @Test
    fun knowsWhenTheZoneLacksTheZ15Places() {
        val z14 = FakeZone(14, listOf(-3.8, 40.36, -3.6, 40.5), emptyMap())
        val z15 = FakeZone(15, listOf(-3.75, 40.4, -3.65, 40.45), emptyMap())
        val world = FakeZone(6, listOf(-180.0, -85.0, 180.0, 85.0), emptyMap())
        assertTrue(PoiSearch.lacksDetail(listOf(world, z14), 40.42, -3.70))
        assertFalse(PoiSearch.lacksDetail(listOf(world, z14, z15), 40.42, -3.70))
        assertFalse(PoiSearch.lacksDetail(listOf(world), 40.42, -3.70), "no zone at all is another message")
        assertTrue(NearCategory.PHARMACY.needsZ15 && NearCategory.WATER.needsZ15 && !NearCategory.HOSPITAL.needsZ15)
    }

    @Test
    fun encodesNamesForTheFormLink() {
        assertEquals("Farmacia%20Sol%20%2F%2024h", encodeParam("Farmacia Sol / 24h"))
        assertEquals("Ca%C3%B1a%26Co", encodeParam("Caña&Co"))
        val href = org.offark.app.maps.ui.savePoiHref(PoiHit("pharmacy", "x", 40.0, -3.0), "Farmacia & Co")
        val parsed = org.offark.app.tools.ui.ToolLink.parse(href)!!.second
        assertEquals("Farmacia & Co", parsed["name"]); assertEquals("meds", parsed["type"]); assertEquals("punto", parsed["v"])
    }
}
