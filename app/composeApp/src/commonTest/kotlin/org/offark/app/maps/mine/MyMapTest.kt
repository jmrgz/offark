package org.offark.app.maps.mine

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.offark.app.data.StoredPlan
import org.offark.app.maps.MapStyle
import org.offark.app.maps.OverlayColors
import org.offark.app.maps.StyleZone
import org.offark.app.tools.algo.Coords
import kotlin.coroutines.startCoroutine
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Runs a suspending block that never really suspends (the fake store), without kotlinx-coroutines-test. */
private fun runSync(block: suspend () -> Unit) {
    var result: Result<Unit>? = null
    block.startCoroutine(kotlin.coroutines.Continuation(kotlin.coroutines.EmptyCoroutineContext) { result = it })
    (result ?: error("suspended")).getOrThrow()
}

private fun near(a: Double, b: Double, eps: Double = 1e-4) = assertTrue(abs(a - b) < eps, "$a != $b (±$eps)")

class CoordParseTest {
    private fun check(text: String, lat: Double, lon: Double, eps: Double = 1e-4) {
        val p = assertNotNull(CoordParse.parse(text), "could not parse: $text")
        near(p.first, lat, eps); near(p.second, lon, eps)
    }

    @Test fun decimal() {
        check("40.4168, -3.7038", 40.4168, -3.7038)
        check("40,4168; -3,7038", 40.4168, -3.7038)
        check("  40.4168   -3.7038 ", 40.4168, -3.7038)
    }

    @Test fun decimalWithHemispheres() {
        check("40.4168N 3.7038W", 40.4168, -3.7038)
        check("N40.4168 W3.7038", 40.4168, -3.7038)
        check("40,4168 N, 3,7038 O", 40.4168, -3.7038)
        check("3.7038W 40.4168N", 40.4168, -3.7038) // longitude first
        check("33.8688 S 151.2093 E", -33.8688, 151.2093)
    }

    @Test fun dmsAndDm() {
        check("40°25'00.5\"N 3°42'13.7\"W", 40 + 25 / 60.0 + 0.5 / 3600, -(3 + 42 / 60.0 + 13.7 / 3600))
        check("40 25 0.5 N, 3 42 13.7 O", 40 + 25 / 60.0 + 0.5 / 3600, -(3 + 42 / 60.0 + 13.7 / 3600))
        check("40º25.008'N 3º42.228'W", 40 + 25.008 / 60, -(3 + 42.228 / 60))
        check("40°25′00″N 3°42′14″W", 40 + 25 / 60.0, -(3 + 42 / 60.0 + 14 / 3600.0))
        check("40°25'00.5\" -3°42'13.7\"", 40 + 25 / 60.0 + 0.5 / 3600, -(3 + 42 / 60.0 + 13.7 / 3600))
        // Round trip with our own formatter
        val text = Coords.toDms(40.41681, true) + " " + Coords.toDms(-3.70379, false)
        check(text, 40.41681, -3.70379, 1e-4)
    }

    @Test fun utm() {
        val u = Coords.toUtm(40.4168, -3.7038)!!
        check(u.format(), 40.4168, -3.7038, 1e-4)
        check("30 T 440291E 4474254N", Coords.fromUtm(30, false, 440291.0, 4474254.0).first, Coords.fromUtm(30, false, 440291.0, 4474254.0).second)
        val s = Coords.toUtm(-33.8688, 151.2093)!!
        check(s.format(), -33.8688, 151.2093, 1e-4)
    }

    @Test fun rejects() {
        for (t in listOf("", "hola", "40.4", "95, 10", "40°61'00\"N 3°00'00\"W", "N40 N3", "30T 12 34", "Calle Mayor 3, Madrid")) {
            assertNull(CoordParse.parse(t), t)
        }
    }
}

