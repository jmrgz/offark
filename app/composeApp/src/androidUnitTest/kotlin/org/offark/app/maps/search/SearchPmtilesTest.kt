package org.offark.app.maps.search

import kotlinx.coroutines.runBlocking
import org.offark.app.kit.Pmtiles3
import org.offark.app.maps.mine.MyPoint
import org.offark.app.maps.poi.TileMath
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.RandomAccessFile
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class SearchPmtilesTest {
    private val z = 15

    /**
     * A PMTiles v3 archive like a zone: ~87 000 filler tiles at z0–8 (so the directory needs leaves), plus
     * gzip MVT tiles at z15, two of them repeated by a run-length entry (like the sea).
     */
    private fun archive(z15: Map<Pair<Int, Int>, ByteArray>, repeatOf: Pair<Int, Int>? = null): File {
        val tiles = HashMap<Long, ByteArray>()
        for (id in 0 until Pmtiles3.baseId(9)) tiles[id] = "filler".toByteArray()
        for ((xy, mvt) in z15) tiles[Pmtiles3.zxyToId(z, xy.first.toLong(), xy.second.toLong())] = Pmtiles3.compress(mvt, Pmtiles3.COMPRESSION_GZIP)
        val e = Pmtiles3.Entries()
        val data = ByteArrayOutputStream()
        for (id in tiles.keys.sorted()) {
            val b = tiles.getValue(id)
            e.add(id, data.size().toLong(), b.size, 1); data.write(b)
        }
        if (repeatOf != null) {
            // The next two tile ids point back at the same bytes (run of 3)
            val id = Pmtiles3.zxyToId(z, repeatOf.first.toLong(), repeatOf.second.toLong())
            val i = (0 until e.size).first { e.ids[it] == id }
            check(i == e.size - 1 || e.ids[i + 1] > id + 2)
            e.runs[i] = 3
        }
        val (root, leaves) = Pmtiles3.buildDirectories(e, Pmtiles3.COMPRESSION_GZIP)
        val meta = Pmtiles3.compress("{}".toByteArray(), Pmtiles3.COMPRESSION_GZIP)
        val h = Pmtiles3.Header(127, root.size.toLong(), 127L + root.size, meta.size.toLong(), 127L + root.size + meta.size, leaves.size.toLong(),
            127L + root.size + meta.size + leaves.size, data.size().toLong(), e.size.toLong(), e.size.toLong(), e.size.toLong(), true,
            Pmtiles3.COMPRESSION_GZIP, Pmtiles3.COMPRESSION_GZIP, 1, 0, z, -37000000, 403000000, -36000000, 404000000, 0, 0, 0)
        val f = Files.createTempFile("zone", ".pmtiles").toFile().apply { deleteOnExit() }
        f.outputStream().use { o -> o.write(Pmtiles3.serializeHeader(h)); o.write(root); o.write(meta); o.write(leaves); data.writeTo(o) }
        return f
    }

    private fun scanOf(f: File): PmtilesScan {
        val raf = RandomAccessFile(f, "r")
        return PmtilesScan({ off, len -> ByteArray(len).also { raf.seek(off); raf.readFully(it) } }, { raf.close() })
    }

    @Test
    fun indexBuiltFromAPmtilesZone() {
        val x = TileMath.lonToX(-3.70, z); val y = TileMath.latToY(40.42, z)
        fun c(dx: Int, dy: Int) = TileMath.yToLat(y + dy + 0.5, z) to TileMath.xToLon(x + dx + 0.5, z)
        val tiles = mapOf(
            (x to y) to TestMvt.tile(z, x, y, mapOf(
                "places" to listOf(TestMvt.point(c(0, 0).first, c(0, 0).second, "kind" to "locality", "kind_detail" to "city", "name" to "Madrid", "population_rank" to 15)),
                "pois" to listOf(TestMvt.point(c(0, 0).first + 0.001, c(0, 0).second, "kind" to "hospital", "name" to "Hospital Clínico San Carlos")),
            )),
            (x + 1 to y) to TestMvt.tile(z, x + 1, y, mapOf("pois" to listOf(TestMvt.point(c(1, 0).first, c(1, 0).second, "kind" to "pharmacy", "name" to "Farmacia Sol")))),
            (x + 5 to y + 5) to TestMvt.tile(z, x + 5, y + 5, mapOf("roads" to listOf(TestMvt.line(listOf(c(5, 5), c(5, 5).first to c(5, 5).second + 0.001), "kind" to "minor_road", "name" to "Calle del Pez")))),
        )
        val f = archive(tiles, repeatOf = x + 5 to y + 5)
        val scan = scanOf(f)
        assertEquals(z, scan.maxZoom)
        var visited = 0
        scan.forEachTile(z) { _, _, _, _ -> visited++ }
        assertEquals(3, visited, "each distinct z15 tile once (the run of repeats and the z0–8 tiles are not read)")
        val out = ByteArrayOutputStream()
        val progress = ArrayList<Float>()
        val st = SearchIndexBuilder.build(scan, object : ByteSink { override fun write(b: ByteArray, off: Int, len: Int) = out.write(b, off, len) },
            "zone:test", System::currentTimeMillis, progress = { progress += it })
        scan.close()
        assertEquals(3, st.tiles); assertEquals(4, st.records)
        assertEquals(1f, progress.last())
        val r = SearchIndexReader(MemoryIndex(out.toByteArray()))
        assertEquals("zone:test", r.meta)
        assertEquals("Hospital Clínico San Carlos", r.find(SearchText.tokens("clinico")).single().name)
        assertEquals("Calle del Pez", r.find(SearchText.tokens("pez")).single().name)
        val sol = r.find(SearchText.tokens("farmacia sol")).single()
        assertEquals(c(1, 0).first, sol.lat, 1e-5); assertEquals(c(1, 0).second, sol.lon, 1e-5)
        assertEquals("Madrid", r.locality(sol.lat, sol.lon))
    }

    @Test
    fun streetAndHouseNumbersOfATile() {
        val x = TileMath.lonToX(-3.70, z); val y = TileMath.latToY(40.42, z)
        val lat = TileMath.yToLat(y + 0.5, z); val w = TileMath.xToLon(x + 0.1, z); val e = TileMath.xToLon(x + 0.9, z)
        val t = TestMvt.tile(z, x, y, mapOf(
            "roads" to listOf(
                TestMvt.line(listOf(lat to w, lat to e), "kind" to "minor_road", "name" to "Calle Mayor"),
                TestMvt.line(listOf(lat + 0.002 to w, lat + 0.002 to e), "kind" to "minor_road", "name" to "Calle de Toledo"),
            ),
            "buildings" to listOf(
                TestMvt.point(lat + 0.0002, (w + e) / 2, "kind" to "address", "addr_housenumber" to "5"),
                TestMvt.point(lat + 0.0021, (w + e) / 2, "kind" to "address", "addr_housenumber" to "5"),
                TestMvt.point(lat - 0.0002, (w + e) / 2, "kind" to "address", "addr_housenumber" to "7 B"),
            ),
        ))
        val (lines, pts) = SearchMvt.streetAndNumbers(t, z, x, y, SearchText.key("calle mayor"), "5")
        assertEquals(1, lines.size)
        assertEquals(2, pts.size) // both number 5; MapSearch keeps the one next to Calle Mayor
        assertEquals(1, SearchMvt.streetAndNumbers(t, z, x, y, SearchText.key("Calle Mayor"), "7b").second.size)
    }

    @Test
    fun searchFindsCoordinatesAndMyPoints() = runBlocking {
        val c = MapSearch.search("40.4168, -3.7038", 40.0, -3.0, emptyList(), "es")
        assertEquals(HitSource.COORDS, c.hits.single().source)
        assertEquals(40.4168, c.hits.single().lat, 1e-9)
        assertEquals(HitSource.COORDS, MapSearch.search("30T 440291 4474254", 40.0, -3.0, emptyList(), "es").hits.single().source)
        assertEquals(HitSource.COORDS, MapSearch.search("40°25'N 3°42'O", 40.0, -3.0, emptyList(), "es").hits.single().source)
        val points = listOf(
            MyPoint("a", "Casa de la abuela", "home", 40.1, -3.1),
            MyPoint("b", "Fuente del parque", "water", 40.2, -3.2, note = "potable en verano"),
            MyPoint("c", "Almacén", "cache", 40.3, -3.3),
        )
        assertEquals(listOf("Casa de la abuela"), MapSearch.search("abuela", 40.0, -3.0, points, "es").hits.map { it.name })
        assertEquals(listOf("Almacén"), MapSearch.search("ALMACEN", 40.0, -3.0, points, "es").hits.map { it.name })
        assertEquals(listOf("Fuente del parque"), MapSearch.search("potable", 40.0, -3.0, points, "es").hits.map { it.name })
        assertTrue(MapSearch.search("a", 40.0, -3.0, points, "es").hits.isEmpty())
    }
}
