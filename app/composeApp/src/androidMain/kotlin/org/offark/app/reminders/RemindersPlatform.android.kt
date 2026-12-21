package org.offark.app.reminders

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import org.offark.app.MainActivity
import org.offark.app.R
import org.offark.app.platform.AndroidPlatform
import org.offark.app.platform.NotificationIds

/**
 * One alarm that rings in Doze too: exact if the user allowed "Alarms & reminders", otherwise inexact (Android may
 * then delay it, up to about an hour for a far one). Survives reboots via [RemindersBoot].
 */
actual object RemindersPlatform {
    private const val CHANNEL = "reminders"

    private fun intent(ctx: Context) = PendingIntent.getBroadcast(
        ctx, NotificationIds.REMINDER, Intent(ctx, RemindersReceiver::class.java), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    actual fun schedule(at: Long?) {
        val ctx = AndroidPlatform.appContext
        val pi = intent(ctx)
        org.offark.app.platform.ExactAlarms.cancel(ctx, pi)
        if (at != null) org.offark.app.platform.ExactAlarms.set(ctx, at, pi)
    }

    /** Notification ids in turn (50 of them), so an unseen dose is not covered by the next notice. */
    private fun nextId(): Int {
        val k = ((org.offark.app.platform.KeyValueStore.get("rem.notifId")?.toIntOrNull() ?: 0) + 1) % 50
        org.offark.app.platform.KeyValueStore.put("rem.notifId", k.toString())
        return NotificationIds.REMINDER + 1 + k
    }

    internal fun show(ctx: Context, notices: List<Reminders.Notice>) {
        val nm = ctx.getSystemService(NotificationManager::class.java) ?: return
        if (nm.getNotificationChannel(CHANNEL) == null)
            nm.createNotificationChannel(NotificationChannel(CHANNEL, ctx.getString(R.string.rem_channel), NotificationManager.IMPORTANCE_HIGH))
        val open = PendingIntent.getActivity(ctx, NotificationIds.REMINDER, Intent(ctx, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        notices.forEachIndexed { i, n ->
            val (title, text) = when (n) {
                is Reminders.Notice.TimerDone -> ctx.getString(R.string.rem_timer_title) to n.label.ifBlank { ctx.getString(R.string.rem_timer_text) }
                is Reminders.Notice.Dose -> ctx.getString(R.string.rem_dose_title) to ctx.getString(R.string.rem_dose_text, n.name)
                is Reminders.Notice.Pantry -> ctx.getString(R.string.rem_pantry_title) to listOfNotNull(
                    if (n.expired > 0) ctx.resources.getQuantityString(R.plurals.rem_pantry_expired, n.expired, n.expired) else null,
                    if (n.soon > 0) ctx.resources.getQuantityString(R.plurals.rem_pantry_soon, n.soon, n.soon) else null,
                ).joinToString(" ")
            }
            val b = android.app.Notification.Builder(ctx, CHANNEL)
                .setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
                .setContentTitle(title)
                .setContentText(text)
                .setAutoCancel(true)
                .setContentIntent(open)
            runCatching { nm.notify(nextId(), b.build()) }
        }
    }
}

class RemindersReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        AndroidPlatform.appContext = context.applicationContext
        val notices = runCatching { Reminders.fire() }.getOrDefault(emptyList())
        if (notices.isNotEmpty()) RemindersPlatform.show(context, notices)
    }
}

/** After a reboot (or an app update) the alarm is planned again. */
class RemindersBoot : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        AndroidPlatform.appContext = context.applicationContext
        runCatching { Reminders.sync() }
    }
}
