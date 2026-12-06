package org.offark.app.games.net

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlin.random.Random
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import org.offark.app.games.GameDef
import org.offark.app.games.GameJson
import org.offark.app.games.Games
import org.offark.app.games.HostSession
import org.offark.app.games.Seat
import org.offark.app.games.SeatKind
import org.offark.app.games.Session
import org.offark.app.games.SessionViews
import org.offark.app.platform.KeyValueStore

/** Addresses, ports and limits of the games network (GameLink). */
object GameNetRules {
    /** Link-scope multicast group ff12::6f66:6761:6d65 ("offgame"): never routed off the Wi-Fi. */
    val MULTICAST_GROUP: ByteArray = byteArrayOf(
        0xff.toByte(), 0x12, 0, 0, 0, 0, 0, 0, 0, 0, 0x6f, 0x66, 0x67, 0x61, 0x6d, 0x65,
    )
    /**
     * ff02::1, every device on this Wi-Fi (link scope: never routed off it). Beacons go here too: tested
     * 26 nov 2026 on the test phone, packets to our ff12 group never arrived (nor phone to phone, on a home
     * router or a hotspot) while the same packet to ff02::1 did: Wi-Fi drivers/APs drop unknown groups.
     */
    val ALL_NODES: ByteArray = byteArrayOf(0xff.toByte(), 0x02, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 1)
    const val MULTICAST_PORT = 29730
    const val UNICAST_PORT = 29731
    const val MAX_PACKET = 65_507
    const val VERSION = 1
    const val BEACON_MS = 1_500L
    /** A room or a player not heard for this long is gone. */
    const val GONE_MS = 8_000L
    const val RESEND_MS = 1_000L
}

/** What travels between phones (JSON, one per datagram). */
@Serializable
sealed class GamePacket {
    /** Beacon: who I am and the room I hold, if any. */
    @Serializable @SerialName("hi")
    data class Hello(val p: String, val n: String, val v: Int = GameNetRules.VERSION, val room: RoomInfo? = null) : GamePacket()

    @Serializable @SerialName("join")
    data class Join(val p: String, val n: String, val r: String) : GamePacket()

    @Serializable @SerialName("leave")
    data class Leave(val p: String, val r: String) : GamePacket()

    /** Host -> guests before the game starts: who is in. [you] = the guest's seat, -1 = room full. */
    @Serializable @SerialName("lobby")
    data class Lobby(val r: String, val game: String, val players: List<String>, val you: Int) : GamePacket()

    /** Host -> one guest: its view of the game. [q] = version, [ack] = last move id of that guest applied. */
    @Serializable @SerialName("st")
    data class State(
        val r: String, val q: Int, val you: Int, val players: List<String>, val kinds: String, val s: String, val ack: Int = 0,
    ) : GamePacket()

    @Serializable @SerialName("mv")
    data class Move(val p: String, val r: String, val id: Int, val m: String) : GamePacket()

    /** Host -> guests: the room is closed. */
    @Serializable @SerialName("bye")
    data class Bye(val r: String) : GamePacket()
}

@Serializable
data class RoomInfo(val id: String, val game: String, val host: String, val taken: Int, val max: Int, val started: Boolean = false)

/** A room heard on the network. */
data class RoomAd(val address: String, val info: RoomInfo, val lastHeard: Long)

object GamePackets {
    fun encode(p: GamePacket): ByteArray = GameJson.encodeToString(GamePacket.serializer(), p).encodeToByteArray()
    fun decode(b: ByteArray): GamePacket? = runCatching { GameJson.decodeFromString(GamePacket.serializer(), b.decodeToString()) }.getOrNull()
    fun kinds(seats: List<Seat>): String = seats.joinToString("") { when (it.kind) { SeatKind.AI -> "a"; SeatKind.REMOTE -> "r"; SeatKind.LOCAL -> "l" } }
}

