package org.offark.app.tools.algo

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * F75: APRS heard through a walkie-talkie (receive only: sending on amateur bands needs a licence).
 *
 * Radio amateurs send positions, messages and status as AX.25 packets in 1200-baud AFSK (Bell 202: 1200 Hz mark,
 * 2200 Hz space) on a fixed frequency (144.800 MHz in Europe, 144.390 in North America). With the phone next to a
 * walkie's speaker, this reads them from the same 16 kHz microphone sound as the other sound messages.
 *
 * Audio → four demodulators (walkies and cheap speakers tilt the two tones differently: plain, space +3 dB, space
 * -3 dB, and one that levels each tone by itself) → bit clock → NRZI → HDLC (flags, bit stuffing, CRC-16/X.25) →
 * AX.25 (callsigns, path) → APRS (position plain, compressed or Mic-E; message; status). A frame with a wrong CRC
 * is tried again with one bit (or one NRZI level, two bits) changed, as hardware modems do; only a frame whose
 * callsigns then look right is kept. Otherwise it is dropped.
 */
object Aprs {
    const val RATE = 16_000
    private const val BAUD = 1200.0
    private const val MAX_RAW = 2_800
    private const val AGC_DECAY = 0.997

    /** One packet as heard. [lat]/[lon] when it carries a position; [text] the comment, message or status. */
    data class Packet(
        val source: String,
        val dest: String,
        val path: List<String>,
        val kind: Kind,
        val lat: Double? = null,
        val lon: Double? = null,
        val text: String = "",
        val to: String? = null,
    )

    enum class Kind { POSITION, MESSAGE, STATUS, OTHER }

    /** Reads packets from sound in pieces of any size (mono, [RATE]). */
    class Receiver {
        private val demods = listOf(Demod(1.0), Demod(2.0), Demod(0.5), Demod(1.0, agc = true))
        private val recent = ArrayDeque<Pair<String, Long>>()
        private var clock = 0L

        fun feed(samples: ShortArray): List<Packet> {
            val out = ArrayList<Packet>()
            for (d in demods) for (frame in d.feed(samples)) {
                val key = frame.joinToString(",")
                // The same frame from two demodulators, or repeated by a digipeater a moment later, is shown once
                if (recent.any { it.first == key }) continue
                recent.addLast(key to clock); if (recent.size > 32) recent.removeFirst()
                parse(frame)?.let { out += it }
            }
            clock += samples.size
            return out
        }
    }

    // ------------------------------------------------------------------ audio to frames

    private class Demod(private val spaceGain: Double, private val agc: Boolean = false) {
        private val n = (RATE / BAUD).toInt() // 13 samples: about one bit
        // Each sample times both tones (I and Q), kept for one bit; their running sums are the correlations
        private val mi = DoubleArray(n); private val mq = DoubleArray(n)
        private val si = DoubleArray(n); private val sq = DoubleArray(n)
        private var smi = 0.0; private var smq = 0.0; private var ssi = 0.0; private var ssq = 0.0
        private var pos = 0
        private var t = 0L
        private var lastD = 0.0
        private var phase = 0.0
        private var lastLevel = false
        private var peakM = 0.0
        private var peakS = 0.0
        private val hdlc = Hdlc()

        fun feed(samples: ShortArray): List<ByteArray> {
            val frames = ArrayList<ByteArray>()
            for (s in samples) {
                val v = s / 32768.0
                val tt = (t % RATE).toDouble() / RATE // whole seconds hold whole cycles of both tones
                t++
                val a = v * cos(2 * PI * 1200 * tt); val b = v * sin(2 * PI * 1200 * tt)
                val c = v * cos(2 * PI * 2200 * tt); val e = v * sin(2 * PI * 2200 * tt)
                smi += a - mi[pos]; smq += b - mq[pos]; ssi += c - si[pos]; ssq += e - sq[pos]
                mi[pos] = a; mq[pos] = b; si[pos] = c; sq[pos] = e
                pos = (pos + 1) % n
                if (pos == 0 && t % (RATE * 4L) < n) { // now and then, sum afresh (no drift from rounding)
                    smi = mi.sum(); smq = mq.sum(); ssi = si.sum(); ssq = sq.sum()
                }
                val em = smi * smi + smq * smq
                val es = (ssi * ssi + ssq * ssq) * spaceGain
                val d = if (agc) {
                    // Each tone against its own recent peak: a speaker 12 dB weaker on one tone still splits evenly
                    val am = sqrt(em); val asp = sqrt(ssi * ssi + ssq * ssq)
                    peakM = if (am > peakM) peakM + (am - peakM) * 0.5 else peakM * AGC_DECAY
                    peakS = if (asp > peakS) peakS + (asp - peakS) * 0.5 else peakS * AGC_DECAY
                    am / (peakM + 1e-9) - asp / (peakS + 1e-9)
                } else (em - es) / (em + es + 1e-12)
                // Bit clock: a transition should fall half-way between two samplings
                if ((d > 0) != (lastD > 0)) phase -= (phase - 0.5) * 0.3
                lastD = d
                phase += BAUD / RATE
                if (phase >= 1.0) {
                    phase -= 1.0
                    val level = d > 0
                    val bit = level == lastLevel // NRZI: no change = 1
                    lastLevel = level
                    hdlc.bit(bit)?.let { frames += it }
                }
            }
            return frames
        }
    }

