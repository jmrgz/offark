package org.offark.app.tools

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.ComponentName
import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.Build
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import org.offark.app.R
import org.offark.app.platform.AndroidPlatform
import org.offark.app.platform.KeyValueStore
import org.offark.app.platform.NotificationIds
import org.offark.app.tools.algo.Pressure
import org.offark.app.tools.algo.PressureSample
import org.offark.app.tools.algo.StormWatch
import kotlin.coroutines.resume

/*
 * F69: storm warning with OffArk closed. A persisted periodic JobScheduler job (every 15 min, the shortest Android
 * allows; it may group them) reads the barometer for a few seconds, adds the reading to the Barómetro's log and
 * shows a notice when StormWatch says so. No new permission: RECEIVE_BOOT_COMPLETED is already declared (the job
 * survives a reboot) and POST_NOTIFICATIONS is asked when the switch is turned on (Android 13+).
 */
actual object StormWatchPlatform {
    private const val JOB_ID = 4720
    private const val KEY_WARNED = "tools.stormWarnedAt"
    private const val CHANNEL = "storm"

    actual val supported: Boolean
        get() = runCatching {
            AndroidPlatform.appContext.getSystemService(SensorManager::class.java)?.getDefaultSensor(Sensor.TYPE_PRESSURE) != null
        }.getOrDefault(false)

    actual fun schedule(on: Boolean) {
        val ctx = AndroidPlatform.appContext
        val js = ctx.getSystemService(JobScheduler::class.java) ?: return
        if (!on) { js.cancel(JOB_ID); return }
        if (js.getPendingJob(JOB_ID) != null) return
        js.schedule(
            JobInfo.Builder(JOB_ID, ComponentName(ctx, StormJobService::class.java))
                .setPersisted(true)
                .setPeriodic(StormWatch.PERIOD_MS)
                .build()
        )
    }

    /** One reading: the average of the first seconds of samples, null without a sensor or an answer. */
    internal suspend fun readPressure(ctx: Context): Double? {
        val sm = ctx.getSystemService(SensorManager::class.java) ?: return null
        val sensor = sm.getDefaultSensor(Sensor.TYPE_PRESSURE) ?: return null
        val values = mutableListOf<Double>()
        return withTimeoutOrNull(8_000) {
            suspendCancellableCoroutine { cont ->
                val l = object : SensorEventListener {
                    override fun onSensorChanged(e: SensorEvent) {
                        val v = e.values[0].toDouble()
                        if (v in 300.0..1200.0) values += v
                        if (values.size >= 5 && cont.isActive) { sm.unregisterListener(this); cont.resume(values.average()) }
                    }
                    override fun onAccuracyChanged(s: Sensor?, a: Int) {}
                }
                sm.registerListener(l, sensor, 500_000)
                cont.invokeOnCancellation { sm.unregisterListener(l) }
            }
        } ?: values.takeIf { it.isNotEmpty() }?.average()
    }

    internal fun check(ctx: Context, hPa: Double) {
        val now = System.currentTimeMillis()
        ToolsData.logPressure(PressureSample(now, hPa))
        val trend = Pressure.trend(ToolsData.pressureLog)
        val last = KeyValueStore.get(KEY_WARNED)?.toLongOrNull() ?: 0L
        if (!StormWatch.shouldWarn(trend, last, now)) return
        KeyValueStore.put(KEY_WARNED, now.toString())
        notify(ctx, trend!!.change3h)
    }

    private fun notify(ctx: Context, change3h: Double) {
        val nm = ctx.getSystemService(NotificationManager::class.java) ?: return
        if (Build.VERSION.SDK_INT >= 26 && nm.getNotificationChannel(CHANNEL) == null)
            nm.createNotificationChannel(NotificationChannel(CHANNEL, ctx.getString(R.string.storm_channel), NotificationManager.IMPORTANCE_HIGH))
        val open = ctx.packageManager.getLaunchIntentForPackage(ctx.packageName)?.let {
            PendingIntent.getActivity(ctx, NotificationIds.STORM, it, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        }
        val nf = java.text.NumberFormat.getNumberInstance(ctx.resources.configuration.locales[0]).apply { maximumFractionDigits = 1; minimumFractionDigits = 1 }
        val text = ctx.getString(R.string.storm_text, nf.format(-change3h))
        @Suppress("DEPRECATION")
        val b = if (Build.VERSION.SDK_INT >= 26) android.app.Notification.Builder(ctx, CHANNEL) else android.app.Notification.Builder(ctx)
        val n = b.setSmallIcon(android.R.drawable.stat_sys_warning)
            .setContentTitle(ctx.getString(R.string.storm_title))
            .setContentText(text)
            .setStyle(android.app.Notification.BigTextStyle().bigText(text))
            .setAutoCancel(true)
            .apply { open?.let { setContentIntent(it) } }
            .build()
        runCatching { nm.notify(NotificationIds.STORM, n) }
    }
}

class StormJobService : JobService() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main) // the sensor answers on the main thread, and logPressure changes Compose state

    override fun onStartJob(params: JobParameters): Boolean {
        AndroidPlatform.appContext = applicationContext
        scope.launch {
            try {
                if (KeyValueStore.get("tools.storm") == "1") {
                    StormWatchPlatform.readPressure(applicationContext)?.let { StormWatchPlatform.check(applicationContext, it) }
                }
            } finally {
                runCatching { jobFinished(params, false) }
            }
        }
        return true
    }

    override fun onStopJob(params: JobParameters): Boolean = true
}
