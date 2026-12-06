package org.offark.app.maps

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.offark.app.maps.relief.ContourLabels
import org.offark.app.maps.relief.ContourLevels
import org.offark.app.maps.relief.ContourTiles
import org.offark.app.maps.relief.Contours
import org.offark.app.maps.relief.DemTile
import org.offark.app.maps.relief.ReliefColors
import org.offark.app.maps.relief.ReliefData
import org.offark.app.maps.relief.Terrarium
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.ln
import kotlin.math.tan
import kotlin.math.cos
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Relief (F5): terrarium decoding, marching squares, seamless contour tiles, sizes and the style. */
class ReliefTest {
    @Test
    fun terrariumDecodesMetres() {
        fun argb(m: Double): Int {
            val v = m + 32768
            val r = (v / 256).toInt(); val g = (v - r * 256).toInt(); val b = ((v - r * 256 - g) * 256).toInt()
            return (0xff shl 24) or (r shl 16) or (g shl 8) or b
        }
        assertEquals(0f, Terrarium.elevation(argb(0.0)))
        assertEquals(1234.5f, Terrarium.elevation(argb(1234.5)))
        assertEquals(-12f, Terrarium.elevation(argb(-12.0)))
        val t = Terrarium.decode(IntArray(4) { argb(it * 100.0) }, 2)
        assertEquals(300f, t[1, 1])
    }

    @Test
    fun levelsByZoom() {
        assertNull(ContourLevels.forZoom(8))
        assertEquals(100, ContourLevels.forZoom(9)!!.minor)
        assertEquals(20, ContourLevels.forZoom(12)!!.minor)
        assertEquals(50, ContourLevels.forZoom(16)!!.major)
    }

    @Test
    fun coneGivesClosedRingsAtTheRightDistance() {
        val n = 64
        val w = n + 1
        // A cone: 1000 m at the centre, -10 m per grid unit.
        val v = FloatArray(w * w) { k -> (1000 - 10 * hypot((k % w) - 32.0, (k / w) - 32.0)).toFloat() }
        val lines = Contours.isolines(v, n) { lo, hi -> if (hi < 800 || lo > 800) null else 800..800 }
        assertEquals(1, lines.size, "one ring")
        val xy = lines[0].xy
        assertEquals(xy[0], xy[xy.size - 2], 1e-9); assertEquals(xy[1], xy[xy.size - 1], 1e-9) // closed
        for (k in 0 until xy.size / 2) assertEquals(20.0, hypot(xy[2 * k] - 32, xy[2 * k + 1] - 32), 0.6)
    }

    @Test
    fun planeGivesOneOpenLinePerLevel() {
        val n = 32
        val w = n + 1
        val v = FloatArray(w * w) { k -> (k % w) * 10f + 0.5f } // rises to the east
        val lines = Contours.isolines(v, n) { lo, hi -> (kotlin.math.ceil(lo / 50.0).toInt() * 50)..(hi.toInt() / 50 * 50) step 50 }
        val byLevel = lines.groupBy { it.level }
        assertEquals(setOf(50.0, 100.0, 150.0, 200.0, 250.0, 300.0), byLevel.keys)
        for ((lv, ls) in byLevel) {
            assertEquals(1, ls.size, "level $lv joined into one line")
            val xy = ls[0].xy
            assertEquals(w, xy.size / 2, "one point per row")
            for (k in 0 until xy.size / 2) assertEquals((lv - 0.5) / 10, xy[2 * k], 1e-6)
        }
    }

    @Test
    fun simplifyKeepsEndsAndCorners() {
        val straight = DoubleArray(20) { if (it % 2 == 0) it / 2.0 else 0.01 * (it % 4) }
        assertEquals(4, Contours.simplify(straight, 0.25).size, "a straight line is its two ends")
        val corner = doubleArrayOf(0.0, 0.0, 1.0, 0.0, 2.0, 0.0, 2.0, 1.0, 2.0, 2.0)
        assertEquals(listOf(0.0, 0.0, 2.0, 0.0, 2.0, 2.0), Contours.simplify(corner, 0.25).toList())
        val ring = doubleArrayOf(0.0, 0.0, 1.0, 0.0, 1.0, 1.0, 0.0, 1.0, 0.0, 0.0)
        val r = Contours.simplify(ring, 0.25)
        assertEquals(r[0], r[r.size - 2]); assertEquals(r[1], r[r.size - 1])
    }

