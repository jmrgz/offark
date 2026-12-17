package org.offark.app.kit

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import org.offark.app.kit.KitTestSupport.catalog
import org.offark.app.kit.KitTestSupport.fixture

class KitPlanAndSourcesTest {
    /** Items with a non-free or unclear licence, out of every profile since 18 nov 2026 (option B). */
    private val APP_LANGS = listOf("es", "en", "fr", "pt")
    private val THIRD_PARTY = listOf("medlineplus_es", "post_disaster_en", "knots_en", "water_en", "food_prep_en", "lowtech_mul")

    // ------------------------------------------------------------------ planning
    @Test
    fun detailedZonesReachZ15SoPharmaciesAndWaterAreThere() {
        // Protomaps puts pharmacy, drinking_water, water_point, shelter and toilets only in z15 tiles.
        val z15 = org.offark.app.maps.poi.PoiSearch.MAX_ZOOM
        assertEquals(z15, catalog.items.first { it.id == "maps_zone" }.maxzoom)
        for (r in catalog.mapRegions) {
            if (r.name == "mundo-basico") assertEquals(6, r.maxzoom) else assertEquals(z15, r.maxzoom, r.name)
            assertNotNull(r.sizeMb, r.name)
        }
        assertEquals(z15, KitZone.custom("mi-zona", listOf(-3.9, 40.3, -3.5, 40.6))!!.maxzoom)
        assertNull(KitZone.custom("mi-zona", listOf(-3.9, 40.3, -3.5, 40.6), 16), "beyond the planet build")
    }

    @Test
    fun everyProfileWithSpainAndPortugalAtZ15FitsItsDrive() {
        val zones = listOf("espana", "portugal").map { n -> catalog.region(n)!!.let { KitZone(it.name, it.title, it.bbox, it.maxzoom) } }
        for ((name, p) in catalog.profiles) {
            val plan = KitPlanner.plan(catalog, KitRequest(name, setOf("es", "en"), zones))
            assertTrue(plan.tasks.filter { it.catalogId == "maps_zone" }.all { it.estimatedBytes != null })
            assertTrue(plan.estimatedBytes < p.maxGb * 1e9, "$name: ${plan.estimatedBytes / 1e9} GB > ${p.maxGb} GB")
        }
    }

    @Test
    fun essentialProfileWithSpanishAndEnglish() {
        val zone = catalog.region("madrid-ciudad")!!.let { KitZone(it.name, it.title, it.bbox, it.maxzoom) }
        val plan = KitPlanner.plan(catalog, KitRequest("esencial", setOf("es", "en"), listOf(zone)))
        val keys = plan.tasks.map { it.key }
        // Every esencial item of the catalogue, ES and EN, plus the zone
        val expected = catalog.items.filter { "esencial" in it.profiles && !it.perRegion && KitRequest.inLanguages(it, setOf("es", "en")) }
            .map { it.id }.toSet() + "maps_zone:madrid-ciudad"
        // (translation models are one task per file: compared by catalogue id)
        assertEquals(expected, plan.tasks.map { if (it.type == "mt") it.catalogId else it.key }.toSet())
        // The app itself first (no critical item is in a profile since licence option B, 18 nov 2026)
        assertEquals("offark_apk", keys.first())
        // Third-party content (option B) is in no profile
        for (id in THIRD_PARTY) assertTrue(id !in keys, id)
        assertTrue(plan.unsupported.isEmpty(), "esencial has no obf: ${plan.unsupported}")
        val z = plan.tasks.first { it.key == "maps_zone:madrid-ciudad" }
        assertEquals(KitSource.Protomaps(KitZone("madrid-ciudad", "Madrid (ciudad)", listOf(-3.80, 40.36, -3.60, 40.50), 15)), z.source)
        val world = plan.tasks.first { it.key == "maps_world_basic" }.source as KitSource.Protomaps
        assertTrue(world.zone.isWorld); assertEquals(6, world.zone.maxzoom); assertEquals("mundo-basico", world.zone.name)
        // Licences: reviewed ones carried, license_check ones null (knots, added by hand, comes first: critical)
        assertEquals("CC-BY-SA-4.0", plan.tasks.first { it.key == "wikipedia_es_med" }.license)
        val withKnots = KitPlanner.plan(catalog, KitRequest("esencial", setOf("es", "en"), include = setOf("knots_en")))
        assertNull(withKnots.tasks.first { it.key == "knots_en" }.license)
        assertEquals("knots_en", withKnots.tasks.first().key)
        // Catalogue regions carry their measured size (size_mb)
        assertEquals(19_400_000L, z.estimatedBytes)
    }

