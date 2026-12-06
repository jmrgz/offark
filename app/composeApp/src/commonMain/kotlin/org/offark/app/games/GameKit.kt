package org.offark.app.games

import kotlin.random.Random
import kotlinx.serialization.KSerializer
import kotlinx.serialization.json.Json

/**
 * The rules of one game, pure and deterministic given the [Random] passed in (docs/JUEGOS.md).
 *
 * Every game, for one phone or several, is turn based and runs the same way: the phone that holds the
 * game (the only one on a single phone, the host on the network) keeps the real state [S], applies moves
 * [M] and shows each seat only its [view] (cards in other hands hidden). Guests on the network are thin:
 * they draw the view they get and send their moves. So a game only writes its rules, a simple machine
 * player and a board; local play, passing the phone, the network and the machine come for free.
 */
interface Rules<S, M> {
    val stateSerializer: KSerializer<S>
    val moveSerializer: KSerializer<M>

    /** A new game for [players] seats (seat 0 starts unless the game says otherwise). */
    fun start(players: Int, rnd: Random): S

    /** Seats that may move now: one for most games, several when everyone answers at once (quiz). Empty when over. */
    fun turn(s: S): Set<Int>

    /** The state after [seat] plays [m], or null if the move is not allowed. */
    fun apply(s: S, seat: Int, m: M, rnd: Random): S?

    /** Null while the game goes on; else the winning seats (empty list = a draw, or a solo game lost). */
    fun winners(s: S): List<Int>?

    /** What [seat] may see (hidden cards, the other fleet…). Spectators get seat -1. */
    fun view(s: S, seat: Int): S = s

    /** A move for a machine player in [seat], or null if this game has no machine player. */
    fun ai(s: S, seat: Int, rnd: Random): M? = null

    /**
     * Any allowed move for [seat] (GamesTest plays whole games with it). Defaults to the machine player;
     * solo games, which have none, must give one.
     */
    fun anyMove(s: S, seat: Int, rnd: Random): M? = ai(s, seat, rnd)

    /** Extra wait before the machine moves in [s], so people can see something (a pair that missed). */
    fun aiPause(s: S): Long = 0

    /** Short score per seat for the header ("3", "12 pts"), or null. */
    fun score(s: S, seat: Int): String? = null
}

/** JSON shared by the games: compact, tolerant of fields added later (guests on another version). */
val GameJson = Json { ignoreUnknownKeys = true; encodeDefaults = false; explicitNulls = false }

/** Who sits in a seat. */
enum class SeatKind { LOCAL, AI, REMOTE }

data class Seat(val name: String, val kind: SeatKind)
