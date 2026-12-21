@file:OptIn(ExperimentalWasmJsInterop::class)

package org.offark.app.tools

import androidx.compose.runtime.Composable
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import org.offark.app.tools.algo.CprPlan
import org.offark.app.tools.algo.Vec3

/*
 * Browser preview: sensors, torch and GPS report "not available" (the UI shows an "Android only"
 * card). Sound uses Web Audio so whistle, Morse and the metronome can be heard.
 */

private fun jsPerfNow(): Double = js("performance.now()")
private fun jsVibrate(ms: Int): Unit = js("{ try { if (navigator.vibrate) navigator.vibrate(ms); } catch (e) {} }")

private fun jsAudioStart(kind: Int): Unit = js(
    """{ try {
      const w = window; w.__oaA = w.__oaA || {};
      const A = w.__oaA;
      if (!A.ctx) A.ctx = new (w.AudioContext || w.webkitAudioContext)();
      const c = A.ctx; if (c.state === 'suspended') c.resume();
      if (A.osc) { try { A.osc.stop(); } catch (e) {} A.osc = null; }
      if (A.timer) { clearInterval(A.timer); A.timer = null; }
      const osc = c.createOscillator(); const g = c.createGain();
      osc.type = kind === 2 ? 'sine' : 'square';
      g.gain.value = 0; osc.connect(g); g.connect(c.destination); osc.start();
      A.osc = osc; A.gain = g; A.t0 = c.currentTime;
      if (kind === 0) { // whistle: 3 x 0.5 s blasts, 0.3 s gaps, pause; cycle 3.6 s
        osc.frequency.value = 3150;
        A.timer = setInterval(() => { const s = (c.currentTime - A.t0) % 3.6; const on = s < 2.3 && (s % 0.8) < 0.5; g.gain.setTargetAtTime(on ? 0.25 : 0, c.currentTime, 0.003); }, 20);
      } else if (kind === 1) { // siren 1-2.8 kHz sweep
        g.gain.value = 0.2;
        A.timer = setInterval(() => { const s = (c.currentTime - A.t0) % 2; const f = s < 1 ? 1000 + 1800 * s : 2800 - 1800 * (s - 1); osc.frequency.setTargetAtTime(f, c.currentTime, 0.01); }, 20);
      }
    } catch (e) {} }"""
)

private fun jsAudioKey(on: Boolean, hz: Int): Unit = js(
    """{ try {
      const A = window.__oaA;
      if (!A || !A.osc || A.osc.type !== 'sine') return;
      A.osc.frequency.value = hz;
      A.gain.gain.setTargetAtTime(on ? 0.4 : 0, A.ctx.currentTime, 0.002);
    } catch (e) {} }"""
)

private fun jsAudioBeep(hz: Int, ms: Int): Unit = js(
    """{ try {
      const w = window; w.__oaA = w.__oaA || {};
      const A = w.__oaA;
      if (!A.ctx) A.ctx = new (w.AudioContext || w.webkitAudioContext)();
      const c = A.ctx; if (c.state === 'suspended') c.resume();
      const o = c.createOscillator(); const g = c.createGain();
      o.frequency.value = hz; o.connect(g); g.connect(c.destination);
      const t = c.currentTime; g.gain.setValueAtTime(0, t); g.gain.linearRampToValueAtTime(0.4, t + 0.005);
      g.gain.setValueAtTime(0.4, t + ms / 1000 - 0.005); g.gain.linearRampToValueAtTime(0, t + ms / 1000);
      o.start(t); o.stop(t + ms / 1000 + 0.01);
    } catch (e) {} }"""
)

private fun jsAudioStop(): Unit = js(
    """{ try {
      const A = window.__oaA; if (!A) return;
      if (A.timer) { clearInterval(A.timer); A.timer = null; }
      if (A.osc) { try { A.osc.stop(); } catch (e) {} A.osc = null; }
    } catch (e) {} }"""
)

