package org.offark.app.shifts

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.ComponentName
import org.offark.app.R
import org.offark.app.platform.AndroidPlatform
import org.offark.app.platform.NotificationIds

/** F49: a persisted one-off job before each of this phone holder's turns; it shows the notice and plans the next. */
actual object ShiftsPlatform {
    private const val JOB = 4740
    private const val CHANNEL = "shifts"

    actual val supported: Boolean = true

    actual fun schedule(r: Roster) {
        val ctx = AndroidPlatform.appContext
        val js = ctx.getSystemService(JobScheduler::class.java) ?: return
        js.cancel(JOB)
        val pi = alarm(ctx)
        org.offark.app.platform.ExactAlarms.cancel(ctx, pi)
        val me = r.me ?: return
        if (!r.remind) return
        val now = System.currentTimeMillis()
        // A turn starting within the notice time is being (or was) announced: plan the one after it.
        val next = r.nextOf(me, now + Roster.REMIND_BEFORE_MS) ?: return
        val at = (next.from - Roster.REMIND_BEFORE_MS - now).coerceAtLeast(0)
        runCatching {
            js.schedule(JobInfo.Builder(JOB, ComponentName(ctx, ShiftsJobService::class.java))
                .setPersisted(true).setMinimumLatency(at).setOverrideDeadline(at + 60_000).build())
        }
        // Jobs wait for hours in deep sleep: an alarm too (exact if allowed); whichever comes first gives the notice
        org.offark.app.platform.ExactAlarms.set(ctx, now + at, pi)
    }

    private fun alarm(ctx: android.content.Context) = PendingIntent.getBroadcast(
        ctx, NotificationIds.SHIFTS, android.content.Intent(ctx, ShiftsAlarmReceiver::class.java), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    /** Gives the notice of my turn if one is starting (and was not given yet), then plans the next. */
    internal fun tick() {
        runCatching {
            ShiftsStore.reload()
            val r = ShiftsStore.roster
            val me = r.me
            val now = System.currentTimeMillis()
            if (me != null && r.remind) {
                // My turn about to start, or started up to half an hour ago (the phone may wake late)
                val t = r.upcoming(now - Roster.REMIND_BEFORE_MS - LATE_MS, r.names.size + 1)
                    .firstOrNull { it.name == me && it.from >= now - LATE_MS && it.from - now <= Roster.REMIND_BEFORE_MS + 60_000 }
                if (t != null && t.from != lastNotified) { lastNotified = t.from; notify(t.from) }
            }
            schedule(r)
        }
    }

    private const val LATE_MS = 30 * 60_000L
    private var lastNotified: Long
        get() = org.offark.app.platform.KeyValueStore.get("shifts.lastNotified")?.toLongOrNull() ?: 0L
        set(v) = org.offark.app.platform.KeyValueStore.put("shifts.lastNotified", v.toString())

    internal fun notify(turnFrom: Long) {
        val ctx = AndroidPlatform.appContext
        val nm = ctx.getSystemService(NotificationManager::class.java) ?: return
        if (nm.getNotificationChannel(CHANNEL) == null)
            nm.createNotificationChannel(NotificationChannel(CHANNEL, ctx.getString(R.string.sh_channel), NotificationManager.IMPORTANCE_HIGH))
        val lang = ctx.resources.configuration.locales[0]?.language ?: "en"
        val open = ctx.packageManager.getLaunchIntentForPackage(ctx.packageName)?.let {
            PendingIntent.getActivity(ctx, NotificationIds.SHIFTS, it, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        }
        val text = ctx.getString(R.string.sh_notice, org.offark.app.platform.formatTime(turnFrom, lang))
        val n = android.app.Notification.Builder(ctx, CHANNEL)
            .setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
            .setContentTitle(ctx.getString(R.string.sh_notice_title))
            .setContentText(text)
            .setAutoCancel(true)
            .apply { open?.let { setContentIntent(it) } }
            .build()
        runCatching { nm.notify(NotificationIds.SHIFTS, n) }
    }
}

class ShiftsJobService : JobService() {
    override fun onStartJob(params: JobParameters): Boolean {
        AndroidPlatform.appContext = applicationContext
        ShiftsPlatform.tick()
        return false
    }

    override fun onStopJob(params: JobParameters): Boolean = true
}

class ShiftsAlarmReceiver : android.content.BroadcastReceiver() {
    override fun onReceive(context: android.content.Context, intent: android.content.Intent) {
        AndroidPlatform.appContext = context.applicationContext
        ShiftsPlatform.tick()
    }
}