/**
 * Games between phones on the same Wi-Fi or hotspot. One phone holds the game ([host]) and the others
 * join it ([join]); the holder applies every move and sends each phone its own view (GameKit.Rules.view).
 * Datagrams can be lost: the holder resends the latest view every second and guests resend a move until
 * it is acknowledged, so nothing needs a reliable channel.
 */
object GameNet {
    private val start0 = kotlin.time.TimeSource.Monotonic.markNow()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    val myId: String = Random.nextLong().toULong().toString(16).padStart(16, '0').take(12)

    var running by mutableStateOf(false); private set
    /** False: there is no Wi-Fi or hotspot to play on. */
    var wifiOk by mutableStateOf<Boolean?>(null); private set
    var rooms by mutableStateOf<List<RoomAd>>(emptyList()); private set
    var hosted by mutableStateOf<HostedRoom<*, *>?>(null); private set
    var guest by mutableStateOf<GuestSession<*, *>?>(null); private set

    private var beacon: Job? = null

    fun myName(): String = KeyValueStore.get("board.myName")?.takeIf { it.isNotBlank() } ?: KeyValueStore.get("games.name") ?: "OffArk"

    fun start() {
        if (running) return
        running = true
        scope.launch {
            val ok = kotlinx.coroutines.withContext(Dispatchers.Default) { GameLink.start { from, data -> onPacket(from, data) } }
            wifiOk = ok
            if (!ok) { running = false; return@launch }
            beacon = scope.launch { beaconLoop() }
        }
    }

    /** Leaving the Games tool with nothing going on. */
    fun stopIfIdle() { if (hosted == null && guest == null) stop() }

    fun stop() {
        hosted?.close(); guest?.leave()
        hosted = null; guest = null
        beacon?.cancel(); beacon = null
        rooms = emptyList()
        running = false
        scope.launch(Dispatchers.Default) { GameLink.stop() }
    }

    private suspend fun beaconLoop() {
        while (scope.isActive && running) {
            val h = hosted
            GameLink.multicast(GamePackets.encode(GamePacket.Hello(myId, myName(), room = h?.info())))
            val now = nowMs()
            rooms = rooms.filter { now - it.lastHeard < GameNetRules.GONE_MS }
            h?.tick(now)
            guest?.tick(now)
            delay(GameNetRules.BEACON_MS)
        }
    }

    private fun onPacket(from: String, data: ByteArray) {
        val p = GamePackets.decode(data) ?: return
        scope.launch {
            when (p) {
                is GamePacket.Hello -> {
                    val r = p.room
                    if (r != null && p.v == GameNetRules.VERSION && Games.byId(r.game) != null) {
                        rooms = rooms.filter { it.info.id != r.id } + RoomAd(from, r, nowMs())
                    } else rooms = rooms.filter { it.address != from }
                    hosted?.heard(p.p)
                    guest?.heardFrom(from)
                }
                is GamePacket.Join -> hosted?.onJoin(from, p)
                is GamePacket.Leave -> hosted?.onLeave(p)
                is GamePacket.Move -> hosted?.onMove(p)
                is GamePacket.Lobby -> guest?.onLobby(from, p)
                is GamePacket.State -> guest?.onState(from, p)
                is GamePacket.Bye -> if (guest?.roomId == p.r) guest?.hostClosed()
            }
        }
    }

    // ---------------------------------------------------------------- holding a room

    fun <S, M> host(def: GameDef<S, M>): HostedRoom<S, M> {
        hosted?.close(); guest?.leave(); guest = null
        val room = HostedRoom(def, Random.nextLong().toULong().toString(16).take(10))
        hosted = room
        start()
        return room
    }

    fun closeHosted() { hosted?.close(); hosted = null }

    fun <S, M> join(ad: RoomAd): GuestSession<S, M>? {
        @Suppress("UNCHECKED_CAST")
        val def = Games.byId(ad.info.game) as? GameDef<S, M> ?: return null
        hosted?.close(); hosted = null; guest?.leave()
        val g = GuestSession(def, ad.address, ad.info.id)
        guest = g
        g.sendJoin()
        return g
    }