class GpxTest {
    // Garmin-style: namespaces, prefixed extensions, metadata with link, BOM, CRLF, entities.
    private val garmin = "﻿<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"no\" ?>\r\n" + """
<gpx xmlns="http://www.topografix.com/GPX/1/1" xmlns:gpxx="http://www.garmin.com/xmlschemas/GpxExtensions/v3"
     xmlns:gpxtpx="http://www.garmin.com/xmlschemas/TrackPointExtension/v1" creator="eTrex 32x" version="1.1"
     xmlns:xsi="http://www.w3.org/2001/XMLSchema-instance">
  <metadata><link href="http://www.garmin.com"><text>Garmin International</text></link><time>2026-10-03T08:12:44Z</time></metadata>
  <wpt lat="40.41680" lon="-3.70380"><ele>655.2</ele><time>2026-10-03T08:00:00Z</time><name>Fuente &amp; plaza</name>
    <cmt>agua potable</cmt><sym>Drinking Water</sym><extensions><gpxx:WaypointExtension><gpxx:DisplayMode>SymbolAndName</gpxx:DisplayMode></gpxx:WaypointExtension></extensions></wpt>
  <wpt lat="40.42" lon="-3.71"><name>Casa de la abuela</name><sym>Residence</sym></wpt>
  <trk><name>Paseo &lt;Retiro&gt;</name><extensions><gpxx:TrackExtension><gpxx:DisplayColor>Magenta</gpxx:DisplayColor></gpxx:TrackExtension></extensions>
    <trkseg>
      <trkpt lat="40.4153" lon="-3.6845"><ele>662.1</ele><time>2026-10-03T08:12:44Z</time>
        <extensions><gpxtpx:TrackPointExtension><gpxtpx:hr>98</gpxtpx:hr><gpxtpx:cad>0</gpxtpx:cad></gpxtpx:TrackPointExtension></extensions></trkpt>
      <trkpt lat="40.4160" lon="-3.6850"><ele>663.0</ele><time>2026-10-03T08:13:44.250Z</time></trkpt>
      <trkpt lat="40.4170" lon="-3.6860"><ele>664.0</ele><time>2026-10-03T10:14:44+02:00</time></trkpt>
    </trkseg>
    <trkseg>
      <trkpt lat="40.4180" lon="-3.6870"/>
      <trkpt lat="40.4190" lon="-3.6880"/>
    </trkseg>
  </trk>
</gpx>
"""

    // OsmAnd-style: osmand: extensions, CDATA, comments, a GPX 1.0 route (rte) and a DOCTYPE-free 1.0 header.
    private val osmand = """<?xml version='1.0' encoding='UTF-8' standalone='yes' ?>
<!-- exported by OsmAnd -->
<gpx version="1.0" creator="OsmAnd Maps 4.8" xmlns="http://www.topografix.com/GPX/1/0" xmlns:osmand="https://osmand.net">
  <name><![CDATA[Evacuación <norte>]]></name>
  <rte><name>Ruta alternativa</name>
    <rtept lat='40.5' lon='-3.6'><name>A</name></rtept>
    <rtept lat='40.6' lon='-3.5'><name>B</name><osmand:icon>special_star</osmand:icon></rtept>
  </rte>
  <wpt lat="40.55" lon="-3.55"><name>Gasolinera &#233;xito &#x1F4A7;</name><type>Gas station</type><extensions><osmand:color>#ff0000</osmand:color></extensions></wpt>
</gpx>"""

    @Test fun parsesGarminWithExtensions() {
        val g = Gpx.parse(garmin)
        assertEquals(2, g.waypoints.size)
        assertEquals("Fuente & plaza", g.waypoints[0].name)
        assertEquals("agua potable", g.waypoints[0].desc)
        assertEquals(PointType.WATER, Gpx.typeOf(g.waypoints[0]))
        assertEquals(PointType.HOME, Gpx.typeOf(g.waypoints[1]))
        assertEquals(1, g.tracks.size)
        val t = g.tracks[0]
        assertEquals("Paseo <Retiro>", t.name)
        assertEquals(2, t.segments.size)
        assertEquals(3, t.segments[0].size)
        assertEquals(2, t.segments[1].size)
        near(t.segments[0][0].ele!!, 662.1)
        assertEquals(Gpx.parseTime("2026-10-03T08:12:44Z"), t.segments[0][0].time)
        assertEquals(Gpx.parseTime("2026-10-03T08:13:44Z")!! + 250, t.segments[0][1].time)
        // +02:00 is two hours ahead of UTC
        assertEquals(Gpx.parseTime("2026-10-03T08:14:44Z"), t.segments[0][2].time)
    }

