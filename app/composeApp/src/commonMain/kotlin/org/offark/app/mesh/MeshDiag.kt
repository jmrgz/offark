package org.offark.app.mesh

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.encodeToJsonElement
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject
import org.offark.app.platform.KeyValueStore
import kotlin.math.pow
import kotlin.math.roundToInt

/*
 * "Diagnóstico mesh" (docs/PRUEBA_MESH.md): what the mesh did, kept on the phone (KeyValueStore) so
 * a test can be read hours later and saved as a JSON report. Nothing personal: ephemeral ids (they
 * rotate every 15 min), signal strength, counts, battery and timestamps. No addresses, names or text.
 */

@Serializable
data class DiagEvent(val t: Long, val kind: String, val detail: String = "")

/** One ephemeral id seen (a phone, for up to 15 minutes). */
@Serializable
data class DiagPeer(
    val id: String,
    val firstSeen: Long,
    var lastSeen: Long,
    var rssi: Int,
    var bestRssi: Int,
    var txPower: Int? = null,
    var count: Int = 1,
)

@Serializable
data class DiagSession(
    val t: Long,
    val initiator: Boolean,
    val ok: Boolean,
    val error: String? = null,
    val ms: Long,
    val frame: Int,
    val itemsIn: Int,
    val itemsOut: Int,
    val bytesIn: Int,
    val bytesOut: Int,
    val forMe: Int = 0,
    val testIn: Int = 0,
)

@Serializable
data class DiagBattery(val t: Long, val pct: Int, val charging: Boolean? = null)

@Serializable
data class DiagKill(val t: Long, val lastAlive: Long, val reason: String = "")

/** A test message received ("Probar la mesh"): who sent it (random tag), which one, how long it took. */
@Serializable
data class DiagTestIn(val t: Long, val from: String, val seq: Int, val batch: Int, val sentAt: Long)

@Serializable
private data class DiagDb(
    val events: List<DiagEvent> = emptyList(),
    val peers: List<DiagPeer> = emptyList(),
    val sessions: List<DiagSession> = emptyList(),
    val battery: List<DiagBattery> = emptyList(),
    val kills: List<DiagKill> = emptyList(),
    val testIn: List<DiagTestIn> = emptyList(),
    val since: Long = 0,
    val testStartedAt: Long? = null,
    val firstPeerAt: Long? = null,
    val firstSessionAt: Long? = null,
)

