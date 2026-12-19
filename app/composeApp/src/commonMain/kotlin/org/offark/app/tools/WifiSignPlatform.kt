package org.offark.app.tools

import androidx.compose.runtime.Composable

/** F71: puts a Wi-Fi network named like the notice in the air ([org.offark.app.tools.algo.WifiSign]). Android 10+ only. */
expect object WifiSignOut {
    /** False on the web and on phones older than Android 10 or without Wi-Fi Direct. */
    val supported: Boolean
    /** Starts showing [name] (already a valid `DIRECT-` name); replaces the one shown before. */
    suspend fun start(name: String): WifiSignResult
    fun stop()
}

enum class WifiSignResult { OK, WIFI_OFF, BUSY, NO_PERMISSION, FAILED }

/** Asks for the permission Wi-Fi Direct needs (nearby devices on 13+, location before). */
@Composable
expect fun rememberWifiSignPermission(onResult: (Boolean) -> Unit): () -> Unit
