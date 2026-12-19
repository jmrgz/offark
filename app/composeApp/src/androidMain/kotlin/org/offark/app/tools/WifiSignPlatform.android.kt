package org.offark.app.tools

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.net.wifi.p2p.WifiP2pConfig
import android.net.wifi.p2p.WifiP2pManager
import android.os.Build
import android.os.Looper
import android.util.Log
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.core.content.ContextCompat
import kotlinx.coroutines.delay
import kotlinx.coroutines.suspendCancellableCoroutine
import org.offark.app.platform.AndroidPlatform
import kotlin.coroutines.resume

/**
 * F71 on Android: a Wi-Fi Direct group with our own name (WifiP2pConfig.Builder.setNetworkName, Android 10+).
 * The group is only a sign: its password is random and never shown, so nobody joins it.
 */
actual object WifiSignOut {
    private val ctx: Context get() = AndroidPlatform.appContext
    private val manager: WifiP2pManager? by lazy {
        if (Build.VERSION.SDK_INT < 29) null
        else if (!ctx.packageManager.hasSystemFeature(PackageManager.FEATURE_WIFI_DIRECT)) null
        else ctx.getSystemService(Context.WIFI_P2P_SERVICE) as? WifiP2pManager
    }
    private var channel: WifiP2pManager.Channel? = null

    actual val supported: Boolean get() = manager != null

    private fun permitted(): Boolean =
        ContextCompat.checkSelfPermission(ctx, wifiSignPermission()) == PackageManager.PERMISSION_GRANTED

    @SuppressLint("MissingPermission") // checked by permitted(); a SecurityException is reported too
    actual suspend fun start(name: String): WifiSignResult {
        val m = manager ?: return WifiSignResult.FAILED
        if (Build.VERSION.SDK_INT < 29) return WifiSignResult.FAILED
        if (!permitted()) return WifiSignResult.NO_PERMISSION
        val ch = channel ?: try {
            m.initialize(ctx, Looper.getMainLooper(), null)?.also { channel = it } ?: return WifiSignResult.FAILED
        } catch (e: RuntimeException) { // SecurityException included
            Log.w(TAG, "initialize failed", e)
            return WifiSignResult.FAILED
        }
        val config = try {
            WifiP2pConfig.Builder()
                .setNetworkName(name)
                .setPassphrase(randomPassphrase())
                .setGroupOperatingBand(WifiP2pConfig.GROUP_OWNER_BAND_2GHZ) // the band every phone sees
                .build()
        } catch (e: IllegalArgumentException) {
            Log.w(TAG, "bad config", e)
            return WifiSignResult.FAILED
        }
        return try {
            call { l -> m.removeGroup(ch, l) } // ours from before, if any; failing here is normal
            delay(300)
            val reason = call { l -> m.createGroup(ch, config, l) }
            if (reason != null) Log.w(TAG, "createGroup failed: $reason")
            when (reason) {
                null -> WifiSignResult.OK
                WifiP2pManager.BUSY -> WifiSignResult.BUSY
                WifiP2pManager.P2P_UNSUPPORTED -> WifiSignResult.FAILED
                else -> WifiSignResult.WIFI_OFF // ERROR: almost always Wi-Fi switched off
            }
        } catch (_: SecurityException) {
            WifiSignResult.NO_PERMISSION
        }
    }

    @SuppressLint("MissingPermission") // only after start() worked, which needs the permission
    actual suspend fun isUp(name: String): Boolean {
        val m = manager ?: return false
        val ch = channel ?: return false
        return try {
            suspendCancellableCoroutine { cont ->
                m.requestGroupInfo(ch) { g -> if (cont.isActive) cont.resume(g != null && g.isGroupOwner && g.networkName == name) }
            }
        } catch (_: SecurityException) {
            false
        }
    }

    actual fun stop() {
        val m = manager ?: return
        val ch = channel ?: return
        runCatching { m.removeGroup(ch, null) }
    }

    /** Runs a P2P call; null when it worked, else the failure reason. */
    private suspend fun call(op: (WifiP2pManager.ActionListener) -> Unit): Int? = suspendCancellableCoroutine { cont ->
        op(object : WifiP2pManager.ActionListener {
            override fun onSuccess() { if (cont.isActive) cont.resume(null) }
            override fun onFailure(reason: Int) { if (cont.isActive) cont.resume(reason) }
        })
    }

    private fun randomPassphrase(): String {
        val chars = "abcdefghijkmnpqrstuvwxyzABCDEFGHJKLMNPQRSTUVWXYZ23456789"
        val r = java.security.SecureRandom()
        return String(CharArray(16) { chars[r.nextInt(chars.length)] })
    }
}

private const val TAG = "OffArkWifiSign"

private fun wifiSignPermission(): String =
    if (Build.VERSION.SDK_INT >= 33) Manifest.permission.NEARBY_WIFI_DEVICES else Manifest.permission.ACCESS_FINE_LOCATION

@Composable
actual fun rememberWifiSignPermission(onResult: (Boolean) -> Unit): () -> Unit {
    // The caller's lambda changes with what is typed: always call the latest one, never the first.
    val latest by rememberUpdatedState(onResult)
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { latest(it) }
    return remember(launcher) {
        {
            val p = wifiSignPermission()
            if (ContextCompat.checkSelfPermission(AndroidPlatform.appContext, p) == PackageManager.PERMISSION_GRANTED) latest(true)
            else runCatching { launcher.launch(p) }.onFailure { latest(false) }
        }
    }
}
