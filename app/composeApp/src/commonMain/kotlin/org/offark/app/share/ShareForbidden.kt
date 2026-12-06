package org.offark.app.share

/**
 * What can NEVER be offered on the Wi-Fi page, whatever the user ticks or picks (F36 "Mis cosas"):
 *  - PIN / lock data,
 *  - identity keys (mesh / messages),
 *  - message stores: mine and the messages this phone carries for others (mule),
 *  - app settings and backups.
 * All of them live in the app's private storage (files/, shared_prefs/, databases/, no_backup/, the
 * Keystore) and the share code never reads those stores. The one door left is the file picker: a
 * content:// address of our own FileProvider, or a document whose real path is inside the app's
 * storage, is refused here ([pickedUriRejected], [isInsideAppStorage]). Pure rules, unit-tested.
 */
object ShareForbidden {
    /** The forbidden categories (for docs and tests). */
    val CATEGORIES = listOf("lock/PIN", "identity keys", "message stores", "settings/backups")

    /**
     * True when a picked document must be refused: not content://, served by one of our own providers
     * ([ownPackage] or a sub-authority like "<package>.files"), or its address points into app storage
     * (/data/data/<pkg>, /data/user/N/<pkg>, Android/data|obb|media/<pkg>).
     */
    fun pickedUriRejected(uri: String, ownPackage: String): Boolean {
        val u = uri.trim()
        if (!u.startsWith("content://", ignoreCase = true)) return true
        val authority = u.substring("content://".length).substringBefore('/').substringAfterLast('@').lowercase()
        val pkg = ownPackage.lowercase()
        if (authority.isEmpty() || authority == pkg || authority.startsWith("$pkg.")) return true
        val decoded = decode(decode(u)).lowercase().replace('\\', '/')
        return pointsIntoApp(decoded, pkg)
    }

    /** A real file path (what an open file descriptor resolves to) inside the app's own storage. */
    fun isInsideAppStorage(path: String, ownPackage: String, privateRoots: List<String>): Boolean {
        val p = normalize(path)
        if (privateRoots.any { r -> val root = normalize(r).trimEnd('/'); root.isNotEmpty() && (p == root || p.startsWith("$root/")) }) return true
        return pointsIntoApp(p.lowercase(), ownPackage.lowercase())
    }

    private fun pointsIntoApp(s: String, pkg: String): Boolean {
        val q = Regex.escape(pkg)
        val patterns = listOf(
            Regex("""/data/data/$q(\.|/|$)"""),
            Regex("""/data/user(_de)?/\d+/$q(\.|/|$)"""),
            Regex("""android/(data|obb|media)/$q(\.|/|$)"""),
            Regex("""/data/app/[^/]*$q"""),
        )
        return patterns.any { it.containsMatchIn(s) }
    }

    /** Collapses "//", "/./" and "/../" so a path cannot dodge the root check. */
    private fun normalize(path: String): String {
        val out = ArrayList<String>()
        for (part in path.replace('\\', '/').split('/')) when (part) {
            "", "." -> {}
            ".." -> if (out.isNotEmpty()) out.removeAt(out.size - 1)
            else -> out += part
        }
        return "/" + out.joinToString("/")
    }

    private fun decode(s: String): String {
        val bytes = ArrayList<Byte>()
        var i = 0
        while (i < s.length) {
            val c = s[i]
            if (c == '%' && i + 2 < s.length) {
                val v = s.substring(i + 1, i + 3).toIntOrNull(16)
                if (v != null) { bytes += v.toByte(); i += 3; continue }
            }
            c.toString().encodeToByteArray().forEach { bytes += it }
            i++
        }
        return bytes.toByteArray().decodeToString()
    }
}
