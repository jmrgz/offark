package org.offark.app.platform

import androidx.compose.runtime.Composable
import androidx.compose.runtime.ProvidedValue
import androidx.compose.ui.graphics.ImageBitmap

/** Two-letter language code of the device/browser, ignoring any in-app override. */
expect fun systemLanguage(): String

/** Tiny persistent key-value store (SharedPreferences on Android, localStorage on web). */
expect object KeyValueStore {
    fun get(key: String): String?
    fun put(key: String, value: String?)
    fun keys(prefix: String): List<String>
}

/**
 * Rasterises an SVG document (already translated) to a bitmap of [widthPx] x [heightPx].
 * Android uses AndroidSVG, the browser uses its native SVG renderer. Returns null on failure.
 */
expect suspend fun rasterizeSvg(svg: String, widthPx: Int, heightPx: Int): ImageBitmap?

/** System back gesture/button handling (no-op where not applicable). */
@Composable
expect fun PlatformBackHandler(enabled: Boolean, onBack: () -> Unit)

/** Forces the locale used by Compose resources (UI strings). */
expect object LocalAppLocale {
    val current: String @Composable get
    @Composable
    infix fun provides(value: String?): ProvidedValue<*>
}

expect val appVersion: String

/**
 * Light/dark status- and navigation-bar icons to match the in-app theme (Android only).
 * [darkStatusBar]: what is behind the status bar, when it differs (Home's teal header).
 */
@Composable
expect fun SystemBarsAppearance(darkBackground: Boolean, darkStatusBar: Boolean = darkBackground)

/**
 * While on screen, the keyboard shrinks the window instead of sliding all of it up (the app's default): for
 * screens with the text field at the bottom (Charlar con la IA), which then pad by the keyboard (imePadding).
 */
@androidx.compose.runtime.Composable
expect fun ResizeForKeyboard()
