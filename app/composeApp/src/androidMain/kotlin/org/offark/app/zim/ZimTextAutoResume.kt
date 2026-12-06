package org.offark.app.zim

import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.PersistableBundle
import android.os.PowerManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import org.offark.app.platform.AndroidPlatform
import org.offark.app.platform.KeyValueStore

/*
 * Android side of "continues by itself" for library index builds (F44 phase C; rules in ZimTextResume).
 *
 * Why a JobScheduler job and not only the foreground service: since Android 12 a foreground service
 * can't be started from the background (charger plugged in, USB drive mounted, a killed app…), and
 * Android 15 forbids starting a dataSync one from BOOT_COMPLETED and caps it at 6 h a day. The
 * framework JobScheduler (no new library; WorkManager would add ~1 MB for the same thing) runs a
 * persisted job with the right constraint ("charging", or "battery not low") whenever Android allows:
 *  - if a foreground service may be started then (battery optimisation off for OffArk), it hands over to it;
 *  - otherwise the job builds by itself, in the windows Android gives it (~10 min each). Being stopped
 *    is cheap: the builder writes a checkpoint and the next window continues from there.
 * When the app is on screen, or right after a reboot before Android 15, the service starts directly.
 */
object ZimTextAutoResume {
    private const val JOB_ID = 4713
    private const val KEY_REFUSED = "zimtext.fgsRefusedAt"
    private const val EXTRA_PLAN = "plan"

    @Volatile var appVisible = false; private set
    /** True while a BOOT_COMPLETED / MY_PACKAGE_REPLACED receiver is handling the resume. */
    @Volatile var fromBoot = false
    /** A job is building right now: rescheduling the same job id would stop it. */
    @Volatile var jobRunning = false

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    fun onAppVisible(visible: Boolean) {
        appVisible = visible
        if (!visible) return
        // Android resets the daily dataSync time when the user opens the app.
        runCatching { KeyValueStore.put(KEY_REFUSED, null) }
        scope.launch { runCatching { ZimTextJobs.resume() } }
    }

    /** Android refused the foreground service (background, boot on 15+, daily limit): don't try again from the background for a day. */
    fun foregroundRefused() {
        runCatching { KeyValueStore.put(KEY_REFUSED, System.currentTimeMillis().toString()) }
        scope.launch { runCatching { ZimTextJobs.refreshPending() }; ZimTextJobs.sync() }
    }

    fun foregroundAllowed(ctx: Context): Boolean {
        val refusedAt = runCatching { KeyValueStore.get(KEY_REFUSED)?.toLongOrNull() }.getOrNull() ?: 0L
        val exempt = runCatching { ctx.getSystemService(PowerManager::class.java)?.isIgnoringBatteryOptimizations(ctx.packageName) == true }.getOrDefault(false)
        return ZimTextResume.foregroundAllowed(
            appVisible = appVisible, fromBoot = fromBoot, sdk = Build.VERSION.SDK_INT,
            batteryExempt = exempt, quotaUsed = ZimTextResume.quotaUsed(refusedAt, System.currentTimeMillis()),
        )
    }

    fun schedule(ctx: Context, plan: ZimTextResume.JobPlan?) {
        if (jobRunning) return // the job reschedules itself when it ends
        val js = ctx.getSystemService(JobScheduler::class.java) ?: return
        if (plan == null) { js.cancel(JOB_ID); return }
        val tag = "${plan.requiresCharging}|${plan.batteryNotLow}|${plan.delayMs}"
        // The same job is already waiting: keep it (rescheduling would restart its delay).
        if (js.getPendingJob(JOB_ID)?.extras?.getString(EXTRA_PLAN) == tag) return
        val b = JobInfo.Builder(JOB_ID, ComponentName(ctx, ZimTextJobService::class.java))
            .setPersisted(true) // survives a restart (RECEIVE_BOOT_COMPLETED)
            .setRequiresCharging(plan.requiresCharging)
            .setRequiresBatteryNotLow(plan.batteryNotLow)
            .setBackoffCriteria(60_000, JobInfo.BACKOFF_POLICY_LINEAR)
            .setExtras(PersistableBundle().apply { putString(EXTRA_PLAN, tag) })
        if (plan.delayMs > 0) b.setMinimumLatency(plan.delayMs)
        runCatching { js.schedule(b.build()) }
    }

    /** Something may have changed (boot, update, drive mounted): look at the pending builds. */
    internal fun onBroadcast(ctx: Context, intent: Intent, done: () -> Unit) {
        AndroidPlatform.appContext = ctx.applicationContext
        if (ZimTextJobs.pending().isEmpty()) { done(); return }
        val boot = intent.action == Intent.ACTION_BOOT_COMPLETED || intent.action == Intent.ACTION_MY_PACKAGE_REPLACED
        scope.launch {
            try {
                if (boot) fromBoot = true
                withTimeoutOrNull(8_000) { runCatching { ZimTextJobs.resume() } }
            } finally {
                if (boot) fromBoot = false
                ZimTextJobs.sync()
                done()
            }
        }
    }
}

/**
 * The system job: continues pending builds while OffArk is closed, when Android allows it (charging
 * or enough battery). Hands over to the foreground service if allowed; otherwise builds here until
 * Android ends the window (onStopJob: checkpoint, then a new job is scheduled).
 */
class ZimTextJobService : JobService() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    @Volatile private var stopped = false

    override fun onStartJob(params: JobParameters): Boolean {
        AndroidPlatform.appContext = applicationContext
        ZimTextAutoResume.jobRunning = true
        stopped = false
        ZimTextJobs.clearHold()
        scope.launch {
            var handedOver = false
            try {
                val canRun = runCatching { ZimTextJobs.refreshPending() }.getOrDefault(false)
                handedOver = canRun && ZimTextJobs.running == null &&
                    ZimTextPlatform.foregroundAllowed() && ZimTextPlatform.startService()
                if (canRun && !handedOver && !stopped) {
                    while (!stopped && ZimTextJobs.runQueue() && ZimTextJobs.hasRunnable()) { /* next build */ }
                }
            } finally {
                ZimTextAutoResume.jobRunning = false
                if (!stopped) runCatching { jobFinished(params, false) }
                // The app is on screen now: carry on with the service; otherwise schedule the next window.
                if (ZimTextAutoResume.appVisible) runCatching { ZimTextJobs.resume() }
                ZimTextJobs.sync(busy = handedOver || ZimTextJobs.running != null)
            }
        }
        return true
    }

    override fun onStopJob(params: JobParameters): Boolean {
        // End of the window (or the charger went): stop at a checkpoint; the job is scheduled again when the build returns.
        stopped = true
        ZimTextJobs.holdAll()
        return false
    }
}

/** After a restart or an app update, and when a storage volume (the USB drive) is mounted. */
class ZimTextBootReceiver : BroadcastReceiver() {
    override fun onReceive(ctx: Context, intent: Intent) {
        when (intent.action) {
            Intent.ACTION_BOOT_COMPLETED, Intent.ACTION_MY_PACKAGE_REPLACED, Intent.ACTION_MEDIA_MOUNTED -> {}
            else -> return
        }
        val pr = goAsync()
        ZimTextAutoResume.onBroadcast(ctx, intent) { runCatching { pr.finish() } }
    }
}
