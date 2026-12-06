package org.offark.app.share

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** F36: the share manifest, the whitelist of shareable files and the page with content. */
class ShareContentTest {
    private val sha = "a".repeat(64)
    private val zim = ShareItem("kit-zim-wikipedia_es_medicine", "kit", "zim", "Medicina", "wikipedia_es_medicine_2026-10.zim", 1_234_567, sha, path = "zim/wikipedia_es_medicine_2026-10.zim")
    private val map = ShareItem("map-madrid", "map", "pmtiles", "Madrid", "madrid.pmtiles", 50_000_000, null, date = "2026-11-17", bbox = listOf(-4.0, 40.0, -3.0, 41.0))
    private val app = ShareItem("app", "app", "apk", "OffArk", "offark-1.0.apk", 30_000_000)

    @Test
    fun manifestRoundTrip() {
        val m = ShareManifest(version = "1.0", items = listOf(app, map, zim))
        val text = ShareManifests.encode(m)
        assertTrue("\"format\":1" in text && "\"app\":\"offark\"" in text)
        val back = assertIs<ShareManifests.Parsed.Ok>(ShareManifests.parse(text)).manifest
        assertEquals(m, back)
        assertEquals("/d/map-madrid", back.items[1].href)
    }

    @Test
    fun manifestRejectsOtherThingsAndDropsUnsafeItems() {
        assertIs<ShareManifests.Parsed.NotOffArk>(ShareManifests.parse("<html>hola</html>"))
        assertIs<ShareManifests.Parsed.NotOffArk>(ShareManifests.parse("""{"format":1,"app":"other","items":[]}"""))
        assertIs<ShareManifests.Parsed.TooNew>(ShareManifests.parse("""{"format":9,"app":"offark","items":[]}"""))
        val bad = listOf(
            zim.copy(id = "../etc"), zim.copy(id = "Kit X"), zim.copy(file = "../x.zim"), zim.copy(file = "a/b.zim"),
            zim.copy(file = "plan.json", type = "zim"), zim.copy(type = "apk"), zim.copy(size = -1), zim.copy(sha256 = "xyz"),
            zim.copy(path = "../zim/wikipedia_es_medicine_2026-10.zim"), zim.copy(path = "zim/otro.zim"), zim.copy(kind = "plan"),
            zim.copy(file = ".hidden.zim", path = ""),
        )
        val text = ShareManifests.encode(ShareManifest(items = bad + zim))
        val ok = assertIs<ShareManifests.Parsed.Ok>(ShareManifests.parse(text)).manifest
        assertEquals(listOf(zim), ok.items)
    }

    @Test
    fun onlyAppsMapsLibrariesAndModelsAreShareable() {
        assertEquals("apk", SharePolicy.typeOf("x.APK"))
        assertEquals("pmtiles", SharePolicy.typeOf("madrid.pmtiles"))
        assertEquals("zim", SharePolicy.typeOf("wiki.zim"))
        assertEquals("zim", SharePolicy.typeOf("wiki.zimaa"))
        assertEquals("obf", SharePolicy.typeOf("spain.obf.zip"))
        assertEquals("gguf", SharePolicy.typeOf("model.gguf"))
        // Personal data is never a shareable type.
        for (f in listOf("mi-plan.json", "plans.enc", "messages.db", "points.json", "rutas.gpx", "track.kml", "pin.txt", "settings.xml",
            "notas.pdf", "backup.zip", "zones.json", "offark-manifest.json", "photo.jpg"))
            assertNull(SharePolicy.typeOf(f), f)
        assertTrue(SharePolicy.isShareableKitPath("zim/wiki.zim"))
        assertFalse(SharePolicy.isShareableKitPath("zim/wiki.zim.part"))
        assertFalse(SharePolicy.isShareableKitPath(".trash/wiki.zim"))
        assertFalse(SharePolicy.isShareableKitPath("../wiki.zim"))
        assertFalse(SharePolicy.isShareableKitPath("docs/mi-plan.pdf"))
        assertFalse(SharePolicy.isShareableKitPath("maps/rutas.gpx"))
    }

    @Test
    fun idsAndPlaces() {
        assertEquals("kit-zim-wikipedia_es-medicine_2026-10", SharePolicy.slug("kit", "zim/Wikipedia_ES Medicine_2026-10"))
        assertTrue(SharePolicy.isSafeId(SharePolicy.slug("map", "../../Ñandú zona")))
        assertTrue(SharePolicy.slug("kit", "x".repeat(300)).length <= 80)
        assertEquals("zim/wikipedia_es_medicine_2026-10.zim", SharePolicy.kitPathFor(zim))
        assertEquals("zim/a.zim", SharePolicy.kitPathFor(zim.copy(file = "a.zim", path = "")))
        assertEquals("apk/k.apk", SharePolicy.kitPathFor(zim.copy(type = "apk", file = "k.apk", path = "otra/k.apk")))
        assertEquals("ai/m.gguf", SharePolicy.kitPathFor(zim.copy(type = "gguf", file = "m.gguf", path = "")))
    }

    @Test
    fun onlyTheAppIsOfferedByDefault() {
        val content = listOf(map, zim)
        assertEquals(listOf(app), SharePolicy.offered(app, true, content, emptySet()))
        assertEquals(listOf(app, zim), SharePolicy.offered(app, true, content, setOf(zim.id)))
        assertEquals(listOf(map), SharePolicy.offered(app, false, content, setOf(map.id, "unknown")))
        assertEquals(emptyList(), SharePolicy.offered(null, true, content, emptySet()))
    }

    @Test
    fun pageListsChosenContentForAnyBrowser() {
        val html = SharePage.html(app, "1.0", listOf(app, map, zim.copy(title = "Medicina <b>")))
        assertTrue("href=\"/d/app\"" in html && "href=\"/d/map-madrid\" download=\"madrid.pmtiles\"" in html)
        assertTrue("href=\"/d/kit-zim-wikipedia_es_medicine\"" in html)
        assertTrue("Medicina &lt;b&gt;" in html && "Medicina <b>" !in html)
        assertTrue("Se leen dentro de OffArk" in html && "Recibir de otro móvil" in html && "50.0 MB" in html)
        assertFalse("Kiwix" in html || "OsmAnd" in html || "Organic Maps" in html)
        assertFalse("<script" in html)
        assertFalse(Regex("(src|href)=\"?(https?:)?//").containsMatchIn(html))
        // Without the app: content only.
        val noApp = SharePage.html(null, "1.0", listOf(map))
        assertFalse("Descargar OffArk" in noApp)
        assertTrue("/d/map-madrid" in noApp)
    }
}
