package org.offark.app.tools

import kotlinx.coroutines.flow.Flow

/**
 * One Bluetooth advertisement (F51 sensors, F52 presence). [id] is the radio address (phones change it every
 * few minutes; sensors usually keep it). [serviceData] by 16-bit UUID and [manufacturer] by company id hold the
 * bytes after the UUID or the id.
 */
class BleAdvert(
    val id: String,
    val rssi: Int,
    val name: String?,
    val serviceData: Map<Int, ByteArray>,
    val manufacturer: Map<Int, ByteArray>,
)

/** Listens to every Bluetooth advertisement around, without connecting to anything. Android only. */
expect object BleScanner {
    val supported: Boolean
    /** Advertisements heard while collected; ends if Bluetooth is off, the permission is missing or scanning fails. */
    fun scan(): Flow<BleAdvert>
    /** Whether Bluetooth is on (false where unknown). */
    fun enabled(): Boolean
    /** Android 11 and older hear nothing (and say nothing) while the phone's location is off. */
    fun locationOffBlocksScan(): Boolean
}
