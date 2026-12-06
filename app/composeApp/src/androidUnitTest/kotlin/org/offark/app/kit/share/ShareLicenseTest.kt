package org.offark.app.kit.share

import org.offark.app.kit.CatalogItem
import org.offark.app.kit.KitTestSupport
import org.offark.app.share.SharePolicy
import org.offark.app.share.ShareItem
import java.io.ByteArrayInputStream
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Owner's decision (pre-release review): libraries whose licence does not allow copying them
 * (`license_check` in catalog/manifest.yaml) are NOT blocked in "Compartir por wifi"; they only get a note.
 */
class ShareLicenseTest {
    private fun kit(path: String) = ShareSource(
        ShareItem(SharePolicy.slug(SharePolicy.KIND_KIT, path), SharePolicy.KIND_KIT, SharePolicy.typeOf(path)!!, path, path.substringAfterLast('/'), 10, path = path),
        "application/octet-stream",
    ) { ByteArrayInputStream(ByteArray(0)) }

    private val catalog = listOf(
        CatalogItem("medlineplus_es", "zim", name = "medlineplus.gov_es_all", licenseCheck = true, thirdParty = true),
        CatalogItem("knots_en", "zim", name = "zimgit-knots_en", licenseCheck = true, thirdParty = true),
        CatalogItem("wikipedia_es_med", "zim", name = "wikipedia_es_medicine_maxi", license = "CC-BY-SA-4.0"),
        CatalogItem("khanacademy_es", "zim", name = "khanacademy_es_all", license = "CC-BY-NC-SA-3.0", thirdParty = true),
    )

    @Test
    fun restrictedLibrariesAreFlaggedButStillOffered() {
        val sources = listOf(
            kit("zim/medlineplus.gov_es_all_2025-01.zim"), kit("zim/zimgit-knots_en_2024-10.zim"),
            kit("zim/wikipedia_es_medicine_maxi_2026-10.zim"), kit("zim/khanacademy_es_all_2023-03.zim"),
            kit("maps/madrid_2026-11-17.pmtiles"),
        )
        val ids = ShareCatalog.restrictedLicenseIds(sources, catalog)
        assertEquals(setOf(sources[0].item.id, sources[1].item.id), ids)
        // Nothing is removed from what can be offered.
        assertEquals(5, sources.size)
    }

    @Test
    fun bundledCatalogFlagsTheReviewedItems() {
        val items = KitTestSupport.catalog.items
        val flagged = items.filter { it.licenseCheck }.map { it.id }.toSet()
        assertTrue(flagged.containsAll(setOf("medlineplus_es", "lowtech_mul", "post_disaster_en", "water_en", "knots_en", "food_prep_en")), "$flagged")
        // And they stay out of every profile.
        assertTrue(items.filter { it.licenseCheck }.all { it.profiles.isEmpty() })
    }
}
