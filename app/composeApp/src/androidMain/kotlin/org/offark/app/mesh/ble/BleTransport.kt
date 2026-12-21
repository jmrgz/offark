package org.offark.app.mesh.ble

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothGatt
import android.bluetooth.BluetoothGattCallback
import android.bluetooth.BluetoothGattCharacteristic
import android.bluetooth.BluetoothGattDescriptor
import android.bluetooth.BluetoothGattServer
import android.bluetooth.BluetoothGattServerCallback
import android.bluetooth.BluetoothGattService
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.bluetooth.BluetoothStatusCodes
import android.bluetooth.le.AdvertiseData
import android.bluetooth.le.AdvertisingSet
import android.bluetooth.le.AdvertisingSetCallback
import android.bluetooth.le.AdvertisingSetParameters
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanFilter
import android.bluetooth.le.ScanResult
import android.bluetooth.le.ScanSettings
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.os.Build
import android.os.ParcelUuid
import androidx.core.content.ContextCompat
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull
import org.offark.app.mesh.AdvLevel
import org.offark.app.mesh.MeshAdvert
import org.offark.app.mesh.MeshLink
import org.offark.app.mesh.MeshRadio
import org.offark.app.mesh.MeshRadioListener
import org.offark.app.mesh.RadioState
import org.offark.app.mesh.ScanLevel
import org.offark.app.mesh.TxLevel
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

/*
 * OAM v1 over Bluetooth LE (docs/DISENO_MESH.md §3.2). Written from the Android API docs and our own
 * design; no third-party BLE code.
 *
 *  Discovery   connectable legacy advert: our 128-bit service UUID + TX power (24 of 31 bytes);
 *              scan response: service data = 13 bytes (version/flags, ephemeral id, summary) (31/31).
 *              Scanning is always filtered by the service UUID (the system duty-cycles it with the
 *              screen off; an unfiltered scan would simply stop).
 *  GATT        every phone is server AND client. Service OAM with
 *                rx  (WRITE, with response)  central -> peripheral: each write is one frame;
 *                                            the response is the flow control;
 *                tx  (NOTIFY)                peripheral -> central: one notification per frame,
 *                                            the next one waits for onNotificationSent.
 *              The central asks for MTU 517; a frame is MTU - 3 bytes (max 512, the attribute limit).
 *  L2CAP CoC   not used in v1: GATT alone is simpler and works from Android 8; L2CAP (Android 10+)
 *              is planned with M4 for bigger batches.
 *
 * Failure cases handled: Bluetooth off (receiver -> BLUETOOTH_OFF, restarts when it comes back),
 * permission revoked (SecurityException -> NO_PERMISSION), no advertiser / advertising unsupported
 * (central only: canAdvertise = false), GATT 133 and other connect errors (close + report: the engine
 * backs off), scan registration failures (retry later), too many scan starts (rate limit).
 */
@SuppressLint("MissingPermission") // every call site checks hasPermissions() or catches SecurityException
class BleTransport(private val ctx: Context) : MeshRadio {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    /** Only for closing GATT clients: never cancelled, so a close started by stop() still finishes. */
    private val cleanup = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val manager = ctx.getSystemService(BluetoothManager::class.java)
    private val adapter: BluetoothAdapter? get() = manager?.adapter
    private var listener: MeshRadioListener? = null
    @Volatile private var started = false

    @Volatile override var canAdvertise: Boolean = false
        private set

    // ------------------------------------------------------------------ permissions / state

    fun hasPermissions(): Boolean = Companion.hasPermissions(ctx)

    private val btReceiver = object : BroadcastReceiver() {
        override fun onReceive(c: Context, i: Intent) {
            when (i.getIntExtra(BluetoothAdapter.EXTRA_STATE, -1)) {
                BluetoothAdapter.STATE_ON -> scope.launch { delay(500); bringUp() }
                BluetoothAdapter.STATE_TURNING_OFF, BluetoothAdapter.STATE_OFF -> { tearDown(); listener?.onRadioState(RadioState.BLUETOOTH_OFF) }
            }
        }
    }

