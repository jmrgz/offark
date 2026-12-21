package org.offark.app.tools.algo

/**
 * F51: readings that cheap Bluetooth sensors broadcast in their advertisements, read without connecting or
 * pairing. Layouts from the makers' public specifications (20 dec 2026):
 * - BTHome v2 (bthome.io/format): service data 0xFCD2, little endian, objects in id order.
 * - pvvx custom firmware for Xiaomi LYWSD03MMC and similar (github.com/pvvx/ATC_MiThermometer): service data
 *   0x181A, 15 bytes, little endian. The older atc1441 layout (13 bytes, big endian) too.
 * - Govee H5072/H5075 (govee-ble parser): manufacturer 0xEC88, 6 bytes, temperature and humidity packed in
 *   3 bytes big endian with a sign bit (not two's complement); H5074/H5051 (7 or 9 bytes, little endian).
 * - Aranet4 with "Smart Home integration" on (Aranet4-Python): manufacturer 0x0702, 21-22 bytes.
 * - RuuviTag data format 5 (docs.ruuvi.com): manufacturer 0x0499, 24 bytes, big endian.
 * [service] and [manufacturer] hold the bytes after the 16-bit UUID or the company id, as Android gives them.
 */
object BleSensors {
    const val UUID_BTHOME = 0xFCD2
    const val UUID_ENV = 0x181A
    const val CO_GOVEE = 0xEC88
    const val CO_ARANET = 0x0702
    const val CO_RUUVI = 0x0499

    enum class Kind(val model: String) { BTHOME("BTHome"), PVVX("Xiaomi (pvvx)"), ATC("Xiaomi (ATC)"), GOVEE("Govee"), ARANET4("Aranet4"), RUUVI("RuuviTag") }

    data class Reading(
        val kind: Kind,
        val tempC: Double? = null,
        val humidity: Double? = null,
        val co2: Int? = null,
        val pressureHpa: Double? = null,
        val battery: Int? = null,
        val pm25: Int? = null,
        val pm10: Int? = null,
        val tvoc: Int? = null,
        /** BTHome with encryption: it is a sensor, but its values need its key. */
        val encrypted: Boolean = false,
    ) {
        val hasValues: Boolean get() = listOf(tempC, humidity, co2, pressureHpa, pm25, pm10, tvoc).any { it != null }
    }

    fun decode(service: Map<Int, ByteArray>, manufacturer: Map<Int, ByteArray>): Reading? {
        service[UUID_BTHOME]?.let { b -> bthome(b)?.let { return it } }
        service[UUID_ENV]?.let { b -> env(b)?.let { return it } }
        manufacturer[CO_ARANET]?.let { b -> aranet4(b)?.let { return it } }
        manufacturer[CO_RUUVI]?.let { b -> ruuvi(b)?.let { return it } }
        manufacturer[CO_GOVEE]?.let { b -> govee(b)?.let { return it } }
        return null
    }

    // ------------------------------------------------------------------ BTHome v2

    /** Data bytes after each object id; ids not listed stop the parsing (the spec says a reader must stop). */
    /** Bytes after each object id (bthome.io/format, checked 21 dec 2026). An unknown id ends the reading. */
    private val bthomeLen: Map<Int, Int> = buildMap {
        // measurements
        put(0x00, 1); put(0x01, 1); put(0x02, 2); put(0x03, 2); put(0x04, 3); put(0x05, 3); put(0x06, 2); put(0x07, 2)
        put(0x08, 2); put(0x09, 1); put(0x0A, 3); put(0x0B, 3); put(0x0C, 2); put(0x0D, 2); put(0x0E, 2)
        put(0x12, 2); put(0x13, 2); put(0x14, 2); put(0x2E, 1); put(0x2F, 1)
        put(0x3D, 2); put(0x3E, 4); put(0x3F, 2); put(0x40, 2); put(0x41, 2); put(0x42, 3); put(0x43, 2); put(0x44, 2)
        put(0x45, 2); put(0x46, 1); put(0x47, 2); put(0x48, 2); put(0x49, 2); put(0x4A, 2); put(0x4B, 3); put(0x4C, 4)
        put(0x4D, 4); put(0x4E, 4); put(0x4F, 4); put(0x50, 4); put(0x51, 2); put(0x52, 2); put(0x55, 4); put(0x56, 2)
        put(0x57, 1); put(0x58, 1); put(0x59, 1); put(0x5A, 2); put(0x5B, 4); put(0x5C, 4); put(0x5D, 2); put(0x5E, 2)
        put(0x5F, 2); put(0x60, 1); put(0x61, 2); put(0x62, 4); put(0x63, 4); put(0x64, 1); put(0x65, 1); put(0x66, 2); put(0x67, 1)
        // binary sensors: one byte each
        put(0x0F, 1); put(0x10, 1); put(0x11, 1)
        for (id in 0x15..0x2D) put(id, 1)
        // events: button (e.g. Shelly BLU), dimmer
        put(0x3A, 1); put(0x3C, 2)
        // device information
        put(0xF0, 2); put(0xF1, 4); put(0xF2, 3)
    }