    @Test
    fun languageFilterExcludeIncludeAndUnsupported() {
        val only = KitPlanner.plan(catalog, KitRequest("completo", setOf("es"), exclude = setOf("ifixit_es"), include = setOf("llama32_3b"),
            zones = listOf(KitZone("espana", "España", listOf(-18.4, 27.5, 4.4, 43.9), 16))))
        val keys = only.tasks.map { it.key }.toSet()
        assertTrue("knots_en" !in keys && "appropedia_en" !in keys, "English ZIMs left out")
        assertTrue("wikipedia_es_nopic" in keys && "ifixit_es" !in keys && "llama32_3b" in keys)
        assertTrue("lowtech_mul" !in keys, "lowtech is in no profile (third party)")
        // maxzoom capped by the catalogue (15)
        assertEquals(15, (only.tasks.first { it.key == "maps_zone:espana" }.source as KitSource.Protomaps).zone.maxzoom)
        // completo + zones: everything can be downloaded on the phone (no OsmAnd .obf maps since 21 nov 2026)
        assertTrue(only.unsupported.isEmpty(), "${only.unsupported}")
        val mul = KitPlanner.plan(catalog, KitRequest("completo", setOf("es"), include = setOf("lowtech_mul")))
        assertTrue(mul.tasks.any { it.key == "lowtech_mul" }, "'mul' kept with any language")
    }

    // ------------------------------------------------------------------ owner feedback 18 nov 2026
    @Test
    fun thirdPartyContentIsOptionalAndInNoProfile() {
        // docs/LICENCIAS_CATALOGO.md, option B applied
        for (id in THIRD_PARTY) {
            val it = catalog.item(id)!!
            assertTrue(it.profiles.isEmpty(), "$id is in ${it.profiles}")
            assertTrue(it.optional && it.thirdParty && !it.licenseNote.isNullOrBlank(), id)
        }
        // Third-party items are never in a profile
        assertTrue(catalog.items.filter { it.thirdParty }.all { it.profiles.isEmpty() })
    }

    @Test
    fun everyShownItemHasAPlainDescriptionInTheFourAppLanguages() {
        for (it in catalog.items.filter { !it.planned }) for (l in APP_LANGS)
            assertNotNull(catalog.itemText[it.id]?.get(l), "${it.id}: no item_text $l")
        assertEquals("Esta app, para instalarla en otros móviles sin internet", catalog.text("offark_apk", "es"))
        assertEquals("Cette appli, pour l’installer sur d’autres téléphones sans internet", catalog.text("offark_apk", "fr"))
        assertEquals(catalog.text("offark_apk", "en"), catalog.text("offark_apk", "de"), "falls back to English")
    }

    @Test
    fun titlesAndLicenceNotesAreShownInTheAppLanguage() {
        // A title written in one language (Spanish words, or English ones) has its four translations.
        val spanishWords = Regex("\\b(sin|medicina|niños|libros|Traductor|Mundo|resúmenes)\\b")
        val englishWords = Regex("\\b(medicine|books|Water|Knots|Food|translator|kids|technology|agriculture|guides)\\b")
        for (it in catalog.items.filter { !it.planned && it.title != null }) {
            if (spanishWords.containsMatchIn(it.title!!) || englishWords.containsMatchIn(it.title!!))
                for (l in APP_LANGS) assertNotNull(catalog.itemTitle[it.id]?.get(l), "${it.id} (${it.title}): no item_title $l")
        }
        val wiki = catalog.item("wikipedia_es_med")!!
        assertEquals("Wikipedia: medicina (ES)", catalog.title(wiki, "es"))
        assertEquals("Wikipedia: medicine (ES)", catalog.title(wiki, "en"))
        assertEquals("Wikipédia : médecine (ES)", catalog.title(wiki, "fr"))
        assertEquals("OffArk", catalog.title(catalog.item("offark_apk")!!, "pt"), "brands keep their name")
        // Planned tasks keep the catalogue title; the screen swaps it and keeps the "(1/6)"
        assertEquals("Spanish ↔ English translator (1/6)", catalog.taskTitle("mt_es_en", "Traductor español ↔ inglés (1/6)", "en"))
        assertEquals("Madrid (ciudad)", catalog.taskTitle("maps_zone", "Madrid (ciudad)", "en"))
        // Licence notes: never the internal Spanish one to someone who does not read Spanish
        for (it in catalog.items.filter { it.thirdParty }) for (l in APP_LANGS)
            assertNotNull(catalog.licenseText(it, l), "${it.id}: no license_text $l")
        assertTrue(catalog.licenseText(catalog.item("ifixit_es")!!, "pt")!!.startsWith("Não comercial"))
        val noText = catalog.item("mdwiki_en")!!
        assertEquals(noText.licenseNote, catalog.licenseText(noText, "es"))
        assertNull(catalog.licenseText(noText, "en"))
    }

    @Test
    fun guidesOnlySuggestLibrariesAPackOffers() {
        // Old guide references (Ready.gov, Wikivoyage) and third-party content are never suggested.
        assertNull(catalog.suggestion("zim", "ready.gov_es_all", "es"))
        assertNull(catalog.suggestion("zim", "wikivoyage_es_all_maxi", "es"))
        assertNull(catalog.suggestion("zim", "zimgit-water_en", "en"))
        assertEquals("wikipedia_es_med", catalog.suggestion("zim", "wikipedia_es_medicine_maxi", "es")?.id)
        // In the reader's language or English: no Spanish library for a French reader, English ones are fine
        assertNull(catalog.suggestion("zim", "wikipedia_es_medicine_maxi", "fr"))
        assertEquals("appropedia_en", catalog.suggestion("zim", "appropedia_en_all_maxi", "fr")?.id)
        assertEquals("gutenberg_es", catalog.suggestion("zim", "gutenberg_es_all", "es")?.id, "the Leisure pack offers it")
    }