    override fun start(listener: MeshRadioListener) {
        this.listener = listener
        if (started) return
        started = true
        ContextCompat.registerReceiver(ctx, btReceiver, IntentFilter(BluetoothAdapter.ACTION_STATE_CHANGED), ContextCompat.RECEIVER_NOT_EXPORTED)
        scope.launch { bringUp() }
    }

    override fun stop() {
        if (!started) return
        started = false
        runCatching { ctx.unregisterReceiver(btReceiver) }
        tearDown()
        scope.cancel()
    }

    private val upLock = Any()
    private var up = false

    /** Opens the GATT server; READY when done. Safe to call again (Bluetooth back on). */
    private fun bringUp() {
        val l = listener ?: return
        if (!started) return
        val a = adapter
        if (a == null || !ctx.packageManager.hasSystemFeature(PackageManager.FEATURE_BLUETOOTH_LE)) { l.onRadioState(RadioState.UNSUPPORTED); return }
        if (!hasPermissions()) { l.onRadioState(RadioState.NO_PERMISSION); return }
        val on = runCatching { a.isEnabled }.getOrDefault(false)
        if (!on) { l.onRadioState(RadioState.BLUETOOTH_OFF); return }
        synchronized(upLock) {
            if (up) return
            try {
                openServer()
                canAdvertise = a.bluetoothLeAdvertiser != null
                up = true
            } catch (e: SecurityException) {
                l.onRadioState(RadioState.NO_PERMISSION, e.message ?: ""); return
            } catch (e: Exception) {
                l.onRadioState(RadioState.ERROR, e.javaClass.simpleName + ": " + e.message); return
            }
        }
        if (!canAdvertise) l.onRadioEvent("advertise-unsupported", "no LE advertiser: this phone can only find others")
        l.onRadioState(RadioState.READY)
    }

    private fun tearDown() {
        synchronized(upLock) { up = false }
        stopAdvertising()
        stopScan()
        clientLinks.values.forEach { it.close() }
        serverLinks.values.forEach { it.close() }
        clientLinks.clear(); serverLinks.clear()
        runCatching { server?.close() }
        server = null
    }

    private inline fun guarded(what: String, block: () -> Unit) {
        try { block() } catch (e: SecurityException) {
            listener?.onRadioState(RadioState.NO_PERMISSION, "$what: ${e.message}")
        } catch (e: Exception) {
            listener?.onRadioEvent("error", "$what: ${e.javaClass.simpleName} ${e.message}")
        }
    }

    // ------------------------------------------------------------------ advertising

    private var advSet: AdvertisingSet? = null
    private var advCallback: AdvertisingSetCallback? = null
    private var advPayload: ByteArray? = null
    private var advKey: String = ""

    override fun advertise(payload: ByteArray?, level: AdvLevel, tx: TxLevel, rotate: Boolean) {
        scope.launch { advertiseNow(payload, level, tx, rotate) }
    }

    private val advMutex = Mutex()

