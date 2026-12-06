package org.offark.app.zim

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Split ZIM files ("name.zimaa", "name.zimab"…) read as one (ZimSplit.kt). */
class ZimSplitTest {
    @Test
    fun splitZimPiecesReadAsOneFile() {
        val w = ZimTestWriter()
        val big = w.cluster(ZimCompression.NONE)
        for (k in 1..30) w.html("Page_$k", "Page $k", "<p>Page number $k about water, fire and shelter.</p>".repeat(k), if (k % 2 == 0) big else 0)
        w.meta("Title", "Split")
        val whole = w.build()
        val cuts = listOf(0, 1000, 1007, whole.size / 2, whole.size)
        val zim = ZimFile.open(ZimSplitSource(cuts.zipWithNext { a, b -> BytesZimSource(whole.copyOfRange(a, b)) }), IdentityCodecs)
        val ref = ZimFile.open(BytesZimSource(whole), IdentityCodecs)
        assertEquals(ref.size, zim.size)
        assertEquals(ref.header.uuidHex, zim.header.uuidHex)
        for (i in 0 until ref.header.entryCount) {
            val a = ref.entry(i)
            val b = zim.entry(i)
            assertEquals(a.path, b.path)
            if (a.kind == ZimEntryKind.CONTENT) assertTrue(ref.content(a).contentEquals(zim.content(b)), a.path)
        }
        // Reads across piece borders, and past the end.
        val src = ZimSplitSource(cuts.zipWithNext { a, b -> BytesZimSource(whole.copyOfRange(a, b)) })
        val buf = ByteArray(50)
        var got = 0
        while (got < 50) got += src.readAt(990L + got, buf, got, 50 - got)
        assertTrue(buf.contentEquals(whole.copyOfRange(990, 1040)))
        assertEquals(-1, src.readAt(whole.size.toLong(), buf, 0, 10))
    }

    @Test
    fun splitZimPiecesAreGrouped() {
        val g = ZimSplit.group(
            listOf(
                "wiki.zimab" to 5L, "wiki.zimaa" to 10L, "wiki.zimac" to 1L, "other.zim" to 3L, "gap.zimaa" to 1L, "gap.zimac" to 1L,
                "nostart.zimab" to 1L, "UP.ZIMAA" to 2L, "wiki.zim.offark-idx" to 9L,
            ),
        )
        assertEquals(listOf("wiki.zim", "gap.zim", "UP.ZIM"), g.map { it.name })
        assertEquals(listOf("wiki.zimaa", "wiki.zimab", "wiki.zimac"), g[0].parts)
        assertEquals(16L, g[0].size)
        assertEquals(listOf("gap.zimaa"), g[1].parts)
        assertEquals("wiki.zim", ZimSplit.baseOf("wiki.zimaz"))
        assertEquals(null, ZimSplit.baseOf("wiki.zim"))
    }
}