    @Test
    fun theEssentialPackHasTheTranslatorOfEveryAppLanguage() {
        // Each app language gets its own <-> English translator in the essential pack (what its card promises).
        for (app in listOf("es", "fr", "pt")) {
            val langs = KitRequest.defaultLanguages(app)
            val mt = KitPlanner.plan(catalog, KitRequest("esencial", langs)).tasks.filter { it.type == "mt" }.map { it.catalogId }.toSet()
            assertEquals(setOf("mt_${app}_en"), mt, app)
        }
        // English alone: no pair to pick (the others are offered one by one)
        assertTrue(KitPlanner.plan(catalog, KitRequest("esencial", setOf("en"))).tasks.none { it.type == "mt" })
    }

    @Test
    fun translatorsForOtherLanguagesCanBeAddedByHand() {
        // Ukrainian and Arabic are not reading languages of the wizard: added by hand, they are planned anyway.
        val uk = catalog.item("mt_uk_en")!!
        val plan = KitPlanner.plan(catalog, KitRequest("esencial", setOf("es"), include = setOf("mt_uk_en", "knots_en")))
        assertTrue(plan.tasks.any { it.catalogId == "mt_uk_en" }, "translator added by hand")
        assertTrue(plan.tasks.none { it.catalogId == "knots_en" }, "an English library still follows the languages")
        // What "Avanzado" ticks is what the plan takes
        assertTrue(!KitRequest.picked(uk, "esencial", setOf("es"), emptySet(), emptySet(), catalog), "not in Essential")
        assertTrue(KitRequest.picked(uk, "completo", setOf("es"), emptySet(), emptySet(), catalog), "every translator in Complete")
        assertTrue(KitRequest.picked(uk, "esencial", setOf("es"), setOf("mt_uk_en"), emptySet(), catalog))
        assertTrue(!KitRequest.picked(uk, "completo", setOf("es"), setOf("mt_uk_en"), setOf("mt_uk_en"), catalog))
        assertTrue(!KitRequest.picked(catalog.item("knots_en")!!, "esencial", setOf("es"), setOf("knots_en"), emptySet(), catalog))
        for (it in catalog.items.filter { !it.perRegion }) for (p in listOf("esencial", "completo")) {
            val inPlan = KitPlanner.plan(catalog, KitRequest(p, setOf("es"))).tasks.any { t -> t.catalogId == it.id }
            assertEquals(inPlan, KitRequest.picked(it, p, setOf("es"), emptySet(), emptySet(), catalog), "${it.id} in $p")
        }
    }

    @Test
    fun profileSizesAndRecommendedDrives() {
        // Packs alone (no zones), Spanish + English, as "Preparar Mi kit" shows them
        val sizes = catalog.profiles.keys.associateWith { p -> KitPlanner.plan(catalog, KitRequest(p, setOf("es", "en"))).estimatedBytes }
        println("profile sizes (ES+EN): " + sizes.map { (p, b) -> "$p=${b / 1e9} GB -> ${KitSizes.recommendedDriveGb(b)} GB" })
        assertEquals(8, KitSizes.recommendedDriveGb(sizes.getValue("esencial")))
        assertEquals(64, KitSizes.recommendedDriveGb(sizes.getValue("completo")))
        // Smallest standard size >= total x 1.15
        assertEquals(8, KitSizes.recommendedDriveGb(0))
        assertEquals(8, KitSizes.recommendedDriveGb(6_900_000_000))
        assertEquals(16, KitSizes.recommendedDriveGb(7_000_000_000))
        assertEquals(1000, KitSizes.recommendedDriveGb(800_000_000_000))
        assertNull(KitSizes.recommendedDriveGb(900_000_000_000))
    }

    @Test
    fun mapsOnlyAndNoLibraries() {
        // "Ninguna" + maps: the world map and the zones, nothing else
        val zone = KitZone.around(40.4168, -3.7038, 50, "Mi zona (50 km)")!!
        val maps = KitPlanner.plan(catalog, KitRequest("none", setOf("es", "en"), listOf(zone), include = setOf("maps_world_basic")))
        assertEquals(listOf("maps_world_basic", "maps_zone:mi-zona"), maps.tasks.map { it.key })
        // A pack without maps
        val libs = KitPlanner.plan(catalog, KitRequest("esencial", setOf("es"), exclude = setOf("maps_world_basic")))
        assertTrue(libs.tasks.none { it.type == "pmtiles" } && libs.tasks.isNotEmpty())
        // Custom zones get an estimate now (the summary shows a total instead of "+ your area")
        assertNotNull(maps.tasks.last().estimatedBytes)
    }

