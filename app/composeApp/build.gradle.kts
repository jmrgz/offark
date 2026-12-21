import java.util.Properties
import java.net.URI
import org.jetbrains.kotlin.gradle.ExperimentalWasmDsl
import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.kotlinMultiplatform)
    alias(libs.plugins.androidApplication)
    alias(libs.plugins.composeMultiplatform)
    alias(libs.plugins.composeCompiler)
    alias(libs.plugins.kotlinSerialization)
}

kotlin {
    androidTarget {
        compilerOptions { jvmTarget.set(JvmTarget.JVM_17) }
    }

    @OptIn(ExperimentalWasmDsl::class)
    wasmJs {
        outputModuleName.set("offark")
        browser {
            commonWebpackConfig { outputFileName = "offark.js" }
        }
        binaries.executable()
    }

    compilerOptions { freeCompilerArgs.add("-Xexpect-actual-classes") }

    sourceSets {
        commonMain.dependencies {
            implementation(libs.compose.runtime)
            implementation(libs.compose.foundation)
            implementation(libs.compose.ui)
            implementation(libs.compose.material3)
            implementation(libs.compose.material.icons.core)
            implementation(libs.compose.components.resources)
            implementation(libs.kotlinx.serialization.json)
            implementation(libs.kotlinx.coroutines.core)
        }
        commonTest.dependencies {
            implementation(kotlin("test"))
        }
        androidMain.dependencies {
            implementation(libs.androidx.activity.compose)
            implementation(libs.androidsvg)
            // Messages (docs/DISENO_COMUNICACION.md): X25519/Ed25519 (MIT) and QR decoding from photos (Apache-2.0)
            implementation(libs.bouncycastle.prov)
            implementation(libs.zxing.core)
            // Offline map (F1): MapLibre Native, OpenGL ES build (BSD-2-Clause; the default build needs Vulkan,
            // which many older/cheap phones lack). PMTiles from the app's files, no network.
            implementation(libs.maplibre.android.get().toString()) {
                // No network code at all: OkHttp is MapLibre's HTTP client, replaced in the app by a module
                // that fails every request (maps/MapPlatform.android.kt, OfflineModuleProvider).
                exclude(group = "com.squareup.okhttp3")
                exclude(group = "com.squareup.okio")
            }
            // ZIM libraries (org.offark.app.zim, own reader written from the openZIM spec): cluster decoders.
            // zstd-jni (BSD-2-Clause, Android .aar with native code) for current files, xz-java (0BSD, pure
            // Java) for files from before ~2021.
            implementation(libs.zstd.jni.get().toString() + "@aar")
            implementation(libs.xz)
        }
        androidUnitTest.dependencies {
            // Same zstd-jni as a plain jar: it carries the desktop native libraries the JVM tests need.
            implementation(libs.zstd.jni)
            // PC kit builder (src/pcBuilder, builder/preparar-kit): APK signer and package checks on the JVM.
            implementation(libs.apksig)
            // Virtual time for the mesh engine tests (MeshEngineTest, SessionTest): no real sleeps, no flakiness.
            implementation(libs.kotlinx.coroutines.test)
        }
        // "Preparar el pendrive desde el PC" (builder/preparar-kit.cmd|sh): the kit engine of the phone
        // (org.offark.app.kit, pure JVM code) driven from a console program. Compiled with the unit tests,
        // the project's JVM compilation of the Android code (like zimTextIndex), never part of the APK.
        named("androidUnitTest") { kotlin.srcDir("src/pcBuilder/kotlin") }
    }
}

// Mesh test build (docs/PRUEBA_MESH.md): offark-mesh-prueba.apk, see the meshTestApk task below.
val meshTestBuild = providers.gradleProperty("offark.meshTest").orNull == "true"

