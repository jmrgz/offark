package org.offark.app.tools

import org.offark.app.tools.ui.ToolGroup
import org.offark.app.tools.ui.ToolId
import org.offark.app.tools.ui.ToolLink
import org.offark.app.tools.ui.diaryCatOf
import org.offark.app.tools.ui.urlEncode
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class DaysTest {
    @Test
    fun calendar() {
        val d = Days.of(2026, 11, 17)
        assertEquals(Days.Ymd(2026, 11, 17), Days.ymd(d))
        assertEquals(Days.Ymd(1970, 1, 1), Days.ymd(0))
        assertEquals(Days.Ymd(2024, 2, 29), Days.ymd(Days.of(2024, 2, 29)))
        assertEquals("17/11/2026", Days.format(d, "es"))
        assertEquals("2026-11-17", Days.format(d, "en"))
        assertEquals(Days.of(2027, 2, 28), Days.plusMonths(Days.of(2026, 11, 30), 3)) // clamped
        assertEquals(Days.of(2028, 11, 17), Days.plusMonths(d, 24))
    }

    @Test
    fun parsing() {
        val d = Days.of(2026, 11, 17)
        assertEquals(d, Days.parse("17/11/2026"))
        assertEquals(d, Days.parse("17-11-26"))
        assertEquals(d, Days.parse("2026-11-17"))
        assertEquals(Days.of(2027, 3, 31), Days.parse("03/2027")) // month only: its last day
        assertEquals(Days.of(2028, 2, 29), Days.parse("2/2028"))
        assertNull(Days.parse("31/02/2026"))
        assertNull(Days.parse("hola"))
        assertNull(Days.parse("13/13/2026"))
    }
}

class PantryTest {
    private val today = Days.of(2026, 11, 17)
    private fun item(id: Long, name: String, expiry: Long?) = PantryItem(id, name, expiry = expiry)

    @Test
    fun statusAndOrder() {
        val items = listOf(
            item(1, "Arroz", today + 400),
            item(2, "Pilas", null),
            item(3, "Atún", today + 10),
            item(4, "Leche", today - 2),
            item(5, "Agua", today + 30),
            item(6, "Galletas", today + 31),
        )
        assertEquals(Pantry.Status.EXPIRED, Pantry.status(items[3], today))
        assertEquals(Pantry.Status.SOON, Pantry.status(items[2], today))
        assertEquals(Pantry.Status.SOON, Pantry.status(items[4], today))
        assertEquals(Pantry.Status.OK, Pantry.status(items[5], today))
        assertEquals(Pantry.Status.NO_DATE, Pantry.status(items[1], today))
        assertEquals(listOf("Leche", "Atún", "Agua", "Galletas", "Arroz", "Pilas"), Pantry.sorted(items).map { it.name })
        assertEquals(listOf("Leche", "Atún", "Agua"), Pantry.rotateSoon(items, today).map { it.name })
    }

    @Test
    fun export() {
        val items = listOf(
            PantryItem(1, "Atún", "6 latas", PantryCategory.CANNED.name, today + 10),
            PantryItem(2, "Agua", "", PantryCategory.WATER.name, null),
        )
        val text = Pantry.toText("Despensa", items, "es", { it.name }, "sin fecha")
        assertEquals("Despensa\n\nWATER\n- Agua · sin fecha\n\nCANNED\n- Atún · 6 latas · 27/11/2026", text)
        assertEquals(PantryCategory.OTHER, PantryItem(1, "x", cat = "???").category)
    }
}

class DiaryTest {
    private val e = listOf(
        DiaryEntry(1, 1000, DiaryCategory.SYMPTOM.name, "Fiebre 38,5 y dolor de cabeza"),
        DiaryEntry(2, 3000, DiaryCategory.MEDICATION.name, "Paracetamol 1 g"),
        DiaryEntry(3, 2000, DiaryCategory.INCIDENT.name, "Corte de luz en el barrio"),
    )