    @Test
    fun myAreaSizeEstimate() {
        // Measured around Madrid (README, Preparar Mi kit): 25/50/100/200 km ≈ 50 / 90 / 180 / 490 MB
        val measured = mapOf(25 to 50, 50 to 90, 100 to 180, 200 to 490)
        for ((r, mb) in measured) {
            val z = KitZone.around(40.4168, -3.7038, r, "")!!
            val est = KitSizes.estimateZoneBytes(catalog, z.bbox) / 1e6
            assertTrue(est in mb / 2.0..mb * 2.0, "$r km: estimate $est MB, measured $mb MB")
        }
        // Countryside (Teruel) is lighter than Madrid; the sea or another continent uses the default density
        val rural = KitSizes.estimateZoneBytes(catalog, KitZone.around(40.34, -1.10, 50, "")!!.bbox)
        val madrid = KitSizes.estimateZoneBytes(catalog, KitZone.around(40.4168, -3.7038, 50, "")!!.bbox)
        assertTrue(rural < madrid, "rural $rural >= madrid $madrid")
        assertTrue(KitSizes.estimateZoneBytes(catalog, KitZone.around(-33.9, 18.4, 50, "")!!.bbox) > 0)
        // A catalogue region keeps its measured size
        val plan = KitPlanner.plan(catalog, KitRequest("none", emptySet(), listOf(catalog.region("canarias")!!.let { KitZone(it.name, it.title, it.bbox, it.maxzoom) }), include = setOf("maps_zone")))
        assertEquals(63_000_000L, plan.tasks.single().estimatedBytes)
    }

    @Test
    fun everyCatalogueItemHasASource() {
        for (it in catalog.items) {
            val plan = KitPlanner.plan(catalog, KitRequest("none", emptySet(), include = setOf(it.id)))
            if (it.perRegion) continue
            if (it.planned) {
                // F22 placeholders (translation models): listed, never downloaded until the app can use them.
                assertEquals(0, plan.tasks.size, "planned item ${it.id} was planned")
                assertEquals(listOf(it.id), plan.unsupported.map { u -> u.catalogId })
                assertTrue(it.profiles.isEmpty(), "planned item ${it.id} is in a profile")
                continue
            }
            // Translation models (F22): one task per pinned file; everything else is one file.
            val expected = if (it.type == "mt") it.files.size else 1
            assertTrue(expected > 0, "${it.id}: no files")
            assertEquals(expected, plan.tasks.size, "no source for ${it.id}: ${plan.unsupported}")
        }
    }

    @Test
    fun translationModelsArePinnedMozillaFiles() {
        val mt = catalog.items.filter { it.type == "mt" }
        assertEquals(listOf("mt_es_en", "mt_fr_en", "mt_pt_en", "mt_uk_en", "mt_ar_en"), mt.map { it.id })
        for (it in mt) {
            assertEquals("mozilla", it.source, it.id)
            assertEquals("MPL-2.0", it.license, it.id)
            assertTrue(!it.planned, it.id)
            // Both directions, each with a model, a shortlist and a vocabulary
            val dirs = it.files.map { f -> f.path.substringBefore('/') }.distinct().sorted()
            assertEquals(listOf("${it.lang}-en", "en-${it.lang}").sorted(), dirs, it.id)
            for (d in dirs) {
                val names = it.files.filter { f -> f.path.startsWith("$d/") }.map { f -> f.path.substringAfter('/') }
                assertTrue(names.any { n -> n.startsWith("model.") && n.endsWith(".intgemm.alphas.bin") }, "$d model")
                assertTrue(names.any { n -> n.startsWith("lex.") && n.endsWith(".s2t.bin") }, "$d shortlist")
                assertTrue(names.any { n -> n.endsWith(".spm") }, "$d vocab")
            }
            for (f in it.files) {
                assertTrue(f.url.startsWith("https://firefox-settings-attachments.cdn.mozilla.net/"), f.url)
                assertTrue(Regex("^[0-9a-f]{64}$").matches(f.sha256), f.path)
                assertTrue(f.bytes in 100_000..60_000_000, "${f.path}: ${f.bytes}")
            }
            // size_gb is the sum of the files (rounded to MB)
            assertEquals(kotlin.math.round(it.files.sumOf { f -> f.bytes } / 1e6), kotlin.math.round(it.sizeGb!! * 1000), it.id)
        }
        // Spanish <-> English comes with the essential pack (Spanish + English chosen); the rest with the bigger ones.
        assertEquals(listOf("esencial", "completo"), catalog.item("mt_es_en")!!.profiles)
        val plan = KitPlanner.plan(catalog, KitRequest("esencial", setOf("es", "en")))
        val files = plan.tasks.filter { it.catalogId == "mt_es_en" }
        assertEquals(6, files.size)
        assertTrue(files.all { t -> t.type == "mt" && t.source is KitSource.Pinned }, "pinned")
        assertEquals(
            listOf("translate/en-es/lex.50.50.enes.s2t.bin", "translate/en-es/model.enes.intgemm.alphas.bin", "translate/en-es/vocab.enes.spm",
                "translate/es-en/lex.50.50.esen.s2t.bin", "translate/es-en/model.esen.intgemm.alphas.bin", "translate/es-en/vocab.esen.spm"),
            files.map { (it.source as KitSource.Pinned).path }.sorted(),
        )
        assertEquals("Traductor español ↔ inglés (1/6)", files.first().title)
        assertTrue(plan.tasks.none { it.catalogId == "mt_fr_en" }, "French only when French is chosen")
        // Not when the user leaves Spanish out
        assertTrue(KitPlanner.plan(catalog, KitRequest("esencial", setOf("en"))).tasks.none { it.type == "mt" })
    }

