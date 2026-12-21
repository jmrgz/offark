package org.offark.app.checkin

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import org.offark.app.messages.Messages
import org.offark.app.messages.MsgKind
import org.offark.app.platform.KeyValueStore
import org.offark.app.platform.formatTime
import org.offark.app.platform.nowMillis
import org.offark.app.tools.ToolsData

/**
 * F47 «Aviso si no vuelvo» (a dead man's switch): before going out (for water, to explore, on watch) the user says
 * what for and when they will be back. Ten minutes before, the phone asks «¿Has vuelto?»; if nobody confirms by the
 * time plus a margin, it sends an SOS with the last known position to the chosen contacts, by the phone-to-phone
 * network. Everything runs on this phone; nothing is sent before the time is up.
 */
@Serializable
data class CheckIn(
    val note: String,
    val deadline: Long,
    val graceMin: Int,
    /** Message addresses of the contacts to warn. */
    val contacts: List<String>,
    val withPosition: Boolean = true,
    val startedAt: Long,
    val warned: Boolean = false,
    val sent: Boolean = false,
) {
    val fireAt: Long get() = deadline + graceMin * 60_000L
    val warnAt: Long get() = deadline - WARN_BEFORE_MS

    enum class Phase { WAITING, ASKING, SENT }

    fun phase(now: Long): Phase = when {
        sent -> Phase.SENT
        now >= warnAt -> Phase.ASKING
        else -> Phase.WAITING
    }

    /** What is due now: send the SOS, ask, or nothing. */
    fun due(now: Long): Due = when {
        sent -> Due.NOTHING
        now >= fireAt -> Due.SEND
        now >= warnAt && !warned -> Due.ASK
        else -> Due.NOTHING
    }

    enum class Due { NOTHING, ASK, SEND }

    companion object {
        const val WARN_BEFORE_MS = 10 * 60_000L
        val DURATIONS_MIN = listOf(30, 60, 120, 240, 480, 720)
        val GRACES_MIN = listOf(0, 15, 30, 60)
        const val MAX_NOTE = 200
    }
}

object CheckInStore {
    private const val KEY = "checkin.current"
    private val json = Json { ignoreUnknownKeys = true }

    var current by mutableStateOf(load()); private set

    private fun load(): CheckIn? = runCatching { KeyValueStore.get(KEY)?.let { json.decodeFromString(CheckIn.serializer(), it) } }.getOrNull()

    /** Re-reads it (a background job may have changed it). */
    fun reload() { current = load() }

    fun save(c: CheckIn?) {
        KeyValueStore.put(KEY, c?.let { json.encodeToString(CheckIn.serializer(), it) })
        current = c
        CheckInPlatform.schedule(c)
    }

    fun start(note: String, minutes: Int, graceMin: Int, contacts: List<String>, withPosition: Boolean) {
        val now = nowMillis()
        save(CheckIn(note.trim().take(CheckIn.MAX_NOTE), now + minutes * 60_000L, graceMin, contacts, withPosition, now))
    }

    /** «He vuelto»: nothing is sent. */
    fun back() = save(null)

    /** «+30 min» (also after the question). */
    fun extend(minutes: Int) {
        val c = load() ?: return
        if (c.sent) return
        save(c.copy(deadline = maxOf(c.deadline, nowMillis()) + minutes * 60_000L, warned = false))
    }

    fun markWarned() { load()?.let { save(it.copy(warned = true)) } }

    /**
     * Sends the SOS to every chosen contact (called in the background when the time is up). Returns how many
     * messages were queued (they leave when the phone-to-phone network reaches someone), or null when messaging is
     * not ready yet: then nothing is marked as sent, so it can be tried again.
     */
    suspend fun sendNow(lang: String, texts: Texts): Int? {
        val c = load() ?: return 0
        if (c.sent) return 0
        val fix = if (c.withPosition) ToolsData.lastFix else null
        val text = buildString {
            append(texts.notBack(formatTime(c.deadline, lang)))
            if (c.note.isNotBlank()) append(' ').append(texts.wentTo(c.note))
            if (fix != null) append(' ').append(texts.lastSeen(formatTime(fix.timeMillis, lang)))
        }
        val n = SosSender.send(c.contacts, text, fix) ?: return null
        save(c.copy(sent = true))
        return n
    }

    /** The message's sentences, in the phone's language (the job has no Compose resources at hand). */
    interface Texts {
        fun notBack(time: String): String
        fun wentTo(note: String): String
        fun lastSeen(time: String): String
    }
}

/** An SOS with an optional position to some contacts by the phone-to-phone network (F47, F48). */
object SosSender {
    /** How many messages were queued; null when messaging is not ready (no identity yet). */
    suspend fun send(contacts: List<String>, text: String, fix: org.offark.app.tools.GeoFix?): Int? {
        if (!Messages.available) return null
        if (!Messages.loaded) Messages.load()
        if (Messages.identity == null) return null
        val loc = fix?.let { Messages.Location(it.lat, it.lon, it.accuracyM, it.altitudeM, it.timeMillis) }
        var n = 0
        for (addr in contacts) {
            val to = Messages.contacts.firstOrNull { it.address == addr } ?: continue
            if (runCatching { Messages.compose(to, MsgKind.SOS, text, loc) }.isSuccess) n++
        }
        return n
    }
}

expect object CheckInPlatform {
    val supported: Boolean
    /** Plans the question and the SOS for [c] (null: cancels them). They survive closing the app and rebooting. */
    fun schedule(c: CheckIn?)
}
