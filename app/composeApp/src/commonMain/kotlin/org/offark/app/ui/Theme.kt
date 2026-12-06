package org.offark.app.ui

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.jetbrains.compose.resources.Font
import org.offark.app.generated.resources.Res
import org.offark.app.generated.resources.atkinson_bold
import org.offark.app.generated.resources.atkinson_bold_italic
import org.offark.app.generated.resources.atkinson_italic
import org.offark.app.generated.resources.atkinson_regular

/**
 * Brand tokens (brand/tokens.json, concept A "Arca-farol"): deep teal + lantern amber;
 * red is reserved for emergencies. Three modes: light, dark and night (red on black).
 */
enum class AppTheme { LIGHT, DARK, NIGHT }

val LocalAppTheme = staticCompositionLocalOf { AppTheme.LIGHT }

@Immutable
data class BrandColors(
    val emergency: Color,
    val onEmergency: Color,
    val accent: Color,
    val accentText: Color,
    val success: Color,
    val warning: Color,
    val onWarning: Color,
    val logoFlame: Color,
    val logoHull: Color,
)

val LocalBrand = staticCompositionLocalOf {
    BrandColors(
        Color(0xFFC62828), Color.White, Color(0xFFE8A33D), Color(0xFF8A5A00), Color(0xFF2E7D32),
        Color(0xFFF2B705), Color(0xFF14212B), Color(0xFFE8A33D), Color(0xFF0E5A66),
    )
}

private fun scheme(
    dark: Boolean, bg: Long, surface: Long, surface2: Long, border: Long, text: Long, textMuted: Long,
    primary: Long, onPrimary: Long, primaryContainer: Long, accentContainer: Long, onAccentContainer: Long,
    accentText: Long, warning: Long, onWarning: Long, emergency: Long, onEmergency: Long,
): ColorScheme {
    val c = { v: Long -> Color(v) }
    val base = if (dark) darkColorScheme() else lightColorScheme()
    return base.copy(
        primary = c(primary), onPrimary = c(onPrimary),
        primaryContainer = c(primaryContainer), onPrimaryContainer = c(text),
        inversePrimary = c(primary),
        secondary = c(accentText), onSecondary = c(onPrimary),
        secondaryContainer = c(accentContainer), onSecondaryContainer = c(onAccentContainer),
        tertiary = c(accentText), onTertiary = c(onPrimary),
        tertiaryContainer = c(warning), onTertiaryContainer = c(onWarning),
        error = c(emergency), onError = c(onEmergency),
        errorContainer = c(emergency), onErrorContainer = c(onEmergency),
        background = c(bg), onBackground = c(text),
        surface = c(bg), onSurface = c(text),
        surfaceVariant = c(surface2), onSurfaceVariant = c(textMuted),
        surfaceTint = c(primary),
        surfaceBright = c(surface), surfaceDim = c(bg),
        surfaceContainerLowest = c(surface), surfaceContainerLow = c(surface),
        surfaceContainer = c(surface), surfaceContainerHigh = c(surface2), surfaceContainerHighest = c(surface2),
        outline = c(textMuted), outlineVariant = c(border),
        inverseSurface = c(text), inverseOnSurface = c(bg),
        scrim = Color.Black,
    )
}

private val LightScheme = scheme(
    false, bg = 0xFFF7F5F0, surface = 0xFFFFFFFF, surface2 = 0xFFECE8DF, border = 0xFFD5CFC2,
    text = 0xFF14212B, textMuted = 0xFF4A5A63, primary = 0xFF0E5A66, onPrimary = 0xFFFFFFFF,
    primaryContainer = 0xFFD3E8EA, accentContainer = 0xFFFBEBCD, onAccentContainer = 0xFF14212B,
    accentText = 0xFF8A5A00, warning = 0xFFF2B705, onWarning = 0xFF14212B,
    emergency = 0xFFC62828, onEmergency = 0xFFFFFFFF,
)
private val DarkScheme = scheme(
    true, bg = 0xFF0E1518, surface = 0xFF172126, surface2 = 0xFF1F2C32, border = 0xFF2E3E45,
    text = 0xFFEDF2F2, textMuted = 0xFFA7B6BA, primary = 0xFF5CC2CC, onPrimary = 0xFF0E1518,
    primaryContainer = 0xFF143E46, accentContainer = 0xFF1F2C32, onAccentContainer = 0xFFEDF2F2,
    accentText = 0xFFF2B84B, warning = 0xFFF2C14E, onWarning = 0xFF0E1518,
    emergency = 0xFFC9302C, onEmergency = 0xFFFFFFFF,
)
private val NightScheme = scheme(
    true, bg = 0xFF000000, surface = 0xFF140404, surface2 = 0xFF220808, border = 0xFF3A0E0A,
    text = 0xFFFF6B5E, textMuted = 0xFFD9544A, primary = 0xFFFF6B5E, onPrimary = 0xFF000000,
    primaryContainer = 0xFF2E0A08, accentContainer = 0xFF220808, onAccentContainer = 0xFFFF8A70,
    accentText = 0xFFFF8A70, warning = 0xFFFF8A70, onWarning = 0xFF000000,
    emergency = 0xFF6E0A06, onEmergency = 0xFFFFB4AB,
)