    @Test
    fun ourOwnLibrariesArePinnedZimFiles() {
        val cat = KitCatalog.parse(
            """{"items":[{"id":"campo_es","type":"zim","lang":"es","category":"cultivar","size_gb":0.4,"profiles":[],
            "optional":true,"title":"Biblioteca del campo","license":"CC-BY-SA-4.0","source":"pinned",
            "url":"https://example.org/campo_es_2026-12.zim","file":"campo_es_2026-12.zim","bytes":400000000,
            "sha256":"${"AB".repeat(32)}"}]}""",
        )
        val item = cat.items.single()
        assertTrue(KitRequest.isFarming(item), "listed with the farming libraries")
        val task = KitPlanner.plan(cat, KitRequest("none", emptySet(), include = setOf("campo_es"))).tasks.single()
        val s = task.source as KitSource.Pinned
        assertEquals("zim/campo_es_2026-12.zim", s.path)
        assertEquals(400_000_000L, s.bytes)
        assertEquals("ab".repeat(32), s.sha256)
        assertEquals("2026-12", s.version)
        // Same library, other edition: same stem
        assertEquals("campo_es", ZIM_DATE.replace("campo_es_2027-03.zim", ""))
        assertEquals("campo_es_2026-12.zim.part", ZIM_DATE.replace("campo_es_2026-12.zim.part", ""))
        // Guides may point at one of its documents; optional farming libraries are suggested anyway
        val ref = org.offark.app.data.UsbRef("zim", "campo_es#files/inta-gallinas.pdf")
        assertEquals("campo_es", ref.library)
        assertEquals("files/inta-gallinas.pdf", ref.doc)
        assertEquals("", org.offark.app.data.UsbRef("zim", "campo_es").doc)
        assertEquals("campo_es", cat.suggestion(ref.kind, ref.library, "es")?.id)
        assertNull(cat.suggestion(ref.kind, ref.library, "fr"), "Spanish library, French reader")
    }

    @Test
    fun customZoneValidation() {
        assertNotNull(KitZone.custom("pueblo", listOf(-4.10, 40.60, -3.90, 40.75)))
        assertNull(KitZone.custom("Bad Name", listOf(-4.1, 40.6, -3.9, 40.75)))
        assertNull(KitZone.custom("x", listOf(-3.9, 40.6, -4.1, 40.75)))
        assertNull(KitZone.custom("x", listOf(-4.1, 40.6, -3.9, 95.0)))
    }

    // ------------------------------------------------------------------ URL resolution (saved listings)
    @Test
    fun kiwixListingPicksNewestOfTheExactName() {
        val names = KitSourceParsers.listingNames(fixture("kiwix-other.html"))
        assertEquals("zimgit-knots_en_2024-08.zim" to "2024-08", KitSourceParsers.newest(names, KitSourceParsers.kiwixPattern("zimgit-knots_en")))
        assertEquals("zimgit-water_en_2024-08.zim", KitSourceParsers.newest(names, KitSourceParsers.kiwixPattern("zimgit-water_en"))?.first)
        assertEquals("appropedia_en_all_maxi_2026-02.zim", KitSourceParsers.newest(names, KitSourceParsers.kiwixPattern("appropedia_en_all_maxi"))?.first)
        assertEquals("usda-2015_en_2025-04.zim", KitSourceParsers.newest(names, KitSourceParsers.kiwixPattern("usda-2015_en"))?.first)
        assertNull(KitSourceParsers.newest(names, KitSourceParsers.kiwixPattern("zimgit-knots")), "a shorter name must not match")
        val wp = KitSourceParsers.listingNames(fixture("kiwix-wikipedia.html"))
        assertEquals("wikipedia_es_all_nopic_2026-10.zim", KitSourceParsers.newest(wp, KitSourceParsers.kiwixPattern("wikipedia_es_all_nopic"))?.first)
        assertEquals("wikipedia_es_medicine_maxi_2026-10.zim", KitSourceParsers.newest(wp, KitSourceParsers.kiwixPattern("wikipedia_es_medicine_maxi"))?.first)
    }

    @Test
    fun kiwixMeta4AndSha256() {
        val m = KitSourceParsers.parseMeta4(fixture("knots.meta4"))
        assertEquals(27945133L, m.size)
        assertEquals("7c3120b19fc2dc190b5ebfee01af54150136643d7b9d29d7fa9a6ba29787a57b", m.sha256)
        assertEquals("7c3120b19fc2dc190b5ebfee01af54150136643d7b9d29d7fa9a6ba29787a57b",
            KitSourceParsers.parseSha256File(fixture("knots.sha256"), "zimgit-knots_en_2024-08.zim"))
    }

