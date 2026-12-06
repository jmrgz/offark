package org.offark.app.maps

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.add
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlin.math.PI
import kotlin.math.cos

/** Map flavours bundled in the app (assets/maps/styles/<name>.json, built by tools/maps/build-map-styles.mjs). */
enum class MapFlavor(val file: String) { LIGHT("light"), DARK("dark"), NIGHT("night") }

/** One installed zone as the style needs it. */
data class StyleZone(val id: String, val url: String, val world: Boolean)

/** One installed relief zone (F5) as the style needs it: a raster-dem source read in place. */
data class StyleRelief(val id: String, val url: String)

/**
 * Relief in the style: hillshade per relief zone ([shade] = visible at start; switched later without a reload)
 * and the two anchors the platform puts its on-device contour layers under (see [MapStyle.CONTOUR_ANCHOR]).
 */
data class ReliefStyle(val zones: List<StyleRelief>, val shade: Boolean, val colors: org.offark.app.maps.relief.ReliefColors)

/** Colours of the overlays drawn on top of the basemap ("#rrggbb"). */
data class OverlayColors(
    val me: String, val meHalo: String, val accuracy: String, val pin: String, val pinHalo: String,
    /** My routes (maps M2): normal, "Mi plan" routes, the track being recorded, the "navigate" line. */
    val route: String = "#7B3FA0", val routePlan: String = "#C2185B", val rec: String = "#E65100", val nav: String = me,
    /** Clusters of points and labels. */
    val cluster: String = "#37474F", val clusterText: String = "#FFFFFF", val label: String = "#1B1B1B", val labelHalo: String = pinHalo,
)

/**
 * Builds the final MapLibre style: the bundled template (one source "protomaps", url "pmtiles://ZONE")
 * is cloned once per installed zone, so several zones show at the same time. Order: background,
 * then the world basemap (if any), then the zones from largest to smallest, so the detailed data
 * covers the coarse data below it. Overlays (my position, pins) go on top as GeoJSON sources.
 * Nothing in the result points to the network: glyphs and sprites are asset:// URLs, tiles are
 * pmtiles://file://.
 */
object MapStyle {
    const val SOURCE_ME = "offark-me"
    const val SOURCE_PINS = "offark-pins"
    const val SOURCE_MY_POINTS = "offark-my-points"
    const val SOURCE_MY_ROUTES = "offark-my-routes"
    const val SOURCE_REC = "offark-rec"
    const val SOURCE_NAV = "offark-nav"
    /** Layers that react to a tap (see MapCanvas). */
    const val LAYER_POINT = "offark-point"
    const val LAYER_CLUSTER = "offark-cluster"
    const val LAYER_ROUTE = "offark-route"
    /** Marker images are added by the platform on style load: ICON_PREFIX + PointType.key. */
    const val ICON_PREFIX = "offark-pt-"
    /** "Lugares útiles" (maps M3): template layers "offark-poi-<group>" (tools/maps/build-map-styles.mjs) and their icons. */
    const val POI_LAYER_PREFIX = "offark-poi-"
    /** Relief (F5): hillshade layers "offark-hillshade-<zone>" over sources "relief-<zone>". */
    const val HILLSHADE_PREFIX = "offark-hillshade-"
    const val RELIEF_SOURCE_PREFIX = "relief-"
    /**
     * Invisible placeholder layers: the platform adds the contour lines just below [CONTOUR_ANCHOR] (above the
     * hillshade, under roads, water and buildings of the most detailed zone) and their labels just below
     * [CONTOUR_LABEL_ANCHOR] (under the basemap's labels).
     */
    const val CONTOUR_ANCHOR = "offark-contour-anchor"
    const val CONTOUR_LABEL_ANCHOR = "offark-contour-label-anchor"
    private const val TEMPLATE_SOURCE = "protomaps"
    private val json = Json { ignoreUnknownKeys = true }

