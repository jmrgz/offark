package org.offark.app.community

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
import org.offark.app.MainActivity
import org.offark.app.R
import org.offark.app.platform.AndroidPlatform
import org.offark.app.platform.NotificationIds
import org.offark.app.share.LocalShare
import org.offark.app.share.LocalShareStatus

/**
 * F80 «Tableros»: keeps the boards open with the screen off or the app in the background. A connectedDevice
 * foreground service (other phones and computers on this Wi-Fi connect to it) with an ongoing notification
 * (the address, Cerrar), a partial wake lock and a Wi-Fi lock. It exists only while the boards are open: the
 * user opens them on the Tableros screen and closes them there or from the notification. It never connects
 * anywhere itself; the server is LocalShareServer (local addresses only).
 * Permissions: FOREGROUND_SERVICE_CONNECTED_DEVICE + CHANGE_WIFI_STATE (install time, already declared for
 * the mesh and the hotspot), WAKE_LOCK; POST_NOTIFICATIONS (runtime, 13+): without it the notification is
 * hidden but the service still runs.
 */
class BoardsService : Service() {
    private var wake: PowerManager.WakeLock? = null
    private var wifi: WifiManager.WifiLock? = null
    private var started = false

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_CLOSE) {
            // From the notification: close the boards (the server stops, nothing is deleted).
            LocalShare.stop()
            finish()
            return START_NOT_STICKY
        }
        val url = intent?.getStringExtra(EXTRA_URL).orEmpty()
        ensureChannel(this)
        val n = build(url)
        if (!started) {
            val type = if (Build.VERSION.SDK_INT >= 29) ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE else 0
            // Android may refuse it (e.g. 12+ from the background): then the boards stay open only while the app is.
            if (runCatching { ServiceCompat.startForeground(this, NotificationIds.BOARDS, n, type) }.isFailure) {
                running = null // so the next status change tries again
                stopSelf(); return START_NOT_STICKY
            }
            started = true
            acquireLocks()
        } else {
            runCatching { getSystemService(NotificationManager::class.java)?.notify(NotificationIds.BOARDS, n) }
        }
        return START_NOT_STICKY
    }

    private fun finish() {
        started = false
        releaseLocks()
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onDestroy() {
        releaseLocks()
        super.onDestroy()
    }

    @Suppress("DEPRECATION")
    private fun acquireLocks() {
        runCatching {
            wake = getSystemService(PowerManager::class.java)?.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "OffArk:boards")?.apply {
                // For as long as the boards are open (released in onDestroy): a 12 h limit left them unanswered after that
                setReferenceCounted(false)
                @android.annotation.SuppressLint("WakelockTimeout") acquire()
            }
        }
        runCatching {
            wifi = (applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager)
                ?.createWifiLock(WifiManager.WIFI_MODE_FULL_HIGH_PERF, "OffArk:boards")?.apply { setReferenceCounted(false); acquire() }
        }
    }

    private fun releaseLocks() {
        runCatching { wake?.takeIf { it.isHeld }?.release() }
        runCatching { wifi?.takeIf { it.isHeld }?.release() }
        wake = null; wifi = null
    }

    private fun build(url: String): Notification {
        val open = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val close = PendingIntent.getService(
            this, 1, Intent(this, BoardsService::class.java).setAction(ACTION_CLOSE),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        return NotificationCompat.Builder(this, CHANNEL)
            .setSmallIcon(android.R.drawable.stat_sys_upload_done)
            .setContentTitle(getString(R.string.bd_notif_title))
            .setContentText(if (url.isNotEmpty()) getString(R.string.bd_notif_text, url) else "")
            .setStyle(NotificationCompat.BigTextStyle().bigText(
                (if (url.isNotEmpty()) getString(R.string.bd_notif_text, url) + "\n" else "") + getString(R.string.bd_notif_more)))
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .setContentIntent(open)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .addAction(0, getString(R.string.bd_notif_close), close)
            .build()
    }

    companion object {
        private const val CHANNEL = "boards"
        private const val ACTION_CLOSE = "org.offark.app.boards.CLOSE"
        private const val EXTRA_URL = "url"
        private var running: String? = null

        private fun ensureChannel(ctx: Context) {
            val nm = ctx.getSystemService(NotificationManager::class.java) ?: return
            if (nm.getNotificationChannel(CHANNEL) == null) {
                nm.createNotificationChannel(NotificationChannel(CHANNEL, ctx.getString(R.string.bd_notif_channel), NotificationManager.IMPORTANCE_LOW))
            }
        }

        /** Called on every share status change (main thread): runs the service exactly while the boards are open. */
        fun sync(s: LocalShareStatus) {
            val ctx = AndroidPlatform.appContext
            val url = s.urls.firstOrNull()?.plus("c/")
            val open = s.communityOn && s.serving && url != null
            if (open) {
                if (running == url) return
                running = url
                runCatching { ctx.startForegroundService(Intent(ctx, BoardsService::class.java).putExtra(EXTRA_URL, url)) }
            } else if (running != null) {
                running = null
                runCatching { ctx.stopService(Intent(ctx, BoardsService::class.java)) }
            }
        }
    }
}
