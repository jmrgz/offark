package org.offark.app.maps.search

import org.offark.app.maps.MapZone

/**
 * Where the search indexes live (Android: app storage, maps/search/<name>.idx) and how the map files
 * are read to build them. The browser preview has no installed zones: only my points and coordinates.
 */
expect object SearchStore {
    val supported: Boolean
    /** Tiles of an installed zone, or null if its file is missing. */
    fun scan(zone: MapZone): ZoneScan?
    /** The world map bundled in the app: (key that changes with the file, its tiles), or null. */
    fun worldScan(): Pair<String, ZoneScan>?
    fun open(name: String): IndexIn?
    /** Writes [name] through a temporary file, renamed only when [block] returns (deleted if it throws). */
    fun write(name: String, block: (ByteSink) -> Unit)
    fun delete(name: String)
    fun names(): List<String>
    fun size(name: String): Long
}
