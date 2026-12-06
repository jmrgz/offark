package org.offark.app.mesh

import androidx.compose.runtime.Composable

/** Browser preview: no Bluetooth mesh ("solo Android"). */
actual object MeshPlatform {
    actual val supported: Boolean = false
    actual val testBuild: Boolean = false
    actual fun permissionsGranted(): Boolean = false
    actual fun bluetoothOn(): Boolean = false
    actual fun start() {}
    actual fun stop() {}
    actual fun poke() {}
    actual fun onAppVisible(visible: Boolean) {}
    actual val brand: PhoneBrand get() = PhoneBrand.OTHER
    actual fun deviceLabel(): String = "Web"
    actual fun deviceInfo(): Map<String, String> = mapOf("platform" to "web")
    actual fun batteryPercent(): Int? = null
    actual fun charging(): Boolean? = null
    actual fun ignoringBatteryOptimizations(): Boolean = false
    actual fun requestIgnoreBatteryOptimizations(): Boolean = false
    actual fun openAppSettings(): Boolean = false
    actual fun openBrandBatterySettings(): Boolean = false
    actual fun openBluetoothSettings(): Boolean = false
    actual suspend fun saveToKit(fileName: String, text: String): Boolean = false
    actual fun shareFile(fileName: String, text: String): Boolean = false
}

@Composable
actual fun rememberMeshPermissionRequest(onResult: (Boolean) -> Unit): () -> Unit = { onResult(false) }

@Composable
actual fun rememberReportSaver(onDone: (Boolean) -> Unit): (fileName: String, text: String) -> Unit = { _, _ -> onDone(false) }
