package org.offark.app.sentinel

import kotlinx.coroutines.flow.Flow
import org.offark.app.tools.algo.Vec3

/** Sound played as it arrives; [write] does not block (a backlog is dropped: live, not late). */
interface SoundOut {
    fun write(samples: ShortArray)
    fun close()
}

/** One open connection, line by line (UTF-8, '\n'). */
interface LineLink {
    /** The other side's address, for the screen. */
    val remote: String
    /** Next line, or null when the connection is closed. Blocking: call it off the main thread. */
    suspend fun readLine(): String?
    /** False if the connection is gone. */
    suspend fun send(line: String): Boolean
    fun close()
}

/**
 * The phone side of sentinel mode. Android: AudioRecord and the accelerometer; a TCP link only on the
 * local network (SentinelLink.android.kt, checked by KitNetworkIsolationTest.sentinelStaysOnTheLan).
 * Browser preview: not supported.
 */
/** Asks for the camera; [onResult] gets whether it was granted. */
@androidx.compose.runtime.Composable
expect fun rememberCameraPermissionRequest(onResult: (Boolean) -> Unit): () -> Unit

expect object SentinelPlatform {
    val supported: Boolean
    fun hasMicrophone(): Boolean
    fun micPermission(): Boolean
    /**
     * The microphone in 100 ms pieces (mono, 16 kHz) while collected (needs [micPermission]). Measured for noise and
     * crying and dropped; only sent, live, while the guard listens and this sentinel allows it (F46 C). Not recorded.
     */
    fun micPieces(): Flow<ShortArray>
    /** F46 C: a speaker for live sound at [rate] Hz (the guard listening); null if there is none. */
    fun speaker(rate: Int): SoundOut?
    fun hasCamera(): Boolean
    fun cameraPermission(): Boolean
    /**
     * Tiny greyscale frames from the back camera ([MotionDetector.W] x [MotionDetector.H], ~2 a second) while
     * collected (needs [cameraPermission]). Only that tiny picture is shown, on this screen, to choose the zone;
     * it is not saved or sent. Ends if the camera is lost. With [photos], [snapshot] can take a photo meanwhile.
     */
    fun cameraFrames(photos: Boolean = false): Flow<ByteArray>
    /** F46 B: a photo now (JPEG, upright, ~960 px), from the camera [cameraFrames] has open with photos; null if not. */
    suspend fun snapshot(side: Int = 960): ByteArray?
    /** The same, [w] x [h] and as fast as the camera goes (up to ~30 a second): reading Morse from a light (F66). Nothing is kept. */
    fun fastCameraFrames(w: Int, h: Int): Flow<ByteArray>
    /** Degrees (0, 90, 180, 270) to turn those pictures clockwise to see them upright on the screen as it is turned now. */
    fun cameraRotation(): Int
    /** Raw acceleration (m/s², gravity included), ~50 a second. */
    fun acceleration(): Flow<Vec3>
    fun hasMagnetometer(): Boolean
    /** Raw magnetic field in the phone's axes (µT), ~50 a second: a door opening (F45). */
    fun magnetic(): Flow<Vec3>
    fun hasLightSensor(): Boolean
    /** The light sensor (lux), when it changes: light in the dark (F45). */
    fun light(): Flow<Double>
    /** The private IPv4 addresses of this phone (hotspot first, then Wi-Fi). */
    fun lanAddresses(): List<String>
    /** Guard: listens on [port] (any free one if taken); returns the port, or -1. Each connection goes to [onLink]. */
    fun listen(port: Int, onLink: (LineLink) -> Unit): Int
    fun stopListening()
    /** Sentinel: connects to the first of [hosts] that answers (private addresses only), or null. */
    suspend fun connect(hosts: List<String>, port: Int): LineLink?
    /**
     * Keeps going with the screen off ([role] "guard" or "watch"; null stops): a foreground service with
     * a notification ([title], [text], a [stopLabel] button). Call it from the screen (the app in front).
     */
    fun keepRunning(role: String?, title: String = "", text: String = "", stopLabel: String = "")
    /** True when the system hides this app's notifications (the guard's alarm would not show with the screen off). */
    fun notificationsBlocked(): Boolean
    /** Opens the system screen for this app's notifications. */
    fun openNotificationSettings()
    /** The guard's alarm as an urgent notification; [title] null removes it. */
    fun alarmNotice(title: String?, text: String = "")
    /**
     * Vibrates as an ALARM (not as a touch): many phones switch touch vibration off, and Android then plays
     * it at strength 0. Used for the guard's silent alarm.
     */
    fun alarmVibrate(ms: Long)
    /**
     * Guard: a Wi-Fi network made by this phone, without internet, for the sentinel to join where there is no
     * router (Android "local-only hotspot"; the system picks name and password). Needs the hotspot permission.
     */
    fun startHotspot(onStarted: (ssid: String, password: String?) -> Unit, onFailed: (incompatible: Boolean) -> Unit, onStopped: () -> Unit)
    fun stopHotspot()
    /** A line in the system log (Android: tag OffArkSentinel), for field diagnosis. */
    fun log(msg: String)
}
