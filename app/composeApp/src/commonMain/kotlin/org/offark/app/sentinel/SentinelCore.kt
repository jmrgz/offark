package org.offark.app.sentinel

import kotlin.io.encoding.Base64
import kotlin.io.encoding.ExperimentalEncodingApi
import kotlin.math.sqrt
import org.offark.app.tools.algo.Vec3
import kotlinx.coroutines.sync.withLock
import org.offark.app.messages.LxCrypto
import org.offark.app.messages.hexToBytes
import org.offark.app.messages.toHex

/**
 * Sentinel mode (F45): an old phone watches (noise, knocks) and tells a "guard" phone over the local
 * Wi-Fi or hotspot. This file is the platform-free part: the detectors, the pairing code and the
 * signed channel. docs/BACKLOG.md F45.
 */

/**
 * How easily a trigger fires: dB over the background noise, m/s² of shaking, share of the picture, µT of change in
 * the magnetic field (door) and lux over twice the dark background (light).
 */
enum class Sensitivity(val key: String, val noiseDb: Double, val knock: Double, val motion: Double, val doorUt: Double, val lightLux: Double) {
    LOW("low", 22.0, 1.5, 0.10, 25.0, 20.0),
    MEDIUM("medium", 15.0, 0.6, 0.04, 12.0, 5.0),
    HIGH("high", 10.0, 0.25, 0.015, 6.0, 2.0);

    companion object { fun of(key: String?) = entries.firstOrNull { it.key == key } ?: MEDIUM }
}

/**
 * Noise above the background. Fed one level (dBFS) every ~100 ms. The background follows quiet
 * moments quickly and loud ones very slowly, so a new steady noise (rain, a generator) stops firing
 * after a few minutes while a door or voices fire at once. Two loud windows in a row (~200 ms) are
 * needed, so a single click does not.
 */
class NoiseDetector(var sensitivity: Sensitivity = Sensitivity.MEDIUM) {
    var background: Double? = null
        private set
    private var windows = 0
    private var loud = 0
    private var quietUntil = 0L

    /** dB over the background when it fires, else null. */
    fun feed(levelDb: Double, nowMs: Long): Double? {
        windows++
        val bg = background ?: levelDb.also { background = it }
        val over = levelDb - bg
        if (over < sensitivity.noiseDb || levelDb < FLOOR_DB) {
            background = bg + (if (levelDb < bg) 0.2 else 0.02) * (levelDb - bg)
            loud = 0
            return null
        }
        background = bg + 0.003 * (levelDb - bg)
        loud++
        // A sustained noise needs 2 windows in a row; a sharp one (a clap, a slammed door, glass) lasts less
        // than a window, is diluted in its average and fires alone when it stands well above the threshold.
        val sharp = over >= sensitivity.noiseDb + IMPULSE_EXTRA_DB
        if (windows < WARMUP_WINDOWS || (loud < 2 && !sharp) || nowMs < quietUntil) return null
        quietUntil = nowMs + COOLDOWN_MS
        return over
    }

    companion object {
        /** Below this nothing counts (the microphone's own hiss in a silent room). */
        const val FLOOR_DB = -70.0
        const val WARMUP_WINDOWS = 30
        const val COOLDOWN_MS = 5_000L
        /** dB over the threshold for one window alone to count. */
        const val IMPULSE_EXTRA_DB = 10.0
    }
}

/**
 * Movement in front of the camera: tiny greyscale frames ([MotionDetector.W] x [MotionDetector.H], a byte a
 * pixel, ~2 a second) against a background that follows slow changes (daylight, a lamp warming up). A light
 * switched on moves every pixel alike and is taken out (the mean change); a person moves a patch. Fires when
 * more than [Sensitivity.motion] of the picture changed in 2 frames in a row. Nothing is kept but the background.
 */
class MotionDetector(var sensitivity: Sensitivity = Sensitivity.MEDIUM) {
    /** Cells watched (ZONE_COLS x ZONE_ROWS over the picture, row by row); empty = the whole picture. */
    var zone: Set<Int> = emptySet()
    private var bg: FloatArray? = null
    private var frames = 0
    private var moving = 0
    private var quietUntil = 0L
    /** Share of the picture that changed in the last frame (0..1), for the live meter. */
    var last = 0.0
        private set

