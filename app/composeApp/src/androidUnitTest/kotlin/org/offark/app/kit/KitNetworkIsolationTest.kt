package org.offark.app.kit

import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * INTERNET is declared only for "Preparar Mi kit" (docs/ARQUITECTURA.md, 18 nov 2026). This guards
 * that no other code of the app opens connections: network APIs may appear only in org.offark.app.kit,
 * and MapLibre's HTTP module must stay replaced by the one that never connects.
 */
class KitNetworkIsolationTest {
    private val network = Regex(
        """\b(HttpURLConnection|HttpsURLConnection|URLConnection|java\.net\.URL\b|URL\(|openConnection|java\.net\.Socket|\bSocket\(|DatagramSocket|okhttp3|ktor|WebView|DownloadManager|openStream\(\))"""
    )

    @Test
    fun onlyTheKitPackageUsesTheNetwork() {
        val src = File(KitTestSupport.moduleDir, "src")
        val offenders = src.listFiles()!!.filter { it.name.endsWith("Main") }.flatMap { set ->
            set.walkTopDown().filter { it.isFile && it.extension == "kt" }
                .filterNot { it.invariantSeparatorsPath.contains("/org/offark/app/kit/") }
                // Owner, 18 nov 2026: "todo debe funcionar offline, pero no estamos baneando internet".
                // The ZIM article viewer uses a WebView that serves the ZIM itself; ZimOfflineTest checks it.
                .filterNot { it.invariantSeparatorsPath.endsWith("/org/offark/app/zim/ui/ZimViewer.android.kt") }
                // Owner, 21 nov 2026: talk to Sideband & co. on the same Wi-Fi. Link-local only: rnsWifiStaysLocal.
                .filterNot { it.invariantSeparatorsPath.endsWith("/org/offark/app/rns/RnsWifi.android.kt") }
                // Owner, 21 nov 2026: games between phones on the same Wi-Fi. Link-local only: gamesStayLocal.
                .filterNot { it.invariantSeparatorsPath.endsWith("/org/offark/app/games/net/GameLink.android.kt") }
                // Owner, 17 dic 2026: sentinel mode, a phone alerts another on the same Wi-Fi. Private LAN only: sentinelStaysOnTheLan.
                .filterNot { it.invariantSeparatorsPath.endsWith("/org/offark/app/sentinel/SentinelLink.android.kt") }
                .flatMap { f -> f.readLines().mapIndexedNotNull { i, l ->
                    val code = l.substringBefore("//")
                    if (network.containsMatchIn(code)) "${f.relativeTo(src).invariantSeparatorsPath}:${i + 1}: ${l.trim()}" else null
                } }.toList()
        }
        assertTrue(offenders.isEmpty(), "network code outside org.offark.app.kit:\n" + offenders.joinToString("\n"))
    }

    /**
     * Reticulum over Wi-Fi (org.offark.app.rns): UDP to IPv6 link-local peers and the link-scope
     * multicast group only. No DNS, no TCP, no URLs; every received address is checked link-local.
     */
    @Test
    fun rnsWifiStaysLocal() {
        val f = File(KitTestSupport.moduleDir, "src/androidMain/kotlin/org/offark/app/rns/RnsWifi.android.kt")
        val outbound = Regex(
            """\b(HttpURLConnection|URLConnection|java\.net\.URL\b|URL\(|URI\(|openConnection|openStream\(|\bSocket\(|ServerSocket|SocketChannel|\.connect\(|getByName|getAllByName|getLocalHost|Inet4Address|okhttp3|ktor|WebView|HttpClient)"""
        )
        val offenders = f.readLines().mapIndexedNotNull { i, l -> if (outbound.containsMatchIn(l.substringBefore("//"))) "${i + 1}: ${l.trim()}" else null }
        assertTrue(offenders.isEmpty(), "non-local network code in RnsWifi:\n" + offenders.joinToString("\n"))
        val code = f.readText()
        assertTrue(Regex("""isLinkLocal\(src\.address\)""").findAll(code).count() == 2, "both receivers drop non-link-local senders")
        assertTrue("InetAddress.getByAddress(RnsWifiRules.multicastGroup())" in code, "the only multicast group is Reticulum's link-scope one")
    }

