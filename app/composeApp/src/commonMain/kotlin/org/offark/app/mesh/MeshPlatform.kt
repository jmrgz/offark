package org.offark.app.mesh

import androidx.compose.runtime.Composable

/*
 * Platform side of the Bluetooth mesh (docs/DISENO_MESH.md). Android: BLE transport + a foreground
 * service of type connectedDevice (mesh/MeshService.kt). Browser preview: not available ("solo Android").
 */

/** Phone brand family, for the battery guide (docs/PRUEBA_MESH.md §1.5). */
enum class PhoneBrand { SAMSUNG, XIAOMI, HUAWEI, OPPO, PIXEL, OTHER }

expect object MeshPlatform {
    /** Bluetooth LE mesh possible on this platform at all (false in the browser preview). */
    val supported: Boolean
    /** Test build (offark-mesh-prueba.apk, -Poffark.meshTest=true): the test mode starts switched on. */
    val testBuild: Boolean
    /** "Nearby devices" (Android 12+) or location (Android 8-11) granted. */
    fun permissionsGranted(): Boolean
    fun bluetoothOn(): Boolean
    /** Starts (or refreshes) the mesh service. Call only after [MeshPrefs.enabled] was set. */
    fun start()
    fun stop()
    /** Something changed in Messages (a new message, a deletion): the service syncs it. */
    fun poke()
    /** The app came to the foreground or left it (Activo profile while visible). */
    fun onAppVisible(visible: Boolean)

    val brand: PhoneBrand
    /** "Samsung SM-A515F · Android 13 (API 33)". */
    fun deviceLabel(): String
    /** Model, manufacturer, Android version… for the test report. */
    fun deviceInfo(): Map<String, String>
    fun batteryPercent(): Int?
    fun charging(): Boolean?

    /** Already exempt from battery optimisation (Doze/App Standby). */
    fun ignoringBatteryOptimizations(): Boolean
    /** The system "stop optimising battery?" dialog, or the battery settings list. False if nothing opened. */
    fun requestIgnoreBatteryOptimizations(): Boolean
    /** This app's page in the system settings (battery, autostart, permissions). */
    fun openAppSettings(): Boolean
    /** Brand-specific screen (e.g. Xiaomi autostart); false if not found. */
    fun openBrandBatterySettings(): Boolean
    fun openBluetoothSettings(): Boolean

    /** Writes [text] as [fileName] into Mi kit (the chosen folder) if we may write there. */
    suspend fun saveToKit(fileName: String, text: String): Boolean
    /** Share sheet with [text] as a file attachment. */
    fun shareFile(fileName: String, text: String): Boolean
}

/** Asks for the Bluetooth ("Nearby devices") and notification permissions; [onResult] gets whether BT is granted. */
@Composable
expect fun rememberMeshPermissionRequest(onResult: (Boolean) -> Unit): () -> Unit

/** "Save as" dialog for the report (fallback when Mi kit is not writable). */
@Composable
expect fun rememberReportSaver(onDone: (Boolean) -> Unit): (fileName: String, text: String) -> Unit