    /** The changed share when it fires, else null. */
    fun feed(px: ByteArray, nowMs: Long): Double? {
        val n = px.size
        val b = bg?.takeIf { it.size == n }
        if (b == null) { bg = FloatArray(n) { (px[it].toInt() and 0xFF).toFloat() }; frames = 1; last = 0.0; return null }
        frames++
        var mean = 0.0
        for (i in 0 until n) mean += (px[i].toInt() and 0xFF) - b[i]
        mean /= n
        var changed = 0
        var counted = 0
        val z = zone.takeIf { it.isNotEmpty() && n == W * H }
        for (i in 0 until n) {
            if (z != null && cellOf(i) !in z) continue
            counted++
            val d = (px[i].toInt() and 0xFF) - b[i] - mean
            if (d > PIXEL_DIFF || d < -PIXEL_DIFF) changed++
        }
        val share = if (counted == 0) 0.0 else changed.toDouble() / counted
        last = share
        val moved = share >= sensitivity.motion
        // Still: the background catches up quickly (light drifting); moving: slowly (a person standing still is
        // absorbed after a while, not at once)
        val a = if (moved) 0.03f else 0.2f
        for (i in 0 until n) b[i] += a * ((px[i].toInt() and 0xFF) - b[i])
        if (!moved) { moving = 0; return null }
        moving++
        if (frames < WARMUP_FRAMES || moving < 2 || nowMs < quietUntil) return null
        quietUntil = nowMs + COOLDOWN_MS
        return share
    }

    companion object {
        const val W = 64
        const val H = 48
        /** Grey levels (0..255) a pixel must change by, beyond the picture's mean change. */
        const val PIXEL_DIFF = 25f
        const val WARMUP_FRAMES = 6
        const val COOLDOWN_MS = 5_000L
        const val ZONE_COLS = 4
        const val ZONE_ROWS = 3

        /** The zone cell of pixel [i] of a W x H picture. */
        fun cellOf(i: Int): Int = ((i / W) * ZONE_ROWS / H) * ZONE_COLS + (i % W) * ZONE_COLS / W

        fun zoneCode(z: Set<Int>): String = z.sorted().joinToString(",")
        fun parseZone(s: String?): Set<Int> =
            s.orEmpty().split(',').mapNotNull { it.trim().toIntOrNull() }.filter { it in 0 until ZONE_COLS * ZONE_ROWS }.toSet()
    }
}

/**
 * Knocks and shaking: the phone stuck to a door, window or table. Fed raw accelerometer samples
 * (m/s², ~50 a second); gravity is followed slowly and what is left is the jolt.
 */
class KnockDetector(var sensitivity: Sensitivity = Sensitivity.MEDIUM) {
    private var g: DoubleArray? = null
    private var samples = 0
    private var quietUntil = 0L
    /** The last jolt, m/s², for the live meter. */
    var last = 0.0
        private set

    fun feed(x: Double, y: Double, z: Double, nowMs: Long): Double? {
        val p = g ?: doubleArrayOf(x, y, z).also { g = it }
        val dx = x - p[0]; val dy = y - p[1]; val dz = z - p[2]
        val jolt = sqrt(dx * dx + dy * dy + dz * dz)
        p[0] += 0.1 * dx; p[1] += 0.1 * dy; p[2] += 0.1 * dz
        samples++
        last = jolt
        if (samples < WARMUP_SAMPLES || jolt < sensitivity.knock || nowMs < quietUntil) return null
        quietUntil = nowMs + COOLDOWN_MS
        return jolt
    }

    companion object {
        const val WARMUP_SAMPLES = 25
        const val COOLDOWN_MS = 3_000L
    }
}

/**
 * Door opened (F45): the magnetometer, with a magnet on the door next to the phone on the frame, or the phone itself
 * stuck to the door (turning it changes the Earth's field it sees by ~25 µT per 30°). Fed raw field vectors (µT,
 * ~50 a second). The field is learnt when armed; a change over the threshold fires once, and again only after it
 * has gone back near the learnt field ("closed"). Left open for a minute, the open field becomes the new normal,
 * so closing it later fires too.
 */
class DoorDetector(var sensitivity: Sensitivity = Sensitivity.MEDIUM) {
    private val learn = ArrayList<Vec3>()
    private var base: Vec3? = null
    private var smooth: Vec3? = null
    private var openSince = 0L
    private var quietUntil = 0L
    /** The last change from the learnt field, µT, for the live meter (0 while learning). */
    var last = 0.0
        private set
    val learning: Boolean get() = base == null