    fun build(template: String, zones: List<StyleZone>, lang: String, colors: OverlayColors, relief: ReliefStyle? = null): String {
        val t = json.parseToJsonElement(template).jsonObject
        val src = t["sources"]?.jsonObject?.get(TEMPLATE_SOURCE)?.jsonObject ?: JsonObject(emptyMap())
        val layers = t["layers"]?.jsonArray.orEmpty().map { it.jsonObject }
        val background = layers.filter { it["type"]?.jsonPrimitive?.content == "background" }
        val perZone = layers.filter { it["type"]?.jsonPrimitive?.content != "background" }
        val ordered = zones.filter { it.world } + zones.filterNot { it.world }
        val labelLang = lang.lowercase().takeIf { it.length == 2 && it.all { c -> c in 'a'..'z' } } ?: "en"

        val sources = buildJsonObject {
            ordered.forEach { z ->
                put(sourceId(z), JsonObject(src.toMutableMap().apply { put("url", JsonPrimitive(z.url)) }))
            }
            if (relief != null && ordered.isNotEmpty()) relief.zones.forEach { r ->
                put(RELIEF_SOURCE_PREFIX + r.id, buildJsonObject {
                    put("type", "raster-dem"); put("url", r.url); put("tileSize", org.offark.app.maps.relief.ReliefData.TILE_SIZE)
                    put("encoding", "terrarium")
                })
            }
            put(SOURCE_MY_ROUTES, emptyGeoJson())
            put(SOURCE_REC, emptyGeoJson())
            put(SOURCE_NAV, emptyGeoJson())
            // Clustering keeps a map with many points readable (and cheap to draw).
            put(SOURCE_MY_POINTS, JsonObject(emptyGeoJson().toMutableMap().apply {
                put("cluster", JsonPrimitive(true)); put("clusterRadius", JsonPrimitive(42)); put("clusterMaxZoom", JsonPrimitive(14))
            }))
            put(SOURCE_ME, emptyGeoJson())
            put(SOURCE_PINS, emptyGeoJson())
        }
        val allLayers = buildJsonArray {
            background.forEach { add(it) }
            // Relief goes inside the most detailed (last drawn) zone: hillshade and contour lines over its land
            // and parks, under its water, roads and buildings; contour labels under its labels.
            val reliefAt = if (relief != null && ordered.isNotEmpty()) reliefSlots(perZone) else null
            ordered.forEachIndexed { zi, z ->
                perZone.forEachIndexed { li, l ->
                    if (reliefAt != null && zi == ordered.lastIndex) {
                        if (li == reliefAt.first) reliefLayers(relief!!).forEach { add(it) }
                        if (li == reliefAt.second) add(anchor(CONTOUR_LABEL_ANCHOR))
                    }
                    // Landcover (forest, desert… tints, low zoom only) comes from the world map alone: from a
                    // zone it would paint the zone's whole low-zoom tiles, a visible rectangle over the world.
                    if (!z.world && l["id"]?.jsonPrimitive?.content == "landcover") return@forEachIndexed
                    val m = l.toMutableMap()
                    m["id"] = JsonPrimitive("${z.id}:${l["id"]?.jsonPrimitive?.content}")
                    m["source"] = JsonPrimitive(sourceId(z))
                    add(swapLanguage(JsonObject(m), labelLang))
                }
                if (reliefAt != null && zi == ordered.lastIndex) {
                    if (reliefAt.first >= perZone.size) reliefLayers(relief!!).forEach { add(it) }
                    if (reliefAt.second >= perZone.size) add(anchor(CONTOUR_LABEL_ANCHOR))
                }
            }
            myLayers(colors).forEach { add(it) }
            overlayLayers(colors).forEach { add(it) }
        }
        val out = t.toMutableMap()
        out["sources"] = sources
        out["layers"] = allLayers
        return JsonObject(out).toString()
    }

    private fun sourceId(z: StyleZone) = "zone-${z.id}"

    /**
     * Where the relief goes among a zone's layers: (index of the first water/road/building layer, or of the
     * first label if there is none; index of the first label). Size of the list = at the end.
     */
    private fun reliefSlots(layers: List<JsonObject>): Pair<Int, Int> {
        fun type(l: JsonObject) = l["type"]?.jsonPrimitive?.content
        fun srcLayer(l: JsonObject) = l["source-layer"]?.jsonPrimitive?.content
        val firstLabel = layers.indexOfFirst { type(it) == "symbol" }.let { if (it < 0) layers.size else it }
        val firstAbove = layers.indexOfFirst { srcLayer(it) in setOf("water", "roads", "buildings", "transit") }
            .let { if (it < 0 || it > firstLabel) firstLabel else it }
        return firstAbove to firstLabel
    }

    /** Hillshade of each relief zone + the anchor of the contour lines. */
    private fun reliefLayers(r: ReliefStyle): List<JsonObject> = r.zones.map { z ->
        buildJsonObject {
            put("id", HILLSHADE_PREFIX + z.id); put("type", "hillshade"); put("source", RELIEF_SOURCE_PREFIX + z.id)
            put("layout", buildJsonObject { put("visibility", if (r.shade) "visible" else "none") })
            put("paint", buildJsonObject {
                put("hillshade-shadow-color", r.colors.shadow); put("hillshade-highlight-color", r.colors.highlight)
                put("hillshade-accent-color", r.colors.accent); put("hillshade-exaggeration", r.colors.exaggeration)
            })
        }
    } + anchor(CONTOUR_ANCHOR)

