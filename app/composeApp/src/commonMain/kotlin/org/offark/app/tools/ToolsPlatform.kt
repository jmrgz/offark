package org.offark.app.tools

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.flow.Flow
import org.offark.app.tools.algo.CprPlan
import org.offark.app.tools.algo.Vec3

/*
 * Platform side of the Tools tab (docs/DISENO_HERRAMIENTAS.md §2). The algorithms in tools/algo never
 * depend on this; screens use these objects for sensors and outputs.
 * Android: SensorManager, CameraManager (torch, no CAMERA permission), AudioTrack, Vibrator,
 * LocationManager.GPS_PROVIDER (no Play Services). Browser preview: Web Audio only; the rest reports
 * "not available" and the UI shows an "Android only" card.
 */

enum class SensorAccuracy { UNRELIABLE, LOW, MEDIUM, HIGH, UNKNOWN }

/** Magnetic azimuth of the top of the phone (0 = magnetic north), plus calibration info. */
data class CompassReading(
    val magneticAzimuth: Double,
    val accuracy: SensorAccuracy,
    /** |B| from the magnetometer in microtesla, if available (metal-interference check). */
    val fieldMicroTesla: Double?,
)

data class GeoFix(
    val lat: Double,
    val lon: Double,
    val accuracyM: Double?,
    val altitudeM: Double?,
    /** Wall-clock time of the fix (epoch ms). */
    val timeMillis: Long,
    /** For a satellite fix: how far the phone's clock is ahead of the satellites' time (ms; negative = behind); null if unknown. */
    val clockOffsetMs: Long? = null,
)

sealed interface GpsEvent {
    data class Fix(val fix: GeoFix) : GpsEvent
    data class Satellites(val used: Int, val visible: Int) : GpsEvent
    data class ProviderEnabled(val enabled: Boolean) : GpsEvent
}

enum class TorchResult { OK, NO_FLASH, IN_USE, ERROR }

enum class LocationPermission { NONE, COARSE, FINE }

enum class ToneMode {
    /** Three ~3 kHz blasts, pause, repeat (the classic distress signal). */
    WHISTLE,
    /** Continuous 1-3 kHz sweep. */
    SIREN,
}

expect object Device {
    /** False in the browser preview. */
    val isAndroid: Boolean

    /** Physical pixels per inch along the screen's height, as the system reports it (may be off: the ruler can be calibrated); null if unknown. */
    fun screenYdpi(): Double?

    /** Monotonic clock in ms (not wall time), for timing outputs. */
    fun elapsedMillis(): Long

    fun hasCompass(): Boolean
    /** Cold flow; collecting registers the sensors, cancelling unregisters them. */
    fun compass(): Flow<CompassReading>
    /**
     * Metal detector (F83): the magnetic field vector (µT) turned to fixed room axes with the gyroscope's
     * orientation (game rotation vector, which does not use the compass, so metal does not bend it); turning
     * the phone then does not change it. Without that sensor, in phone axes. Empty without a compass.
     */
    fun magneticWorld(): Flow<Vec3>

    fun hasTorch(): Boolean
    fun setTorch(on: Boolean): TorchResult

    fun vibrate(ms: Long)

    fun hasGps(): Boolean
    fun gpsEnabled(): Boolean
    fun locationPermission(): LocationPermission
    fun openLocationSettings()
    /** Cold flow of GPS fixes and satellite counts; needs the location permission. */
    fun gps(): Flow<GpsEvent>
    fun lastKnownFix(): GeoFix?

    // --- tools pack (F30, F31d, F31f, F31h): all optional sensors, no permission except the step counter
    fun hasBarometer(): Boolean
    /** Cold flow of pressure readings (hPa), TYPE_PRESSURE at a slow rate. Empty if there is no sensor. */
    fun pressure(): Flow<Double>
    fun hasLightSensor(): Boolean
    /** Cold flow of illuminance (lux). */
    fun light(): Flow<Double>
    fun hasAccelerometer(): Boolean
    /** Cold flow of low-pass-filtered acceleration (gravity) in SCREEN axes (see [Vec3]). */
    fun gravity(): Flow<Vec3>
    /** F53: raw acceleration magnitude (m/s², with gravity) about 50 times a second. Empty without a sensor. */
    fun shake(): Flow<Double>
    /** F53: pressure (hPa) about 10 times a second, to catch sudden jumps. Empty without a barometer. */
    fun pressureFast(): Flow<Double>
    fun hasStepCounter(): Boolean
    /** True if the step counter may be read (ACTIVITY_RECOGNITION on Android 10+). */
    fun stepPermission(): Boolean
    /** Cold flow of the system step counter (steps since boot); needs [stepPermission]. */
    fun stepCounter(): Flow<Long>
    /**
     * Raises the alarm volume to its maximum ([on] = true) and puts back the previous level (false).
     * No permission; may be refused in Do Not Disturb. Returns false if it could not be changed.
     */
    fun loudAlarmVolume(on: Boolean): Boolean
}

/** Generated tones: whistle/siren, keyed Morse tone, CPR metronome clicks, short beeps. */
expect object Sound {
    val available: Boolean
    fun play(mode: ToneMode)
    /** Morse keying: tone on/off with short ramps (no clicks). */
    fun key(on: Boolean, hz: Int = 700)
    /** Starts metronome clicks following [plan] from now. */
    fun metronome(plan: CprPlan)
    fun beep(hz: Int = 1000, ms: Int = 150)
    fun stop()
}

/** Keeps the screen on while in composition (FLAG_KEEP_SCREEN_ON; no permission). */
@Composable
expect fun KeepScreenOn()

/** Raises this window's brightness to the maximum while in composition (no permission). */
@Composable
expect fun MaxBrightness()

/** Returns a function that asks for ACCESS_FINE_LOCATION (+COARSE). [onResult] gets the outcome. */
@Composable
expect fun rememberLocationPermissionRequest(onResult: (LocationPermission) -> Unit): () -> Unit

/** Returns a function that asks for ACTIVITY_RECOGNITION (step counter). [onResult] gets whether it was granted. */
@Composable
expect fun rememberStepPermissionRequest(onResult: (Boolean) -> Unit): () -> Unit

/** Observable torch state (the system or another app can switch it off). */
object TorchState {
    var on by mutableStateOf(false)
}

/** Background barometer for the storm warning (F69): a periodic job on Android, nothing elsewhere. */
expect object StormWatchPlatform {
    val supported: Boolean
    fun schedule(on: Boolean)
}
