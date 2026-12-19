package org.offark.app.tools

import androidx.compose.runtime.Composable
import kotlinx.coroutines.flow.Flow

/** One sighting of a beacon: [id] is the radio address (it changes now and then), [rssi] in dBm. */
class BeaconSeen(val id: String, val text: String, val rssi: Int)

enum class BeaconResult { OK, BLUETOOTH_OFF, NO_PERMISSION, CANNOT_ADVERTISE, FAILED }

/** F72: sends and finds OffArk SOS beacons ([org.offark.app.tools.algo.Beacon]). Android only. */
expect object BeaconRadio {
    val supported: Boolean
    /** Starts sending [message] (already encoded, at most Beacon.MAX_BYTES); replaces the one sent before. */
    suspend fun start(message: ByteArray): BeaconResult
    fun stop()
    /** Beacons heard while collected; ends if Bluetooth stops or scanning fails. */
    fun scan(): Flow<BeaconSeen>
}

/** Asks only for Bluetooth (nearby devices on 12+, location before); [onResult] gets whether it was granted. */
@Composable
expect fun rememberBeaconPermission(onResult: (Boolean) -> Unit): () -> Unit
