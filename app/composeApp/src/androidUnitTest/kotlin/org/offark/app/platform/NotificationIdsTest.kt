package org.offark.app.platform

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class NotificationIdsTest {
    @Test
    fun idsNeverCollide() {
        val ids = NotificationIds.singles
        assertEquals(ids.size, ids.toSet().size, "two notifications share an id: $ids")
        assertTrue(ids.none { it in NotificationIds.MESH_NEWS_RANGE }, "an id falls inside the mesh notices range")
    }
}
