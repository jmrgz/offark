package org.offark.app.games.flota

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.random.Random
import kotlinx.serialization.Serializable
import org.jetbrains.compose.resources.stringResource
import org.offark.app.games.Board
import org.offark.app.games.GameDef
import org.offark.app.games.Rules
import org.offark.app.generated.resources.*

/**
 * Hundir la flota (naval battle), 2 players on a 10×10 sea. Each fleet: one ship of 4, two of 3, three
 * of 2 and four of 1, never touching (not even at a corner). First each player shuffles their fleet
 * until they like it and says "ready"; then they shoot in turns. House rules: a hit shoots again, and
 * when a ship sinks the water around it is marked for the shooter (no ship can be there).
 */
object Flota {
    const val N = 10
    val FLEET = listOf(4, 3, 3, 2, 2, 2, 1, 1, 1, 1)
    val CELLS = FLEET.sum()

    // What a player knows of the other sea.
    const val UNKNOWN = '.'
    const val MISS = 'o'
    const val NEAR = '~' // water next to a sunk ship, marked by the game
    const val HIT = 'x'
    const val SUNK = '#'

    /** A ship from [cell] to the right ([down] false) or downwards. */
    @Serializable
    data class Ship(val cell: Int, val len: Int, val down: Boolean = false) {
        fun cells(): List<Int> = List(len) { if (down) cell + it * N else cell + it }
    }

    /**
     * [fleets]: each seat's ships (in a view, the other fleet holds only its sunk ships). [shots]: what each
     * seat knows of the other sea, 100 chars. [ready]: done placing. [last]: last cell each seat shot at.
     */
    @Serializable
    data class State(
        val fleets: List<List<Ship>>,
        val shots: List<String>,
        val ready: List<Boolean> = listOf(false, false),
        val next: Int = 0,
        val last: List<Int> = listOf(-1, -1),
    )

    /** Placement: [shuffle] the fleet again or say [ready]. Battle: shoot at [cell]. */
    @Serializable
    data class Move(val shuffle: Boolean = false, val ready: Boolean = false, val cell: Int = -1)

    private fun neighbours8(i: Int): List<Int> {
        val r = i / N; val c = i % N
        val out = ArrayList<Int>(8)
        for (dr in -1..1) for (dc in -1..1) {
            if (dr == 0 && dc == 0) continue
            val rr = r + dr; val cc = c + dc
            if (rr in 0 until N && cc in 0 until N) out += rr * N + cc
        }
        return out
    }

    private fun neighbours4(i: Int): List<Int> {
        val r = i / N; val c = i % N
        return listOfNotNull(
            if (r > 0) i - N else null, if (r < N - 1) i + N else null,
            if (c > 0) i - 1 else null, if (c < N - 1) i + 1 else null,
        )
    }

    private fun inBounds(s: Ship) = s.cell in 0 until N * N && s.len >= 1 &&
        if (s.down) s.cell / N + s.len <= N else s.cell % N + s.len <= N

    /** A fleet follows the rules: the right ships, inside the sea, not touching each other. */
    fun valid(fleet: List<Ship>): Boolean {
        if (fleet.map { it.len }.sortedDescending() != FLEET) return false
        if (!fleet.all { inBounds(it) }) return false
        val owner = IntArray(N * N) { -1 }
        fleet.forEachIndexed { k, s -> for (c in s.cells()) { if (owner[c] != -1) return false; owner[c] = k } }
        for (i in 0 until N * N) if (owner[i] != -1) for (n in neighbours8(i)) if (owner[n] != -1 && owner[n] != owner[i]) return false
        return true
    }

    fun randomFleet(rnd: Random): List<Ship> {
        while (true) {
            val blocked = BooleanArray(N * N)
            val ships = ArrayList<Ship>()
            for (len in FLEET) {
                val options = ArrayList<Ship>()
                for (c in 0 until N * N) for (down in listOf(false, true)) {
                    val s = Ship(c, len, down)
                    if (inBounds(s) && s.cells().none { blocked[it] }) options += s
                }
                if (options.isEmpty()) break
                val s = options.random(rnd)
                ships += s
                for (c in s.cells()) { blocked[c] = true; for (n in neighbours8(c)) blocked[n] = true }
            }
            if (ships.size == FLEET.size) return ships
        }
    }

