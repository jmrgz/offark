package org.offark.app.maps

import org.offark.app.maps.relief.ContourTiles
import org.offark.app.maps.relief.DemTile
import org.offark.app.maps.relief.Terrarium
import java.io.File
import java.nio.ByteBuffer
import kotlin.test.Test
import kotlin.test.assertTrue

/**
 * Opt-in (F5): contour lines from a real elevation tile, timed on the JVM.
 * `OFFARK_RELIEF_ARGB=<file>`: 512×512 pixels as big-endian ARGB ints (a Mapterhorn WebP tile decoded on the PC,
 * e.g. with Pillow), `OFFARK_RELIEF_ZXY=12/2003/1538` (default: that tile, Sierra de Guadarrama).
 */
class ReliefRealTest {
    @Test
    fun contoursFromARealTile() {
        val path = System.getenv("OFFARK_RELIEF_ARGB") ?: return println("OFFARK_RELIEF_ARGB not set: skipped")
        val (z, x, y) = (System.getenv("OFFARK_RELIEF_ZXY") ?: "12/2003/1538").split('/').map { it.toInt() }
        val bb = ByteBuffer.wrap(File(path).readBytes())
        val dem = Terrarium.decode(IntArray(512 * 512) { bb.getInt() }, 512)
        println("elevation ${dem.elev.min()}..${dem.elev.max()} m")
        val src: (Int, Int, Int) -> DemTile? = { tz, tx, ty -> if (tz == z && tx == x && ty == y) dem else null }
        repeat(3) { ContourTiles.build(z, x, y, z, src) } // warm-up
        for ((mz, mx, my) in listOf(Triple(z, x, y), Triple(z + 1, 2 * x, 2 * y), Triple(z + 2, 4 * x + 1, 4 * y + 1))) {
            val t0 = System.nanoTime()
            val lines = ContourTiles.build(mz, mx, my, z, src)
            val ms = (System.nanoTime() - t0) / 1e6
            println("z$mz: ${lines.size} lines, ${lines.sumOf { it.lonLat.size / 2 }} points, ${"%.1f".format(ms)} ms")
            assertTrue(lines.isNotEmpty())
        }
    }
}
