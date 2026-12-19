package org.offark.app.kit

/**
 * Which regional pack fits a country (ISO 3166-1 alpha-2), for the plant guides (F68): only the phone's own region is
 * ticked (owner, 19 dec 2026: a user in Mexico got Europe). Null when no pack covers it (Asia, Africa…).
 */
object PlantAreas {
    private val EU = setOf(
        "AD", "AL", "AT", "BA", "BE", "BG", "BY", "CH", "CY", "CZ", "DE", "DK", "EE", "ES", "FI", "FO", "FR", "GB", "GI", "GR",
        "HR", "HU", "IE", "IM", "IS", "IT", "JE", "GG", "LI", "LT", "LU", "LV", "MC", "MD", "ME", "MK", "MT", "NL", "NO", "PL",
        "PT", "RO", "RS", "SE", "SI", "SK", "SM", "UA", "VA", "XK",
    )
    private val NA = setOf("US", "CA", "PM", "BM", "GL")
    private val LA = setOf(
        "MX", "GT", "BZ", "SV", "HN", "NI", "CR", "PA", "CU", "DO", "HT", "PR", "JM", "TT", "BS", "BB", "AG", "DM", "GD", "KN",
        "LC", "VC", "AW", "CW", "BQ", "SX", "MF", "BL", "GP", "MQ", "KY", "TC", "VG", "VI", "AI", "MS",
        "CO", "VE", "EC", "PE", "BO", "CL", "AR", "UY", "PY", "BR", "GY", "SR", "GF", "FK",
    )
    private val OC = setOf("AU", "NZ", "NF", "CK", "NU", "TK", "FJ", "NC", "PF", "WS", "TO", "VU", "SB", "PG")

    fun of(country: String?): String? {
        val c = country?.uppercase() ?: return null
        return when (c) {
            in EU -> "eu"
            in NA -> "na"
            in LA -> "la"
            in OC -> "oc"
            else -> null
        }
    }

    /**
     * Whether the phone's pick for [itemArea] holds: a pack without area always; with no known country, every region
     * (nothing to go by); otherwise only the country's own.
     */
    fun fits(itemArea: String?, country: String?): Boolean {
        if (itemArea == null || country == null) return true
        return of(country) == itemArea
    }
}
