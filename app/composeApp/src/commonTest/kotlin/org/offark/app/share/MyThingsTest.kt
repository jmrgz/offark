package org.offark.app.share

import org.offark.app.maps.mine.Gpx
import org.offark.app.maps.mine.GpxData
import org.offark.app.maps.mine.GpxTrack
import org.offark.app.maps.mine.GpxWaypoint
import org.offark.app.maps.mine.MyPoint
import org.offark.app.maps.mine.MyRoute
import org.offark.app.maps.mine.PointType
import org.offark.app.maps.mine.ReceivedGpx
import org.offark.app.maps.mine.TrackPt
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue

/** F36 "Mis cosas": personal things only when chosen one by one, sensitive places confirmed, forbidden set never. */
class MyThingsTest {
    private val fuente = MyPoint("p1", "Fuente del parque", PointType.OTHER.key, 40.1, -3.1)
    private val mirador = MyPoint("p2", "Mirador", PointType.OTHER.key, 40.2, -3.2)
    private val peligro = MyPoint("p3", "Puente roto", PointType.DANGER.key, 40.3, -3.3)
    private val alijo = MyPoint("p4", "Alijo del pinar", PointType.CACHE.key, 40.4, -3.4)
    private val casa = MyPoint("p5", "Casa de la abuela", PointType.HOME.key, 40.5, -3.5)
    private val plan = MyPoint("plan:meet_near", "Punto cercano", PointType.MEET.key, 40.6, -3.6)
    private val points = listOf(fuente, mirador, peligro, alijo, casa, plan)
    private val seg = listOf(TrackPt(40.0, -3.0), TrackPt(40.01, -3.01))
    private val rio = MyRoute("r1", "Ruta al río", listOf(seg), created = 1)
    private val evac = MyRoute("r2", "Evacuación", listOf(seg), created = 2, planRoute = true)

    private fun names(g: MineGpx): List<String> {
        val d = Gpx.parse(g.bytes.decodeToString())
        return d.waypoints.map { it.name } + d.tracks.map { it.name }
    }

    @Test
    fun manifestCarriesTheNewKinds() {
        val route = ShareItem("mine-route-ruta-al-rio", SharePolicy.KIND_ROUTE, "gpx", "Ruta al río", "ruta-al-río.gpx", 1234)
        val pts = ShareItem(MyThings.POINTS_ID, SharePolicy.KIND_POINTS, "gpx", "Mis puntos (2)", "mis-puntos.gpx", 900)
        val file = ShareItem("mine-file-video", SharePolicy.KIND_FILE, "file", "vídeo.mp4", "vídeo.mp4", 50_000_000, mime = "video/mp4")
        val m = ShareManifest(version = "1", from = "Móvil de Ana", items = listOf(route, pts, file))
        val back = assertIs<ShareManifests.Parsed.Ok>(ShareManifests.parse(ShareManifests.encode(m))).manifest
        assertEquals(m, back)
        assertEquals("Móvil de Ana", back.from)
        assertTrue(back.items.all { SharePolicy.isPersonal(it) })
        // Malformed personal items are dropped.
        val bad = listOf(
            route.copy(type = "zim"), route.copy(file = "x.zim"), route.copy(path = "maps/x.gpx"), route.copy(size = SharePolicy.MAX_GPX_BYTES + 1),
            file.copy(type = "zim"), file.copy(path = "docs/a.pdf"), file.copy(file = "../a.pdf"), file.copy(mime = "video/mp4; evil"),
            file.copy(id = "../x"), pts.copy(kind = "mine"),
        )
        val ok = assertIs<ShareManifests.Parsed.Ok>(ShareManifests.parse(ShareManifests.encode(ShareManifest(items = bad + file)))).manifest
        assertEquals(listOf(file), ok.items)
    }

    @Test
    fun personalItemsOnlyThroughMisCosasAndContentNeverDisguised() {
        val app = ShareItem("app", "app", "apk", "OffArk", "offark.apk", 10)
        val map = ShareItem("map-x", "map", "pmtiles", "X", "x.pmtiles", 10)
        val sneaky = ShareItem("mine-file-x", SharePolicy.KIND_FILE, "file", "x", "x.db", 10)
        val gpx = ShareItem("mine-points", SharePolicy.KIND_POINTS, "gpx", "P", "p.gpx", 10)
        // A personal kind inside the content list is never offered, even if its id is chosen.
        assertEquals(listOf(app), SharePolicy.offered(app, true, listOf(map, sneaky), setOf(sneaky.id)))
        // "Mis cosas" cannot carry content kinds either.
        assertEquals(listOf(app, gpx), SharePolicy.offered(app, true, emptyList(), emptySet(), listOf(map, gpx)))
    }

