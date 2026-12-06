package org.offark.app.maps.search

import org.offark.app.maps.MapZone

actual object SearchStore {
    actual val supported: Boolean = false
    actual fun scan(zone: MapZone): ZoneScan? = null
    actual fun worldScan(): Pair<String, ZoneScan>? = null
    actual fun open(name: String): IndexIn? = null
    actual fun write(name: String, block: (ByteSink) -> Unit) {}
    actual fun delete(name: String) {}
    actual fun names(): List<String> = emptyList()
    actual fun size(name: String): Long = 0
}