    private suspend fun advertiseNow(payload: ByteArray?, level: AdvLevel, tx: TxLevel, rotate: Boolean) = advMutex.withLock {
        if (payload == null) { stopAdvertising(); return@withLock }
        if (!up || !canAdvertise) return@withLock
        val key = "$level/$tx"
        val set = advSet
        // Same parameters, same address: only the scan response changes (no restart, no new MAC).
        if (set != null && !rotate && key == advKey) {
            if (!payload.contentEquals(advPayload)) guarded("scan response") { set.setScanResponseData(scanResponse(payload)); advPayload = payload }
            return@withLock
        }
        stopAdvertising()
        val adv = adapter?.bluetoothLeAdvertiser ?: run { canAdvertise = false; return@withLock }
        val params = AdvertisingSetParameters.Builder()
            .setLegacyMode(true).setConnectable(true).setScannable(true)
            .setInterval(when (level) {
                AdvLevel.LOW_POWER -> AdvertisingSetParameters.INTERVAL_HIGH       // ~1 s
                AdvLevel.BALANCED -> AdvertisingSetParameters.INTERVAL_MEDIUM      // 250 ms
                AdvLevel.LOW_LATENCY -> AdvertisingSetParameters.INTERVAL_LOW      // 100 ms
            })
            .setTxPowerLevel(if (tx == TxLevel.LOW) AdvertisingSetParameters.TX_POWER_LOW else AdvertisingSetParameters.TX_POWER_MEDIUM)
            .build()
        val data = AdvertiseData.Builder().addServiceUuid(ParcelUuid(SERVICE)).setIncludeTxPowerLevel(true).setIncludeDeviceName(false).build()
        val started = CompletableDeferred<Int>()
        val cb = object : AdvertisingSetCallback() {
            override fun onAdvertisingSetStarted(s: AdvertisingSet?, txPower: Int, status: Int) {
                if (status == ADVERTISE_SUCCESS) advSet = s
                started.complete(status)
            }
            override fun onScanResponseDataSet(s: AdvertisingSet?, status: Int) {
                if (status != ADVERTISE_SUCCESS) listener?.onRadioEvent("adv-update-failed", "status=$status")
            }
        }
        advCallback = cb
        guarded("advertise") { adv.startAdvertisingSet(params, data, scanResponse(payload), null, null, cb) }
        val status = withTimeoutOrNull(3_000) { started.await() }
        when (status) {
            AdvertisingSetCallback.ADVERTISE_SUCCESS -> { advPayload = payload; advKey = key; listener?.onRadioEvent("advertising", key + if (rotate) " new-id" else "") }
            AdvertisingSetCallback.ADVERTISE_FAILED_FEATURE_UNSUPPORTED -> {
                canAdvertise = false
                listener?.onRadioEvent("advertise-unsupported", "feature unsupported: this phone can only find others")
            }
            null -> listener?.onRadioEvent("advertise-failed", "timeout")
            else -> listener?.onRadioEvent("advertise-failed", "status=$status")
        }
    }

    private fun scanResponse(payload: ByteArray) =
        AdvertiseData.Builder().addServiceData(ParcelUuid(SERVICE), payload).setIncludeDeviceName(false).setIncludeTxPowerLevel(false).build()

    private fun stopAdvertising() {
        val cb = advCallback ?: return
        guarded("stop advertise") { adapter?.bluetoothLeAdvertiser?.stopAdvertisingSet(cb) }
        advCallback = null; advSet = null; advPayload = null; advKey = ""
    }

    // ------------------------------------------------------------------ scanning

    private var scanCb: ScanCallback? = null
    private var scanLevel: ScanLevel? = null
    private var scanStartedAt = 0L
    private val scanStarts = ArrayDeque<Long>()
    /** handle (address) -> device as the scanner saw it (keeps the random address type for connectGatt). */
    private val devices = ConcurrentHashMap<String, BluetoothDevice>()

    override fun scan(level: ScanLevel?) { scope.launch { scanNow(level) } }

    private val scanMutex = Mutex()

    private suspend fun scanNow(level: ScanLevel?): Unit = scanMutex.withLock {
        if (level == null) { stopScan(); return@withLock }
        if (!up) return@withLock
        val now = System.currentTimeMillis()
        // A scan older than ~30 min may be downgraded to "opportunistic": restart it every 25 min.
        if (level == scanLevel && scanCb != null && now - scanStartedAt < 25 * 60_000L) return@withLock
        // Android silently ignores a 6th scan start within 30 s: wait instead.
        while (scanStarts.isNotEmpty() && now - scanStarts.first() > 30_000) scanStarts.removeFirst()
        if (scanStarts.size >= 4) { delay(30_000 - (now - scanStarts.first()) + 100); return@withLock scanNowUnlocked(level) }
        scanNowUnlocked(level)
    }

