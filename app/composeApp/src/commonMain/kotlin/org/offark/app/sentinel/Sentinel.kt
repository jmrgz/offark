package org.offark.app.sentinel

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import org.offark.app.messages.LxCrypto
import org.offark.app.messages.hexToBytes
import org.offark.app.messages.toHex
import org.offark.app.platform.KeyValueStore
import org.offark.app.platform.nowMillis
import org.offark.app.tools.Device
import org.offark.app.tools.Sound
import org.offark.app.tools.ToneMode

/** What tripped: the sensor and a short measure ("+18 dB", "1.2"). [at] is this phone's clock. */
class SentinelEvent(val kind: String, val detail: String, val at: Long)

/** The sentinel's watch state, as it reports it: "disarmed", "arming:<seconds left>", "armed". */
object WatchState {
    const val DISARMED = "disarmed"
    const val ARMED = "armed"
    fun arming(left: Int) = "arming:$left"
    fun isOn(s: String?) = s == ARMED || s?.startsWith("arming") == true
}

/**
 * The guard phone: listens on the local network, shows its code (QR) for the sentinel, raises the alarm
 * (siren at full alarm volume, even in silent mode, and vibration) on an event or when an armed sentinel
 * goes quiet, and arms/disarms it.
 */
object SentinelGuard {
    const val PORT = 47630
    /** An armed sentinel that has not been heard for this long is an alarm too. */
    const val SILENCE_MS = 20_000L
    private const val KEY = "sentinel.guard.key"

    /**
     * How the guard is told. VIBRATE (default) and SCREEN make no sound: whoever came in must not hear that
     * we know (owner, 17 dic 2026). SIREN at full alarm volume, even in silent mode: to scare off or wake everyone.
     */
    enum class Mode(val key: String) { VIBRATE("vibrate"), SCREEN("screen"), SIREN("siren") }
    private const val K_MODE = "sentinel.guard.mode"
    var mode by mutableStateOf(Mode.entries.firstOrNull { it.key == KeyValueStore.get(K_MODE) } ?: Mode.VIBRATE); private set
    fun updateMode(m: Mode) {
        mode = m
        KeyValueStore.put(K_MODE, m.key)
        // Changed while ringing: follow the new mode at once
        alarm?.let { a -> stopOutputs(); alarm = null; raise(a) }
    }
    /** The silence alarm already dismissed for this "last heard": not raised again until the sentinel speaks. */
    private var dismissedSilence = -1L

    class Peer(val name: String, val remote: String, val connected: Boolean, val lastHeard: Long, val state: String)
    class Alarm(val event: SentinelEvent?, val from: String)

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    var running by mutableStateOf(false); private set
    var code by mutableStateOf<String?>(null); private set
    var addresses by mutableStateOf<List<String>>(emptyList()); private set
    var peer by mutableStateOf<Peer?>(null); private set
    var alarm by mutableStateOf<Alarm?>(null); private set
    val events = mutableStateListOf<Pair<String, SentinelEvent>>()

    private var link: LineLink? = null
    private var channel: SignedChannel? = null
    private var port = -1
    private var watchdog: Job? = null
    private var siren: Job? = null

    private fun key(): ByteArray = KeyValueStore.get(KEY)?.let { hexToBytes(it) }?.takeIf { it.size == 16 }
        ?: LxCrypto.randomBytes(16).also { KeyValueStore.put(KEY, it.toHex()) }

    fun start() {
        if (running) return
        port = SentinelPlatform.listen(PORT) { l -> scope.launch { handle(l) } }
        if (port < 0) return
        running = true
        refreshCode()
        watchdog = scope.launch {
            while (isActive) {
                delay(2_000)
                val p = peer ?: continue
                if (alarm == null && WatchState.isOn(p.state) && nowMillis() - p.lastHeard > SILENCE_MS && p.lastHeard != dismissedSilence) raise(Alarm(null, p.name))
            }
        }
    }

    private fun refreshCode() {
        addresses = SentinelPlatform.lanAddresses()
        code = addresses.takeIf { it.isNotEmpty() }?.let { Pairing(key(), it, port).code() }
    }

    /** The network may change (hotspot on): the code follows it. */
    fun refresh() { if (running) refreshCode() }

    fun stop() {
        running = false
        watchdog?.cancel()
        link?.close(); link = null; channel = null
        SentinelPlatform.stopListening()
        peer = null
        silence()
    }

    /** New key: the paired sentinel stops being accepted until it reads the new code. */
    fun forget() {
        KeyValueStore.put(KEY, null)
        link?.close(); link = null; channel = null; peer = null
        if (running) refreshCode()
    }

    fun arm() = send("ARM")
    fun disarm() { send("DISARM"); silence() }

    private fun send(type: String) {
        val l = link ?: return
        val ch = channel ?: return
        scope.launch { l.send(ch.seal(type)) }
    }