    fun leaveGuest() { guest?.leave(); guest = null }

    internal fun send(to: String, p: GamePacket) = GameLink.send(to, GamePackets.encode(p))

    internal fun nowMs(): Long = start0.elapsedNow().inWholeMilliseconds
}

/** A room this phone holds: a lobby first, then the game. */
class HostedRoom<S, M>(val def: GameDef<S, M>, val id: String) {
    class Guest(val peer: String, val address: String, val name: String, var lastHeard: Long, var lastMove: Int = 0)

    var guests by mutableStateOf<List<Guest>>(emptyList()); private set
    var session by mutableStateOf<HostSession<S, M>?>(null); private set
    /** Seats whose phone has not been heard for a while (the host may hand them to the machine). */
    var gone by mutableStateOf<Set<Int>>(emptySet()); private set
    private var seatOf = mapOf<String, Int>()

    fun info(): RoomInfo = RoomInfo(id, def.id, GameNet.myName(), 1 + guests.size, def.players.last, session != null)

    fun names(): List<String> = listOf(GameNet.myName()) + guests.map { it.name }

    internal fun onJoin(from: String, j: GamePacket.Join) {
        if (j.r != id) return
        val known = guests.firstOrNull { it.peer == j.p }
        if (known == null) {
            if (session != null || 1 + guests.size >= def.players.last) {
                GameNet.send(from, GamePacket.Lobby(id, def.id, names(), -1)); return
            }
            guests = guests + Guest(j.p, from, j.n.take(24), GameNet.nowMs())
        } else known.lastHeard = GameNet.nowMs()
        if (session == null) lobby() else publish()
    }

    internal fun onLeave(l: GamePacket.Leave) {
        if (l.r != id) return
        if (session == null) { guests = guests.filter { it.peer != l.p }; lobby() }
        else seatOf[l.p]?.let { gone = gone + it }
    }

    internal fun heard(peer: String) {
        guests.firstOrNull { it.peer == peer }?.let { g -> g.lastHeard = GameNet.nowMs(); seatOf[peer]?.let { gone = gone - it } }
    }

    internal fun onMove(m: GamePacket.Move) {
        val s = session ?: return
        if (m.r != id) return
        val g = guests.firstOrNull { it.peer == m.p } ?: return
        g.lastHeard = GameNet.nowMs()
        if (m.id > g.lastMove) {
            g.lastMove = m.id
            val seat = seatOf[m.p] ?: return
            SessionViews.decodeMove(def, m.m)?.let { s.remoteMove(seat, it) }
        }
        publish()
    }

    private fun lobby() {
        val names = names()
        guests.forEachIndexed { i, g -> GameNet.send(g.address, GamePacket.Lobby(id, def.id, names, i + 1)) }
    }

    /** Starts the game: this phone in seat 0, the guests next, the machine in the seats left if [fillWithAi]. */
    fun begin(fillWithAi: Int = 0, scope: CoroutineScope) {
        val seats = mutableListOf(Seat(GameNet.myName(), SeatKind.LOCAL))
        guests.forEach { seats += Seat(it.name, SeatKind.REMOTE) }
        repeat(fillWithAi.coerceAtMost(def.players.last - seats.size)) { seats += Seat("🤖 ${seats.size + 1}", SeatKind.AI) }
        seatOf = guests.mapIndexed { i, g -> g.peer to i + 1 }.toMap()
        val s = HostSession(def, seats, scope)
        s.onChange = { publish() }
        session = s
        publish()
    }

    fun publish() {
        val s = session ?: return
        val names = s.seats.map { it.name }
        val kinds = GamePackets.kinds(s.seats)
        for (g in guests) {
            val seat = seatOf[g.peer] ?: continue
            GameNet.send(g.address, GamePacket.State(id, s.version, seat, names, kinds, SessionViews.viewJson(def, s.state, seat), g.lastMove))
        }
    }