android {
    namespace = "org.offark.app"
    compileSdk = libs.versions.android.compileSdk.get().toInt()
    buildFeatures { buildConfig = true }

    defaultConfig {
        applicationId = "org.offark.app"
        minSdk = libs.versions.android.minSdk.get().toInt()
        targetSdk = libs.versions.android.targetSdk.get().toInt()
        versionCode = 9
        versionName = "0.1.7" + if (meshTestBuild) "-mesh-prueba" else ""
        // Test build: "Modo prueba de la mesh" starts switched on (Settings; off by default otherwise).
        buildConfigField("boolean", "MESH_TEST", meshTestBuild.toString())
        // MapLibre ships native code for 4 ABIs (~10-13 MB each, uncompressed). Phones: ARM 64 and 32 bit.
        // x86_64 only for the emulator: debug builds, or -Poffark.x86=true for a release test build.
        ndk {
            abiFilters += listOf("arm64-v8a", "armeabi-v7a")
            if (providers.gradleProperty("offark.x86").orNull == "true") abiFilters += "x86_64"
        }
    }
    // Google Play delivers the app as ONE apk (no ABI, density or language splits): OffArk copies its own
    // installed apk to the packs and shares it phone to phone without internet, and a split install's base
    // apk alone lacks the native engine (AI, translator) and would crash on the other phone. Cheap: native
    // libraries exist only for arm64 and the other resources are small.
    bundle {
        abi { enableSplit = false }
        density { enableSplit = false }
        language { enableSplit = false }
    }
    packaging {
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
            // Bouncy Castle ships data files (post-quantum tables, X.509 messages) that messages never use
            excludes += "org/bouncycastle/**"
        }
        // Compress native libraries inside the APK (MapLibre): the APK is copied from the USB drive and
        // shared phone to phone, so its file size matters more than install-time extraction.
        jniLibs { useLegacyPackaging = true }
    }
    // The bundled world map is read in place by byte ranges: keep it uncompressed in the APK
    // (its tiles are already gzip-compressed, so this costs nothing).
    androidResources { noCompress += "pmtiles" }
    // Release signing key: OUTSIDE the repo, in ~/.offark/signing.properties (storeFile, storePassword,
    // keyAlias, keyPassword) or the file named by -Poffark.signing=PATH. Never commit a key or its passwords.
    val signingFile = (providers.gradleProperty("offark.signing").orNull?.let(::File)
        ?: File(System.getProperty("user.home"), ".offark/signing.properties")).takeIf { it.isFile }
    signingConfigs {
        if (signingFile != null) create("release") {
            val p = Properties().apply { signingFile.inputStream().use { load(it) } }
            storeFile = File(p.getProperty("storeFile"))
            storePassword = p.getProperty("storePassword")
            keyAlias = p.getProperty("keyAlias")
            keyPassword = p.getProperty("keyPassword")
        }
    }
    buildTypes {
        getByName("debug") {
            ndk { abiFilters += "x86_64" }
        }
        getByName("release") {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            // The mesh test APK is passed around by hand among family phones: sign it with the local debug key
            // so it installs. Never use such a build as a real release (it cannot be updated by a signed one).
            // -Poffark.releaseTest=true: the optimized (R8) build signed with the debug key, only to try it on
            // the test phone before the real key exists. Same rule as the mesh test build: never published.
            val releaseTest = providers.gradleProperty("offark.releaseTest").orNull == "true"
            signingConfig = when {
                meshTestBuild || releaseTest -> signingConfigs.getByName("debug")
                signingFile != null -> signingConfigs.getByName("release")
                else -> null
            }
        }
    }
    sourceSets {
        // The local AI engine (F19, llama.cpp ~5 MB compressed, arm64-v8a only; built by native/llama-android/build.sh)
        // is in every build. On 32-bit phones it is missing and LocalLlm.supported is false.
        getByName("main").jniLibs.srcDir("src/androidMain/jniLibs")
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

// ---------------------------------------------------------------------------
// Mesh test APK (docs/PRUEBA_MESH.md, "versión fácil"):
//   ./gradlew :composeApp:meshTestApk -Poffark.meshTest=true            (phones: ARM)
//   ./gradlew :composeApp:meshTestApk -Poffark.meshTest=true -Poffark.x86=true   (+ emulators)
// -> composeApp/build/outputs/mesh-prueba/offark-mesh-prueba.apk, version "0.1.0-mesh-prueba"
// (visible in Settings, in Diagnóstico mesh and in the report), signed with the debug key.
// ---------------------------------------------------------------------------
val meshTestApk by tasks.registering(Copy::class) {
    group = "offark"
    description = "Builds offark-mesh-prueba.apk (run with -Poffark.meshTest=true)"
    dependsOn("assembleRelease")
    val enabled = meshTestBuild
    doFirst { if (!enabled) throw GradleException("Run with -Poffark.meshTest=true (see docs/PRUEBA_MESH.md)") }
    from(layout.buildDirectory.dir("outputs/apk/release")) {
        include("*.apk")
        exclude("*unsigned*")
        rename { "offark-mesh-prueba.apk" }
    }
    into(layout.buildDirectory.dir("outputs/mesh-prueba"))
}

// ---------------------------------------------------------------------------
// Browser preview only: Compose/wasm cannot use system emoji fonts, so the web build
// bundles Noto Color Emoji (OFL-1.1), SUBSET to the characters the app actually uses
// (the full 10 MB font freezes the browser). Needs Python + fontTools
// (`pip install fonttools`); without them, or offline, the web build still works and
// emoji show as boxes. Never part of the Android app; nothing is committed.
// ---------------------------------------------------------------------------
val webExtraResDir = layout.buildDirectory.dir("webExtraResources")
val emojiCacheDir = layout.buildDirectory.dir("emojiCache")
val webEmojiFont by tasks.registering {
    group = "offark"
    description = "Builds a subset of Noto Color Emoji for the browser preview"
    val scanDirs = listOf(File(repoRoot, "content"), File(repoRoot, "i18n"), file("src/commonMain/kotlin")) +
        (file("src/commonMain/composeResources").listFiles { f -> f.name.startsWith("values") }?.toList() ?: emptyList())
    scanDirs.filter { it.exists() }.forEach { inputs.dir(it) }
    outputs.dir(webExtraResDir)
    doLast {
        val out = webExtraResDir.get().file("files/fonts/NotoColorEmoji.ttf").asFile
        out.parentFile.mkdirs()
        out.delete()
        val full = emojiCacheDir.get().file("NotoColorEmoji-full.ttf").asFile
        if (!full.exists() || full.length() == 0L) {
            full.parentFile.mkdirs()
            runCatching {
                URI("https://raw.githubusercontent.com/googlefonts/noto-emoji/main/2D/fonts/NotoColorEmoji.ttf")
                    .toURL().openStream().use { input -> full.outputStream().use { o -> input.copyTo(o) } }
            }.onFailure { full.delete(); logger.warn("OffArk: emoji font download failed (${it.message}); web emoji will show as boxes") }
        }
        if (!full.exists()) return@doLast
        // Every non-ASCII symbol (>= U+2000) used by guides, categories, UI strings and code
        val cps = sortedSetOf(0x200D, 0xFE0F, 0x20E3)
        scanDirs.filter { it.exists() }.forEach { dir ->
            dir.walkTopDown().filter { it.isFile && it.extension in setOf("md", "yaml", "yml", "xml", "kt", "svg") }.forEach { f ->
                f.readText().codePoints().forEach { cp -> if (cp >= 0x2000) cps += cp }
            }
        }
        val cpFile = emojiCacheDir.get().file("codepoints.txt").asFile
        cpFile.writeText(cps.joinToString(System.lineSeparator()) { "U+" + it.toString(16) })
        val python = if (System.getProperty("os.name").lowercase().contains("windows")) "python" else "python3"
        val ok = runCatching {
            val p = ProcessBuilder(python, "-m", "fontTools.subset", full.absolutePath,
                "--unicodes-file=" + cpFile.absolutePath, "--output-file=" + out.absolutePath,
                "--layout-features=*", "--no-hinting")
                .redirectErrorStream(true).start()
            val log = p.inputStream.bufferedReader().readText()
            (p.waitFor() == 0).also { if (!it) logger.warn("OffArk: fontTools subset failed: " + log.take(500)) }
        }.getOrElse { logger.warn("OffArk: Python/fontTools not available (${it.message}); web emoji will show as boxes"); false }
        if (ok) logger.lifecycle("OffArk: web emoji font subset ${cps.size} code points, ${out.length() / 1024} KB")
        else out.delete()
    }
}

// Browser preview only, like the emoji font: Skia/wasm has no system fonts, so the "Frases de
// emergencia" tool would show boxes for Cyrillic, Arabic, Devanagari and Chinese. Downloads Noto Sans
// (OFL-1.1) once and subsets each to the characters of data/frases-emergencia.json and data/pictogramas.json. Android never
// gets these: it already ships Noto for every script (checked on API 36: NotoNaskhArabic,
// NotoSansDevanagari, NotoSansCJK, Roboto/Noto Cyrillic).
val webScriptFonts by tasks.registering {
    group = "offark"
    description = "Builds small Noto subsets (Cyrillic, Arabic, Devanagari, SC) for the browser preview"
    val phrases = File(repoRoot, "data/frases-emergencia.json")
    val pictos = File(repoRoot, "data/pictogramas.json") // pictogram words, same 12 languages (F24)
    if (phrases.exists()) inputs.file(phrases)
    if (pictos.exists()) inputs.file(pictos)
    outputs.dir(webExtraResDir.map { it.dir("files/fonts/script") })
    doLast {
        val outDir = webExtraResDir.get().dir("files/fonts/script").asFile
        outDir.mkdirs()
        if (!phrases.exists()) return@doLast
        val chars = sortedSetOf<Int>()
        (phrases.readText() + (if (pictos.exists()) pictos.readText() else "")).codePoints()
            .forEach { cp -> if (cp >= 0x0370 && cp !in 0x2000..0x2BFF) chars += cp }
        (0x20..0x7E).forEach { chars += it }
        val textFile = emojiCacheDir.get().file("script-chars.txt").asFile
        textFile.parentFile.mkdirs()
        textFile.writeText(buildString { chars.forEach { appendCodePoint(it) } }, Charsets.UTF_8)
        val base = "https://github.com/google/fonts/raw/main/ofl/"
        val fonts = mapOf(
            "NotoSans" to "notosans/NotoSans%5Bwdth,wght%5D.ttf",
            "NotoSansArabic" to "notosansarabic/NotoSansArabic%5Bwdth,wght%5D.ttf",
            "NotoSansDevanagari" to "notosansdevanagari/NotoSansDevanagari%5Bwdth,wght%5D.ttf",
            "NotoSansSC" to "notosanssc/NotoSansSC%5Bwght%5D.ttf",
        )
        val python = if (System.getProperty("os.name").lowercase().contains("windows")) "python" else "python3"
        for ((name, rel) in fonts) {
            val full = emojiCacheDir.get().file("$name-full.ttf").asFile
            if (!full.exists() || full.length() == 0L) runCatching {
                URI(base + rel).toURL().openStream().use { input -> full.outputStream().use { o -> input.copyTo(o) } }
            }.onFailure { full.delete(); logger.warn("OffArk: $name download failed (${it.message}); web phrases may show boxes") }
            if (!full.exists()) continue
            val out = File(outDir, "$name.ttf")
            val ok = runCatching {
                // Static default instance (no variation tables) keeps the files small.
                val p = ProcessBuilder(python, "-m", "fontTools.subset", full.absolutePath,
                    "--text-file=" + textFile.absolutePath, "--output-file=" + out.absolutePath,
                    "--layout-features=*", "--no-hinting", "--drop-tables+=STAT,fvar,gvar,avar,HVAR,MVAR")
                    .redirectErrorStream(true).start()
                val log = p.inputStream.bufferedReader().readText()
                (p.waitFor() == 0).also { if (!it) logger.warn("OffArk: subset $name failed: " + log.take(400)) }
            }.getOrElse { logger.warn("OffArk: Python/fontTools not available (${it.message})"); false }
            if (ok) logger.lifecycle("OffArk: web font $name subset ${out.length() / 1024} KB") else out.delete()
        }
    }
}
webEmojiFont.configure { dependsOn(webScriptFonts) }

compose.resources {
    packageOfResClass = "org.offark.app.generated.resources"
    publicResClass = false
    customDirectory(
        sourceSetName = "wasmJsMain",
        directoryProvider = webEmojiFont.map { webExtraResDir.get() },
    )
}

// ---------------------------------------------------------------------------
// Content pipeline: ../../content + ../../i18n  ->  composeResources/files/content
// Runs tools/build-content.mjs (Node >= 18). Can also be run by hand:
//   node ../tools/build-content.mjs
// ---------------------------------------------------------------------------
val repoRoot = rootProject.projectDir.parentFile
val generatedContentDir = layout.projectDirectory.dir("src/commonMain/composeResources/files/content")

val buildContent by tasks.registering(Exec::class) {
    group = "offark"
    description = "Builds guide content (Markdown, SVG, index.json) into compose resources"
    val script = File(repoRoot, "tools/build-content.mjs")
    inputs.file(script)
    inputs.dir(File(repoRoot, "content"))
    inputs.dir(File(repoRoot, "i18n"))
    File(repoRoot, "data").let { if (it.exists()) inputs.dir(it) }
    // Guides' `usb:` references are checked against the catalogue (the build fails on removed libraries)
    inputs.file(File(repoRoot, "catalog/manifest.yaml"))
    inputs.file(File(repoRoot, "tools/lib/mini-yaml.mjs"))
    outputs.dir(generatedContentDir)
    workingDir = repoRoot
    val node = if (System.getProperty("os.name").lowercase().contains("windows")) "node.exe" else "node"
    commandLine(node, script.absolutePath, "--out", generatedContentDir.asFile.absolutePath)
}

// "Preparar Mi kit" (org.offark.app.kit): ../../catalog/manifest.yaml -> composeResources/files/kit/catalog.json.
// The YAML stays the single source of truth (the PC builder reads it too). Can also be run by hand:
//   node ../tools/build-catalog.mjs
val generatedKitDir = layout.projectDirectory.dir("src/commonMain/composeResources/files/kit")
val buildCatalog by tasks.registering(Exec::class) {
    group = "offark"
    description = "Converts catalog/manifest.yaml to JSON for the kit engine"
    val script = File(repoRoot, "tools/build-catalog.mjs")
    inputs.file(script)
    inputs.file(File(repoRoot, "catalog/manifest.yaml"))
    inputs.file(File(repoRoot, "tools/lib/mini-yaml.mjs"))
    outputs.dir(generatedKitDir)
    workingDir = repoRoot
    val node = if (System.getProperty("os.name").lowercase().contains("windows")) "node.exe" else "node"
    commandLine(node, script.absolutePath, "--out", generatedKitDir.asFile.absolutePath)
}
buildContent.configure { dependsOn(buildCatalog) }

tasks.configureEach {
    if (name != "buildContent" && name != "buildCatalog" && (name.contains("ComposeResources") || name.startsWith("generateResourceAccessors") ||
            name.startsWith("convertXmlValueResources") || name.startsWith("copyNonXmlValueResources") ||
            name.startsWith("prepareComposeResources") || name.startsWith("generateComposeResClass"))
    ) {
        dependsOn(buildContent)
    }
}

// ---------------------------------------------------------------------------
// PC builder of the full-text index of a ZIM library (F44 phase C, org.offark.app.zim.ZimTextIndexCli):
// the same Kotlin code as the phone, on the JVM. Absolute paths:
//   ./gradlew :composeApp:zimTextIndex --args="build C:/libros/wikipedia_es_medicine.zim"
//   ./gradlew :composeApp:zimTextIndex --args="query C:/libros/wikipedia_es_medicine.zim 'fiebre alta'"
// -> <file.zim>.offark-idx next to the ZIM; copy it beside the library in OffArk/zim/ on Mi kit.
// ---------------------------------------------------------------------------
val zimTextIndex by tasks.registering(JavaExec::class) {
    group = "offark"
    description = "Builds or queries the full-text index of a ZIM file (see ZimTextIndexCli)"
    val unitTest = tasks.named<Test>("testDebugUnitTest")
    dependsOn("compileDebugUnitTestKotlinAndroid")
    classpath = files(unitTest.map { it.classpath })
    mainClass.set("org.offark.app.zim.ZimTextIndexCli")
    maxHeapSize = "2g"
}

// ---------------------------------------------------------------------------
// Writer of our own ZIM libraries (Biblioteca del campo, org.offark.app.zim.pc.PcZimWriterCli), written from
// the openZIM specification (no libzim). The spec JSON is made by tools/campo:
//   ./gradlew :composeApp:zimWrite --args="C:/ruta/spec.json"
// ---------------------------------------------------------------------------
val zimWrite by tasks.registering(JavaExec::class) {
    group = "offark"
    description = "Writes a ZIM file from a JSON spec (see PcZimWriterCli)"
    val unitTest = tasks.named<Test>("testDebugUnitTest")
    dependsOn("compileDebugUnitTestKotlinAndroid")
    classpath = files(unitTest.map { it.classpath })
    mainClass.set("org.offark.app.zim.pc.PcZimWriterCli")
    maxHeapSize = "1g"
}

// ---------------------------------------------------------------------------
// "Preparar el pendrive desde el PC" (F4/F37, builder/README.md): the phone's kit engine
// (org.offark.app.kit: plan, sources, mirrors, Range resume, SHA-256 and APK signer checks,
// manifest, PMTiles extracts) plus the ZIM full-text index builder, run on the JVM by
// org.offark.app.kit.pc.PcKitCli (src/pcBuilder). Normal use is builder/preparar-kit.cmd|sh,
// which builds and runs the self-contained jar:
//   ./gradlew :composeApp:kitPcJar   -> composeApp/build/kitpc/offark-kit-pc.jar (java -jar …, Java 17+)
//   ./gradlew :composeApp:kitPc --args="--help"   (same program through Gradle, for development)
// ---------------------------------------------------------------------------
val kitPc by tasks.registering(JavaExec::class) {
    group = "offark"
    description = "Prepares Mi kit (OffArk folder of a USB drive) from the PC, see builder/README.md"
    val unitTest = tasks.named<Test>("testDebugUnitTest")
    dependsOn("compileDebugUnitTestKotlinAndroid")
    classpath = files(unitTest.map { it.classpath })
    mainClass.set("org.offark.app.kit.pc.PcKitCli")
    standardInput = System.`in`
    maxHeapSize = "2g"
    systemProperty("offark.repo", repoRoot.absolutePath)
}

val kitPcJar by tasks.registering(Jar::class) {
    group = "offark"
    description = "Builds offark-kit-pc.jar, the self-contained PC kit builder (java -jar, Java 17+)"
    val unitTest = tasks.named<Test>("testDebugUnitTest")
    dependsOn("compileDebugUnitTestKotlinAndroid", buildCatalog)
    archiveFileName.set("offark-kit-pc.jar")
    destinationDirectory.set(layout.buildDirectory.dir("kitpc"))
    duplicatesStrategy = DuplicatesStrategy.EXCLUDE
    // Only what the PC program needs: the app's compiled classes (the kit, ZIM and manifest code; the rest
    // is never loaded), Kotlin, coroutines, serialization, the ZIM decoders and apksig. No Android jar.
    val libs = Regex("""^(kotlin-stdlib|kotlinx-coroutines-core-jvm|kotlinx-serialization-(core|json)-jvm|zstd-jni|xz|apksig|annotations)-[0-9].*\.jar$""")
    fun isTestDir(f: File) = f.invariantSeparatorsPath.contains("UnitTest")
    // The app's classes (main compilation) and the libraries above
    from(unitTest.map { t ->
        t.classpath.files.filter { f ->
            if (f.isDirectory) !isTestDir(f)
            else libs.matches(f.name) || (f.name == "classes.jar" && f.invariantSeparatorsPath.contains("/runtime_app_classes_jar/debug/"))
        }
            .map { f -> if (f.isDirectory) f else zipTree(f) }
    }) {
        exclude("META-INF/*.SF", "META-INF/*.DSA", "META-INF/*.RSA", "META-INF/*.EC", "META-INF/versions/**/module-info.class", "module-info.class")
        exclude("composeResources/**", "files/**")
    }
    // The PC program, compiled with the unit tests (src/pcBuilder): only its own package, no tests.
    from(unitTest.map { t -> t.classpath.files.filter { f -> f.isDirectory && isTestDir(f) } }) {
        include("org/offark/app/kit/pc/**")
    }
    from(generatedKitDir) { include("catalog.json"); into("offark-pc") }
    from(layout.projectDirectory.file("src/commonMain/composeResources/files/maps/places.json")) { into("offark-pc") }
    manifest { attributes("Main-Class" to "org.offark.app.kit.pc.PcKitCli", "Implementation-Title" to "OffArk kit builder (PC)") }
}

// ---------------------------------------------------------------------------
// Ready-to-use download of the PC kit builder for people with nothing installed (owner decision,
// 18 nov 2026): a zip per OS with its own trimmed Java runtime (jlink), the jar and a double-click
// launcher. Built on the OS it is for (jlink takes that OS's JDK modules): locally, or by
// .github/workflows/kit-pc.yml on a version tag. JDK 17+ with jmods: -Poffark.jdk=<path>, else
// JAVA_HOME, else the JDK running Gradle.
//   ./gradlew :composeApp:kitPcDist   -> composeApp/build/kitpc/OffArk-preparar-kit-<os>-<arch>.zip
// ---------------------------------------------------------------------------
val kitPcOsName = System.getProperty("os.name").lowercase().let { when { "win" in it -> "windows"; "mac" in it -> "macos"; else -> "linux" } }
val kitPcArch = System.getProperty("os.arch").lowercase().let { if (it == "aarch64" || it == "arm64") "arm64" else "x64" }
val kitPcImageDir = layout.buildDirectory.dir("kitpc/image/OffArk-preparar-kit")

val kitPcRuntime by tasks.registering(Exec::class) {
    group = "offark"
    description = "Trimmed Java runtime (jlink) for the PC kit builder zip"
    val jdk = File(providers.gradleProperty("offark.jdk").orNull ?: System.getenv("JAVA_HOME")?.takeIf { it.isNotBlank() } ?: System.getProperty("java.home"))
    val out = layout.buildDirectory.dir("kitpc/runtime").get().asFile
    outputs.dir(out)
    inputs.property("jdk", jdk.absolutePath)
    doFirst {
        if (!File(jdk, "jmods").isDirectory) throw GradleException("$jdk has no jmods/: use a full JDK 17+ (-Poffark.jdk=<path> or JAVA_HOME)")
        out.deleteRecursively()
    }
    executable = File(jdk, "bin/jlink" + if (kitPcOsName == "windows") ".exe" else "").absolutePath
    // java.base + what the kit code, apksig and coroutines use (jdeps), TLS with EC keys, console code pages
    // and Spanish number formats. No GUI, no compiler.
    args("--add-modules", "java.base,jdk.unsupported,jdk.crypto.ec,jdk.charsets,jdk.localedata",
        "--include-locales=en,es", "--strip-debug", "--no-header-files", "--no-man-pages", "--compress=2",
        "--output", out.absolutePath)
}

val kitPcImage by tasks.registering(Sync::class) {
    group = "offark"
    description = "Folder of the PC kit builder zip: runtime/, lib/offark-kit-pc.jar, launchers, LEEME"
    dependsOn(kitPcJar, kitPcRuntime)
    into(kitPcImageDir)
    from(layout.buildDirectory.dir("kitpc/runtime")) { into("runtime") }
    from(kitPcJar) { into("lib") }
    from(File(repoRoot, "builder/zip")) {
        include(if (kitPcOsName == "windows") "Preparar kit.cmd" else if (kitPcOsName == "macos") "Preparar kit.command" else "preparar-kit.sh")
        include("LEEME.txt")
    }
    from(File(repoRoot, "LICENSE")) { rename { "LICENSE.txt" } }
    // Third-party notices (BSD licences of zstd-jni/zstd ask for them in binary copies; the runtime's own are in runtime/legal)
    from(File(repoRoot, "NOTICE")) { rename { "NOTICE.txt" } }
    // Full texts of the licences of what the zip bundles (the same files the app shows in Ajustes > Licencias)
    from(layout.projectDirectory.dir("src/commonMain/composeResources/files/licenses")) {
        include("Apache-2.0.txt", "BSD-2-Clause.txt", "BSD-3-Clause.txt", "0BSD.txt")
        into("licenses")
    }
}

val kitPcDist by tasks.registering(Zip::class) {
    group = "offark"
    description = "Zip of the PC kit builder with its own Java: unzip and double-click (see builder/README.md)"
    dependsOn(kitPcImage)
    archiveFileName.set("OffArk-preparar-kit-$kitPcOsName-$kitPcArch.zip")
    destinationDirectory.set(layout.buildDirectory.dir("kitpc"))
    from(kitPcImageDir.map { it.asFile.parentFile }) {
        // Launchers and the runtime's programs must stay executable on macOS and Linux.
        eachFile {
            val p = relativePath.pathString
            if (p.endsWith(".sh") || p.endsWith(".command") || p.contains("/runtime/bin/") || p.endsWith("/runtime/lib/jspawnhelper"))
                permissions { unix("rwxr-xr-x") }
        }
    }
}
