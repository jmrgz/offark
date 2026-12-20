package org.offark.app.maps.mine

import android.Manifest
import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Build
import android.os.Bundle
import android.os.IBinder
import android.os.Looper
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.offark.app.MainActivity
import org.offark.app.R
import org.offark.app.platform.AndroidPlatform
import org.offark.app.tools.algo.Coords

actual object TrackPlatform {
    actual val supported: Boolean = true

    actual fun start() {
        val ctx = AndroidPlatform.appContext
        runCatching { ContextCompat.startForegroundService(ctx, Intent(ctx, TrackService::class.java)) }
    }

    actual fun stop() {
        val ctx = AndroidPlatform.appContext
        runCatching { ctx.stopService(Intent(ctx, TrackService::class.java)) }
    }
}

/**
 * "Grabar mi ruta" (maps M2, F3): a foreground service of type `location` that lives only while a
 * recording exists, started from the map screen (so the app is in the foreground and the
 * "while in use" location permission is enough: no ACCESS_BACKGROUND_LOCATION). Ongoing
 * notification with Pause/Continue. GPS_PROVIDER every 10 s / 10 m, no wake lock, no network.
 * Permissions: FOREGROUND_SERVICE + FOREGROUND_SERVICE_LOCATION (install time) and the runtime
 * location permission the map already asked for.
 */
class TrackService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var started = false
    private var listening = false
    private val lm: LocationManager? get() = getSystemService(Context.LOCATION_SERVICE) as? LocationManager

    private val listener = object : LocationListener {
        override fun onLocationChanged(l: Location) {
            val acc = if (l.hasAccuracy()) l.accuracy.toDouble() else null
            TrackRecorder.onFix(l.latitude, l.longitude, acc, if (l.hasAltitude()) l.altitude else null, l.time)
            RouteFollow.onFix(l.latitude, l.longitude, acc)
            org.offark.app.maps.route.Directions.onFix(scope, l.latitude, l.longitude, acc)
        }
        override fun onProviderEnabled(provider: String) {}
        override fun onProviderDisabled(provider: String) {}
        @Deprecated("Deprecated in Java")
        override fun onStatusChanged(provider: String?, status: Int, extras: Bundle?) {}
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_PAUSE -> TrackRecorder.pause()
            ACTION_RESUME -> TrackRecorder.resume()
            ACTION_UNFOLLOW -> RouteFollow.stop()
            ACTION_RECALC -> org.offark.app.maps.route.Directions.recalcFollowing()
        }
        if (!started) {
            started = true
            ensureChannel(this)
            val type = if (Build.VERSION.SDK_INT >= 29) ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION else 0
            val ok = runCatching { ServiceCompat.startForeground(this, NOTIFICATION_ID, build(), type) }.isSuccess
            if (!ok) { TrackRecorder.pause(); RouteFollow.stop(); stopSelf(); return START_NOT_STICKY }
            scope.launch {
                snapshotFlow { listOf(TrackRecorder.state?.paused, TrackRecorder.pointCount, TrackRecorder.state == null, RouteFollow.state) }.collectLatest { _ ->
                    val rec = TrackRecorder.state
                    val fol = RouteFollow.state
                    if (rec == null && fol == null) { stopListening(); stopSelf(); return@collectLatest }
                    if ((rec == null || rec.paused) && fol == null) stopListening() else startListening()
                    getSystemService(NotificationManager::class.java)?.notify(NOTIFICATION_ID, build())
                    kotlinx.coroutines.delay(2000) // at most one update every 2 s
                }
            }
        }
        return START_NOT_STICKY
    }

    @SuppressLint("MissingPermission")
    private fun startListening() {
        if (listening) return
        val m = lm ?: return
        val fine = ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
        val coarse = ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED
        val provider = when {
            fine && m.allProviders.contains(LocationManager.GPS_PROVIDER) -> LocationManager.GPS_PROVIDER
            coarse && m.allProviders.contains(LocationManager.NETWORK_PROVIDER) -> LocationManager.NETWORK_PROVIDER
            else -> return
        }
        listening = runCatching {
            m.requestLocationUpdates(provider, TrackFilter.MIN_INTERVAL_MS, TrackFilter.MIN_DISTANCE_M.toFloat(), listener, Looper.getMainLooper())
        }.isSuccess
    }

    private fun stopListening() {
        if (!listening) return
        runCatching { lm?.removeUpdates(listener) }
        listening = false
    }

    override fun onDestroy() {
        stopListening()
        scope.cancel()
        super.onDestroy()
    }

    private fun build(): Notification {
        val open = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        fun action(a: String, req: Int) = PendingIntent.getService(
            this, req, Intent(this, TrackService::class.java).setAction(a), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val paused = TrackRecorder.state?.paused == true
        val fol = RouteFollow.state
        if (TrackRecorder.state == null && fol != null) {
            val text = when {
                fol.distanceM == null -> getString(R.string.rf_notif_waiting)
                fol.off -> getString(R.string.rf_notif_off, Coords.formatDistance(fol.distanceM))
                else -> getString(R.string.rf_notif_on, Coords.formatDistance(fol.leftM ?: 0.0))
            }
            return NotificationCompat.Builder(this, CHANNEL)
                .setSmallIcon(android.R.drawable.ic_menu_directions)
                .setContentTitle(getString(R.string.rf_notif_title, fol.name))
                .setContentText(text)
                .setOngoing(true).setOnlyAlertOnce(true).setSilent(true)
                .setCategory(NotificationCompat.CATEGORY_SERVICE)
                .setContentIntent(open)
                .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
                .addAction(0, getString(R.string.rf_notif_stop), action(ACTION_UNFOLLOW, 2))
                .apply { if (fol.routeId == org.offark.app.maps.route.Directions.ROUTE_ID) addAction(0, getString(R.string.rf_notif_recalc), action(ACTION_RECALC, 3)) }
                .build()
        }
        val text = Coords.formatDistance(TrackRecorder.lengthM) + " · " + getString(R.string.track_notif_points, TrackRecorder.pointCount) +
            (fol?.let { " · " + getString(if (it.off) R.string.rf_short_off else R.string.rf_short_on) } ?: "")
        return NotificationCompat.Builder(this, CHANNEL)
            .setSmallIcon(android.R.drawable.ic_menu_mylocation)
            .setContentTitle(getString(if (paused) R.string.track_notif_paused else R.string.track_notif_title))
            .setContentText(text)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .setContentIntent(open)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .addAction(0, getString(if (paused) R.string.track_notif_resume else R.string.track_notif_pause), action(if (paused) ACTION_RESUME else ACTION_PAUSE, 1))
            .build()
    }

    companion object {
        private const val CHANNEL = "track"
        private const val NOTIFICATION_ID = org.offark.app.platform.NotificationIds.TRACK
        private const val ACTION_PAUSE = "org.offark.app.track.PAUSE"
        private const val ACTION_UNFOLLOW = "org.offark.app.track.UNFOLLOW"
        internal const val ACTION_RECALC = "org.offark.app.track.RECALC"
        private const val ACTION_RESUME = "org.offark.app.track.RESUME"

        private fun ensureChannel(ctx: Context) {
            if (Build.VERSION.SDK_INT < 26) return
            val nm = ctx.getSystemService(NotificationManager::class.java) ?: return
            if (nm.getNotificationChannel(CHANNEL) == null)
                nm.createNotificationChannel(NotificationChannel(CHANNEL, ctx.getString(R.string.track_notif_channel), NotificationManager.IMPORTANCE_LOW))
        }
    }
}