    internal fun tick(now: Long) {
        if (session == null) {
            val before = guests.size
            guests = guests.filter { now - it.lastHeard < GameNetRules.GONE_MS * 2 }
            if (guests.size != before) lobby()
        } else {
            gone = seatOf.filter { (p, _) -> guests.firstOrNull { it.peer == p }?.let { now - it.lastHeard > GameNetRules.GONE_MS } ?: true }.values.toSet()
                .filter { session?.seats?.getOrNull(it)?.kind == SeatKind.REMOTE }.toSet()
            publish()
        }
    }

    fun close() {
        guests.forEach { GameNet.send(it.address, GamePacket.Bye(id)) }
        session?.close()
    }
}

/** This phone plays in a room held by another phone. */
class GuestSession<S, M>(override val def: GameDef<S, M>, private val host: String, val roomId: String) : Session<S, M> {
    /** Names in the lobby before the game starts. */
    var lobbyPlayers by mutableStateOf<List<String>>(emptyList()); private set
    var refused by mutableStateOf(false); private set
    var lost by mutableStateOf(false); private set
    var closedByHost by mutableStateOf(false); private set
    var started by mutableStateOf(false); private set

    override var seats by mutableStateOf<List<Seat>>(emptyList()); private set
    override var perspective by mutableStateOf(-1); private set
    override var view by mutableStateOf<S?>(null); private set
    private var version = -1
    private var lastHeard = GameNet.nowMs()
    private var nextMove = 1
    private var pending: GamePacket.Move? = null
    private var pendingSince = 0L

    override val turn: Set<Int> get() = view?.let { def.rules.turn(it) } ?: emptySet()
    override val localTurn: Set<Int> get() = if (pending == null && perspective in turn) setOf(perspective) else emptySet()
    override val winners: List<Int>? get() = view?.let { def.rules.winners(it) }
    override fun score(seat: Int): String? = view?.let { def.rules.score(it, seat) }

    override fun play(seat: Int, m: M) {
        if (seat != perspective || pending != null) return
        val mv = GamePacket.Move(GameNet.myId, roomId, nextMove++, SessionViews.moveJson(def, m))
        pending = mv
        pendingSince = GameNet.nowMs()
        // Shown at once where it is safe to guess (the holder's view will confirm or correct it).
        GameNet.send(host, mv)
    }

    internal fun sendJoin() = GameNet.send(host, GamePacket.Join(GameNet.myId, GameNet.myName(), roomId))

    internal fun heardFrom(address: String) { if (address == host) { lastHeard = GameNet.nowMs(); lost = false } }

    internal fun onLobby(from: String, l: GamePacket.Lobby) {
        if (from != host || l.r != roomId) return
        heardFrom(from)
        if (l.you < 0) { refused = true; return }
        lobbyPlayers = l.players
    }

    internal fun onState(from: String, st: GamePacket.State) {
        if (from != host || st.r != roomId) return
        heardFrom(from)
        if (pending != null && st.ack >= pending!!.id) pending = null
        if (st.q < version) return
        val v = SessionViews.decodeView(def, st.s) ?: return
        version = st.q
        started = true
        perspective = st.you
        seats = st.players.mapIndexed { i, n ->
            Seat(n, if (i == st.you) SeatKind.LOCAL else if (st.kinds.getOrNull(i) == 'a') SeatKind.AI else SeatKind.REMOTE)
        }
        view = v
    }

    internal fun tick(now: Long) {
        if (now - lastHeard > GameNetRules.GONE_MS) lost = true
        if (!started) sendJoin()
        pending?.let { if (now - pendingSince >= GameNetRules.RESEND_MS) GameNet.send(host, it) }
    }

    internal fun hostClosed() { closedByHost = true }

    fun leave() { GameNet.send(host, GamePacket.Leave(GameNet.myId, roomId)) }

    override fun close() = leave()
}
