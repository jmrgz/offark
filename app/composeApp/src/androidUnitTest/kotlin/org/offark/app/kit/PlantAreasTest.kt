package org.offark.app.kit

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class PlantAreasTest {
    @Test fun countries() {
        assertEquals("eu", PlantAreas.of("es")); assertEquals("na", PlantAreas.of("US")); assertEquals("la", PlantAreas.of("MX"))
        assertEquals("la", PlantAreas.of("AR")); assertEquals("oc", PlantAreas.of("NZ")); assertNull(PlantAreas.of("JP"))
    }

    @Test fun onlyTheOwnRegionIsTicked() {
        assertTrue(PlantAreas.fits("la", "MX")); assertFalse(PlantAreas.fits("eu", "MX"))
        assertFalse(PlantAreas.fits("eu", "JP"))
        assertTrue(PlantAreas.fits("eu", null), "no country known: every region")
        assertTrue(PlantAreas.fits(null, "MX"), "a pack without area")
    }

    @Test fun everyPlantPackInTheCatalogueHasAnArea() {
        val catalog = KitTestSupport.catalog
        val plants = catalog.items.filter { it.id.startsWith("plantas_") }
        assertEquals(setOf("eu", "na", "la", "oc"), plants.mapNotNull { it.area }.toSet())
        assertTrue(plants.all { "esencial" in it.profiles })
    }
}
