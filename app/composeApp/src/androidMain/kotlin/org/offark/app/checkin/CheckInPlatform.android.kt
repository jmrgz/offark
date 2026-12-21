package org.offark.app.checkin

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.withLock
import org.offark.app.R
import org.offark.app.platform.AndroidPlatform
import org.offark.app.platform.NotificationIds

/*
 * F47 on Android: the question ten minutes before the time and the SOS when the time plus the margin is up.
 * Each is an alarm that rings in deep sleep (exact if the user allowed "Alarms & reminders", see ExactAlarms) and,
 * as a backup, a persisted one-off job. Jobs alone were not enough: in Doze, which is exactly when the person has
 * not come back and the phone lies still, Android may hold jobs for hours. Whichever comes first does what is due
 * ([CheckInRunner], one at a time). The persisted jobs survive a reboot.
 */
actual object CheckInPlatform {
    private const val JOB_ASK = 4730
    private const val JOB_SEND = 4731
    private const val ALARM_ASK = 4732
    private const val ALARM_SEND = 4733
    private const val RETRY_MS = 3 * 60_000L
    internal const val CHANNEL = "checkin"

    actual val supported: Boolean = true

    actual fun schedule(c: CheckIn?) {
        val ctx = AndroidPlatform.appContext
        val js = ctx.getSystemService(JobScheduler::class.java) ?: return
        js.cancel(JOB_ASK); js.cancel(JOB_SEND)
        val askPi = alarm(ctx, ALARM_ASK); val sendPi = alarm(ctx, ALARM_SEND)
        org.offark.app.platform.ExactAlarms.cancel(ctx, askPi); org.offark.app.platform.ExactAlarms.cancel(ctx, sendPi)
        if (c == null || c.sent) { cancelNotice(ctx); return }
        val now = System.currentTimeMillis()
        fun job(id: Int, at: Long, slackMs: Long) = JobInfo.Builder(id, ComponentName(ctx, CheckInJobService::class.java))
            .setPersisted(true)
            .setMinimumLatency((at - now).coerceAtLeast(0))
            .setOverrideDeadline((at - now).coerceAtLeast(0) + slackMs)
            .build()
        if (!c.warned) {
            runCatching { js.schedule(job(JOB_ASK, c.warnAt, 60_000)) }
            org.offark.app.platform.ExactAlarms.set(ctx, c.warnAt, askPi)
        }
        runCatching { js.schedule(job(JOB_SEND, c.fireAt, 60_000)) }
        org.offark.app.platform.ExactAlarms.set(ctx, c.fireAt, sendPi)
    }

    /** Retry in a few minutes (messaging not ready yet). */
    internal fun retrySoon() {
        val ctx = AndroidPlatform.appContext
        val at = System.currentTimeMillis() + RETRY_MS
        org.offark.app.platform.ExactAlarms.set(ctx, at, alarm(ctx, ALARM_SEND))
        val js = ctx.getSystemService(JobScheduler::class.java) ?: return
        runCatching {
            js.schedule(JobInfo.Builder(JOB_SEND, ComponentName(ctx, CheckInJobService::class.java))
                .setPersisted(true).setMinimumLatency(RETRY_MS).setOverrideDeadline(RETRY_MS + 60_000).build())
        }
    }

    private fun alarm(ctx: Context, code: Int): PendingIntent = PendingIntent.getBroadcast(
        ctx, code, Intent(ctx, CheckInAlarmReceiver::class.java), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    internal fun ensureChannel(ctx: Context) {
        val nm = ctx.getSystemService(NotificationManager::class.java) ?: return
        if (nm.getNotificationChannel(CHANNEL) == null)
            nm.createNotificationChannel(NotificationChannel(CHANNEL, ctx.getString(R.string.ci_channel), NotificationManager.IMPORTANCE_HIGH))
    }

    private fun cancelNotice(ctx: Context) {
        runCatching { ctx.getSystemService(NotificationManager::class.java)?.cancel(NotificationIds.CHECKIN) }
    }

    private fun action(ctx: Context, what: String, code: Int): PendingIntent = PendingIntent.getBroadcast(
        ctx, code, Intent(ctx, CheckInActionReceiver::class.java).setAction(what),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    private fun open(ctx: Context): PendingIntent? = ctx.packageManager.getLaunchIntentForPackage(ctx.packageName)?.let {
        PendingIntent.getActivity(ctx, NotificationIds.CHECKIN, it, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
    }

    internal fun notify(ctx: Context, title: String, text: String, ask: Boolean) {
        ensureChannel(ctx)
        val b = android.app.Notification.Builder(ctx, CHANNEL)
            .setSmallIcon(android.R.drawable.stat_sys_warning)
            .setContentTitle(title)
            .setContentText(text)
            .setStyle(android.app.Notification.BigTextStyle().bigText(text))
            .setAutoCancel(!ask)
            .setOngoing(ask)
            .setCategory(android.app.Notification.CATEGORY_REMINDER)
        open(ctx)?.let { b.setContentIntent(it) }
        if (ask) {
            b.addAction(android.app.Notification.Action.Builder(null, ctx.getString(R.string.ci_back), action(ctx, CheckInActionReceiver.BACK, 1)).build())
            b.addAction(android.app.Notification.Action.Builder(null, ctx.getString(R.string.ci_plus30), action(ctx, CheckInActionReceiver.PLUS30, 2)).build())
        }
        runCatching { ctx.getSystemService(NotificationManager::class.java)?.notify(NotificationIds.CHECKIN, b.build()) }
    }

    internal fun texts(ctx: Context) = object : CheckInStore.Texts {
        override fun notBack(time: String) = ctx.getString(R.string.ci_msg_not_back, time)
        override fun wentTo(note: String) = ctx.getString(R.string.ci_msg_went, note)
        override fun lastSeen(time: String) = ctx.getString(R.string.ci_msg_position, time)
    }
}

/** Does what is due, once, whoever calls (alarm or job): the two may fire together after deep sleep. */
internal object CheckInRunner {
    private val lock = kotlinx.coroutines.sync.Mutex()

    suspend fun run(ctx: Context) = lock.withLock {
        CheckInStore.reload()
        val c = CheckInStore.current ?: return@withLock
        val lang = ctx.resources.configuration.locales[0]?.language ?: "en"
        when (c.due(System.currentTimeMillis())) {
            CheckIn.Due.ASK -> {
                CheckInStore.markWarned()
                CheckInPlatform.notify(ctx, ctx.getString(R.string.ci_ask_title), ctx.getString(R.string.ci_ask_text,
                    org.offark.app.platform.formatTime(c.deadline, lang)), ask = true)
            }
            CheckIn.Due.SEND -> {
                val n = CheckInStore.sendNow(lang, CheckInPlatform.texts(ctx))
                if (n == null) CheckInPlatform.retrySoon() // messaging not ready: try again, never give up silently
                else CheckInPlatform.notify(ctx, ctx.getString(R.string.ci_sent_title), ctx.getString(R.string.ci_sent_text, n), ask = false)
            }
            // Early (the clock went back, or the alarm and the job crossed): plan it again rather than lose it
            CheckIn.Due.NOTHING -> if (!c.sent) CheckInPlatform.schedule(CheckInStore.current)
        }
    }
}

class CheckInJobService : JobService() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

    override fun onStartJob(params: JobParameters): Boolean {
        AndroidPlatform.appContext = applicationContext
        scope.launch {
            try { CheckInRunner.run(applicationContext) } finally { runCatching { jobFinished(params, false) } }
        }
        return true
    }

    // Not retried by the system: the alarm (or a new plan) does it, and a retry could compose the SOS twice
    override fun onStopJob(params: JobParameters): Boolean = false
}

class CheckInAlarmReceiver : android.content.BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        AndroidPlatform.appContext = context.applicationContext
        val done = goAsync()
        CoroutineScope(SupervisorJob() + Dispatchers.Main).launch {
            try { CheckInRunner.run(context.applicationContext) } finally { runCatching { done.finish() } }
        }
    }
}

/** The notification's «He vuelto» and «+30 min». */
class CheckInActionReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        AndroidPlatform.appContext = context.applicationContext
        when (intent.action) {
            BACK -> CheckInStore.back()
            PLUS30 -> CheckInStore.extend(30)
        }
        runCatching { context.getSystemService(NotificationManager::class.java)?.cancel(NotificationIds.CHECKIN) }
    }

    companion object {
        const val BACK = "org.offark.app.checkin.BACK"
        const val PLUS30 = "org.offark.app.checkin.PLUS30"
    }
}