    @Test
    fun saddleIsResolvedWithoutCrossingLines() {
        // 2x2 cells around a saddle: high NW/SE corners, low NE/SW.
        val v = floatArrayOf(
            10f, 5f, 0f,
            5f, 5f, 5f,
            0f, 5f, 10f,
        )
        val lines = Contours.isolines(v, 2) { _, _ -> 4..4 }
        assertTrue(lines.isNotEmpty())
        // Every segment end lies on a grid edge, inside the grid.
        for (l in lines) for (c in l.xy) assertTrue(c in 0.0..2.0)
    }

    // ------------------------------------------------------------------ tiles
    /** Elevation of a world pixel at zoom [z] (512 px tiles): a hill around a point near Madrid. */
    private fun hill(z: Int, gx: Double, gy: Double): Float {
        val size = 512.0 * (1 shl z)
        val lon = gx / size * 360 - 180
        val t = PI * (1 - 2 * gy / size)
        val lat = atan((exp(t) - exp(-t)) / 2) * 180 / PI
        val dKm = hypot((lon - (-3.9)) * 85.0, (lat - 40.75) * 111.0)
        return (1800 - 120 * dKm).coerceAtLeast(600.0).toFloat()
    }

    private fun demOf(maxZoom: Int, only: Set<Pair<Int, Int>>? = null): (Int, Int, Int) -> DemTile? = { z, x, y ->
        if (z > maxZoom || (only != null && (x to y) !in only)) null
        else DemTile(512, FloatArray(512 * 512) { k -> hill(z, x * 512.0 + (k % 512) + 0.5, y * 512.0 + (k / 512) + 0.5) })
    }

    private fun tileOf(lon: Double, lat: Double, z: Int) = ContourTiles.tileX(lon, z) to ContourTiles.tileY(lat, z)

    @Test
    fun contourTilesMeetAtTheirEdges() {
        val z = 12
        val (x, y) = tileOf(-3.9, 40.75, z)
        val dem = demOf(12)
        val a = ContourTiles.build(z, x, y, 12, dem)
        val b = ContourTiles.build(z, x + 1, y, 12, dem)
        assertTrue(a.isNotEmpty() && b.isNotEmpty())
        assertTrue(a.all { it.ele > 0 && it.ele % 20 == 0 }, "every 20 m at z12")
        assertTrue(a.any { it.major } && a.any { !it.major })
        assertTrue(a.filter { it.major }.all { it.ele % 100 == 0 })
        // The shared edge: x+1's west edge longitude. Every line end of one tile on it has a twin in the other.
        val edgeLon = (x + 1) / (1 shl z).toDouble() * 360 - 180
        fun ends(ls: List<org.offark.app.maps.relief.ContourLine>) = ls.flatMap { l ->
            listOf(l.ele to (l.lonLat[0] to l.lonLat[1]), l.ele to (l.lonLat[l.lonLat.size - 2] to l.lonLat[l.lonLat.size - 1]))
        }.filter { abs(it.second.first - edgeLon) < 1e-9 }
        val ea = ends(a); val eb = ends(b)
        assertTrue(ea.isNotEmpty(), "lines cross the edge")
        for ((ele, p) in ea) assertTrue(eb.any { (e2, q) -> e2 == ele && abs(q.second - p.second) < 1e-9 }, "twin of $ele at ${p.second}")
    }

    @Test
    fun overzoomCropsTheParentTileAndStaysInside() {
        val z = 14
        val (x, y) = tileOf(-3.9, 40.75, z)
        val lines = ContourTiles.build(z, x, y, 12, demOf(12))
        assertTrue(lines.isNotEmpty())
        assertTrue(lines.all { it.ele % 10 == 0 }, "every 10 m at z14")
        val w = x / (1 shl z).toDouble() * 360 - 180; val e = (x + 1) / (1 shl z).toDouble() * 360 - 180
        for (l in lines) for (k in 0 until l.lonLat.size / 2) assertTrue(l.lonLat[2 * k] in (w - 1e-9)..(e + 1e-9))
    }

    /** [hill] plus a fixed pseudo-random bump per elevation pixel (±[amp] m): real data is never smooth. */
    private fun noisyDem(maxZoom: Int, amp: Float): (Int, Int, Int) -> DemTile? = { z, x, y ->
        if (z > maxZoom) null
        else DemTile(512, FloatArray(512 * 512) { k ->
            val gx = x * 512 + k % 512; val gy = y * 512 + k / 512
            var h = gx * 73856093 xor gy * 19349663
            h = h xor (h ushr 13); h *= 0x5bd1e995; h = h xor (h ushr 15)
            hill(z, gx + 0.5, gy + 0.5) + amp * ((h and 0xffff) / 32767.5f - 1f)
        })
    }