    @Test fun parsesOsmandRouteCdataAndEntities() {
        val g = Gpx.parse(osmand)
        assertEquals("Evacuación <norte>", g.name)
        assertEquals(1, g.tracks.size)
        assertEquals("Ruta alternativa", g.tracks[0].name)
        assertEquals(2, g.tracks[0].points)
        assertEquals("Gasolinera éxito 💧", g.waypoints.single().name)
        assertEquals(PointType.FUEL, Gpx.typeOf(g.waypoints.single()))
    }

    @Test fun rejectsNonGpx() {
        assertFailsWith<GpxException> { Gpx.parse("<html><body>hola</body></html>") }
        assertFailsWith<GpxException> { Gpx.parse("<gpx><trk><name>roto") }
        assertTrue(Gpx.parse("<gpx version=\"1.1\"></gpx>").isEmpty)
    }

    @Test fun writeParseRoundTrip() {
        val segs = listOf(
            listOf(TrackPt(40.1234567, -3.7654321, 650.5, Gpx.parseTime("2026-11-17T10:00:00Z")!!), TrackPt(40.124, -3.766, null, 0)),
            listOf(TrackPt(40.2, -3.8), TrackPt(40.21, -3.81, 700.0, Gpx.parseTime("2026-11-17T11:00:05Z")!!)),
        )
        val p = MyPoint("a", "Alijo \"norte\" & <sur>", PointType.CACHE.key, 40.5, -3.5, "bajo la piedra\nsegunda línea", 1_763_373_600_000)
        val xml = Gpx.write("Mis cosas", listOf(GpxTrack("Ruta a casa", "por el río", segs)), listOf(Gpx.waypointOf(p)), 1_763_373_600_000)
        val g = Gpx.parse(xml)
        assertEquals("Mis cosas", g.name)
        val t = g.tracks.single()
        assertEquals("Ruta a casa", t.name); assertEquals("por el río", t.desc)
        assertEquals(segs, t.segments)
        val w = g.waypoints.single()
        assertEquals(p.name, w.name); assertEquals(p.note, w.desc); assertEquals(p.created, w.time)
        assertEquals(PointType.CACHE, Gpx.typeOf(w))
        near(w.lat, 40.5); near(w.lon, -3.5)
    }

    @Test fun times() {
        assertEquals(0L, Gpx.parseTime("1970-01-01T00:00:00Z"))
        assertEquals(1_763_373_600_000L, Gpx.parseTime("2025-11-17T10:00:00Z"))
        assertEquals("2025-11-17T10:00:00Z", Gpx.formatTime(1_763_373_600_000L))
        assertEquals(Gpx.parseTime("2025-11-17T10:00:00Z"), Gpx.parseTime("2025-11-17T05:00:00-05:00"))
        assertNull(Gpx.parseTime("ayer"))
    }
}

class RouteMathTest {
    @Test fun distanceBearing() {
        // Puerta del Sol -> Cibeles: about 1.2 km, roughly east
        val leg = Leg.between(40.4169, -3.7035, 40.4193, -3.6931)
        assertTrue(leg.distanceM in 850.0..950.0, "${leg.distanceM}")
        assertTrue(leg.bearingDeg in 65.0..80.0, "${leg.bearingDeg}")
        assertTrue(leg.format().endsWith("E"), leg.format())
        // Due north 1 degree of latitude ~ 111 km
        val n = Leg.between(40.0, -3.0, 41.0, -3.0)
        near(n.bearingDeg, 0.0, 1e-6); assertTrue(abs(n.distanceM - 111_195) < 200)
    }

