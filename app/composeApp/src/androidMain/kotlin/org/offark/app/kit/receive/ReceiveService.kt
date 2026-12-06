package org.offark.app.kit.receive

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
import androidx.core.content.ContextCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import org.offark.app.MainActivity
import org.offark.app.R
import org.offark.app.data.formatBytes
import org.offark.app.share.ReceiveProgress
import org.offark.app.share.ReceiveStatus

/**
 * Keeps "Recibir de otro móvil" going with the screen off or the app in the background: a dataSync
 * foreground service with an ongoing notification (file x of y, MB, Stop), a partial wake lock and a
 * Wi-Fi lock. It exists only while [ShareReceiver] runs a round of downloads and stops itself
 * afterwards, leaving a "everything has arrived" / "some files did not arrive" notification.
 * It never connects anywhere itself: the downloads are [ShareReceiver]'s (private LAN addresses only).
 * Permissions: the same as KitService (FOREGROUND_SERVICE + FOREGROUND_SERVICE_DATA_SYNC, WAKE_LOCK,
 * install time; POST_NOTIFICATIONS runtime on Android 13+: without it everything still works, the
 * notification is just hidden). Android 15+ allows dataSync 6 h a day: onTimeout pauses (resumable).
 */
class ReceiveService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var wake: PowerManager.WakeLock? = null
    private var wifi: WifiManager.WifiLock? = null
    private var started = false
    private var watch: Job? = null
    /** Newest start request: [stop] only ends the service when no newer one arrived meanwhile. */
    private var lastStartId = 0

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        lastStartId = startId
        if (intent?.action == ACTION_STOP) {
            ShareReceiver.pause()
            if (!started) { stopSelfResult(startId); return START_NOT_STICKY }
        }
        if (!started) {
            started = true
            ensureChannel(this)
            nm()?.cancel(NOTIFICATION_END)
            val type = if (Build.VERSION.SDK_INT >= 29) ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC else 0
            // Android may refuse it (12+ from the background, 15+ once the daily dataSync time is used up):
            // then the round simply runs while the app is open, as without the service.
            if (runCatching { ServiceCompat.startForeground(this, NOTIFICATION_ID, build(ShareReceiver.state.value), type) }.isFailure) {
                started = false
                stopSelfResult(startId)
                return START_NOT_STICKY
            }
            acquireLocks()
            watch = scope.launch {
                ShareReceiver.state.collectLatest { s ->
                    if (!s.running) {
                        // The round may not have been marked running yet (it is posted to the main thread).
                        delay(1_500)
                        finish(ShareReceiver.state.value)
                        return@collectLatest
                    }
                    nm()?.notify(NOTIFICATION_ID, build(s))
                    delay(1_000) // at most one update per second
                }
            }
        }
        return START_NOT_STICKY
    }

    override fun onTimeout(startId: Int, fgsType: Int) {
        // Android 15+: the daily dataSync budget is used up. Partial files are kept: "Descargar" resumes.
        ShareReceiver.pause()
        stop()
        notifyEnd(getString(R.string.receive_notif_paused_title), getString(R.string.receive_notif_paused_text))
    }

    private fun finish(s: ReceiveStatus) {
        if (s.running) return
        stop()
        if (s.batchId == lastNotified) return
        lastNotified = s.batchId
        val sum = ReceiveProgress.summary(s)
        when (ReceiveProgress.outcome(s)) {
            ReceiveProgress.Outcome.DONE ->
                notifyEnd(getString(R.string.receive_notif_done_title), getString(R.string.receive_notif_done_text, sum.done, sum.count))
            ReceiveProgress.Outcome.FAILED ->
                notifyEnd(getString(R.string.receive_notif_failed_title), getString(R.string.receive_notif_failed_text, sum.done, sum.count - sum.done))
            else -> {} // stopped by the user: nothing to tell
        }
    }

    private fun stop() {
        started = false
        watch?.cancel(); watch = null
        releaseLocks()
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        // A new round may have been started in between (its start request is still queued): then the
        // service stays and that request brings it back to the foreground ([started] is false).
        stopSelfResult(lastStartId)
    }

    override fun onDestroy() {
        releaseLocks()
        scope.cancel()
        super.onDestroy()
    }

    private fun nm(): NotificationManager? = getSystemService(NotificationManager::class.java)

    @Suppress("DEPRECATION")
    private fun acquireLocks() {
        runCatching {
            wake = getSystemService(PowerManager::class.java)?.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "OffArk:receive")?.apply {
                setReferenceCounted(false); acquire(7L * 60 * 60 * 1000)
            }
        }
        // HIGH_PERF keeps the Wi-Fi awake with the screen off (LOW_LATENCY only works with the screen on);
        // on Android 14+ it is a no-op and the foreground service is what keeps the Wi-Fi up.
        runCatching {
            wifi = (applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager)
                ?.createWifiLock(WifiManager.WIFI_MODE_FULL_HIGH_PERF, "OffArk:receive")?.apply { setReferenceCounted(false); acquire() }
        }
    }

    private fun releaseLocks() {
        runCatching { wake?.takeIf { it.isHeld }?.release() }
        runCatching { wifi?.takeIf { it.isHeld }?.release() }
        wake = null; wifi = null
    }

    private fun openApp(): PendingIntent = PendingIntent.getActivity(
        this, 0, Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    private fun build(s: ReceiveStatus): Notification {
        val stop = PendingIntent.getService(this, 1, Intent(this, ReceiveService::class.java).setAction(ACTION_STOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val lang = if (resources.configuration.locales[0]?.language == "es") "es" else "en"
        val sum = ReceiveProgress.summary(s)
        val title = if (s.senderName.isNotBlank()) getString(R.string.receive_notif_title, s.senderName) else getString(R.string.receive_notif_title_plain)
        val text = if (sum.count > 0) getString(
            R.string.receive_notif_progress, sum.index.coerceAtLeast(1), sum.count, formatBytes(sum.doneBytes, lang), formatBytes(sum.totalBytes, lang),
        ) else ""
        val name = sum.current?.let { it.title.ifBlank { it.file } }
        val b = NotificationCompat.Builder(this, CHANNEL)
            .setSmallIcon(android.R.drawable.stat_sys_download)
            .setContentTitle(title)
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(if (name != null) "$text\n$name" else text))
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setCategory(NotificationCompat.CATEGORY_PROGRESS)
            .setContentIntent(openApp())
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .addAction(0, getString(R.string.receive_notif_stop), stop)
        if (sum.totalBytes > 0) b.setProgress(1000, sum.permille, false) else b.setProgress(0, 0, true)
        return b.build()
    }

    private fun notifyEnd(title: String, text: String) {
        val n = NotificationCompat.Builder(this, CHANNEL)
            .setSmallIcon(android.R.drawable.stat_sys_download_done)
            .setContentTitle(title)
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setAutoCancel(true)
            .setContentIntent(openApp())
            .build()
        runCatching { nm()?.notify(NOTIFICATION_END, n) } // hidden when POST_NOTIFICATIONS is denied
    }

    companion object {
        private const val CHANNEL = "receive"
        private const val NOTIFICATION_ID = org.offark.app.platform.NotificationIds.RECEIVE
        private const val NOTIFICATION_END = org.offark.app.platform.NotificationIds.RECEIVE_END
        private const val ACTION_STOP = "org.offark.app.kit.receive.STOP"

        /** Round whose end was already notified (one notification per round). */
        private var lastNotified = -1

        fun start(ctx: Context) {
            // From the screen (foreground) this is always allowed; if Android refuses, the round still
            // runs while the app is open, as before.
            runCatching { ContextCompat.startForegroundService(ctx, Intent(ctx, ReceiveService::class.java)) }
        }

        private fun ensureChannel(ctx: Context) {
            if (Build.VERSION.SDK_INT < 26) return
            val nm = ctx.getSystemService(NotificationManager::class.java) ?: return
            if (nm.getNotificationChannel(CHANNEL) == null)
                nm.createNotificationChannel(NotificationChannel(CHANNEL, ctx.getString(R.string.receive_notif_channel), NotificationManager.IMPORTANCE_LOW))
        }
    }
}