private const val MAX_GPX_BYTES = 30L * 1024 * 1024

@Composable
actual fun rememberGpxPicker(onPicked: (name: String, text: String?) -> Unit): () -> Unit {
    val cb = rememberUpdatedState(onPicked)
    val scope = rememberCoroutineScope()
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val cr = AndroidPlatform.appContext.contentResolver
            val (name, size) = withContext(Dispatchers.IO) {
                runCatching {
                    cr.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)?.use { c ->
                        if (c.moveToFirst()) (c.getString(0) ?: "ruta.gpx") to (if (c.isNull(1)) -1L else c.getLong(1)) else null
                    }
                }.getOrNull() ?: ("ruta.gpx" to -1L)
            }
            val text = if (size > MAX_GPX_BYTES) null else withContext(Dispatchers.IO) {
                runCatching { cr.openInputStream(uri)?.use { String(it.readBytes(), Charsets.UTF_8) } }.getOrNull()
            }
            cb.value(name, text)
        }
    }
    // GPX has no reliably registered MIME type (application/gpx+xml, text/xml, octet-stream…): offer every file.
    return { runCatching { launcher.launch(arrayOf("*/*")) } }
}

@Composable
actual fun rememberGpxSaver(onDone: (Boolean) -> Unit): (fileName: String, content: String) -> Unit {
    val cb = rememberUpdatedState(onDone)
    val scope = rememberCoroutineScope()
    val pending = remember { mutableStateOf<String?>(null) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/gpx+xml")) { uri ->
        val content = pending.value
        pending.value = null
        if (uri == null || content == null) return@rememberLauncherForActivityResult
        scope.launch {
            val ok = withContext(Dispatchers.IO) {
                runCatching {
                    AndroidPlatform.appContext.contentResolver.openOutputStream(uri, "wt")?.use { it.write(content.toByteArray(Charsets.UTF_8)) } != null
                }.getOrDefault(false)
            }
            cb.value(ok)
        }
    }
    return { name, content -> pending.value = content; runCatching { launcher.launch(name) } }
}
