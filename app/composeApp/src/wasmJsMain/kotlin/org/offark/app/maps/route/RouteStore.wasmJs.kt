package org.offark.app.maps.route

actual object RouteStore {
    actual val supported: Boolean = false
    actual fun read(zone: String, name: String): ByteArray? = null
    actual fun write(zone: String, name: String, bytes: ByteArray) {}
    actual fun meta(zone: String): String? = null
    actual fun setMeta(zone: String, meta: String) {}
    actual fun delete(zone: String) {}
    actual fun zones(): List<String> = emptyList()
}
