package org.offark.app.maps.poi

import org.offark.app.maps.MapZone

actual object PoiFiles {
    actual val supported: Boolean = false
    actual fun open(zone: MapZone): PoiTiles? = null
}
