package org.offark.app.maps.search

import androidx.compose.runtime.mutableStateMapOf
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.offark.app.maps.MapZone
import org.offark.app.maps.mine.CoordParse
import org.offark.app.maps.mine.MyPoint
import org.offark.app.maps.poi.PoiFiles
import org.offark.app.maps.poi.PoiMvt
import org.offark.app.maps.poi.PoiSearch
import org.offark.app.maps.poi.TileMath
import org.offark.app.platform.nowMillis
import org.offark.app.tools.algo.Coords
import kotlin.coroutines.coroutineContext
import kotlin.math.log10
import kotlin.math.sqrt

/*
 * Offline place search on the map (docs/BACKLOG.md F4): my points (in memory, decrypted), places, useful
 * places and streets of the installed zones and of the bundled world map (on-disk indexes built on the
 * phone), house numbers when the zone has them, "farmacia" = nearest pharmacies, and pasted coordinates.
 */

/** Where a result comes from. */
enum class HitSource { COORDS, MINE, PLACE, POI, ROAD, WATER, ADDRESS, NEAR }

data class SearchHit(
    val source: HitSource,
    val name: String,
    /** Protomaps kind ("pharmacy", "locality", "minor_road"…), the point type key for MINE. */
    val kind: String,
    val lat: Double,
    val lon: Double,
    val score: Double = 0.0,
    /** Town or city around it, when the zone knows. */
    val context: String? = null,
    val pointId: String? = null,
    /** The other name in the index ("London" for "Londres"). */
    val alt: String? = null,
    /** Index the hit came from (for "Calle Mayor 5"). */
    internal val index: String? = null,
)

data class SearchResult(
    val query: String,
    val hits: List<SearchHit>,
    /** The house number asked for, when it was not found (the street is shown instead). */
    val numberMissing: String? = null,
)

/** Words of a search that mean a kind of place: "farmacia" = pharmacies. Spanish and English, folded. */
object SearchKinds {
    private val raw: List<Pair<String, String>> = listOf(
        "farmacia farmacias pharmacy pharmacies chemist" to "pharmacy",
        "hospital hospitales hospitals urgencias" to "hospital",
        "centro de salud|ambulatorio|consultorio|clinica|clinicas|clinic|clinics|medico|medicos|doctor|doctors" to "clinic doctors",
        "dentista|dentist" to "dentist",
        "agua|agua potable|fuente|fuentes|drinking water|water point|water" to "drinking_water water_point",
        "refugio|refugios|albergue|albergues|shelter|shelters|hut|hostel" to "shelter alpine_hut wilderness_hut refugee_site hostel",
        "bomberos|parque de bomberos|fire station" to "fire_station",
        "policia|comisaria|guardia civil|police|police station" to "police",
        "gasolinera|gasolineras|gasolina|gas station|petrol station|fuel" to "fuel",
        "supermercado|supermercados|supermarket|supermarkets" to "supermarket",
        "tienda|tiendas de alimentacion|alimentacion|convenience|grocery" to "convenience supermarket greengrocer",
        "mercado|market|marketplace" to "marketplace",
        "panaderia|bakery" to "bakery",
        "colegio|colegios|escuela|instituto|school|schools" to "school",
        "guarderia|kindergarten" to "kindergarten",
        "universidad|university" to "university college",
        "banco|bancos|bank|banks" to "bank",
        "cajero|atm" to "atm",
        "correos|oficina de correos|post office" to "post_office",
        "biblioteca|library" to "library",
        "ayuntamiento|town hall|townhall" to "townhall",
        "iglesia|iglesias|parroquia|ermita|church|mezquita|mosque|sinagoga|synagogue" to "place_of_worship",
        "parque|parques|park|parks|jardin" to "park garden",
        "parque infantil|playground" to "playground",
        "restaurante|restaurantes|restaurant|restaurants" to "restaurant",
        "cafe|cafeteria|cafes" to "cafe",
        "bar|bares|pub|pubs" to "bar pub",
        "hotel|hoteles|hotels" to "hotel",
        "camping|campsite" to "camp_site",
        "parking|aparcamiento" to "parking",
        "estacion|estacion de tren|train station|station" to "station",
        "metro|subway" to "subway_entrance station",
        "parada|parada de autobus|bus stop" to "bus_stop",
        "veterinario|vet|veterinary" to "veterinary",
        "aseos|servicios|wc|toilets" to "toilets",
        "cementerio|cemetery" to "cemetery",
        "museo|museum" to "museum",
        "polideportivo|sports centre" to "sports_centre",
    )