    private fun scanNowUnlocked(level: ScanLevel) {
        stopScan()
        val scanner = adapter?.bluetoothLeScanner ?: return
        val settings = ScanSettings.Builder()
            .setScanMode(when (level) {
                ScanLevel.LOW_POWER -> ScanSettings.SCAN_MODE_LOW_POWER
                ScanLevel.BALANCED -> ScanSettings.SCAN_MODE_BALANCED
                ScanLevel.LOW_LATENCY -> ScanSettings.SCAN_MODE_LOW_LATENCY
            })
            .setCallbackType(ScanSettings.CALLBACK_TYPE_ALL_MATCHES)
            .setReportDelay(0)
            .build()
        val filter = ScanFilter.Builder().setServiceUuid(ParcelUuid(SERVICE)).build()
        val cb = object : ScanCallback() {
            override fun onScanResult(callbackType: Int, result: ScanResult) = seen(result)
            override fun onBatchScanResults(results: MutableList<ScanResult>) = results.forEach(::seen)
            override fun onScanFailed(errorCode: Int) {
                listener?.onRadioEvent("scan-failed", "code=$errorCode")
                scanCb = null
                // 2 = APPLICATION_REGISTRATION_FAILED (stack hiccup), 6 = SCANNING_TOO_FREQUENTLY: retry later.
                scope.launch { delay(if (errorCode == 6) 30_000 else 10_000); scanLevel?.let { scanNow(it) } }
            }
        }
        guarded("scan") {
            scanner.startScan(listOf(filter), settings, cb)
            scanCb = cb; scanLevel = level
            scanStartedAt = System.currentTimeMillis(); scanStarts.addLast(scanStartedAt)
            listener?.onRadioEvent("scanning", level.name)
        }
    }

    private fun stopScan() {
        val cb = scanCb ?: return
        guarded("stop scan") { adapter?.bluetoothLeScanner?.stopScan(cb) }
        scanCb = null; scanLevel = null
    }

    private fun seen(r: ScanResult) {
        val dev = r.device ?: return
        val handle = dev.address ?: return
        devices[handle] = dev
        if (devices.size > 256) devices.keys.take(64).forEach { devices.remove(it) }
        val data = r.scanRecord?.getServiceData(ParcelUuid(SERVICE))
        val advert = data?.let(MeshAdvert::decode)
        val tx = r.txPower.takeIf { it != ScanResult.TX_POWER_NOT_PRESENT }
            ?: r.scanRecord?.txPowerLevel?.takeIf { it != Int.MIN_VALUE }
        listener?.onSeen(handle, advert, r.rssi, tx)
    }

    // ------------------------------------------------------------------ GATT server (peripheral role)

    private var server: BluetoothGattServer? = null
    private val serverLinks = ConcurrentHashMap<String, ServerLink>()
    private val serverMtu = ConcurrentHashMap<String, Int>()
    private val notifyMutex = Mutex()
    @Volatile private var notifyWait: CompletableDeferred<Int>? = null
    private lateinit var txChar: BluetoothGattCharacteristic

    private fun openServer() {
        if (server != null) return
        val s = manager!!.openGattServer(ctx, serverCallback) ?: error("openGattServer returned null")
        val service = BluetoothGattService(SERVICE, BluetoothGattService.SERVICE_TYPE_PRIMARY)
        val rx = BluetoothGattCharacteristic(RX, BluetoothGattCharacteristic.PROPERTY_WRITE, BluetoothGattCharacteristic.PERMISSION_WRITE)
        val tx = BluetoothGattCharacteristic(TX, BluetoothGattCharacteristic.PROPERTY_NOTIFY, 0)
        tx.addDescriptor(BluetoothGattDescriptor(CCCD, BluetoothGattDescriptor.PERMISSION_READ or BluetoothGattDescriptor.PERMISSION_WRITE))
        service.addCharacteristic(rx); service.addCharacteristic(tx)
        txChar = tx
        s.addService(service)
        server = s
    }