object MeshDiag {
    private const val KEY = "mesh.diag"
    private const val MAX_EVENTS = 400
    private const val MAX_PEERS = 200
    private const val MAX_SESSIONS = 200
    private const val MAX_BATTERY = 200
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = false }
    private val pretty = Json { prettyPrint = true }

    val events = mutableStateListOf<DiagEvent>()
    val peers = mutableStateListOf<DiagPeer>()
    val sessions = mutableStateListOf<DiagSession>()
    val battery = mutableStateListOf<DiagBattery>()
    val kills = mutableStateListOf<DiagKill>()
    val testIn = mutableStateListOf<DiagTestIn>()
    var since by mutableStateOf(0L)
        private set
    /** Automatic test: when it started, first phone seen, first completed session (time to discover). */
    var testStartedAt by mutableStateOf<Long?>(null)
    var firstPeerAt by mutableStateOf<Long?>(null)
    var firstSessionAt by mutableStateOf<Long?>(null)
    /** Bumped on every change, so screens can recompose cheaply. */
    var revision by mutableIntStateOf(0)
        private set
    private var loaded = false
    private var dirty = false

    fun load() {
        if (loaded) return
        loaded = true
        val db = KeyValueStore.get(KEY)?.let { runCatching { json.decodeFromString(DiagDb.serializer(), it) }.getOrNull() } ?: DiagDb()
        events.addAll(db.events); peers.addAll(db.peers); sessions.addAll(db.sessions)
        battery.addAll(db.battery); kills.addAll(db.kills); testIn.addAll(db.testIn)
        since = db.since
        testStartedAt = db.testStartedAt; firstPeerAt = db.firstPeerAt; firstSessionAt = db.firstSessionAt
    }

    /** Writes to storage if something changed (called by the service every few minutes and on stop). */
    fun persist() {
        if (!dirty) return
        dirty = false
        val db = DiagDb(events.toList(), peers.toList(), sessions.toList(), battery.toList(), kills.toList(), testIn.toList(), since,
            testStartedAt, firstPeerAt, firstSessionAt)
        KeyValueStore.put(KEY, json.encodeToString(DiagDb.serializer(), db))
    }

    private fun changed() { dirty = true; revision++ }

    fun clear(now: Long) {
        load()
        events.clear(); peers.clear(); sessions.clear(); battery.clear(); kills.clear(); testIn.clear()
        since = now; testStartedAt = null; firstPeerAt = null; firstSessionAt = null
        changed(); persist()
    }

    fun event(now: Long, kind: String, detail: String = "") {
        load()
        if (since == 0L) since = now
        events.add(DiagEvent(now, kind, detail.take(200)))
        while (events.size > MAX_EVENTS) events.removeAt(0)
        changed()
    }

    fun peerSeen(now: Long, id: String, rssi: Int, txPower: Int?) {
        load()
        val i = peers.indexOfFirst { it.id == id }
        if (i < 0) {
            peers.add(DiagPeer(id, now, now, rssi, rssi, txPower))
            while (peers.size > MAX_PEERS) peers.removeAt(0)
            if (testStartedAt != null && firstPeerAt == null) firstPeerAt = now
            event(now, "peer", "$id rssi=$rssi")
        } else {
            if (testStartedAt != null && firstPeerAt == null) firstPeerAt = now
            val p = peers[i]
            // Copy so the state list notices (DiagPeer is mutable for storage only).
            peers[i] = p.copy(lastSeen = now, rssi = rssi, bestRssi = maxOf(p.bestRssi, rssi), txPower = txPower ?: p.txPower, count = p.count + 1)
            revision++
            dirty = true
        }
    }

    fun session(s: DiagSession) {
        load()
        sessions.add(s)
        while (sessions.size > MAX_SESSIONS) sessions.removeAt(0)
        if (s.ok && testStartedAt != null && firstSessionAt == null) firstSessionAt = s.t + s.ms
        changed()
    }

    fun battery(now: Long, pct: Int?, charging: Boolean?) {
        load()
        if (pct == null) return
        battery.add(DiagBattery(now, pct, charging))
        while (battery.size > MAX_BATTERY) battery.removeAt(1) // keep the first sample (start)
        changed()
    }

    fun kill(now: Long, lastAlive: Long, reason: String) {
        load()
        kills.add(DiagKill(now, lastAlive, reason))
        event(now, "killed", "gap=${(now - lastAlive) / 1000}s $reason")
    }

    fun testReceived(now: Long, m: DiagTestIn) {
        load()
        if (testIn.any { it.from == m.from && it.seq == m.seq && it.batch == m.batch }) return
        testIn.add(m)
        while (testIn.size > 1000) testIn.removeAt(0)
        changed()
    }

    fun startTest(now: Long) {
        load()
        testStartedAt = now; firstPeerAt = null; firstSessionAt = null
        event(now, "test-start")
    }

    // ------------------------------------------------------------------ derived numbers

    val lastContact: Long? get() = sessions.lastOrNull { it.ok }?.let { it.t + it.ms }
    val itemsPassed: Int get() = sessions.sumOf { it.itemsIn + it.itemsOut }

    /** Throughput of the best session that moved at least 5 KB (bytes per second), or null. */
    fun bestThroughput(): Int? = sessions.filter { it.ok && it.bytesIn + it.bytesOut >= 5_000 && it.ms > 0 }
        .maxOfOrNull { ((it.bytesIn + it.bytesOut) * 1000L / it.ms).toInt() }

    /** Distinct test senders and how many of their test messages arrived. */
    fun testSummary(): Map<String, Int> = testIn.groupingBy { it.from }.eachCount()

    /** Seconds from the first to the last test message of the 50-batch [batch] from [from]. */
    fun batchSeconds(from: String, batch: Int): Pair<Int, Double>? {
        val got = testIn.filter { it.from == from && it.batch == batch }
        if (got.size < 2) return null
        return got.size to (got.maxOf { it.t } - got.minOf { it.t }) / 1000.0
    }

    // ------------------------------------------------------------------ report

    /** The JSON report ("Guardar informe", docs/PRUEBA_MESH.md): device, settings, events, battery. */
    fun report(now: Long, appVersion: String, device: Map<String, String>, extra: Map<String, String>): String {
        load()
        val obj: JsonObject = buildJsonObject {
            put("format", "offark-mesh-report-1")
            put("generatedAt", now)
            put("app", appVersion)
            putJsonObject("device") { device.forEach { (k, v) -> put(k, v) } }
            putJsonObject("settings") { extra.forEach { (k, v) -> put(k, v) } }
            put("since", since)
            testStartedAt?.let { put("testStartedAt", it) }
            firstPeerAt?.let { t -> put("firstPeerAt", t); testStartedAt?.let { put("secondsToFirstPeer", (t - it) / 1000.0) } }
            firstSessionAt?.let { t -> put("firstSessionAt", t); testStartedAt?.let { put("secondsToFirstSession", (t - it) / 1000.0) } }
            bestThroughput()?.let { put("bestBytesPerSecond", it) }
            put("itemsPassed", itemsPassed)
            put("peers", json.encodeToJsonElement(peers.toList()))
            put("sessions", json.encodeToJsonElement(sessions.toList()))
            put("battery", json.encodeToJsonElement(battery.toList()))
            put("kills", json.encodeToJsonElement(kills.toList()))
            put("testReceived", json.encodeToJsonElement(testIn.toList()))
            put("events", json.encodeToJsonElement(events.toList()))
        }
        return pretty.encodeToString(JsonObject.serializer(), obj)
    }
}

/**
 * Rough distance from signal strength (log-distance path loss). [txPower] is what the advertiser
 * says it sends (dBm at 0 m); the 1 m reference is ~41 dB lower. [n] 2 = open air, ~2.7 indoors.
 * Very approximate: bodies, walls and phone models change it a lot. Rounded to 0.5 m below 10 m.
 */
fun estimateDistanceM(rssi: Int, txPower: Int?, n: Double = 2.5): Double {
    val ref1m = (txPower?.takeIf { it in -40..20 } ?: -7) - 41
    val d = 10.0.pow((ref1m - rssi) / (10.0 * n))
    val c = d.coerceIn(0.1, 200.0)
    return if (c < 10) (c * 2).roundToInt() / 2.0 else c.roundToInt().toDouble()
}