    /** Folded phrase -> kinds; longest phrases first. */
    val phrases: List<Pair<List<String>, Set<String>>> = raw.flatMap { (words, kinds) ->
        val ks = kinds.split(' ').toSet()
        val list = if ('|' in words) words.split('|') else words.split(' ')
        list.map { SearchText.tokens(it) to ks }
    }.sortedByDescending { it.first.size }

    /** Kinds named in [words] and the words left: ["farmacia","goya"] -> ({pharmacy}, ["goya"]). */
    fun split(words: List<String>): Pair<Set<String>, List<String>> {
        val kinds = HashSet<String>()
        val used = BooleanArray(words.size)
        for ((p, ks) in phrases) {
            var i = 0
            while (i + p.size <= words.size) {
                if ((0 until p.size).all { !used[i + it] && words[i + it] == p[it] }) {
                    kinds += ks; for (k in 0 until p.size) used[i + k] = true
                }
                i++
            }
        }
        return kinds to words.filterIndexed { i, _ -> !used[i] }
    }
}

/** Builds, keeps and opens the indexes (one per installed zone + the bundled world map). */
object MapSearchIndex {
    const val WORLD = "world"
    data class Build(val title: String, val progress: Float)
    /** Indexes being built (name -> title, progress), for the search panel. */
    val building = mutableStateMapOf<String, Build>()

    @OptIn(ExperimentalCoroutinesApi::class)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default.limitedParallelism(1))
    private val jobs = HashMap<String, Job>()
    private val readers = HashMap<String, SearchIndexReader>()
    private val zonesByName = HashMap<String, MapZone>()
    private val lock = Mutex()

    fun nameOf(zone: MapZone) = "z-" + zone.id
    private fun metaOf(zone: MapZone) = "zone:${zone.id}:${zone.installed}:${zone.size}"

    /**
     * Called whenever the installed zones change (MapZones.reload): drops the indexes of deleted zones,
     * stops their builds, and builds what is missing or out of date (world first: it takes a second).
     */
    fun sync(zones: List<MapZone>) {
        if (!SearchStore.supported) return
        CoroutineScope(Dispatchers.Default).launch {
            lock.withLock {
                zonesByName.clear(); zones.forEach { zonesByName[nameOf(it)] = it }
                val wanted = zonesByName.keys + WORLD
                (jobs.keys - wanted).forEach { jobs.remove(it)?.cancel(); building.remove(it) }
                (readers.keys - wanted).forEach { readers.remove(it)?.close() }
                SearchStore.names().filter { it !in wanted }.forEach { SearchStore.delete(it) }
                // A zone replaced by a newer copy: its open index is out of date.
                for ((n, r) in readers.entries.toList()) {
                    val z = zonesByName[n] ?: continue
                    if (r.meta != metaOf(z)) { r.close(); readers.remove(n) }
                }
            }
            queue(WORLD, null)
            zones.forEach { queue(nameOf(it), it) }
        }
    }

    private suspend fun queue(name: String, zone: MapZone?) {
        lock.withLock {
            if (jobs[name]?.isActive == true) return
            if (valid(name, zone)) return
            building[name] = Build(zone?.title ?: "", 0f)
            jobs[name] = scope.launch {
                val ctx = coroutineContext
                try {
                    val (meta, scan) = if (zone == null) SearchStore.worldScan() ?: return@launch
                    else metaOf(zone) to (SearchStore.scan(zone) ?: return@launch)
                    try {
                        SearchStore.write(name) { sink ->
                            val st = SearchIndexBuilder.build(
                                scan, sink, meta, ::nowMillis,
                                progress = { p -> if (building.containsKey(name)) building[name] = Build(zone?.title ?: "", p) },
                                checkCancel = { ctx.ensureActive() },
                            )
                            lastStats[name] = st
                        }
                    } finally { scan.close() }
                    // Open it now, so the search uses it as soon as the progress line goes away.
                    lock.withLock { valid(name, zone) }
                } catch (e: kotlinx.coroutines.CancellationException) {
                    throw e
                } catch (_: Throwable) {
                    // A damaged zone file: no search there (the map still shows what it can).
                } finally {
                    building.remove(name)
                    lock.withLock { if (jobs[name] === ctx[Job]) jobs.remove(name) }
                }
            }
        }
    }

    /** Stats of the builds of this run (for the README measurements and the tests). */
    val lastStats = HashMap<String, IndexStats>()

    /** True when [name] has an index for this version of the map (opened and kept). Lock held. */
    private fun valid(name: String, zone: MapZone?): Boolean {
        readers[name]?.let { r -> if (zone == null || r.meta == metaOf(zone)) return true; r.close(); readers.remove(name) }
        val src = SearchStore.open(name) ?: return false
        val r = runCatching { SearchIndexReader(src) }.getOrNull() ?: run { src.close(); return false }
        val ok = if (zone == null) SearchStore.worldScanKey()?.let { it == r.meta } ?: true else r.meta == metaOf(zone)
        if (!ok) { r.close(); return false }
        readers[name] = r
        return true
    }

    /** Indexes ready to search (not those being built), with their zone (null = world). */
    suspend fun ready(): List<Triple<String, SearchIndexReader, MapZone?>> = lock.withLock {
        readers.entries.filter { it.key !in building }.map { Triple(it.key, it.value, zonesByName[it.key]) }
    }
}