    private val serverCallback = object : BluetoothGattServerCallback() {
        override fun onConnectionStateChange(device: BluetoothDevice, status: Int, newState: Int) {
            if (newState == BluetoothProfile.STATE_DISCONNECTED) {
                serverLinks.remove(device.address)?.close(remote = true)
                serverMtu.remove(device.address)
            }
        }

        override fun onMtuChanged(device: BluetoothDevice, mtu: Int) { serverMtu[device.address] = mtu }

        override fun onDescriptorWriteRequest(device: BluetoothDevice, requestId: Int, d: BluetoothGattDescriptor, prepared: Boolean,
                                              responseNeeded: Boolean, offset: Int, value: ByteArray?) {
            val enable = d.uuid == CCCD && value != null && value.isNotEmpty() && (value[0].toInt() and 1) != 0
            // The central subscribed: from now on it writes frames. The link exists before we answer, so before its first write.
            var link: ServerLink? = null
            if (enable) {
                serverLinks.remove(device.address)?.close(remote = true)
                link = ServerLink(device, frame(serverMtu[device.address] ?: 23))
                serverLinks[device.address] = link
            }
            guarded("cccd response") { if (responseNeeded) server?.sendResponse(device, requestId, BluetoothGatt.GATT_SUCCESS, 0, null) }
            if (link != null) listener?.onLink(device.address, link, initiator = false)
        }

        override fun onCharacteristicWriteRequest(device: BluetoothDevice, requestId: Int, c: BluetoothGattCharacteristic, prepared: Boolean,
                                                  responseNeeded: Boolean, offset: Int, value: ByteArray?) {
            val link = serverLinks[device.address]
            val ok = c.uuid == RX && !prepared && offset == 0 && value != null && link != null && link.inbox.trySend(value).isSuccess
            guarded("write response") {
                if (responseNeeded) server?.sendResponse(device, requestId, if (ok) BluetoothGatt.GATT_SUCCESS else BluetoothGatt.GATT_FAILURE, 0, null)
            }
        }

        override fun onExecuteWrite(device: BluetoothDevice, requestId: Int, execute: Boolean) {
            guarded("exec response") { server?.sendResponse(device, requestId, BluetoothGatt.GATT_REQUEST_NOT_SUPPORTED, 0, null) }
        }

        override fun onDescriptorReadRequest(device: BluetoothDevice, requestId: Int, offset: Int, d: BluetoothGattDescriptor) {
            val v = if (serverLinks.containsKey(device.address)) BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE else BluetoothGattDescriptor.DISABLE_NOTIFICATION_VALUE
            guarded("cccd read") { server?.sendResponse(device, requestId, BluetoothGatt.GATT_SUCCESS, 0, v) }
        }

        override fun onNotificationSent(device: BluetoothDevice, status: Int) { notifyWait?.complete(status) }
    }

    private inner class ServerLink(val device: BluetoothDevice, override val frameSize: Int) : MeshLink {
        val inbox = Channel<ByteArray>(MAX_QUEUED_FRAMES) // bounded: a peer writing faster than the session reads must not fill memory
        @Volatile private var closed = false
        override val isClosed: Boolean get() = closed

        override suspend fun send(frame: ByteArray) {
            if (closed) return
            val ok = notifyMutex.withLock {
                val s = server ?: return@withLock false
                val wait = CompletableDeferred<Int>()
                notifyWait = wait
                var queued = false
                for (attempt in 0 until 5) {
                    queued = try {
                        if (Build.VERSION.SDK_INT >= 33) s.notifyCharacteristicChanged(device, txChar, false, frame) == BluetoothStatusCodes.SUCCESS
                        else @Suppress("DEPRECATION") run { txChar.value = frame; s.notifyCharacteristicChanged(device, txChar, false) }
                    } catch (e: SecurityException) { false }
                    if (queued) break
                    delay(20L * (attempt + 1)) // the stack is busy with another notification
                }
                queued && withTimeoutOrNull(5_000) { wait.await() } == BluetoothGatt.GATT_SUCCESS
            }
            if (!ok) close()
        }

        override suspend fun receive(timeoutMs: Long): ByteArray? =
            withTimeoutOrNull(timeoutMs) { inbox.receiveCatching().getOrNull() }

        override fun close() = close(remote = false)

        fun close(remote: Boolean) {
            if (closed) return
            closed = true
            inbox.close()
            serverLinks.remove(device.address, this)
            // Let the last write response go out, then hang up if the central did not.
            if (!remote) scope.launch { delay(1_500); guarded("cancel") { server?.cancelConnection(device) } }
        }
    }

    // ------------------------------------------------------------------ GATT client (central role)

    private val clientLinks = ConcurrentHashMap<String, ClientLink>()

