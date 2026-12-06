package org.offark.app.maps.relief

import org.offark.app.kit.KitSizes
import kotlin.math.PI
import kotlin.math.atan
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.roundToLong

/**
 * Relief (F5): elevation data for a map zone, so the map can shade hills and draw contour lines offline.
 *
 * Design (docs/BACKLOG.md F5, app/README.md "Relief"):
 * - Data: an extract of **Mapterhorn**'s planet.pmtiles (https://mapterhorn.com): elevation as terrarium-encoded
 *   512 px WebP tiles, z0–12. Code BSD-3; data from open sources only (Copernicus GLO-30 worldwide, national
 *   models such as IGN/CNIG MDT02/MDT05 in Spain, CC BY 4.0), listed in https://download.mapterhorn.com/attribution.json.
 *   Same format and tool chain as the map zones: one PMTiles file per zone, cut by HTTP ranges on the phone
 *   ("Descargar mi zona", "Preparar Mi kit") or with `pmtiles extract` on the PC (builder/make-maps.mjs --relief).
 * - Hillshade: MapLibre's own `hillshade` layer over a `raster-dem` source reading that file in place.
 * - Contour lines: generated **on the phone** from the same file, tile by tile, while the map draws
 *   ([ContourTiles], marching squares). Nothing else is stored: no second file per zone.
 */
object ReliefData {
    /** Mapterhorn planet build (z0–12) and its official mirror (download.mapterhorn.com/mirrorstatus.json). */
    const val URL = "https://download.mapterhorn.com/planet.pmtiles"
    val MIRRORS = listOf("https://data.source.coop/mapterhorn/mapterhorn/planet.pmtiles")

    /** Licence line written in the kit manifest and the zone index. */
    const val LICENSE = "Mapterhorn: open data with attribution (Copernicus GLO-30; IGN/CNIG CC-BY-4.0; others)"

    // The attribution shown on the map while the relief is drawn is the string resource relief_attrib.

    /** File/zone id suffix: "mi-zona" -> "mi-zona-relieve" (maps/mi-zona-relieve_2026-11-19.pmtiles). */
    const val SUFFIX = "-relieve"

    /** Tile side of the elevation tiles (Mapterhorn: 512 px). */
    const val TILE_SIZE = 512

    /** The relief of map zone [zoneName] ("mi-zona" -> "mi-zona-relieve"). */
    fun nameFor(zoneName: String): String = (zoneName.removeSuffix(SUFFIX) + SUFFIX).take(60)

    fun isReliefName(name: String): Boolean = name.endsWith(SUFFIX)

    /**
     * Highest zoom cut for a zone of [bbox]: z12 (≈ 19 m per pixel, contours every 10–20 m) for areas up to
     * 60 000 km² (a province, "Mi zona" up to ~120 km around), z11 up to 400 000 km², z10 above (a whole country).
     * Measured (tools/maps/measure-relief.mjs, Mapterhorn v0.0.13): Comunidad de Madrid z12 52 MB,
     * España peninsular z10 147 MB.
     */
    fun zoomFor(bbox: List<Double>): Int {
        val a = KitSizes.areaKm2(bbox)
        return when {
            a <= 60_000 -> 12
            a <= 400_000 -> 11
            else -> 10
        }
    }

    /**
     * Approximate size of the relief of [bbox] at [zoom] (default [zoomFor]): a fixed part (the low-zoom
     * tiles, ~100–200 KB each) + bytes per km² fitted on the measured zones (±40 %; mountains are denser).
     */
    fun estimateBytes(bbox: List<Double>, zoom: Int = zoomFor(bbox)): Long {
        val a = KitSizes.areaKm2(bbox)
        val (base, perKm2) = when {
            zoom >= 12 -> 2.0e6 to 2_900.0
            zoom == 11 -> 2.5e6 to 600.0
            else -> 2.5e6 to 180.0
        }
        return (base + a * perKm2).roundToLong()
    }
}

/** Terrarium encoding (Mapzen/Mapterhorn): elevation = R·256 + G + B/256 − 32768 metres. */
object Terrarium {
    fun elevation(argb: Int): Float {
        val r = (argb ushr 16) and 0xff
        val g = (argb ushr 8) and 0xff
        val b = argb and 0xff
        return r * 256f + g + b / 256f - 32768f
    }

