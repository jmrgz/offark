package org.offark.app.sentinel

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import org.offark.app.tools.algo.Vec3

/** Browser preview: no sentinel mode (the tool says so). */
@androidx.compose.runtime.Composable
actual fun rememberCameraPermissionRequest(onResult: (Boolean) -> Unit): () -> Unit = { onResult(false) }

actual object SentinelPlatform {
    actual val supported: Boolean = false
    actual fun hasMicrophone(): Boolean = false
    actual fun micPermission(): Boolean = false
    actual fun micPieces(): Flow<ShortArray> = emptyFlow()
    actual fun speaker(rate: Int): SoundOut? = null
    actual fun acceleration(): Flow<Vec3> = emptyFlow()
    actual fun hasMagnetometer(): Boolean = false
    actual fun magnetic(): Flow<Vec3> = emptyFlow()
    actual fun hasLightSensor(): Boolean = false
    actual fun light(): Flow<Double> = emptyFlow()
    actual fun lanAddresses(): List<String> = emptyList()
    actual fun listen(port: Int, onLink: (LineLink) -> Unit): Int = -1
    actual fun stopListening() {}
    actual suspend fun connect(hosts: List<String>, port: Int): LineLink? = null
    actual fun keepRunning(role: String?, title: String, text: String, stopLabel: String) {}
    actual fun alarmNotice(title: String?, text: String) {}
    actual fun log(msg: String) {}
    actual fun startHotspot(onStarted: (ssid: String, password: String?) -> Unit, onFailed: (incompatible: Boolean) -> Unit, onStopped: () -> Unit) = onFailed(false)
    actual fun stopHotspot() {}
    actual fun hasCamera(): Boolean = false
    actual fun cameraRotation(): Int = 0
    actual fun notificationsBlocked(): Boolean = false
    actual fun openNotificationSettings() {}
    actual fun cameraPermission(): Boolean = false
    actual fun cameraFrames(photos: Boolean): Flow<ByteArray> = kotlinx.coroutines.flow.emptyFlow()
    actual suspend fun snapshot(side: Int): ByteArray? = null
    actual fun fastCameraFrames(w: Int, h: Int): Flow<ByteArray> = kotlinx.coroutines.flow.emptyFlow()
    actual fun alarmVibrate(ms: Long) {}
}