    @Test fun lengthAndSimplify() {
        val line = (0..100).map { TrackPt(40.0 + it * 0.0001, -3.0) } // ~1.1 km straight
        assertTrue(abs(RouteMath.length(listOf(line)) - 1112.0) < 5)
        assertEquals(2, RouteMath.simplify(line, 2.0).size)
        val zig = listOf(TrackPt(40.0, -3.0), TrackPt(40.001, -3.0005), TrackPt(40.002, -3.0))
        assertEquals(3, RouteMath.simplify(zig, 5.0).size)
        val bb = RouteMath.bbox(listOf(line))
        near(bb[0], -3.0); near(bb[1], 40.0); near(bb[2], -3.0); near(bb[3], 40.01)
    }

    @Test fun trackFilter() {
        assertTrue(TrackFilter.accept(null, 40.0, -3.0, 8.0, 1000))
        assertFalse(TrackFilter.accept(null, 40.0, -3.0, 120.0, 1000)) // too inaccurate
        val last = TrackPt(40.0, -3.0, null, 1_000_000)
        assertFalse(TrackFilter.accept(last, 40.00003, -3.0, 5.0, 1_020_000)) // 3 m: jitter
        assertFalse(TrackFilter.accept(last, 40.0002, -3.0, 5.0, 1_005_000)) // 22 m but only 5 s later
        assertTrue(TrackFilter.accept(last, 40.0002, -3.0, 5.0, 1_011_000))
        assertFalse(TrackFilter.accept(last, 40.0002, -3.0, 48.0, 1_011_000)) // ±48 m: too inaccurate
        assertFalse(TrackFilter.accept(null, 40.0, -3.0, 25.0, 1000)) // first point needs ±20 m
        assertTrue(TrackFilter.accept(last, 40.0003, -3.0, 25.0, 1_011_000)) // 33 m > ±25 m
        assertFalse(TrackFilter.accept(last, 40.0002, -3.0, 25.0, 1_011_000)) // 22 m < ±25 m: wander
        assertFalse(TrackFilter.accept(last, 40.01, -3.0, 5.0, 1_011_000)) // 1.1 km in 11 s
    }

    @Test fun trackSpikes() {
        // Walking north 15 m every 10 s; every 4th fix the GPS throws it 40 m east and then comes back.
        val walk = (0..40).map { i ->
            val lon = if (i % 4 == 2) -3.0 + 0.00047 else -3.0
            TrackPt(40.0 + i * 0.000135, lon, null, 1_000_000L + i * 10_000L)
        }
        val raw = RouteMath.length(listOf(walk))
        val clean = TrackFilter.clean(walk)
        val straight = Coords.distance(walk.first().lat, walk.first().lon, walk.last().lat, walk.last().lon)
        assertTrue(raw > straight * 1.8, "raw $raw")
        assertTrue(clean.none { it.lon != -3.0 }, "spikes left")
        assertTrue(abs(RouteMath.length(listOf(clean)) - straight) < 1.0)
        // A real U-turn of 100 m out and back keeps its tip (legs are long and points are dense).
        val uTurn = (0..10).map { TrackPt(40.0 + it * 0.0001, -3.0, null, it * 10_000L) } +
            (9 downTo 0).map { TrackPt(40.0 + it * 0.0001, -3.00002, null, (20 - it) * 10_000L) }
        assertEquals(uTurn.size, TrackFilter.clean(uTurn).size)
    }

    @Test fun shareText() {
        val p = MyPoint("x", "Fuente (vieja)", PointType.WATER.key, 40.41680, -3.70380, "detrás de la iglesia")
        val t = PointShare.text(p, "Agua", "¿Queda algo?: Hay", null)
        assertTrue("40.41680, -3.70380" in t)
        assertTrue("UTM 30T" in t)
        assertTrue(t.endsWith("geo:40.416800,-3.703800?q=40.416800,-3.703800(Fuente%20%20vieja)"), t)
    }
}

/** In-memory stand-in for SecurePlanStore. */
private class FakeDocs : SecretDocs {
    val docs = HashMap<String, String>()
    override suspend fun read(id: String) = docs[id]
    override suspend fun write(id: String, text: String) { docs[id] = text }
    override suspend fun delete(id: String) { docs.remove(id) }
}

