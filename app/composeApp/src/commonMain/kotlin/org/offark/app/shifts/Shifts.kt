package org.offark.app.shifts

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import org.offark.app.platform.KeyValueStore

/**
 * F49 «Turnos de guardia»: a rotating roster for a group (shelter, house, camp). [names] take turns of [shiftMin]
 * minutes from [start] (epoch ms) round and round. «Relevo» moves the rota so the next person starts now.
 * [me] is who holds this phone: it gets a notice before each of their turns.
 */
@Serializable
data class Roster(
    val names: List<String> = emptyList(),
    val shiftMin: Int = 120,
    val start: Long = 0,
    val me: String? = null,
    val remind: Boolean = true,
) {
    private val shiftMs get() = shiftMin * 60_000L

    data class Turn(val name: String, val from: Long, val to: Long)

    /** The turn running at [now] (before [start]: the first one, not begun yet). */
    fun current(now: Long): Turn? {
        if (names.isEmpty() || shiftMin <= 0) return null
        val k = if (now < start) 0L else (now - start) / shiftMs
        return turn(k)
    }

    private fun turn(k: Long): Turn {
        val from = start + k * shiftMs
        return Turn(names[(k % names.size).toInt()], from, from + shiftMs)
    }

    /** The next [count] turns from the current one. */
    fun upcoming(now: Long, count: Int): List<Turn> {
        if (names.isEmpty() || shiftMin <= 0) return emptyList()
        val k0 = if (now < start) 0L else (now - start) / shiftMs
        return (0 until count).map { turn(k0 + it) }
    }

    /** The next turn of [name] that has not started yet, or null. */
    fun nextOf(name: String, now: Long): Turn? {
        if (name !in names) return null
        return upcoming(now, names.size + 1).firstOrNull { it.name == name && it.from > now }
    }

    /** «Relevo»: the person after the current one starts now. */
    fun handOver(now: Long): Roster {
        val cur = current(now) ?: return this
        val nextIndex = (names.indexOf(cur.name).let { if (it < 0) 0 else it } + 1) % names.size
        // Start chosen so that turn number [nextIndex] (of the first round) begins right now.
        return copy(start = now - nextIndex * shiftMs)
    }

    companion object {
        val SHIFTS_MIN = listOf(60, 120, 180, 240, 360, 480, 720)
        const val MAX_NAMES = 30
        const val MAX_NAME = 30
        const val REMIND_BEFORE_MS = 10 * 60_000L
    }
}

object ShiftsStore {
    private const val KEY = "shifts.roster"
    private val json = Json { ignoreUnknownKeys = true }

    var roster by mutableStateOf(load()); private set

    private fun load(): Roster = runCatching { KeyValueStore.get(KEY)?.let { json.decodeFromString(Roster.serializer(), it) } }.getOrNull() ?: Roster()

    fun reload() { roster = load() }

    fun save(r: Roster) {
        val clean = r.copy(
            names = r.names.map { it.trim().take(Roster.MAX_NAME) }.filter { it.isNotEmpty() }.distinct().take(Roster.MAX_NAMES),
        ).let { if (it.me != null && it.me !in it.names) it.copy(me = null) else it }
        KeyValueStore.put(KEY, json.encodeToString(Roster.serializer(), clean))
        roster = clean
        ShiftsPlatform.schedule(clean)
    }

    /** The roster as short text (for a message or the share sheet). */
    fun asText(r: Roster, now: Long, title: String, time: (Long) -> String, count: Int = 8): String = buildString {
        append(title).append('\n')
        r.upcoming(now, count).forEach { append(time(it.from)).append('–').append(time(it.to)).append("  ").append(it.name).append('\n') }
    }
}

expect object ShiftsPlatform {
    val supported: Boolean
    /** Plans the notice before this phone's holder's next turn (none if [r] has no [Roster.me] or reminders are off). */
    fun schedule(r: Roster)
}
