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
import org.offark.app.messages.Contact
import org.offark.app.messages.LxCrypto
import org.offark.app.messages.Messages
import org.offark.app.messages.MsgKind
import org.offark.app.messages.hexToBytes
import org.offark.app.messages.toHex
import org.offark.app.platform.KeyValueStore
import org.offark.app.platform.nowMillis
import org.offark.app.platform.utcOffsetMillis
import org.offark.app.platform.formatTime
import org.offark.app.data.AppSettings
import org.offark.app.generated.resources.*
import org.offark.app.ui.getString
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

    /**
     * The guard's view: a sentinel that was fully armed and now says disarmed, without the guard having asked,
     * is worth an alarm (its app restarted, or someone pressed "Disarm" on it). A countdown cancelled is not.
     */
    fun unexpectedOff(before: String?, now: String, ordered: Boolean) = before == ARMED && !isOn(now) && !ordered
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

    /**
     * The sentinel as the guard sees it. [rtt]: the last ping's round trip (ms); [lastPong]: when it came back.
     */
    data class Peer(
        val name: String, val remote: String, val connected: Boolean, val lastHeard: Long, val state: String,
        val rtt: Long? = null, val lastPong: Long = 0,
    )

    private var lastCoverage = Coverage.GOOD
    class Alarm(val event: SentinelEvent?, val from: String)

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    var running by mutableStateOf(false); private set
    var code by mutableStateOf<String?>(null); private set
    var addresses by mutableStateOf<List<String>>(emptyList()); private set
    var peer by mutableStateOf<Peer?>(null); private set
    var alarm by mutableStateOf<Alarm?>(null); private set
    /** F46 A: what happened, kept encrypted across restarts (newest first). */
    val log = SentinelLog(SentinelLog.secure, "sentinel-log-guard")

    private fun record(who: String, kind: String, detail: String = "", at: Long = nowMillis()) {
        scope.launch { runCatching { log.load(); log.add(LogEntry(at, kind, detail, who)) } }
    }

    /** F46 B: the photo of the alarm on screen (it comes a few seconds after the alarm), and its id. */
    var alarmPhoto by mutableStateOf<ByteArray?>(null); private set
    private val photoParts = PhotoChunks.Assembler()

    private fun takePhotoPiece(from: String, body: String) {
        val (id, sealed) = photoParts.add(body) ?: return
        val jpeg = PhotoChunks.unseal(key(), id, sealed) ?: run { SentinelPlatform.log("guard: photo $id did not open"); return }
        SentinelPlatform.log("guard: photo $id from $from, ${jpeg.size} bytes")
        if (alarm?.from == from) alarmPhoto = jpeg
        scope.launch { runCatching { log.load(); log.addPhoto(LogEntry(nowMillis(), "photo", "", from), id, jpeg) } }
    }

    /** When this guard last ordered arming, and when the sentinel last said its schedule acts: who armed it. */
    private var armOrderedAt = 0L
    private var schedAt = 0L
    private fun armedBy(now: Long) = when {
        now - schedAt < 120_000 -> "sched"
        now - armOrderedAt < 120_000 -> "guard"
        else -> "screen"
    }

    private var link: LineLink? = null
    private var channel: SignedChannel? = null
    private var port = -1
    private var watchdog: Job? = null
    private var siren: Job? = null

    /** The paired sentinel's messaging address (it sends it on connecting): its mesh alarms are ours. */
    private const val K_SENTINEL_MESH = "sentinel.guard.peerMesh"
    private const val K_MESH_SEEN = "sentinel.guard.meshSeen"
    /** Mesh alarms older than this when they arrive are only kept in Mensajes, not rung. */
    private const val MESH_FRESH_MS = 30 * 60_000L

    /** "address:publicKey" (hex) of this phone in Mensajes, sent to the sentinel; null if messages are unavailable. */
    internal suspend fun myMesh(): String? {
        if (!Messages.available) return null
        if (!Messages.loaded) runCatching { Messages.load() }
        val id = Messages.identity ?: return null
        return id.address.toHex() + ":" + id.publicKey.toHex()
    }

    /** New sentinel alarms that came by the mesh (its Wi-Fi link was down): rung like the others. */
    private fun checkMesh() {
        val from = KeyValueStore.get(K_SENTINEL_MESH)?.substringBefore(':') ?: return
        var seen = KeyValueStore.get(K_MESH_SEEN)?.toLongOrNull() ?: 0L
        val now = nowMillis()
        // By this phone's own clock (when it arrived): an old sentinel phone with the wrong time must still ring
        val fresh = Messages.inbox.filter { it.kind == MsgKind.SENTINEL.code && it.from == from && it.verified != false && it.receivedAt > seen } // a bad signature is someone else.sortedBy { it.receivedAt }
        for (m in fresh) {
            seen = maxOf(seen, m.receivedAt)
            if (now - m.receivedAt > MESH_FRESH_MS) continue
            val name = peer?.name ?: m.text.substringAfter('«', "").substringBefore('»').ifBlank { "?" }
            // "🚨 Centinela «Salón»: ruido +15 dB · 14:03" -> "ruido +15 dB" (the time is the event's own)
            val e = SentinelEvent("mesh", m.text.substringAfter(": ", m.text).substringBeforeLast(" · ").trim(), m.sentAt)
            record(name, e.kind, e.detail, e.at)
            raise(Alarm(e, name))
        }
        if (fresh.isNotEmpty()) KeyValueStore.put(K_MESH_SEEN, seen.toString())
    }

    private fun key(): ByteArray = KeyValueStore.get(KEY)?.let { hexToBytes(it) }?.takeIf { it.size == 16 }
        ?: LxCrypto.randomBytes(16).also { KeyValueStore.put(KEY, it.toHex()) }

    fun start() {
        if (running) return
        port = SentinelPlatform.listen(PORT) { l -> scope.launch { handle(l) } }
        if (port < 0) return
        running = true
        refreshCode()
        watchdog = scope.launch {
            // Alarms that came by the mesh before the guard opened count from now on
            if (KeyValueStore.get(K_MESH_SEEN) == null) KeyValueStore.put(K_MESH_SEEN, nowMillis().toString())
            while (isActive) {
                delay(2_000)
                runCatching { checkMesh() }
                val p = peer ?: continue
                // Coverage getting weak while on watch: one short buzz, so the phones can be moved closer in time
                val c = Coverage.of(p, nowMillis())
                if (c == Coverage.WEAK && lastCoverage == Coverage.GOOD && WatchState.isOn(p.state) && mode != Mode.SCREEN) SentinelPlatform.alarmVibrate(250)
                lastCoverage = c
                if (alarm == null && WatchState.isOn(p.state) && nowMillis() - p.lastHeard > SILENCE_MS && p.lastHeard != dismissedSilence) {
                    record(p.name, "silent")
                    raise(Alarm(null, p.name))
                }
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
        if (!running) return
        running = false
        SentinelPlatform.keepRunning(null)
        stopHotspot()
        watchdog?.cancel()
        if (listening) listen(false)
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

    /** The last order not obeyed after its retries ("ARM"/"DISARM"), for the screen; null when fine. */
    var unanswered by mutableStateOf<String?>(null); private set
    private var orderJob: Job? = null

    /** The Wi-Fi made by this phone for the sentinel (no router around); null when off. */
    class Hotspot(val ssid: String, val password: String?)
    var hotspot by mutableStateOf<Hotspot?>(null); private set
    var hotspotBusy by mutableStateOf(false); private set
    /** The last attempt failed: true = the phone can't now (another hotspot on), false = other error; null = fine. */
    var hotspotFailed by mutableStateOf<Boolean?>(null); private set

    fun startHotspot() {
        if (hotspotBusy || hotspot != null) return
        hotspotBusy = true; hotspotFailed = null
        SentinelPlatform.startHotspot(
            onStarted = { ssid, pass ->
                hotspotBusy = false
                hotspot = Hotspot(ssid, pass)
                SentinelPlatform.log("guard hotspot on")
                // Its address comes a moment later: the code must carry it
                scope.launch { delay(1_500); refresh(); delay(3_000); refresh() }
            },
            onFailed = { incompatible -> hotspotBusy = false; hotspot = null; hotspotFailed = incompatible },
            onStopped = { hotspotBusy = false; hotspot = null; refresh() },
        )
    }

    fun stopHotspot() {
        SentinelPlatform.stopHotspot()
        hotspot = null; hotspotBusy = false
        refresh()
    }

    /** The guard asked to disarm (so the sentinel showing up disarmed is no surprise); cleared on arming. */
    private var disarmOrdered = false

    fun arm() { disarmOrdered = false; armOrderedAt = nowMillis(); order("ARM") { WatchState.isOn(it) } }
    fun disarm() { disarmOrdered = true; order("DISARM") { !WatchState.isOn(it) }; silence() }

    /** Sends [type] and checks the sentinel's state follows within 4 s; up to 3 tries. */
    private fun order(type: String, done: (String) -> Boolean) {
        orderJob?.cancel()
        unanswered = null
        orderJob = scope.launch {
            repeat(3) {
                send(type)
                repeat(8) { delay(500); if (peer?.state?.let(done) == true) return@launch }
                SentinelPlatform.log("guard $type not obeyed, retry")
            }
            unanswered = type
        }
    }

    private fun send(type: String, body: String = "") {
        SentinelPlatform.log("guard send $type link=${link != null}")
        val l = link ?: return
        val ch = channel ?: return
        scope.launch { ch.sendOn(l, type, body) }
    }

    /** F46 D: seeing the sentinel's camera live: the last picture (JPEG) and whether it refused. */
    var watching by mutableStateOf(false); private set
    var videoFrame by mutableStateOf<ByteArray?>(null); private set
    var videoAt by mutableStateOf(0L); private set
    var videoRefused by mutableStateOf(false); private set
    private var watchJob: Job? = null
    private val frameParts = PhotoChunks.Assembler(maxOpen = 2)

    /** Asks the sentinel for its camera and keeps asking every 20 s (it stops by itself 45 s after the last ask). */
    fun watch(on: Boolean) {
        watchJob?.cancel(); watchJob = null
        watching = on && link != null
        if (!watching) { videoFrame = null; send("VIDEO", "off"); return }
        videoRefused = false
        watchJob = scope.launch { while (isActive) { send("VIDEO", "on"); delay(20_000) } }
    }

    private fun takeFrame(body: String) {
        if (!watching) return
        val (id, sealed) = frameParts.add(body) ?: return
        val jpeg = PhotoChunks.unseal(key(), id, sealed) ?: return
        videoFrame = jpeg
        videoAt = nowMillis()
    }

    /** F46 C: hearing the sentinel live, now; its loudness 0..1 for the meter; refused = it does not allow it. */
    var listening by mutableStateOf(false); private set
    var listenLevel by mutableStateOf(0.0); private set
    var listenRefused by mutableStateOf(false); private set
    private var speaker: SoundOut? = null
    private var listenJob: Job? = null

    /** Asks the sentinel for its sound and keeps asking every 20 s (it stops by itself 45 s after the last ask). */
    fun listen(on: Boolean) {
        listenJob?.cancel(); listenJob = null
        speaker?.close(); speaker = null
        listenLevel = 0.0
        listening = on && link != null
        if (!listening) { send("LISTEN", "off"); return }
        listenRefused = false
        speaker = SentinelPlatform.speaker(LiveAudio.RATE)
        listenJob = scope.launch { while (isActive) { send("LISTEN", "on"); delay(20_000) } }
    }

    @OptIn(kotlin.io.encoding.ExperimentalEncodingApi::class)
    private fun takeAudio(body: String) {
        if (!listening) return
        val id = body.substringBefore('|')
        val sealed = runCatching { kotlin.io.encoding.Base64.decode(body.substringAfter('|')) }.getOrNull() ?: return
        val bytes = PhotoChunks.unseal(key(), id, sealed) ?: return
        val samples = LiveAudio.decode(bytes)
        listenLevel = LiveAudio.peak(samples)
        speaker?.write(samples)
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
        // What it was before this connection (it may have restarted meanwhile); the first state tells
        var before: String? = peer?.state
        var fresh = true
        // It had dropped while on watch: say it is back
        if (peer?.connected == false && WatchState.isOn(before)) record(peer?.name ?: "?", "link_back")
        peer = Peer(hello.body.ifBlank { "?" }.take(40), l.remote, true, nowMillis(), WatchState.DISARMED)
        myMesh()?.let { ch.sendOn(l, "MESH", it) }
        val pinger = scope.launch {
            while (isActive) { delay(SentinelWatch.BEAT_MS); if (!ch.sendOn(l, "PING", nowMillis().toString())) break }
        }
        while (true) {
            val line = l.readLine() ?: break
            val f = ch.open(line) ?: continue
            val p = peer ?: break
            when (f.type) {
                "BEAT", "STATE" -> {
                    peer = p.copy(connected = true, lastHeard = nowMillis(), state = f.body)
                    // Armed anew (here, from the sentinel's screen or by its schedule): a later disarm must be asked for again
                    if (f.body == WatchState.ARMED && before != WatchState.ARMED) {
                        disarmOrdered = false
                        // Not when the guard just opened and finds it already armed: that is not news
                        if (before != null) record(p.name, "armed", armedBy(nowMillis()))
                    }
                    if (WatchState.unexpectedOff(before, f.body, disarmOrdered)) {
                        SentinelPlatform.log("guard: ${p.name} disarmed unexpectedly (restart=$fresh)")
                        val e = SentinelEvent(if (fresh) "off_restart" else "off_local", "", nowMillis())
                        record(p.name, e.kind)
                        raise(Alarm(e, p.name))
                    } else {
                        if (before == WatchState.ARMED && !WatchState.isOn(f.body)) record(p.name, "disarmed", if (nowMillis() - schedAt < 120_000) "sched" else "guard")
                        if (!WatchState.isOn(f.body) && alarm?.event == null) silence()
                    }
                    before = f.body
                    fresh = false
                }
                "EVENT" -> {
                    peer = p.copy(connected = true, lastHeard = nowMillis())
                    val parts = f.body.split('|')
                    val e = SentinelEvent(parts.getOrElse(0) { "?" }, parts.getOrElse(1) { "" }, nowMillis())
                    record(p.name, e.kind, e.detail, e.at)
                    raise(Alarm(e, p.name))
                }
                "MESH" -> if (f.body.matches(MeshAddress.ADDRESS)) KeyValueStore.put(K_SENTINEL_MESH, f.body)
                "PHOTO" -> {
                    peer = p.copy(connected = true, lastHeard = nowMillis())
                    takePhotoPiece(p.name, f.body)
                }
                "AUDIO" -> { peer = p.copy(connected = true, lastHeard = nowMillis()); takeAudio(f.body) }
                "LISTENING" -> if (f.body == "refused" && listening) { listen(false); listenRefused = true }
                "FRAME" -> { peer = p.copy(connected = true, lastHeard = nowMillis()); takeFrame(f.body) }
                "VIDEOING" -> if (f.body == "refused" && watching) { watch(false); videoRefused = true }
                // Its schedule (F64): "on" before arming itself, "off" before disarming (expected, no alarm)
                "SCHED" -> {
                    peer = p.copy(connected = true, lastHeard = nowMillis())
                    if (f.body == "off") disarmOrdered = true
                    // The arming or disarming that follows is recorded as done by its schedule
                    if (f.body == "on" || f.body == "off") schedAt = nowMillis()
                }
                "PONG" -> f.body.toLongOrNull()?.let { sent ->
                    val now = nowMillis()
                    peer = p.copy(connected = true, lastHeard = now, rtt = (now - sent).coerceAtLeast(0), lastPong = now)
                }
            }
        }
        pinger.cancel()
        if (link === l) {
            if (listening) listen(false)
            if (watching) watch(false)
            link = null; channel = null
            peer?.let { if (WatchState.isOn(it.state)) record(it.name, "link_lost"); peer = it.copy(connected = false) }
        }
    }

    private var sounding = false

    private fun raise(a: Alarm) {
        alarm = a
        // Also as a notification: seen on the lock screen with the screen off (updated by each new alarm)
        scope.launch {
            val e = a.event
            val kind = when (e?.kind) { "noise" -> getString(Res.string.sen_kind_noise); "knock" -> getString(Res.string.sen_kind_knock); "door" -> getString(Res.string.sen_kind_door); "light" -> getString(Res.string.sen_kind_light); "motion" -> getString(Res.string.sen_kind_motion); "cry" -> getString(Res.string.sen_kind_cry); "off_restart" -> getString(Res.string.sen_kind_off_restart); "off_local" -> getString(Res.string.sen_kind_off_local); "mesh" -> getString(Res.string.sen_kind_mesh); else -> e?.kind.orEmpty() }
            SentinelPlatform.alarmNotice(
                getString(Res.string.sen_alarm_title),
                if (e == null) getString(Res.string.sen_alarm_silent, a.from) else getString(Res.string.sen_alarm_event, a.from,
                    (if (e.kind == "mesh") "${e.detail} $kind" else "$kind ${e.detail}").trim(), formatTime(e.at, AppSettings.effectiveLanguage)),
            )
        }
        if (siren?.isActive == true) return
        when (mode) {
            Mode.SIREN -> {
                Device.loudAlarmVolume(true)
                Sound.play(ToneMode.SIREN)
                sounding = true
                siren = scope.launch { while (isActive) { SentinelPlatform.alarmVibrate(700); delay(1_200) } }
            }
            // Three long pulses, a pause: felt in a pocket, hardly heard
            Mode.VIBRATE -> siren = scope.launch {
                while (isActive) { repeat(3) { SentinelPlatform.alarmVibrate(600); delay(900) }; delay(1_500) }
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
        alarmPhoto = null
        stopOutputs()
        SentinelPlatform.alarmNotice(null)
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
    private const val K_DOOR = "sentinel.watch.door"
    private const val K_LIGHT = "sentinel.watch.light"
    private const val K_CAMERA = "sentinel.watch.camera"
    private const val K_PHOTO = "sentinel.watch.photo"
    private const val K_CRY = "sentinel.watch.cry"
    private const val K_LISTEN = "sentinel.watch.listen"
    private const val K_VIDEO = "sentinel.watch.video"
    /** Live pictures: this long side (px) and at most this often. */
    private const val VIDEO_SIDE = 480
    private const val VIDEO_EVERY_MS = 400L
    /** The guard asks again every 20 s while it listens; without it, the sound stops after this. */
    private const val LISTEN_MS = 45_000L
    /** At most one photo every 20 s: a person walking about trips the alarm again and again. */
    private const val PHOTO_EVERY_MS = 20_000L
    private const val K_SENS = "sentinel.watch.sens"
    private const val K_ZONE = "sentinel.watch.zone"
    private const val K_GUARD_MESH = "sentinel.watch.guardMesh"
    /** The guard unheard this long: an alarm also goes by the mesh (phone to phone, Bluetooth). */
    const val MESH_AFTER_MS = 15_000L
    /** Alarms kept while the guard is out of reach (the latest ones). */
    const val MAX_UNSENT = 50
    /** At most one mesh alarm this often (each is a message carried by everyone's phones). */
    const val MESH_EVERY_MS = 60_000L
    private const val K_DELAY = "sentinel.watch.delay"
    val DELAYS = listOf(0, 10, 30, 60)
    private const val K_SCHED = "sentinel.watch.schedule"
    /** How often the clock is looked at for the schedule. */
    private const val SCHED_TICK_MS = 15_000L

    enum class Link { NONE, CONNECTING, CONNECTED, FAILED }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    var pairing by mutableStateOf(KeyValueStore.get(K_PAIR)?.let { Pairing.parse(it) }); private set
    var name by mutableStateOf(KeyValueStore.get(K_NAME) ?: ""); private set
    var noiseOn by mutableStateOf(KeyValueStore.get(K_NOISE) != "0"); private set
    var knockOn by mutableStateOf(KeyValueStore.get(K_KNOCK) != "0"); private set
    /** Door opened, by the magnetometer (off by default: the phone has to be placed for it). */
    var doorOn by mutableStateOf(KeyValueStore.get(K_DOOR) == "1"); private set
    /** Light in the dark (off by default). */
    var lightOn by mutableStateOf(KeyValueStore.get(K_LIGHT) == "1"); private set
    /** Change of the magnetic field from the learnt one (µT); null while off or learning. */
    var doorChange by mutableStateOf<Double?>(null); private set
    /** The light now (lux) and the dark learnt (lux); null while off. */
    var lux by mutableStateOf<Double?>(null); private set
    var luxBackground by mutableStateOf<Double?>(null); private set
    /** Off by default: the camera is asked for only when the user turns it on. */
    var cameraOn by mutableStateOf(KeyValueStore.get(K_CAMERA) == "1"); private set
    /** F46 B: a photo of each alarm to the guard (needs the camera on). Off by default: it is the only thing sent that shows the home. */
    var photoOn by mutableStateOf(KeyValueStore.get(K_PHOTO) == "1"); private set
    /** F46 C: a baby crying is an alarm (off by default). */
    var cryOn by mutableStateOf(KeyValueStore.get(K_CRY) == "1"); private set
    /** F46 C: the guard may listen live (off by default: it is the microphone, sent). */
    var listenAllowed by mutableStateOf(KeyValueStore.get(K_LISTEN) == "1"); private set
    /** F46 D: the guard may see the camera live (off by default: it shows the place; needs the camera on). */
    var videoAllowed by mutableStateOf(KeyValueStore.get(K_VIDEO) == "1"); private set
    /** The guard is watching now: shown big on this screen. */
    var watched by mutableStateOf(false); private set
    private var videoUntil = 0L

    /** The last piece sounded like crying (the screen's test meter). */
    var crying by mutableStateOf(false); private set
    /** The guard is listening now: shown big on this screen. */
    var listened by mutableStateOf(false); private set
    private var listenUntil = 0L
    private val cry = CryDetector()
    private var audioOut = ByteArray(0)
    private var audioSeq = 0L
    private var photoAt = 0L
    var sensitivity by mutableStateOf(Sensitivity.of(KeyValueStore.get(K_SENS))); private set
    var exitDelay by mutableStateOf(KeyValueStore.get(K_DELAY)?.toIntOrNull()?.takeIf { it in DELAYS } ?: 30); private set
    /** F64: arms itself every day at a time and disarms at another (off by default). */
    var schedule by mutableStateOf(ArmSchedule.parse(KeyValueStore.get(K_SCHED))); private set

    var link by mutableStateOf(Link.NONE); private set
    /** When the guard was last heard (its pings): long ago while "connected" = weak coverage. */
    var guardHeard by mutableStateOf(0L); private set
    var guardAddress by mutableStateOf(""); private set
    var state by mutableStateOf(WatchState.DISARMED); private set
    var level by mutableStateOf<Double?>(null); private set
    var background by mutableStateOf<Double?>(null); private set
    var jolt by mutableStateOf(0.0); private set
    /** Share of the picture changing now (0..1); null while the camera is off or not started. */
    var motion by mutableStateOf<Double?>(null); private set
    /** The last camera picture (MotionDetector.W x H, grey), to choose the zone; null while the camera is off. */
    var picture by mutableStateOf<ByteArray?>(null); private set
    /** Zone cells watched by the camera; empty = all of the picture. */
    var zone by mutableStateOf(MotionDetector.parseZone(KeyValueStore.get(K_ZONE))); private set
    /** F46 A: what happened, kept encrypted across restarts (newest first). */
    val log = SentinelLog(SentinelLog.secure, "sentinel-log-watch")

    private fun record(kind: String, detail: String = "", at: Long = nowMillis()) {
        scope.launch { runCatching { log.load(); log.add(LogEntry(at, kind, detail)) } }
    }

    /** Who started the arming under way: "screen", "guard" or "sched". */
    private var armBy = "screen"
    /** The guard's messaging address is known (exchanged over Wi-Fi): alarms can go by the mesh. */
    var meshReady by mutableStateOf(KeyValueStore.get(K_GUARD_MESH) != null); private set
    /** When the last alarm went by the mesh; 0 = never. */
    var meshSentAt by mutableStateOf(0L); private set

    private val noise = NoiseDetector(sensitivity)
    private val knock = KnockDetector(sensitivity)
    private val door = DoorDetector(sensitivity)
    private val bright = LightDetector(sensitivity)
    private var doorJob: Job? = null
    private var lightJob: Job? = null
    private val sight = MotionDetector(sensitivity).also { it.zone = zone }
    private var camJob: Job? = null
    private var running = false
    private var jobs = emptyList<Job>()
    private var micJob: Job? = null
    private var armJob: Job? = null
    private var conn: LineLink? = null
    private var channel: SignedChannel? = null
    private val unsent = ArrayDeque<SentinelEvent>()
    private var lostWhileArmed = false

    fun pairWith(p: Pairing?) {
        pairing = p
        KeyValueStore.put(K_PAIR, p?.code())
        conn?.close()
    }
    fun updateName(n: String) { name = n.take(40); KeyValueStore.put(K_NAME, name) }
    fun updateNoise(on: Boolean) { noiseOn = on; KeyValueStore.put(K_NOISE, if (on) "1" else "0"); restartMic() }
    fun updateKnock(on: Boolean) { knockOn = on; KeyValueStore.put(K_KNOCK, if (on) "1" else "0") }
    fun updateDoor(on: Boolean) { doorOn = on; KeyValueStore.put(K_DOOR, if (on) "1" else "0"); restartDoor() }
    fun updateLight(on: Boolean) { lightOn = on; KeyValueStore.put(K_LIGHT, if (on) "1" else "0"); restartLight() }

    /** The magnetometer, only while "door" is on. */
    private fun restartDoor() {
        doorJob?.cancel(); doorJob = null; doorChange = null
        if (!running || !doorOn || !SentinelPlatform.hasMagnetometer()) return
        door.relearn()
        doorJob = scope.launch {
            SentinelPlatform.magnetic().collect { v ->
                val d = door.feed(v, nowMillis())
                doorChange = if (door.learning) null else door.last
                if (d != null) trip("door", "${d.toInt()} µT")
            }
        }
    }

    /** The light sensor, only while "light" is on. */
    private fun restartLight() {
        lightJob?.cancel(); lightJob = null; lux = null; luxBackground = null
        if (!running || !lightOn || !SentinelPlatform.hasLightSensor()) return
        bright.relearn(nowMillis())
        lightJob = scope.launch {
            SentinelPlatform.light().collect { l ->
                val hit = bright.feed(l, nowMillis())
                lux = l; luxBackground = bright.backgroundLux
                if (hit != null) trip("light", "${hit.toInt()} lux")
            }
        }
    }
    fun updateCamera(on: Boolean) { cameraOn = on; KeyValueStore.put(K_CAMERA, if (on) "1" else "0"); restartCamera() }
    fun updatePhoto(on: Boolean) { photoOn = on; KeyValueStore.put(K_PHOTO, if (on) "1" else "0"); restartCamera() }
    fun updateCry(on: Boolean) { cryOn = on; KeyValueStore.put(K_CRY, if (on) "1" else "0"); restartMic() }
    fun updateVideo(on: Boolean) {
        videoAllowed = on; KeyValueStore.put(K_VIDEO, if (on) "1" else "0")
        if (!on) { videoUntil = 0; watched = false; sendNow("VIDEOING", "refused") }
        restartCamera()
    }

    fun updateListen(on: Boolean) {
        listenAllowed = on; KeyValueStore.put(K_LISTEN, if (on) "1" else "0")
        if (!on) { listenUntil = 0; listened = false; sendNow("LISTENING", "refused") }
        restartMic()
    }
    fun updateSensitivity(s: Sensitivity) { sensitivity = s; noise.sensitivity = s; knock.sensitivity = s; sight.sensitivity = s; door.sensitivity = s; bright.sensitivity = s; KeyValueStore.put(K_SENS, s.key) }
    fun toggleZoneCell(c: Int) {
        zone = if (c in zone) zone - c else zone + c
        sight.zone = zone
        KeyValueStore.put(K_ZONE, MotionDetector.zoneCode(zone))
    }
    fun clearZone() { zone = emptySet(); sight.zone = zone; KeyValueStore.put(K_ZONE, "") }
    fun updateDelay(s: Int) { exitDelay = s; KeyValueStore.put(K_DELAY, s.toString()) }
    fun updateSchedule(s: ArmSchedule) { schedule = s; KeyValueStore.put(K_SCHED, s.code()); schedWasInside = null }

    /** Where the last schedule check stood (null: not checked yet, or the schedule just changed: only learn). */
    private var schedWasInside: Boolean? = null

    private suspend fun scheduleLoop() {
        while (true) {
            val now = nowMillis()
            val sch = schedule
            val minute = ArmSchedule.minuteOfDay(now, utcOffsetMillis(now))
            when (sch.edge(schedWasInside, minute)) {
                ArmSchedule.Edge.ARM -> if (!WatchState.isOn(state)) {
                    SentinelPlatform.log("watch schedule: arm")
                    sendNow("SCHED", "on")
                    arm("sched")
                }
                ArmSchedule.Edge.DISARM -> if (WatchState.isOn(state)) {
                    SentinelPlatform.log("watch schedule: disarm")
                    // Told first, so that the guard does not take it for an intruder pressing "Disarm"
                    if (sendNow("SCHED", "off")) delay(1_500)
                    disarm("sched")
                }
                null -> {}
            }
            schedWasInside = if (sch.on) sch.inside(minute) else null
            delay(SCHED_TICK_MS)
        }
    }

    /** True after [onAppVisible] stopped everything; back to false when the app is in front again (the screen restarts it). */
    var stoppedInBackground by mutableStateOf(false); private set

    /**
     * The app went to the background or came back (MainActivity). Disarmed and with no guard on the line there is
     * nothing to watch for nor anyone to arm it from afar: stop, so the camera and the microphone are not left on.
     */
    fun onAppVisible(visible: Boolean) {
        if (visible) { stoppedInBackground = false; return }
        // With a schedule it must stay on to arm itself later
        if (running && !WatchState.isOn(state) && link != Link.CONNECTED && !schedule.on) {
            SentinelPlatform.log("watch stopped in the background: disarmed, no guard")
            stop()
            stoppedInBackground = true
        }
    }

    /** Starts watching and the link (the screen is open). Detection counts only while armed. */
    fun start() {
        if (running) return
        running = true
        restartMic()
        restartCamera()
        restartDoor()
        restartLight()
        jobs = listOf(
            scope.launch {
                SentinelPlatform.acceleration().collect { v ->
                    val j = knock.feed(v.x, v.y, v.z, nowMillis())
                    jolt = knock.last
                    if (j != null && knockOn) trip("knock", ((j * 10).toInt() / 10.0).toString())
                }
            },
            scope.launch { linkLoop() },
            scope.launch { scheduleLoop() },
        )
    }

    /** The microphone again (permission just granted, or switched on/off). */
    fun restartMic() {
        micJob?.cancel(); micJob = null
        level = null; crying = false; listened = false
        if (!running || !(noiseOn || cryOn || listenAllowed) || !SentinelPlatform.micPermission()) return
        micJob = scope.launch {
          // The microphone can end by itself (the audio service restarts, another app takes it): try again, like
          // the camera, instead of staying deaf while armed
          var wait = 2_000L
          while (isActive) {
            var got = 0
            SentinelPlatform.micPieces().collect { piece ->
                got++
                val now = nowMillis()
                val db = levelOf(piece)
                level = db
                if (noiseOn) {
                    val over = noise.feed(db, now)
                    background = noise.background
                    if (over != null) trip("noise", "+${over.toInt()} dB")
                }
                if (cryOn) {
                    if (cry.feed(piece, now)) trip("cry", "")
                    crying = cry.last
                }
                val hearing = listenAllowed && now < listenUntil && link == Link.CONNECTED
                if (hearing != listened) {
                    listened = hearing
                    if (hearing) record("listened") else audioOut = ByteArray(0)
                }
                if (hearing) sendAudio(LiveAudio.encode(piece))
            }
            if (!running || !SentinelPlatform.micPermission()) break
            level = null
            if (got > 50) wait = 2_000L else wait = (wait * 2).coerceAtMost(60_000L)
            SentinelPlatform.log("watch microphone ended (pieces=$got), retry in ${wait / 1000} s")
            delay(wait)
          }
        }
    }

    /** The camera again (permission just granted, or switched on/off); reopened if another app took it. */
    fun restartCamera() {
        camJob?.cancel(); camJob = null
        motion = null; picture = null
        if (!running || !cameraOn || !SentinelPlatform.cameraPermission()) return
        camJob = scope.launch {
            var wait = 5_000L
            while (isActive) {
                var got = false
                SentinelPlatform.cameraFrames(photos = photoOn || videoAllowed).collect { px ->
                    got = true
                    val m = sight.feed(px, nowMillis())
                    motion = sight.last
                    picture = px
                    if (m != null) trip("motion", "${(m * 100).toInt()} %")
                }
                motion = null; picture = null
                // Taken by another app: back soon. Failing without a single frame: ever more slowly (up to 2 min)
                wait = if (got) 5_000L else minOf(wait * 2, 120_000L)
                SentinelPlatform.log("watch camera ended (frames=$got), retry in ${wait / 1000} s")
                delay(wait)
            }
        }
    }

    fun stop() {
        if (!running) return
        running = false
        SentinelPlatform.keepRunning(null)
        jobs.forEach { it.cancel() }; jobs = emptyList()
        micJob?.cancel(); micJob = null
        camJob?.cancel(); camJob = null; motion = null
        doorJob?.cancel(); doorJob = null; doorChange = null
        lightJob?.cancel(); lightJob = null; lux = null; luxBackground = null
        videoJob?.cancel(); videoJob = null; watched = false; videoUntil = 0
        disarm()
        // disarm() sends STATE in the background: close a moment later, or the guard never learns it was stopped
        val c = conn
        conn = null; channel = null
        if (c != null) scope.launch { delay(500); c.close() }
        link = Link.NONE
    }

    fun arm(by: String = "screen") {
        armBy = by
        armJob?.cancel()
        armJob = scope.launch {
            for (left in exitDelay downTo 1) { changeState(WatchState.arming(left)); delay(1_000) }
            // The phone has just been put in place: learn its field and the dark from here
            door.relearn(); bright.relearn(nowMillis())
            changeState(WatchState.ARMED)
            record("armed", armBy)
        }
    }

    fun disarm(by: String = "screen") {
        armJob?.cancel(); armJob = null
        if (state == WatchState.ARMED) record("disarmed", by)
        changeState(WatchState.DISARMED)
    }

    private fun changeState(s: String) {
        SentinelPlatform.log("watch state $s")
        state = s
        sendNow("STATE", s)
    }

    private fun trip(kind: String, detail: String) {
        SentinelPlatform.log("watch trip $kind $detail state=$state")
        if (state != WatchState.ARMED) return
        val e = SentinelEvent(kind, detail, nowMillis())
        record(kind, detail, e.at)
        // Not heard from the guard for a while: the link may be half dead (written, never delivered). Keep it to send
        // again when it is back too; a repeated alarm is better than a lost one.
        val doubtful = nowMillis() - guardHeard > 2 * BEAT_MS
        if (!sendNow("EVENT", "$kind|$detail") || doubtful) {
            unsent.addLast(e)
            while (unsent.size > MAX_UNSENT) unsent.removeFirst()
        }
        if (photoOn && cameraOn && camJob != null && e.at - photoAt >= PHOTO_EVERY_MS) {
            photoAt = e.at
            scope.launch { runCatching { sendPhoto() } }
        }
        // The guard out of reach: also by the mesh, if the guard's address is known
        if (link != Link.CONNECTED || nowMillis() - guardHeard > MESH_AFTER_MS) scope.launch { runCatching { meshAlarm(e) } }
    }

    private var videoJob: Job? = null

    /** F46 D: small pictures to the guard while it watches (a few a second), sealed like the photos. */
    private fun ensureVideo() {
        if (videoJob?.isActive == true) return
        videoJob = scope.launch {
            record("watched")
            while (isActive && running && nowMillis() < videoUntil && videoAllowed && camJob != null) {
                watched = true
                val started = nowMillis()
                val jpeg = SentinelPlatform.snapshot(VIDEO_SIDE)
                val key = pairing?.key
                val c = conn
                val ch = channel
                if (jpeg != null && key != null && c != null && ch != null) {
                    val id = PhotoChunks.newId()
                    val sealed = PhotoChunks.seal(key, id, jpeg)
                    if (sealed.size <= PhotoChunks.MAX_BYTES) for (piece in PhotoChunks.split(id, sealed)) if (!ch.sendOn(c, "FRAME", piece)) break
                }
                delay((VIDEO_EVERY_MS - (nowMillis() - started)).coerceAtLeast(50))
            }
            watched = false
        }
    }

    /** F46 C: live sound in 200 ms lines, sealed with the pairing key (as the photos). */
    @OptIn(kotlin.io.encoding.ExperimentalEncodingApi::class)
    private fun sendAudio(bytes: ByteArray) {
        audioOut += bytes
        if (audioOut.size < 1_600) return
        val key = pairing?.key ?: return
        val id = (++audioSeq).toString(16).padStart(16, '0')
        sendNow("AUDIO", id + "|" + kotlin.io.encoding.Base64.encode(PhotoChunks.seal(key, id, audioOut)))
        audioOut = ByteArray(0)
    }

    /** F46 B: a photo now, sealed with the pairing key, in pieces to the guard. Not kept on this phone. */
    private suspend fun sendPhoto() {
        val jpeg = SentinelPlatform.snapshot() ?: run { SentinelPlatform.log("watch: no photo"); return }
        val key = pairing?.key ?: return
        val c = conn ?: return
        val ch = channel ?: return
        val id = PhotoChunks.newId()
        val sealed = PhotoChunks.seal(key, id, jpeg)
        if (sealed.size > PhotoChunks.MAX_BYTES) return
        for (piece in PhotoChunks.split(id, sealed)) if (!ch.sendOn(c, "PHOTO", piece)) { c.close(); return }
        record("photo_sent", "${jpeg.size / 1024} KB")
        SentinelPlatform.log("watch: photo $id sent, ${jpeg.size} bytes")
    }

    private suspend fun meshAlarm(e: SentinelEvent) {
        val g = KeyValueStore.get(K_GUARD_MESH)?.takeIf { it.matches(MeshAddress.FULL) } ?: return
        if (nowMillis() - meshSentAt < MESH_EVERY_MS || !Messages.available) return
        if (!Messages.loaded) Messages.load()
        if (Messages.identity == null) return
        val kind = when (e.kind) { "noise" -> getString(Res.string.sen_kind_noise); "knock" -> getString(Res.string.sen_kind_knock); "door" -> getString(Res.string.sen_kind_door); "light" -> getString(Res.string.sen_kind_light); "motion" -> getString(Res.string.sen_kind_motion); "cry" -> getString(Res.string.sen_kind_cry); else -> e.kind }
        val text = getString(Res.string.sen_mesh_text, name.ifBlank { "Centinela" }, "$kind ${e.detail}".trim(), formatTime(e.at, AppSettings.effectiveLanguage))
        Messages.compose(Contact(g.substringBefore(':'), g.substringAfter(':'), "", 0), MsgKind.SENTINEL, text)
        meshSentAt = nowMillis()
        record("mesh_sent", "$kind ${e.detail}".trim())
        SentinelPlatform.log("watch alarm sent by the mesh")
    }

    private fun sendNow(type: String, body: String): Boolean {
        val c = conn ?: return false
        val ch = channel ?: return false
        scope.launch { if (!ch.sendOn(c, type, body)) c.close() }
        return true
    }

    private suspend fun linkLoop() {
        while (running) {
            val p = pairing
            if (p == null) { link = Link.NONE; delay(1_000); continue }
            link = Link.CONNECTING
            val c = SentinelPlatform.connect(p.hosts, p.port)
            if (c == null) { link = Link.FAILED; delay(3_000); continue }
            try {
            val ch = SignedChannel(p.key, 's')
            val ok = c.send(ch.hello()) && (withTimeoutOrNull(5_000) { c.readLine() }?.let { ch.takeHello(it) } ?: false) &&
                ch.sendOn(c, "HELLO", name.ifBlank { "Centinela" })
            if (!ok) { c.close(); link = Link.FAILED; delay(3_000); continue }
            conn = c; channel = ch
            guardAddress = c.remote
            if (lostWhileArmed) { record("link_back"); lostWhileArmed = false }
            link = Link.CONNECTED
            guardHeard = nowMillis()
            ch.sendOn(c, "STATE", state)
            SentinelGuard.myMesh()?.let { ch.sendOn(c, "MESH", it.substringBefore(':')) }
            while (unsent.isNotEmpty()) {
                val e = unsent.first()
                if (!ch.sendOn(c, "EVENT", "${e.kind}|${e.detail}")) break // still in the queue for the next link
                unsent.removeFirst()
            }
            val beat = scope.launch { while (isActive) { delay(BEAT_MS); if (!ch.sendOn(c, "BEAT", state)) { c.close(); break } } }
            while (true) {
                val line = c.readLine() ?: break
                val f = ch.open(line)
                if (f == null) { SentinelPlatform.log("watch rejected: ${line.substringBefore(' ')} ${line.split(' ').getOrNull(1)}"); continue }
                if (f.type != "PING") SentinelPlatform.log("watch got ${f.type}")
                guardHeard = nowMillis()
                when (f.type) {
                    "ARM" -> arm("guard")
                    "DISARM" -> disarm("guard")
                    "LISTEN" -> when {
                        f.body != "on" -> listenUntil = 0
                        listenAllowed && micJob != null -> listenUntil = nowMillis() + LISTEN_MS
                        else -> ch.sendOn(c, "LISTENING", "refused")
                    }
                    "VIDEO" -> when {
                        f.body != "on" -> videoUntil = 0
                        videoAllowed && camJob != null -> { videoUntil = nowMillis() + LISTEN_MS; ensureVideo() }
                        else -> ch.sendOn(c, "VIDEOING", "refused")
                    }
                    "PING" -> ch.sendOn(c, "PONG", f.body)
                    "MESH" -> if (f.body.matches(MeshAddress.FULL)) { KeyValueStore.put(K_GUARD_MESH, f.body); meshReady = true }
                }
            }
            beat.cancel()
            listenUntil = 0
            videoUntil = 0
            if (conn === c) { conn = null; channel = null }
            if (running && state == WatchState.ARMED && !lostWhileArmed) { record("link_lost"); lostWhileArmed = true }
            } finally {
                // Stopped while connecting or talking (this job cancelled): never leave the socket open
                if (!running || conn !== c) c.close()
            }
            if (running) { link = Link.FAILED; delay(2_000) }
        }
    }
}