    private suspend fun handle(l: LineLink) {
        val ch = SignedChannel(key(), 'g')
        l.send(ch.hello())
        val first = withTimeoutOrNull(5_000) { l.readLine() }
        val hello = if (first != null && ch.takeHello(first)) withTimeoutOrNull(5_000) { l.readLine() }?.let { ch.open(it) } else null
        if (hello == null || hello.type != "HELLO") { l.close(); return }
        // The newest sentinel connection replaces the old one (it reconnected)
        link?.takeIf { it !== l }?.close()
        link = l; channel = ch
        peer = Peer(hello.body.ifBlank { "?" }.take(40), l.remote, true, nowMillis(), WatchState.DISARMED)
        while (true) {
            val line = l.readLine() ?: break
            val f = ch.open(line) ?: continue
            val p = peer ?: break
            when (f.type) {
                "BEAT", "STATE" -> {
                    peer = Peer(p.name, p.remote, true, nowMillis(), f.body)
                    if (!WatchState.isOn(f.body) && alarm?.event == null) silence()
                }
                "EVENT" -> {
                    peer = Peer(p.name, p.remote, true, nowMillis(), p.state)
                    val parts = f.body.split('|')
                    val e = SentinelEvent(parts.getOrElse(0) { "?" }, parts.getOrElse(1) { "" }, nowMillis())
                    events.add(0, p.name to e)
                    if (events.size > 50) events.removeAt(events.lastIndex)
                    raise(Alarm(e, p.name))
                }
            }
        }
        if (link === l) {
            link = null; channel = null
            peer?.let { peer = Peer(it.name, it.remote, false, it.lastHeard, it.state) }
        }
    }

    private var sounding = false

    private fun raise(a: Alarm) {
        alarm = a
        if (siren?.isActive == true) return
        when (mode) {
            Mode.SIREN -> {
                Device.loudAlarmVolume(true)
                Sound.play(ToneMode.SIREN)
                sounding = true
                siren = scope.launch { while (isActive) { Device.vibrate(700); delay(1_200) } }
            }
            // Three long pulses, a pause: felt in a pocket, hardly heard
            Mode.VIBRATE -> siren = scope.launch {
                while (isActive) { repeat(3) { Device.vibrate(600); delay(900) }; delay(1_500) }
            }
            Mode.SCREEN -> {}
        }
    }

    private fun stopOutputs() {
        siren?.cancel(); siren = null
        if (sounding) { Sound.stop(); Device.loudAlarmVolume(false); sounding = false }
    }

    fun silence() {
        alarm?.let { a -> if (a.event == null) dismissedSilence = peer?.lastHeard ?: -1L }
        alarm = null
        stopOutputs()
    }
}

/**
 * The sentinel phone: watches with the microphone and the accelerometer, keeps a connection to its guard
 * (reconnecting by itself), sends a heartbeat every few seconds and each event while armed. Arms and
 * disarms from its own screen or from the guard, with an exit delay to leave the room.
 */
object SentinelWatch {
    const val BEAT_MS = 5_000L
    private const val K_PAIR = "sentinel.watch.pairing"
    private const val K_NAME = "sentinel.watch.name"
    private const val K_NOISE = "sentinel.watch.noise"
    private const val K_KNOCK = "sentinel.watch.knock"
    private const val K_SENS = "sentinel.watch.sens"
    private const val K_DELAY = "sentinel.watch.delay"
    val DELAYS = listOf(0, 10, 30, 60)

    enum class Link { NONE, CONNECTING, CONNECTED, FAILED }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    var pairing by mutableStateOf(KeyValueStore.get(K_PAIR)?.let { Pairing.parse(it) }); private set
    var name by mutableStateOf(KeyValueStore.get(K_NAME) ?: ""); private set
    var noiseOn by mutableStateOf(KeyValueStore.get(K_NOISE) != "0"); private set
    var knockOn by mutableStateOf(KeyValueStore.get(K_KNOCK) != "0"); private set
    var sensitivity by mutableStateOf(Sensitivity.of(KeyValueStore.get(K_SENS))); private set
    var exitDelay by mutableStateOf(KeyValueStore.get(K_DELAY)?.toIntOrNull()?.takeIf { it in DELAYS } ?: 30); private set

    var link by mutableStateOf(Link.NONE); private set
    var guardAddress by mutableStateOf(""); private set
    var state by mutableStateOf(WatchState.DISARMED); private set
    var level by mutableStateOf<Double?>(null); private set
    var background by mutableStateOf<Double?>(null); private set
    var jolt by mutableStateOf(0.0); private set
    val events = mutableStateListOf<SentinelEvent>()