    override fun connect(handle: String) {
        val l = listener ?: return
        val dev = devices[handle] ?: runCatching { adapter?.getRemoteDevice(handle) }.getOrNull()
        if (dev == null || !up) { l.onConnectFailed(handle, "unknown device"); return }
        if (clientLinks.containsKey(handle)) { l.onConnectFailed(handle, "already connected"); return }
        val link = ClientLink(dev)
        clientLinks[handle] = link
        scope.launch {
            val reason = link.setUp()
            if (reason == null) l.onLink(handle, link, initiator = true)
            else { link.close(); l.onConnectFailed(handle, reason) }
        }
    }

    private inner class ClientLink(val device: BluetoothDevice) : BluetoothGattCallback(), MeshLink {
        private var gatt: BluetoothGatt? = null
        private val connected = CompletableDeferred<Int>()
        private val mtuDone = CompletableDeferred<Int>()
        private val discovered = CompletableDeferred<Int>()
        private val subscribed = CompletableDeferred<Int>()
        @Volatile private var writeWait: CompletableDeferred<Int>? = null
        private var rx: BluetoothGattCharacteristic? = null
        val inbox = Channel<ByteArray>(MAX_QUEUED_FRAMES) // bounded: a peer writing faster than the session reads must not fill memory
        @Volatile private var closed = false
        @Volatile override var frameSize: Int = 20
            private set
        override val isClosed: Boolean get() = closed

        /** Connect, MTU, discover, subscribe. Null when ready; else why it failed (e.g. "status=133"). */
        suspend fun setUp(): String? {
            try {
                gatt = if (Build.VERSION.SDK_INT >= 26) device.connectGatt(ctx, false, this, BluetoothDevice.TRANSPORT_LE)
                       else device.connectGatt(ctx, false, this)
            } catch (e: SecurityException) { return "permission" }
            if (gatt == null) return "connectGatt null"
            val st = withTimeoutOrNull(15_000) { connected.await() } ?: return "connect timeout"
            if (st != BluetoothGatt.GATT_SUCCESS) return "status=$st"
            val g = gatt ?: return "closed"
            guarded("mtu") { g.requestMtu(517) }
            val mtu = withTimeoutOrNull(5_000) { mtuDone.await() } ?: 23 // some stacks never answer
            frameSize = frame(mtu)
            guarded("priority") { g.requestConnectionPriority(BluetoothGatt.CONNECTION_PRIORITY_HIGH) }
            var ds = false
            guarded("discover") { ds = g.discoverServices() }
            if (!ds) return "discover failed"
            val dst = withTimeoutOrNull(10_000) { discovered.await() } ?: return "discover timeout"
            if (dst != BluetoothGatt.GATT_SUCCESS) return "discover status=$dst"
            val svc = g.getService(SERVICE) ?: return "no OAM service"
            val tx = svc.getCharacteristic(TX) ?: return "no tx"
            rx = svc.getCharacteristic(RX) ?: return "no rx"
            val cccd = tx.getDescriptor(CCCD) ?: return "no cccd"
            var ok = false
            guarded("subscribe") {
                ok = g.setCharacteristicNotification(tx, true) && if (Build.VERSION.SDK_INT >= 33)
                    g.writeDescriptor(cccd, BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE) == BluetoothStatusCodes.SUCCESS
                else @Suppress("DEPRECATION") run { cccd.value = BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE; g.writeDescriptor(cccd) }
            }
            if (!ok) return "subscribe failed"
            val sst = withTimeoutOrNull(5_000) { subscribed.await() } ?: return "subscribe timeout"
            if (sst != BluetoothGatt.GATT_SUCCESS) return "subscribe status=$sst"
            return null
        }

        override fun onConnectionStateChange(g: BluetoothGatt, status: Int, newState: Int) {
            if (newState == BluetoothProfile.STATE_CONNECTED && status == BluetoothGatt.GATT_SUCCESS) connected.complete(status)
            else {
                connected.complete(if (status == BluetoothGatt.GATT_SUCCESS) -1 else status)
                close()
            }
        }

        override fun onMtuChanged(g: BluetoothGatt, mtu: Int, status: Int) { mtuDone.complete(if (status == BluetoothGatt.GATT_SUCCESS) mtu else 23) }
        override fun onServicesDiscovered(g: BluetoothGatt, status: Int) { discovered.complete(status) }
        override fun onDescriptorWrite(g: BluetoothGatt, d: BluetoothGattDescriptor, status: Int) { subscribed.complete(status) }
        override fun onCharacteristicWrite(g: BluetoothGatt, c: BluetoothGattCharacteristic, status: Int) { writeWait?.complete(status) }

        override fun onCharacteristicChanged(g: BluetoothGatt, c: BluetoothGattCharacteristic, value: ByteArray) {
            if (c.uuid == TX && inbox.trySend(value.copyOf()).isFailure) close() // a gap would corrupt the stream
        }

        @Deprecated("Android 12 and lower")
        override fun onCharacteristicChanged(g: BluetoothGatt, c: BluetoothGattCharacteristic) {
            if (Build.VERSION.SDK_INT < 33 && c.uuid == TX) @Suppress("DEPRECATION") c.value?.let { if (inbox.trySend(it.copyOf()).isFailure) close() }
        }

        override suspend fun send(frame: ByteArray) {
            val g = gatt ?: return
            val c = rx ?: return
            if (closed) return
            val wait = CompletableDeferred<Int>()
            writeWait = wait
            var queued = false
            for (attempt in 0 until 5) {
                queued = try {
                    if (Build.VERSION.SDK_INT >= 33) g.writeCharacteristic(c, frame, BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT) == BluetoothStatusCodes.SUCCESS
                    else @Suppress("DEPRECATION") run { c.writeType = BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT; c.value = frame; g.writeCharacteristic(c) }
                } catch (e: SecurityException) { false }
                if (queued || closed) break
                delay(20L * (attempt + 1))
            }
            val st = if (queued) withTimeoutOrNull(5_000) { wait.await() } else null
            if (st != BluetoothGatt.GATT_SUCCESS) close()
        }

        override suspend fun receive(timeoutMs: Long): ByteArray? =
            withTimeoutOrNull(timeoutMs) { inbox.receiveCatching().getOrNull() }

        override fun close() {
            if (closed) return
            closed = true
            inbox.close()
            connected.complete(-1); mtuDone.complete(23); discovered.complete(-1); subscribed.complete(-1); writeWait?.complete(-1)
            clientLinks.remove(device.address, this)
            val g = gatt ?: return
            // A short grace so the last write response is processed, then disconnect and free the client (avoids leaking GATT clients -> 133).
            // On its own scope: stop() cancels [scope] right after tearDown(), which used to skip the close (leaked clients)
            cleanup.launch {
                delay(300)
                guarded("disconnect") { g.disconnect() }
                delay(200)
                guarded("close") { g.close() }
            }
        }
    }

