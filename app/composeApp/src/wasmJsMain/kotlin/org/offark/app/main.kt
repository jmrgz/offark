package org.offark.app

import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.platform.LocalFontFamilyResolver
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.platform.Font
import androidx.compose.ui.window.ComposeViewport
import org.jetbrains.compose.resources.ExperimentalResourceApi
import org.offark.app.generated.resources.Res

@OptIn(ExperimentalComposeUiApi::class, ExperimentalResourceApi::class)
fun main() {
    ComposeViewport {
        // Register the bundled emoji subset (if the build included it) as a fallback font.
        val resolver = LocalFontFamilyResolver.current
        var fontEpoch by remember { mutableIntStateOf(0) }
        LaunchedEffect(Unit) {
            runCatching {
                val bytes = Res.readBytes("files/fonts/NotoColorEmoji.ttf")
                println("OffArk: emoji font ${bytes.size} bytes")
                resolver.preload(FontFamily(Font("NotoColorEmoji", bytes)))
                println("OffArk: emoji font registered")
                fontEpoch++ // re-create text already laid out without the fallback font
            }.onFailure { println("OffArk: no emoji font (${it.message})") }
            // Noto subsets for the phrase book's non-Latin scripts (see webScriptFonts in build.gradle.kts).
            for (name in listOf("NotoSans", "NotoSansArabic", "NotoSansDevanagari", "NotoSansSC")) {
                runCatching {
                    val bytes = Res.readBytes("files/fonts/script/$name.ttf")
                    resolver.preload(FontFamily(Font(name, bytes)))
                    fontEpoch++
                }.onFailure { println("OffArk: no $name font (${it.message})") }
            }
        }
        key(fontEpoch) { App() }
    }
}
