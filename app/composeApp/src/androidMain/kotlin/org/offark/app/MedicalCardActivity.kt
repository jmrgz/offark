package org.offark.app

import android.app.KeyguardManager
import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import org.offark.app.data.AppSettings
import org.offark.app.data.MedicalCardData
import org.offark.app.data.ThemePref
import org.offark.app.platform.AndroidPlatform
import org.offark.app.platform.LocalAppLocale
import org.offark.app.platform.Speech
import org.offark.app.platform.SystemBarsAppearance
import org.offark.app.ui.AppTheme
import org.offark.app.ui.MedicalCardScreen
import org.offark.app.ui.OffArkTheme

/**
 * Read-only "Ficha médica" (ICE card), opened by the static launcher shortcut (res/xml/shortcuts.xml)
 * or left open before locking the phone. Separate task (own taskAffinity) and no navigation into the
 * rest of the app, so showing it over the lock screen exposes this card only.
 *
 * Over the lock screen ONLY if the user enabled Settings → "Mostrar la ficha sobre la pantalla de
 * bloqueo" (default off): setShowWhenLocked(true), never requestDismissKeyguard. The plans are
 * decrypted on the device (Keystore key without user-authentication binding, as for the rest of the app).
 */
class MedicalCardActivity : ComponentActivity() {
    private var locked by mutableStateOf(false)

    override fun onCreate(savedInstanceState: Bundle?) {
        AndroidPlatform.appContext = applicationContext
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        applyLockScreenPolicy()
        setContent {
            val lang = AppSettings.effectiveLanguage
            CompositionLocalProvider(LocalAppLocale provides lang) {
                val theme = when (AppSettings.theme) {
                    ThemePref.SYSTEM -> if (isSystemInDarkTheme()) AppTheme.DARK else AppTheme.LIGHT
                    ThemePref.LIGHT -> AppTheme.LIGHT
                    ThemePref.DARK -> AppTheme.DARK
                    ThemePref.NIGHT -> AppTheme.NIGHT
                }
                SystemBarsAppearance(darkBackground = theme != AppTheme.LIGHT)
                OffArkTheme(theme) {
                    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                        Box(Modifier.safeDrawingPadding()) { MedicalCardScreen(lang, onOpenGuide = null, locked = locked) }
                    }
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        applyLockScreenPolicy() // the setting may have changed while this card was in the background
        locked = (getSystemService(KEYGUARD_SERVICE) as KeyguardManager).isKeyguardLocked
    }

    override fun onStop() {
        super.onStop()
        Speech.release()
    }

    @Suppress("DEPRECATION")
    private fun applyLockScreenPolicy() {
        val show = MedicalCardData.showOnLockScreen
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
            setShowWhenLocked(show)
        } else if (show) {
            window.addFlags(WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED)
        } else {
            window.clearFlags(WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED)
        }
    }
}
