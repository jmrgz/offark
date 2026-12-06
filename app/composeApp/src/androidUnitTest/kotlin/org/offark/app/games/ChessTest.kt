package org.offark.app.games

import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import org.offark.app.games.ajedrez.Chess

class ChessTest {
    private val r = Chess.rules
    private val rnd = Random(7)

    /** A FEN position (board, side, castling, en passant). */
    private fun fen(f: String): Chess.State {
        val parts = f.split(" ")
        val b = CharArray(64) { '.' }
        parts[0].split("/").forEachIndexed { i, row ->
            val rank = 7 - i
            var file = 0
            for (c in row) if (c.isDigit()) file += c - '0' else { b[rank * 8 + file] = c; file++ }
        }
        val castle = parts.getOrElse(2) { "-" }.let { if (it == "-") "" else it }
        val ep = parts.getOrElse(3) { "-" }.let { if (it == "-") -1 else (it[1] - '1') * 8 + (it[0] - 'a') }
        return Chess.State(b.concatToString(), if (parts[1] == "w") 0 else 1, castle, ep)
    }

    private fun sq(name: String) = (name[1] - '1') * 8 + (name[0] - 'a')
    private fun mv(from: String, to: String, promo: String? = null) = Chess.Move(sq(from), sq(to), promo)
    private fun play(s: Chess.State, vararg moves: Pair<String, String>): Chess.State =
        moves.fold(s) { acc, (a, b) -> assertNotNull(r.apply(acc, acc.next, mv(a, b), rnd), "$a$b") }

    @Test
    fun perftFromTheStart() {
        val p = Chess.pos(Chess.State())
        assertEquals(20, p.perft(1))
        assertEquals(400, p.perft(2))
        assertEquals(8902, p.perft(3))
    }

    @Test
    fun perftTrickyPositions() {
        // "Kiwipete": castling, en passant, promotions and pins all at once.
        val kiwi = Chess.pos(fen("r3k2r/p1ppqpb1/bn2pnp1/3PN3/1p2P3/2N2Q1p/PPPBBPPP/R3K2R w KQkq -"))
        assertEquals(48, kiwi.perft(1))
        assertEquals(2039, kiwi.perft(2))
        assertEquals(97862, kiwi.perft(3))
        val endgame = Chess.pos(fen("8/2p5/3p4/KP5r/1R3p1k/8/4P1P1/8 w - -"))
        assertEquals(2812, endgame.perft(3))
    }

    @Test
    fun castlingThroughCheckIsRefused() {
        // The black rook on f8 covers f1: no short castling; long castling is fine.
        val s = fen("4kr2/8/8/8/8/8/8/R3K2R w KQ -")
        assertNull(r.apply(s, 0, mv("e1", "g1"), rnd))
        val long = assertNotNull(r.apply(s, 0, mv("e1", "c1"), rnd))
        assertEquals('K', long.board[sq("c1")])
        assertEquals('R', long.board[sq("d1")])
        assertEquals('.', long.board[sq("a1")])
        // No castling out of check either.
        assertNull(r.apply(fen("4r1k1/8/8/8/8/8/8/R3K2R w KQ -"), 0, mv("e1", "c1"), rnd))
        // After the king has moved, the rights are gone.
        val moved = play(fen("4k3/8/8/8/8/8/8/R3K2R w KQ -"), "e1" to "e2", "e8" to "d8", "e2" to "e1", "d8" to "e8")
        assertNull(r.apply(moved, 0, mv("e1", "g1"), rnd))
    }

    @Test
    fun enPassant() {
        val s = play(Chess.State(), "e2" to "e4", "a7" to "a6", "e4" to "e5", "d7" to "d5")
        assertEquals(sq("d6"), s.ep)
        val t = assertNotNull(r.apply(s, 0, mv("e5", "d6"), rnd))
        assertEquals('P', t.board[sq("d6")])
        assertEquals('.', t.board[sq("d5")], "the pawn taken en passant is gone")
        // Only right away: one move later it is too late.
        val late = play(s, "h2" to "h3", "h7" to "h6")
        assertNull(r.apply(late, 0, mv("e5", "d6"), rnd))
    }

    @Test
    fun promotion() {
        val s = fen("8/P7/8/8/8/8/8/k6K w - -")
        assertNull(r.apply(s, 0, mv("a7", "a8"), rnd), "a piece must be chosen")
        assertEquals(4, Chess.legalMoves(s).count { it.from == sq("a7") })
        assertEquals('Q', r.apply(s, 0, mv("a7", "a8", "q"), rnd)!!.board[sq("a8")])
        assertEquals('N', r.apply(s, 0, mv("a7", "a8", "n"), rnd)!!.board[sq("a8")])
    }

    @Test
    fun mateStalemateAndDraws() {
        // Fool's mate
        val fool = play(Chess.State(), "f2" to "f3", "e7" to "e5", "g2" to "g4", "d8" to "h4")
        assertEquals(Chess.End.MATE, Chess.end(fool))
        assertEquals(listOf(1), r.winners(fool))
        assertTrue(r.turn(fool).isEmpty())
        val stale = fen("7k/5Q2/6K1/8/8/8/8/8 b - -")
        assertEquals(Chess.End.STALEMATE, Chess.end(stale))
        assertEquals(emptyList(), r.winners(stale))
        assertEquals(Chess.End.MATERIAL, Chess.end(fen("8/8/8/4k3/8/8/8/4K1N1 w - -")))
        assertEquals(Chess.End.MATERIAL, Chess.end(fen("8/8/2b5/4k3/8/8/8/4KB2 w - -")), "bishops on the same colour")
        assertNull(Chess.end(fen("8/8/3b4/4k3/8/8/8/4KB2 w - -")), "bishops on different colours can still mate")
        assertEquals(Chess.End.FIFTY, Chess.end(fen("8/8/8/4k3/8/8/8/R3K3 w - -").copy(half = 100)))
        assertNull(Chess.end(Chess.State()))
    }

    @Test
    fun machineFindsMateInOne() {
        val s = fen("6k1/5ppp/8/8/8/8/8/R5K1 w - -")
        repeat(10) { seed -> assertEquals(mv("a1", "a8"), r.ai(s, 0, Random(seed))) }
        // Black to move, with a back-rank mate available.
        val b = fen("r5k1/8/8/8/8/8/5PPP/6K1 b - -")
        repeat(5) { seed -> assertEquals(mv("a8", "a1"), r.ai(b, 1, Random(seed))) }
    }

    @Test
    fun machineTakesAHangingQueenAndIsQuick() {
        val s = fen("4k3/8/8/3q4/8/8/8/3QK3 w - -")
        assertEquals(mv("d1", "d5"), r.ai(s, 0, Random(1)))
        // From a busy middle game position, the machine answers fast (the phone is slower than this PC).
        val busy = fen("r1bq1rk1/pp2bppp/2n1pn2/3p4/2PP4/2N1PN2/PP3PPP/R2QKB1R w KQ -")
        val t0 = System.nanoTime()
        repeat(3) { assertNotNull(r.ai(busy, 0, Random(it))) }
        val ms = (System.nanoTime() - t0) / 3_000_000
        assertTrue(ms < 1500, "machine took $ms ms")
    }
}