    fun feed(v: Vec3, nowMs: Long): Double? {
        val sm = smooth?.let { Vec3(it.x * 0.7 + v.x * 0.3, it.y * 0.7 + v.y * 0.3, it.z * 0.7 + v.z * 0.3) } ?: v
        smooth = sm
        val b = base
        if (b == null) {
            learn += sm
            if (learn.size >= WARMUP_SAMPLES) base = Vec3(learn.sumOf { it.x } / learn.size, learn.sumOf { it.y } / learn.size, learn.sumOf { it.z } / learn.size)
            return null
        }
        val dx = sm.x - b.x; val dy = sm.y - b.y; val dz = sm.z - b.z
        val d = sqrt(dx * dx + dy * dy + dz * dz)
        last = d
        val th = sensitivity.doorUt
        if (openSince != 0L) {
            if (d < th * 0.5) openSince = 0L
            else if (nowMs - openSince > REBASE_MS) { base = sm; openSince = 0L; last = 0.0 }
            return null
        }
        // Slow drift (temperature), only well below the threshold
        if (d < th * 0.3) base = Vec3(b.x + dx * FOLLOW, b.y + dy * FOLLOW, b.z + dz * FOLLOW)
        if (d < th) return null
        openSince = nowMs
        if (nowMs < quietUntil) return null
        quietUntil = nowMs + COOLDOWN_MS
        return d
    }

    /** Learns the field again from the next readings (on arming: the phone has just been put in place). */
    fun relearn() { learn.clear(); base = null; smooth = null; openSince = 0L; last = 0.0 }

    companion object {
        const val WARMUP_SAMPLES = 50
        const val COOLDOWN_MS = 3_000L
        const val REBASE_MS = 60_000L
        const val FOLLOW = 0.002
    }
}

/**
 * Light that appears in the dark (F45): someone's torch, a door to a lit room, a car's lights. Fed the light sensor
 * (lux; it reports when the value changes). The dark background is learnt when armed and follows a darker room
 * quickly and a brighter one very slowly; light over twice the background plus the sensitivity's lux fires, once
 * until it is dark again (lit for a minute, that light becomes the background).
 */
class LightDetector(var sensitivity: Sensitivity = Sensitivity.MEDIUM) {
    private var background: Double? = null
    private var startedAt = 0L
    private var lastAt = 0L
    private var quietUntil = 0L
    private var litSince = 0L
    /** The last reading, lux, for the live meter. */
    var last: Double? = null
        private set
    val backgroundLux: Double? get() = background

    fun feed(lux: Double, nowMs: Long): Double? {
        last = lux
        val b = background ?: lux.also { background = it; startedAt = nowMs; lastAt = nowMs }
        val dt = (nowMs - lastAt).coerceIn(0L, 60_000L) / 1000.0
        lastAt = nowMs
        val limit = b * 2 + sensitivity.lightLux
        if (lux < limit) {
            litSince = 0L
            // Darker: follow at once; brighter (dawn, a screen far away): slowly, over minutes
            background = if (lux < b) lux else b + (lux - b) * minOf(1.0, dt / RISE_S)
            return null
        }
        // Still lit from the last alarm: once is enough; lit for a minute, it is the new normal
        if (litSince != 0L) {
            if (nowMs - litSince > REBASE_MS) { background = lux; litSince = 0L }
            return null
        }
        if (nowMs - startedAt < WARMUP_MS || nowMs < quietUntil) return null
        litSince = nowMs
        quietUntil = nowMs + COOLDOWN_MS
        return lux
    }

    /**
     * Learns the dark again from now (on arming). The sensor only reports changes: in a steady dark room nothing new may
     * come for hours, so the last reading is the background at once; otherwise the first new one (the intruder's
     * torch) would be learnt as "dark".
     */
    fun relearn(nowMs: Long) {
        litSince = 0L
        val l = last
        if (l == null) { background = null; return }
        background = l; startedAt = nowMs; lastAt = nowMs
    }

    companion object {
        const val WARMUP_MS = 2_000L
        const val COOLDOWN_MS = 10_000L
        /** Seconds for the background to catch up with a slowly brighter room. */
        const val RISE_S = 300.0
        const val REBASE_MS = 60_000L
    }
}

/**
 * Scheduled arming (F64): every day the sentinel arms itself at [fromMin] and disarms at [toMin] (minutes after
 * local midnight). A window may cross midnight (23:00–07:00). Only the edges act: arming or disarming by hand
 * inside the window is respected until the next edge.
 */
