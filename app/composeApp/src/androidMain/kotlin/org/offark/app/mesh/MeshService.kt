package org.offark.app.mesh

import kotlinx.coroutines.withContext
import org.offark.app.messages.Messages
import org.offark.app.rns.RnsWifi
import org.offark.app.rns.RnsBridge
import org.offark.app.mesh.BoardAlertKind
import android.app.ActivityManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.BatteryManager
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import org.offark.app.MainActivity
import org.offark.app.R
import org.offark.app.mesh.ble.BleTransport
import org.offark.app.messages.MessagesMeshStore
import org.offark.app.platform.AndroidPlatform
import org.offark.app.platform.KeyValueStore

/**
 * Keeps the Bluetooth mesh running with the screen off (docs/DISENO_MESH.md §2): a foreground
 * service of type connectedDevice with the ongoing notification "OffArk mesh activa · N móviles cerca".
 * It holds ONE [MeshEngine] (and through it one MessagesMesh.Bridge, committed after sessions).
 *
 * Started by the app when the user switches the mesh on (Messages), when the app opens with the mesh
 * on, and after a reboot or an app update (MeshBootReceiver) if the user had it on. START_STICKY: if
 * the system or the phone maker kills it, Android restarts it; the gap is logged as a "kill" (the
 * previous run did not stop cleanly) for "Diagnóstico mesh".
 *
 * Permissions: FOREGROUND_SERVICE + FOREGROUND_SERVICE_CONNECTED_DEVICE (install time); the type
 * needs BLUETOOTH_SCAN/ADVERTISE/CONNECT granted on Android 14+ (asked by the activation screen).
 * POST_NOTIFICATIONS: without it everything works, the notifications are just hidden. No network.
 */
