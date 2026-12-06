package org.offark.app.maps.poi

import org.offark.app.kit.FileRangeSource
import org.offark.app.kit.Pmtiles3
import org.offark.app.kit.PmtilesReader
import org.offark.app.maps.MapStore
import org.offark.app.maps.MapZone
import java.io.File

/**
 * Reads the places straight from the zone's PMTiles file (the same reader "Preparar Mi kit" uses for its
 * checks, on a local file: no network). Unlike MapLibre's querySourceFeatures, which only sees the tiles
 * loaded for the current view, this finds the nearest hospital even when it is off screen.
 */
actual object PoiFiles {
    actual val supported: Boolean = true
    private val cache = HashMap<String, Pair<Long, PoiTiles>>()

    actual fun open(zone: MapZone): PoiTiles? = synchronized(cache) {
        val path = MapStore.tileUrl(zone).removePrefix("pmtiles://file://")
        val f = File(path)
        if (!f.isFile) return null
        cache[path]?.takeIf { it.first == zone.installed }?.let { return it.second }
        val t = runCatching { ZoneTiles(PmtilesReader(FileRangeSource(f)), zone) }.getOrNull() ?: return null
        cache[path] = zone.installed to t
        t
    }

    private class ZoneTiles(private val reader: PmtilesReader, zone: MapZone) : PoiTiles {
        override val maxZoom: Int = reader.header.maxZoom
        override val bbox: List<Double> = zone.bbox
        override fun tile(z: Int, x: Int, y: Int): ByteArray? = runCatching {
            synchronized(reader) { reader.tile(z, x.toLong(), y.toLong()) }?.let { Pmtiles3.decompress(it, reader.header.tileCompression) }
        }.getOrNull()
    }
}