    @Test
    fun githubReleases() {
        val kiwix = KitSourceParsers.parseGithubReleases(fixture("github-kiwix-android.json"), Regex("universal-standalone\\.apk$", RegexOption.IGNORE_CASE))!!
        assertEquals("v3.14.1", kiwix.tag)
        assertEquals("v3.14.1-universal-standalone.apk", kiwix.name)
        assertEquals(236167297L, kiwix.size)
        assertEquals("353e84ccda154802ed6841ad46c3140b9256c147836578817d5da8321b181ba0", kiwix.sha256)
        val om = KitSourceParsers.parseGithubReleases(fixture("github-organicmaps.json"), Regex("web-release\\.apk$"))!!
        assertTrue(om.name.startsWith("OrganicMaps-") && om.sha256 != null && om.url.startsWith("https://github.com/organicmaps/"))
        val pp = KitSourceParsers.parseGithubReleases(fixture("github-pocketpal-ai.json"), Regex("\\.apk$"))!!
        assertEquals("app-prod-release.apk", pp.name)
    }

    @Test
    fun fdroidIndexAndListings() {
        val b = KitSourceParsers.parseFdroidIndexV2(fixture("briar-index-v2.json"), "org.briarproject.briar.android", "https://briarproject.org/fdroid/repo")!!
        assertEquals("https://briarproject.org/fdroid/repo/briar-1.5.24.apk", b.url)
        assertEquals(50686498L, b.size); assertEquals(10524L, b.versionCode); assertEquals("1.5.24", b.versionName)
        assertEquals("fd01d439040c5964a3c986250cdcd4ff549405194f69ef8b972dc6aefd6f3ff7", b.sha256)
        val osm = KitSourceParsers.newest(KitSourceParsers.listingNames(fixture("osmand-releases.html")), Regex("^net\\.osmand-(\\d+(\\.\\d+)+)\\.apk$"))
        assertEquals("net.osmand-5.5.0.apk" to "5.5.0", osm)
        assertEquals("20261117.pmtiles", KitSourceParsers.latestProtomapsBuild(fixture("protomaps-builds.json")))
        assertEquals("2026-11-17", KitSourceParsers.buildDate("20261117.pmtiles"))
    }

    @Test
    fun versionsAndUrls() {
        assertTrue(KitSourceParsers.compareVersions("5.10.0", "5.9.9") > 0)
        assertTrue(KitSourceParsers.compareVersions("2026-10", "2026-07") > 0)
        assertEquals("https://huggingface.co/a/b/resolve/abc/x%20y.gguf", KitSourceParsers.huggingFaceUrl("a/b", "abc", "x y.gguf"))
        assertEquals("a b/ñ", KitSourceParsers.percentDecode("a%20b/%C3%B1"))
    }

    @Test
    fun libraryLanguagesFollowTheCatalogue() {
        // A language with at least 3 libraries in the packs counts as having "a real set" of them.
        val zims = catalog.items.filter { it.type == "zim" && !it.optional && !it.thirdParty && it.profiles.isNotEmpty() }
        val real = zims.groupBy { it.lang }.filter { (lang, list) -> lang != null && lang != "mul" && list.size >= 3 }.keys
        assertEquals(real, KitRequest.LIBRARY_LANGUAGES)
        assertEquals(setOf("en"), KitRequest.defaultLanguages("en"))
        assertEquals(setOf("es"), KitRequest.defaultLanguages("es"))
        assertEquals(setOf("fr"), KitRequest.defaultLanguages("fr"))
        assertEquals(setOf("uk", "en"), KitRequest.defaultLanguages("uk"))
    }

    @Test
    fun onlyOffArkAsApp() {
        // OffArk opens libraries, maps and AI itself: the only app in the catalogue is OffArk (to pass on),
        // and nothing needs another app to open (no OsmAnd .obf maps).
        assertEquals(listOf("offark_apk"), catalog.items.filter { it.type == "apk" }.map { it.id })
        assertTrue(catalog.items.none { it.type == "obf" })
    }

    // ------------------------------------------------------------------ owner decision 29 nov 2026
    @Test
    fun totalIsMergedIntoCompleto() {
        assertEquals(listOf("esencial", "completo"), catalog.profiles.keys.toList())
        // The English Gutenberg technical books: in no pack, added by hand, free licence (not third party)
        val tech = catalog.item("gutenberg_en_tech")!!
        assertTrue(tech.profiles.isEmpty() && tech.optional && !tech.thirdParty && !tech.licenseCheck)
        assertEquals("PD-US", tech.license)
        assertEquals(listOf(KitRequest.LEISURE), catalog.item("gutenberg_en_fiction")!!.profiles, "novels stay in Leisure")
        // An old "total" (saved choices, a kit's manifest, --perfil total) plans exactly as completo
        for (langs in listOf(setOf("es"), setOf("en"), setOf("es", "en"))) {
            val completo = KitPlanner.plan(catalog, KitRequest("completo", langs)).tasks.map { it.key }
            assertTrue(completo.isNotEmpty())
            assertEquals(completo, KitPlanner.plan(catalog, KitRequest("total", langs)).tasks.map { it.key }, "$langs")
        }
        val old = KitRequest("total", setOf("es", "en"))
        assertEquals("completo", old.normalized().profile)
        assertEquals("completo", old.manifestProfile(catalog.profiles.keys))
        assertEquals("completo", KitRequest.of(catalog, "total", setOf("es"), emptyList(), true).profile)
        assertEquals("esencial", KitRequest("esencial").normalized().profile)
        val uk = catalog.item("mt_uk_en")!!
        assertTrue(KitRequest.picked(uk, "total", setOf("es"), emptySet(), emptySet(), catalog), "old total keeps every translator")
        // Added by hand on top of completo
        val withTech = KitRequest("completo", setOf("en"), include = setOf("gutenberg_en_tech"))
        assertTrue(KitPlanner.plan(catalog, withTech).tasks.any { it.catalogId == "gutenberg_en_tech" })
        assertEquals("custom", withTech.manifestProfile(catalog.profiles.keys))
        // A drive made with the old pack reads as completo
        val m = org.offark.app.data.DriveManifests.parse("""{"format":1,"profile":"total","items":[]}""")
        assertEquals("completo", (m as org.offark.app.data.ManifestParse.Ok).manifest.profile)
    }