    private val noise = NoiseDetector(sensitivity)
    private val knock = KnockDetector(sensitivity)
    private var running = false
    private var jobs = emptyList<Job>()
    private var micJob: Job? = null
    private var armJob: Job? = null
    private var conn: LineLink? = null
    private var channel: SignedChannel? = null
    private val unsent = ArrayDeque<SentinelEvent>()

    fun pairWith(p: Pairing?) {
        pairing = p
        KeyValueStore.put(K_PAIR, p?.code())
        conn?.close()
    }
    fun updateName(n: String) { name = n.take(40); KeyValueStore.put(K_NAME, name) }
    fun updateNoise(on: Boolean) { noiseOn = on; KeyValueStore.put(K_NOISE, if (on) "1" else "0"); restartMic() }
    fun updateKnock(on: Boolean) { knockOn = on; KeyValueStore.put(K_KNOCK, if (on) "1" else "0") }
    fun updateSensitivity(s: Sensitivity) { sensitivity = s; noise.sensitivity = s; knock.sensitivity = s; KeyValueStore.put(K_SENS, s.key) }
    fun updateDelay(s: Int) { exitDelay = s; KeyValueStore.put(K_DELAY, s.toString()) }

    /** Starts watching and the link (the screen is open). Detection counts only while armed. */
    fun start() {
        if (running) return
        running = true
        restartMic()
        jobs = listOf(
            scope.launch {
                SentinelPlatform.acceleration().collect { v ->
                    val j = knock.feed(v.x, v.y, v.z, nowMillis())
                    jolt = knock.last
                    if (j != null && knockOn) trip("knock", ((j * 10).toInt() / 10.0).toString())
                }
            },
            scope.launch { linkLoop() },
        )
    }

    /** The microphone again (permission just granted, or switched on/off). */
    fun restartMic() {
        micJob?.cancel(); micJob = null
        level = null
        if (!running || !noiseOn || !SentinelPlatform.micPermission()) return
        micJob = scope.launch {
            SentinelPlatform.noiseLevels().collect { db ->
                val over = noise.feed(db, nowMillis())
                level = db; background = noise.background
                if (over != null) trip("noise", "+${over.toInt()} dB")
            }
        }
    }

    fun stop() {
        running = false
        jobs.forEach { it.cancel() }; jobs = emptyList()
        micJob?.cancel(); micJob = null
        disarm()
        conn?.close(); conn = null; channel = null
        link = Link.NONE
    }

    fun arm() {
        armJob?.cancel()
        armJob = scope.launch {
            for (left in exitDelay downTo 1) { changeState(WatchState.arming(left)); delay(1_000) }
            changeState(WatchState.ARMED)
        }
    }

    fun disarm() {
        armJob?.cancel(); armJob = null
        changeState(WatchState.DISARMED)
    }

    private fun changeState(s: String) {
        state = s
        sendNow("STATE", s)
    }

    private fun trip(kind: String, detail: String) {
        if (state != WatchState.ARMED) return
        val e = SentinelEvent(kind, detail, nowMillis())
        events.add(0, e)
        if (events.size > 50) events.removeAt(events.lastIndex)
        if (!sendNow("EVENT", "$kind|$detail")) unsent.addLast(e)
    }

    private fun sendNow(type: String, body: String): Boolean {
        val c = conn ?: return false
        val ch = channel ?: return false
        scope.launch { if (!c.send(ch.seal(type, body))) c.close() }
        return true
    }

    private suspend fun linkLoop() {
        while (running) {
            val p = pairing
            if (p == null) { link = Link.NONE; delay(1_000); continue }
            link = Link.CONNECTING
            val c = SentinelPlatform.connect(p.hosts, p.port)
            if (c == null) { link = Link.FAILED; delay(3_000); continue }
            val ch = SignedChannel(p.key, 's')
            val ok = c.send(ch.hello()) && (withTimeoutOrNull(5_000) { c.readLine() }?.let { ch.takeHello(it) } ?: false) &&
                c.send(ch.seal("HELLO", name.ifBlank { "Centinela" }))
            if (!ok) { c.close(); link = Link.FAILED; delay(3_000); continue }
            conn = c; channel = ch
            guardAddress = c.remote
            link = Link.CONNECTED
            c.send(ch.seal("STATE", state))
            while (unsent.isNotEmpty()) { val e = unsent.removeFirst(); c.send(ch.seal("EVENT", "${e.kind}|${e.detail}")) }
            val beat = scope.launch { while (isActive) { delay(BEAT_MS); if (!c.send(ch.seal("BEAT", state))) { c.close(); break } } }
            while (true) {
                val line = c.readLine() ?: break
                when (ch.open(line)?.type) {
                    "ARM" -> arm()
                    "DISARM" -> disarm()
                }
            }
            beat.cancel()
            if (conn === c) { conn = null; channel = null }
            if (running) { link = Link.FAILED; delay(2_000) }
        }
    }
}
