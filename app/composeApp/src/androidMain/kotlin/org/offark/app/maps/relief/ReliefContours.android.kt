package org.offark.app.maps.relief

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import org.maplibre.android.geometry.LatLngBounds
import org.maplibre.android.maps.Style
import org.maplibre.android.style.expressions.Expression
import org.maplibre.android.style.layers.LineLayer
import org.maplibre.android.style.layers.Property
import org.maplibre.android.style.layers.PropertyFactory
import org.maplibre.android.style.layers.SymbolLayer
import org.maplibre.android.style.sources.CustomGeometrySource
import org.maplibre.android.style.sources.CustomGeometrySourceOptions
import org.maplibre.android.style.sources.GeometryTileProvider
import org.maplibre.geojson.Feature
import org.maplibre.geojson.FeatureCollection
import org.maplibre.geojson.LineString
import org.maplibre.geojson.Point
import org.offark.app.kit.FileRangeSource
import org.offark.app.kit.Pmtiles3
import org.offark.app.kit.PmtilesReader
import org.offark.app.maps.MapStyle
import java.io.File

/**
 * Contour lines drawn on the phone (F5): a MapLibre [CustomGeometrySource] whose tiles are made on MapLibre's
 * worker threads from the relief zones' elevation tiles (PMTiles read in place, WebP/PNG decoded by Android),
 * with the common [ContourTiles] (marching squares). Nothing is written to storage; no network.
 */
internal object ReliefContours {
    const val SOURCE = "offark-contours"
    const val LAYER_LINE = "offark-contour-line"
    const val LAYER_LABEL = "offark-contour-label"
    /** Property of the label-only features (smoothed copies of the major lines). */
    private const val LABEL_PROP = "label"

    /** One relief file as the contour source needs it. */
    private class Dem(val path: String, val reader: PmtilesReader, val bbox: List<Double>) {
        val maxZoom: Int get() = reader.header.maxZoom
        fun covers(lon: Double, lat: Double) = bbox.size != 4 || (lon >= bbox[0] && lon <= bbox[2] && lat >= bbox[1] && lat <= bbox[3])
    }

    private val readers = HashMap<String, Pair<Long, PmtilesReader>>()

    private fun reader(path: String, stamp: Long): PmtilesReader? = synchronized(readers) {
        readers[path]?.takeIf { it.first == stamp }?.let { return it.second }
        val f = File(path)
        if (!f.isFile) return null
        val r = runCatching { PmtilesReader(FileRangeSource(f)) }.getOrNull() ?: return null
        readers[path] = stamp to r
        r
    }

