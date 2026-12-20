package org.offark.app.data

import java.io.File
import kotlin.test.Test
import kotlin.test.assertTrue

/**
 * Compose resources show a string as written: an Android-style escaped apostrophe (\') would be shown with its
 * backslash («Alert if I don\'t return», found on the phone on 20 Dec 2026). Only Android's res/ needs it.
 */
class ComposeStringsTest {
    @Test
    fun noEscapedApostrophes() {
        var dir: File? = File("").absoluteFile
        var res: File? = null
        while (dir != null && res == null) {
            res = listOf("src/commonMain/composeResources", "composeApp/src/commonMain/composeResources", "app/composeApp/src/commonMain/composeResources")
                .map { File(dir, it) }.firstOrNull { it.isDirectory }
            dir = dir.parentFile
        }
        val root = res ?: error("composeResources not found")
        val bad = root.walkTopDown().filter { it.isFile && it.extension == "xml" }
            .flatMap { f -> f.readLines().mapIndexedNotNull { i, l -> if ("\\'" in l) "${f.parentFile.name}/${f.name}:${i + 1}" else null } }
            .toList()
        assertTrue(bad.isEmpty(), "Escaped apostrophes (write ' as is): $bad")
    }
}