    fun bthome(b: ByteArray): Reading? {
        if (b.isEmpty()) return null
        val info = b[0].toInt() and 0xFF
        if ((info shr 5) and 7 != 2) return null
        if (info and 1 == 1) return Reading(Kind.BTHOME, encrypted = true)
        var r = Reading(Kind.BTHOME)
        var i = 1
        while (i < b.size) {
            val id = b[i].toInt() and 0xFF
            val len = when (id) {
                0x53, 0x54 -> if (i + 1 < b.size) 1 + (b[i + 1].toInt() and 0xFF) else break
                // command: length of the arguments in the low 5 bits of the next byte, then the opcode and the arguments
                0x3B -> if (i + 1 < b.size) 2 + (b[i + 1].toInt() and 0x1F) else break
                else -> bthomeLen[id] ?: break
            }
            val at = i + 1
            if (at + len > b.size) break
            r = when (id) {
                0x01 -> r.copy(battery = u8(b, at))
                0x02 -> r.copy(tempC = s16le(b, at) * 0.01)
                0x45 -> r.copy(tempC = s16le(b, at) * 0.1)
                0x57 -> r.copy(tempC = b[at].toDouble())
                0x58 -> r.copy(tempC = b[at] * 0.35)
                0x03 -> r.copy(humidity = u16le(b, at) * 0.01)
                0x2E -> r.copy(humidity = u8(b, at).toDouble())
                0x04 -> r.copy(pressureHpa = u24le(b, at) * 0.01)
                0x12 -> r.copy(co2 = u16le(b, at))
                0x13 -> r.copy(tvoc = u16le(b, at))
                0x0D -> r.copy(pm25 = u16le(b, at))
                0x0E -> r.copy(pm10 = u16le(b, at))
                else -> r
            }
            i = at + len
        }
        return r.takeIf { it.hasValues || it.battery != null }
    }

    // ------------------------------------------------------------------ Xiaomi custom firmware (0x181A)

    fun env(b: ByteArray): Reading? = when (b.size) {
        // pvvx: MAC[6], temp s16 0.01, hum u16 0.01, mV u16, battery %, counter, flags (little endian)
        15 -> Reading(Kind.PVVX, tempC = s16le(b, 6) * 0.01, humidity = u16le(b, 8) * 0.01, battery = u8(b, 12))
        // atc1441: MAC[6], temp s16 0.1, hum %, battery %, mV u16, counter (big endian)
        13 -> Reading(Kind.ATC, tempC = s16be(b, 6) * 0.1, humidity = u8(b, 8).toDouble(), battery = u8(b, 9))
        else -> null
    }?.takeIf { plausible(it) }

    // ------------------------------------------------------------------ Govee

    fun govee(b: ByteArray): Reading? = when (b.size) {
        6 -> {
            val base = (u8(b, 1) shl 16) or (u8(b, 2) shl 8) or u8(b, 3)
            val v = base and 0x7FFFFF
            val t = (v / 1000) / 10.0
            Reading(Kind.GOVEE, tempC = if (base and 0x800000 != 0) -t else t, humidity = (v % 1000) / 10.0, battery = u8(b, 4) and 0x7F)
        }
        7, 9 -> Reading(Kind.GOVEE, tempC = s16le(b, 1) / 100.0, humidity = u16le(b, 3) / 100.0, battery = u8(b, 5))
        else -> null
    }?.takeIf { plausible(it) }

    // ------------------------------------------------------------------ Aranet4

    fun aranet4(b: ByteArray): Reading? {
        if (b.size !in 21..22) return null
        if ((u8(b, 0) shr 5) and 1 != 1) return null // Smart Home integration off: no readings in the advertisement
        val co2 = u16le(b, 8)
        val t = u16le(b, 10)
        val p = u16le(b, 12)
        return Reading(
            Kind.ARANET4,
            co2 = co2.takeIf { it and 0x8000 == 0 },
            tempC = t.takeIf { it and 0x4000 == 0 }?.let { it * 0.05 },
            pressureHpa = p.takeIf { it and 0x8000 == 0 }?.let { it * 0.1 },
            humidity = u8(b, 14).toDouble(),
            battery = u8(b, 15),
        ).takeIf { it.hasValues }
    }

    // ------------------------------------------------------------------ RuuviTag format 5

    fun ruuvi(b: ByteArray): Reading? {
        if (b.size < 24 || b[0].toInt() != 5) return null
        val t = s16be(b, 1)
        val h = u16be(b, 3)
        val p = u16be(b, 5)
        return Reading(
            Kind.RUUVI,
            tempC = if (t == -32768) null else t * 0.005,
            humidity = if (h == 0xFFFF) null else h * 0.0025,
            pressureHpa = if (p == 0xFFFF) null else (p + 50_000) / 100.0,
        ).takeIf { it.hasValues }
    }

    // ------------------------------------------------------------------ CO₂ levels

    enum class Co2Level { GOOD, VENTILATE, BAD, DANGER }

    /** Indoor air: under 1000 ppm fine, 1000-1400 ventilate soon, 1400-5000 ventilate now, above 5000 leave. */
    fun co2Level(ppm: Int): Co2Level = when {
        ppm < 1000 -> Co2Level.GOOD
        ppm < 1400 -> Co2Level.VENTILATE
        ppm < 5000 -> Co2Level.BAD
        else -> Co2Level.DANGER
    }

    private fun plausible(r: Reading): Boolean =
        (r.tempC == null || r.tempC in -60.0..100.0) && (r.humidity == null || r.humidity in 0.0..100.0)

    private fun u8(b: ByteArray, i: Int) = b[i].toInt() and 0xFF
    private fun u16le(b: ByteArray, i: Int) = u8(b, i) or (u8(b, i + 1) shl 8)
    private fun s16le(b: ByteArray, i: Int) = u16le(b, i).toShort().toInt()
    private fun u24le(b: ByteArray, i: Int) = u16le(b, i) or (u8(b, i + 2) shl 16)
    private fun u16be(b: ByteArray, i: Int) = (u8(b, i) shl 8) or u8(b, i + 1)
    private fun s16be(b: ByteArray, i: Int) = u16be(b, i).toShort().toInt()
}
