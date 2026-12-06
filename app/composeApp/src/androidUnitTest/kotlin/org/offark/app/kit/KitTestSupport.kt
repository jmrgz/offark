package org.offark.app.kit

import java.io.File

/** Shared helpers for the kit engine tests (JVM). */
object KitTestSupport {
    fun fixture(name: String): String =
        KitTestSupport::class.java.classLoader!!.getResource("kit/$name")!!.readText()

    /** composeApp/ (the unit tests run there). */
    val moduleDir: File get() = File("").absoluteFile.let { if (File(it, "src/commonMain").isDirectory) it else File(it, "composeApp") }

    val repoRoot: File get() = moduleDir.parentFile.parentFile

    /** The catalogue generated from catalog/manifest.yaml by tools/build-catalog.mjs (Gradle task buildCatalog). */
    val catalog: KitCatalog by lazy {
        val f = File(moduleDir, "src/commonMain/composeResources/files/kit/catalog.json")
        check(f.isFile) { "missing $f: run ./gradlew :composeApp:buildCatalog" }
        KitCatalog.parse(f.readText())
    }

    fun node(): String? {
        val exe = if (System.getProperty("os.name").lowercase().contains("windows")) "node.exe" else "node"
        return runCatching {
            val p = ProcessBuilder(exe, "--version").redirectErrorStream(true).start()
            p.inputStream.readBytes(); if (p.waitFor() == 0) exe else null
        }.getOrNull()
    }

    /** go-pmtiles CLI from PMTILES=<path>, or null (those checks are skipped). */
    fun pmtilesCli(): String? = System.getenv("PMTILES")?.takeIf { File(it).canExecute() }

    fun run(vararg cmd: String, dir: File? = null): Pair<Int, String> {
        val p = ProcessBuilder(*cmd).redirectErrorStream(true).apply { if (dir != null) directory(dir) }.start()
        val out = p.inputStream.bufferedReader().readText()
        return p.waitFor() to out
    }
}
