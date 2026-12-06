package org.offark.app.mesh

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothManager
import android.content.ComponentName
import android.content.Intent
import android.net.Uri
import android.os.BatteryManager
import android.os.Build
import android.os.PowerManager
import android.provider.DocumentsContract
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.offark.app.BuildConfig
import org.offark.app.mesh.ble.BleTransport
import org.offark.app.platform.AndroidPlatform
import org.offark.app.platform.UsbDrive
import java.io.File

actual object MeshPlatform {
    private val ctx get() = AndroidPlatform.appContext

    actual val supported: Boolean = true
    actual val testBuild: Boolean = BuildConfig.MESH_TEST

    actual fun permissionsGranted(): Boolean = BleTransport.hasPermissions(ctx)

    @SuppressLint("MissingPermission")
    actual fun bluetoothOn(): Boolean = runCatching { ctx.getSystemService(BluetoothManager::class.java)?.adapter?.isEnabled == true }.getOrDefault(false)

    actual fun start() = MeshService.start(ctx)
    actual fun stop() = MeshService.stop(ctx)
    actual fun poke() { MeshService.engine?.poke() }

    actual fun onAppVisible(visible: Boolean) {
        MeshService.appVisible = visible
        MeshService.engine?.update(MeshPrefs.mode, visible, MeshState.testing)
    }

    actual val brand: PhoneBrand get() = when (Build.MANUFACTURER.lowercase()) {
        "samsung" -> PhoneBrand.SAMSUNG
        "xiaomi", "redmi", "poco" -> PhoneBrand.XIAOMI
        "huawei", "honor" -> PhoneBrand.HUAWEI
        "oppo", "realme", "oneplus" -> PhoneBrand.OPPO
        "google" -> PhoneBrand.PIXEL
        else -> PhoneBrand.OTHER
    }

    actual fun deviceLabel(): String =
        "${Build.MANUFACTURER.replaceFirstChar { it.uppercase() }} ${Build.MODEL} · Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})"

    actual fun deviceInfo(): Map<String, String> = linkedMapOf(
        "manufacturer" to Build.MANUFACTURER, "brand" to Build.BRAND, "model" to Build.MODEL, "device" to Build.DEVICE,
        "android" to Build.VERSION.RELEASE, "sdk" to Build.VERSION.SDK_INT.toString(),
        "bleAdvertiser" to (runCatching {
            @SuppressLint("MissingPermission")
            val a = ctx.getSystemService(BluetoothManager::class.java)?.adapter
            (a?.bluetoothLeAdvertiser != null).toString()
        }.getOrDefault("?")),
        "batteryOptimizationIgnored" to ignoringBatteryOptimizations().toString(),
        "permissions" to permissionsGranted().toString(),
    )

    actual fun batteryPercent(): Int? = runCatching {
        ctx.getSystemService(BatteryManager::class.java)?.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)?.takeIf { it in 0..100 }
    }.getOrNull()

    actual fun charging(): Boolean? = runCatching { ctx.getSystemService(BatteryManager::class.java)?.isCharging }.getOrNull()

    actual fun ignoringBatteryOptimizations(): Boolean =
        runCatching { ctx.getSystemService(PowerManager::class.java)?.isIgnoringBatteryOptimizations(ctx.packageName) == true }.getOrDefault(false)

    private fun launch(i: Intent): Boolean = runCatching { ctx.startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); true }.getOrDefault(false)

    /**
     * REQUEST_IGNORE_BATTERY_OPTIMIZATIONS is fine for APK/F-Droid distribution (DM9). Google Play limits
     * it to some app types: revisit before publishing there (docs/DISENO_MESH.md §9).
     */
    @SuppressLint("BatteryLife")
    actual fun requestIgnoreBatteryOptimizations(): Boolean =
        launch(Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:" + ctx.packageName))) ||
            launch(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)) || openAppSettings()

    actual fun openAppSettings(): Boolean =
        launch(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + ctx.packageName)))

    actual fun openBrandBatterySettings(): Boolean {
        val candidates = when (brand) {
            PhoneBrand.XIAOMI -> listOf("com.miui.securitycenter" to "com.miui.permcenter.autostart.AutoStartManagementActivity")
            PhoneBrand.HUAWEI -> listOf("com.huawei.systemmanager" to "com.huawei.systemmanager.startupmgr.ui.StartupNormalAppListActivity",
                "com.huawei.systemmanager" to "com.huawei.systemmanager.optimize.process.ProtectActivity")
            PhoneBrand.OPPO -> listOf("com.coloros.safecenter" to "com.coloros.safecenter.permission.startup.StartupAppListActivity",
                "com.oplus.battery" to "com.oplus.powermanager.fuelgaue.PowerUsageModelActivity")
            PhoneBrand.SAMSUNG -> listOf("com.samsung.android.lool" to "com.samsung.android.sm.battery.ui.BatteryActivity")
            else -> emptyList()
        }
        return candidates.any { (p, c) -> launch(Intent().setComponent(ComponentName(p, c))) }
    }

    actual fun openBluetoothSettings(): Boolean = launch(Intent(Settings.ACTION_BLUETOOTH_SETTINGS))

    actual suspend fun saveToKit(fileName: String, text: String): Boolean = withContext(Dispatchers.IO) {
        runCatching {
            val tree = UsbDrive.kitTree() ?: return@runCatching false
            val cr = ctx.contentResolver
            if (cr.persistedUriPermissions.none { it.uri == tree && it.isWritePermission }) return@runCatching false
            val root = DocumentsContract.buildDocumentUriUsingTree(tree, DocumentsContract.getTreeDocumentId(tree))
            val doc = DocumentsContract.createDocument(cr, root, "application/json", fileName) ?: return@runCatching false
            cr.openOutputStream(doc, "wt")?.use { it.write(text.toByteArray(Charsets.UTF_8)) } != null
        }.getOrDefault(false)
    }

    actual fun shareFile(fileName: String, text: String): Boolean = runCatching {
        val dir = File(ctx.cacheDir, "share").apply { mkdirs() }
        dir.listFiles()?.forEach { it.delete() }
        val f = File(dir, fileName).apply { writeText(text) }
        val uri = FileProvider.getUriForFile(ctx, ctx.packageName + ".files", f)
        val send = Intent(Intent.ACTION_SEND).setType("application/json").putExtra(Intent.EXTRA_STREAM, uri)
            .putExtra(Intent.EXTRA_SUBJECT, fileName).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        launch(Intent.createChooser(send, fileName).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION))
    }.getOrDefault(false)
}