class MyMapRepoTest {
    private val route = MyRoute(
        "r1", "A casa de los tíos", listOf(listOf(TrackPt(40.0, -3.0, 600.0, 1000), TrackPt(40.001, -3.001)), listOf(TrackPt(40.002, -3.002), TrackPt(40.003, -3.003, null, 5000))),
        note = "por la vía pecuaria", created = 42, origin = "rec", planRoute = true,
    )

    @Test fun pointsRoundTrip() = runSync {
        val docs = FakeDocs()
        val repo = MyMapRepo(docs)
        assertTrue(repo.loadPoints().isEmpty())
        val ps = listOf(
            MyPoint("1", "Casa", PointType.HOME.key, 40.0, -3.0, created = 1, confirmed = 2),
            MyPoint("2", "Alijo", PointType.CACHE.key, 40.1, -3.1, "bajo el puente", 3, 4, Stock.EMPTY.key),
        )
        repo.savePoints(ps)
        assertEquals(ps, MyMapRepo(docs).loadPoints())
        assertEquals(Stock.EMPTY, repo.loadPoints()[1].stockStatus)
    }

    @Test fun routesRoundTripAndDelete() = runSync {
        val docs = FakeDocs()
        val repo = MyMapRepo(docs)
        val idx = repo.saveRoute(route)
        assertEquals(1, idx.size)
        assertEquals(4, idx[0].points); assertTrue(idx[0].planRoute); assertEquals(4, idx[0].bbox.size)
        assertEquals(route, repo.loadRoute("r1"))
        repo.updateRoute("r1", "Ruta norte", "", false)
        assertEquals("Ruta norte", repo.loadRoute("r1")!!.name)
        assertFalse(repo.loadRouteIndex()[0].planRoute)
        assertTrue(repo.deleteRoute("r1").isEmpty())
        assertNull(repo.loadRoute("r1"))
        assertNull(docs.docs[MyMapRepo.ROUTE + "r1"])
    }

    @Test fun codecIsCompactAndExact() {
        val text = RouteCodec.encode(route)
        assertEquals(route, RouteCodec.decode(text))
        assertTrue(text.lines().size <= 7, text)
        assertNull(RouteCodec.decode("not json"))
    }

    @Test fun recordingAndWipe() = runSync {
        val docs = FakeDocs()
        val repo = MyMapRepo(docs)
        repo.savePoints(listOf(MyPoint("1", "Casa", PointType.HOME.key, 40.0, -3.0)))
        repo.saveRoute(route)
        repo.saveRoute(route.copy(id = "r2"))
        val rec = RecordingState("rec1", 10, false, listOf(listOf(TrackPt(1.0, 2.0))))
        repo.saveRecording(rec)
        assertEquals(rec, repo.loadRecording())
        assertTrue(docs.docs.size >= 5)
        repo.wipe()
        assertTrue(docs.docs.isEmpty(), "left: ${docs.docs.keys}")
        assertTrue(repo.loadPoints().isEmpty()); assertTrue(repo.loadRouteIndex().isEmpty()); assertNull(repo.loadRecording())
    }

    @Test fun corruptDocumentsDoNotCrash() = runSync {
        val docs = FakeDocs()
        docs.docs[MyMapRepo.POINTS] = "{broken"
        docs.docs[MyMapRepo.ROUTES] = ""
        val repo = MyMapRepo(docs)
        assertTrue(repo.loadPoints().isEmpty()); assertTrue(repo.loadRouteIndex().isEmpty())
    }
}