class ArmSchedule(val on: Boolean, val fromMin: Int, val toMin: Int) {
    /** [minute] (0..1439) is inside the window. Equal ends: no window. */
    fun inside(minute: Int): Boolean = when {
        fromMin == toMin -> false
        fromMin < toMin -> minute in fromMin until toMin
        else -> minute >= fromMin || minute < toMin
    }

    /** What to do now, given whether the last check was [wasInside] (null: first check, nothing to do). */
    fun edge(wasInside: Boolean?, minute: Int): Edge? {
        if (!on || wasInside == null) return null
        val now = inside(minute)
        return when {
            now && !wasInside -> Edge.ARM
            !now && wasInside -> Edge.DISARM
            else -> null
        }
    }

    enum class Edge { ARM, DISARM }

    fun code(): String = "${if (on) 1 else 0}:$fromMin:$toMin"

    companion object {
        val DEFAULT = ArmSchedule(false, 23 * 60, 7 * 60)

        fun parse(s: String?): ArmSchedule {
            val p = s?.split(':')?.mapNotNull { it.toIntOrNull() } ?: return DEFAULT
            if (p.size != 3 || p[1] !in 0 until 1440 || p[2] !in 0 until 1440) return DEFAULT
            return ArmSchedule(p[0] == 1, p[1], p[2])
        }

        /** Minutes after local midnight of [millis], given the time zone's offset from UTC. */
        fun minuteOfDay(millis: Long, offsetMillis: Long): Int = (((millis + offsetMillis) / 60_000L) % 1440L).let { if (it < 0) it + 1440 else it }.toInt()

        /** "23:00". */
        fun hhmm(minute: Int): String = "${(minute / 60).toString().padStart(2, '0')}:${(minute % 60).toString().padStart(2, '0')}"
    }
}

/** What the guard's QR carries: the shared key and where the guard listens. */
class Pairing(val key: ByteArray, val hosts: List<String>, val port: Int) {
    fun code(): String = PREFIX + key.toHex() + ":" + hosts.joinToString(",") + ":" + port

    companion object {
        const val PREFIX = "offark-centinela:1:"

        /** The guard's code (from its QR or typed), or null if it is not one or names a non-LAN address. */
        fun parse(text: String): Pairing? {
            val t = text.trim()
            if (!t.startsWith(PREFIX, ignoreCase = true) || t.length > 300) return null
            val parts = t.substring(PREFIX.length).split(':')
            if (parts.size != 3) return null
            val key = hexToBytes(parts[0])?.takeIf { it.size == 16 } ?: return null
            val hosts = parts[1].split(',').filter { it.isNotBlank() }.takeIf { it.isNotEmpty() && it.size <= 4 } ?: return null
            if (!hosts.all { isAllowedHost(it) }) return null
            val port = parts[2].toIntOrNull()?.takeIf { it in 1024..65535 } ?: return null
            return Pairing(key, hosts, port)
        }

        /**
         * Where the sentinel may connect: a private LAN address, or this same phone (127.0.0.1: the USB test
         * bridge, `adb reverse`; nothing outside the phone can be reached that way).
         */
        fun isAllowedHost(s: String): Boolean = s == "127.0.0.1" || isPrivateIpv4(s)

        /** Dotted IPv4 in 10/8, 172.16/12 or 192.168/16: the only places the sentinel may connect to. */
        fun isPrivateIpv4(s: String): Boolean {
            val p = s.split('.')
            if (p.size != 4) return false
            val n = p.map { part -> part.takeIf { it.isNotEmpty() && it.length <= 3 && it.all(Char::isDigit) && (it.length == 1 || it[0] != '0') }?.toInt() ?: return false }
            if (n.any { it > 255 }) return false
            return n[0] == 10 || (n[0] == 172 && n[1] in 16..31) || (n[0] == 192 && n[1] == 168)
        }
    }
}

/** One message on the link: a sequence number, a type and a short text. */
class Frame(val seq: Long, val type: String, val body: String)

/**
 * The signed channel over one connection. Each side sends a random nonce first (plain line "N <hex>");
 * every later line is "<seq> <type> <body base64> <mac>", the mac being HMAC-SHA256 (first 16 bytes)
 * with the paired key over both nonces, the sender's role, the sequence and the content. A neighbour
 * without the key can neither fake an alarm nor disarm; an old recording does not play back (new nonces,
 * rising sequence). Not encrypted: what travels ("ruido 14:32") is not secret, only who may say it.
 */