    @Test
    fun leisureIsASeparatePack() {
        // Novels and classic literature: only in the Leisure pack, never in esencial/completo.
        val leisure = KitRequest.leisureItems(catalog).map { it.id }.toSet()
        assertEquals(setOf("gutenberg_es", "gutenberg_en_fiction", "gutenberg_fr", "gutenberg_pt"), leisure)
        for (p in listOf("esencial", "completo")) {
            val keys = KitPlanner.plan(catalog, KitRequest(p, setOf("es", "en"))).tasks.map { it.key }.toSet()
            assertTrue(keys.none { it in leisure }, p)
        }
        // Curated out (21 nov 2026): travel guides, a US-only guide mostly videos, video courses.
        for (id in listOf("wikivoyage_es", "readygov_es", "khanacademy_es", "khanacademy_en")) assertNull(catalog.item(id), id)
    }

    @Test
    fun localAiIsASeparatePackWithThreeTiers() {
        // No pack carries an AI any more (23 nov 2026): it is its own optional pack, like Leisure.
        val gguf = catalog.items.filter { it.type == "gguf" }.map { it.id }.toSet()
        for (p in listOf("esencial", "completo", "none")) for (langs in listOf(setOf("es"), setOf("en"), setOf("es", "en", "fr", "pt"))) {
            val keys = KitPlanner.plan(catalog, KitRequest(p, langs)).tasks.map { it.catalogId }.toSet()
            assertTrue(keys.none { it in gguf }, "$p $langs")
        }
        assertEquals(listOf("qwen25_0_5b" to "basica", "qwen25_1_5b" to "media", "qwen3_4b_2507" to "avanzada"),
            KitRequest.aiItems(catalog).map { it.id to it.tier })
        assertEquals(KitRequest.AI_TIERS, KitRequest.aiItems(catalog).map { it.tier })
        // Gemma, Llama and Phi-4 mini: only by hand ("Avanzado"), never a tier
        for (id in listOf("gemma3_1b", "llama32_3b", "phi4_mini")) {
            val it = catalog.item(id)!!
            assertTrue(it.optional && it.profiles.isEmpty() && it.tier == null, id)
            assertNotNull(it.licenseNote, id)
        }
        // Pinned downloads
        for (it in KitRequest.aiItems(catalog)) {
            val task = KitPlanner.plan(catalog, KitRequest("none", emptySet(), include = setOf(it.id))).tasks.single()
            val src = task.source as KitSource.HuggingFace
            assertEquals(64, src.sha256!!.length); assertEquals(40, src.revision.length); assertNotNull(src.bytes)
        }
        // The tier for this phone by its RAM (GB as sold): the biggest that fits, none when none does.
        assertEquals("basica", KitRequest.recommendedAiTier(catalog) { it <= 3.0 })
        assertEquals("media", KitRequest.recommendedAiTier(catalog) { it <= 6.0 })
        assertEquals("avanzada", KitRequest.recommendedAiTier(catalog) { it <= 8.0 })
        assertNull(KitRequest.recommendedAiTier(catalog) { it <= 2.0 }, "a 2 GB phone: no AI by default")
        assertNull(KitRequest.recommendedAiTier(catalog) { false })
        // Choices -> catalogue ids
        assertEquals(emptySet(), KitRequest.aiIds(catalog, KitRequest.AI_NONE))
        assertEquals(setOf("qwen25_1_5b"), KitRequest.aiIds(catalog, "media"))
        assertEquals(setOf("qwen25_0_5b", "qwen25_1_5b", "qwen3_4b_2507"), KitRequest.aiIds(catalog, KitRequest.AI_ALL))
        for ((typed, choice) in listOf("básica" to "basica", "Basic" to "basica", "medium" to "media", "AVANZADA" to "avanzada",
                "todas" to KitRequest.AI_ALL, "all" to KitRequest.AI_ALL, "ninguna" to KitRequest.AI_NONE)) assertEquals(choice, KitRequest.aiChoice(typed), typed)
        assertNull(KitRequest.aiChoice("maxima"))
        // Added on top of a pack: only the chosen tier
        val plan = KitPlanner.plan(catalog, KitRequest("esencial", setOf("es"), include = KitRequest.aiIds(catalog, "basica")))
        assertEquals(listOf("qwen25_0_5b"), plan.tasks.filter { it.type == "gguf" }.map { it.catalogId })
    }