    private fun anchor(id: String) = buildJsonObject {
        put("id", id); put("type", "background")
        put("layout", buildJsonObject { put("visibility", "none") })
    }

    private fun emptyGeoJson() = buildJsonObject {
        put("type", "geojson")
        put("data", buildJsonObject { put("type", "FeatureCollection"); put("features", JsonArray(emptyList())) })
    }

    /** The template's labels use "name:es"; switch them to the app language. */
    private fun swapLanguage(e: JsonElement, lang: String): JsonElement = when (e) {
        is JsonObject -> JsonObject(e.mapValues { swapLanguage(it.value, lang) })
        is JsonArray -> JsonArray(e.map { swapLanguage(it, lang) })
        is JsonPrimitive -> if (e.isString && e.content == "name:es" && lang != "es") JsonPrimitive("name:$lang") else e
    }

    private fun overlayLayers(c: OverlayColors): List<JsonObject> {
        fun layer(id: String, source: String, filter: String, paint: JsonObject) = buildJsonObject {
            put("id", id); put("type", "circle"); put("source", source)
            put("filter", buildJsonArray { add("=="); add(buildJsonArray { add("get"); add("kind") }); add(filter) })
            put("paint", paint)
        }
        // Accuracy circle in metres: the feature carries r0 = metres / (metres per px at zoom 0);
        // radius(z) = r0 * 2^z, written as an exponential interpolation on zoom.
        val accuracyRadius = buildJsonArray {
            add("interpolate"); add(buildJsonArray { add("exponential"); add(2) }); add(buildJsonArray { add("zoom") })
            add(0); add(buildJsonArray { add("get"); add("r0") })
            add(24); add(buildJsonArray { add("*"); add(buildJsonArray { add("get"); add("r0") }); add(16777216) })
        }
        return listOf(
            layer("offark-pin-saved", SOURCE_PINS, "saved", circlePaint(7, c.pin, c.pinHalo)),
            layer("offark-pin-press", SOURCE_PINS, "press", circlePaint(8, c.pin, c.pinHalo)),
            layer("offark-me-accuracy", SOURCE_ME, "me", buildJsonObject {
                put("circle-radius", accuracyRadius)
                put("circle-color", c.accuracy); put("circle-opacity", 0.15)
                put("circle-stroke-color", c.accuracy); put("circle-stroke-width", 1); put("circle-stroke-opacity", 0.5)
                put("circle-pitch-alignment", "map")
            }),
            layer("offark-me", SOURCE_ME, "me", circlePaint(7, c.me, c.meHalo)),
        )
    }

    private fun arr(vararg items: Any): JsonArray = buildJsonArray {
        items.forEach { i ->
            when (i) {
                is JsonElement -> add(i)
                is String -> add(i)
                is Number -> add(JsonPrimitive(i))
                is Boolean -> add(JsonPrimitive(i))
            }
        }
    }
    private fun get(k: String) = arr("get", k)