    /** Decoded pixels (ARGB, row by row) of a [size]×[size] tile -> elevations in metres. */
    fun decode(argb: IntArray, size: Int): DemTile {
        require(argb.size >= size * size) { "tile too small" }
        return DemTile(size, FloatArray(size * size) { elevation(argb[it]) })
    }
}

/** One elevation tile: [size]×[size] elevations in metres, row by row (north first). */
class DemTile(val size: Int, val elev: FloatArray) {
    operator fun get(px: Int, py: Int): Float = elev[py * size + px]
}

/** Spacing of the contour lines at a map zoom: every [minor] metres, every [major] metres thicker and labelled. */
data class ContourStep(val minor: Int, val major: Int)

object ContourLevels {
    /** Contours are drawn from this map zoom (below it they would be a grey smudge). */
    const val MIN_ZOOM = 9

    /** Highest zoom the contour tiles are made for; above it MapLibre scales them (overzoom). */
    const val MAX_ZOOM = 15

    fun forZoom(z: Int): ContourStep? = when {
        z < MIN_ZOOM -> null
        z == 9 -> ContourStep(100, 500)
        z <= 11 -> ContourStep(50, 200)
        z == 12 -> ContourStep(20, 100)
        else -> ContourStep(10, 50)
    }
}

/**
 * One contour line: elevation in metres, whether it is a major (thick, labelled) one, and lon,lat pairs.
 * [labelLonLat] (major lines only): the same line with its small wiggles removed, for the height label. MapLibre
 * drops a line label wherever the line turns more than `text-max-angle` under it, and contours of real
 * (noisy) elevation data zigzag every few pixels, so labels placed on the drawn line hardly ever fit.
 */
class ContourLine(val ele: Int, val major: Boolean, val lonLat: DoubleArray, val labelLonLat: DoubleArray? = null)

/** How the height labels of the contour lines are laid out (shared by the platform layer and the tests). */
object ContourLabels {
    /** Label path = line simplified by this many screen pixels (512 px tiles): wiggles smaller than that go. */
    const val SIMPLIFY_PX = 4.0
    /** MapLibre `text-max-angle` (degrees): its default; 25 rejected most places on real data. */
    const val MAX_ANGLE = 45f
    /** MapLibre `symbol-spacing` (px): its default; 320 left one candidate place per line and tile. */
    const val SPACING = 250f
    /** Labels from this map zoom. */
    const val MIN_ZOOM = 11f
}

/**
 * Marching squares on a regular grid of values ([n]+1)×([n]+1) (row by row): the lines where the surface
 * crosses each level, joined into polylines. Coordinates are grid units (i = column, j = row, doubles).
 * Saddles are resolved with the cell's mean. Cells with a NaN corner are skipped.
 */
object Contours {
    class Line(val level: Double, val xy: DoubleArray)

    fun isolines(v: FloatArray, n: Int, levels: (lo: Float, hi: Float) -> IntProgression?): List<Line> {
        val w = n + 1
        require(v.size >= w * w) { "grid too small" }
        // Segments per level: end points (x,y) and the grid edge each lies on (to join them).
        class Segs { val ka = ArrayList<Int>(); val kb = ArrayList<Int>(); val pts = ArrayList<Double>() }
        val byLevel = HashMap<Int, Segs>()
        for (j in 0 until n) for (i in 0 until n) {
            val tl = v[j * w + i]; val tr = v[j * w + i + 1]; val br = v[(j + 1) * w + i + 1]; val bl = v[(j + 1) * w + i]
            if (tl.isNaN() || tr.isNaN() || br.isNaN() || bl.isNaN()) continue
            val lo = minOf(minOf(tl, tr), minOf(br, bl)); val hi = maxOf(maxOf(tl, tr), maxOf(br, bl))
            val range = levels(lo, hi) ?: continue
            for (lv in range) {
                val l = lv.toFloat()
                if (l <= lo || l > hi) continue
                val c = (if (tl >= l) 8 else 0) or (if (tr >= l) 4 else 0) or (if (br >= l) 2 else 0) or (if (bl >= l) 1 else 0)
                if (c == 0 || c == 15) continue
                val s = byLevel.getOrPut(lv) { Segs() }
                // Edge keys: top (i,j)->(i+1,j) = 2·(j·w+i); left (i,j)->(i,j+1) = 2·(j·w+i)+1.
                val kT = 2 * (j * w + i); val kB = 2 * ((j + 1) * w + i); val kL = 2 * (j * w + i) + 1; val kR = 2 * (j * w + i + 1) + 1
                fun t(a: Float, b: Float) = ((l - a) / (b - a)).toDouble()
                fun add(ka: Int, kb: Int) {
                    s.ka += ka; s.kb += kb
                    for (k in intArrayOf(ka, kb)) when (k) {
                        kT -> { s.pts += i + t(tl, tr); s.pts += j.toDouble() }
                        kB -> { s.pts += i + t(bl, br); s.pts += (j + 1).toDouble() }
                        kL -> { s.pts += i.toDouble(); s.pts += j + t(tl, bl) }
                        else -> { s.pts += (i + 1).toDouble(); s.pts += j + t(tr, br) }
                    }
                }
                val centerAbove = (tl + tr + br + bl) / 4 >= l
                when (c) {
                    1, 14 -> add(kL, kB)
                    2, 13 -> add(kB, kR)
                    3, 12 -> add(kL, kR)
                    4, 11 -> add(kT, kR)
                    6, 9 -> add(kT, kB)
                    7, 8 -> add(kT, kL)
                    5 -> if (centerAbove) { add(kT, kL); add(kB, kR) } else { add(kT, kR); add(kL, kB) }
                    10 -> if (centerAbove) { add(kT, kR); add(kL, kB) } else { add(kT, kL); add(kB, kR) }
                }
            }
        }
        val out = ArrayList<Line>()
        for ((lv, s) in byLevel) join(s.ka, s.kb, s.pts).forEach { out += Line(lv.toDouble(), it) }
        return out
    }

