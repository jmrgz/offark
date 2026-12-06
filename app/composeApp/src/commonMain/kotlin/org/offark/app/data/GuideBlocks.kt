package org.offark.app.data

/**
 * Home v2 (H1): the 25 categories of i18n/categories.<lang>.yaml grouped in 7 blocks.
 * Order of [GuideBlocks.all] = order on Home; order of [GuideBlock.categories] = order on the block
 * screen. Block names (ES/EN) are string resources `block_<id>` in composeResources/values/home.xml (+ values-es).
 * A category missing from this table still shows up, at the end of the last block ([GuideBlocks.of]).
 */
data class GuideBlock(val id: String, val categories: List<String>) {
    /** Category whose line icon represents the block. */
    val iconCategory: String get() = categories.first()
}

object GuideBlocks {
    val all: List<GuideBlock> = listOf(
        GuideBlock("emergencias", listOf("emergencia", "evacuacion", "naturaleza", "orientacion", "seguridad")),
        GuideBlock("salud", listOf("primeros_auxilios", "salud", "vulnerables", "salud_mental")),
        GuideBlock("agua_comida", listOf("agua", "comida", "higiene")),
        GuideBlock("refugio", listOf("refugio", "fuego_energia", "reparaciones", "nudos")),
        GuideBlock("comunicar", listOf("senales", "comunidad", "despues")),
        GuideBlock("largo_plazo", listOf("huerto_animales", "mascotas", "ocio")),
        GuideBlock("prepararse", listOf("preparacion", "mi_plan", "usar_offark")),
    )

    fun byId(id: String): GuideBlock? = all.firstOrNull { it.id == id }

    /** Category ids of [block] that exist in [library], plus (last block only) any category not mapped above. */
    fun categoriesOf(block: GuideBlock, library: Library): List<Category> {
        val known = all.flatMap { it.categories }.toSet()
        val listed = block.categories.mapNotNull { library.category(it) }
        val extra = if (block == all.last()) library.categories.filter { it.id !in known } else emptyList()
        return listed + extra
    }

    /** Number of guides in the block (all its categories). */
    fun guideCount(block: GuideBlock, library: Library): Int =
        categoriesOf(block, library).sumOf { library.guidesIn(it.id).size }
}