    @Test
    fun completeCarriesEveryTranslatorWhateverTheLanguage() {
        // QA (23 nov 2026): an English-only reader got no translator, and Arabic or Ukrainian needed two models.
        val all = catalog.items.filter { it.type == "mt" }.map { it.id }.toSet()
        assertEquals(5, all.size)
        for (p in listOf("completo")) for (langs in listOf(setOf("en"), setOf("es"), setOf("fr", "pt"))) {
            val mt = KitPlanner.plan(catalog, KitRequest(p, langs)).tasks.filter { it.type == "mt" }.map { it.catalogId }.toSet()
            assertEquals(all, mt, "$p $langs")
        }
        val bytes = catalog.items.filter { it.type == "mt" }.sumOf { it.files.sumOf { f -> f.bytes } }
        assertTrue(bytes in 250_000_000..300_000_000, "about 270 MB: $bytes")
        // Essential keeps the translator of the chosen languages only
        assertEquals(setOf("mt_es_en"), KitPlanner.plan(catalog, KitRequest("esencial", setOf("es"))).tasks.filter { it.type == "mt" }.map { it.catalogId }.toSet())
    }

    @Test
    fun anSdCardIsThisPhonesStorage() {
        // Mount table of a phone with a microSD (MMC, major 179) and a USB drive (SCSI, major 8)
        val mountinfo = """
            40 30 179:65 / /mnt/media_rw/1234-ABCD rw,nosuid - vfat /dev/block/vold/public:179,65 rw
            41 30 0:88 / /storage/1234-ABCD rw - fuse /dev/fuse rw
            50 30 8:1 / /mnt/media_rw/9F3E-11AA rw,nosuid - exfat /dev/block/vold/public:8,1 rw
            """.trimIndent()
        assertTrue(KitVolumes.isSdCard("1234-ABCD", mountinfo, null))
        assertTrue(!KitVolumes.isSdCard("9F3E-11AA", mountinfo, null))
        assertTrue(!KitVolumes.isSdCard("9F3E-11AA", mountinfo, "SanDisk SD card"), "the mount table wins")
        // /proc/self/mounts only
        assertTrue(KitVolumes.isSdCard("1234-abcd", "/dev/block/vold/public:179,65 /mnt/media_rw/1234-ABCD vfat rw 0 0", null))
        // Nothing in the table (only the FUSE view): Android's description of the volume
        val fuse = "41 30 0:88 / /storage/1234-ABCD rw - fuse /dev/fuse rw"
        assertTrue(KitVolumes.isSdCard("1234-ABCD", fuse, "SanDisk SD card"))
        assertTrue(KitVolumes.isSdCard("1234-ABCD", fuse, "Tarjeta SD de SanDisk"))
        assertTrue(!KitVolumes.isSdCard("1234-ABCD", fuse, "Unidad USB de SanDisk"))
        assertTrue(!KitVolumes.isSdCard("1234-ABCD", "", null), "unknown: a drive for other phones")
        // The phone's memory and its SD card are for this phone; a USB drive is not
        assertTrue(KitFolder.Ready("OffArk", 1, false).forThisPhone)
        assertTrue(KitFolder.Ready("OffArk", 1, false, removable = true, sdCard = true).forThisPhone)
        assertTrue(!KitFolder.Ready("OffArk", 1, false, removable = true).forThisPhone)
    }

    @Test
    fun everyPackItemHasANeedGroup() {
        // Classified by need: nothing in a pack falls into the catch-all by accident.
        val g = { id: String -> KitSizes.groupOf(catalog.item(id)!!) }
        assertEquals(KitSizes.Group.HEALTH, g("wikipedia_es_med"))
        assertEquals(KitSizes.Group.GROW, g("gutenberg_en_agri"))
        assertEquals(KitSizes.Group.REPAIR, g("ifixit_es"))
        assertEquals(KitSizes.Group.WATER_FOOD, g("usda_en"))
        assertEquals(KitSizes.Group.KIDS, g("vikidia_es"))
        assertEquals(KitSizes.Group.LEISURE, g("gutenberg_es"))
        assertEquals(KitSizes.Group.TRANSLATE, g("mt_es_en"))
        val general = catalog.items.filter { it.profiles.isNotEmpty() && KitSizes.groupOf(it) == KitSizes.Group.KNOWLEDGE }.map { it.id }.toSet()
        assertEquals(setOf("wikipedia_es_nopic", "wikibooks_es", "wikipedia_en_simple", "wikipedia_fr_nopic", "wikipedia_pt_nopic", "wikibooks_fr", "wikibooks_pt"), general)
    }

    @Test fun farmingLibrariesCanBeAddedInAnyLanguage() {
        val farm = KitRequest.farmingItems(catalog).map { it.id }
        assertTrue("gutenberg_en_agri" in farm && "gardening_en" in farm)
        val none = KitPlanner.plan(catalog, KitRequest("completo", setOf("es"))).tasks.map { it.catalogId }
        assertTrue(farm.filter { catalog.item(it)?.lang == "en" }.none { it in none }) // English books never come unasked
        assertTrue("campo_es" in none) // our Spanish farm library comes with Completo
        val added = KitPlanner.plan(catalog, KitRequest("esencial", setOf("es"), include = setOf("gardening_en"))).tasks.map { it.catalogId }
        assertTrue("gardening_en" in added)
    }
}