    /** HDLC: flags, bit stuffing, CRC. Returns a whole AX.25 frame (CRC removed) when one ends well. */
    private class Hdlc {
        private var shift = 0
        // The bits as they came (stuffed), so a bad frame can be retried with a bit changed
        private val raw = ArrayList<Boolean>(MAX_RAW)
        private var inFrame = false

        fun bit(b: Boolean): ByteArray? {
            shift = (shift shr 1) or (if (b) 0x80 else 0)
            if (shift == 0x7E) { // flag: the frame before it, if any, ends here
                val done = if (inFrame) finish() else null
                raw.clear(); inFrame = true
                return done
            }
            if (shift and 0xFE == 0xFE) { inFrame = false; raw.clear(); return null } // 7 ones: abort
            if (!inFrame) return null
            raw += b
            if (raw.size > MAX_RAW) { inFrame = false; raw.clear() }
            return null
        }

        private fun finish(): ByteArray? {
            val n = raw.size - 7 // the flag's first seven bits went in before it was recognised
            if (n < 18 * 8) return null
            val r = BooleanArray(n) { raw[it] }
            decode(r)?.let { return it }
            // One wrong bit spoils the whole frame: try each bit, and each pair (one NRZI level read wrong)
            for (i in 0 until n) {
                r[i] = !r[i]
                decode(r)?.takeIf { addressesLookRight(it) }?.let { return it }
                if (i + 1 < n) {
                    r[i + 1] = !r[i + 1]
                    decode(r)?.takeIf { addressesLookRight(it) }?.let { return it }
                    r[i + 1] = !r[i + 1]
                }
                r[i] = !r[i]
            }
            return null
        }

        /** Unstuffs, packs (least significant bit first) and checks the CRC. */
        private fun decode(r: BooleanArray): ByteArray? {
            val bits = BooleanArray(r.size)
            var m = 0
            var ones = 0
            for (b in r) {
                if (b) { ones++; if (ones > 5) return null } else {
                    if (ones == 5) { ones = 0; continue } // a stuffed 0
                    ones = 0
                }
                bits[m++] = b
            }
            if (m < 18 * 8 || m % 8 != 0) return null
            val bytes = ByteArray(m / 8) { i ->
                var v = 0
                for (k in 0 until 8) if (bits[i * 8 + k]) v = v or (1 shl k)
                v.toByte()
            }
            val body = bytes.copyOf(bytes.size - 2)
            val fcs = (bytes[bytes.size - 2].toInt() and 0xff) or ((bytes[bytes.size - 1].toInt() and 0xff) shl 8)
            return if (crcX25(body) == fcs) body else null
        }
    }

    /** Callsigns of capital letters and digits, padded with spaces: a repaired frame must look like a real one. */
    internal fun addressesLookRight(f: ByteArray): Boolean {
        var i = 0
        while (i + 7 <= f.size) {
            var pad = false
            for (k in 0 until 6) {
                val c = ((f[i + k].toInt() and 0xff) shr 1).toChar()
                if (c == ' ') pad = true
                else if (pad || !(c in 'A'..'Z' || c in '0'..'9')) return false
            }
            if (((f[i].toInt() and 0xff) shr 1) == ' '.code) return false // no empty callsign
            if (f[i + 6].toInt() and 1 == 1) return i >= 7 && i + 9 <= f.size && f[i + 7].toInt() and 0xff == 0x03
            i += 7
        }
        return false
    }

    /** CRC-16/X.25 (the AX.25 frame check). */
    fun crcX25(data: ByteArray): Int {
        var crc = 0xFFFF
        for (b in data) {
            crc = crc xor (b.toInt() and 0xff)
            repeat(8) { crc = if (crc and 1 != 0) (crc ushr 1) xor 0x8408 else crc ushr 1 }
        }
        return crc.inv() and 0xFFFF
    }

    // ------------------------------------------------------------------ AX.25 and APRS

    /** An AX.25 UI frame to an APRS packet; null if it is not one. */
    fun parse(frame: ByteArray): Packet? {
        val calls = ArrayList<String>()
        var i = 0
        while (true) {
            if (i + 7 > frame.size) return null
            calls += call(frame, i)
            val last = frame[i + 6].toInt() and 1 == 1
            i += 7
            if (last) break
            if (calls.size > 10) return null
        }
        if (calls.size < 2 || i + 2 > frame.size) return null
        if (frame[i].toInt() and 0xff != 0x03 || frame[i + 1].toInt() and 0xff != 0xF0) return null // UI, no layer 3
        val info = frame.copyOfRange(i + 2, frame.size).decodeToString().trimEnd('\r', '\n')
        val dest = calls[0]
        val src = calls[1]
        val path = calls.drop(2)
        return aprs(src, dest, path, info, frame.copyOfRange(0, 7))
    }

