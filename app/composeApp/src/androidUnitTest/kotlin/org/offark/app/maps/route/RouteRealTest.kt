package org.offark.app.maps.route

import java.io.File
import kotlin.test.Test
import kotlin.test.assertTrue

/**
 * Opt-in (F81): walking routes over real basemap tiles, timed on the JVM.
 * `OFFARK_ROUTE_TILES=<folder>` with z15 tiles as `15_<x>_<y>.mvt` (uncompressed MVT, Protomaps v4), e.g. the
 * 24 tiles of central Madrid used to try the idea (they straddle two blocks, so the join between blocks is
 * exercised too). Lengths walked on the probe: Sol → Atocha 1 757 m, Plaza Mayor → Palacio Real 632 m.
 */
class RouteRealTest {
    @Test
    fun walkingInMadrid() {
        val dir = System.getenv("OFFARK_ROUTE_TILES")?.let(::File) ?: return println("OFFARK_ROUTE_TILES not set: skipped")
        var built = 0
        val cache = HashMap<Pair<Int, Int>, RoadBlock?>()
        val source = BlockSource { bx, by ->
            cache.getOrPut(bx to by) {
                val t0 = System.nanoTime()
                val b = RoadBlockBuilder.build(bx, by, { x, y -> File(dir, "15_${x}_$y.mvt").takeIf { it.isFile }?.readBytes() })
                built++
                val bytes = b.encode()
                println("block $bx/$by: ${b.nodes} nodes, ${b.edges} edges, ${bytes.size / 1024} kB, ${(System.nanoTime() - t0) / 1_000_000} ms")
                RoadBlock.decode(bytes)
            }
        }
        val trips = listOf(
            Triple("Sol -> Atocha", doubleArrayOf(40.416858, -3.70352), doubleArrayOf(40.407304, -3.690502)) to 1757.0,
            Triple("Plaza Mayor -> Palacio Real", doubleArrayOf(40.415689, -3.707617), doubleArrayOf(40.417858, -3.713264)) to 632.0,
            Triple("Sol -> Puerta de Alcala", doubleArrayOf(40.416858, -3.70352), doubleArrayOf(40.419963, -3.688818)) to 1311.0,
            Triple("Opera -> Lavapies", doubleArrayOf(40.418305, -3.709769), doubleArrayOf(40.408637, -3.701022)) to 1472.0,
        )
        val net = RoadNet(source)
        for ((t, probe) in trips) {
            val (name, a, b) = t
            for (mode in TravelMode.entries) {
                val t0 = System.nanoTime()
                val from = net.snap(a[0], a[1], mode); val to = net.snap(b[0], b[1], mode)
                val r = if (from != null && to != null) net.route(from, to, mode) else RouteOutcome.NoRoad
                val ms = (System.nanoTime() - t0) / 1_000_000
                val line = when (r) {
                    is RouteOutcome.Found -> "${r.path.metres.toInt()} m, ${(r.path.seconds / 60).toInt()} min, ${r.path.lats.size} points"
                    else -> r.toString()
                }
                println("$name $mode: $line ($ms ms)")
                if (mode == TravelMode.FOOT) {
                    assertTrue(r is RouteOutcome.Found, "$name: $r")
                    assertTrue(r.path.metres in probe * 0.9..probe * 1.15, "$name: ${r.path.metres} m vs $probe m")
                }
            }
        }
        println("blocks built: $built, nodes loaded: ${net.loadedNodes}")
    }
}
