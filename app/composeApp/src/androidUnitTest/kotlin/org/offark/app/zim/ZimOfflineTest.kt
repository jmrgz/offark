package org.offark.app.zim

import org.offark.app.kit.KitTestSupport
import java.io.File
import kotlin.test.Test
import kotlin.test.assertTrue

/**
 * The ZIM article viewer is the only code outside org.offark.app.kit that uses a WebView. It must
 * stay offline: every request answered locally, network loads blocked, no Safe Browsing (it contacts
 * Google), no JavaScript, and nothing else from the network toolbox.
 */
class ZimOfflineTest {
    private val viewer = File(KitTestSupport.moduleDir, "src/androidMain/kotlin/org/offark/app/zim/ui/ZimViewer.android.kt")

    @Test
    fun viewerAnswersEveryRequestLocally() {
        val code = viewer.readLines().map { it.substringBefore("//") }.joinToString("\n")
        for (must in listOf(
            "blockNetworkLoads = true", "safeBrowsingEnabled = false", "javaScriptEnabled = false",
            "allowFileAccess = false", "allowContentAccess = false",
            "override fun shouldInterceptRequest", "return blocked()", "ZimUrls.bookIdOfHost(u.host) != book.id",
            "override fun shouldOverrideUrlLoading",
        )) assertTrue(must in code, "missing in the viewer: $must")
        val forbidden = Regex(
            """\b(HttpURLConnection|HttpsURLConnection|URLConnection|java\.net\.URL\b|URL\(|openConnection|java\.net\.Socket|\bSocket\(|DatagramSocket|okhttp3|ktor|DownloadManager|openStream\(\)|addJavascriptInterface|loadDataWithBaseURL)"""
        )
        val bad = code.lines().filter { forbidden.containsMatchIn(it) }
        assertTrue(bad.isEmpty(), "network code in the viewer:\n" + bad.joinToString("\n"))
    }

    @Test
    fun theRestOfTheZimPackageHasNoWebOrNetworkCode() {
        val dirs = listOf("commonMain", "androidMain", "wasmJsMain").map { File(KitTestSupport.moduleDir, "src/$it/kotlin/org/offark/app/zim") }
        val net = Regex("""\b(HttpURLConnection|URLConnection|java\.net\.URL\b|URL\(|openConnection|\bSocket\(|okhttp3|ktor|WebView|DownloadManager|openStream\(\))""")
        val bad = dirs.filter { it.isDirectory }.flatMap { d -> d.walkTopDown().filter { it.isFile && it.extension == "kt" && it != viewer }.toList() }
            .flatMap { f -> f.readLines().filter { net.containsMatchIn(it.substringBefore("//")) }.map { "${f.name}: ${it.trim()}" } }
        assertTrue(bad.isEmpty(), bad.joinToString("\n"))
    }
}