    @Test
    fun search() {
        assertEquals(listOf(2L, 3L, 1L), Diary.search(e, "").map { it.id }) // newest first
        assertEquals(listOf(1L), Diary.search(e, "FIEBRE cabeza").map { it.id })
        assertEquals(listOf(2L), Diary.search(e, "paracetamol").map { it.id })
        assertEquals(listOf(3L), Diary.search(e, "luz", DiaryCategory.INCIDENT).map { it.id })
        assertEquals(emptyList(), Diary.search(e, "luz", DiaryCategory.SYMPTOM))
        // accent-insensitive both ways
        val acc = listOf(DiaryEntry(4, 1, DiaryCategory.NOTE.name, "Náuseas tras la cena"))
        assertEquals(1, Diary.search(acc, "nauseas").size)
        assertEquals(1, Diary.search(acc, "TRÁS").size)
    }

    @Test
    fun export() {
        val text = Diary.toText("Diario", e, { "t$it" }, { it.name.lowercase() })
        assertEquals(
            "Diario\nt1000 · symptom · Fiebre 38,5 y dolor de cabeza\nt2000 · incident · Corte de luz en el barrio\nt3000 · medication · Paracetamol 1 g",
            text,
        )
        assertEquals(DiaryCategory.MEDICATION, diaryCatOf("medicacion"))
        assertEquals(DiaryCategory.SYMPTOM, diaryCatOf("Síntoma"))
        assertNull(diaryCatOf("x"))
    }
}

class ToolsPackLinksTest {
    @Test
    fun deepLinks() {
        assertEquals(ToolId.BAROMETER, ToolLink.parse("tool:barometro")?.first)
        assertEquals(ToolId.BAROMETER, ToolLink.parse("tool:altimeter")?.first)
        assertEquals(ToolId.SUN_MOON, ToolLink.parse("tool:sol-luna")?.first)
        assertEquals(ToolId.SUN_MOON, ToolLink.parse("tool:moon")?.first)
        assertEquals(ToolId.LEVEL to mapOf("v" to "altura"), ToolLink.parse("tool:nivel?v=altura"))
        assertEquals(ToolId.PEDOMETER, ToolLink.parse("tool:podometro")?.first)
        assertEquals(ToolId.LIGHT_ALARM, ToolLink.parse("tool:luz-alarma")?.first)
        assertEquals(ToolId.CALCULATORS to mapOf("v" to "lejia"), ToolLink.parse("tool:calculadoras?v=lejia"))
        assertEquals(ToolId.PANTRY, ToolLink.parse("tool:despensa")?.first)
        val d = ToolLink.parse("tool:diario?cat=sintoma&texto=Fiebre%2038")
        assertEquals(ToolId.DIARY, d?.first)
        assertEquals("Fiebre 38", d?.second?.get("texto"))
        // the existing ids still win ("alarma" is the whistle, "luz" the flashlight)
        assertEquals(ToolId.WHISTLE, ToolLink.parse("tool:alarma")?.first)
        assertEquals(ToolId.FLASHLIGHT, ToolLink.parse("tool:luz")?.first)
        // round trip of the encoder used by the bleach calculator
        assertEquals("Lejía", ToolLink.parse("tool:temporizador?label=" + urlEncode("Lejía"))?.second?.get("label"))
        assertEquals("Lej%C3%ADa", urlEncode("Lejía"))
    }

    @Test
    fun everyToolInExactlyOneGroup() {
        val all = ToolGroup.entries.flatMap { it.tools } + org.offark.app.tools.ui.FeaturedTools
        assertEquals(ToolId.entries.size, all.size)
        assertEquals(ToolId.entries.toSet(), all.toSet())
    }

    @Test
    fun slugsAndAliasesAreUnique() {
        val names = ToolId.entries.flatMap { listOf(it.slug) + it.aliases }
        assertEquals(names.size, names.toSet().size, "duplicated: " + names.groupBy { it }.filter { it.value.size > 1 }.keys)
    }
}