    /** lon,lat pairs -> pixels of tile z/x/y (512 px). */
    private fun tilePx(lonLat: DoubleArray, z: Int, x: Int, y: Int): DoubleArray {
        val world = 512.0 * (1 shl z)
        return DoubleArray(lonLat.size) { i ->
            if (i % 2 == 0) (lonLat[i] + 180) / 360 * world - x * 512.0
            else {
                val r = lonLat[i] * PI / 180
                (1 - ln(tan(r) + 1 / cos(r)) / PI) / 2 * world - y * 512.0
            }
        }
    }

    /**
     * Places along [px] (pixels) where a line label of [labelPx] fits, tried every 4 px, with MapLibre's rule
     * (symbol/check_max_angle): the signed turn of the line within any [windowPx] under the label stays
     * within [maxAngleDeg]. Window = 3/5 of the text size (12 px).
     */
    private fun labelPlaces(px: DoubleArray, maxAngleDeg: Double, labelPx: Double = 40.0, windowPx: Double = 7.2): Int {
        val n = px.size / 2
        if (n < 2) return 0
        val dist = DoubleArray(n)
        for (i in 1 until n) dist[i] = dist[i - 1] + hypot(px[2 * i] - px[2 * i - 2], px[2 * i + 1] - px[2 * i - 1])
        val turn = DoubleArray(n) // signed turn at each inner vertex
        for (i in 1 until n - 1) {
            val a1 = kotlin.math.atan2(px[2 * i + 1] - px[2 * i - 1], px[2 * i] - px[2 * i - 2])
            val a2 = kotlin.math.atan2(px[2 * i + 3] - px[2 * i + 1], px[2 * i + 2] - px[2 * i])
            var d = a2 - a1
            while (d > PI) d -= 2 * PI
            while (d < -PI) d += 2 * PI
            turn[i] = d
        }
        val max = maxAngleDeg * PI / 180
        var places = 0
        var at = labelPx / 2
        while (at + labelPx / 2 <= dist[n - 1]) {
            val corners = (1 until n - 1).filter { dist[it] in (at - labelPx / 2)..(at + labelPx / 2) }
            val ok = corners.all { c -> abs(corners.filter { dist[it] in (dist[c] - windowPx)..dist[c] }.sumOf { turn[it] }) <= max }
            if (ok) places++
            at += 4.0
        }
        return places
    }

    @Test
    fun heightLabelsFitOnTheMajorLines() {
        val z = 14
        val (x, y) = tileOf(-3.9, 40.72, z)
        val lines = ContourTiles.build(z, x, y, 12, noisyDem(12, 1.5f))
        val majors = lines.filter { it.major }
        assertTrue(majors.isNotEmpty())
        assertTrue(lines.all { it.major == (it.labelLonLat != null) }, "a label path for major lines only")
        var raw25 = 0; var raw45 = 0; var smooth = 0; var withPlace = 0; var long = 0
        for (l in majors) {
            val drawn = tilePx(l.lonLat, z, x, y)
            val label = tilePx(l.labelLonLat!!, z, x, y)
            raw25 += labelPlaces(drawn, 25.0); raw45 += labelPlaces(drawn, 45.0)
            val p = labelPlaces(label, ContourLabels.MAX_ANGLE.toDouble())
            smooth += p
            // the label path stays on the drawn line (within the simplification, ~4 px)
            for (k in 0 until label.size / 2) {
                val d = (0 until drawn.size / 2).minOf { j -> hypot(drawn[2 * j] - label[2 * k], drawn[2 * j + 1] - label[2 * k + 1]) }
                assertTrue(d < ContourLabels.SIMPLIFY_PX + 0.5, "label point $d px off the line")
            }
            val len = (1 until drawn.size / 2).sumOf { j -> hypot(drawn[2 * j] - drawn[2 * j - 2], drawn[2 * j + 1] - drawn[2 * j - 1]) }
            if (len > 120) { long++; if (p > 0) withPlace++ }
        }
        println("contour label places: drawn line 25° $raw25, 45° $raw45; label path $smooth; long majors with a place $withPlace/$long")
        assertTrue(smooth > 2 * raw25, "the label path has many more places than the drawn line had ($smooth vs $raw25)")
        assertTrue(long > 0 && withPlace == long, "every long major line can carry its height ($withPlace/$long)")
    }