/** The world index is valid while the bundled file is the same (its key is its size; read without building). */
private fun SearchStore.worldScanKey(): String? = worldKeyCache ?: worldScan()?.let { (k, s) -> s.close(); worldKeyCache = k; k }
private var worldKeyCache: String? = null

object MapSearch {
    private val number = Regex("""^(.*\D)[\s,]+(?:n[º°o.]?\s*)?(\d{1,4}\s?[a-zA-Z]?)$""")

    /**
     * Searches everything for [query]. [lat]/[lon]: where distances are measured from (my position or the
     * centre of the map). [points]: my points and Mi plan points (decrypted, in memory). [lang]: names shown.
     */
    suspend fun search(query: String, lat: Double, lon: Double, points: List<MyPoint>, lang: String): SearchResult = withContext(Dispatchers.Default) {
        val q = query.trim()
        val words = SearchText.tokens(q)
        if (q.length < 2 || words.isEmpty()) return@withContext SearchResult(q, emptyList())
        CoordParse.parse(q)?.let { (la, lo) ->
            return@withContext SearchResult(q, listOf(SearchHit(HitSource.COORDS, Coords.toDecimal(la, lo), "coords", la, lo, 1000.0)))
        }
        val hits = ArrayList<SearchHit>()
        // 1. My points: always first when they match.
        for (p in points) {
            val r = IndexRecord(SearchIndex.POI, p.type, 0, p.name, "", p.lat, p.lon)
            if (!SearchIndexReader.matches(r, words) && !SearchText.tokens(p.note).let { n -> words.all { w -> n.any { it.startsWith(w) } } }) continue
            hits += SearchHit(HitSource.MINE, p.name, p.type, p.lat, p.lon, textScore(p.name, "", words) + 40 - distPenalty(lat, lon, p.lat, p.lon), pointId = p.id)
        }
        // 2. Indexes.
        val (kinds, rest) = SearchKinds.split(words)
        val addr = number.matchEntire(q)?.let { m -> SearchText.tokens(m.groupValues[1]).takeIf { it.joinToString("").length >= 3 }?.let { it to m.groupValues[2] } }
        val readers = MapSearchIndex.ready()
        val roadsForNumber = ArrayList<Pair<IndexRecord, String>>()
        for ((name, reader, _) in readers) {
            coroutineContext.ensureActive()
            // An index closed meanwhile (its zone deleted or updated) is just skipped.
            try {
                for (r in reader.find(words)) hits += hit(r, words, lat, lon, name, kinds)
                if (kinds.isNotEmpty() && rest.isNotEmpty()) for (r in reader.find(rest)) {
                    if (r.kind in kinds) hits += hit(r, rest, lat, lon, name, kinds).let { it.copy(score = it.score + 15) }
                }
                if (addr != null) for (r in reader.find(addr.first)) if (r.cls == SearchIndex.ROAD) {
                    roadsForNumber += r to name
                    hits += hit(r, addr.first, lat, lon, name, kinds)
                }
            } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (_: Throwable) {}
        }
        // 3. "farmacia" alone: the nearest pharmacies, named or not, read from the tiles around.
        if (kinds.isNotEmpty() && rest.isEmpty()) hits += runCatchingSearch { nearestOfKinds(kinds, lat, lon, lang) }.orEmpty()
        // 4. "Calle Mayor 5": the address point with that number next to that street.
        var numberMissing: String? = null
        if (addr != null && roadsForNumber.isNotEmpty()) {
            val found = runCatchingSearch { houseNumber(roadsForNumber, addr.first, addr.second, lat, lon) }
            if (found != null) hits += found else numberMissing = addr.second
        }
        // The town of each result (a scan of the zone's towns) only for the best ones.
        val byName = readers.associate { it.first to it.second }
        val top = hits.sortedByDescending { it.score }.take(300).map { h ->
            val reader = h.index?.let { byName[it] }
            if (h.context != null || reader == null || h.index == MapSearchIndex.WORLD || h.source == HitSource.MINE ||
                h.source == HitSource.PLACE && (h.kind in SearchIndex.TOWNS || h.kind in setOf("region", "state", "country"))) h
            else h.copy(context = runCatching { reader.locality(h.lat, h.lon) }.getOrNull()?.takeIf { SearchText.key(it) != SearchText.key(h.name) })
        }
        SearchResult(q, rank(top, lang), numberMissing)
    }

