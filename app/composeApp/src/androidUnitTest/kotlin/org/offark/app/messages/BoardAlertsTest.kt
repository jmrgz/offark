package org.offark.app.messages

import org.offark.app.mesh.Board
import org.offark.app.mesh.BoardAlertKind
import org.offark.app.mesh.BoardCategory
import org.offark.app.mesh.BoardPrecision
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** Notifications for new board notices (21 nov 2026): urgent flag, watched names, receiver's mode. */
class BoardAlertsTest {
    private val now = 1_795_000_000_000L
    @BeforeTest fun cheapStamps() { Board.stampBits = 8 }
    @AfterTest fun restoreStamps() { Board.stampBits = Board.DEFAULT_STAMP_BITS }

    private val author = LxIdentity.generate()

    private fun entry(text: String, cat: BoardCategory = BoardCategory.WATER, urgent: Boolean = false, mine: Boolean = false): Tablon.Entry {
        val env = Board.create(author, cat, text, now, cat.defaultTtlDays, null, null, BoardPrecision.NONE, urgent = urgent)
        return Tablon.Entry(BoardItem(env.id.toString(), "", now, own = mine), Board.parse(env), env)
    }

    @Test
    fun urgentFlagIsSignedAndRoundTrips() {
        assertTrue(entry("Puente cortado", BoardCategory.DANGER, urgent = true).notice.urgent)
        assertFalse(entry("Fuente en la plaza").notice.urgent)
        assertTrue(BoardCategory.DANGER.defaultUrgent && BoardCategory.HELP.defaultUrgent)
        assertFalse(BoardCategory.PEOPLE.defaultUrgent)
    }

    @Test
    fun watchedNamesIgnoreCaseAccentsAndOrder() {
        val names = listOf("Ana García")
        assertTrue(BoardAlertRules.matchesWatched("✅ Estoy bien: GARCIA ana, en el polideportivo", names))
        assertFalse(BoardAlertRules.matchesWatched("Estoy bien: Anabel Garcés", names)) // whole words only
        assertFalse(BoardAlertRules.matchesWatched("Ana está bien", names))
    }

    @Test
    fun receiverModeWins() {
        val fresh = listOf(
            entry("Puente cortado", BoardCategory.DANGER, urgent = true),
            entry("✅ Estoy bien: Ana García", BoardCategory.PEOPLE),
            entry("Fuente en la plaza"),
            entry("Mi propio aviso urgente", urgent = true, mine = true),
        )
        val names = listOf("ana garcia")
        val (loudAll, quietAll) = BoardAlertRules.classify(fresh, BoardAlerts.Mode.ALL, names)
        assertEquals(listOf(BoardAlertKind.URGENT, BoardAlertKind.WATCHED), loudAll.map { it.first })
        assertEquals(1, quietAll)
        val (loudUrgent, quietUrgent) = BoardAlertRules.classify(fresh, BoardAlerts.Mode.URGENT, names)
        assertEquals(2, loudUrgent.size); assertEquals(0, quietUrgent)
        val (loudNone, quietNone) = BoardAlertRules.classify(fresh, BoardAlerts.Mode.NONE, names)
        assertTrue(loudNone.isEmpty()); assertEquals(0, quietNone)
    }
}
