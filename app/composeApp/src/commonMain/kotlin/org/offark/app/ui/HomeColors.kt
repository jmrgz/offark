package org.offark.app.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color
import org.jetbrains.compose.resources.DrawableResource
import org.offark.app.generated.resources.Res
import org.offark.app.generated.resources.*

/**
 * Home v3 (H2) accent palette, derived from the brand (deep teal + lantern amber, brand/palette.md):
 * a few muted, harmonious hues for the tool tiles and the 7 guide blocks. Red stays for SOS/RCP only.
 * Noche roja ignores the hues: everything is red on black.
 *
 * Contrast (WCAG 2.x), checked for every hue: strong on soft ≥ 5.0:1 (light) and ≥ 5.5:1 (dark);
 * body text and muted text on soft ≥ 5.6:1; white on the light strong colour ≥ 5.6:1.
 */
@Immutable
data class Hue(val lightStrong: Color, val lightSoft: Color, val darkStrong: Color, val darkSoft: Color)

/** A [Hue] resolved for the current theme: [strong] for icons and short labels, [soft] for backgrounds. */
@Immutable
data class HueColors(val strong: Color, val soft: Color, val onStrong: Color)

object Hues {
    val terracotta = Hue(Color(0xFFA63D1F), Color(0xFFFBE4DA), Color(0xFFFFA184), Color(0xFF3A1E16))
    val berry = Hue(Color(0xFF9C2A5A), Color(0xFFF8E1EA), Color(0xFFF49AC1), Color(0xFF3A1A28))
    val blue = Hue(Color(0xFF1E5FA8), Color(0xFFDDEBF8), Color(0xFF8CC4FF), Color(0xFF15263A))
    val amber = Hue(Color(0xFF8A5A00), Color(0xFFFBEBCD), Color(0xFFF2B84B), Color(0xFF33270F))
    val violet = Hue(Color(0xFF5B4BA8), Color(0xFFE7E3F7), Color(0xFFB9ABFF), Color(0xFF241F3D))
    val green = Hue(Color(0xFF2E6B30), Color(0xFFE0F0DC), Color(0xFF8FD18A), Color(0xFF1A2E1A))
    val teal = Hue(Color(0xFF0E5A66), Color(0xFFD3E8EA), Color(0xFF5CC2CC), Color(0xFF143E46))
    val slate = Hue(Color(0xFF4A5A63), Color(0xFFE3E8EA), Color(0xFFB5C4C9), Color(0xFF1F2C32))
    /** Emergency tools only (SOS, RCP). */
    val red = Hue(Color(0xFFC62828), Color(0xFFFBE0DE), Color(0xFFFF8A80), Color(0xFF3D1414))
}

@Composable
fun Hue.colors(): HueColors = when (LocalAppTheme.current) {
    AppTheme.LIGHT -> HueColors(lightStrong, lightSoft, Color.White)
    AppTheme.DARK -> HueColors(darkStrong, darkSoft, Color(0xFF0E1518))
    AppTheme.NIGHT -> HueColors(MaterialTheme.colorScheme.primary, MaterialTheme.colorScheme.surfaceContainer, Color.Black)
}

/** Colour of each guide block (data/GuideBlocks.kt). */
fun blockHue(id: String): Hue = when (id) {
    "emergencias" -> Hues.terracotta
    "salud" -> Hues.berry
    "agua_comida" -> Hues.blue
    "refugio" -> Hues.amber
    "comunicar" -> Hues.violet
    "largo_plazo" -> Hues.green
    else -> Hues.teal // prepararse
}

/** Larger line illustration of each guide block (brand/icons/block_*.svg → tools/svg-to-vector.mjs). */
fun blockIllustration(id: String): DrawableResource = when (id) {
    "emergencias" -> Res.drawable.block_emergencias
    "salud" -> Res.drawable.block_salud
    "agua_comida" -> Res.drawable.block_agua_comida
    "refugio" -> Res.drawable.block_refugio
    "comunicar" -> Res.drawable.block_comunicar
    "largo_plazo" -> Res.drawable.block_largo_plazo
    else -> Res.drawable.block_prepararse
}

/** Home header (brand band): teal in light, deep teal in dark, near-black with red text in Noche roja. */
@Immutable
data class HeaderColors(
    val bg: Color, val text: Color, val muted: Color, val accent: Color,
    val field: Color, val fieldText: Color, val fieldBorder: Color,
    val badge: Color, val flame: Color, val hull: Color, val activeButton: Color,
)

@Composable
fun headerColors(): HeaderColors = when (LocalAppTheme.current) {
    // text 7.9:1, slogan 6.0:1, "Ark" amber 4.4:1 (large bold wordmark) on #0E5A66
    AppTheme.LIGHT -> HeaderColors(
        bg = Color(0xFF0E5A66), text = Color.White, muted = Color(0xFFCFE5E8), accent = Color(0xFFF2B84B),
        field = Color.White, fieldText = Color(0xFF4A5A63), fieldBorder = Color.Transparent,
        badge = Color(0xFFF7F5F0), flame = Color(0xFFE8A33D), hull = Color(0xFF0E5A66), activeButton = Color(0x33FFFFFF),
    )
    AppTheme.DARK -> HeaderColors(
        bg = Color(0xFF0B3A42), text = Color(0xFFEDF2F2), muted = Color(0xFFA9CBD0), accent = Color(0xFFF2B84B),
        field = Color(0xFF0E1518), fieldText = Color(0xFFA7B6BA), fieldBorder = Color(0xFF2E3E45),
        badge = Color(0xFF0E1518), flame = Color(0xFFF2B84B), hull = Color(0xFF5CC2CC), activeButton = Color(0x33FFFFFF),
    )
    AppTheme.NIGHT -> HeaderColors(
        bg = Color(0xFF140404), text = Color(0xFFFF6B5E), muted = Color(0xFFD9544A), accent = Color(0xFFFF8A70),
        field = Color.Black, fieldText = Color(0xFFD9544A), fieldBorder = Color(0xFF3A0E0A),
        badge = Color(0xFF220808), flame = Color(0xFFFF8A70), hull = Color(0xFFFF6B5E), activeButton = Color(0xFF2E0A08),
    )
}