    /** Damaged or vanished map data never breaks the search (cancellation still stops it). */
    private inline fun <T> runCatchingSearch(block: () -> T): T? =
        try { block() } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (_: Throwable) { null }

    private fun hit(r: IndexRecord, words: List<String>, lat: Double, lon: Double, index: String, kinds: Set<String>): SearchHit {
        val src = when (r.cls) { SearchIndex.PLACE -> HitSource.PLACE; SearchIndex.ROAD -> HitSource.ROAD; SearchIndex.WATER -> HitSource.WATER; else -> HitSource.POI }
        var s = textScore(r.name, r.alt, words) + kindBoost(r) - distPenalty(lat, lon, r.lat, r.lon)
        val kindOnly = kinds.isNotEmpty() && SearchKinds.split(words).second.isEmpty()
        // "farmacia" alone: pharmacies by distance only, like the unnamed ones read from the tiles ("Farmacia" as a
        // name says nothing more); "hospital" alone means hospitals, not the village called Hospital.
        if (kindOnly && r.kind in kinds) s = nearScore(Coords.distance(lat, lon, r.lat, r.lon))
        else if (r.kind in kinds) s += 10
        else if (kindOnly) s -= 20
        return SearchHit(src, r.name, r.kind, r.lat, r.lon, s, alt = r.alt.takeIf { it.isNotEmpty() }, index = index)
    }

    /** Score of a place found by its kind: 95 next to me, 75 at 10 km. */
    internal fun nearScore(distanceM: Double): Double = 95.0 - 20 * log10(1 + distanceM / 1000.0)

    /** 0..100: whole name = query, name starts with it, every word found. Alternative names count a bit less. */
    internal fun textScore(name: String, alt: String, words: List<String>): Double {
        val q = words.joinToString(" ")
        fun one(n: String): Double {
            val k = SearchText.key(n)
            val t = SearchText.tokens(n)
            return when {
                k == q -> 100.0
                k.startsWith(q) -> 85.0
                t.isNotEmpty() && t.first().startsWith(words.first()) -> 70.0
                else -> 60.0
            } + words.count { w -> w in t } * 2.0 - t.size * 0.5
        }
        var best = one(name)
        if (alt.isNotEmpty()) for (a in alt.split(SearchIndex.ALT_SEP)) best = maxOf(best, one(a.substringAfter(':')) - 2)
        return best
    }

    private val usefulKinds = org.offark.app.maps.poi.PoiGroup.allKinds

