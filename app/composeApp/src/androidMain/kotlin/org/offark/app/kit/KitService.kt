package org.offark.app.kit

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.net.wifi.WifiManager
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import org.offark.app.MainActivity
import org.offark.app.R
import org.offark.app.data.formatBytes

/**
 * Keeps "Preparar Mi kit" alive while the app is in the background: a dataSync foreground service
 * with an ongoing progress notification (Pause / Cancel), a partial wake lock and a Wi-Fi lock.
 * It only exists while KitEngine (or MapDownload, the direct map download) is RESOLVING or RUNNING and
 * stops itself afterwards.
 * Permissions: FOREGROUND_SERVICE + FOREGROUND_SERVICE_DATA_SYNC (install time), WAKE_LOCK
 * (install time), POST_NOTIFICATIONS (runtime on Android 13+; without it the service still runs,
 * the notification is just hidden). Android 15+ allows dataSync 6 h per day: onTimeout pauses.
 */
class KitService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var wake: PowerManager.WakeLock? = null
    private var wifi: WifiManager.WifiLock? = null
    private var started = false

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_PAUSE -> if (MapDownload.state.value.active) MapDownload.pause() else KitEngine.pause()
            ACTION_CANCEL -> if (MapDownload.state.value.active) MapDownload.cancel() else KitEngine.cancel()
        }
        if (!started) {
            started = true
            ensureChannel(this)
            val type = if (Build.VERSION.SDK_INT >= 29) ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC else 0
            // Android may refuse it (15+ once the daily dataSync time is used up): no crash, the download
            // goes on while the app is open, as without the service.
            if (runCatching { ServiceCompat.startForeground(this, NOTIFICATION_ID, build(current()), type) }.isFailure) {
                started = false
                stopSelf()
                return START_NOT_STICKY
            }
            acquireLocks()
            scope.launch {
                // The kit or the direct map download (only one runs at a time).
                combine(KitEngine.state, MapDownload.state) { kit, map -> if (map.active) map else kit }.collectLatest { s ->
                    if (!s.active) { stop(); return@collectLatest }
                    getSystemService(NotificationManager::class.java)?.notify(NOTIFICATION_ID, build(s))
                    kotlinx.coroutines.delay(1000) // at most one update per second
                }
            }
        }
        return START_NOT_STICKY
    }

    override fun onTimeout(startId: Int, fgsType: Int) {
        // Android 15+: the daily dataSync budget is used up. Keep the partial files and stop.
        KitEngine.pauseWith(KitPauseReason.TIME_LIMIT)
        MapDownload.pauseWith(KitPauseReason.TIME_LIMIT)
        stop()
    }

    private fun current(): KitState = MapDownload.state.value.takeIf { it.active } ?: KitEngine.state.value

    private fun stop() {
        releaseLocks()
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onDestroy() {
        releaseLocks()
        scope.cancel()
        super.onDestroy()
    }

    @Suppress("DEPRECATION")
    private fun acquireLocks() {
        runCatching {
            wake = getSystemService(PowerManager::class.java)?.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "OffArk:kit")?.apply {
                setReferenceCounted(false); acquire(7L * 60 * 60 * 1000)
            }
        }
        runCatching {
            wifi = (applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager)
                ?.createWifiLock(WifiManager.WIFI_MODE_FULL_HIGH_PERF, "OffArk:kit")?.apply { setReferenceCounted(false); acquire() }
        }
    }

    private fun releaseLocks() {
        runCatching { wake?.takeIf { it.isHeld }?.release() }
        runCatching { wifi?.takeIf { it.isHeld }?.release() }
        wake = null; wifi = null
    }

    private fun build(s: KitState): Notification {
        val open = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        fun action(a: String, req: Int) = PendingIntent.getService(this, req, Intent(this, KitService::class.java).setAction(a),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val lang = if (resources.configuration.locales[0]?.language == "es") "es" else "en"
        val current = s.files.firstOrNull { it.status == KitFileStatus.DOWNLOADING || it.status == KitFileStatus.VERIFYING }
        val text = when {
            s.phase == KitPhase.RESOLVING -> getString(R.string.kit_notif_resolving)
            s.totalBytes > 0 -> "${formatBytes(s.doneBytes, lang)} / ${formatBytes(s.totalBytes, lang)}" +
                (if (s.bytesPerSecond > 0) " · ${formatBytes(s.bytesPerSecond, lang)}/s" else "")
            else -> ""
        }
        val b = NotificationCompat.Builder(this, CHANNEL)
            .setSmallIcon(android.R.drawable.stat_sys_download)
            .setContentTitle(current?.title ?: getString(R.string.kit_notif_title))
            .setContentText(text)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setCategory(NotificationCompat.CATEGORY_PROGRESS)
            .setContentIntent(open)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
        if (s.phase == KitPhase.RUNNING && s.totalBytes > 0)
            b.setProgress(1000, (s.doneBytes * 1000 / s.totalBytes).toInt().coerceIn(0, 1000), false)
                .addAction(0, getString(R.string.kit_notif_pause), action(ACTION_PAUSE, 1))
        else b.setProgress(0, 0, true)
        b.addAction(0, getString(R.string.kit_notif_cancel), action(ACTION_CANCEL, 2))
        return b.build()
    }

    companion object {
        private const val CHANNEL = "kit"
        private const val NOTIFICATION_ID = org.offark.app.platform.NotificationIds.KIT
        private const val ACTION_PAUSE = "org.offark.app.kit.PAUSE"
        private const val ACTION_CANCEL = "org.offark.app.kit.CANCEL"

        fun start(ctx: Context) {
            runCatching { androidx.core.content.ContextCompat.startForegroundService(ctx, Intent(ctx, KitService::class.java)) }
        }

        private fun ensureChannel(ctx: Context) {
            if (Build.VERSION.SDK_INT < 26) return
            val nm = ctx.getSystemService(NotificationManager::class.java) ?: return
            if (nm.getNotificationChannel(CHANNEL) == null)
                nm.createNotificationChannel(NotificationChannel(CHANNEL, ctx.getString(R.string.kit_notif_channel), NotificationManager.IMPORTANCE_LOW))
        }
    }
}
