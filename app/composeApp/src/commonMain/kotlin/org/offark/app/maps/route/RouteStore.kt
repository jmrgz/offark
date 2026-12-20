package org.offark.app.maps.route

/**
 * Disk cache of the road blocks (F81), one folder per map zone (Android: app storage,
 * maps/routes/<zone>/<bx>_<by>.rb plus a "meta" file saying which copy of the zone they were built from).
 * Nothing personal: only the shape of the public ways. The browser preview has none.
 */
expect object RouteStore {
    val supported: Boolean
    fun read(zone: String, name: String): ByteArray?
    fun write(zone: String, name: String, bytes: ByteArray)
    fun meta(zone: String): String?
    fun setMeta(zone: String, meta: String)
    /** Deletes a zone's cache. */
    fun delete(zone: String)
    /** Zones with a cache. */
    fun zones(): List<String>
}

internal fun safeName(s: String): String = s.map { if (it.isLetterOrDigit() || it == '-' || it == '_' || it == '.') it else '_' }.joinToString("")
