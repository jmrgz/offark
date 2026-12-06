package org.offark.app.data

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class KitTest {
    @Test
    fun isoDates() {
        assertEquals(0L, Kit.isoDateToEpochDay("1970-01-01"))
        assertEquals(20774L, Kit.isoDateToEpochDay("2026-11-17T10:26:05Z"))
        assertEquals(11016L, Kit.isoDateToEpochDay("2000-02-29"))
        assertNull(Kit.isoDateToEpochDay(""))
        assertNull(Kit.isoDateToEpochDay("2026-13-01"))
    }

    @Test
    fun ageInMonths() {
        val today = Kit.isoDateToEpochDay("2026-11-17")!!
        assertEquals(0, Kit.ageMonths("2026-11-01T00:00:00Z", today))
        assertEquals(6, Kit.ageMonths("2026-05-01", today))
        assertEquals(0, Kit.ageMonths("2027-01-01", today)) // clock behind the catalogue: not negative
        assertNull(Kit.ageMonths("", today))
    }
}
