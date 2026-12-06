package org.offark.app.maps

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class MapsTest {
    private val template = """
        {"version":8,"glyphs":"asset://maps/glyphs/{fontstack}/{range}.pbf",
         "sources":{"protomaps":{"type":"vector","url":"pmtiles://ZONE","attribution":"x"}},
         "layers":[
          {"id":"background","type":"background","paint":{"background-color":"#ccc"}},
          {"id":"landcover","type":"fill","source":"protomaps","source-layer":"landcover"},
          {"id":"earth","type":"fill","source":"protomaps","source-layer":"earth"},
          {"id":"places","type":"symbol","source":"protomaps","source-layer":"places",
           "layout":{"text-field":["coalesce",["get","name:es"],["get","name"]]}}
         ]}
    """.trimIndent()
    private val colors = OverlayColors("#111111", "#ffffff", "#111111", "#222222", "#ffffff")

    @Test
    fun styleClonesLayersPerZoneWorldFirst() {
        val out = MapStyle.build(
            template,
            listOf(StyleZone("madrid", "pmtiles://file:///m.pmtiles", false), StyleZone("world", "pmtiles://asset://maps/world.pmtiles", true)),
            "en", colors,
        )
        val s = Json.parseToJsonElement(out).jsonObject
        val sources = s["sources"]!!.jsonObject
        assertEquals("pmtiles://file:///m.pmtiles", sources["zone-madrid"]!!.jsonObject["url"]!!.jsonPrimitive.content)
        assertNotNull(sources[MapStyle.SOURCE_ME]); assertNotNull(sources[MapStyle.SOURCE_PINS])
        assertNull(sources["protomaps"])
        val ids = s["layers"]!!.jsonArray.map { it.jsonObject["id"]!!.jsonPrimitive.content }
        // background once, world below the zone, landcover only from the world, overlays on top
        assertEquals("background", ids.first())
        assertEquals(listOf("world:landcover", "world:earth", "world:places", "madrid:earth", "madrid:places"), ids.filter { ':' in it })
        assertEquals("offark-me", ids.last())
        // language swapped
        assertTrue("name:en" in out); assertFalse("name:es" in out)
        // nothing points to the network
        assertFalse("http" in out)
    }

    @Test
    fun spanishKeepsTemplateLanguage() {
        val out = MapStyle.build(template, listOf(StyleZone("w", "pmtiles://asset://w", true)), "es", colors)
        assertTrue("name:es" in out)
    }

    @Test
    fun overlayGeoJson() {
        assertEquals("""{"type":"FeatureCollection","features":[]}""", MapStyle.meGeoJson(null, null, null))
        val me = MapStyle.meGeoJson(40.0, -3.0, 10.0)
        assertTrue("[-3.0,40.0]" in me && "\"kind\":\"me\"" in me && "r0" in me)
        val pins = MapStyle.pinsGeoJson(1.0 to 2.0, null)
        assertTrue("[2.0,1.0]" in pins && "press" in pins)
    }

    private fun header(minZ: Int, maxZ: Int, bbox: IntArray, type: Int = 1): ByteArray {
        val b = ByteArray(127)
        "PMTiles".encodeToByteArray().copyInto(b)
        b[7] = 3; b[99] = type.toByte(); b[100] = minZ.toByte(); b[101] = maxZ.toByte()
        fun put(o: Int, v: Int) { for (k in 0..3) b[o + k] = (v shr (8 * k)).toByte() }
        put(102, bbox[0]); put(106, bbox[1]); put(110, bbox[2]); put(114, bbox[3])
        return b
    }

    @Test
    fun pmtilesHeader() {
        val h = Pmtiles.parseHeader(header(0, 14, intArrayOf(-38_000_000, 403_600_000, -36_000_000, 405_000_000)))!!
        assertEquals(0, h.minZoom); assertEquals(14, h.maxZoom); assertTrue(h.isVector)
        assertEquals(listOf(-3.8, 40.36, -3.6, 40.5), h.bbox)
        assertFalse(Pmtiles.parseHeader(header(0, 5, intArrayOf(0, 0, 1, 1), type = 2))!!.isVector)
        assertNull(Pmtiles.parseHeader("not a pmtiles file at all".encodeToByteArray().copyOf(127)))
        assertNull(Pmtiles.parseHeader(ByteArray(10)))
    }

    @Test
    fun zoneIdsDropTheBuildDate() {
        assertEquals("madrid-ciudad", MapZone.idFor("maps/madrid-ciudad_2026-11-17.pmtiles"))
        assertEquals("madrid-ciudad", MapZone.idFor("Madrid ciudad.pmtiles"))
        assertEquals("mundo-basico", MapZone.idFor("mundo-basico_2026-11.pmtiles"))
        assertEquals("zona", MapZone.idFor("???.pmtiles"))
        // A new name for every copy (MapLibre keeps an old copy's tiles by URL); the mark is not part of the id
        val f = MapZone.fileFor("mi-zona", 1796037840695)
        assertEquals("mi-zona.i1796037840695.pmtiles", f)
        assertTrue(f != MapZone.fileFor("mi-zona", 1796037840696))
        assertEquals("mi-zona", MapZone.idFor(f))
        assertEquals("Mi zona", MapZone.titleFor(f))
        assertEquals("madrid-ciudad", MapZone.idFor(MapZone.fileFor("madrid-ciudad", 1796037840695)))
        assertEquals("Madrid ciudad", MapZone.titleFor("madrid-ciudad_2026-11-17.pmtiles"))
    }

    @Test
    fun drawOrderAndWorld() {
        val world = MapZone("w", "W", "w", 1, listOf(-180.0, -85.0, 180.0, 85.0))
        val big = MapZone("b", "B", "b", 1, listOf(-10.0, 35.0, 5.0, 44.0))
        val small = MapZone("s", "S", "s", 1, listOf(-3.8, 40.3, -3.6, 40.5))
        assertTrue(world.world); assertFalse(big.world)
        assertEquals(listOf("w", "b", "s"), MapZone.drawOrder(listOf(small, world, big)).map { it.id })
    }

    @Test
    fun scaleBarUsesRoundNumbers() {
        val (m, w) = MapMath.scaleBar(0.0, 0.0)
        assertTrue(w <= 100.0 && w > 30.0)
        assertTrue(m.toString().trimStart('-').first() in "125")
        assertEquals(100.0, MapMath.scaleBar(40.0, 15.0).first) // 1.83 m/dp at 40° N, zoom 15
        assertEquals("100 m", MapMath.formatScale(100.0))
        assertEquals("2 km", MapMath.formatScale(2000.0))
    }
}