    /** Cells of [shots] marked hit or sunk, grouped in ships (they never touch, so a group is one ship). */
    private fun groups(shots: String, marks: Set<Char>): List<List<Int>> {
        val seen = BooleanArray(N * N)
        val out = ArrayList<List<Int>>()
        for (i in 0 until N * N) if (shots[i] in marks && !seen[i]) {
            val g = ArrayList<Int>(); val stack = ArrayDeque(listOf(i)); seen[i] = true
            while (stack.isNotEmpty()) {
                val x = stack.removeLast(); g += x
                for (n in neighbours4(x)) if (!seen[n] && shots[n] in marks) { seen[n] = true; stack.addLast(n) }
            }
            out += g
        }
        return out
    }

    /** Lengths of the ships [seat] has still to sink, known from its own shots only. */
    fun remaining(shots: String): List<Int> {
        val left = FLEET.toMutableList()
        for (g in groups(shots, setOf(SUNK))) left.remove(g.size)
        return left
    }

    private fun sunk(ship: Ship, shots: String) = ship.cells().all { shots[it] == SUNK }

    val rules = object : Rules<State, Move> {
        override val stateSerializer = State.serializer()
        override val moveSerializer = Move.serializer()
        override fun start(players: Int, rnd: Random) =
            State(fleets = listOf(randomFleet(rnd), randomFleet(rnd)), shots = List(2) { UNKNOWN.toString().repeat(N * N) })

        override fun turn(s: State): Set<Int> = when {
            !s.ready.all { it } -> (0..1).filter { !s.ready[it] }.toSet()
            winners(s) == null -> setOf(s.next)
            else -> emptySet()
        }

        override fun apply(s: State, seat: Int, m: Move, rnd: Random): State? {
            if (seat !in 0..1 || seat !in turn(s)) return null
            if (!s.ready[seat]) return when {
                m.shuffle -> s.copy(fleets = s.fleets.toMutableList().also { it[seat] = randomFleet(rnd) })
                m.ready -> s.copy(ready = s.ready.toMutableList().also { it[seat] = true })
                else -> null
            }
            val other = 1 - seat
            val sea = s.shots[seat]
            if (m.cell !in 0 until N * N || sea[m.cell] != UNKNOWN) return null
            val k = sea.toCharArray()
            val ship = s.fleets[other].firstOrNull { m.cell in it.cells() }
            val next: Int
            if (ship == null) {
                k[m.cell] = MISS
                next = other
            } else {
                k[m.cell] = HIT
                if (ship.cells().all { k[it] == HIT }) {
                    for (c in ship.cells()) k[c] = SUNK
                    for (c in ship.cells()) for (n in neighbours8(c)) if (k[n] == UNKNOWN) k[n] = NEAR
                }
                next = seat // a hit shoots again
            }
            return s.copy(
                shots = s.shots.toMutableList().also { it[seat] = k.concatToString() },
                next = next,
                last = s.last.toMutableList().also { it[seat] = m.cell },
            )
        }

        override fun winners(s: State): List<Int>? {
            if (!s.ready.all { it }) return null
            for (seat in 0..1) if (s.shots[seat].count { it == SUNK } == CELLS) return listOf(seat)
            return null
        }

        /** The other fleet is hidden but for its sunk ships (all shown when the game is over). */
        override fun view(s: State, seat: Int): State {
            if (winners(s) != null) return s
            return s.copy(fleets = (0..1).map { owner ->
                if (owner == seat) s.fleets[owner] else s.fleets[owner].filter { sunk(it, s.shots[1 - owner]) }
            })
        }

        override fun ai(s: State, seat: Int, rnd: Random): Move? {
            if (seat !in turn(s)) return null
            if (!s.ready[seat]) return Move(ready = true)
            return Move(cell = aim(s.shots[seat], rnd) ?: return null)
        }

        override fun anyMove(s: State, seat: Int, rnd: Random): Move? =
            if (!s.ready[seat] && rnd.nextInt(3) == 0) Move(shuffle = true) else ai(s, seat, rnd)

        override fun score(s: State, seat: Int): String? =
            if (!s.ready.all { it }) null else "⚓ ${FLEET.size - remaining(s.shots[1 - seat]).size}/${FLEET.size}"
    }