@Composable
actual fun rememberMeshPermissionRequest(onResult: (Boolean) -> Unit): () -> Unit {
    val cb = rememberUpdatedState(onResult)
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        cb.value(MeshPlatform.permissionsGranted())
    }
    return {
        val perms = BleTransport.runtimePermissions().toMutableList()
        if (Build.VERSION.SDK_INT >= 33) perms += Manifest.permission.POST_NOTIFICATIONS
        runCatching { launcher.launch(perms.toTypedArray()) }.onFailure { cb.value(MeshPlatform.permissionsGranted()) }
    }
}

@Composable
actual fun rememberReportSaver(onDone: (Boolean) -> Unit): (fileName: String, text: String) -> Unit {
    val cb = rememberUpdatedState(onDone)
    val scope = rememberCoroutineScope()
    val pending = remember { mutableStateOf<String?>(null) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        val text = pending.value
        pending.value = null
        if (uri == null || text == null) return@rememberLauncherForActivityResult
        scope.launch {
            val ok = withContext(Dispatchers.IO) {
                runCatching { AndroidPlatform.appContext.contentResolver.openOutputStream(uri, "wt")?.use { it.write(text.toByteArray()) } != null }
                    .getOrDefault(false)
            }
            cb.value(ok)
        }
    }
    return { name, text -> pending.value = text; runCatching { launcher.launch(name) } }
}
