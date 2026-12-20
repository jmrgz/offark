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
import org.offark.app.R
import org.offark.app.platform.AndroidPlatform
import org.offark.app.platform.NotificationIds

/*
 * F47 on Android: two persisted one-off JobScheduler jobs (no exact-alarm permission): the question ten minutes
 * before the time and the SOS when the time plus the margin is up. Android may run them a few minutes late in deep
 * sleep; the job then does whatever is due. Survives a reboot (RECEIVE_BOOT_COMPLETED is already declared).
 */
actual object CheckInPlatform {
    private const val JOB_ASK = 4730
    private const val JOB_SEND = 4731
    internal const val CHANNEL = "checkin"

    actual val supported: Boolean = true

    actual fun schedule(c: CheckIn?) {
        val ctx = AndroidPlatform.appContext
        val js = ctx.getSystemService(JobScheduler::class.java) ?: return
        js.cancel(JOB_ASK); js.cancel(JOB_SEND)
        if (c == null || c.sent) { cancelNotice(ctx); return }
        val now = System.currentTimeMillis()
        fun job(id: Int, at: Long, slackMs: Long) = JobInfo.Builder(id, ComponentName(ctx, CheckInJobService::class.java))
            .setPersisted(true)
            .setMinimumLatency((at - now).coerceAtLeast(0))
            .setOverrideDeadline((at - now).coerceAtLeast(0) + slackMs)
            .build()
        if (!c.warned) runCatching { js.schedule(job(JOB_ASK, c.warnAt, 60_000)) }
        runCatching { js.schedule(job(JOB_SEND, c.fireAt, 60_000)) }
    }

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

class CheckInJobService : JobService() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

    override fun onStartJob(params: JobParameters): Boolean {
        AndroidPlatform.appContext = applicationContext
        scope.launch {
            try {
                CheckInStore.reload()
                val c = CheckInStore.current ?: return@launch
                val ctx = applicationContext
                val lang = ctx.resources.configuration.locales[0]?.language ?: "en"
                when (c.due(System.currentTimeMillis())) {
                    CheckIn.Due.ASK -> {
                        CheckInStore.markWarned()
                        CheckInPlatform.notify(ctx, ctx.getString(R.string.ci_ask_title), ctx.getString(R.string.ci_ask_text,
                            org.offark.app.platform.formatTime(c.deadline, lang)), ask = true)
                    }
                    CheckIn.Due.SEND -> {
                        val n = CheckInStore.sendNow(lang, CheckInPlatform.texts(ctx))
                        CheckInPlatform.notify(ctx, ctx.getString(R.string.ci_sent_title), ctx.getString(R.string.ci_sent_text, n), ask = false)
                    }
                    CheckIn.Due.NOTHING -> {}
                }
            } finally {
                runCatching { jobFinished(params, false) }
            }
        }
        return true
    }

    override fun onStopJob(params: JobParameters): Boolean = true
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