    /** Games between phones (games/net): the same link-local-only rules as Reticulum's Wi-Fi interface. */
    @Test
    fun gamesStayLocal() {
        val f = File(KitTestSupport.moduleDir, "src/androidMain/kotlin/org/offark/app/games/net/GameLink.android.kt")
        val outbound = Regex(
            """\b(HttpURLConnection|URLConnection|java\.net\.URL\b|URL\(|URI\(|openConnection|openStream\(|\bSocket\(|ServerSocket|SocketChannel|\.connect\(|getByName|getAllByName|getLocalHost|Inet4Address|okhttp3|ktor|WebView|HttpClient)"""
        )
        val offenders = f.readLines().mapIndexedNotNull { i, l -> if (outbound.containsMatchIn(l.substringBefore("//"))) "${i + 1}: ${l.trim()}" else null }
        assertTrue(offenders.isEmpty(), "non-local network code in GameLink:\n" + offenders.joinToString("\n"))
        val code = f.readText()
        assertTrue("RnsWifiRules.isLinkLocal(src.address)" in code, "the receiver drops non-link-local senders")
        assertTrue("InetAddress.getByAddress(GameNetRules.MULTICAST_GROUP)" in code, "the only multicast group is the games' link-scope one")
        assertEquals(0x12.toByte(), org.offark.app.games.net.GameNetRules.MULTICAST_GROUP[1], "link scope (ff12): never routed off the Wi-Fi")
    }

    /**
     * "Compartir OffArk" (F36): the local download page lives in org.offark.app.kit.share because it
     * needs a listening socket, but it must never contact anything: no client sockets, URLs, DNS
     * lookups or HTTP clients, only a ServerSocket that drops non-local clients.
     */
    @Test
    fun shareServerOnlyListensOnTheLocalNetwork() {
        val dir = File(KitTestSupport.moduleDir, "src/androidMain/kotlin/org/offark/app/kit/share")
        val files = dir.walkTopDown().filter { it.isFile && it.extension == "kt" }.toList()
        assertTrue(files.isNotEmpty())
        val outbound = Regex(
            """\b(HttpURLConnection|HttpsURLConnection|URLConnection|java\.net\.URL\b|URL\(|URI\(|openConnection|openStream\(|\bSocket\(|SocketChannel|DatagramSocket|DatagramChannel|\.connect\(|getByName|getAllByName|getByAddress|InetSocketAddress\("|okhttp3|ktor|WebView|DownloadManager|HttpClient)"""
        )
        val offenders = files.flatMap { f ->
            f.readLines().mapIndexedNotNull { i, l ->
                val code = l.substringBefore("//")
                if (outbound.containsMatchIn(code)) "${f.name}:${i + 1}: ${l.trim()}" else null
            }
        }
        assertTrue(offenders.isEmpty(), "outbound network code in kit/share:\n" + offenders.joinToString("\n"))
        val server = File(dir, "LocalShareServer.kt").readText()
        assertTrue("ServerSocket()" in server, "the page is served from a listening socket")
        assertTrue("isLocalAddress(client.inetAddress)" in server, "non-local clients are dropped")
        // The screen code outside kit/ only calls into this package.
        val ui = File(KitTestSupport.moduleDir, "src/androidMain/kotlin/org/offark/app/share/AppShare.android.kt").readText()
        assertTrue("org.offark.app.kit.share.LocalShareServer" in ui)
    }