class PlanPointsTest {
    @Test fun extractsOnlyCoordinates() {
        val meeting = StoredPlan(
            updated = 5,
            lists = mapOf("list:name" to listOf(
                mapOf("name" to "Plaza", "location" to "40.4168, -3.7038", "when" to "si hay fuego"),
                mapOf("name" to "Biblioteca", "location" to "Calle Mayor 3"), // an address: cannot be placed offline
                mapOf("name" to "", "location" to "30T 440291 4474254"),
            )),
        )
        val family = StoredPlan(values = mapOf("meet_near" to "Farola", "meet_near_loc" to "40°25'00\"N 3°42'13\"W", "dest_1_loc" to "41.0 -4.0"))
        val ps = PlanPoints.extract(meeting, family, mapOf("dest_1" to "Destino 1"), "Punto de encuentro")
        assertEquals(listOf("Plaza", "Punto de encuentro 3", "Farola", "Destino 1"), ps.map { it.name })
        assertEquals(PointType.HOME, ps.last().kind)
        assertTrue(ps.all { it.id.startsWith("plan:") })
        assertTrue(PlanPoints.extract(null, null, emptyMap(), "x").isEmpty())
    }
}

class MyMapGeoTest {
    @Test fun geoJsonIsValid() {
        val pts = listOf(MyPoint("1", "Casa \"A\"", PointType.HOME.key, 40.0, -3.0), MyPoint("2", "Agua", PointType.WATER.key, 40.1, -3.1, stock = Stock.EMPTY.key))
        val plan = listOf(MyPoint("plan:x", "Plaza", PointType.MEET.key, 40.2, -3.2))
        val fc = Json.parseToJsonElement(MyMapGeo.points(pts, plan, setOf(PointType.HOME.key))).jsonObject
        val fs = fc["features"]!!.jsonArray
        assertEquals(2, fs.size)
        val props = fs[0].jsonObject["properties"]!!.jsonObject
        assertEquals("water", props["t"]!!.jsonPrimitive.content); assertEquals("empty", props["s"]!!.jsonPrimitive.content)
        assertEquals("true", fs[1].jsonObject["properties"]!!.jsonObject["plan"]!!.jsonPrimitive.content)

        val r = Json.parseToJsonElement(MyMapGeo.routes(listOf(RouteMeta("r", "R")), mapOf("r" to listOf(listOf(TrackPt(1.0, 2.0), TrackPt(1.1, 2.1)), listOf(TrackPt(3.0, 4.0), TrackPt(3.1, 4.1)))))).jsonObject
        assertEquals("MultiLineString", r["features"]!!.jsonArray[0].jsonObject["geometry"]!!.jsonObject["type"]!!.jsonPrimitive.content)
        assertEquals(MyMapGeo.EMPTY, MyMapGeo.recording(listOf(listOf(TrackPt(1.0, 2.0)))))
        assertEquals(2, Json.parseToJsonElement(MyMapGeo.nav(40.0, -3.0, NavTarget("x", 41.0, -4.0))).jsonObject["features"]!!.jsonArray.size)
        assertEquals(MyMapGeo.EMPTY, MyMapGeo.nav(40.0, -3.0, null))
    }

    @Test fun styleHasMyLayersUnderMyPosition() {
        val template = """{"version":8,"sources":{"protomaps":{"type":"vector","url":"pmtiles://ZONE"}},"layers":[{"id":"background","type":"background"}]}"""
        val out = Json.parseToJsonElement(
            MapStyle.build(template, listOf(StyleZone("w", "pmtiles://x", true)), "es", OverlayColors("#111111", "#ffffff", "#111111", "#222222", "#ffffff")),
        ).jsonObject
        val src = out["sources"]!!.jsonObject
        assertEquals("true", src[MapStyle.SOURCE_MY_POINTS]!!.jsonObject["cluster"]!!.jsonPrimitive.content)
        assertNotNull(src[MapStyle.SOURCE_MY_ROUTES]); assertNotNull(src[MapStyle.SOURCE_REC]); assertNotNull(src[MapStyle.SOURCE_NAV])
        val ids = out["layers"]!!.jsonArray.map { it.jsonObject["id"]!!.jsonPrimitive.content }
        assertTrue(ids.indexOf(MapStyle.LAYER_ROUTE) < ids.indexOf(MapStyle.LAYER_POINT))
        assertTrue(ids.indexOf(MapStyle.LAYER_POINT) < ids.indexOf("offark-me"))
        assertTrue(MapStyle.LAYER_CLUSTER in ids)
    }
}