    /**
     * Hunt and target. With hits on a ship not yet sunk, shoot next to them (along the line once two are
     * in a row). Otherwise shoot only at cells of one parity for the smallest ship left, choosing where the
     * remaining ships fit in most ways.
     */
    fun aim(shots: String, rnd: Random): Int? {
        val free = shots.indices.filter { shots[it] == UNKNOWN }
        if (free.isEmpty()) return null
        val wounded = groups(shots, setOf(HIT)).firstOrNull()
        if (wounded != null) {
            val cand = if (wounded.size >= 2) {
                val horizontal = wounded.map { it / N }.toSet().size == 1
                val lo = wounded.min(); val hi = wounded.max()
                if (horizontal) listOfNotNull(if (lo % N > 0) lo - 1 else null, if (hi % N < N - 1) hi + 1 else null)
                else listOfNotNull(if (lo >= N) lo - N else null, if (hi < N * (N - 1)) hi + N else null)
            } else neighbours4(wounded[0])
            cand.filter { shots[it] == UNKNOWN }.takeIf { it.isNotEmpty() }?.let { return it.random(rnd) }
        }
        val left = remaining(shots)
        val density = IntArray(N * N)
        for (len in left) for (c in 0 until N * N) for (down in listOf(false, true)) {
            if (len == 1 && down) continue
            val sh = Ship(c, len, down)
            if (inBounds(sh) && sh.cells().all { shots[it] == UNKNOWN }) for (x in sh.cells()) density[x]++
        }
        val minLen = left.minOrNull() ?: 1
        val parity = free.filter { (it / N + it % N) % minLen == 0 }.ifEmpty { free }
        val best = parity.maxOf { density[it] }
        return parity.filter { density[it] == best }.random(rnd)
    }

    fun coord(cell: Int) = "${'A' + cell % N}${cell / N + 1}"

    val def = GameDef(
        id = "hundir-la-flota", emoji = "🚢", title = Res.string.game_flota, subtitle = Res.string.game_flota_sub,
        rules = rules, players = 2..2, hidden = true, help = Res.string.game_flota_help,
    ) { b -> BoardUi(b) }

