package org.offark.app.tools

import android.annotation.SuppressLint
import android.bluetooth.BluetoothManager
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanResult
import android.bluetooth.le.ScanSettings
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import org.offark.app.mesh.ble.BleTransport
import org.offark.app.platform.AndroidPlatform

/**
 * F51/F52: an unfiltered scan in the foreground. The manifest declares BLUETOOTH_SCAN with neverForLocation:
 * nothing here works out where the phone is; the radar only counts devices and reads sensor values.
 */
actual object BleScanner {
    private val ctx get() = AndroidPlatform.appContext
    private val adapter get() = runCatching { ctx.getSystemService(BluetoothManager::class.java)?.adapter }.getOrNull()

    actual val supported: Boolean get() = adapter != null

    actual fun enabled(): Boolean = runCatching { adapter?.isEnabled == true }.getOrDefault(false)

    actual fun locationOffBlocksScan(): Boolean = android.os.Build.VERSION.SDK_INT <= 30 && runCatching {
        val lm = ctx.getSystemService(android.location.LocationManager::class.java) ?: return@runCatching false
        if (android.os.Build.VERSION.SDK_INT >= 28) !lm.isLocationEnabled
        else !lm.isProviderEnabled(android.location.LocationManager.GPS_PROVIDER) && !lm.isProviderEnabled(android.location.LocationManager.NETWORK_PROVIDER)
    }.getOrDefault(false)

    @SuppressLint("MissingPermission") // checked just below; the screen asks first
    actual fun scan(): Flow<BleAdvert> = callbackFlow {
        val scanner = adapter?.takeIf { it.isEnabled && BleTransport.hasPermissions(ctx) }?.bluetoothLeScanner
        if (scanner == null) { close(); return@callbackFlow }
        val cb = object : ScanCallback() {
            override fun onScanResult(callbackType: Int, r: ScanResult) { seen(r) }
            override fun onBatchScanResults(results: MutableList<ScanResult>) { results.forEach { seen(it) } }
            override fun onScanFailed(errorCode: Int) { close() }
            private fun seen(r: ScanResult) {
                val id = r.device?.address ?: return
                val rec = r.scanRecord
                val service = HashMap<Int, ByteArray>()
                rec?.serviceData?.forEach { (uuid, bytes) ->
                    // 16-bit UUIDs live in the Bluetooth base UUID: 0000xxxx-0000-1000-8000-00805f9b34fb
                    val msb = uuid.uuid.mostSignificantBits
                    if (bytes != null && uuid.uuid.leastSignificantBits == BASE_LSB && (msb and 0xFFFFL) == 0x1000L && (msb ushr 48) == 0L) {
                        service[((msb ushr 32) and 0xFFFF).toInt()] = bytes
                    }
                }
                val manuf = HashMap<Int, ByteArray>()
                rec?.manufacturerSpecificData?.let { a -> for (i in 0 until a.size()) a.valueAt(i)?.let { manuf[a.keyAt(i)] = it } }
                trySend(BleAdvert(id, r.rssi, runCatching { rec?.deviceName }.getOrNull(), service, manuf))
            }
        }
        val settings = ScanSettings.Builder()
            .setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY)
            .setCallbackType(ScanSettings.CALLBACK_TYPE_ALL_MATCHES)
            .setReportDelay(0)
            .build()
        val ok = runCatching { scanner.startScan(null, settings, cb) }.isSuccess
        if (!ok) close()
        awaitClose { runCatching { scanner.stopScan(cb) } }
    }

    private const val BASE_LSB = -0x7fffff7fa064cb05L // 0x800000805f9b34fb
}