    internal fun kindBoost(r: IndexRecord): Double = when (r.cls) {
        SearchIndex.PLACE -> when (r.kind) {
            "country" -> 40.0
            "region", "state", "province" -> 25.0
            "city" -> 18.0 + r.rank * 1.5
            "town" -> 15.0 + r.rank
            "village" -> 12.0 + r.rank
            else -> 10.0 + r.rank * 0.5
        }
        SearchIndex.POI -> if (r.kind in usefulKinds) 8.0 else 0.0
        SearchIndex.ROAD -> 4.0
        else -> 2.0
    }

    /** 0 next to me, 10 at 10 km, 20 at 100 km, 30 at 1 000 km. */
    internal fun distPenalty(lat: Double, lon: Double, la: Double, lo: Double): Double =
        10 * log10(1 + Coords.distance(lat, lon, la, lo) / 1000.0)

    /** Best first; the same name of the same class close by is one result (a street in several tiles, a place in two maps). */
    internal fun rank(hits: List<SearchHit>, lang: String, max: Int = 40): List<SearchHit> {
        val out = ArrayList<SearchHit>()
        val kept = ArrayList<SearchHit>() // as found (out has the names in the user's language)
        for (h in hits.sortedByDescending { it.score }) {
            val k = SearchText.key(h.name)
            val near = when {
                h.source == HitSource.PLACE -> 20_000.0
                h.source == HitSource.ROAD -> 2_500.0
                h.source == HitSource.WATER -> 5_000.0
                k.isEmpty() -> 5.0 // unnamed pharmacies next to each other are different places
                else -> 300.0
            }
            val cls = if (h.source == HitSource.NEAR) HitSource.POI else h.source
            if (kept.any { o ->
                    (if (o.source == HitSource.NEAR) HitSource.POI else o.source) == cls && SearchText.key(o.name) == k &&
                        (h.source == HitSource.MINE && o.pointId == h.pointId || h.source != HitSource.MINE && Coords.distance(o.lat, o.lon, h.lat, h.lon) < near ||
                            // A long street: one result per town.
                            h.source == HitSource.ROAD && h.context != null && h.context == o.context)
                }) continue
            kept += h
            out += h.copy(name = localName(h, lang))
            if (out.size >= max) break
        }
        return out
    }

    private fun localName(h: SearchHit, lang: String): String =
        h.alt?.let { IndexRecord(0, "", 0, h.name, it, 0.0, 0.0).displayName(lang) } ?: h.name

    // ------------------------------------------------------------------ nearest of a kind
    private suspend fun nearestOfKinds(kinds: Set<String>, lat: Double, lon: Double, lang: String, max: Int = 8, maxRadiusM: Double = 15_000.0): List<SearchHit> {
        val zones = MapSearchIndex.ready().mapNotNull { it.third }.mapNotNull { PoiFiles.open(it) }
        val found = HashMap<String, SearchHit>()
        for (zone in zones) {
            val z = minOf(zone.maxZoom, PoiSearch.MAX_ZOOM)
            if (z < 12) continue
            val b = zone.bbox
            if (b.size == 4 && (lon < b[0] - 0.2 || lon > b[2] + 0.2 || lat < b[1] - 0.2 || lat > b[3] + 0.2)) continue
            val cx = TileMath.lonToX(lon, z); val cy = TileMath.latToY(lat, z)
            val tileM = TileMath.tileMetres(lat, z)
            val n = 1 shl z
            var r = 0
            while (r * tileM <= maxRadiusM && r < 40) {
                coroutineContext.ensureActive()
                for ((x, y) in PoiSearch.ring(cx, cy, r)) {
                    if (y !in 0 until n) continue
                    val bytes = zone.tile(z, ((x % n) + n) % n, y) ?: continue
                    for (p in PoiMvt.pois(bytes, z, ((x % n) + n) % n, y, kinds, lang)) {
                        val id = p.kind + "|" + (p.lat * 1e5).toLong() + "|" + (p.lon * 1e5).toLong()
                        val d = Coords.distance(lat, lon, p.lat, p.lon)
                        if (d <= maxRadiusM && id !in found) found[id] = SearchHit(HitSource.NEAR, p.name ?: "", p.kind, p.lat, p.lon, nearScore(d))
                    }
                }
                // Every tile not read yet is at least r tile widths away.
                val dists = found.values.map { Coords.distance(lat, lon, it.lat, it.lon) }.sorted()
                if (dists.size >= max && dists[max - 1] <= r * tileM) break
                r++
            }
        }
        return found.values.sortedByDescending { it.score }.take(max)
    }