    /**
     * Douglas–Peucker on x,y pairs: keeps the points farther than [tolerance] from the simplified line.
     * End points always stay (so tiles still meet, and rings stay closed).
     */
    fun simplify(xy: DoubleArray, tolerance: Double): DoubleArray {
        val n = xy.size / 2
        if (n <= 2) return xy
        val keep = BooleanArray(n)
        keep[0] = true; keep[n - 1] = true
        val stack = ArrayList<Long>()
        stack += (0L shl 32) or (n - 1).toLong()
        val t2 = tolerance * tolerance
        while (stack.isNotEmpty()) {
            val p = stack.removeAt(stack.size - 1)
            val a = (p ushr 32).toInt(); val b = (p and 0xffffffffL).toInt()
            if (b - a < 2) continue
            val ax = xy[2 * a]; val ay = xy[2 * a + 1]; val dx = xy[2 * b] - ax; val dy = xy[2 * b + 1] - ay
            val len2 = dx * dx + dy * dy
            var best = -1; var bestD = t2
            for (i in a + 1 until b) {
                val px = xy[2 * i] - ax; val py = xy[2 * i + 1] - ay
                val d = if (len2 == 0.0) px * px + py * py else {
                    val c = px * dy - py * dx
                    c * c / len2
                }
                if (d > bestD) { bestD = d; best = i }
            }
            if (best >= 0) { keep[best] = true; stack += (a.toLong() shl 32) or best.toLong(); stack += (best.toLong() shl 32) or b.toLong() }
        }
        val out = DoubleArray(keep.count { it } * 2)
        var o = 0
        for (i in 0 until n) if (keep[i]) { out[o++] = xy[2 * i]; out[o++] = xy[2 * i + 1] }
        return out
    }

