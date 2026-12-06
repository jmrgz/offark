package org.offark.app.maps.search

import org.offark.app.maps.poi.TileMath
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class SearchTest {
    // ------------------------------------------------------------------ text
    @Test
    fun foldsAccentsAndCase() {
        assertEquals("alcala de henares", SearchText.fold("Alcalá de Henares"))
        assertEquals("espana", SearchText.fold("ESPAÑA"))
        assertEquals("strasse", SearchText.fold("Straße"))
        assertEquals("sao joao", SearchText.fold("São João"))
        assertEquals("lodz", SearchText.fold("Łódź"))
        assertEquals("москва", SearchText.fold("Москва"))
        assertEquals(listOf("l", "hospitalet", "de", "llobregat"), SearchText.tokens("l'Hospitalet de Llobregat"))
        assertEquals(listOf("c", "mayor", "5"), SearchText.tokens("C/ Mayor, 5"))
        assertEquals("hospital universitario la paz", SearchText.key("  Hospital  Universitario  La Paz "))
        assertEquals(setOf("hospital", "universitario", "paz"), SearchText.indexTokens("Hospital Universitario La Paz"))
    }

    @Test
    fun kindWordsAreSplitFromNames() {
        assertEquals(setOf("pharmacy") to listOf("goya"), SearchKinds.split(SearchText.tokens("Farmacia Goya")))
        val (k, rest) = SearchKinds.split(SearchText.tokens("centro de salud"))
        assertTrue("clinic" in k && rest.isEmpty())
        assertEquals(setOf("fuel"), SearchKinds.split(SearchText.tokens("gas station")).first)
        assertTrue(SearchKinds.split(SearchText.tokens("Gran Vía")).first.isEmpty())
    }

    // ------------------------------------------------------------------ index
    private val z = 15
    private fun tx(lon: Double) = TileMath.lonToX(lon, z)
    private fun ty(lat: Double) = TileMath.latToY(lat, z)

    /** Two neighbouring z15 tiles of Madrid with places, pois, a street crossing both, a river. */
    private fun madrid(): List<Triple<Int, Int, ByteArray>> {
        val x = tx(-3.6915).let { it - it % 2 }; val y = ty(40.4780) // x even: both tiles in one z14 cell
        val w = TileMath.xToLon(x.toDouble(), z); val e = TileMath.xToLon(x + 1.0, z)
        val n = TileMath.yToLat(y.toDouble(), z); val s = TileMath.yToLat(y + 1.0, z)
        val midLat = (n + s) / 2
        val t1 = TestMvt.tile(z, x, y, mapOf(
            "places" to listOf(
                TestMvt.point(midLat, w + 0.001, "kind" to "locality", "kind_detail" to "city", "name" to "Madrid", "population_rank" to 15),
                TestMvt.point(midLat + 0.001, w + 0.002, "kind" to "neighbourhood", "kind_detail" to "quarter", "name" to "La Paz", "population_rank" to 3),
            ),
            "pois" to listOf(
                TestMvt.point(midLat, w + 0.003, "kind" to "hospital", "name" to "Hospital Universitario La Paz"),
                TestMvt.point(midLat - 0.001, w + 0.003, "kind" to "pharmacy", "name" to "Farmacia Alcalá"),
                TestMvt.point(midLat - 0.001, w + 0.004, "kind" to "pharmacy"), // no name: not indexed
                TestMvt.point(midLat - 0.0012, w + 0.004, "kind" to "bus_stop", "name" to "La Paz"), // stops are left out
            ),
            "roads" to listOf(TestMvt.line(listOf(midLat to w + 0.0005, midLat to e + 0.0005), "kind" to "major_road", "name" to "Calle de Alcalá")),
            "water" to listOf(TestMvt.line(listOf(n to w, s to e), "kind" to "river", "name" to "Río Manzanares")),
        ))
        // The next tile east: the same street again (same z14 cell: one record), another pharmacy.
        val t2 = TestMvt.tile(z, x + 1, y, mapOf(
            "roads" to listOf(TestMvt.line(listOf(midLat to e - 0.0005, midLat to e + 0.002), "kind" to "major_road", "name" to "Calle de Alcalá")),
            "pois" to listOf(TestMvt.point(midLat, e + 0.001, "kind" to "pharmacy", "name" to "Farmacia Goya")),
        ))
        return listOf(Triple(x, y, t1), Triple(x + 1, y, t2))
    }

    @Test
    fun indexFindsNamesAccentAndCaseInsensitive() {
        val r = TestMvt.build(z, madrid())
        assertEquals(listOf("Hospital Universitario La Paz", "La Paz").sorted(), r.find(SearchText.tokens("la paz")).map { it.name }.sorted())
        assertEquals(listOf("Calle de Alcalá", "Farmacia Alcalá"), r.find(SearchText.tokens("ALCALA")).map { it.name }.sorted())
        // Prefix of the last word, any word of the name
        assertEquals(listOf("Hospital Universitario La Paz"), r.find(SearchText.tokens("univ")).map { it.name })
        assertEquals(listOf("Río Manzanares"), r.find(SearchText.tokens("rio manz")).map { it.name })
        // Every word must match
        assertTrue(r.find(SearchText.tokens("hospital goya")).isEmpty())
        // Stopwords alone find nothing (they are not in the index); unnamed pois are not indexed
        assertTrue(r.find(SearchText.tokens("la")).isEmpty())
        assertEquals(2, r.find(SearchText.tokens("farmacia")).size)
        // The street crossing two tiles of the same area is one record; kinds come from kind_detail
        assertEquals(1, r.find(SearchText.tokens("calle de alcala")).size)
        assertEquals("city", r.find(listOf("madrid")).single().kind)
        assertEquals("quarter", r.find(listOf("paz")).first { it.name == "La Paz" }.kind)
    }

    @Test
    fun manySegmentsGiveTheSameAnswers() {
        val one = TestMvt.build(z, madrid())
        val many = TestMvt.build(z, madrid(), segmentRecords = 2)
        for (q in listOf("la paz", "alcala", "farmacia", "madrid", "rio")) {
            // Dedupe is per segment (a street at a segment boundary may come twice; MapSearch.rank merges them)
            assertEquals(one.find(SearchText.tokens(q)).map { it.name }.toSet(), many.find(SearchText.tokens(q)).map { it.name }.toSet(), q)
        }
    }

    @Test
    fun localityGivesTheTownOfAPlace() {
        val r = TestMvt.build(z, madrid())
        val h = r.find(listOf("hospital")).single()
        assertEquals("Madrid", r.locality(h.lat, h.lon))
        assertNull(r.locality(41.5, 2.0))
    }

    @Test
    fun alternativeNamesAreSearchableAndShown() {
        val x = tx(-0.1276); val y = ty(51.5072)
        val t = TestMvt.tile(z, x, y, mapOf("places" to listOf(
            TestMvt.point(TileMath.yToLat(y + 0.5, z), TileMath.xToLon(x + 0.5, z), "kind" to "locality", "kind_detail" to "city", "name" to "London", "name:es" to "Londres", "population_rank" to 16),
        )))
        val r = TestMvt.build(z, listOf(Triple(x, y, t)))
        val rec = r.find(listOf("londres")).single()
        assertEquals("Londres", rec.displayName("es"))
        assertEquals("London", rec.displayName("en"))
    }

    // ------------------------------------------------------------------ ranking
    @Test
    fun rankingPrefersExactNearAndImportant() {
        val lat = 40.4168; val lon = -3.7038
        fun place(name: String, kind: String, rank: Int, la: Double, lo: Double) = IndexRecord(SearchIndex.PLACE, kind, rank, name, "", la, lo)
        fun score(r: IndexRecord, q: String) = SearchText.tokens(q).let { w -> MapSearch.textScore(r.name, r.alt, w) + MapSearch.kindBoost(r) - MapSearch.distPenalty(lat, lon, r.lat, r.lon) }
        // Exact name beats "starts with" beats "a later word"
        val w = SearchText.tokens("alcala")
        assertTrue(MapSearch.textScore("Alcalá", "", w) > MapSearch.textScore("Alcalá de Henares", "", w))
        assertTrue(MapSearch.textScore("Alcalá de Henares", "", w) > MapSearch.textScore("Calle de Alcalá", "", w))
        // The big city far away beats a hamlet of the same name nearby; between equals, the nearer wins
        assertTrue(score(place("Toledo", "city", 12, 39.86, -4.02), "toledo") > score(place("Toledo", "hamlet", 1, 40.5, -3.6), "toledo"))
        assertTrue(score(place("San Isidro", "suburb", 3, 40.40, -3.72), "san isidro") > score(place("San Isidro", "suburb", 3, 41.6, -0.9), "san isidro"))
        // Duplicates: one per area; my points first
        val hits = listOf(
            SearchHit(HitSource.ROAD, "Calle Mayor", "minor_road", 40.4155, -3.7074, 70.0, "Madrid"),
            SearchHit(HitSource.ROAD, "Calle Mayor", "minor_road", 40.4160, -3.7100, 69.0, "Madrid"),
            SearchHit(HitSource.ROAD, "Calle Mayor", "minor_road", 40.4820, -3.3640, 60.0, "Alcalá de Henares"),
            SearchHit(HitSource.MINE, "Casa de la abuela", "home", 40.0, -3.0, 140.0, pointId = "p1"),
        )
        val ranked = MapSearch.rank(hits, "es")
        assertEquals(listOf("Casa de la abuela", "Calle Mayor", "Calle Mayor"), ranked.map { it.name })
        assertEquals(listOf(null, "Madrid", "Alcalá de Henares"), ranked.map { it.context })
        // The same city from two maps (bundled world + a world zone), shown in Spanish: one result
        val london = SearchHit(HitSource.PLACE, "London", "city", 51.507, -0.128, 90.0, alt = "es:Londres", index = "world")
        assertEquals(listOf("Londres"), MapSearch.rank(listOf(london, london.copy(lat = 51.51, score = 89.0, index = "z-mundo")), "es").map { it.name })
    }
}