    // ---------------------------------------------------------------- board
    @Composable
    private fun BoardUi(b: Board<State, Move>) {
        val s = b.view
        val cs = MaterialTheme.colorScheme
        val me = b.me
        Column(Modifier.fillMaxWidth().widthIn(max = 480.dp), verticalArrangement = Arrangement.spacedBy(10.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            if (me !in 0..1) {
                // Watching: both seas as each player sees the other.
                for (seat in 0..1) {
                    Text(stringResource(Res.string.game_flota_shots_of, b.seats.getOrNull(seat)?.name ?: ""), style = MaterialTheme.typography.titleMedium)
                    Sea(s.shots[seat], s.fleets[1 - seat], showShips = true, enemy = true, onTap = null)
                }
                return@Column
            }
            val other = 1 - me
            if (!s.ready[me]) {
                Text(stringResource(Res.string.game_flota_place), style = MaterialTheme.typography.titleMedium)
                Sea(s.shots[other], s.fleets[me], showShips = true, enemy = false, onTap = null)
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = { b.play(Move(shuffle = true)) }, enabled = b.myTurn, modifier = Modifier.weight(1f).heightIn(min = 48.dp)) {
                        Text("🔀 " + stringResource(Res.string.game_flota_shuffle))
                    }
                    FilledTonalButton(onClick = { b.play(Move(ready = true)) }, enabled = b.myTurn, modifier = Modifier.weight(1f).heightIn(min = 48.dp)) {
                        Text("✅ " + stringResource(Res.string.game_flota_ready))
                    }
                }
                return@Column
            }
            if (!s.ready[other]) {
                Text(stringResource(Res.string.game_flota_wait), style = MaterialTheme.typography.titleMedium, color = cs.onSurfaceVariant)
                Sea(s.shots[other], s.fleets[me], showShips = true, enemy = false, onTap = null)
                return@Column
            }
            lastShot(s, me, mine = true)?.let { Text(it, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Bold) }
            Text(stringResource(Res.string.game_flota_enemy_sea), style = MaterialTheme.typography.titleMedium)
            Sea(s.shots[me], s.fleets[other], showShips = true, enemy = true, onTap = if (b.myTurn) { c -> b.play(Move(cell = c)) } else null)
            Text(stringResource(Res.string.game_flota_legend), style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant)
            lastShot(s, other, mine = false)?.let { Text(it, style = MaterialTheme.typography.bodyLarge) }
            Text(stringResource(Res.string.game_flota_my_fleet), style = MaterialTheme.typography.titleMedium)
            Sea(s.shots[other], s.fleets[me], showShips = true, enemy = false, onTap = null)
        }
    }

    @Composable
    private fun lastShot(s: State, seat: Int, mine: Boolean): String? {
        val c = s.last[seat].takeIf { it >= 0 } ?: return null
        val result = when (s.shots[seat][c]) {
            MISS -> stringResource(Res.string.game_flota_water)
            HIT -> stringResource(Res.string.game_flota_hit)
            SUNK -> stringResource(Res.string.game_flota_sunk)
            else -> return null
        }
        return stringResource(if (mine) Res.string.game_flota_my_last else Res.string.game_flota_their_last, coord(c), result)
    }

    /**
     * One sea with coordinates. [shots] are the shots fired at it, [ships] the ships drawn on it. [enemy]:
     * the sea being shot at by this phone (unknown cells are tappable when [onTap] is given).
     */
    @Composable
    private fun Sea(shots: String, ships: List<Ship>, showShips: Boolean, enemy: Boolean, onTap: ((Int) -> Unit)?) {
        val cs = MaterialTheme.colorScheme
        val shipAt = BooleanArray(N * N).also { a -> if (showShips) ships.forEach { sh -> sh.cells().forEach { a[it] = true } } }
        Column(Modifier.fillMaxWidth().aspectRatio(1f).clip(RoundedCornerShape(6.dp)).background(cs.outlineVariant).padding(1.dp)) {
            Row(Modifier.weight(1f).fillMaxWidth()) {
                Label("")
                for (c in 0 until N) Label("${'A' + c}")
            }
            for (r in 0 until N) Row(Modifier.weight(1f).fillMaxWidth()) {
                Label("${r + 1}")
                for (c in 0 until N) {
                    val i = r * N + c
                    val k = shots[i]
                    val ship = shipAt[i]
                    val bg: Color = when {
                        k == SUNK -> cs.error
                        k == HIT -> cs.errorContainer
                        ship -> cs.primary
                        k == MISS || k == NEAR -> cs.surface
                        enemy -> cs.surfaceContainerHighest
                        else -> cs.secondaryContainer
                    }
                    val mark = when (k) { MISS -> "•"; NEAR -> "·"; HIT -> "✕"; SUNK -> "✕"; else -> "" }
                    val fg = when (k) { SUNK -> cs.onError; HIT -> cs.onErrorContainer; else -> cs.onSurfaceVariant }
                    val tappable = onTap != null && k == UNKNOWN
                    Box(
                        Modifier.weight(1f).fillMaxHeight().padding(0.5.dp).background(bg)
                            .clickable(enabled = tappable) { onTap?.invoke(i) }
                            .semantics { contentDescription = coord(i) + " " + mark },
                        contentAlignment = Alignment.Center,
                    ) { if (mark.isNotEmpty()) Text(mark, color = fg, fontSize = 15.sp, fontWeight = FontWeight.Bold) }
                }
            }
        }
    }

    @Composable
    private fun androidx.compose.foundation.layout.RowScope.Label(t: String) {
        Box(Modifier.weight(1f).fillMaxHeight().background(MaterialTheme.colorScheme.surfaceContainer), contentAlignment = Alignment.Center) {
            Text(t, fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