    /** Joins segments sharing a grid edge into polylines (open ones from their free ends, then closed rings). */
    private fun join(ka: List<Int>, kb: List<Int>, pts: List<Double>): List<DoubleArray> {
        val m = ka.size
        val byEdge = HashMap<Int, IntArray>(m * 2)
        fun link(k: Int, s: Int) {
            val a = byEdge[k]
            if (a == null) byEdge[k] = intArrayOf(s, -1) else a[1] = s
        }
        for (s in 0 until m) { link(ka[s], s); link(kb[s], s) }
        val used = BooleanArray(m)
        val lines = ArrayList<DoubleArray>()
        fun other(k: Int, s: Int): Int = byEdge[k]?.let { if (it[0] == s) it[1] else it[0] } ?: -1
        fun x(s: Int, end: Int) = pts[s * 4 + end * 2]
        fun y(s: Int, end: Int) = pts[s * 4 + end * 2 + 1]
        fun walk(start: Int) {
            used[start] = true
            val fwd = ArrayList<Double>(); val back = ArrayList<Double>()
            // Forward from end b, backward from end a.
            for (dir in 0..1) {
                val acc = if (dir == 0) fwd else back
                var s = start
                var k = if (dir == 0) kb[start] else ka[start]
                while (true) {
                    val nx = other(k, s)
                    if (nx < 0 || used[nx]) break
                    used[nx] = true
                    val far = if (ka[nx] == k) 1 else 0
                    acc += x(nx, far); acc += y(nx, far)
                    k = if (far == 1) kb[nx] else ka[nx]
                    s = nx
                }
            }
            val n = back.size / 2 + 2 + fwd.size / 2
            val r = DoubleArray(n * 2)
            var p = 0
            for (q in back.size / 2 - 1 downTo 0) { r[p++] = back[q * 2]; r[p++] = back[q * 2 + 1] }
            r[p++] = x(start, 0); r[p++] = y(start, 0); r[p++] = x(start, 1); r[p++] = y(start, 1)
            for (q in 0 until fwd.size / 2) { r[p++] = fwd[q * 2]; r[p++] = fwd[q * 2 + 1] }
            lines += r
        }
        // Open lines first, from a free end (an edge with one segment), so they are not split in two.
        for (s in 0 until m) if (!used[s] && (byEdge[ka[s]]?.get(1) == -1 || byEdge[kb[s]]?.get(1) == -1)) walk(s)
        for (s in 0 until m) if (!used[s]) walk(s)
        return lines
    }
}

/**
 * Contour lines of one map tile (z/x/y, 512 px Web Mercator tiles as MapLibre's) from elevation tiles.
 * Seamless: every grid point depends only on its world position (box average of the elevation pixels around
 * it, or a bilinear blend when zoomed past the data), and the grid runs exactly from one tile edge to the
 * other, so neighbouring tiles meet. Elevation tiles beyond the data's max zoom are cropped (overzoom).
 */
object ContourTiles {
    /** Grid cells per tile side: 256 keeps a tile under ~20 ms on a phone and lines smooth. */
    const val CELLS = 256

    /**
     * [dem] returns the elevation tile z/x/y or null (outside the zone). [demMaxZoom]: highest zoom of the data.
     * Only levels above 0 m (the sea shore is the basemap's job).
     */
    fun build(z: Int, x: Int, y: Int, demMaxZoom: Int, dem: (Int, Int, Int) -> DemTile?, cells: Int = CELLS): List<ContourLine> {
        val step = ContourLevels.forZoom(z) ?: return emptyList()
        val dz = maxOf(0, z - demMaxZoom)
        val dZ = z - dz
        val dx = x shr dz; val dy = y shr dz
        val center = dem(dZ, dx, dy) ?: return emptyList()
        val size = center.size
        val span = size.toDouble() / (1 shl dz) // elevation pixels across this map tile
        val n = cells.coerceAtMost(maxOf(16, (span * 2).toInt()))
        val stride = span / n
        val gx0 = dx.toDouble() * size + (x - (dx shl dz)) * span
        val gy0 = dy.toDouble() * size + (y - (dy shl dz)) * span
        val world = 1 shl dZ
        val tiles = HashMap<Long, DemTile?>()
        tiles[key(dx, dy)] = center
        val ox = dx * size; val oy = dy * size
        fun px(gx: Int, gy: Int): Float {
            val cx0 = gx - ox; val cy0 = gy - oy
            if (cx0 in 0 until size && cy0 in 0 until size) return center.elev[cy0 * size + cx0]
            var tx = floorDiv(gx, size); var ty = floorDiv(gy, size)
            var lx = gx - tx * size; var ly = gy - ty * size
            if (ty < 0) { ty = 0; ly = 0 } else if (ty >= world) { ty = world - 1; ly = size - 1 }
            tx = ((tx % world) + world) % world
            val t = tiles.getOrPut(key(tx, ty)) { dem(dZ, tx, ty)?.takeIf { it.size == size } }
            if (t != null) return t[lx, ly]
            // No neighbour (edge of the zone): the nearest pixel of this tile.
            return center[cx0.coerceIn(0, size - 1), cy0.coerceIn(0, size - 1)]
        }
        val w = n + 1
        val grid = FloatArray(w * w)
        for (j in 0..n) for (i in 0..n) {
            val gx = gx0 + i * stride; val gy = gy0 + j * stride
            grid[j * w + i] = if (stride >= 2) {
                // Box average of the pixels around the point (smooths noise, same value from both tiles).
                val h = stride / 2
                val x0 = floor(gx - h).toInt(); val x1 = floor(gx + h).toInt(); val y0 = floor(gy - h).toInt(); val y1 = floor(gy + h).toInt()
                var sum = 0.0; var cnt = 0
                for (yy in y0 until y1) for (xx in x0 until x1) { sum += px(xx, yy); cnt++ }
                (sum / cnt).toFloat()
            } else {
                // Bilinear between pixel centres (k + 0.5).
                val fx = gx - 0.5; val fy = gy - 0.5
                val ix = floor(fx).toInt(); val iy = floor(fy).toInt()
                val ax = (fx - ix).toFloat(); val ay = (fy - iy).toFloat()
                val a = px(ix, iy); val b = px(ix + 1, iy); val c = px(ix, iy + 1); val d = px(ix + 1, iy + 1)
                (a * (1 - ax) + b * ax) * (1 - ay) + (c * (1 - ax) + d * ax) * ay
            }
        }
        val minor = step.minor
        val lines = Contours.isolines(grid, n) { lo, hi ->
            val first = maxOf(minor, (kotlin.math.ceil(lo / minor.toDouble()) * minor).toInt())
            val last = (floor(hi / minor.toDouble()) * minor).toInt()
            if (last < first) null else first..last step minor
        }
        val worldPx = size.toDouble() * world
        fun toLonLat(xy: DoubleArray): DoubleArray {
            val ll = DoubleArray(xy.size)
            for (k in 0 until xy.size / 2) {
                val u = (gx0 + xy[2 * k] * stride) / worldPx
                val v = (gy0 + xy[2 * k + 1] * stride) / worldPx
                ll[2 * k] = u * 360.0 - 180.0
                ll[2 * k + 1] = mercatorLat(v)
            }
            return ll
        }
        return lines.map { l ->
            // A quarter of a grid cell is below a screen pixel: drop the points that add nothing (~60 % of them).
            val ele = l.level.toInt()
            val major = ele % step.major == 0
            ContourLine(
                ele, major, toLonLat(Contours.simplify(l.xy, 0.25)),
                if (major) toLonLat(Contours.simplify(l.xy, ContourLabels.SIMPLIFY_PX * n / 512.0)) else null, // cell = 512/n px
            )
        }
    }

