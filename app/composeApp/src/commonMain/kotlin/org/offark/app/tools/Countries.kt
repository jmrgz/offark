package org.offark.app.tools

/**
 * Approximate geographic centre (lat, lon) of each country in data/emergency-numbers.json, only to
 * estimate the magnetic declination without GPS. Values are rounded, roughly 1 degree; the
 * declination changes slowly with position, so this is enough for small and mid-size countries.
 * [LARGE] countries span many degrees of declination: the UI asks for coordinates instead.
 */
object Countries {
    val CENTROIDS: Map<String, Pair<Double, Double>> = mapOf(
        "AE" to (24.0 to 54.0), "AF" to (33.9 to 67.7), "AG" to (17.1 to -61.8), "AO" to (-12.3 to 17.5),
        "AR" to (-38.4 to -63.6), "AT" to (47.5 to 14.6), "AU" to (-25.3 to 133.8), "BB" to (13.2 to -59.5),
        "BD" to (23.7 to 90.4), "BE" to (50.5 to 4.5), "BF" to (12.2 to -1.6), "BG" to (42.7 to 25.5),
        "BO" to (-16.3 to -63.6), "BR" to (-14.2 to -51.9), "BS" to (25.0 to -77.4), "BZ" to (17.2 to -88.5),
        "CA" to (56.1 to -106.3), "CD" to (-4.0 to 21.8), "CH" to (46.8 to 8.2), "CI" to (7.5 to -5.5),
        "CL" to (-35.7 to -71.5), "CM" to (7.4 to 12.4), "CN" to (35.9 to 104.2), "CO" to (4.6 to -74.3),
        "CR" to (9.7 to -83.8), "CU" to (21.5 to -77.8), "CY" to (35.1 to 33.4), "CZ" to (49.8 to 15.5),
        "DE" to (51.2 to 10.5), "DK" to (56.3 to 9.5), "DM" to (15.4 to -61.4), "DO" to (18.7 to -70.2),
        "DZ" to (28.0 to 1.7), "EC" to (-1.8 to -78.2), "EE" to (58.6 to 25.0), "EG" to (26.8 to 30.8),
        "ES" to (40.4 to -3.7), "ET" to (9.1 to 40.5), "FI" to (61.9 to 25.7), "FR" to (46.2 to 2.2),
        "GB" to (54.0 to -2.0), "GD" to (12.1 to -61.7), "GH" to (7.9 to -1.0), "GR" to (39.1 to 21.8),
        "GT" to (15.8 to -90.2), "GY" to (4.9 to -58.9), "HN" to (15.2 to -86.2), "HR" to (45.1 to 15.2),
        "HT" to (19.0 to -72.3), "HU" to (47.2 to 19.5), "ID" to (-0.8 to 113.9), "IE" to (53.4 to -8.2),
        "IL" to (31.0 to 34.9), "IN" to (20.6 to 79.0), "IQ" to (33.2 to 43.7), "IR" to (32.4 to 53.7),
        "IS" to (64.9 to -19.0), "IT" to (41.9 to 12.6), "JM" to (18.1 to -77.3), "JP" to (36.2 to 138.3),
        "KE" to (0.0 to 37.9), "KN" to (17.3 to -62.8), "KP" to (40.3 to 127.5), "KR" to (35.9 to 127.8),
        "KZ" to (48.0 to 66.9), "LC" to (13.9 to -61.0), "LI" to (47.2 to 9.6), "LK" to (7.9 to 80.8),
        "LT" to (55.2 to 23.9), "LU" to (49.8 to 6.1), "LV" to (56.9 to 24.6), "MA" to (31.8 to -7.1),
        "MG" to (-18.8 to 46.9), "ML" to (17.6 to -4.0), "MM" to (21.9 to 95.9), "MT" to (35.9 to 14.4),
        "MX" to (23.6 to -102.6), "MY" to (4.2 to 102.0), "MZ" to (-18.7 to 35.5), "NE" to (17.6 to 8.1),
        "NG" to (9.1 to 8.7), "NI" to (12.9 to -85.2), "NL" to (52.1 to 5.3), "NO" to (60.5 to 8.5),
        "NP" to (28.4 to 84.1), "NZ" to (-40.9 to 174.9), "PA" to (8.5 to -80.8), "PE" to (-9.2 to -75.0),
        "PH" to (12.9 to 121.8), "PK" to (30.4 to 69.3), "PL" to (51.9 to 19.1), "PR" to (18.2 to -66.6),
        "PT" to (39.4 to -8.2), "PY" to (-23.4 to -58.4), "RO" to (45.9 to 25.0), "RU" to (61.5 to 105.3),
        "SA" to (23.9 to 45.1), "SD" to (12.9 to 30.2), "SE" to (60.1 to 18.6), "SG" to (1.35 to 103.8),
        "SI" to (46.2 to 15.0), "SK" to (48.7 to 19.7), "SR" to (3.9 to -56.0), "SV" to (13.8 to -88.9),
        "SY" to (34.8 to 39.0), "TH" to (15.9 to 101.0), "TR" to (39.0 to 35.2), "TT" to (10.7 to -61.2),
        "TW" to (23.7 to 121.0), "TZ" to (-6.4 to 34.9), "UA" to (48.4 to 31.2), "UG" to (1.4 to 32.3),
        "US" to (39.8 to -98.6), "UY" to (-32.5 to -55.8), "UZ" to (41.4 to 64.6), "VC" to (13.0 to -61.2),
        "VE" to (6.4 to -66.6), "VN" to (14.1 to 108.3), "YE" to (15.6 to 48.5), "ZA" to (-30.6 to 22.9),
    )

    /** Countries where one point is not representative (declination differs by several degrees). */
    val LARGE = setOf("AR", "AU", "BR", "CA", "CL", "CN", "ID", "IN", "KZ", "MX", "NO", "RU", "US")
}
