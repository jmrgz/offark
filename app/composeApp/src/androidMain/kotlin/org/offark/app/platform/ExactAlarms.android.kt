package org.offark.app.platform

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings

actual object ExactAlarms {
    private fun am(ctx: Context = AndroidPlatform.appContext) = ctx.getSystemService(AlarmManager::class.java)

    actual fun allowed(): Boolean =
        Build.VERSION.SDK_INT < 31 || runCatching { am()?.canScheduleExactAlarms() == true }.getOrDefault(false)

    actual fun canAsk(): Boolean = Build.VERSION.SDK_INT >= 31 && !allowed()

    actual fun ask() {
        if (Build.VERSION.SDK_INT < 31) return
        val ctx = AndroidPlatform.appContext
        runCatching {
            ctx.startActivity(Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, Uri.parse("package:" + ctx.packageName))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }
    }

    /** Rings at [at] (wall clock) even in Doze: exact if allowed, otherwise as close as Android lets it. */
    fun set(ctx: Context, at: Long, pi: PendingIntent) {
        val am = am(ctx) ?: return
        val exact = runCatching { if (allowed()) { am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi); true } else false }.getOrDefault(false)
        if (!exact) runCatching { am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi) }
    }

    fun cancel(ctx: Context, pi: PendingIntent) { runCatching { am(ctx)?.cancel(pi) } }
}
