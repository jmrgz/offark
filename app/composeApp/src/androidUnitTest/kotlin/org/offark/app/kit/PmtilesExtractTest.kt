package org.offark.app.kit

import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.io.OutputStream
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class PmtilesExtractTest {
    @Test
    fun hilbertIdsRoundTripAndChildrenAreContiguous() {
        assertEquals(0L, Pmtiles3.zxyToId(0, 0, 0))
        assertEquals(1L, Pmtiles3.zxyToId(1, 0, 0))
        assertEquals(2L, Pmtiles3.zxyToId(1, 0, 1))
        assertEquals(3L, Pmtiles3.zxyToId(1, 1, 1))
        assertEquals(4L, Pmtiles3.zxyToId(1, 1, 0))
        assertEquals(5L, Pmtiles3.zxyToId(2, 0, 0))
        for (z in 0..7) for (x in 0 until (1L shl z)) for (y in 0 until (1L shl z)) {
            val id = Pmtiles3.zxyToId(z, x, y)
            assertEquals(Triple(z, x, y), Pmtiles3.idToZxy(id))
            if (z < 7) {
                // The property the bbox ranges rely on: children of position h are 4h..4h+3
                val h = id - Pmtiles3.baseId(z)
                val kids = listOf(0L to 0L, 1L to 0L, 0L to 1L, 1L to 1L).map { (dx, dy) -> Pmtiles3.zxyToId(z + 1, 2 * x + dx, 2 * y + dy) - Pmtiles3.baseId(z + 1) }.sorted()
                assertEquals((4 * h until 4 * h + 4).toList(), kids)
            }
        }
        // Spec examples (z/x/y -> id) from the PMTiles test suite
        assertEquals(19078479L, Pmtiles3.zxyToId(12, 3423, 1763))
    }

    @Test
    fun bboxRangesEqualBruteForce() {
        val bbox = listOf(-3.80, 40.36, -3.60, 40.50)
        for (maxZ in listOf(0, 3, 9)) {
            val r = TileRanges.bbox(bbox[0], bbox[1], bbox[2], bbox[3], 0, maxZ)
            val x0 = TileRanges.lonToX(bbox[0], maxZ); val x1 = TileRanges.lonToX(bbox[2], maxZ)
            val y0 = TileRanges.latToY(bbox[3], maxZ); val y1 = TileRanges.latToY(bbox[1], maxZ)
            val expect = HashSet<Long>()
            for (z in 0..maxZ) {
                val k = maxZ - z
                for (x in (x0 shr k)..(x1 shr k)) for (y in (y0 shr k)..(y1 shr k)) expect += Pmtiles3.zxyToId(z, x, y)
            }
            assertEquals(expect.size.toLong(), r.count, "z$maxZ count")
            for (id in expect) assertTrue(r.contains(id))
        }
        // Whole world at z6: one range covering every id of z0..6
        val w = TileRanges.bbox(-180.0, -85.0, 180.0, 85.0, 0, 6)
        assertEquals(1, w.size); assertEquals(Pmtiles3.baseId(7), w.count)
    }

    @Test
    fun directoryRoundTrip() {
        val e = Pmtiles3.Entries()
        var off = 0L
        for (i in 0 until 5000) { e.add(i * 3L + 7, off, 100 + i % 17, if (i % 5 == 0) 3 else 1); off += 100 + i % 17 }
        e.add(20000, 0, 100, 2) // repeated tile pointing back
        val d = Pmtiles3.decodeDirectory(Pmtiles3.encodeDirectory(e))
        assertEquals(e.size, d.size)
        for (i in 0 until e.size) {
            assertEquals(e.ids[i], d.ids[i]); assertEquals(e.offsets[i], d.offsets[i]); assertEquals(e.lengths[i], d.lengths[i]); assertEquals(e.runs[i], d.runs[i])
        }
    }

    @Test
    fun extractFromSyntheticArchiveHasExactlyTheTilesOfTheBbox() {
        val src = syntheticArchive(maxZoom = 8)
        val srcReader = PmtilesReader(FileRangeSource(src))
        assertTrue(srcReader.header.leafLength > 0, "the source must use leaf directories")
        val bbox = listOf(-10.0, 35.0, 5.0, 44.0)
        val plan = PmtilesExtractPlan.plan(FileRangeSource(src), bbox, 0, 7)
        val out = File.createTempFile("extract", ".pmtiles").apply { deleteOnExit() }
        out.outputStream().use { plan.write(FileRangeSource(src), it, 0) }
        assertEquals(plan.totalSize, out.length())
        System.getenv("KIT_DEBUG_OUT")?.let { d -> out.copyTo(File(d, "synthetic-extract.pmtiles"), true); src.copyTo(File(d, "synthetic-src.pmtiles"), true) }

        val r = PmtilesReader(FileRangeSource(out))
        assertEquals(0, r.header.minZoom); assertEquals(7, r.header.maxZoom)
        assertTrue(r.header.clustered)
        assertEquals(-100000000, r.header.minLonE7); assertEquals(440000000, r.header.maxLatE7)
        val ranges = TileRanges.bbox(bbox[0], bbox[1], bbox[2], bbox[3], 0, 7)
        var n = 0L
        for (z in 0..8) for (x in 0 until (1L shl z)) for (y in 0 until (1L shl z)) {
            val id = Pmtiles3.zxyToId(z, x, y)
            val got = r.tile(z, x, y)
            if (z <= 7 && ranges.contains(id)) {
                assertContentEquals(srcReader.tile(z, x, y), got, "tile $z/$x/$y"); n++
            } else assertNull(got, "tile $z/$x/$y must not be in the extract")
        }
        assertEquals(ranges.count, n)
        assertEquals(n, r.header.addressedTiles)
        // Repeated tiles stored once
        assertTrue(r.header.tileContents < r.header.addressedTiles)
        // The app's own header reader (maps/Pmtiles.kt) and the builder-compatible one agree
        val head = out.readBytes().copyOf(127)
        val app = org.offark.app.maps.Pmtiles.parseHeader(head)!!
        assertEquals(listOf(-10.0, 35.0, 5.0, 44.0), app.bbox)
        assertEquals(listOf(-10.0, 35.0, 5.0, 44.0), KitManifest.PmtilesFacts.parse(head)!!.bbox)
        pmtilesVerify(out)
    }

    @Test
    fun resumeAtAnyByteGivesTheSameFile() {
        val src = syntheticArchive(maxZoom = 7)
        val plan = PmtilesExtractPlan.plan(FileRangeSource(src), listOf(-20.0, 20.0, 30.0, 60.0), 0, 7)
        val full = ByteArrayOutputStream().also { plan.write(FileRangeSource(src), it, 0) }.toByteArray()
        assertEquals(plan.totalSize, full.size.toLong())
        // A source that dies after N bytes, then a resume from what was written; small gap/chunk to force many requests
        for (cut in listOf(1L, 126L, 127L, plan.prefix.size.toLong(), plan.prefix.size + 1L, full.size / 3L, full.size - 1L)) {
            val part = ByteArrayOutputStream()
            runCatching { plan.write(FileRangeSource(src), LimitedOut(part, cut), 0, gap = 64, maxChunk = 4096) }
            val written = part.size().toLong()
            assertTrue(written <= cut)
            plan.write(FileRangeSource(src), part, written, gap = 64, maxChunk = 4096)
            assertContentEquals(full, part.toByteArray(), "resume after $written bytes")
        }
    }

    @Test
    fun tooLargeZoneIsRefused() {
        val src = syntheticArchive(maxZoom = 6)
        assertFailsWith<PmtilesTooLargeException> { PmtilesExtractPlan.plan(FileRangeSource(src), null, 0, 6, maxTiles = 100) }
    }

    // ------------------------------------------------------------------ helpers
    /** Writes [out] only up to [limit] bytes, then fails like a dropped connection. */
    private class LimitedOut(val out: ByteArrayOutputStream, val limit: Long) : OutputStream() {
        override fun write(b: Int) { if (out.size() >= limit) throw IOException("cut"); out.write(b) }
        override fun write(b: ByteArray, off: Int, len: Int) {
            val room = (limit - out.size()).coerceAtLeast(0).coerceAtMost(len.toLong()).toInt()
            out.write(b, off, room)
            if (room < len) throw IOException("cut")
        }
    }

    companion object {
        /**
         * A clustered PMTiles v3 archive with every tile of z0..[maxZoom]: payload "z/x/y", except
         * "sea" tiles (x+y divisible by 5) that share one payload, so there are run-length entries
         * and repeated offsets. Big enough at z8 to need leaf directories.
         */
        fun syntheticArchive(maxZoom: Int): File {
            val e = Pmtiles3.Entries()
            val data = ByteArrayOutputStream()
            var seaOffset = -1L
            val sea = "sea".toByteArray()
            for (id in 0 until Pmtiles3.baseId(maxZoom + 1)) {
                val (z, x, y) = Pmtiles3.idToZxy(id)
                val isSea = (x + y) % 5 == 0L && z > 1
                if (isSea) {
                    if (seaOffset < 0) { seaOffset = data.size().toLong(); data.write(sea) }
                    val last = e.size - 1
                    if (last >= 0 && e.offsets[last] == seaOffset && e.ids[last] + e.runs[last] == id) e.runs[last]++
                    else e.add(id, seaOffset, sea.size, 1)
                } else {
                    val p = "$z/$x/$y".toByteArray()
                    e.add(id, data.size().toLong(), p.size, 1); data.write(p)
                }
            }
            val (root, leaves) = Pmtiles3.buildDirectories(e, Pmtiles3.COMPRESSION_GZIP)
            val meta = Pmtiles3.compress("""{"name":"synthetic","vector_layers":[]}""".toByteArray(), Pmtiles3.COMPRESSION_GZIP)
            val h = Pmtiles3.Header(127, root.size.toLong(), 127L + root.size, meta.size.toLong(), 127L + root.size + meta.size, leaves.size.toLong(),
                127L + root.size + meta.size + leaves.size, data.size().toLong(), Pmtiles3.baseId(maxZoom + 1), e.size.toLong(), 0, true,
                Pmtiles3.COMPRESSION_GZIP, 1, 1, 0, maxZoom, -1800000000, -850000000, 1800000000, 850000000, 0, 0, 0)
            h.tileContents = (0 until e.size).map { e.offsets[it] }.distinct().size.toLong()
            val f = Files.createTempFile("synthetic", ".pmtiles").toFile().apply { deleteOnExit() }
            f.outputStream().use { o -> o.write(Pmtiles3.serializeHeader(h)); o.write(root); o.write(meta); o.write(leaves); data.writeTo(o) }
            return f
        }

        /** `pmtiles verify` (go-pmtiles) when PMTILES points to the CLI. */
        fun pmtilesVerify(f: File) {
            val cli = KitTestSupport.pmtilesCli() ?: return println("PMTILES not set: go-pmtiles verify skipped")
            val (code, out) = KitTestSupport.run(cli, "verify", f.absolutePath)
            println("pmtiles verify ${f.name}: $out")
            assertEquals(0, code, out)
            assertNotNull(out)
        }
    }
}
