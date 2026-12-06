package org.offark.app.platform

import android.annotation.SuppressLint
import android.content.Context
import android.content.SharedPreferences
import android.content.res.Resources
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.RectF
import androidx.activity.compose.BackHandler
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ProvidedValue
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import com.caverock.androidsvg.SVG
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.Locale

object AndroidPlatform {
    @SuppressLint("StaticFieldLeak")
    lateinit var appContext: Context
    val prefs: SharedPreferences by lazy { appContext.getSharedPreferences("offark", Context.MODE_PRIVATE) }
}

actual fun systemLanguage(): String =
    Resources.getSystem().configuration.locales.get(0)?.language ?: "en"

actual object KeyValueStore {
    actual fun get(key: String): String? = AndroidPlatform.prefs.getString(key, null)
    actual fun put(key: String, value: String?) {
        AndroidPlatform.prefs.edit().apply { if (value == null) remove(key) else putString(key, value) }.apply()
    }
    actual fun keys(prefix: String): List<String> = AndroidPlatform.prefs.all.keys.filter { it.startsWith(prefix) }
}

actual suspend fun rasterizeSvg(svg: String, widthPx: Int, heightPx: Int): ImageBitmap? =
    withContext(Dispatchers.Default) {
        runCatching {
            val doc = SVG.getFromString(cdataEntities(svg))
            val bmp = Bitmap.createBitmap(widthPx, heightPx, Bitmap.Config.ARGB_8888)
            doc.renderToCanvas(Canvas(bmp), RectF(0f, 0f, widthPx.toFloat(), heightPx.toFloat()))
            bmp.asImageBitmap()
        }.getOrNull()
    }

@Composable
actual fun PlatformBackHandler(enabled: Boolean, onBack: () -> Unit) = BackHandler(enabled, onBack)

actual object LocalAppLocale {
    private var default: Locale? = null
    actual val current: String
        @Composable get() = Locale.getDefault().toString()

    @Suppress("DEPRECATION")
    @Composable
    actual infix fun provides(value: String?): ProvidedValue<*> {
        val configuration = LocalConfiguration.current
        if (default == null) default = Locale.getDefault()
        val new = if (value == null) default!! else Locale.forLanguageTag(value)
        Locale.setDefault(new)
        configuration.setLocale(new)
        val resources = LocalContext.current.resources
        resources.updateConfiguration(configuration, resources.displayMetrics)
        return LocalConfiguration.provides(configuration)
    }
}

actual val appVersion: String
    get() = runCatching {
        AndroidPlatform.appContext.packageManager.getPackageInfo(AndroidPlatform.appContext.packageName, 0).versionName
    }.getOrNull() ?: "?"

/**
 * AndroidSVG drops character entities inside text nodes ("(&lt; 1 year)" renders as "( 1 year)").
 * Rewrite such text nodes as CDATA so the literal characters survive.
 */
private val entityTextRe = Regex(""">([^<>]*&(?:lt|gt|amp|quot|apos|#\d+|#x[0-9a-fA-F]+);[^<>]*)<""")

internal fun cdataEntities(svg: String): String = entityTextRe.replace(svg) { m ->
    val text = m.groupValues[1]
        .replace(Regex("&#x([0-9a-fA-F]+);")) { it.groupValues[1].toInt(16).toChar().toString() }
        .replace(Regex("&#(\\d+);")) { it.groupValues[1].toInt().toChar().toString() }
        .replace("&lt;", "<").replace("&gt;", ">").replace("&quot;", "\"").replace("&apos;", "'").replace("&amp;", "&")
    "><![CDATA[" + text.replace("]]>", "]]]]><![CDATA[>") + "]]><"
}

@Composable
actual fun SystemBarsAppearance(darkBackground: Boolean, darkStatusBar: Boolean) {
    val view = androidx.compose.ui.platform.LocalView.current
    androidx.compose.runtime.SideEffect {
        val window = (view.context as? android.app.Activity)?.window ?: return@SideEffect
        androidx.core.view.WindowCompat.getInsetsController(window, view).apply {
            isAppearanceLightStatusBars = !darkStatusBar
            isAppearanceLightNavigationBars = !darkBackground
        }
    }
}

@Composable
actual fun ResizeForKeyboard() {
    val window = (LocalContext.current as? android.app.Activity)?.window ?: return
    androidx.compose.runtime.DisposableEffect(window) {
        val before = window.attributes.softInputMode
        @Suppress("DEPRECATION")
        window.setSoftInputMode(android.view.WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
        onDispose { window.setSoftInputMode(before) }
    }
}