    /** Decoded elevation tiles (≈1 MB each at 512 px): the last few, shared by neighbouring map tiles. */
    private val decoded = object : LinkedHashMap<String, DemTile>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, DemTile>?) = size > 16
    }

    private fun demTile(d: Dem, z: Int, x: Int, y: Int): DemTile? {
        if (z > d.maxZoom || z < d.reader.header.minZoom) return null
        val key = "${d.path}|$z/$x/$y"
        synchronized(decoded) { decoded[key]?.let { return it } }
        val raw = runCatching { synchronized(d.reader) { d.reader.tile(z, x.toLong(), y.toLong()) } }.getOrNull() ?: return null
        val bytes = runCatching { Pmtiles3.decompress(raw, d.reader.header.tileCompression) }.getOrNull() ?: return null
        val opts = BitmapFactory.Options().apply {
            inPreferredConfig = Bitmap.Config.ARGB_8888
            inPremultiplied = false
            inScaled = false
        }
        val bmp = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts) ?: return null
        val t = try {
            if (bmp.width != bmp.height) return null
            val px = IntArray(bmp.width * bmp.height)
            bmp.getPixels(px, 0, bmp.width, 0, 0, bmp.width, bmp.height)
            Terrarium.decode(px, bmp.width)
        } finally { bmp.recycle() }
        synchronized(decoded) { decoded[key] = t }
        return t
    }

    private class Provider(private val dems: List<Dem>) : GeometryTileProvider {
        override fun getFeaturesForBounds(bounds: LatLngBounds, zoom: Int): FeatureCollection {
            val empty = FeatureCollection.fromFeatures(emptyList<Feature>())
            if (ContourLevels.forZoom(zoom) == null) return empty
            val lon = (bounds.longitudeWest + bounds.longitudeEast) / 2
            val lat = (bounds.latitudeNorth + bounds.latitudeSouth) / 2
            val x = ContourTiles.tileX(lon, zoom)
            val y = ContourTiles.tileY(lat, zoom)
            // The most detailed relief zone that covers this tile; neighbours may come from the others.
            val main = dems.firstOrNull { it.covers(lon, lat) } ?: return empty
            val others = dems.filter { it !== main }
            val lines = runCatching {
                ContourTiles.build(zoom, x, y, main.maxZoom, { z, tx, ty ->
                    demTile(main, z, tx, ty) ?: others.firstNotNullOfOrNull { o -> demTile(o, z, tx, ty) }
                })
            }.getOrElse { return empty }
            fun lineOf(lonLat: DoubleArray): LineString {
                val pts = ArrayList<Point>(lonLat.size / 2)
                for (k in 0 until lonLat.size / 2) pts += Point.fromLngLat(lonLat[2 * k], lonLat[2 * k + 1])
                return LineString.fromLngLats(pts)
            }
            val features = ArrayList<Feature>(lines.size + lines.size / 4)
            for (l in lines) {
                features += Feature.fromGeometry(lineOf(l.lonLat)).apply {
                    addNumberProperty("ele", l.ele)
                    addBooleanProperty("major", l.major)
                }
                // The height label goes on a smoothed copy (see ContourLine.labelLonLat), not drawn as a line.
                l.labelLonLat?.let { ll ->
                    features += Feature.fromGeometry(lineOf(ll)).apply {
                        addNumberProperty("ele", l.ele)
                        addBooleanProperty(LABEL_PROP, true)
                    }
                }
            }
            return FeatureCollection.fromFeatures(features)
        }
    }

    /** A relief zone for the contours: its file ([path]), install stamp (a new copy reopens it) and bbox. */
    data class Zone(val path: String, val stamp: Long, val bbox: List<Double>)

    /**
     * Adds the contour source and layers to a freshly loaded [style], under the anchors MapStyle left
     * (nothing when the style has no relief). [visible] = shown at start.
     */
    fun addTo(style: Style, zones: List<Zone>, colors: ReliefColors, visible: Boolean) {
        if (style.getLayer(MapStyle.CONTOUR_ANCHOR) == null || zones.isEmpty()) return
        val dems = zones.mapNotNull { z -> reader(z.path, z.stamp)?.let { Dem(z.path, it, z.bbox) } }
        if (dems.isEmpty()) return
        runCatching {
            val opts = CustomGeometrySourceOptions()
                .withMinZoom(ContourLevels.MIN_ZOOM).withMaxZoom(ContourLevels.MAX_ZOOM)
                .withClip(true).withTolerance(0.5f)
            style.addSource(CustomGeometrySource(SOURCE, opts, Provider(dems)))
            val major = Expression.get("major")
            val vis = PropertyFactory.visibility(if (visible) Property.VISIBLE else Property.NONE)
            style.addLayerBelow(
                LineLayer(LAYER_LINE, SOURCE).withProperties(
                    vis,
                    PropertyFactory.lineColor(colors.line),
                    PropertyFactory.lineOpacity(Expression.switchCase(major, Expression.literal(colors.majorOpacity), Expression.literal(colors.lineOpacity))),
                    PropertyFactory.lineWidth(
                        Expression.interpolate(
                            Expression.linear(), Expression.zoom(),
                            Expression.stop(9, Expression.switchCase(major, Expression.literal(0.9), Expression.literal(0.4))),
                            Expression.stop(14, Expression.switchCase(major, Expression.literal(1.6), Expression.literal(0.8))),
                            Expression.stop(17, Expression.switchCase(major, Expression.literal(2.2), Expression.literal(1.1))),
                        ),
                    ),
                    PropertyFactory.lineJoin(Property.LINE_JOIN_ROUND),
                ).apply { setFilter(Expression.not(Expression.has(LABEL_PROP))) },
                MapStyle.CONTOUR_ANCHOR,
            )
            val label = SymbolLayer(LAYER_LABEL, SOURCE).withProperties(
                vis,
                PropertyFactory.symbolPlacement(Property.SYMBOL_PLACEMENT_LINE),
                PropertyFactory.textField(Expression.concat(Expression.toString(Expression.get("ele")), Expression.literal(" m"))),
                PropertyFactory.textFont(arrayOf("NotoSans-Regular")),
                PropertyFactory.textSize(Expression.interpolate(Expression.linear(), Expression.zoom(), Expression.stop(10, 9.5f), Expression.stop(16, 12f))),
                PropertyFactory.textColor(colors.label),
                PropertyFactory.textHaloColor(colors.labelHalo),
                PropertyFactory.textHaloWidth(1.5f),
                PropertyFactory.symbolSpacing(ContourLabels.SPACING),
                PropertyFactory.textMaxAngle(ContourLabels.MAX_ANGLE),
                PropertyFactory.textPadding(2f),
            )
            label.setFilter(Expression.has(LABEL_PROP))
            label.minZoom = ContourLabels.MIN_ZOOM
            if (style.getLayer(MapStyle.CONTOUR_LABEL_ANCHOR) != null) style.addLayerBelow(label, MapStyle.CONTOUR_LABEL_ANCHOR)
            else style.addLayerAbove(label, LAYER_LINE)
        }
    }

    /** Shows or hides the contour lines (and their labels) without reloading the style. */
    fun setVisible(style: Style, on: Boolean) {
        val v = PropertyFactory.visibility(if (on) Property.VISIBLE else Property.NONE)
        style.getLayer(LAYER_LINE)?.setProperties(v)
        style.getLayer(LAYER_LABEL)?.setProperties(v)
    }

    /** Shows or hides the hillshade of every relief zone. */
    fun setShade(style: Style, on: Boolean) {
        val v = PropertyFactory.visibility(if (on) Property.VISIBLE else Property.NONE)
        for (l in style.layers) if (l.id.startsWith(MapStyle.HILLSHADE_PREFIX)) l.setProperties(v)
    }
}