    private fun call(b: ByteArray, at: Int): String {
        val sb = StringBuilder()
        for (k in 0 until 6) {
            val c = (b[at + k].toInt() and 0xff) shr 1
            if (c != ' '.code) sb.append(c.toChar())
        }
        val ssid = (b[at + 6].toInt() shr 1) and 0x0f
        return if (ssid == 0) sb.toString() else "$sb-$ssid"
    }

    internal fun aprs(src: String, dest: String, path: List<String>, info: String, destRaw: ByteArray? = null): Packet {
        if (info.isEmpty()) return Packet(src, dest, path, Kind.OTHER)
        val other = Packet(src, dest, path, Kind.OTHER, text = info)
        return when (info[0]) {
            '!', '=' -> position(src, dest, path, info.substring(1)) ?: other
            '/', '@' -> if (info.length > 8) position(src, dest, path, info.substring(8)) ?: other else other
            '`', '\'' -> destRaw?.let { micE(src, dest, path, it, info) } ?: other
            ':' -> if (info.length >= 11 && info[10] == ':') {
                val text = info.substring(11).substringBefore('{')
                Packet(src, dest, path, Kind.MESSAGE, text = text, to = info.substring(1, 10).trim())
            } else other
            '>' -> Packet(src, dest, path, Kind.STATUS, text = info.substring(1))
            else -> other
        }
    }

    /** Plain («4903.50N/07201.75W-…») or compressed position; the rest is the comment. */
    private fun position(src: String, dest: String, path: List<String>, s: String): Packet? {
        if (s.length >= 19 && s[7] in "NSns" && s[17] in "EWew") {
            val lat = dm(s.substring(0, 2), s.substring(2, 7)) ?: return null
            val lon = dm(s.substring(9, 12), s.substring(12, 17)) ?: return null
            val la = if (s[7] in "Ss") -lat else lat
            val lo = if (s[17] in "Ww") -lon else lon
            if (abs(la) > 90 || abs(lo) > 180) return null
            return Packet(src, dest, path, Kind.POSITION, la, lo, s.substring(minOf(19, s.length)).trim())
        }
        // Compressed: table, 4+4 base-91 characters, symbol, course/speed, type
        if (s.length >= 13 && (s[0] == '/' || s[0] == '\\' || s[0] in 'A'..'Z' || s[0] in 'a'..'j')) {
            val y = b91(s.substring(1, 5)) ?: return null
            val x = b91(s.substring(5, 9)) ?: return null
            val la = 90 - y / 380926.0
            val lo = -180 + x / 190463.0
            if (abs(la) > 90 || abs(lo) > 180) return null
            return Packet(src, dest, path, Kind.POSITION, la, lo, s.substring(13).trim())
        }
        return null
    }

    private fun dm(deg: String, min: String): Double? {
        val d = deg.toIntOrNull() ?: return null
        val m = min.replace(' ', '0').toDoubleOrNull() ?: return null // spaces = position ambiguity
        if (m >= 60) return null
        return d + m / 60
    }

    private fun b91(s: String): Double? {
        var v = 0.0
        for (c in s) {
            val k = c.code - 33
            if (k !in 0..90) return null
            v = v * 91 + k
        }
        return v
    }

    /**
     * Mic-E (Kenwood and Yaesu radios): latitude in the destination callsign, longitude in the first bytes of the
     * information field.
     */
    private fun micE(src: String, dest: String, path: List<String>, destRaw: ByteArray, info: String): Packet? {
        if (info.length < 9) return null
        val d = CharArray(6) { ((destRaw[it].toInt() and 0xff) shr 1).toChar() }
        fun digit(c: Char): Int? = when (c) {
            in '0'..'9' -> c - '0'
            in 'A'..'J' -> c - 'A'
            in 'P'..'Y' -> c - 'P'
            'K', 'L', 'Z' -> 0 // position ambiguity
            else -> null
        }
        val dg = IntArray(6) { digit(d[it]) ?: return null }
        val north = d[3] in 'P'..'Z'
        val plus100 = d[4] in 'P'..'Z'
        val west = d[5] in 'P'..'Z'
        val lat = (dg[0] * 10 + dg[1]) + (dg[2] * 10 + dg[3] + (dg[4] * 10 + dg[5]) / 100.0) / 60.0
        var lonDeg = info[1].code - 28
        if (plus100) lonDeg += 100
        if (lonDeg in 180..189) lonDeg -= 80 else if (lonDeg in 190..199) lonDeg -= 190
        var lonMin = info[2].code - 28
        if (lonMin >= 60) lonMin -= 60
        val lonHun = info[3].code - 28
        val lon = lonDeg + (lonMin + lonHun / 100.0) / 60.0
        if (lat > 90 || lon > 180 || lonHun !in 0..99) return null
        val comment = info.substring(9).trimStart('>', ']', '`', '\'').trim()
        return Packet(src, dest, path, Kind.POSITION, if (north) lat else -lat, if (west) -lon else lon, comment)
    }
}
