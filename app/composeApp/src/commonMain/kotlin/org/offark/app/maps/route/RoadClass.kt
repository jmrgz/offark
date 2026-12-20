package org.offark.app.maps.route

/**
 * «Cómo llegar» (F81): the kinds of way of the Protomaps basemap `roads` layer (v4 schema: `kind` +
 * `kind_detail`, which is the OSM `highway` value) folded into a byte, the per-edge flags, and what each
 * travel profile may use and how fast it goes.
 */
object RoadClass {
    const val MOTORWAY: Byte = 0
    const val MOTORWAY_LINK: Byte = 1
    const val TRUNK: Byte = 2
    const val TRUNK_LINK: Byte = 3
    const val PRIMARY: Byte = 4
    const val SECONDARY: Byte = 5
    const val TERTIARY: Byte = 6
    const val UNCLASSIFIED: Byte = 7
    const val RESIDENTIAL: Byte = 8
    const val LIVING: Byte = 9
    const val SERVICE: Byte = 10
    const val PEDESTRIAN: Byte = 11
    const val FOOTWAY: Byte = 12
    const val SIDEWALK: Byte = 13
    const val CROSSING: Byte = 14
    const val STEPS: Byte = 15
    const val PATH: Byte = 16
    const val TRACK: Byte = 17
    const val CYCLEWAY: Byte = 18
    const val BRIDLEWAY: Byte = 19
    const val COUNT = 20

    // Edge flags
    /** Vehicles only from the first node to the second (OSM oneway=yes, in the line's own direction). */
    const val F_ONEWAY = 1
    /** Vehicles only from the second node to the first (oneway=-1). */
    const val F_ONEWAY_REV = 2
    const val F_ACCESS_NO = 4
    const val F_ACCESS_PRIVATE = 8
    /** access=destination / customers / delivery. */
    const val F_ACCESS_DEST = 16
    /** Bridge or tunnel: never joined to the ways it passes over or under. */
    const val F_GRADE = 32
    /** A short link the builder added (a sidewalk that stops 1 m short of the road, a cut at a tile edge). */
    const val F_CONNECTOR = 64

    private val ignored = setOf(
        "ladder", "raceway", "bus_guideway", "busway", "construction", "proposed", "abandoned", "disused",
        "platform", "elevator", "via_ferrata", "rail", "subway", "tram", "light_rail", "narrow_gauge", "funicular",
        "monorail", "miniature", "preserved", "ferry",
    )

    /** Class of a way, or null when nobody walks or drives on it (rail, ferry, ladders, works). */
    fun of(kind: String?, detail: String?): Byte? {
        if (kind == "rail" || kind == "ferry" || kind == "aerialway") return null
        if (detail != null && detail in ignored) return null
        return when (detail) {
            "motorway" -> MOTORWAY
            "motorway_link" -> MOTORWAY_LINK
            "trunk" -> TRUNK
            "trunk_link" -> TRUNK_LINK
            "primary", "primary_link" -> PRIMARY
            "secondary", "secondary_link" -> SECONDARY
            "tertiary", "tertiary_link" -> TERTIARY
            "unclassified", "road" -> UNCLASSIFIED
            "residential" -> RESIDENTIAL
            "living_street" -> LIVING
            "service" -> SERVICE
            "pedestrian" -> PEDESTRIAN
            "footway", "corridor" -> FOOTWAY
            "sidewalk" -> SIDEWALK
            "crossing" -> CROSSING
            "steps" -> STEPS
            "path" -> PATH
            "track" -> TRACK
            "cycleway" -> CYCLEWAY
            "bridleway" -> BRIDLEWAY
            else -> when (kind) {
                "highway" -> TRUNK
                "major_road" -> SECONDARY
                "minor_road" -> UNCLASSIFIED
                "path" -> PATH
                else -> null // "other" without a known detail
            }
        }
    }

    fun flags(oneway: Any?, access: Any?, bridge: Any?, tunnel: Any?): Int {
        var f = 0
        when (oneway?.toString()?.lowercase()) { "yes", "true", "1" -> f = f or F_ONEWAY; "-1", "reverse" -> f = f or F_ONEWAY_REV }
        when (access?.toString()?.lowercase()) {
            "no" -> f = f or F_ACCESS_NO
            "private" -> f = f or F_ACCESS_PRIVATE
            "destination", "customers", "delivery" -> f = f or F_ACCESS_DEST
        }
        if (truthy(bridge) || truthy(tunnel)) f = f or F_GRADE
        return f
    }

