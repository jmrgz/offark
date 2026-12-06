package org.offark.app.ui

/**
 * Guide deep links to Mi kit (A2), handled before the tool links (they open a tab or app screen, not a
 * tool): `tool:kit` → Mi kit tab, `tool:kit?v=preparar` → the "Preparar Mi kit" wizard,
 * `tool:kit?v=compartir` → "Compartir OffArk" (F36). Aliases: `mikit`, `mi-kit`, `usb`; `prepare`, `share`.
 */
object KitLink {
    enum class Target { KIT, PREPARE, SHARE }

    private val ids = setOf("kit", "mikit", "mi-kit", "mi_kit", "usb", "pendrive")

    fun parse(href: String): Target? {
        val h = href.trim()
        if (!h.startsWith("tool:", ignoreCase = true)) return null
        val rest = h.substring(5).removePrefix("//")
        val id = rest.substringBefore('?').substringBefore('#').trim().lowercase()
        if (id !in ids) return null
        val v = rest.substringAfter('?', "").substringBefore('#').split('&')
            .firstOrNull { it.substringBefore('=').lowercase() == "v" }?.substringAfter('=')?.lowercase()
        return when (v) {
            "preparar", "prepare", "asistente", "wizard" -> Target.PREPARE
            "compartir", "share" -> Target.SHARE
            else -> Target.KIT
        }
    }
}