    // ------------------------------------------------------------------ house numbers
    /**
     * The address point numbered [number] closest to the street [street] (within 60 m of its line), read
     * from the z15 tiles of the street's index entries near the best one. Null if the zone has no such
     * number (most of the basemap has no house numbers outside cities).
     */
    private suspend fun houseNumber(roads0: List<Pair<IndexRecord, String>>, street: List<String>, number: String, lat: Double, lon: Double): SearchHit? {
        val q = street.joinToString(" ")
        // Only zones cut at z15 have house numbers (an older z14 copy of the same area may also be installed).
        val zones = MapSearchIndex.ready().mapNotNull { (n, _, z) -> z?.let { n to it } }.toMap()
        val tilesOf = zones.mapNotNull { (n, z) -> PoiFiles.open(z)?.takeIf { it.maxZoom >= 15 }?.let { n to it } }.toMap()
        val roads = roads0.filter { it.second in tilesOf }
        if (roads.isEmpty()) return null
        // The street whose name fits best (exact, then starts with), nearest first.
        val best = roads.sortedWith(compareByDescending<Pair<IndexRecord, String>> { (r, _) ->
            val k = SearchText.key(r.name); if (k == q) 2 else if (k.startsWith(q) || k.endsWith(q)) 1 else 0
        }.thenBy { (r, _) -> Coords.distance(lat, lon, r.lat, r.lon) }).first()
        val key = SearchText.key(best.first.name)
        val tiles = tilesOf.getValue(best.second)
        val same = roads.filter { (r, n) -> n == best.second && SearchText.key(r.name) == key && Coords.distance(r.lat, r.lon, best.first.lat, best.first.lon) < 8_000 }
        val cells = LinkedHashSet<Pair<Int, Int>>()
        for ((r, _) in same.sortedBy { Coords.distance(it.first.lat, it.first.lon, best.first.lat, best.first.lon) }) {
            val x14 = TileMath.lonToX(r.lon, 14); val y14 = TileMath.latToY(r.lat, 14)
            for (dx in 0..1) for (dy in 0..1) cells += (2 * x14 + dx) to (2 * y14 + dy)
            if (cells.size >= 64) break
        }
        val num = SearchText.key(number).replace(" ", "")
        val lines = ArrayList<DoubleArray>(); val pts = ArrayList<Pair<Double, Double>>()
        for ((x, y) in cells) {
            coroutineContext.ensureActive()
            val b = tiles.tile(15, x, y) ?: continue
            val (l, p) = SearchMvt.streetAndNumbers(b, 15, x, y, key, num)
            lines += l; pts += p
        }
        if (lines.isEmpty() || pts.isEmpty()) return null
        val unitM = TileMath.tileMetres(best.first.lat, 15)
        var bestPt: Pair<Double, Double>? = null; var bestD = 60.0
        for (p in pts) {
            var d = Double.MAX_VALUE
            for (l in lines) for (i in 0 until l.size / 2 - 1) d = minOf(d, segDist(p.first, p.second, l[2 * i], l[2 * i + 1], l[2 * i + 2], l[2 * i + 3]) * unitM)
            if (d < bestD) { bestD = d; bestPt = p }
        }
        val p = bestPt ?: return null
        val la = TileMath.yToLat(p.second, 15); val lo = TileMath.xToLon(p.first, 15)
        return SearchHit(
            HitSource.ADDRESS, best.first.name + " " + number.uppercase().replace(" ", ""), "address", la, lo, 150.0,
            index = best.second,
        )
    }

    private fun segDist(px: Double, py: Double, ax: Double, ay: Double, bx: Double, by: Double): Double {
        val dx = bx - ax; val dy = by - ay
        val l2 = dx * dx + dy * dy
        val t = if (l2 == 0.0) 0.0 else (((px - ax) * dx + (py - ay) * dy) / l2).coerceIn(0.0, 1.0)
        val ex = ax + t * dx - px; val ey = ay + t * dy - py
        return sqrt(ex * ex + ey * ey)
    }
}
