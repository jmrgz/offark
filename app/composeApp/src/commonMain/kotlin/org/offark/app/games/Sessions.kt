package org.offark.app.games

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlin.random.Random
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.jetbrains.compose.resources.StringResource

/** One game in the Games tool: its rules, who can play it and how its board is drawn. */
class GameDef<S, M>(
    /** Stable id, also on the network (a guest must have the same game). */
    val id: String,
    val emoji: String,
    val title: StringResource,
    val subtitle: StringResource,
    val rules: Rules<S, M>,
    /** Seats: 1..1 for solo games. */
    val players: IntRange,
    /** Hidden information (cards in hand, a fleet): passing one phone covers the screen between turns. */
    val hidden: Boolean = false,
    /** Can be played between several phones (Wi-Fi or hotspot). */
    val network: Boolean = players.last > 1,
    /** How to play, shown from the game's menu. */
    val help: StringResource? = null,
    val board: @Composable (Board<S, M>) -> Unit,
) {
    val solo: Boolean get() = players.last == 1
    val machine: Boolean get() = players.last > 1 && hasAi
    private val hasAi: Boolean by lazy {
        runCatching { val r = Random(1); val s = rules.start(players.first.coerceAtLeast(2), r); rules.turn(s).firstOrNull()?.let { rules.ai(s, it, r) } != null }
            .getOrDefault(false)
    }
}

/** What a board draws and what it may do: the view of seat [me] and a way to play as that seat. */
class Board<S, M>(
    val view: S,
    /** The seat this phone shows (-1 = only watching). */
    val me: Int,
    /** [me] may move now. */
    val myTurn: Boolean,
    val seats: List<Seat>,
    val play: (M) -> Unit,
)

/** A game being played, as this phone sees it (it holds the game, or it is a guest of another phone). */
interface Session<S, M> {
    val def: GameDef<S, M>
    val seats: List<Seat>
    /** The seat whose view is shown, -1 when none (a guest watching). */
    val perspective: Int
    val view: S?
    /** Seats this phone may move now. */
    val localTurn: Set<Int>
    /** Seats whose turn it is (all phones), for the header. */
    val turn: Set<Int>
    val winners: List<Int>?
    fun play(seat: Int, m: M)
    fun score(seat: Int): String? = null
    /** New game with the same seats (only the phone that holds the game). */
    fun again() {}
    val canRestart: Boolean get() = false
    fun close() {}
}

/**
 * The game is held on this phone: alone, passing the phone, against the machine or as the network host.
 * [onChange] tells the network to send the new views.
 */
class HostSession<S, M>(
    override val def: GameDef<S, M>,
    seats: List<Seat>,
    private val scope: CoroutineScope,
    seed: Long = Random.nextLong(),
    private val aiDelayMs: Long = 700,
) : Session<S, M> {
    private val rnd = Random(seed)
    var onChange: (() -> Unit)? = null

    override var seats by mutableStateOf(seats); private set
    var state by mutableStateOf(def.rules.start(seats.size, rnd)); private set
    /** Moves applied so far: the network uses it as a version number. */
    var version by mutableStateOf(0); private set
    private var lastPerspective = seats.indexOfFirst { it.kind == SeatKind.LOCAL }.coerceAtLeast(0)
    private var aiJob: Job? = null

    init { runMachine() }

    private val locals: Set<Int> get() = seats.indices.filter { seats[it].kind == SeatKind.LOCAL }.toSet()

    override val turn: Set<Int> get() = def.rules.turn(state)
    override val localTurn: Set<Int> get() = turn intersect locals
    override val winners: List<Int>? get() = def.rules.winners(state)

    override val perspective: Int get() {
        val mine = localTurn.minOrNull()
        if (mine != null) lastPerspective = mine
        return lastPerspective
    }

    override val view: S get() = def.rules.view(state, perspective)

    override fun score(seat: Int): String? = def.rules.score(state, seat)

    override fun play(seat: Int, m: M) {
        if (seat !in locals) return
        move(seat, m)
    }

    /** A move from a guest phone (already mapped to its seat). */
    fun remoteMove(seat: Int, m: M): Boolean = seats.getOrNull(seat)?.kind == SeatKind.REMOTE && move(seat, m)

    private fun move(seat: Int, m: M): Boolean {
        if (seat !in turn) return false
        val next = def.rules.apply(state, seat, m, rnd) ?: return false
        state = next
        version++
        onChange?.invoke()
        runMachine()
        return true
    }

    /** A guest left: the machine takes its seat so the others can finish. */
    fun replaceWithMachine(seat: Int) {
        if (seats.getOrNull(seat)?.kind != SeatKind.REMOTE) return
        seats = seats.toMutableList().also { it[seat] = it[seat].copy(kind = SeatKind.AI) }
        version++
        onChange?.invoke()
        runMachine()
    }

    override val canRestart: Boolean get() = true

    override fun again() {
        state = def.rules.start(seats.size, rnd)
        version++
        onChange?.invoke()
        runMachine()
    }

    /** Asked again while a machine job was finishing (moves can come from other threads): it looks once more. */
    @kotlin.concurrent.Volatile private var machineAgain = false

    private fun runMachine() {
        if (aiJob?.isActive == true) { machineAgain = true; return }
        // Nothing for the machine now: start no job.
        if (turn.none { seats.getOrNull(it)?.kind == SeatKind.AI }) return
        aiJob = scope.launch {
            do {
                machineAgain = false
                while (true) {
                    val ai = turn.firstOrNull { seats.getOrNull(it)?.kind == SeatKind.AI } ?: break
                    delay(aiDelayMs + if (aiDelayMs > 0) def.rules.aiPause(state) else 0)
                    // Off the main thread: a chess search must not freeze the screen.
                    val snapshot = state
                    val m = withContext(Dispatchers.Default) { def.rules.ai(snapshot, ai, rnd) } ?: break
                    if (!move(ai, m)) break
                }
            } while (machineAgain)
        }
    }

    override fun close() { aiJob?.cancel(); onChange = null }
}

/** Pure helpers for the network and the tests: the views each seat gets. */
object SessionViews {
    fun <S, M> viewJson(def: GameDef<S, M>, state: S, seat: Int): String =
        GameJson.encodeToString(def.rules.stateSerializer, def.rules.view(state, seat))

    fun <S, M> decodeView(def: GameDef<S, M>, json: String): S? =
        runCatching { GameJson.decodeFromString(def.rules.stateSerializer, json) }.getOrNull()

    fun <S, M> moveJson(def: GameDef<S, M>, m: M): String = GameJson.encodeToString(def.rules.moveSerializer, m)

    fun <S, M> decodeMove(def: GameDef<S, M>, json: String): M? =
        runCatching { GameJson.decodeFromString(def.rules.moveSerializer, json) }.getOrNull()
}