    /**
     * "Recibir de otro móvil" (F36): the only client besides KitHttp. It may connect only through
     * LanHttpClient, which takes literal private addresses (no DNS, no URLs, no HTTP libraries) and
     * checks them again right before connecting.
     */
    /**
     * Sentinel mode (F45): one TCP listener that drops non-local clients and a client that connects only
     * to literal private IPv4 addresses from the guard's code. No DNS, no URLs, no HTTP, no UDP.
     */
    @Test
    fun sentinelStaysOnTheLan() {
        val dir = File(KitTestSupport.moduleDir, "src/androidMain/kotlin/org/offark/app/sentinel")
        val link = File(dir, "SentinelLink.android.kt").readText()
        val banned = Regex(
            """\b(HttpURLConnection|HttpsURLConnection|URLConnection|java\.net\.URL\b|URL\(|URI\(|openConnection|openStream\(|SocketChannel|DatagramSocket|DatagramChannel|getByName|getAllByName|getLocalHost|InetSocketAddress\("|okhttp3|ktor|WebView|DownloadManager|HttpClient)"""
        )
        val offenders = link.lines().mapIndexedNotNull { i, l -> if (banned.containsMatchIn(l.substringBefore("//"))) "${i + 1}: ${l.trim()}" else null }
        assertTrue(offenders.isEmpty(), "sentinel network code beyond the LAN:\n" + offenders.joinToString("\n"))
        assertTrue("InetAddress.getByAddress(ip)" in link, "literal address, no name lookup")
        val check = link.indexOf("if (!Pairing.isPrivateIpv4(h)) continue")
        assertTrue(check > 0 && check < link.indexOf("s.connect("), "the address is checked before connecting")
        assertTrue("if (!isLocal(c.inetAddress) || (!fromHere && c.localAddress?.hostAddress !in lanAddresses()))" in link, "the listener drops clients from outside the local network")
        // The rest of the sentinel code has no network APIs at all
        val others = dir.walkTopDown().filter { it.isFile && it.extension == "kt" && it.name != "SentinelLink.android.kt" }
            .filter { f -> Regex("""\bSocket\b|ServerSocket|InetAddress|java\.net""").containsMatchIn(f.readText()) }.map { it.name }.toList()
        assertTrue(others.isEmpty(), "network code outside SentinelLink.android.kt: $others")
    }

    @Test
    fun receiverOnlyTalksToPrivateLanAddresses() {
        val dir = File(KitTestSupport.moduleDir, "src/androidMain/kotlin/org/offark/app/kit/receive")
        val files = dir.walkTopDown().filter { it.isFile && it.extension == "kt" }.toList()
        assertTrue(files.isNotEmpty())
        val banned = Regex(
            """\b(HttpURLConnection|HttpsURLConnection|URLConnection|java\.net\.URL\b|URL\(|URI\(|openConnection|openStream\(|SocketChannel|DatagramSocket|DatagramChannel|getByName|getAllByName|InetSocketAddress\("|okhttp3|ktor|WebView|DownloadManager|HttpClient\.newHttpClient)"""
        )
        val offenders = files.flatMap { f ->
            f.readLines().mapIndexedNotNull { i, l ->
                val code = l.substringBefore("//")
                if (banned.containsMatchIn(code)) "${f.name}:${i + 1}: ${l.trim()}" else null
            }
        }
        assertTrue(offenders.isEmpty(), "network code in kit/receive outside the LAN client:\n" + offenders.joinToString("\n"))
        val sockets = files.filter { f -> f.readLines().any { Regex("""\bSocket\(|\.connect\(""").containsMatchIn(it.substringBefore("//")) } }
        assertTrue(sockets.map { it.name } == listOf("LanHttpClient.kt"), "sockets only in LanHttpClient.kt: $sockets")
        val client = File(dir, "LanHttpClient.kt").readText()
        val check = client.indexOf("if (!LanAddress.isPrivate(ip, allowLoopback)) throw SecurityException")
        assertTrue(check > 0 && check < client.indexOf("socket.connect("), "the address is checked before connecting")
        assertTrue("InetAddress.getByAddress(ip)" in client, "literal address, no name lookup")
    }

    @Test
    fun mapLibreStaysOffline() {
        val map = File(KitTestSupport.moduleDir, "src/androidMain/kotlin/org/offark/app/maps/MapPlatform.android.kt").readText()
        assertTrue("setModuleProvider(OfflineModuleProvider)" in map && "class NoNetworkRequest" in map && "handleFailure" in map)
        val gradle = File(KitTestSupport.moduleDir, "build.gradle.kts").readText()
        assertTrue("exclude(group = \"com.squareup.okhttp3\")" in gradle, "OkHttp must stay excluded from MapLibre")
    }
}
