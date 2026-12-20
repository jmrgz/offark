package org.offark.app.maps.route

import org.offark.app.maps.search.TestMvt
import kotlin.math.abs
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class RouteTest {
    // A block in Madrid (z12 tile 2005/1544): ~0.23 m per unit, 3 m ≈ 13 units.
    private val bx = 2005
    private val by = 1544
    private val x0 = bx * RoadBlock.SPAN
    private val y0 = by * RoadBlock.SPAN

    private fun seg(bx: Int = this.bx, by: Int = this.by, f: RoadBlockBuilder.Segments.() -> Unit) =
        RoadBlockBuilder.Segments(bx, by).apply(f).assemble()

    private fun RoadBlockBuilder.Segments.way(vararg pts: Int, c: Byte = RoadClass.RESIDENTIAL, flags: Int = 0) {
        for (i in 0 until pts.size / 2 - 1) add(x0 + pts[2 * i], y0 + pts[2 * i + 1], x0 + pts[2 * i + 2], y0 + pts[2 * i + 3], c, flags)
    }

    private fun RoadBlock.at(x: Int, y: Int): Int = (0 until nodes).first { nx[it] == x0 + x && ny[it] == y0 + y }
    private fun RoadBlock.degree(n: Int) = off[n + 1] - off[n]
    private fun net(vararg b: RoadBlock) = RoadNet({ x, y -> b.firstOrNull { it.bx == x && it.by == y } })

    private fun time(b: RoadBlock, from: Pair<Int, Int>, to: Pair<Int, Int>, mode: TravelMode): Double? {
        val n = net(b); n.slot(b.bx, b.by)
        val r = n.route(n.id(0, b.at(from.first, from.second)), n.id(0, b.at(to.first, to.second)), mode)
        return (r as? RouteOutcome.Found)?.path?.seconds
    }

    @Test fun crossingAtGradeGetsANode() {
        val b = seg { way(1000, 1000, 3000, 3000); way(1000, 3000, 3000, 1000) }
        val mid = b.at(2000, 2000)
        assertEquals(4, b.degree(mid))
        assertEquals(5, b.nodes)
        assertNotNull(time(b, 1000 to 1000, 1000 to 3000, TravelMode.FOOT))
    }

    @Test fun bridgeIsNotJoined() {
        val b = seg { way(1000, 1000, 3000, 3000); way(1000, 3000, 3000, 1000, flags = RoadClass.F_GRADE) }
        assertEquals(4, b.nodes)
        assertNull(time(b, 1000 to 1000, 1000 to 3000, TravelMode.FOOT))
    }

    @Test fun looseEndJoinsTheWayItStopsShortOf() {
        // A street ending 8 units (~2 m) before the avenue: joined. One ending 40 units (~9 m) short: not.
        val b = seg { way(1000, 2000, 5000, 2000); way(3000, 1000, 3000, 1992); way(4000, 3000, 4000, 2040) }
        assertNotNull(time(b, 3000 to 1000, 1000 to 2000, TravelMode.FOOT))
        assertNull(time(b, 4000 to 3000, 1000 to 2000, TravelMode.FOOT))
        // The avenue was cut where the street joins it.
        assertEquals(3, b.degree(b.at(3000, 2000)))
    }

    @Test fun repeatedPiecesAreDropped() {
        val b = seg { way(1000, 1000, 2000, 1000); way(2000, 1000, 1000, 1000); way(1000, 1000, 2000, 1000) }
        assertEquals(1, b.edges)
    }

    @Test fun oneWayBindsCarsAndBikesNotWalkers() {
        val b = seg {
            way(1000, 1000, 2000, 1000, flags = RoadClass.F_ONEWAY)
            way(1000, 1000, 1000, 3000); way(1000, 3000, 2000, 3000); way(2000, 3000, 2000, 1000) // the long way round
        }
        val a = 2000 to 1000; val o = 1000 to 1000
        val carWith = time(b, o, a, TravelMode.CAR)!!
        val carAgainst = time(b, a, o, TravelMode.CAR)!!
        assertTrue(carAgainst > carWith * 4, "against: $carAgainst, with: $carWith")
        val footWith = time(b, o, a, TravelMode.FOOT)!!
        assertEquals(footWith, time(b, a, o, TravelMode.FOOT)!!, 1e-3)
    }

    @Test fun profilesKeepToTheirWays() {
        val motorway = seg { way(1000, 1000, 9000, 1000, c = RoadClass.MOTORWAY) }
        assertNull(time(motorway, 1000 to 1000, 9000 to 1000, TravelMode.FOOT))
        assertNull(time(motorway, 1000 to 1000, 9000 to 1000, TravelMode.BIKE))
        assertNotNull(time(motorway, 1000 to 1000, 9000 to 1000, TravelMode.CAR))
        val footway = seg { way(1000, 1000, 9000, 1000, c = RoadClass.FOOTWAY) }
        assertNull(time(footway, 1000 to 1000, 9000 to 1000, TravelMode.CAR))
        assertNotNull(time(footway, 1000 to 1000, 9000 to 1000, TravelMode.FOOT))
        val private = seg { way(1000, 1000, 9000, 1000, flags = RoadClass.F_ACCESS_PRIVATE) }
        assertNull(time(private, 1000 to 1000, 9000 to 1000, TravelMode.FOOT))
        assertNull(time(private, 1000 to 1000, 9000 to 1000, TravelMode.CAR))
        // access=no: closed to cars, walkable (pedestrian streets are often tagged so) at a cost.
        val no = seg { way(1000, 1000, 9000, 1000, flags = RoadClass.F_ACCESS_NO) }
        assertNull(time(no, 1000 to 1000, 9000 to 1000, TravelMode.CAR))
        assertNotNull(time(no, 1000 to 1000, 9000 to 1000, TravelMode.FOOT))
    }

    @Test fun bikePrefersRoadsToFootways() {
        // Straight footway vs a road detour 40 % longer: the bike takes the road, the walker the footway.
        val b = seg {
            way(1000, 1000, 5000, 1000, c = RoadClass.FOOTWAY)
            way(1000, 1000, 3000, 2900); way(3000, 2900, 5000, 1000)
        }
        val foot = time(b, 1000 to 1000, 5000 to 1000, TravelMode.FOOT)!!
        val bike = time(b, 1000 to 1000, 5000 to 1000, TravelMode.BIKE)!!
        val m = 4000 * b.metresPerUnit
        assertEquals(m / (4.8 / 3.6), foot, 1.0)
        assertTrue(bike < m / (4.5 / 3.6), "bike $bike")
    }

    @Test fun aStarFindsTheQuickestRoute() {
        val rnd = Random(7)
        val classes = byteArrayOf(RoadClass.PRIMARY, RoadClass.RESIDENTIAL, RoadClass.FOOTWAY, RoadClass.STEPS, RoadClass.SERVICE, RoadClass.TRACK)
        val k = 18; val step = 1500
        val b = seg {
            for (i in 0 until k) for (j in 0 until k) {
                val x = 500 + i * step + rnd.nextInt(-300, 300); val y = 500 + j * step + rnd.nextInt(-300, 300)
                pts[i * k + j] = x to y
            }
            for (i in 0 until k) for (j in 0 until k) {
                val (x, y) = pts[i * k + j]!!
                if (i + 1 < k && rnd.nextInt(10) < 8) { val (x2, y2) = pts[(i + 1) * k + j]!!; way(x, y, x2, y2, c = classes[rnd.nextInt(classes.size)], flags = if (rnd.nextInt(5) == 0) RoadClass.F_ONEWAY else 0) }
                if (j + 1 < k && rnd.nextInt(10) < 8) { val (x2, y2) = pts[i * k + j + 1]!!; way(x, y, x2, y2, c = classes[rnd.nextInt(classes.size)], flags = if (rnd.nextInt(5) == 0) RoadClass.F_ONEWAY else 0) }
            }
        }
        var compared = 0
        for (mode in TravelMode.entries) repeat(25) {
            val a = rnd.nextInt(b.nodes); val z = rnd.nextInt(b.nodes)
            val best = dijkstra(b, a, z, mode)
            val n = net(b); n.slot(bx, by)
            val r = n.route(n.id(0, a), n.id(0, z), mode)
            if (best == null) assertTrue(r is RouteOutcome.NotFound, "$mode $a→$z")
            else { assertEquals(best, (r as RouteOutcome.Found).path.seconds, best * 1e-4 + 1e-3, "$mode $a→$z"); compared++ }
        }
        assertTrue(compared > 30)
    }

    private val pts = HashMap<Int, Pair<Int, Int>>()

    private fun dijkstra(b: RoadBlock, from: Int, to: Int, mode: TravelMode): Double? {
        val d = DoubleArray(b.nodes) { Double.MAX_VALUE }; val done = BooleanArray(b.nodes)
        d[from] = 0.0
        while (true) {
            var v = -1
            for (i in 0 until b.nodes) if (!done[i] && d[i] < Double.MAX_VALUE && (v < 0 || d[i] < d[v])) v = i
            if (v < 0) return null
            if (v == to) return d[v]
            done[v] = true
            for (q in b.off[v] until b.off[v + 1]) {
                val e = b.adj[q] shr 1; val fwd = b.adj[q] and 1 == 0
                val c = mode.seconds(b.ecls[e], b.eflags[e].toInt(), b.elen[e], fwd)
                if (c < 0) continue
                val o = if (fwd) b.eb[e] else b.ea[e]
                if (d[v] + c < d[o]) d[o] = d[v] + c
            }
        }
    }

    @Test fun waysCutAtTheBlockEdgeAreJoinedAgain() {
        // One street from block A into its east neighbour B: each block keeps its part, the net joins them.
        val s = RoadBlock.SPAN
        val a = seg { add(x0 + s - 3000, y0 + 2000, x0 + s + 3000, y0 + 2001, RoadClass.RESIDENTIAL, 0) }
        val b = seg(bx + 1, by) { add(x0 + s - 3000, y0 + 2000, x0 + s + 3000, y0 + 2001, RoadClass.RESIDENTIAL, 0) }
        assertEquals(1, a.east.size); assertEquals(1, b.west.size)
        val n = net(a, b)
        val sa = n.slot(bx, by)
        val from = n.id(sa, (0 until a.nodes).first { a.nx[it] == x0 + s - 3000 })
        // B is loaded by the search when it reaches the edge.
        val sb = n.slot(bx + 1, by)
        val to = n.id(sb, (0 until b.nodes).first { b.nx[it] == x0 + s + 3000 })
        val r = n.route(from, to, TravelMode.FOOT)
        assertTrue(r is RouteOutcome.Found)
        assertEquals(6000 * a.metresPerUnit, r.path.metres, 1.0)
    }

    @Test fun blockEdgeLoadsTheNextBlockOnDemand() {
        val s = RoadBlock.SPAN
        val a = seg { add(x0 + s - 3000, y0 + 2000, x0 + s + 3000, y0 + 2000, RoadClass.RESIDENTIAL, 0) }
        val b = seg(bx + 1, by) { add(x0 + s - 3000, y0 + 2000, x0 + s + 3000, y0 + 2000, RoadClass.RESIDENTIAL, 0) }
        var loads = 0
        val n = RoadNet({ x, y -> loads++; listOf(a, b).firstOrNull { it.bx == x && it.by == y } })
        val lat = RoadBlock.yToLat((y0 + 2000).toDouble())
        val from = n.snap(lat, RoadBlock.xToLon((x0 + s - 2990).toDouble()), TravelMode.FOOT)!!
        val to = n.snap(lat, RoadBlock.xToLon((x0 + s + 2990).toDouble()), TravelMode.FOOT)!!
        assertTrue(n.route(from, to, TravelMode.FOOT) is RouteOutcome.Found)
        assertTrue(loads >= 2)
    }

    @Test fun encodeDecodeRoundTrip() {
        val b = seg { way(1000, 1000, 3000, 3000); way(1000, 3000, 3000, 1000, c = RoadClass.STEPS, flags = RoadClass.F_ONEWAY or RoadClass.F_ACCESS_NO) }
        val c = RoadBlock.decode(b.encode())!!
        assertEquals(b.bx, c.bx); assertEquals(b.by, c.by)
        assertTrue(b.nx.contentEquals(c.nx)); assertTrue(b.ny.contentEquals(c.ny))
        assertTrue(b.ea.contentEquals(c.ea)); assertTrue(b.eb.contentEquals(c.eb))
        assertTrue(b.ecls.contentEquals(c.ecls)); assertTrue(b.eflags.contentEquals(c.eflags))
        for (e in 0 until b.edges) assertTrue(abs(b.elen[e] - c.elen[e]) < 0.06f)
        assertNull(RoadBlock.decode(byteArrayOf(1, 2, 3)))
    }

    @Test fun classesFromTheBasemap() {
        assertNull(RoadClass.of("rail", "rail"))
        assertNull(RoadClass.of("other", "ladder"))
        assertEquals(RoadClass.LIVING, RoadClass.of("other", "living_street"))
        assertEquals(RoadClass.SIDEWALK, RoadClass.of("path", "sidewalk"))
        assertEquals(RoadClass.MOTORWAY, RoadClass.of("highway", "motorway"))
        assertEquals(RoadClass.UNCLASSIFIED, RoadClass.of("minor_road", null))
        val f = RoadClass.flags("yes", "private", true, null)
        assertTrue(f and RoadClass.F_ONEWAY != 0 && f and RoadClass.F_ACCESS_PRIVATE != 0 && f and RoadClass.F_GRADE != 0)
    }

    @Test fun walkingRouteIsDrawnWithTheRoutes() {
        val pts = listOf(org.offark.app.maps.mine.TrackPt(40.0, -3.0), org.offark.app.maps.mine.TrackPt(40.001, -3.001))
        val geo = org.offark.app.maps.mine.MyMapGeo
        val alone = kotlinx.serialization.json.Json.parseToJsonElement(geo.withDirections(geo.EMPTY, "directions", "A \"x\"", pts))
        assertTrue(alone.toString().contains("\"directions\""))
        val both = geo.withDirections("{\"type\":\"FeatureCollection\",\"features\":[{\"type\":\"Feature\"}]}", "directions", "x", pts)
        assertEquals(2, (kotlinx.serialization.json.Json.parseToJsonElement(both) as kotlinx.serialization.json.JsonObject)["features"].toString().split("\"Feature\"").size - 1)
        assertEquals(geo.EMPTY, geo.withDirections(geo.EMPTY, "directions", "x", null))
    }

    @Test fun buildsFromVectorTiles() {
        // Two streets crossing in an X in one z15 tile, plus a railway; built through the MVT reader.
        val tx = bx * RoadBlock.TILES + 3; val ty = by * RoadBlock.TILES + 4
        fun ll(fx: Double, fy: Double) = RoadBlock.yToLat((ty + fy) * RoadBlock.EXTENT) to RoadBlock.xToLon((tx + fx) * RoadBlock.EXTENT)
        val tile = TestMvt.tile(15, tx, ty, mapOf("roads" to listOf(
            TestMvt.line(listOf(ll(0.1, 0.1), ll(0.9, 0.9)), "kind" to "minor_road", "kind_detail" to "residential"),
            TestMvt.line(listOf(ll(0.1, 0.9), ll(0.9, 0.1)), "kind" to "path", "kind_detail" to "footway"),
            TestMvt.line(listOf(ll(0.1, 0.5), ll(0.9, 0.5)), "kind" to "rail", "kind_detail" to "rail"),
        )))
        val b = RoadBlockBuilder.build(bx, by, { x, y -> if (x == tx && y == ty) tile else null })
        assertEquals(5, b.nodes)
        assertEquals(4, b.edges)
        assertEquals(setOf(RoadClass.RESIDENTIAL, RoadClass.FOOTWAY), b.ecls.toSet())
    }
}
