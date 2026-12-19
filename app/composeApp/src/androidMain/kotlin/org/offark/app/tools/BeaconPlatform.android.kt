package org.offark.app.tools

import android.annotation.SuppressLint
import android.bluetooth.BluetoothManager
import android.bluetooth.le.AdvertisingSet
import android.bluetooth.le.AdvertisingSetCallback
import android.bluetooth.le.AdvertisingSetParameters
import android.bluetooth.le.AdvertiseData
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanFilter
import android.bluetooth.le.ScanResult
import android.bluetooth.le.ScanSettings
import android.os.ParcelUuid
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.withTimeoutOrNull
import org.offark.app.mesh.ble.BleTransport
import org.offark.app.platform.AndroidPlatform
import java.util.UUID

/**
 * F72 on Android: a legacy, non-connectable advertisement with the beacon identifier (and the transmit power),
 * the message in the scan response; fast interval and high power, so it is found quickly and far. Its own
 * identifier, apart from the mesh network's, so the two can run at once.
 */
actual object BeaconRadio {
    private val SERVICE: UUID = UUID.fromString("5f0c1a52-7d3e-4b8a-9c61-0ffa5050c0a1")
    private val ctx get() = AndroidPlatform.appContext
    private val adapter get() = runCatching { ctx.getSystemService(BluetoothManager::class.java)?.adapter }.getOrNull()
    private var callback: AdvertisingSetCallback? = null

    actual val supported: Boolean get() = adapter != null

    @SuppressLint("MissingPermission") // the screen asks first; a SecurityException is reported as NO_PERMISSION
    actual suspend fun start(message: ByteArray): BeaconResult {
        val a = adapter ?: return BeaconResult.FAILED
        if (!BleTransport.hasPermissions(ctx)) return BeaconResult.NO_PERMISSION
        if (!a.isEnabled) return BeaconResult.BLUETOOTH_OFF
        stop()
        val adv = a.bluetoothLeAdvertiser ?: return BeaconResult.CANNOT_ADVERTISE
        val params = AdvertisingSetParameters.Builder()
            .setLegacyMode(true).setConnectable(false).setScannable(true)
            .setInterval(AdvertisingSetParameters.INTERVAL_LOW) // ~100 ms
            .setTxPowerLevel(AdvertisingSetParameters.TX_POWER_HIGH)
            .build()
        val data = AdvertiseData.Builder().addServiceUuid(ParcelUuid(SERVICE)).setIncludeTxPowerLevel(true).setIncludeDeviceName(false).build()
        val response = AdvertiseData.Builder().addServiceData(ParcelUuid(SERVICE), message).setIncludeDeviceName(false).setIncludeTxPowerLevel(false).build()
        val started = CompletableDeferred<Int>()
        val cb = object : AdvertisingSetCallback() {
            override fun onAdvertisingSetStarted(s: AdvertisingSet?, txPower: Int, status: Int) { started.complete(status) }
        }
        return try {
            adv.startAdvertisingSet(params, data, response, null, null, cb)
            callback = cb
            when (withTimeoutOrNull(3_000) { started.await() }) {
                AdvertisingSetCallback.ADVERTISE_SUCCESS -> BeaconResult.OK
                AdvertisingSetCallback.ADVERTISE_FAILED_FEATURE_UNSUPPORTED -> { stop(); BeaconResult.CANNOT_ADVERTISE }
                else -> { stop(); BeaconResult.FAILED }
            }
        } catch (_: SecurityException) {
            callback = null; BeaconResult.NO_PERMISSION
        } catch (_: RuntimeException) {
            callback = null; BeaconResult.FAILED
        }
    }

    @SuppressLint("MissingPermission")
    actual fun stop() {
        val cb = callback ?: return
        callback = null
        runCatching { adapter?.bluetoothLeAdvertiser?.stopAdvertisingSet(cb) }
    }

    @SuppressLint("MissingPermission")
    actual fun scan(): Flow<BeaconSeen> = callbackFlow {
        val scanner = adapter?.takeIf { it.isEnabled && BleTransport.hasPermissions(ctx) }?.bluetoothLeScanner
        if (scanner == null) { close(); return@callbackFlow }
        val cb = object : ScanCallback() {
            override fun onScanResult(callbackType: Int, r: ScanResult) { seen(r) }
            override fun onBatchScanResults(results: MutableList<ScanResult>) { results.forEach { seen(it) } }
            override fun onScanFailed(errorCode: Int) { close() }
            private fun seen(r: ScanResult) {
                val id = r.device?.address ?: return
                val text = org.offark.app.tools.algo.Beacon.decode(r.scanRecord?.getServiceData(ParcelUuid(SERVICE)))
                trySend(BeaconSeen(id, text, r.rssi))
            }
        }
        val settings = ScanSettings.Builder()
            .setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY)
            .setCallbackType(ScanSettings.CALLBACK_TYPE_ALL_MATCHES)
            .setReportDelay(0)
            .build()
        val ok = runCatching { scanner.startScan(listOf(ScanFilter.Builder().setServiceUuid(ParcelUuid(SERVICE)).build()), settings, cb) }.isSuccess
        if (!ok) close()
        awaitClose { runCatching { scanner.stopScan(cb) } }
    }
}

@Composable
actual fun rememberBeaconPermission(onResult: (Boolean) -> Unit): () -> Unit {
    val cb = rememberUpdatedState(onResult)
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        cb.value(BleTransport.hasPermissions(AndroidPlatform.appContext))
    }
    return remember(launcher) {
        {
            if (BleTransport.hasPermissions(AndroidPlatform.appContext)) cb.value(true)
            else runCatching { launcher.launch(BleTransport.runtimePermissions()) }.onFailure { cb.value(false) }
        }
    }
}