    companion object {
        /** Frames waiting to be read per link (a 64 KB record is ~350 frames of 185 bytes). */
        const val MAX_QUEUED_FRAMES = 1024
        /** OffArk Mesh (OAM v1) service and characteristics: random v4 UUIDs, fixed with this implementation. */
        val SERVICE: UUID = UUID.fromString("3480c7f0-0a02-4c1b-84f7-3831facc9e42")
        val RX: UUID = UUID.fromString("0bbf8f20-2d70-4e7f-8e2f-6fde8e501ac3")
        val TX: UUID = UUID.fromString("86f2cff3-5d54-48ac-bd1d-0f27b47c30de")
        val CCCD: UUID = UUID.fromString("00002902-0000-1000-8000-00805f9b34fb")

        /** Largest frame for an ATT MTU: MTU - 3, at most 512 (the attribute value limit). */
        fun frame(mtu: Int) = (mtu - 3).coerceIn(20, 512)

        /** Permissions the radio needs: Android 12+ "Nearby devices"; Android 8-11 location (scanning). */
        fun runtimePermissions(): Array<String> = if (Build.VERSION.SDK_INT >= 31)
            arrayOf(Manifest.permission.BLUETOOTH_SCAN, Manifest.permission.BLUETOOTH_ADVERTISE, Manifest.permission.BLUETOOTH_CONNECT)
        else arrayOf(Manifest.permission.ACCESS_FINE_LOCATION)

        fun hasPermissions(ctx: Context): Boolean = runtimePermissions().all {
            ContextCompat.checkSelfPermission(ctx, it) == PackageManager.PERMISSION_GRANTED
        }
    }
}
