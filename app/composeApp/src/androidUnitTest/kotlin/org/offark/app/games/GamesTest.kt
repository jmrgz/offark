package org.offark.app.games

import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import org.offark.app.games.net.GamePacket
import org.offark.app.games.net.GamePackets
import org.offark.app.games.tictactoe.TicTacToe

/** Every game, played to the end many times with random moves, through the network's JSON. */
class GamesTest {
    @Test
    fun everyGamePlaysToTheEnd() {
        assertTrue(Games.all.isNotEmpty())
        assertEquals(Games.all.size, Games.all.map { it.id }.toSet().size, "ids are unique")
        for (def in Games.all) {
            @Suppress("UNCHECKED_CAST")
            playMany(def as GameDef<Any?, Any?>)
        }
    }

    @Test
    fun hubSectionsHoldEveryGameOnce() {
        val listed = Games.bySection().flatMap { it.second }
        assertEquals(Games.all.map { it.id }.sorted(), listed.map { it.id }.sorted())
        assertTrue(Games.bySection().all { (s, gs) -> gs.all { (s == Games.Section.SOLO) == it.solo } }, "solo games only under SOLO")
        assertEquals(Games.Section.CARDS, Games.section(Games.byId("brisca")!!))
        assertEquals(Games.Section.QUIZ, Games.section(Games.byId("quiz")!!))
        assertTrue(Games.byId("brisca")!!.emoji != Games.byId("parejas")!!.emoji, "brisca and parejas look different in the hub")
    }

    private fun <S, M> playMany(def: GameDef<S, M>) {
        val r = def.rules
        for (players in def.players) repeat(if (def.solo) 5 else 12) { round ->
            val rnd = Random(round * 31 + players)
            var s = r.start(players, rnd)
            var moves = 0
            while (r.winners(s) == null) {
                val turn = r.turn(s)
                assertTrue(turn.isNotEmpty(), "${def.id}: nobody to move and no result")
                assertTrue(turn.all { it in 0 until players }, "${def.id}: turn $turn")
                val seat = turn.random(rnd)
                val m = r.anyMove(s, seat, rnd)
                assertNotNull(m, "${def.id}: no move for seat $seat")
                // Moves and views travel as JSON between phones.
                val m2 = SessionViews.decodeMove(def, SessionViews.moveJson(def, m))
                assertEquals(m, m2, "${def.id}: move JSON")
                for (seen in listOf(-1) + (0 until players)) assertNotNull(SessionViews.decodeView(def, SessionViews.viewJson(def, s, seen)), "${def.id}: view JSON")
                s = assertNotNull(r.apply(s, seat, m, rnd), "${def.id}: its own move was refused: $m")
                moves++
                assertTrue(moves < MAX_MOVES, "${def.id}: no end after $MAX_MOVES moves")
            }
            assertTrue(r.winners(s)!!.all { it in 0 until players })
            assertTrue(r.turn(s).isEmpty(), "${def.id}: turn after the end")
        }
    }

    @Test
    fun ticTacToeRulesAndMachine() {
        val r = TicTacToe.rules
        val rnd = Random(1)
        var s = r.start(2, rnd)
        assertNull(r.apply(s, 1, TicTacToe.Move(0), rnd), "not your turn")
        s = r.apply(s, 0, TicTacToe.Move(0), rnd)!!
        assertNull(r.apply(s, 1, TicTacToe.Move(0), rnd), "taken")
        // X X . / O O . / . . .  -> X to move takes the line
        val nearly = TicTacToe.State("XX.OO....", 0)
        var wins = 0
        repeat(50) { if (r.ai(nearly, 0, Random(it)) == TicTacToe.Move(2)) wins++ }
        assertTrue(wins >= 35, "the machine usually sees a win ($wins/50)")
        assertEquals(listOf(0), r.winners(TicTacToe.State("XXXOO....", 1)))
        assertEquals(emptyList(), r.winners(TicTacToe.State("XOXXOOOXX", 0)))
    }

    @Test
    fun packetsRoundTrip() {
        val ps = listOf(
            GamePacket.Hello("abc", "Ana", room = org.offark.app.games.net.RoomInfo("r1", "tres-en-raya", "Ana", 1, 2)),
            GamePacket.Join("p", "Luis", "r1"),
            GamePacket.State("r1", 3, 1, listOf("Ana", "Luis"), "lr", "{\"cells\":\"X........\",\"next\":1}", 2),
            GamePacket.Move("p", "r1", 4, "{\"cell\":4}"),
            GamePacket.Bye("r1"),
        )
        for (p in ps) assertEquals(p, GamePackets.decode(GamePackets.encode(p)))
        assertNull(GamePackets.decode("not json".encodeToByteArray()))
    }

    @Test
    fun hostAppliesTheMachineAndRefusesOtherSeats() = kotlinx.coroutines.runBlocking {
        // Single-threaded like Dispatchers.Main in the app: on a thread pool the first (idle) machine job can
        // still be finishing when the move arrives, and runMachine() skips the new one.
        val scope: kotlinx.coroutines.CoroutineScope = this
        val h = HostSession(TicTacToe.def, listOf(Seat("Yo", SeatKind.LOCAL), Seat("M", SeatKind.AI)), scope, seed = 3, aiDelayMs = 1)
        h.play(1, TicTacToe.Move(4)) // not a local seat
        assertEquals(0, h.version)
        h.play(0, TicTacToe.Move(0))
        kotlinx.coroutines.withTimeout(10_000) { while (h.version < 2) kotlinx.coroutines.delay(5) }
        assertEquals(2, h.state.cells.count { it != '.' }, "the machine answered")
        h.close()
    }

    companion object { const val MAX_MOVES = 5000 }
}