private val LightBrand = BrandColors(
    Color(0xFFC62828), Color.White, Color(0xFFE8A33D), Color(0xFF8A5A00), Color(0xFF2E7D32),
    Color(0xFFF2B705), Color(0xFF14212B), Color(0xFFE8A33D), Color(0xFF0E5A66),
)
private val DarkBrand = BrandColors(
    Color(0xFFC9302C), Color.White, Color(0xFFF2B84B), Color(0xFFF2B84B), Color(0xFF5BC27A),
    Color(0xFFF2C14E), Color(0xFF0E1518), Color(0xFFF2B84B), Color(0xFF5CC2CC),
)
private val NightBrand = BrandColors(
    Color(0xFF6E0A06), Color(0xFFFFB4AB), Color(0xFFFF8A70), Color(0xFFFF8A70), Color(0xFFFF6B5E),
    Color(0xFFFF8A70), Color.Black, Color(0xFFFF8A70), Color(0xFFFF6B5E),
)

@Composable
fun atkinsonFamily(): FontFamily = FontFamily(
    Font(Res.font.atkinson_regular, FontWeight.Normal),
    Font(Res.font.atkinson_bold, FontWeight.Bold),
    Font(Res.font.atkinson_italic, FontWeight.Normal, FontStyle.Italic),
    Font(Res.font.atkinson_bold_italic, FontWeight.Bold, FontStyle.Italic),
)

@Composable
fun OffArkTheme(theme: AppTheme, content: @Composable () -> Unit) {
    val ff = atkinsonFamily()
    val base = Typography()
    // Atkinson Hyperlegible is already widely spaced: drop Material's extra tracking.
    fun TextStyle.f() = copy(fontFamily = ff, letterSpacing = 0.sp)
    val typography = Typography(
        displayLarge = base.displayLarge.f(), displayMedium = base.displayMedium.f(), displaySmall = base.displaySmall.f(),
        headlineLarge = base.headlineLarge.f().copy(fontWeight = FontWeight.Bold),
        headlineMedium = base.headlineMedium.f().copy(fontWeight = FontWeight.Bold),
        headlineSmall = base.headlineSmall.f().copy(fontWeight = FontWeight.Bold),
        titleLarge = base.titleLarge.f().copy(fontWeight = FontWeight.Bold),
        titleMedium = base.titleMedium.f().copy(fontSize = 18.sp, fontWeight = FontWeight.Bold),
        titleSmall = base.titleSmall.f().copy(fontWeight = FontWeight.Bold),
        bodyLarge = base.bodyLarge.f().copy(fontSize = 18.sp, lineHeight = 27.sp),
        bodyMedium = base.bodyMedium.f().copy(fontSize = 16.sp, lineHeight = 23.sp),
        bodySmall = base.bodySmall.f().copy(fontSize = 13.sp, lineHeight = 18.sp),
        labelLarge = base.labelLarge.f().copy(fontSize = 15.sp),
        labelMedium = base.labelMedium.f().copy(fontSize = 13.sp),
        labelSmall = base.labelSmall.f(),
    )
    val (colors, brand) = when (theme) {
        AppTheme.LIGHT -> LightScheme to LightBrand
        AppTheme.DARK -> DarkScheme to DarkBrand
        AppTheme.NIGHT -> NightScheme to NightBrand
    }
    CompositionLocalProvider(LocalBrand provides brand, LocalAppTheme provides theme) {
        MaterialTheme(colorScheme = colors, typography = typography, content = content)
    }
}

/** Brand symbol A (lantern-ark): flame + hull, drawn with the current theme's brand colours. */
fun logoSymbol(flame: Color, hull: Color): ImageVector =
    ImageVector.Builder("OffArkLogo", 48.dp, 48.dp, 48f, 48f).apply {
        addPath(addPathNodes("M24 5.5c3 4 7.5 7.4 7.5 12a7.5 7.5 0 0 1-15 0c0-4.6 4.5-8 7.5-12z"), fill = SolidColor(flame))
        addPath(addPathNodes("M5 28h38l-4.4 10.3A4.4 4.4 0 0 1 34.5 41h-21a4.4 4.4 0 0 1-4.1-2.7z"), fill = SolidColor(hull))
    }.build()

/** Material "usb" icon (Apache 2.0), not present in material-icons-core. */
val UsbIcon: ImageVector by lazy {
    ImageVector.Builder("Usb", 24.dp, 24.dp, 24f, 24f).apply {
        addPath(
            pathData = addPathNodes(
                "M15,7v4h1v2h-3V5h2l-3,-4 -3,4h2v8H8v-2.07c0.7,-0.37 1.2,-1.08 1.2,-1.93 0,-1.21 -0.99,-2.2 -2.2,-2.2 " +
                    "-1.21,0 -2.2,0.99 -2.2,2.2 0,0.85 0.5,1.56 1.2,1.93V13c0,1.11 0.89,2 2,2h3v3.05c-0.71,0.37 -1.2,1.1 " +
                    "-1.2,1.95 0,1.22 0.99,2.2 2.2,2.2 1.21,0 2.2,-0.98 2.2,-2.2 0,-0.85 -0.49,-1.58 -1.2,-1.95V15h3c1.11,0 " +
                    "2,-0.89 2,-2v-2h1V7h-4z"
            ),
            fill = SolidColor(Color.Black),
        )
    }.build()
}