class MeshService : Service(), MeshHost {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var foreground = false
    private var radio: BleTransport? = null
    private var loops: Job? = null
    private var lastStatus = ""

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        AndroidPlatform.appContext = applicationContext
        instance = this
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        ensureChannels(this)
        if (!foreground) {
            val type = if (Build.VERSION.SDK_INT >= 29) ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE else 0
            val started = runCatching { ServiceCompat.startForeground(this, STATUS_ID, statusNotification(), type) }
            if (started.isFailure) {
                // Android 12+: not allowed from the background (e.g. a sticky restart), or permissions revoked (14+).
                MeshDiag.event(System.currentTimeMillis(), "fgs-refused", started.exceptionOrNull()?.javaClass?.simpleName ?: "")
                MeshDiag.persist()
                stopSelf()
                return START_NOT_STICKY
            }
            foreground = true
        }
        if (intent?.action == ACTION_STOP) {
            MeshPrefs.updateEnabled(false) // stops us through MeshPlatform.stop()
            return START_NOT_STICKY
        }
        if (!MeshPrefs.enabled) { shutdown(); return START_NOT_STICKY }
        val e = engine
        if (e == null) startEngine() else e.update(MeshPrefs.mode, appVisible, MeshState.testing)
        return START_STICKY
    }

    private fun startEngine() {
        val now = System.currentTimeMillis()
        MeshDiag.load()
        detectKill(now)
        KeyValueStore.put(KEY_RUNNING, "1")
        KeyValueStore.put(KEY_ALIVE, now.toString())
        MeshDiag.event(now, "service-start", MeshPrefs.mode.code)
        MeshDiag.battery(now, batteryPercent(), charging())
        val r = BleTransport(applicationContext)
        radio = r
        val e = MeshEngine(r, MessagesMeshStore, this, scope, clock = System::currentTimeMillis)
        engine = e
        MeshState.engine = e
        e.start(MeshPrefs.mode, appVisible, MeshState.testing)
        startRns()
        loops = scope.launch {
            var lastBeat = now
            var lastBattery = now
            while (isActive) {
                delay(60_000)
                val t = System.currentTimeMillis()
                // A heartbeat much later than planned: the phone slept (Doze) or froze us. Not a kill.
                if (t - lastBeat > 5 * 60_000L) MeshDiag.event(t, "gap", "${(t - lastBeat) / 1000}s without running")
                lastBeat = t
                KeyValueStore.put(KEY_ALIVE, t.toString())
                if (t - lastBattery >= 15 * 60_000L) { lastBattery = t; MeshDiag.battery(t, batteryPercent(), charging()) }
                // Reticulum over Wi-Fi: the Wi-Fi may come later, or the user switched it off.
                if (RnsBridge.enabled && rns == null) startRns()
                if (!RnsBridge.enabled && rns != null) stopRns()
                MeshDiag.persist()
            }
        }
    }

    // ------------------------------------------------------------------ Reticulum over Wi-Fi

    private var rns: RnsWifi? = null
    private var rnsStarting = false

    /** Sideband, MeshChat and other LXMF apps on the same Wi-Fi or hotspot (org.offark.app.rns). */
    private fun startRns() {
        if (!RnsBridge.enabled || rns != null || rnsStarting) return
        rnsStarting = true
        scope.launch {
            try {
                if (!Messages.loaded) runCatching { Messages.load() }
                val id = Messages.identity ?: return@launch
                val w = RnsWifi(applicationContext, id) { node, events ->
                    appMain.launch {
                        val news = RnsBridge.handle(node, events)
                        if (news.isNotEmpty()) notifyNews(MeshNews(newMessages = news))
                    }
                }
                val ok = withContext(Dispatchers.IO) { w.start() }
                RnsBridge.wifiOk = ok
                if (ok) { rns = w; MeshDiag.event(System.currentTimeMillis(), "rns-wifi-start") }
            } finally { rnsStarting = false }
        }
    }

    private fun stopRns() {
        val w = rns ?: return
        rns = null
        RnsBridge.wifiOk = null
        RnsBridge.refreshPeers(null)
        Thread { w.stop() }.start()
    }

    /** The previous run ended without a clean stop: the system or the phone maker killed it. */
    private fun detectKill(now: Long) {
        if (KeyValueStore.get(KEY_RUNNING) != "1") return
        val lastAlive = KeyValueStore.get(KEY_ALIVE)?.toLongOrNull() ?: now
        var reason = ""
        if (Build.VERSION.SDK_INT >= 30) runCatching {
            val am = getSystemService(ActivityManager::class.java)
            am.getHistoricalProcessExitReasons(packageName, 0, 1).firstOrNull()?.takeIf { it.timestamp >= lastAlive - 120_000 }?.let {
                reason = "reason=${it.reason} ${it.description ?: ""}".trim()
            }
        }
        MeshDiag.kill(now, lastAlive, reason)
    }

    private fun shutdown() {
        if (!foreground && engine == null) { stopSelf(); return }
        val e = engine
        engine = null
        MeshState.engine = null
        loops?.cancel()
        KeyValueStore.put(KEY_RUNNING, "0")
        stopRns()
        val r = radio
        radio = null
        // Commit what the last sessions did; the app scope outlives the service.
        appMain.launch {
            e?.stop()
            if (e == null) r?.stop()
            MeshDiag.event(System.currentTimeMillis(), "service-stop")
            MeshDiag.persist()
        }
        if (foreground) ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        foreground = false
        stopSelf()
    }

    override fun onDestroy() {
        if (engine != null) shutdown()
        if (instance === this) instance = null
        scope.cancel()
        super.onDestroy()
    }

    override fun onTimeout(startId: Int, fgsType: Int) {
        // connectedDevice has no time limit today; if a future Android adds one, stop cleanly.
        MeshDiag.event(System.currentTimeMillis(), "fgs-timeout")
        shutdown()
    }

    // ------------------------------------------------------------------ MeshHost

    override fun onStatusChanged() {
        if (!foreground) return
        val text = statusText()
        if (text == lastStatus) return
        lastStatus = text
        runCatching { getSystemService(NotificationManager::class.java)?.notify(STATUS_ID, statusNotification()) }
    }

    override fun notifyNews(news: MeshNews) {
        val nm = getSystemService(NotificationManager::class.java) ?: return
        val open = openIntent(1, "tool:mensajes")
        fun post(id: Int, title: String, text: String, route: String = "tool:mensajes") = runCatching {
            nm.notify(id, NotificationCompat.Builder(this, CH_NEWS)
                .setSmallIcon(R.drawable.ic_stat_mesh)
                .setContentTitle(title).setContentText(text)
                .setStyle(NotificationCompat.BigTextStyle().bigText(text))
                .setAutoCancel(true).setCategory(NotificationCompat.CATEGORY_MESSAGE)
                .setContentIntent(if (route == "tool:mensajes") open else openIntent(id, route))
                .build())
        }
        news.newMessages.forEach { (from, sos) ->
            post(NEWS_ID + (from.hashCode() and 0xff), getString(if (sos) R.string.mesh_notif_sos_from else R.string.mesh_notif_msg_from, from),
                getString(R.string.mesh_notif_msg_text))
        }
        news.handed.forEach { (to, _) -> post(NEWS_ID + 300 + (to.hashCode() and 0xff), getString(R.string.mesh_notif_handed_title), getString(R.string.mesh_notif_handed, to), "tool:mensajes?v=sent") }
        news.delivered.forEach { to -> post(NEWS_ID + 600 + (to.hashCode() and 0xff), getString(R.string.mesh_notif_delivered_title), getString(R.string.mesh_notif_delivered, to), "tool:mensajes?v=sent") }
        // Board (21 nov 2026): urgent / watched names ring; the rest is one silent line.
        news.boardLoud.forEach { (kind, text) ->
            val title = getString(if (kind == BoardAlertKind.WATCHED) R.string.mesh_notif_board_watched else R.string.mesh_notif_board_urgent)
            post(NEWS_ID + 900 + (text.hashCode() and 0xff), title, text, "tool:tablon")
        }
        if (news.boardQuiet > 0) runCatching {
            nm.notify(NEWS_ID + 1200, NotificationCompat.Builder(this, CH_BOARD_QUIET)
                .setSmallIcon(R.drawable.ic_stat_mesh)
                .setContentTitle(resources.getQuantityString(R.plurals.mesh_notif_board_quiet, news.boardQuiet, news.boardQuiet))
                .setSilent(true).setOnlyAlertOnce(true).setAutoCancel(true)
                .setContentIntent(openIntent(NEWS_ID + 1200, "tool:tablon"))
                .build())
        }
    }

    override fun batteryPercent(): Int? = runCatching {
        getSystemService(BatteryManager::class.java)?.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)?.takeIf { it in 0..100 }
    }.getOrNull()

    override fun charging(): Boolean? = runCatching { getSystemService(BatteryManager::class.java)?.isCharging }.getOrNull()

    // ------------------------------------------------------------------ notification

    private fun statusText(): String {
        val mode = getString(if (MeshState.testing) R.string.mesh_mode_test else if (MeshPrefs.mode == MeshMode.AHORRO) R.string.mesh_mode_saver else R.string.mesh_mode_normal)
        return when (MeshState.radio) {
            RadioState.READY -> if (MeshState.nearby > 0) resources.getQuantityString(R.plurals.mesh_notif_nearby, MeshState.nearby, MeshState.nearby, mode)
                else getString(R.string.mesh_notif_searching, mode)
            RadioState.BLUETOOTH_OFF -> getString(R.string.mesh_notif_bt_off)
            RadioState.NO_PERMISSION -> getString(R.string.mesh_notif_no_permission)
            RadioState.UNSUPPORTED -> getString(R.string.mesh_notif_unsupported)
            RadioState.ERROR -> getString(R.string.mesh_notif_error)
            else -> getString(R.string.mesh_notif_starting)
        }
    }

    private fun statusNotification(): Notification {
        val stop = PendingIntent.getService(this, 2, Intent(this, MeshService::class.java).setAction(ACTION_STOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        return NotificationCompat.Builder(this, CH_STATUS)
            .setSmallIcon(R.drawable.ic_stat_mesh)
            .setContentTitle(getString(R.string.mesh_notif_title))
            .setContentText(statusText())
            .setOngoing(true).setOnlyAlertOnce(true).setSilent(true).setShowWhen(false)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setContentIntent(openIntent(0, "tool:mensajes?v=mesh"))
            .addAction(0, getString(R.string.mesh_notif_turn_off), stop)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .build()
    }

    private fun openIntent(req: Int, route: String): PendingIntent = PendingIntent.getActivity(
        this, req, Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP).putExtra(MainActivity.EXTRA_ROUTE, route),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    companion object {
        private const val CH_STATUS = "mesh"
        private const val CH_NEWS = "mesh_news"
        private const val CH_BOARD_QUIET = "board_quiet"
        private const val STATUS_ID = org.offark.app.platform.NotificationIds.MESH_STATUS
        private const val NEWS_ID = org.offark.app.platform.NotificationIds.MESH_NEWS
        private const val ACTION_STOP = "org.offark.app.mesh.STOP"
        private const val KEY_RUNNING = "mesh.svcRunning"
        private const val KEY_ALIVE = "mesh.alive"
        private val appMain = CoroutineScope(SupervisorJob() + Dispatchers.Main)

        /** The running engine (same process): the app pokes it directly. Main thread only. */
        var engine: MeshEngine? = null
            private set
        var appVisible = false

        fun start(ctx: Context) {
            runCatching { ContextCompat.startForegroundService(ctx, Intent(ctx, MeshService::class.java)) }
                .onFailure { MeshDiag.event(System.currentTimeMillis(), "start-refused", it.javaClass.simpleName) }
        }

        private var instance: MeshService? = null

        fun stop(@Suppress("UNUSED_PARAMETER") ctx: Context) { instance?.shutdown() }

        private fun ensureChannels(ctx: Context) {
            val nm = ctx.getSystemService(NotificationManager::class.java) ?: return
            if (nm.getNotificationChannel(CH_STATUS) == null)
                nm.createNotificationChannel(NotificationChannel(CH_STATUS, ctx.getString(R.string.mesh_channel_status), NotificationManager.IMPORTANCE_LOW))
            if (nm.getNotificationChannel(CH_NEWS) == null)
                nm.createNotificationChannel(NotificationChannel(CH_NEWS, ctx.getString(R.string.mesh_channel_news), NotificationManager.IMPORTANCE_DEFAULT))
            if (nm.getNotificationChannel(CH_BOARD_QUIET) == null)
                nm.createNotificationChannel(NotificationChannel(CH_BOARD_QUIET, ctx.getString(R.string.mesh_channel_board_quiet), NotificationManager.IMPORTANCE_LOW))
        }
    }
}

/** Restarts the mesh after a reboot or an app update, only if the user had switched it on. */
class MeshBootReceiver : BroadcastReceiver() {
    override fun onReceive(ctx: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_BOOT_COMPLETED && intent.action != Intent.ACTION_MY_PACKAGE_REPLACED) return
        AndroidPlatform.appContext = ctx.applicationContext
        if (KeyValueStore.get("mesh.enabled") == "1" && BleTransport.hasPermissions(ctx)) MeshService.start(ctx)
        // The fall detector, if it was on: before, it only came back when its tool was opened (type `health` may start
        // from BOOT_COMPLETED; its prerequisite HIGH_SAMPLING_RATE_SENSORS is an install-time permission)
        if (KeyValueStore.get("fall.on") == "1") runCatching { org.offark.app.fall.FallPlatform.start() }
    }
}