    @Test
    fun noLinesWithoutDataOrBelowZoom9OrAtSeaLevel() {
        val (x, y) = tileOf(-3.9, 40.75, 12)
        assertTrue(ContourTiles.build(12, x, y, 12, { _, _, _ -> null }).isEmpty())
        assertTrue(ContourTiles.build(8, x shr 4, y shr 4, 12, demOf(12)).isEmpty())
        val flatSea: (Int, Int, Int) -> DemTile? = { _, _, _ -> DemTile(512, FloatArray(512 * 512) { k -> (k % 512) / 100f - 3f }) }
        assertTrue(ContourTiles.build(12, x, y, 12, flatSea).isEmpty(), "nothing at or under 0 m")
        // Edge of the data: missing neighbours do not break the tile.
        assertTrue(ContourTiles.build(12, x, y, 12, demOf(12, setOf(x to y))).isNotEmpty())
    }

    @Test
    fun tileMathMatchesMercator() {
        val z = 12
        val (x, y) = tileOf(-3.7038, 40.4168, z)
        assertEquals(2005, x); assertEquals(1544, y)
        val north = ContourTiles.mercatorLat(y / (1 shl z).toDouble())
        val south = ContourTiles.mercatorLat((y + 1) / (1 shl z).toDouble())
        assertTrue(40.4168 in south..north)
        // Same formula the other way.
        val r = 40.4168 * PI / 180
        assertEquals((1 - ln(tan(r) + 1 / cos(r)) / PI) / 2 * (1 shl z), y + 0.0, 1.0)
    }

    // ------------------------------------------------------------------ data, sizes
    @Test
    fun reliefZoomAndSizeFollowTheMeasuredZones() {
        val madrid = listOf(-4.58, 39.88, -3.05, 41.17)
        val peninsula = listOf(-9.4, 35.9, 4.4, 43.9)
        assertEquals(12, ReliefData.zoomFor(madrid))
        assertEquals(11, ReliefData.zoomFor(listOf(-9.6, 36.9, -6.1, 42.2)))
        assertEquals(10, ReliefData.zoomFor(peninsula))
        // Measured (tools/maps/measure-relief.mjs, Mapterhorn v0.0.13): 51.8 MB and 146.9 MB; estimates within ×1.5.
        fun within(est: Long, measuredMb: Double) = est / 1e6 in (measuredMb / 1.5)..(measuredMb * 1.5)
        assertTrue(within(ReliefData.estimateBytes(madrid), 51.8), "${ReliefData.estimateBytes(madrid)}")
        assertTrue(within(ReliefData.estimateBytes(peninsula), 146.9), "${ReliefData.estimateBytes(peninsula)}")
        // "Mi zona" 25 km around La Mancha / the Picos de Europa: 7.8 / 14.6 MB.
        val mancha = listOf(-3.29, 38.775, -2.71, 39.225)
        assertTrue(within(ReliefData.estimateBytes(mancha), 7.8))
        assertEquals("mi-zona-relieve", ReliefData.nameFor("mi-zona"))
        assertEquals("mi-zona-relieve", ReliefData.nameFor("mi-zona-relieve"))
        assertTrue(ReliefData.isReliefName(MapZone.idFor("mi-zona-relieve_2026-11-19.pmtiles")))
    }

    @Test
    fun zoneKindFromHeaderAndOldIndexes() {
        fun header(type: Int): PmtilesHeader = PmtilesHeader(type, 0, 12, listOf(-4.0, 40.0, -3.0, 41.0), 0, 0.0, 0.0)
        assertEquals(MapZone.KIND_MAP, MapZone.kindOf(header(PmtilesHeader.TILE_MVT)))
        assertEquals(MapZone.KIND_RELIEF, MapZone.kindOf(header(PmtilesHeader.TILE_WEBP)))
        assertEquals(MapZone.KIND_RELIEF, MapZone.kindOf(header(PmtilesHeader.TILE_PNG)))
        assertNull(MapZone.kindOf(header(3))) // JPEG: neither
        // An index written before F5 has no "kind": everything in it is a map.
        val old = MapIndex.decode("""[{"id":"madrid","title":"Madrid","file":"madrid.pmtiles","size":10}]""")
        assertFalse(old.single().isRelief)
        val z = MapZone("a-relieve", "A", "a-relieve.pmtiles", 5, listOf(-4.0, 40.0, -3.0, 41.0), 0, 12, kind = MapZone.KIND_RELIEF)
        assertTrue(MapIndex.decode(MapIndex.encode(listOf(z))).single().isRelief)
        val big = z.copy(id = "b", maxZoom = 10, bbox = listOf(-10.0, 35.0, 5.0, 44.0))
        assertEquals(listOf("a-relieve", "b"), MapZone.reliefOrder(listOf(big, z)).map { it.id })
    }

