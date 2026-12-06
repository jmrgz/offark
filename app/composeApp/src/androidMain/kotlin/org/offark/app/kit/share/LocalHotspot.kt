package org.offark.app.kit.share

import android.annotation.SuppressLint
import android.content.Context
import android.net.wifi.WifiManager
import android.os.Build
import android.os.Handler
import android.os.Looper

/**
 * A Wi-Fi network made by this phone for the other phone to join (Android "local-only hotspot", F36).
 * It has no internet (by design: it only carries the local download page) and exists only while the
 * "Compartir OffArk" screen serves the page. The system picks the name and password.
 * Permissions: CHANGE_WIFI_STATE (install-time) and NEARBY_WIFI_DEVICES (13+, neverForLocation) or
 * location (8-12), asked only when the user taps "Crear red Wi-Fi".
 */
class LocalHotspot(private val ctx: Context) {
    sealed interface Event {
        data class Started(val ssid: String, val passphrase: String?) : Event
        data class Failed(val incompatible: Boolean, val unsupported: Boolean = false) : Event
        data object Stopped : Event
    }

    private var reservation: WifiManager.LocalOnlyHotspotReservation? = null

    @SuppressLint("MissingPermission") // the screen asks for the runtime permission first; a SecurityException is reported as a failure
    fun start(onEvent: (Event) -> Unit) {
        val wifi = ctx.applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
            ?: return onEvent(Event.Failed(incompatible = false, unsupported = true))
        try {
            wifi.startLocalOnlyHotspot(object : WifiManager.LocalOnlyHotspotCallback() {
                override fun onStarted(res: WifiManager.LocalOnlyHotspotReservation) {
                    reservation = res
                    val (ssid, pass) = credentials(res)
                    onEvent(Event.Started(ssid ?: "?", pass))
                }
                override fun onStopped() { reservation = null; onEvent(Event.Stopped) }
                override fun onFailed(reason: Int) {
                    reservation = null
                    onEvent(Event.Failed(incompatible = reason == ERROR_INCOMPATIBLE_MODE || reason == ERROR_TETHERING_DISALLOWED))
                }
            }, Handler(Looper.getMainLooper()))
        } catch (_: SecurityException) {
            onEvent(Event.Failed(incompatible = false))
        } catch (_: IllegalStateException) {
            onEvent(Event.Failed(incompatible = true)) // a hotspot request is already active (e.g. another app)
        } catch (_: UnsupportedOperationException) {
            onEvent(Event.Failed(incompatible = false, unsupported = true))
        }
    }

    fun stop() {
        runCatching { reservation?.close() }
        reservation = null
    }

    @Suppress("DEPRECATION")
    private fun credentials(res: WifiManager.LocalOnlyHotspotReservation): Pair<String?, String?> =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val c = res.softApConfiguration
            val ssid = if (Build.VERSION.SDK_INT >= 33) c.wifiSsid?.toString()?.removeSurrounding("\"") else c.ssid
            ssid to c.passphrase
        } else {
            val c = res.wifiConfiguration
            c?.SSID?.removeSurrounding("\"") to c?.preSharedKey?.removeSurrounding("\"")
        }
}