    /** Routes (casing + line + name along the line), the recording, the navigate line, clusters and points. */
    private fun myLayers(c: OverlayColors): List<JsonObject> {
        val font = arr("NotoSans-Medium")
        val routeColor = arr("case", get("plan"), c.routePlan, c.route)
        fun lineLayout() = buildJsonObject { put("line-cap", "round"); put("line-join", "round") }
        return listOf(
            buildJsonObject {
                put("id", "offark-route-casing"); put("type", "line"); put("source", SOURCE_MY_ROUTES)
                put("layout", lineLayout())
                put("paint", buildJsonObject { put("line-color", c.labelHalo); put("line-width", 7); put("line-opacity", 0.8) })
            },
            buildJsonObject {
                put("id", LAYER_ROUTE); put("type", "line"); put("source", SOURCE_MY_ROUTES)
                put("layout", lineLayout())
                put("paint", buildJsonObject { put("line-color", routeColor); put("line-width", 4) })
            },
            buildJsonObject {
                put("id", "offark-route-label"); put("type", "symbol"); put("source", SOURCE_MY_ROUTES); put("minzoom", 12)
                put("layout", buildJsonObject {
                    put("symbol-placement", "line"); put("text-field", get("n")); put("text-font", font); put("text-size", 12)
                    put("symbol-spacing", 400)
                })
                put("paint", buildJsonObject { put("text-color", routeColor); put("text-halo-color", c.labelHalo); put("text-halo-width", 2) })
            },
            buildJsonObject {
                put("id", "offark-rec-casing"); put("type", "line"); put("source", SOURCE_REC)
                put("layout", lineLayout())
                put("paint", buildJsonObject { put("line-color", c.labelHalo); put("line-width", 7) })
            },
            buildJsonObject {
                put("id", "offark-rec"); put("type", "line"); put("source", SOURCE_REC)
                put("layout", lineLayout())
                put("paint", buildJsonObject { put("line-color", c.rec); put("line-width", 4) })
            },
            buildJsonObject {
                put("id", "offark-nav"); put("type", "line"); put("source", SOURCE_NAV)
                put("filter", arr("==", get("k"), "line"))
                put("paint", buildJsonObject { put("line-color", c.nav); put("line-width", 3); put("line-dasharray", arr(2, 1.5)) })
            },
            buildJsonObject {
                put("id", "offark-nav-target"); put("type", "circle"); put("source", SOURCE_NAV)
                put("filter", arr("==", get("k"), "target"))
                put("paint", buildJsonObject {
                    put("circle-radius", 20); put("circle-color", c.nav); put("circle-opacity", 0.15)
                    put("circle-stroke-color", c.nav); put("circle-stroke-width", 2.5)
                })
            },
            buildJsonObject {
                put("id", LAYER_CLUSTER); put("type", "circle"); put("source", SOURCE_MY_POINTS)
                put("filter", arr("has", "point_count"))
                put("paint", buildJsonObject {
                    put("circle-radius", arr("step", get("point_count"), 15, 10, 18, 50, 22)); put("circle-color", c.cluster)
                    put("circle-stroke-color", c.labelHalo); put("circle-stroke-width", 2.5)
                })
            },
            buildJsonObject {
                put("id", "offark-cluster-count"); put("type", "symbol"); put("source", SOURCE_MY_POINTS)
                put("filter", arr("has", "point_count"))
                put("layout", buildJsonObject {
                    put("text-field", get("point_count_abbreviated")); put("text-font", font); put("text-size", 13)
                    put("text-allow-overlap", true); put("text-ignore-placement", true)
                })
                put("paint", buildJsonObject { put("text-color", c.clusterText) })
            },
            buildJsonObject {
                put("id", LAYER_POINT); put("type", "symbol"); put("source", SOURCE_MY_POINTS)
                put("filter", arr("!", arr("has", "point_count")))
                put("layout", buildJsonObject {
                    put("icon-image", arr("concat", ICON_PREFIX, get("t")))
                    put("icon-allow-overlap", true); put("icon-ignore-placement", true)
                    // Names only from zoom 13 (decluttering); optional so they never hide a marker.
                    put("text-field", arr("step", arr("zoom"), "", 13, get("n")))
                    put("text-font", font); put("text-size", 12); put("text-anchor", "top"); put("text-offset", arr(0, 1.3))
                    put("text-optional", true); put("text-max-width", 9)
                })
                put("paint", buildJsonObject {
                    // An empty provision site fades (F5b "agotado").
                    put("icon-opacity", arr("case", arr("==", get("s"), "empty"), 0.45, 1))
                    put("text-color", c.label); put("text-halo-color", c.labelHalo); put("text-halo-width", 2)
                })
            },
        )
    }

    private fun circlePaint(r: Int, color: String, halo: String) = buildJsonObject {
        put("circle-radius", r); put("circle-color", color)
        put("circle-stroke-color", halo); put("circle-stroke-width", 2.5)
    }

    /** GeoJSON for my position (empty when null). */
    fun meGeoJson(lat: Double?, lon: Double?, accuracyM: Double?): String {
        if (lat == null || lon == null) return EMPTY
        val mPerPxZ0 = 40_075_016.686 * cos(lat * PI / 180) / 512.0
        val r0 = (accuracyM ?: 0.0).coerceIn(0.0, 5000.0) / mPerPxZ0
        return feature(lat, lon, "me", ",\"r0\":$r0")
    }

    /** GeoJSON for the pins: the long-pressed point and the saved "return" point. */
    fun pinsGeoJson(press: Pair<Double, Double>?, saved: Pair<Double, Double>?): String {
        val fs = listOfNotNull(press?.let { featureObj(it.first, it.second, "press", "") }, saved?.let { featureObj(it.first, it.second, "saved", "") })
        return "{\"type\":\"FeatureCollection\",\"features\":[${fs.joinToString(",")}]}"
    }

    private const val EMPTY = "{\"type\":\"FeatureCollection\",\"features\":[]}"
    private fun feature(lat: Double, lon: Double, kind: String, extra: String) =
        "{\"type\":\"FeatureCollection\",\"features\":[${featureObj(lat, lon, kind, extra)}]}"
    private fun featureObj(lat: Double, lon: Double, kind: String, extra: String) =
        "{\"type\":\"Feature\",\"geometry\":{\"type\":\"Point\",\"coordinates\":[$lon,$lat]},\"properties\":{\"kind\":\"$kind\"$extra}}"
}