    private fun truthy(v: Any?) = when (v) { is Boolean -> v; is Number -> v.toLong() != 0L; is String -> v == "true" || v == "yes" || v == "1"; else -> false }
}

/**
 * How a traveller moves: seconds per metre for each class (0 = not allowed), whether one-way streets bind,
 * and the top speed (m/s) for the A* estimate (it must never be beaten, or the route may not be the best).
 */
enum class TravelMode(private val kmh: FloatArray, val oneway: Boolean, val vmax: Double) {
    /** 4.8 km/h; steps at half speed; tracks and paths a little slower. Never motorways or trunk roads. */
    FOOT(kmh(
        motorway = 0f, motorwayLink = 0f, trunk = 0f, trunkLink = 0f, primary = 4.8f, secondary = 4.8f, tertiary = 4.8f,
        unclassified = 4.8f, residential = 4.8f, living = 4.8f, service = 4.8f, pedestrian = 4.8f, footway = 4.8f, sidewalk = 4.8f,
        crossing = 4.8f, steps = 2.4f, path = 4.3f, track = 4.5f, cycleway = 4.6f, bridleway = 4.3f,
    ), oneway = false, vmax = 4.8 / 3.6),
    /** ~15 km/h on roads; footways only pushing the bike (walking pace), so they are used when nothing else goes. */
    BIKE(kmh(
        motorway = 0f, motorwayLink = 0f, trunk = 0f, trunkLink = 0f, primary = 13f, secondary = 14f, tertiary = 15f,
        unclassified = 15f, residential = 15f, living = 10f, service = 12f, pedestrian = 5f, footway = 4.5f, sidewalk = 4.5f,
        crossing = 4.5f, steps = 1.5f, path = 8f, track = 10f, cycleway = 16f, bridleway = 7f,
    ), oneway = true, vmax = 16 / 3.6),
    /** Typical speeds per kind of road; only roads. */
    CAR(kmh(
        motorway = 110f, motorwayLink = 60f, trunk = 90f, trunkLink = 50f, primary = 60f, secondary = 50f, tertiary = 40f,
        unclassified = 35f, residential = 25f, living = 10f, service = 15f, pedestrian = 0f, footway = 0f, sidewalk = 0f,
        crossing = 0f, steps = 0f, path = 0f, track = 0f, cycleway = 0f, bridleway = 0f,
    ), oneway = true, vmax = 110 / 3.6);

    private val secPerM = FloatArray(RoadClass.COUNT) { if (kmh[it] > 0f) 3.6f / kmh[it] else 0f }

    /**
     * Seconds to cross [lengthM] of an edge of class [cls] with [flags], going with the line ([forward]) or
     * against it. Negative when the mode may not use it.
     */
    fun seconds(cls: Byte, flags: Int, lengthM: Float, forward: Boolean): Float {
        val s = secPerM[cls.toInt()]
        if (s == 0f) return -1f
        if (flags and RoadClass.F_ACCESS_PRIVATE != 0) return -1f
        if (oneway && (if (forward) flags and RoadClass.F_ONEWAY_REV != 0 else flags and RoadClass.F_ONEWAY != 0)) return -1f
        var t = lengthM * s
        // access=no: for a car it is closed; on foot or by bike it is often a pedestrian zone closed to traffic
        // (OSM keeps foot=yes, the basemap does not): allowed, but only when it saves a long way round.
        if (flags and RoadClass.F_ACCESS_NO != 0) { if (this == CAR) return -1f; t *= 3f }
        if (flags and RoadClass.F_ACCESS_DEST != 0 && this == CAR) t *= 1.5f
        return t
    }

    fun allows(cls: Byte, flags: Int): Boolean = seconds(cls, flags, 1f, true) >= 0f || seconds(cls, flags, 1f, false) >= 0f
}

private fun kmh(
    motorway: Float, motorwayLink: Float, trunk: Float, trunkLink: Float, primary: Float, secondary: Float, tertiary: Float,
    unclassified: Float, residential: Float, living: Float, service: Float, pedestrian: Float, footway: Float, sidewalk: Float,
    crossing: Float, steps: Float, path: Float, track: Float, cycleway: Float, bridleway: Float,
) = floatArrayOf(
    motorway, motorwayLink, trunk, trunkLink, primary, secondary, tertiary, unclassified, residential, living, service,
    pedestrian, footway, sidewalk, crossing, steps, path, track, cycleway, bridleway,
)
