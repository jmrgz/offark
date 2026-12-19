package org.offark.app.kit

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class PackIndexTest {
    private val m = mapOf("zim/a.zim" to 10L, "prueba.txt" to 5L)

    @Test fun same() = assertFalse(PackIndex.changed(m, m))
    @Test fun deletedOutside() = assertTrue(PackIndex.changed(m, mapOf("zim/a.zim" to 10L)))
    @Test fun addedOutside() = assertTrue(PackIndex.changed(m, m + ("docs/nuevo.pdf" to 3L)))
    @Test fun replacedWithAnotherSize() = assertTrue(PackIndex.changed(m, m + ("prueba.txt" to 6L)))
}