    @Test
    fun firstTickNeedsOnlyTheWifiWarning() {
        // Owner decision (18 nov 2026): stashes, home and Mi plan need no extra confirmation.
        var sel = MineSelection()
        assertIs<MineSelection.Toggle.NeedsWarning>(sel.toggle(MyThings.pointKey(alijo.id), true, MyThings.isSensitive(alijo)))
        sel = sel.copy(warned = true)
        for (p in listOf(fuente, alijo, casa, plan)) {
            assertFalse(MyThings.isSensitive(p), p.name)
            sel = assertIs<MineSelection.Toggle.Done>(sel.toggle(MyThings.pointKey(p.id), true, MyThings.isSensitive(p))).selection
        }
        sel = assertIs<MineSelection.Toggle.Done>(sel.toggle(MyThings.routeKey(evac.id), true, MyThings.isSensitive(evac))).selection
        assertEquals(setOf(fuente.id, alijo.id, casa.id, plan.id), sel.points)
        assertEquals(setOf(evac.id), sel.routes)
        sel = assertIs<MineSelection.Toggle.Done>(sel.toggle(MyThings.pointKey(alijo.id), false, false)).selection
        assertFalse(alijo.id in sel.points)
    }

    @Test
    fun selectAllTakesEveryPoint() {
        val sel = MyThings.selectAllPoints(MineSelection(), points)
        assertEquals(points.map { it.id }.toSet(), sel.points)
        assertEquals(emptySet(), MyThings.clearPoints(sel, points).points)
    }

    @Test
    fun gpxHasOnlyTheTickedThings() {
        val sel = MineSelection(routes = setOf(rio.id), points = setOf(fuente.id, peligro.id, alijo.id), warned = true)
        val out = MyThings.build(sel, points, listOf(rio, evac), "Mis puntos", 0)
        assertEquals(listOf("mine-route-ruta-al-r-o", MyThings.POINTS_ID), out.map { it.item.id })
        assertTrue(out.all { SharePolicy.isValid(it.item) && SharePolicy.isPersonal(it.item) })
        assertEquals(listOf("Ruta al río"), names(out[0]))
        assertEquals(listOf("Alijo del pinar", "Fuente del parque", "Puente roto"), names(out[1]).sorted())
        assertEquals(out[1].bytes.size.toLong(), out[1].item.size)
        val all = out.joinToString("") { it.bytes.decodeToString() }
        for (never in listOf("Mirador", "Casa de la abuela", "Punto cercano", "Evacuación")) assertFalse(never in all, never)
        // Waypoint types survive (the receiver knows a stash is a stash).
        assertTrue(PointType.CACHE in Gpx.parse(out[1].bytes.decodeToString()).waypoints.map { Gpx.typeOf(it) })
        // Nothing ticked, nothing built.
        assertTrue(MyThings.build(MineSelection(), points, listOf(rio), "P", 0).isEmpty())
    }