actual object Device {
    actual val isAndroid: Boolean = false
    actual fun elapsedMillis(): Long = jsPerfNow().toLong()
    actual fun hasCompass(): Boolean = false
    actual fun compass(): Flow<CompassReading> = emptyFlow()
    actual fun hasTorch(): Boolean = false
    actual fun setTorch(on: Boolean): TorchResult = TorchResult.NO_FLASH
    actual fun vibrate(ms: Long) = jsVibrate(ms.toInt())
    actual fun hasGps(): Boolean = false
    actual fun gpsEnabled(): Boolean = false
    actual fun locationPermission(): LocationPermission = LocationPermission.NONE
    actual fun openLocationSettings() {}
    actual fun gps(): Flow<GpsEvent> = emptyFlow()
    actual fun lastKnownFix(): GeoFix? = null
    actual fun hasBarometer(): Boolean = false
    actual fun pressure(): Flow<Double> = emptyFlow()
    actual fun hasLightSensor(): Boolean = false
    actual fun screenYdpi(): Double? = null
    actual fun light(): Flow<Double> = emptyFlow()
    actual fun hasAccelerometer(): Boolean = false
    actual fun gravity(): Flow<Vec3> = emptyFlow()
    actual fun magneticWorld(): Flow<Vec3> = emptyFlow()
    actual fun shake(): Flow<Double> = emptyFlow()
    actual fun pressureFast(): Flow<Double> = emptyFlow()
    actual fun hasStepCounter(): Boolean = false
    actual fun stepPermission(): Boolean = false
    actual fun stepCounter(): Flow<Long> = emptyFlow()
    actual fun loudAlarmVolume(on: Boolean): Boolean = false
}

actual object Sound {
    actual val available: Boolean = true
    private var metro: Job? = null
    private var keyedHz = 0

    actual fun play(mode: ToneMode) {
        stop()
        jsAudioStart(if (mode == ToneMode.WHISTLE) 0 else 1)
    }

    actual fun key(on: Boolean, hz: Int) {
        if (keyedHz != hz) { metro?.cancel(); jsAudioStart(2); keyedHz = hz }
        jsAudioKey(on, hz)
    }

    actual fun metronome(plan: CprPlan) {
        stop()
        val t0 = jsPerfNow()
        metro = CoroutineScope(Dispatchers.Default).launch {
            var lastBeat = -1
            var lastCycle = -1
            var lastPause = -1
            while (isActive) {
                val s = plan.at(jsPerfNow() - t0)
                if (!s.inPause && (s.count != lastBeat || s.cycle != lastCycle)) {
                    lastBeat = s.count; lastCycle = s.cycle
                    jsAudioBeep(if (s.count == 1) 1600 else 1200, 40)
                } else if (s.inPause && lastPause != s.cycle) {
                    // 30:2: "ding-dong" = time for the 2 breaths (same tones as Android)
                    lastPause = s.cycle
                    val (a, b) = CprPlan.PAUSE_CUE
                    jsAudioBeep(a.third, a.second.toInt())
                    delay(b.first.toLong())
                    jsAudioBeep(b.third, b.second.toInt())
                }
                delay(8)
            }
        }
    }

    actual fun beep(hz: Int, ms: Int) = jsAudioBeep(hz, ms)

    actual fun stop() {
        metro?.cancel(); metro = null
        keyedHz = 0
        jsAudioStop()
    }
}

@Composable
actual fun KeepScreenOn() {}

@Composable
actual fun MaxBrightness() {}

@Composable
actual fun rememberLocationPermissionRequest(onResult: (LocationPermission) -> Unit): () -> Unit =
    { onResult(LocationPermission.NONE) }

@Composable
actual fun rememberStepPermissionRequest(onResult: (Boolean) -> Unit): () -> Unit = { onResult(false) }

actual object StormWatchPlatform {
    actual val supported: Boolean = false
    actual fun schedule(on: Boolean) {}
}
