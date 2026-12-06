package org.offark.app.rns

/**
 * The parts of Reticulum's AutoInterface (RNS 1.6, Interfaces/AutoInterface.py) that are pure logic:
 * how peers find each other on a Wi-Fi network with IPv6 link-local addresses, no router or internet
 * needed (a phone hotspot is enough). Sideband, MeshChat and NomadNet enable it by default.
 *  - every 1.6 s each node sends to the multicast group ff12:0:<group hash> port 29716 a token =
 *    SHA-256(group id + its own link-local address as text);
 *  - a token that matches the sender's source address makes it a peer (also "reverse peering" by
 *    unicast to port 29717); peers not heard for 22 s are dropped;
 *  - Reticulum packets go as plain UDP datagrams to each peer's link-local address, port 42671.
 */
object RnsWifiRules {
    val GROUP_ID: ByteArray = "reticulum".encodeToByteArray()
    const val DISCOVERY_PORT = 29716
    const val UNICAST_DISCOVERY_PORT = DISCOVERY_PORT + 1
    const val DATA_PORT = 42671
    const val ANNOUNCE_INTERVAL_MS = 1600L
    const val PEERING_TIMEOUT_MS = 22_000L
    const val REVERSE_PEERING_MS = (1600 * 3.25).toLong()
    const val HW_MTU = 1196

    /** ff12:0:<g2g3>:<g4g5>:...:<g12g13> ("temporary" multicast address, link scope). */
    fun multicastGroup(groupId: ByteArray = GROUP_ID): ByteArray {
        val g = Rns.fullHash(groupId)
        val out = ByteArray(16)
        out[0] = 0xff.toByte(); out[1] = 0x12
        for (i in 2 until 14) out[i + 2] = g[i]
        return out
    }

    /** The token a node with link-local [address] (as text) sends: SHA-256(group id + address). */
    fun token(address: String, groupId: ByteArray = GROUP_ID): ByteArray = Rns.fullHash(groupId + address.encodeToByteArray())

    fun tokenValid(data: ByteArray, sourceAddress: String, groupId: ByteArray = GROUP_ID): Boolean =
        data.size >= 32 && data.copyOf(32).contentEquals(token(sourceAddress, groupId))

    /**
     * An IPv6 address as text exactly as Python/glibc's inet_ntop writes it (RFC 5952: lower case, no
     * leading zeros, the longest run of two or more zero groups as "::"), without the scope. The token
     * hashes this text, so it must match the other side byte for byte.
     */
    fun ipv6Text(a: ByteArray): String {
        require(a.size == 16)
        val g = IntArray(8) { ((a[2 * it].toInt() and 0xff) shl 8) or (a[2 * it + 1].toInt() and 0xff) }
        var bestStart = -1; var bestLen = 0
        var i = 0
        while (i < 8) {
            if (g[i] == 0) {
                var j = i
                while (j < 8 && g[j] == 0) j++
                if (j - i > bestLen) { bestStart = i; bestLen = j - i }
                i = j
            } else i++
        }
        if (bestLen < 2) bestStart = -1
        val sb = StringBuilder()
        i = 0
        while (i < 8) {
            if (i == bestStart) {
                sb.append("::"); i += bestLen; continue
            }
            if (sb.isNotEmpty() && !sb.endsWith(":")) sb.append(':')
            sb.append(g[i].toString(16))
            i++
        }
        return sb.toString()
    }

    fun isLinkLocal(a: ByteArray): Boolean = a.size == 16 && (a[0].toInt() and 0xff) == 0xfe && (a[1].toInt() and 0xc0) == 0x80
}
