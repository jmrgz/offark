package org.offark.app.zim

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.offark.app.MainActivity
import org.offark.app.R

/**
 * Builds the full-text index of a library in the background (ZimTextJobs, F44 phase C): a dataSync
 * foreground service with a progress notification (Pause) and a partial wake lock. No network at all:
 * it only reads the ZIM and writes the index. It exists only while a build the user asked for runs,
 * and stops itself afterwards (or when "only while charging" was chosen and the charger is unplugged).
 * Android 15+ allows dataSync 6 h per day: onTimeout stops at a checkpoint and the build continues by
 * itself later (ZimTextAutoResume: the system job, or this service again when the app is opened).
 */
class ZimTextService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var wake: PowerManager.WakeLock? = null
    private var runner: Job? = null
    private var ticker: Job? = null
    private var started = false
    /** Newest start request: [stop] only ends the service when no newer one arrived meanwhile. */
    private var lastStartId = 0

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        lastStartId = startId
        if (intent?.action == ACTION_PAUSE) ZimTextJobs.running?.let { ZimTextJobs.pause(it) }
        if (!started) {
            ensureChannel(this)
            val type = if (Build.VERSION.SDK_INT >= 29) ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC else 0
            val ok = runCatching { ServiceCompat.startForeground(this, NOTIFICATION_ID, build(), type) }
            if (ok.isFailure) {
                // Not allowed now (from the background on 12+, after boot on 15+, daily limit used up):
                // the system job continues the build instead.
                ZimTextAutoResume.foregroundRefused()
                stopSelfResult(startId)
                return START_NOT_STICKY
            }
            started = true
            ZimTextJobs.clearHold()
            acquireLock()
            ticker = scope.launch {
                while (true) {
                    getSystemService(NotificationManager::class.java)?.notify(NOTIFICATION_ID, build())
                    delay(1000)
                }
            }
        }
        if (runner?.isActive != true) runner = scope.launch {
            withContext(Dispatchers.Default) {
                // After a restart the queue is empty: the saved builds are queued again first.
                runCatching { ZimTextJobs.refreshPending() }
                while (ZimTextJobs.runQueue() && ZimTextJobs.hasRunnable()) { /* next build */ }
            }
            stop()
            // Something still pending (charger, battery, USB drive, Android's limit): the system job takes over.
            ZimTextJobs.sync()
        }
        return START_NOT_STICKY
    }

    override fun onTimeout(startId: Int, fgsType: Int) {
        // Android 15+: the daily dataSync time is used up. Stop at a checkpoint; it continues in the
        // background job, or with the service again once the user opens the app.
        // Android requires the service to stop within a few seconds or it crashes the app: the builder
        // stops at its next checkpoint (holdAll) and the saved progress is kept.
        ZimTextAutoResume.foregroundRefused()
        ZimTextJobs.holdAll()
        stop()
    }

    private fun stop() {
        // The progress ticker goes first, or it would post the notification again after it is removed.
        ticker?.cancel(); ticker = null
        started = false
        releaseLock()
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        // A build may have been asked for in between (its start request is still queued): then the service
        // stays and that request brings it back to the foreground with its lock and notification.
        stopSelfResult(lastStartId)
    }

    override fun onDestroy() {
        releaseLock()
        scope.cancel()
        super.onDestroy()
    }

    private fun acquireLock() {
        runCatching {
            wake = getSystemService(PowerManager::class.java)?.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "OffArk:zimtext")?.apply {
                setReferenceCounted(false); acquire(7L * 60 * 60 * 1000)
            }
        }
    }

    private fun releaseLock() {
        runCatching { wake?.takeIf { it.isHeld }?.release() }
        wake = null
    }

    private fun build(): Notification {
        val open = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val pause = PendingIntent.getService(this, 1, Intent(this, ZimTextService::class.java).setAction(ACTION_PAUSE),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val st = ZimTextJobs.running?.let { ZimTextJobs.states[it] }
        val pct = ((st?.progress ?: 0f) * 100).toInt().coerceIn(0, 100)
        val b = NotificationCompat.Builder(this, CHANNEL)
            .setSmallIcon(android.R.drawable.stat_notify_sync)
            .setContentTitle(getString(R.string.zim_notif_title, st?.title ?: ""))
            .setContentText(getString(R.string.zim_notif_text, pct))
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setCategory(NotificationCompat.CATEGORY_PROGRESS)
            .setContentIntent(open)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
        if (st != null) b.setProgress(100, pct, false).addAction(0, getString(R.string.zim_notif_pause), pause)
        else b.setProgress(0, 0, true)
        return b.build()
    }

    companion object {
        private const val CHANNEL = "zimtext"
        private const val NOTIFICATION_ID = org.offark.app.platform.NotificationIds.ZIM_TEXT
        private const val ACTION_PAUSE = "org.offark.app.zim.PAUSE"

        /** False when Android does not allow it now (app in the background on Android 12+). */
        fun start(ctx: Context): Boolean = runCatching {
            androidx.core.content.ContextCompat.startForegroundService(ctx, Intent(ctx, ZimTextService::class.java))
            true
        }.getOrDefault(false)

        private fun ensureChannel(ctx: Context) {
            if (Build.VERSION.SDK_INT < 26) return
            val nm = ctx.getSystemService(NotificationManager::class.java) ?: return
            if (nm.getNotificationChannel(CHANNEL) == null)
                nm.createNotificationChannel(NotificationChannel(CHANNEL, ctx.getString(R.string.zim_notif_channel), NotificationManager.IMPORTANCE_LOW))
        }
    }
}