    @Test
    fun theForbiddenSetCannotComeThroughThePicker() {
        val pkg = "org.offark.app"
        // Our own FileProvider and any provider of the app.
        for (u in listOf(
            "content://org.offark.app.files/cache/share/offark.apk", "content://org.offark.app/x", "CONTENT://ORG.OFFARK.APP.FILES/x",
            "content://user@org.offark.app.files/x",
            // Documents whose address points into app storage (encoded or not).
            "content://com.android.externalstorage.documents/document/primary%3AAndroid%2Fdata%2Forg.offark.app%2Ffiles%2Fx.db",
            "content://com.android.externalstorage.documents/document/primary%253AAndroid%252Fdata%252Forg.offark.app%252Fa",
            "content://com.android.externalstorage.documents/document/primary%3AAndroid%2Fmedia%2Forg.offark.app%2Fa.mp4",
            "content://some.provider/root/data/data/org.offark.app/shared_prefs/offark.xml",
            "content://some.provider/root/data/user/0/org.offark.app/files/plans/mi_plan.enc",
            "content://some.provider/root/data/user_de/0/org.offark.app/x",
            // Not a content address at all.
            "file:///data/data/org.offark.app/files/x", "file:///sdcard/Download/a.pdf", "/sdcard/a.pdf", "",
        )) assertTrue(ShareForbidden.pickedUriRejected(u, pkg), u)
        for (u in listOf(
            "content://com.android.providers.media.documents/document/video%3A1234",
            "content://com.android.externalstorage.documents/document/primary%3ADCIM%2FCamera%2Fv.mp4",
            "content://com.android.externalstorage.documents/document/1234-ABCD%3AOffArk%2Fdocs%2Fmapa.pdf",
            "content://com.android.providers.downloads.documents/document/msf%3A42",
            "content://org.offark.application.other/x",
        )) assertFalse(ShareForbidden.pickedUriRejected(u, pkg), u)

        val roots = listOf("/data/user/0/org.offark.app", "/storage/emulated/0/Android/data/org.offark.app")
        for (p in listOf(
            "/data/user/0/org.offark.app/files/plans/mi_plan.enc", "/data/user/0/org.offark.app/shared_prefs/offark.xml",
            "/data/data/org.offark.app/databases/messages.db", "/storage/emulated/0/Android/data/org.offark.app/files/x",
            "/storage/emulated/0/DCIM/../Android/data/org.offark.app/files/x", "/data/user/0/org.offark.app",
            "/storage/1234-ABCD/Android/data/org.offark.app/files/maps/a.pmtiles",
        )) assertTrue(ShareForbidden.isInsideAppStorage(p, pkg, roots), p)
        for (p in listOf("/storage/emulated/0/DCIM/Camera/v.mp4", "/storage/1234-ABCD/OffArk/zim/a.zim", "/data/user/0/org.offark.app2/x", "/mnt/media_rw/USB/a.pdf"))
            assertFalse(ShareForbidden.isInsideAppStorage(p, pkg, roots), p)
    }

    @Test
    fun pickedNamesBecomeSafeFileNames() {
        assertEquals("vídeo de Ana.mp4", SharePolicy.safeFileName("vídeo de Ana.mp4"))
        assertEquals("b_c.pdf", SharePolicy.safeFileName("../a/b:c.pdf"))
        assertEquals("x.txt", SharePolicy.safeFileName("..x.txt"))
        assertEquals("archivo", SharePolicy.safeFileName(""))
        assertEquals("archivo", SharePolicy.safeFileName(".."))
        assertTrue(SharePolicy.isSafeFileName(SharePolicy.safeFileName("a\"b\u0001c\\d.mp4")))
    }

    @Test
    fun receivedGpxIsMarkedWithTheSender() {
        val data = GpxData(
            "Cosas de Ana",
            listOf(GpxTrack("Ruta al río", "", listOf(seg)), GpxTrack("", "", listOf(seg))),
            listOf(GpxWaypoint(40.0, -3.0, "Fuente", type = "offark:water"), GpxWaypoint(41.0, -3.0, "Alijo", type = "offark:cache")),
        )
        var n = 0
        val (routes, pts) = ReceivedGpx.build(data, "x.gpx", "Móvil\nde Ana", 99, { "id${n++}" })
        assertEquals(listOf("Ruta al río", "Cosas de Ana 2"), routes.map { it.name })
        assertTrue(routes.all { it.origin == ReceivedGpx.ORIGIN && it.from == "Móvil de Ana" && !it.planRoute })
        assertTrue(routes.all { it.meta().received && it.meta().from == "Móvil de Ana" })
        assertEquals(listOf(PointType.WATER, PointType.CACHE), pts.map { it.kind })
        assertTrue(pts.all { it.received && it.from == "Móvil de Ana" && it.created == 99L })
        // Mine stay mine.
        assertFalse(fuente.received || rio.meta().received)
        assertEquals("?", ReceivedGpx.cleanFrom("  "))
        assertEquals(60, ReceivedGpx.cleanFrom("x".repeat(200)).length)
    }

    @Test
    fun pageShowsSharedByThisPerson() {
        val g = MyThings.build(MineSelection(routes = setOf(rio.id), warned = true), points, listOf(rio), "P", 0).single().item
        val f = ShareItem("mine-file-v", SharePolicy.KIND_FILE, "file", "v<1>.mp4", "v1.mp4", 2_000_000, mime = "video/mp4")
        val html = SharePage.html(null, "1", listOf(g, f))
        assertTrue("Compartido por esta persona" in html)
        assertTrue("href=\"/d/${g.id}\"" in html && "href=\"/d/mine-file-v\" download=\"v1.mp4\"" in html)
        assertTrue("v&lt;1&gt;.mp4" in html && "<script" !in html)
        assertFalse("Más contenido" in html)
    }
}
