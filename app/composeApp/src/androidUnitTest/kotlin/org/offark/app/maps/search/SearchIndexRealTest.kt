package org.offark.app.maps.search

import java.io.BufferedOutputStream
import java.io.File
import java.io.RandomAccessFile
import kotlin.test.Test
import kotlin.test.assertTrue

/**
 * Measurement on a real zone (not run by default): OFFARK_SEARCH_PMTILES=<a Protomaps z15 extract>, e.g.
 * `pmtiles extract https://build.protomaps.com/20261117.pmtiles madrid15.pmtiles --bbox=-3.80,40.36,-3.60,40.50 --maxzoom=15`.
 * Prints build time, index size and sample queries (numbers in app/README.md "Place search").
 */
class SearchIndexRealTest {
    @Test
    fun buildAndQueryARealZone() {
        val path = System.getenv("OFFARK_SEARCH_PMTILES") ?: return println("OFFARK_SEARCH_PMTILES not set: skipped")
        val src = File(path)
        val out = File.createTempFile("search", ".idx").apply { deleteOnExit() }
        val raf = RandomAccessFile(src, "r")
        val scan = PmtilesScan({ off, len -> ByteArray(len).also { raf.seek(off); raf.readFully(it) } }, { raf.close() })
        val st = BufferedOutputStream(out.outputStream(), 1 shl 16).use { o ->
            SearchIndexBuilder.build(scan, object : ByteSink { override fun write(b: ByteArray, off: Int, len: Int) = o.write(b, off, len) }, "test", System::currentTimeMillis)
        }
        scan.close()
        println("zone ${src.name}: ${src.length()} bytes, z${scan.maxZoom}, ${st.tiles} tiles -> ${st.records} records, ${st.tokens} tokens, " +
            "index ${out.length()} bytes (${"%.1f".format(out.length() * 100.0 / src.length())} % of the zone), built in ${st.millis} ms")
        val idx = RandomAccessFile(out, "r")
        val reader = SearchIndexReader(object : IndexIn {
            override val size = idx.length()
            override fun read(offset: Long, len: Int): ByteArray { val n = minOf(len.toLong(), size - offset).toInt(); return ByteArray(n).also { idx.seek(offset); idx.readFully(it) } }
        })
        for (q in listOf("la paz", "hospital", "farmacia goya", "alcala", "calle de alcala", "gran via", "retiro", "sol", "lavapies", "manzanares", "chamberi", "mercadona", "atocha")) {
            val t0 = System.nanoTime()
            val words = SearchText.tokens(q)
            val found = reader.find(words)
            val ms = (System.nanoTime() - t0) / 1e6
            val top = found.map { r -> r to MapSearch.textScore(r.name, r.alt, words) + MapSearch.kindBoost(r) - MapSearch.distPenalty(40.4168, -3.7038, r.lat, r.lon) }
                .sortedByDescending { it.second }.take(5).joinToString("; ") { (r, _) -> "${r.name} [${r.kind}]" + (reader.locality(r.lat, r.lon)?.let { " · $it" } ?: "") }
            println("'$q': ${found.size} matches in ${"%.1f".format(ms)} ms -> $top")
        }
        idx.close()
        assertTrue(st.records > 0)
    }
}
