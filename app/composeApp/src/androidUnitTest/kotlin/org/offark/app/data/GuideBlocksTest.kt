package org.offark.app.data

import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Home v2 (H1): the 7 guide blocks cover every category of i18n/categories.<lang>.yaml exactly once. */
class GuideBlocksTest {
    private fun repoFile(rel: String): File {
        var dir: File? = File("").absoluteFile
        while (dir != null) {
            val f = File(dir, rel)
            if (f.exists()) return f
            dir = dir.parentFile
        }
        error("$rel not found")
    }

    private fun categoryIds(lang: String): List<String> =
        repoFile("i18n/categories.$lang.yaml").readLines()
            .mapNotNull { Regex("""^([a-z_]+):""").find(it)?.groupValues?.get(1) }

    @Test
    fun sevenBlocksInOrder() {
        assertEquals(
            listOf("emergencias", "salud", "agua_comida", "refugio", "comunicar", "largo_plazo", "prepararse"),
            GuideBlocks.all.map { it.id },
        )
    }

    @Test
    fun everyCategoryInExactlyOneBlock() {
        val mapped = GuideBlocks.all.flatMap { it.categories }
        assertEquals(mapped.size, mapped.toSet().size, "a category is in two blocks")
        for (lang in listOf("es", "en")) {
            val ids = categoryIds(lang)
            assertEquals(25, ids.size, "categories.$lang.yaml")
            assertEquals(ids.toSet(), mapped.toSet(), "blocks vs categories.$lang.yaml")
        }
    }

    @Test
    fun countsAndUnmappedCategories() {
        val cats = listOf("emergencia", "evacuacion", "agua", "nueva").map { Category(it, name = it) }
        fun g(id: String, cat: String) = Guide(id = id, category = cat, title = id, path = "es/$cat/$id.md")
        val lib = Library("es", cats, listOf(g("a", "emergencia"), g("b", "evacuacion"), g("c", "agua"), g("d", "nueva")))
        assertEquals(2, GuideBlocks.guideCount(GuideBlocks.byId("emergencias")!!, lib))
        assertEquals(1, GuideBlocks.guideCount(GuideBlocks.byId("agua_comida")!!, lib))
        assertEquals(0, GuideBlocks.guideCount(GuideBlocks.byId("salud")!!, lib))
        // A category that is not in the table still appears (last block), so no guide becomes unreachable.
        assertTrue(GuideBlocks.categoriesOf(GuideBlocks.all.last(), lib).any { it.id == "nueva" })
        assertEquals(1, GuideBlocks.guideCount(GuideBlocks.all.last(), lib))
    }
}
