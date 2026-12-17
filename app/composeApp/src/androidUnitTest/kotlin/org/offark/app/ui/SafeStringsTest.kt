package org.offark.app.ui

import java.io.File
import kotlin.test.Test
import kotlin.test.assertTrue
import org.offark.app.kit.KitTestSupport

/** Compose's getString from code can freeze the app (see SafeStrings.kt): only the safe one is imported. */
class SafeStringsTest {
    @Test fun noCodeUsesComposeGetStringDirectly() {
        val src = File(KitTestSupport.moduleDir, "src")
        val bad = src.walkTopDown()
            .filter { it.isFile && it.extension == "kt" && !it.path.replace('\\', '/').contains("Test/") && it.name != "SafeStrings.kt" }
            .filter { f -> f.readText().contains("import org.jetbrains.compose.resources.getString") }
            .map { it.name }.toList()
        assertTrue(bad.isEmpty(), "Import org.offark.app.ui.getString instead in: $bad")
    }
}
