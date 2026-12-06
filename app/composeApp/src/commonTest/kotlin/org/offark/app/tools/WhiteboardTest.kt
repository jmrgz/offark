package org.offark.app.tools

import org.offark.app.tools.ui.ToolId
import org.offark.app.tools.ui.ToolLink
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

class WhiteboardTest {
    @Test
    fun codecRoundTripKeepsStrokesToHalfDp() {
        val a = WbStroke(2, 7f, false, floatArrayOf(10f, 20.5f, 11.24f, 19f, 300f, 0f))
        val e = WbStroke(0, 28f, true, floatArrayOf(5f, 5f))
        val text = WbCodec.encode(WbBackground.MAP, listOf(WbAction.Draw(a), WbAction.Clear, WbAction.Draw(e)))
        val (bg, list) = WbCodec.decode(text)!!
        assertEquals(WbBackground.MAP, bg)
        assertEquals(3, list.size)
        val a2 = assertIs<WbAction.Draw>(list[0]).stroke
        assertEquals(2, a2.color); assertEquals(7f, a2.width); assertEquals(false, a2.eraser)
        assertContentEquals(floatArrayOf(10f, 20.5f, 11f, 19f, 300f, 0f), a2.points)
        assertEquals(WbAction.Clear, list[1])
        assertTrue(assertIs<WbAction.Draw>(list[2]).stroke.eraser)
        // Re-encoding the decoded data gives the same text (stable format).
        assertEquals(text, WbCodec.encode(bg, list))
    }

    @Test
    fun labelsRoundTripWithSpacesAndNoNewlines() {
        val l = WbLabel(12.5f, 40f, "Pozo  a 200 m\nnorte", 3, 1)
        val (_, list) = WbCodec.decode(WbCodec.encode(WbBackground.GRID, listOf(WbAction.Text(l))))!!
        assertEquals(WbAction.Text(l.copy(text = "Pozo  a 200 m norte")), list.single())
    }

    @Test
    fun linesSnapToMultiplesOf45Degrees() {
        val (x, y) = snapLine(0f, 0f, 100f, 6f) // ~3.4° -> horizontal
        assertEquals(100f, x, 0.5f); assertEquals(0f, y, 0.01f)
        val (dx, dy) = snapLine(0f, 0f, 50f, 54f) // ~47° -> diagonal
        assertEquals(dx, dy, 0.01f)
        assertEquals(30f to 70f, snapLine(0f, 0f, 30f, 70f)) // ~67°: left alone
    }

    @Test
    fun codecRejectsForeignText() {
        assertNull(WbCodec.decode(""))
        assertNull(WbCodec.decode("{\"x\":1}"))
        assertEquals(WbBackground.PLAIN to emptyList(), WbCodec.decode("OAWB1 p"))
    }

    @Test
    fun deepLink() {
        assertEquals(ToolId.WHITEBOARD, ToolLink.parse("tool:pizarra")?.first)
        assertEquals(ToolId.WHITEBOARD, ToolLink.parse("tool:whiteboard")?.first)
        assertEquals("AGUA POTABLE", ToolLink.parse("tool:pizarra?cartel=AGUA%20POTABLE")?.second?.get("cartel"))
    }

    private val box: (WbLabel) -> Pair<Float, Float> = { l -> l.text.length * 10f to 20f }

    @Test
    fun anyVisibleLabelCanBePickedTopMostFirst() {
        val a = WbLabel(10f, 10f, "Pozo", 0, 0)        // 40 x 20
        val b = WbLabel(30f, 15f, "Casa", 1, 0)        // overlaps a
        val stroke = WbAction.Draw(WbStroke(0, 3f, false, floatArrayOf(0f, 0f, 5f, 5f)))
        val list = listOf(WbAction.Text(a), stroke, WbAction.Text(b), stroke)
        assertEquals(2, labelIndexAt(list, 35f, 20f, box))   // both cover it: the later one is on top
        assertEquals(0, labelIndexAt(list, 12f, 12f, box))   // only the older one
        assertEquals(0, labelIndexAt(list, 0f, 0f, box))     // within the 12 dp slack
        assertEquals(-1, labelIndexAt(list, 200f, 200f, box))
        // Labels before "clear all" are not visible, so they cannot be dragged.
        assertEquals(-1, labelIndexAt(listOf(WbAction.Text(a), WbAction.Clear), 12f, 12f, box))
    }

    @Test
    fun exportSizeHoldsEverythingButNeverShrinksTheBoard() {
        val far = WbAction.Draw(WbStroke(0, 10f, false, floatArrayOf(10f, 10f, 500f, 900f)))
        assertEquals(521f to 921f, exportSizeDp(listOf(far), 360f, 480f, box))
        assertEquals(360f to 480f, exportSizeDp(emptyList(), 360f, 480f, box))
        val label = WbAction.Text(WbLabel(350f, 10f, "abc", 0, 0))      // ends at 380
        assertEquals(396f to 480f, exportSizeDp(listOf(label), 360f, 480f, box))
        // Eraser strokes do not make the image bigger; huge drawings are capped.
        val eraser = WbAction.Draw(WbStroke(0, 28f, true, floatArrayOf(2000f, 2000f)))
        assertEquals(360f to 480f, exportSizeDp(listOf(eraser), 360f, 480f, box))
        val huge = WbAction.Draw(WbStroke(0, 3f, false, floatArrayOf(90000f, 10f)))
        assertEquals(4000f, exportSizeDp(listOf(huge), 360f, 480f, box).first)
    }

    @Test
    fun visiblePartStartsAfterTheLastClear() {
        val s = WbAction.Draw(WbStroke(0, 3f, false, floatArrayOf(1f, 1f)))
        val t = WbAction.Text(WbLabel(1f, 1f, "x", 0, 0))
        assertEquals(listOf<WbAction>(t), visibleOf(listOf(s, WbAction.Clear, t)))
        assertEquals(emptyList(), visibleOf(listOf(s, WbAction.Clear)))
    }

    @Test
    fun sharedPngNamesAreSafe() {
        assertEquals("pizarra-19-nov-2026-03-14.png", wbPngName("19 nov 2026, 03:14"))
        assertEquals("pizarra-croquis-del-rio-a-la-casa.png", wbPngName("Croquis del río → a la casa"))
        assertEquals("pizarra-1.png", wbPngName("Pizarra 1"))
        assertEquals("pizarra.png", wbPngName("../../"))
        assertEquals("pizarra.png", wbPngName("Pizarra"))
        assertTrue(wbPngName("x".repeat(500)).length < 80)
    }

    @Test
    fun sharedImagesAreTemporary() {
        val now = 1_000_000L
        val files = mapOf("old.png" to now - 10 * 60_000, "new.png" to now - 1000, "future.png" to now + 99_999)
        assertEquals(listOf("future.png", "old.png"), staleSharedFiles(files, now, 5 * 60_000))
        assertEquals(listOf("future.png", "old.png"), staleSharedFiles(files, now, 5 * 60_000, keep = "new.png", all = true))
        assertEquals(listOf("future.png", "new.png", "old.png"), staleSharedFiles(files, now, 5 * 60_000, all = true))
    }

    @Test
    fun savedCopyLinkOpensTheWhiteboard() {
        val (id, params) = ToolLink.parse(wbOpenLink("pizarra.s1763500000000"))!!
        assertEquals(ToolId.WHITEBOARD, id)
        assertEquals("pizarra.s1763500000000", params["abrir"])
    }
}
