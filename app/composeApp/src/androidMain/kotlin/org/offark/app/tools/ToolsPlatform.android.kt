package org.offark.app.tools

import android.Manifest
import android.annotation.SuppressLint
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.hardware.camera2.CameraAccessException
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.location.GnssStatus
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.provider.Settings
import android.view.Surface
import android.view.WindowManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.core.content.ContextCompat
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import org.offark.app.platform.AndroidPlatform
import org.offark.app.tools.algo.CprPlan
import org.offark.app.tools.algo.Vec3
import android.media.AudioManager
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.sin
import kotlin.math.sqrt

private val ctx: Context get() = AndroidPlatform.appContext

actual object Device {
    actual val isAndroid: Boolean = true

    actual fun screenYdpi(): Double? = ctx.resources.displayMetrics.ydpi.toDouble().takeIf { it > 50 }

    actual fun elapsedMillis(): Long = SystemClock.elapsedRealtime()

    private val sensors: SensorManager? get() = ctx.getSystemService(Context.SENSOR_SERVICE) as? SensorManager

    actual fun hasCompass(): Boolean = sensors?.getDefaultSensor(Sensor.TYPE_MAGNETIC_FIELD) != null

    @Suppress("DEPRECATION")
    private fun displayRotation(): Int =
        (ctx.getSystemService(Context.WINDOW_SERVICE) as? WindowManager)?.defaultDisplay?.rotation ?: Surface.ROTATION_0

    private fun accuracyOf(a: Int) = when (a) {
        SensorManager.SENSOR_STATUS_UNRELIABLE -> SensorAccuracy.UNRELIABLE
        SensorManager.SENSOR_STATUS_ACCURACY_LOW -> SensorAccuracy.LOW
        SensorManager.SENSOR_STATUS_ACCURACY_MEDIUM -> SensorAccuracy.MEDIUM
        SensorManager.SENSOR_STATUS_ACCURACY_HIGH -> SensorAccuracy.HIGH
        else -> SensorAccuracy.UNKNOWN
    }

    /**
     * TYPE_ROTATION_VECTOR first (fused, points to magnetic north); fallback accelerometer +
     * magnetometer. The magnetometer is always read too, for |B| and its calibration status.
     */
    actual fun compass(): Flow<CompassReading> = callbackFlow {
        val sm = sensors
        if (sm == null) { close(); return@callbackFlow }
        val rotation = sm.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR)
        val mag = sm.getDefaultSensor(Sensor.TYPE_MAGNETIC_FIELD)
        val acc = sm.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
        val r = FloatArray(9)
        val remapped = FloatArray(9)
        val orient = FloatArray(3)
        var lastMag: FloatArray? = null
        var lastAcc: FloatArray? = null
        var magAccuracy = SensorAccuracy.UNKNOWN
        var field: Double? = null

        fun emitFrom(matrix: FloatArray) {
            val (ax, ay) = when (displayRotation()) {
                Surface.ROTATION_90 -> SensorManager.AXIS_Y to SensorManager.AXIS_MINUS_X
                Surface.ROTATION_180 -> SensorManager.AXIS_MINUS_X to SensorManager.AXIS_MINUS_Y
                Surface.ROTATION_270 -> SensorManager.AXIS_MINUS_Y to SensorManager.AXIS_X
                else -> SensorManager.AXIS_X to SensorManager.AXIS_Y
            }
            SensorManager.remapCoordinateSystem(matrix, ax, ay, remapped)
            SensorManager.getOrientation(remapped, orient)
            val az = Math.toDegrees(orient[0].toDouble())
            trySend(CompassReading((az + 360) % 360, magAccuracy, field))
        }

        val listener = object : SensorEventListener {
            override fun onSensorChanged(e: SensorEvent) {
                when (e.sensor.type) {
                    Sensor.TYPE_ROTATION_VECTOR -> {
                        SensorManager.getRotationMatrixFromVector(r, e.values)
                        emitFrom(r)
                    }
                    Sensor.TYPE_MAGNETIC_FIELD -> {
                        val v = e.values
                        field = sqrt((v[0] * v[0] + v[1] * v[1] + v[2] * v[2]).toDouble())
                        magAccuracy = accuracyOf(e.accuracy)
                        lastMag = v.copyOf()
                        if (rotation == null) tryFallback()
                    }
                    Sensor.TYPE_ACCELEROMETER -> {
                        lastAcc = e.values.copyOf()
                        if (rotation == null) tryFallback()
                    }
                }
            }

            fun tryFallback() {
                val a = lastAcc ?: return
                val m = lastMag ?: return
                if (SensorManager.getRotationMatrix(r, null, a, m)) emitFrom(r)
            }

            override fun onAccuracyChanged(sensor: Sensor, accuracy: Int) {
                if (sensor.type == Sensor.TYPE_MAGNETIC_FIELD) magAccuracy = accuracyOf(accuracy)
            }
        }
        rotation?.let { sm.registerListener(listener, it, SensorManager.SENSOR_DELAY_UI) }
        mag?.let { sm.registerListener(listener, it, SensorManager.SENSOR_DELAY_UI) }
        if (rotation == null) acc?.let { sm.registerListener(listener, it, SensorManager.SENSOR_DELAY_UI) }
        awaitClose { sm.unregisterListener(listener) }
    }

    // --- torch -------------------------------------------------------------
    private val cameras: CameraManager? get() = ctx.getSystemService(Context.CAMERA_SERVICE) as? CameraManager
    private var torchCallbackRegistered = false

    private fun torchCameraId(): String? = runCatching {
        val cm = cameras ?: return null
        val withFlash = cm.cameraIdList.filter { id ->
            cm.getCameraCharacteristics(id).get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
        }
        withFlash.firstOrNull { id ->
            cm.getCameraCharacteristics(id).get(CameraCharacteristics.LENS_FACING) == CameraCharacteristics.LENS_FACING_BACK
        } ?: withFlash.firstOrNull()
    }.getOrNull()

    actual fun hasTorch(): Boolean = torchCameraId() != null

    actual fun setTorch(on: Boolean): TorchResult {
        val cm = cameras ?: return TorchResult.NO_FLASH
        val id = torchCameraId() ?: return TorchResult.NO_FLASH
        if (!torchCallbackRegistered) {
            torchCallbackRegistered = true
            cm.registerTorchCallback(object : CameraManager.TorchCallback() {
                override fun onTorchModeChanged(cameraId: String, enabled: Boolean) {
                    if (cameraId == id) TorchState.on = enabled
                }
                override fun onTorchModeUnavailable(cameraId: String) {
                    if (cameraId == id) TorchState.on = false
                }
            }, Handler(Looper.getMainLooper()))
        }
        return try {
            cm.setTorchMode(id, on)
            TorchState.on = on
            TorchResult.OK
        } catch (e: CameraAccessException) {
            TorchState.on = false
            if (e.reason == CameraAccessException.CAMERA_IN_USE || e.reason == CameraAccessException.MAX_CAMERAS_IN_USE) TorchResult.IN_USE
            else TorchResult.ERROR
        } catch (e: Exception) {
            TorchState.on = false
            TorchResult.ERROR
        }
    }

    // --- vibration ---------------------------------------------------------
    actual fun vibrate(ms: Long) {
        runCatching {
            val v: Vibrator? = if (Build.VERSION.SDK_INT >= 31) {
                (ctx.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager)?.defaultVibrator
            } else {
                @Suppress("DEPRECATION")
                ctx.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
            }
            if (v?.hasVibrator() == true) v.vibrate(VibrationEffect.createOneShot(ms, VibrationEffect.DEFAULT_AMPLITUDE))
        }
    }

    // --- GPS -----------------------------------------------------------------
    private val locations: LocationManager? get() = ctx.getSystemService(Context.LOCATION_SERVICE) as? LocationManager

    actual fun hasGps(): Boolean = locations?.allProviders?.contains(LocationManager.GPS_PROVIDER) == true

    actual fun gpsEnabled(): Boolean = runCatching { locations?.isProviderEnabled(LocationManager.GPS_PROVIDER) == true }.getOrDefault(false)

    actual fun locationPermission(): LocationPermission = when {
        ContextCompat.checkSelfPermission(ctx, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED -> LocationPermission.FINE
        ContextCompat.checkSelfPermission(ctx, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED -> LocationPermission.COARSE
        else -> LocationPermission.NONE
    }

    actual fun openLocationSettings() {
        runCatching {
            ctx.startActivity(Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }
    }

    private fun Location.toFix() = GeoFix(
        lat = latitude, lon = longitude,
        accuracyM = if (hasAccuracy()) accuracy.toDouble() else null,
        altitudeM = if (hasAltitude()) altitude else null,
        timeMillis = time,
        // A GPS fix carries the satellites' time: compare it with the phone's clock, allowing for the fix's age
        clockOffsetMs = if (provider == LocationManager.GPS_PROVIDER && time > 0 && elapsedRealtimeNanos > 0)
            System.currentTimeMillis() - (time + (SystemClock.elapsedRealtimeNanos() - elapsedRealtimeNanos) / 1_000_000) else null,
    )

    @SuppressLint("MissingPermission")
    actual fun gps(): Flow<GpsEvent> = callbackFlow {
        val lm = locations
        if (lm == null || locationPermission() == LocationPermission.NONE) { close(); return@callbackFlow }
        val main = Handler(Looper.getMainLooper())
        val listener = object : LocationListener {
            override fun onLocationChanged(location: Location) { trySend(GpsEvent.Fix(location.toFix())) }
            override fun onProviderEnabled(provider: String) { trySend(GpsEvent.ProviderEnabled(true)) }
            override fun onProviderDisabled(provider: String) { trySend(GpsEvent.ProviderEnabled(false)) }
            @Deprecated("Deprecated in Java")
            override fun onStatusChanged(provider: String?, status: Int, extras: Bundle?) {}
        }
        val gnss = object : GnssStatus.Callback() {
            override fun onSatelliteStatusChanged(status: GnssStatus) {
                var used = 0
                for (i in 0 until status.satelliteCount) if (status.usedInFix(i)) used++
                trySend(GpsEvent.Satellites(used, status.satelliteCount))
            }
        }
        val provider = if (locationPermission() == LocationPermission.FINE) LocationManager.GPS_PROVIDER else null
        runCatching {
            if (provider != null) {
                lm.requestLocationUpdates(provider, 1000L, 0f, listener, Looper.getMainLooper())
                @Suppress("DEPRECATION")
                lm.registerGnssStatusCallback(gnss, main)
            } else if (lm.allProviders.contains(LocationManager.NETWORK_PROVIDER)) {
                // Only approximate permission: GPS_PROVIDER needs FINE. Network works only with data.
                lm.requestLocationUpdates(LocationManager.NETWORK_PROVIDER, 2000L, 0f, listener, Looper.getMainLooper())
            }
        }
        trySend(GpsEvent.ProviderEnabled(gpsEnabled()))
        awaitClose {
            runCatching { lm.removeUpdates(listener) }
            runCatching { lm.unregisterGnssStatusCallback(gnss) }
        }
    }

    @SuppressLint("MissingPermission")
    actual fun lastKnownFix(): GeoFix? {
        if (locationPermission() != LocationPermission.FINE) return null
        return runCatching { locations?.getLastKnownLocation(LocationManager.GPS_PROVIDER)?.toFix() }.getOrNull()
    }

    // --- tools pack: barometer, light, accelerometer, step counter, loud alarm -----------------
    /** Registers one sensor while collected; [rate] in microseconds (or a SENSOR_DELAY_* constant). */
    private fun <T> single(type: Int, rate: Int, convert: (FloatArray) -> T?): Flow<T> = callbackFlow {
        val sm = sensors
        val sensor = sm?.getDefaultSensor(type)
        if (sm == null || sensor == null) { close(); return@callbackFlow }
        val listener = object : SensorEventListener {
            override fun onSensorChanged(e: SensorEvent) { convert(e.values)?.let { trySend(it) } }
            override fun onAccuracyChanged(sensor: Sensor, accuracy: Int) {}
        }
        sm.registerListener(listener, sensor, rate)
        awaitClose { sm.unregisterListener(listener) }
    }

    actual fun hasBarometer(): Boolean = sensors?.getDefaultSensor(Sensor.TYPE_PRESSURE) != null
    // 1 reading per second is plenty for a barometer (and costs almost nothing).
    actual fun pressure(): Flow<Double> = single(Sensor.TYPE_PRESSURE, 1_000_000) { v -> v[0].toDouble().takeIf { it in 300.0..1200.0 } }

    actual fun hasLightSensor(): Boolean = sensors?.getDefaultSensor(Sensor.TYPE_LIGHT) != null
    actual fun light(): Flow<Double> = single(Sensor.TYPE_LIGHT, SensorManager.SENSOR_DELAY_UI) { v -> v[0].toDouble() }

    actual fun hasAccelerometer(): Boolean = sensors?.getDefaultSensor(Sensor.TYPE_ACCELEROMETER) != null

    actual fun gravity(): Flow<Vec3> {
        var g: DoubleArray? = null
        return single(Sensor.TYPE_ACCELEROMETER, SensorManager.SENSOR_DELAY_UI) { v ->
            val prev = g
            val a = 0.2 // low-pass: keeps gravity, removes hand shake
            val now = if (prev == null) doubleArrayOf(v[0].toDouble(), v[1].toDouble(), v[2].toDouble())
            else DoubleArray(3) { i -> prev[i] + a * (v[i] - prev[i]) }
            g = now
            // device axes -> screen axes for the current display rotation
            when (displayRotation()) {
                Surface.ROTATION_90 -> Vec3(-now[1], now[0], now[2])
                Surface.ROTATION_180 -> Vec3(-now[0], -now[1], now[2])
                Surface.ROTATION_270 -> Vec3(now[1], -now[0], now[2])
                else -> Vec3(now[0], now[1], now[2])
            }
        }
    }

    actual fun magneticWorld(): Flow<Vec3> = callbackFlow {
        val sm = sensors
        val mag = sm?.getDefaultSensor(Sensor.TYPE_MAGNETIC_FIELD)
        if (sm == null || mag == null) { close(); return@callbackFlow }
        val rot = sm.getDefaultSensor(Sensor.TYPE_GAME_ROTATION_VECTOR)
        val r = FloatArray(9)
        var haveR = false
        val listener = object : SensorEventListener {
            override fun onSensorChanged(e: SensorEvent) {
                when (e.sensor.type) {
                    Sensor.TYPE_GAME_ROTATION_VECTOR -> { SensorManager.getRotationMatrixFromVector(r, e.values); haveR = true }
                    Sensor.TYPE_MAGNETIC_FIELD -> {
                        val v = e.values
                        if (rot != null && !haveR) return
                        val out = if (rot == null) Vec3(v[0].toDouble(), v[1].toDouble(), v[2].toDouble())
                        else Vec3(
                            (r[0] * v[0] + r[1] * v[1] + r[2] * v[2]).toDouble(),
                            (r[3] * v[0] + r[4] * v[1] + r[5] * v[2]).toDouble(),
                            (r[6] * v[0] + r[7] * v[1] + r[8] * v[2]).toDouble(),
                        )
                        trySend(out)
                    }
                }
            }
            override fun onAccuracyChanged(s: Sensor?, a: Int) {}
        }
        rot?.let { sm.registerListener(listener, it, SensorManager.SENSOR_DELAY_GAME) }
        sm.registerListener(listener, mag, SensorManager.SENSOR_DELAY_GAME)
        awaitClose { sm.unregisterListener(listener) }
    }

    actual fun shake(): Flow<Double> = single(Sensor.TYPE_ACCELEROMETER, 20_000) { v ->
        kotlin.math.sqrt((v[0] * v[0] + v[1] * v[1] + v[2] * v[2]).toDouble())
    }

    actual fun pressureFast(): Flow<Double> = single(Sensor.TYPE_PRESSURE, 100_000) { v -> v[0].toDouble().takeIf { it in 300.0..1200.0 } }

    actual fun hasStepCounter(): Boolean = sensors?.getDefaultSensor(Sensor.TYPE_STEP_COUNTER) != null

    actual fun stepPermission(): Boolean = Build.VERSION.SDK_INT < 29 ||
        ContextCompat.checkSelfPermission(ctx, Manifest.permission.ACTIVITY_RECOGNITION) == PackageManager.PERMISSION_GRANTED

    actual fun stepCounter(): Flow<Long> =
        if (!stepPermission()) kotlinx.coroutines.flow.emptyFlow()
        else single(Sensor.TYPE_STEP_COUNTER, SensorManager.SENSOR_DELAY_NORMAL) { v -> v[0].toLong() }

    private var savedAlarmVolume: Int? = null

    actual fun loudAlarmVolume(on: Boolean): Boolean = runCatching {
        val am = ctx.getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return@runCatching false
        if (on) {
            if (savedAlarmVolume == null) savedAlarmVolume = am.getStreamVolume(AudioManager.STREAM_ALARM)
            am.setStreamVolume(AudioManager.STREAM_ALARM, am.getStreamMaxVolume(AudioManager.STREAM_ALARM), 0)
        } else {
            savedAlarmVolume?.let { am.setStreamVolume(AudioManager.STREAM_ALARM, it, 0) }
            savedAlarmVolume = null
        }
        true
    }.getOrDefault(false)
}

/**
 * One AudioTrack (USAGE_ALARM, so it follows the alarm volume) fed by a generator thread.
 * The thread renders whatever [mode] says, sample by sample, so metronome clicks are
 * sample-accurate and Morse keying has no clicks.
 */
actual object Sound {
    actual val available: Boolean = true
    private const val SR = 44100

    private sealed interface Mode {
        data object Off : Mode
        data class Tone(val kind: ToneMode) : Mode
        data class Keyed(val on: Boolean, val hz: Int) : Mode
        data class Metro(val plan: CprPlan) : Mode
        data class Beep(val hz: Int, val samples: Int) : Mode
    }

    @Volatile private var mode: Mode = Mode.Off
    @Volatile private var modeSince = 0L // sample counter when the mode was set
    private var thread: Thread? = null
    @Volatile private var running = false

    @Synchronized
    private fun set(m: Mode) {
        mode = m
        modeSince = -1 // the generator resets its local clock
        if (m != Mode.Off && (thread == null || !running)) start()
    }

    private fun start() {
        running = true
        thread = Thread({ loop() }, "offark-sound").apply { isDaemon = true; start() }
    }

    private fun loop() {
        val min = AudioTrack.getMinBufferSize(SR, AudioFormat.CHANNEL_OUT_MONO, AudioFormat.ENCODING_PCM_16BIT)
        val track = runCatching {
            AudioTrack.Builder()
                .setAudioAttributes(
                    AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build()
                )
                .setAudioFormat(
                    AudioFormat.Builder().setSampleRate(SR).setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                        .setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build()
                )
                .setBufferSizeInBytes(maxOf(min, 2048))
                .setTransferMode(AudioTrack.MODE_STREAM)
                .build()
        }.getOrNull()
        if (track == null) { running = false; return }
        val buf = ShortArray(512)
        var phase = 0.0
        var t = 0L // samples since mode change
        var env = 0.0 // keyed-tone envelope 0..1
        var idle = 0
        track.play()
        try {
            while (running) {
                if (modeSince == -1L) { modeSince = 0; t = 0 }
                val m = mode
                for (i in buf.indices) {
                    var sample = 0.0
                    when (m) {
                        Mode.Off -> {}
                        is Mode.Tone -> {
                            val sec = t.toDouble() / SR
                            when (m.kind) {
                                ToneMode.WHISTLE -> {
                                    // 3 blasts of 0.5 s with 0.3 s gaps, then 1.6 s pause (cycle 3.6 s)
                                    val c = sec % 3.6
                                    val on = c < 2.3 && (c % 0.8) < 0.5
                                    phase += 2 * PI * 3150 / SR
                                    if (on) sample = if (sin(phase) >= 0) 0.55 else -0.55
                                }
                                ToneMode.SIREN -> {
                                    val c = sec % 2.0
                                    val f = if (c < 1.0) 1000 + 1800 * c else 2800 - 1800 * (c - 1.0)
                                    phase += 2 * PI * f / SR
                                    sample = if (sin(phase) >= 0) 0.5 else -0.5
                                }
                            }
                        }
                        is Mode.Keyed -> {
                            val target = if (m.on) 1.0 else 0.0
                            env += (target - env) * 0.02 // ~1 ms ramp
                            phase += 2 * PI * m.hz / SR
                            sample = 0.8 * env * sin(phase)
                        }
                        is Mode.Metro -> {
                            val ms = t * 1000.0 / SR
                            val s = m.plan.at(ms)
                            if (!s.inPause && s.phaseMs < 40) {
                                phase += 2 * PI * (if (s.count == 1) 1600 else 1200) / SR
                                sample = 0.9 * exp(-s.phaseMs / 12.0) * sin(phase)
                            } else if (s.inPause) {
                                // 30:2: "ding-dong" = time for the 2 breaths
                                m.plan.pauseCueAt(ms)?.let { (hz, gain) ->
                                    phase += 2 * PI * hz / SR
                                    sample = 0.7 * gain * sin(phase)
                                }
                            }
                        }
                        is Mode.Beep -> {
                            if (t < m.samples) {
                                phase += 2 * PI * m.hz / SR
                                val edge = minOf(t, m.samples - t).toDouble() / (SR * 0.005)
                                sample = 0.7 * minOf(1.0, edge) * sin(phase)
                            }
                        }
                    }
                    if (phase > 2 * PI) phase -= 2 * PI
                    buf[i] = (sample * Short.MAX_VALUE).toInt().toShort()
                    t++
                }
                track.write(buf, 0, buf.size)
                val silent = m == Mode.Off || (m is Mode.Beep && t > m.samples + SR) || (m is Mode.Keyed && !m.on && abs(env) < 1e-3)
                idle = if (silent) idle + 1 else 0
                if (m == Mode.Off && idle > 20) break
            }
        } finally {
            running = false
            runCatching { track.pause(); track.flush() }
            track.release()
        }
    }

    actual fun play(mode: ToneMode) = set(Mode.Tone(mode))
    actual fun key(on: Boolean, hz: Int) {
        val m = mode
        if (m is Mode.Keyed && m.hz == hz) mode = Mode.Keyed(on, hz) // keep the clock and envelope
        else set(Mode.Keyed(on, hz))
    }
    actual fun metronome(plan: CprPlan) = set(Mode.Metro(plan))
    actual fun beep(hz: Int, ms: Int) = set(Mode.Beep(hz, SR * ms / 1000))
    actual fun stop() { mode = Mode.Off }
}

@Composable
actual fun KeepScreenOn() {
    val view = LocalView.current
    DisposableEffect(view) {
        view.keepScreenOn = true
        onDispose { view.keepScreenOn = false }
    }
}

@Composable
actual fun MaxBrightness() {
    val activity = LocalContext.current as? Activity
    DisposableEffect(activity) {
        val w = activity?.window
        val old = w?.attributes?.screenBrightness
        w?.attributes = w?.attributes?.apply { screenBrightness = WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_FULL }
        onDispose {
            if (w != null && old != null) w.attributes = w.attributes.apply { screenBrightness = old }
        }
    }
}

@Composable
actual fun rememberLocationPermissionRequest(onResult: (LocationPermission) -> Unit): () -> Unit {
    val cb = rememberUpdatedState(onResult)
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        cb.value(Device.locationPermission())
    }
    return {
        launcher.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION))
    }
}

@Composable
actual fun rememberStepPermissionRequest(onResult: (Boolean) -> Unit): () -> Unit {
    val cb = rememberUpdatedState(onResult)
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { cb.value(Device.stepPermission()) }
    return {
        if (Build.VERSION.SDK_INT >= 29) launcher.launch(Manifest.permission.ACTIVITY_RECOGNITION) else cb.value(true)
    }
}
