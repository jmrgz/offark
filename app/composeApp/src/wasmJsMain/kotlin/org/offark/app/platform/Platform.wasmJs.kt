@file:OptIn(ExperimentalWasmJsInterop::class)

package org.offark.app.platform

import androidx.compose.runtime.Composable
import androidx.compose.runtime.ProvidedValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.text.intl.Locale
import kotlinx.coroutines.await
import org.jetbrains.compose.resources.ExperimentalResourceApi
import org.jetbrains.compose.resources.decodeToImageBitmap
import kotlin.js.Promise

private fun jsNavigatorLanguage(): String = js("(navigator.language || 'en')")
private fun jsLsGet(key: String): String? = js("{ try { return window.localStorage.getItem(key); } catch (e) { return null; } }")
private fun jsLsSet(key: String, value: String): Unit = js("{ try { window.localStorage.setItem(key, value); } catch (e) {} }")
private fun jsLsRemove(key: String): Unit = js("{ try { window.localStorage.removeItem(key); } catch (e) {} }")
private fun jsLsKeys(prefix: String): String =
    js("{ try { return Object.keys(window.localStorage).filter(k => k.startsWith(prefix)).join(String.fromCharCode(10)); } catch (e) { return ''; } }")
private fun jsSetCustomLocale(value: String?): Unit = js("{ window.__customLocale = value; }")
private fun jsReload(): Unit = js("{ window.location.reload(); }")

private fun jsRasterize(svg: String, w: Int, h: Int): Promise<JsAny?> = js(
    """
    new Promise((resolve) => {
      try {
        const url = URL.createObjectURL(new Blob([svg], { type: 'image/svg+xml' }));
        const img = new Image();
        img.onload = () => {
          try {
            const c = document.createElement('canvas'); c.width = w; c.height = h;
            c.getContext('2d').drawImage(img, 0, 0, w, h);
            URL.revokeObjectURL(url);
            c.toBlob((b) => { if (!b) { resolve(null); return; } b.arrayBuffer().then((ab) => resolve(new Int8Array(ab))); }, 'image/png');
          } catch (e) { resolve(null); }
        };
        img.onerror = () => { URL.revokeObjectURL(url); resolve(null); };
        img.src = url;
      } catch (e) { resolve(null); }
    })
    """
)
private fun jsLength(a: JsAny): Int = js("a.length")
private fun jsByteAt(a: JsAny, i: Int): Byte = js("a[i]")

actual fun systemLanguage(): String = jsNavigatorLanguage().substringBefore('-').lowercase()

actual object KeyValueStore {
    private const val NS = "offark."
    actual fun get(key: String): String? = jsLsGet(NS + key)
    actual fun put(key: String, value: String?) {
        if (value == null) jsLsRemove(NS + key) else jsLsSet(NS + key, value)
    }
    actual fun keys(prefix: String): List<String> =
        jsLsKeys(NS + prefix).split('\n').filter { it.isNotEmpty() }.map { it.removePrefix(NS) }
}

@OptIn(ExperimentalResourceApi::class)
actual suspend fun rasterizeSvg(svg: String, widthPx: Int, heightPx: Int): ImageBitmap? {
    val arr = jsRasterize(svg, widthPx, heightPx).await<JsAny?>() ?: return null
    val n = jsLength(arr)
    val bytes = ByteArray(n) { jsByteAt(arr, it) }
    return runCatching { bytes.decodeToImageBitmap() }.getOrNull()
}

@Composable
actual fun PlatformBackHandler(enabled: Boolean, onBack: () -> Unit) {
    // Browser preview: the in-app back arrow is used instead.
}

actual object LocalAppLocale {
    private val LocalAppLocale = staticCompositionLocalOf { Locale.current }
    private var applied: String? = null
    actual val current: String
        @Composable get() = LocalAppLocale.current.toString()

    @Composable
    actual infix fun provides(value: String?): ProvidedValue<*> {
        // Text laid out before a language switch keeps stale font fallback on wasm
        // (emoji turn into boxes), so the browser preview simply reloads; the choice
        // is already persisted in localStorage.
        if (applied != null && applied != value) jsReload()
        applied = value
        jsSetCustomLocale(value?.replace('_', '-'))
        return LocalAppLocale.provides(Locale.current)
    }
}

actual val appVersion: String get() = "0.1.0"

@Composable
actual fun SystemBarsAppearance(darkBackground: Boolean, darkStatusBar: Boolean) {}

@androidx.compose.runtime.Composable
actual fun ResizeForKeyboard() {}
