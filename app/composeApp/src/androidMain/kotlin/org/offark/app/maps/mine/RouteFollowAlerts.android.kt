package org.offark.app.maps.mine

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Intent
import android.os.VibrationEffect
import android.os.Vibrator
import org.offark.app.MainActivity
import org.offark.app.R
import org.offark.app.platform.AndroidPlatform
import org.offark.app.platform.NotificationIds
import org.offark.app.tools.algo.Coords

/** F3: off the route → long vibration pattern + a notification that makes a sound; back on it → a short buzz. */
actual object RouteFollowAlerts {
    private const val CHANNEL = "route_off"

    actual fun changed(off: Boolean, routeName: String, distanceM: Double) {
        val ctx = AndroidPlatform.appContext
        runCatching {
            val v = ctx.getSystemService(Vibrator::class.java)
            val pattern = if (off) longArrayOf(0, 600, 300, 600, 300, 600) else longArrayOf(0, 150)
            v?.vibrate(VibrationEffect.createWaveform(pattern, -1))
        }
        val nm = ctx.getSystemService(NotificationManager::class.java) ?: return
        if (!off) { runCatching { nm.cancel(NotificationIds.ROUTE_OFF) }; return }
        if (nm.getNotificationChannel(CHANNEL) == null)
            nm.createNotificationChannel(NotificationChannel(CHANNEL, ctx.getString(R.string.rf_channel), NotificationManager.IMPORTANCE_HIGH))
        val open = PendingIntent.getActivity(ctx, NotificationIds.ROUTE_OFF, Intent(ctx, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val n = android.app.Notification.Builder(ctx, CHANNEL)
            .setSmallIcon(android.R.drawable.stat_sys_warning)
            .setContentTitle(ctx.getString(R.string.rf_off_title))
            .setContentText(ctx.getString(R.string.rf_off_text, Coords.formatDistance(distanceM), routeName))
            .setAutoCancel(true)
            .setContentIntent(open)
            .apply {
                if (RouteFollow.state?.routeId == org.offark.app.maps.route.Directions.ROUTE_ID) {
                    val recalc = PendingIntent.getService(
                        ctx, 4, Intent(ctx, TrackService::class.java).setAction(TrackService.ACTION_RECALC),
                        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
                    )
                    addAction(android.app.Notification.Action.Builder(null, ctx.getString(R.string.rf_notif_recalc), recalc).build())
                }
            }
            .build()
        runCatching { nm.notify(NotificationIds.ROUTE_OFF, n) }
    }

    actual fun cancel() {
        runCatching { AndroidPlatform.appContext.getSystemService(NotificationManager::class.java)?.cancel(NotificationIds.ROUTE_OFF) }
    }
}