    // ------------------------------------------------------------------ style
    private val template = """
        {"version":8,"glyphs":"asset://maps/glyphs/{fontstack}/{range}.pbf",
         "sources":{"protomaps":{"type":"vector","url":"pmtiles://ZONE"}},
         "layers":[
          {"id":"background","type":"background"},
          {"id":"earth","type":"fill","source":"protomaps","source-layer":"earth"},
          {"id":"landuse_park","type":"fill","source":"protomaps","source-layer":"landuse"},
          {"id":"water","type":"fill","source":"protomaps","source-layer":"water"},
          {"id":"roads_minor","type":"line","source":"protomaps","source-layer":"roads"},
          {"id":"places","type":"symbol","source":"protomaps","source-layer":"places"}
         ]}
    """.trimIndent()
    private val colors = OverlayColors("#111111", "#ffffff", "#111111", "#222222", "#ffffff")
    private val zones = listOf(StyleZone("w", "pmtiles://asset://w", true), StyleZone("m", "pmtiles://file:///m", false))

    @Test
    fun styleWithoutReliefIsUnchanged() {
        val a = MapStyle.build(template, zones, "es", colors)
        val b = MapStyle.build(template, zones, "es", colors, relief = null)
        assertEquals(a, b)
        assertFalse(MapStyle.CONTOUR_ANCHOR in a)
    }

    @Test
    fun reliefGoesIntoTheMostDetailedZone() {
        val r = ReliefStyle(listOf(StyleRelief("m-relieve", "pmtiles://file:///m-relieve")), shade = false, colors = ReliefColors.NIGHT)
        val s = Json.parseToJsonElement(MapStyle.build(template, zones, "es", colors, r)).jsonObject
        val src = s["sources"]!!.jsonObject["relief-m-relieve"]!!.jsonObject
        assertEquals("raster-dem", src["type"]!!.jsonPrimitive.content)
        assertEquals("terrarium", src["encoding"]!!.jsonPrimitive.content)
        assertEquals("512", src["tileSize"]!!.jsonPrimitive.content)
        val ids = s["layers"]!!.jsonArray.map { it.jsonObject["id"]!!.jsonPrimitive.content }
        // Hillshade + contour anchor over the zone's land and parks, under its water and roads; label anchor under its labels.
        assertEquals(
            listOf("m:earth", "m:landuse_park", "offark-hillshade-m-relieve", MapStyle.CONTOUR_ANCHOR, "m:water", "m:roads_minor", MapStyle.CONTOUR_LABEL_ANCHOR, "m:places"),
            ids.subList(ids.indexOf("m:earth"), ids.indexOf("m:places") + 1),
        )
        assertTrue(ids.indexOf("w:places") < ids.indexOf("m:earth"), "the world zone stays below")
        val hill = s["layers"]!!.jsonArray.first { it.jsonObject["id"]!!.jsonPrimitive.content == "offark-hillshade-m-relieve" }.jsonObject
        assertEquals("none", hill["layout"]!!.jsonObject["visibility"]!!.jsonPrimitive.content, "shade off at start")
        assertEquals(ReliefColors.NIGHT.shadow, hill["paint"]!!.jsonObject["hillshade-shadow-color"]!!.jsonPrimitive.content)
        // Noche roja: nothing but reds and black in the relief colours.
        for (c in listOf(ReliefColors.NIGHT.shadow, ReliefColors.NIGHT.highlight, ReliefColors.NIGHT.accent, ReliefColors.NIGHT.line, ReliefColors.NIGHT.label, ReliefColors.NIGHT.labelHalo)) {
            val r8 = c.substring(1, 3).toInt(16); val g = c.substring(3, 5).toInt(16); val b = c.substring(5, 7).toInt(16)
            assertTrue(r8 >= g && r8 >= b, "$c is red or black")
        }
    }
}