@OptIn(ExperimentalEncodingApi::class)
class SignedChannel(private val key: ByteArray, private val role: Char, nonce: ByteArray = LxCrypto.randomBytes(16)) {
    private val mine = nonce.toHex()
    private var theirs: String? = null
    private var sent = 0L
    private var received = 0L
    val ready: Boolean get() = theirs != null

    fun hello(): String = "N $mine"

    private val sending = kotlinx.coroutines.sync.Mutex()

    /**
     * Seals and writes in one go, one at a time: frames leave in sequence order (a later one overtaking an
     * earlier one would make the other side drop the earlier as old: an "ARM" lost behind a "PING").
     */
    suspend fun sendOn(link: LineLink, type: String, body: String = ""): Boolean =
        sending.withLock { link.send(seal(type, body)) }

    /** Takes the other side's "N" line. False if it is not one. */
    fun takeHello(line: String): Boolean {
        val n = line.trim().removePrefix("N ").takeIf { line.startsWith("N ") && it.length == 32 && hexToBytes(it) != null } ?: return false
        theirs = n
        return true
    }

    fun seal(type: String, body: String = ""): String {
        check(ready)
        sent++
        val b = Base64.UrlSafe.encode(body.encodeToByteArray())
        return "$sent $type $b ${mac(role, sent, type, b)}"
    }

    /** The frame if the line is well signed by the other side and newer than the last one; else null. */
    fun open(line: String): Frame? {
        if (!ready) return null
        val p = line.trim().split(' ')
        if (p.size != 4) return null
        val seq = p[0].toLongOrNull() ?: return null
        if (seq <= received) return null
        val other = if (role == 'g') 's' else 'g'
        if (!sameText(mac(other, seq, p[1], p[2]), p[3])) return null
        val body = runCatching { Base64.UrlSafe.decode(p[2]).decodeToString() }.getOrNull() ?: return null
        received = seq
        return Frame(seq, p[1], body)
    }

    private fun mac(from: Char, seq: Long, type: String, b64: String): String {
        val (g, s) = if (role == 'g') mine to theirs!! else theirs!! to mine
        return LxCrypto.hmacSha256(key, "$g|$s|$from|$seq|$type|$b64".encodeToByteArray()).copyOf(16).toHex()
    }

    private fun sameText(a: String, b: String): Boolean {
        if (a.length != b.length) return false
        var d = 0
        for (i in a.indices) d = d or (a[i].code xor b[i].code)
        return d == 0
    }
}

/** How good the guard's link to its sentinel is: no signal, weak (beats or pings going missing, slow answers) or good. */
enum class Coverage {
    GOOD, WEAK, NONE;

    companion object {
        /** Two beats missing. */
        const val WEAK_MS = 12_000L
        /** Over Wi-Fi a ping comes back in a few ms; hundreds mean the edge of coverage. */
        const val SLOW_RTT_MS = 400L

        fun of(p: SentinelGuard.Peer, now: Long): Coverage = when {
            !p.connected || now - p.lastHeard > SentinelGuard.SILENCE_MS -> NONE
            now - p.lastHeard > WEAK_MS -> WEAK
            p.lastPong > 0 && now - p.lastPong > WEAK_MS -> WEAK
            (p.rtt ?: 0) > SLOW_RTT_MS -> WEAK
            else -> GOOD
        }
    }
}

/**
 * The standard Wi-Fi QR ("WIFI:T:WPA;S:<name>;P:<password>;;") that a phone's own camera reads to join a
 * network. Backslash, ';', ',', ':' and '"' are escaped. No password: an open network.
 */
fun wifiQr(ssid: String, password: String?): String {
    fun esc(v: String) = buildString { v.forEach { c -> if (c in "\\;,:\"") append('\\'); append(c) } }
    return if (password.isNullOrEmpty()) "WIFI:T:nopass;S:${esc(ssid)};;" else "WIFI:T:WPA;S:${esc(ssid)};P:${esc(password)};;"
}

/** Mensajes addresses exchanged over the Wi-Fi link, for alarms by the mesh (hex, as Mensajes keeps them). */
object MeshAddress {
    /** Guard -> sentinel: "address:publicKey" (16 + 64 bytes). */
    val FULL = Regex("[0-9a-f]{32}:[0-9a-f]{128}")
    /** Sentinel -> guard: its address. */
    val ADDRESS = Regex("[0-9a-f]{32}")
}