    /** Tile y fraction (0 = north edge) -> latitude. */
    fun mercatorLat(v: Double): Double {
        val t = PI * (1 - 2 * v)
        return atan((exp(t) - exp(-t)) / 2) * 180 / PI
    }

    /** Map tile x/y at [z] holding lon/lat (for providers that get a bounding box). */
    fun tileX(lon: Double, z: Int): Int = floor((lon + 180) / 360 * (1 shl z)).toInt().coerceIn(0, (1 shl z) - 1)

    fun tileY(lat: Double, z: Int): Int {
        val r = lat.coerceIn(-85.05112878, 85.05112878) * PI / 180
        val y = (1 - kotlin.math.ln(kotlin.math.tan(r) + 1 / kotlin.math.cos(r)) / PI) / 2
        return floor(y * (1 shl z)).toInt().coerceIn(0, (1 shl z) - 1)
    }

    private fun key(x: Int, y: Int) = (x.toLong() shl 32) or (y.toLong() and 0xffffffffL)
    private fun floorDiv(a: Int, b: Int): Int { val q = a / b; return if ((a % b != 0) && ((a xor b) < 0)) q - 1 else q }
}

/** Colours of the relief per map flavour ("#rrggbb"; opacity apart). Noche roja: only reds on black. */
data class ReliefColors(
    val shadow: String, val highlight: String, val accent: String, val exaggeration: Double,
    val line: String, val lineOpacity: Double, val majorOpacity: Double, val label: String, val labelHalo: String,
) {
    companion object {
        val LIGHT = ReliefColors("#3B3326", "#FFFFFF", "#4A3F2E", 0.35, "#9A6A43", 0.45, 0.75, "#7A4E2C", "#FFFFFF")
        val DARK = ReliefColors("#000000", "#4A5A60", "#101418", 0.4, "#C9A27E", 0.35, 0.6, "#D9BFA6", "#0E1518")
        val NIGHT = ReliefColors("#000000", "#3D0A06", "#1A0000", 0.4, "#A3352B", 0.45, 0.75, "#FF8A70", "#000000")
    }
}
