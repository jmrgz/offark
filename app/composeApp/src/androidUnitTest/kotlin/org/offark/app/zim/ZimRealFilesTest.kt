package org.offark.app.zim

import java.io.File
import kotlin.test.Test
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/**
 * Optional check against real Kiwix files (not in the repository; downloads are untrusted data):
 *   OFFARK_TEST_ZIMS=<a.zim>[;<b.zim>…] ./gradlew :composeApp:testDebugUnitTest --tests '*ZimRealFilesTest*'
 * Skipped when the variable is not set. Prints open, title-cache and search times (PC, JVM).
 */
class ZimRealFilesTest {
    private val files = System.getenv("OFFARK_TEST_ZIMS").orEmpty().split(File.pathSeparatorChar, ';')
        .filter { it.isNotBlank() }.map(::File).filter { it.isFile }

    private inline fun <T> timed(label: String, block: () -> T): T {
        val t0 = System.nanoTime()
        val r = block()
        println("  %-34s %8.1f ms".format(label, (System.nanoTime() - t0) / 1e6))
        return r
    }

    @Test
    fun openSearchAndServe() {
        if (files.isEmpty()) return println("OFFARK_TEST_ZIMS not set: real ZIM test skipped")
        for (f in files) {
            println("ZIM ${f.name} (${f.length() / 1_000_000} MB)")
            val z = timed("open (header, MIME list)") { ZimFile.open(ChannelZimSource.of(f), AndroidZimCodecs) }
            try {
                val title = timed("metadata Title+Language") { z.metadata("Title") + " / " + z.metadata("Language") }
                println("  $title, v${z.header.major}.${z.header.minor}, ${z.header.entryCount} entries, ${z.header.clusterCount} clusters")
                val main = assertNotNull(timed("main page") { z.mainEntry() })
                val idx = assertNotNull(timed("title index (v1 listing)") { z.titleIndex() })
                println("  ${idx.count} titles in the index (listing: ${idx.fromListing})")
                val s = ZimTitleSearch(z)
                val queries = listOf("agua", "fiebre", "diabetes", "heart", "camion", "Neumon", "a")
                for (q in queries) {
                    val hits = timed("search '$q' (binary search)") { s.search(q, 10) }
                    println("    -> " + hits.take(4).joinToString { it.title })
                }
                val cache = timed("build normalized title cache") { ZimTitleCache.build(z, idx) }
                if (cache != null) {
                    val bytes = timed("serialize cache") { cache.serialize() }
                    println("  cache: ${cache.count} titles, ${bytes.size / 1024} KB")
                    timed("parse cache") { ZimTitleCache.parse(bytes) }
                    s.cache = cache
                    var hitQueries = 0
                    for (q in queries) {
                        val hits = timed("search '$q' (cache)") { s.search(q, 10) }
                        println("    -> " + hits.take(4).joinToString { it.title })
                        if (hits.isNotEmpty()) hitQueries++
                    }
                    assertTrue(hitQueries >= 3, "too few queries found anything")
                }
                // Serve the main page with the theme CSS and footer, then every same-site resource it uses.
                val id = z.header.uuidHex.take(16)
                val style = ZimPageStyle("body{}", { ZimHtml.footer(listOf("F: $it")) }, "<p>404</p>")
                val page = timed("serve main page") {
                    ZimServer.serve(id, z, ZimUrls.encodePath(ZimUrls.urlPath(z, main)), true, style) as ZimResponse.Content
                }
                val html = page.bytes.decodeToString()
                assertTrue("offark-theme" in html && "offark-attribution" in html)
                val refs = Regex("""(?:src|href)="([^"#:?]+)""").findAll(html).map { it.groupValues[1] }.filter { !it.startsWith("//") }.distinct().take(40).toList()
                val base = ZimUrls.urlPath(z, main).substringBeforeLast('/', "")
                var found = 0
                timed("resolve ${refs.size} links of the main page") {
                    for (r in refs) {
                        val path = java.net.URI("http://h/" + (if (base.isEmpty()) "" else "$base/") ).resolve(r.replace(" ", "%20")).rawPath
                        if (ZimUrls.lookup(z, ZimUrls.decodePath(path.removePrefix("/"))) != null) found++
                    }
                }
                println("  $found of ${refs.size} links of the main page resolve inside the file")
                // Read a spread of articles (cluster decoding cost).
                timed("read 200 articles (spread)") {
                    var n = 0
                    var i = 0
                    while (n < 200 && i < idx.count) {
                        z.resolve(z.entry(idx[i]))?.let { z.content(it); n++ }
                        i += maxOf(1, idx.count / 200)
                    }
                }
            } finally {
                z.close()
            }
        }
    }
}
