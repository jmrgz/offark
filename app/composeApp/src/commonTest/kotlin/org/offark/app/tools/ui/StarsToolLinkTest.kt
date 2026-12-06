package org.offark.app.tools.ui

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class StarsToolLinkTest {
    @Test
    fun starMapIsReachableByLinkAndAliases() {
        for (link in listOf("tool:estrellas", "tool:stars", "tool:polar", "tool:cruz-del-sur", "tool:southern-cross")) {
            assertEquals(ToolId.STARS, ToolLink.parse(link)?.first, link)
        }
        assertTrue(ToolId.STARS in ToolGroup.ORIENTATION.tools)
    }
}
