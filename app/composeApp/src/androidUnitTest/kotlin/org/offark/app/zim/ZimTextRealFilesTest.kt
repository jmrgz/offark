package org.offark.app.zim

import java.io.File
import kotlin.test.Test
import kotlin.test.assertIs
import kotlin.test.assertTrue

/**
 * Optional: builds and queries the full-text index of real Kiwix files (not in the repository):
 *   OFFARK_TEST_ZIMS=<a.zim>[;<b.zim>…] ./gradlew :composeApp:testDebugUnitTest --tests '*ZimTextRealFilesTest*'
 * Skipped when the variable is not set. Prints build time, index size and query times (PC, JVM).
 * The index goes to the build folder (never next to the files).
 */
class ZimTextRealFilesTest {
    private val files = System.getenv("OFFARK_TEST_ZIMS").orEmpty().split(File.pathSeparatorChar, ';')
        .filter { it.isNotBlank() }.map(::File).filter { it.isFile }

    @Test
    fun buildAndQuery() {
        if (files.isEmpty()) return println("OFFARK_TEST_ZIMS not set: real ZIM full-text test skipped")
        val out = File("build/zimtext-test").apply { mkdirs() }
        for (f in files) {
            val target = File(out, f.name + ZimTextFormat.SUFFIX)
            // Phone-like memory budget, so that the spill/merge path runs too.
            val r = ZimTextIndexCli.build(f, target, memoryBudget = 48L * 1024 * 1024)
            assertIs<ZimTextBuildResult.Done>(r)
            val queries = listOf(
                "fiebre alta en niños", "cómo tratar una quemadura", "deshidratación diarrea suero", "picadura de serpiente",
                "heart attack symptoms", "how to treat a burn", "dehydration oral rehydration", "snake bite", "diabetes insulina",
            )
            val times = ArrayList<Double>()
            var found = 0
            for (q in queries) {
                val lines = ZimTextIndexCli.query(f, target, q, 5)
                lines.forEach { println(it) }
                Regex("""\((\d+) ms\)""").find(lines.first())?.groupValues?.get(1)?.toDoubleOrNull()?.let { times += it }
                if (lines.size > 1) found++
            }
            times.sort()
            println("  query times: median %.0f ms, max %.0f ms".format(times[times.size / 2], times.last()))
            assertTrue(found >= queries.size / 2, "too few questions found anything")
        }
    }
}
