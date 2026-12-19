package org.offark.app.tools.algo

/**
 * F72: an SOS beacon over Bluetooth Low Energy. One phone says «I am here» with a very short message; another
 * phone with OffArk finds it and shows how near it is, to search among rubble or in a crowd.
 *
 * It is a plain BLE advertisement (works on every phone with BLE): OffArk's beacon identifier, plus the message
 * in the scan response, which leaves [MAX_BYTES] bytes for it. Nearness comes from the signal strength (RSSI),
 * smoothed: it gives bands (very near, near, far), not metres, as walls and bodies change it a lot.
 */
object Beacon {
    const val MAX_BYTES = 13

    /** The message as sent: ASCII without accents (like the Wi-Fi sign), cut to [MAX_BYTES]. */
    fun encode(text: String): ByteArray = WifiSign.clean(text).trim().take(MAX_BYTES).encodeToByteArray()

    fun decode(data: ByteArray?): String =
        data?.decodeToString()?.filter { it.code in 0x20..0x7E }?.trim().orEmpty()

    fun left(text: String): Int = MAX_BYTES - WifiSign.clean(text).trim().length

    enum class Band { VERY_NEAR, NEAR, FAR, VERY_FAR }

    fun band(rssi: Double): Band = when {
        rssi >= -60 -> Band.VERY_NEAR // about 0-2 m
        rssi >= -75 -> Band.NEAR // about 2-10 m
        rssi >= -88 -> Band.FAR // about 10-30 m
        else -> Band.VERY_FAR
    }

    enum class Trend { CLOSER, FARTHER, SAME }

    /** One beacon being followed: the signal smoothed, and whether it is growing. */
    class Track(rssi: Int, now: Long) {
        var smooth = rssi.toDouble(); private set
        var lastSeen = now; private set
        private var slow = rssi.toDouble()

        fun add(rssi: Int, now: Long) {
            // RSSI jumps ±5 dB from one packet to the next: a fast and a slow average, and their difference is the trend
            smooth += (rssi - smooth) * 0.3
            slow += (rssi - slow) * 0.08
            lastSeen = now
        }

        val trend: Trend get() = when {
            smooth - slow > 2.5 -> Trend.CLOSER
            slow - smooth > 2.5 -> Trend.FARTHER
            else -> Trend.SAME
        }
    }

    /** Milliseconds between search beeps: fast when near, slow when far (like a metal detector). */
    fun beepEvery(rssi: Double): Long {
        val t = ((-rssi - 45) / 50).coerceIn(0.0, 1.0) // -45 dBm or more = fastest, -95 = slowest
        return (120 + t * 1380).toLong()
    }
}
