package org.offark.app.tools

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import org.offark.app.platform.KeyValueStore
import org.offark.app.platform.nowMillis
import org.offark.app.tools.algo.Pressure
import org.offark.app.tools.algo.PressureSample

/** A place used for the magnetic declination when there is no GPS fix (or a newer manual one). */
data class ManualPlace(val lat: Double, val lon: Double, val label: String, val timeMillis: Long)

data class MarkedPoint(val lat: Double, val lon: Double, val timeMillis: Long)

data class RunningTimer(val id: Long, val label: String, val endMillis: Long, val durationMs: Long)

data class LogEntry(val id: Long, val timeMillis: Long, val name: String, val intervalH: Double?)

/**
 * Small persisted state of the tools, in [KeyValueStore]. Times are wall-clock timestamps, so
 * timers and logs show the real elapsed time even if the app was killed meanwhile.
 * Nothing here is sensitive except the medication log; it never leaves the device. Positions (last
 * fix, return point, manual place) live encrypted in [SecureLocation].
 */
object ToolsData {
    private const val US = '\u001F' // field separator
    private const val RS = '\u001E' // record separator

    // --- last GPS fix (also used by the compass for the declination) --------------------------
    // Encrypted since maps M2b (it reveals where the user is): see SecureLocation.
    val lastFix: GeoFix? get() = SecureLocation.fix

    fun saveFix(fix: GeoFix) = SecureLocation.saveFix(fix)

    // --- manual place for the declination --------------------------------------------------------
    // Encrypted since maps M3 (it can be the user's home): see SecureLocation.
    val manualPlace: ManualPlace? get() = SecureLocation.place

    fun setManualPlace(lat: Double, lon: Double, label: String) = SecureLocation.savePlace(ManualPlace(lat, lon, label, nowMillis()))

    // --- compass preference ------------------------------------------------------------------------
    // True north by default (it is what maps use; owner feedback 18 Nov 2026); "0" = magnetic chosen.
    var trueNorth by mutableStateOf(KeyValueStore.get("tools.trueNorth") != "0")
        private set

    fun updateTrueNorth(v: Boolean) { trueNorth = v; KeyValueStore.put("tools.trueNorth", if (v) null else "0") }

    // --- marked point ("volver al punto") ----------------------------------------------------------
    // Encrypted since maps M3 (it can be the user's home): see SecureLocation.
    val marked: MarkedPoint? get() = SecureLocation.mark

    fun mark(lat: Double, lon: Double) = SecureLocation.saveMark(MarkedPoint(lat, lon, nowMillis()))

    fun clearMark() = SecureLocation.saveMark(null)

    // --- countdown timers --------------------------------------------------------------------------
    val timers = mutableStateListOf<RunningTimer>().apply {
        KeyValueStore.get("tools.timers")?.split(RS)?.forEach { r ->
            val f = r.split(US)
            runCatching { add(RunningTimer(f[0].toLong(), f[1], f[2].toLong(), f[3].toLong())) }
        }
    }

    private fun saveTimers() = KeyValueStore.put(
        "tools.timers",
        timers.joinToString("$RS") { listOf(it.id, it.label.replace(US, ' '), it.endMillis, it.durationMs).joinToString("$US") }.ifEmpty { null },
    )

    fun startTimer(label: String, minutes: Double) = startTimerMs(label, (minutes * 60_000).toLong())

    fun startTimerSeconds(label: String, seconds: Int) = startTimerMs(label, seconds * 1000L)

    private fun startTimerMs(label: String, ms: Long) {
        val now = nowMillis()
        timers += RunningTimer(now, label, now + ms, ms)
        saveTimers()
        org.offark.app.reminders.Reminders.sync()
    }

    fun removeTimer(id: Long) { timers.removeAll { it.id == id }; saveTimers(); org.offark.app.reminders.Reminders.sync() }

    // --- logs: tourniquet ("tq") and medication ("med") ------------------------------------------
    val tourniquets = loadLog("tools.tq")
    val medications = loadLog("tools.med")

    private fun loadLog(key: String) = mutableStateListOf<LogEntry>().apply {
        KeyValueStore.get(key)?.split(RS)?.forEach { r ->
            val f = r.split(US)
            runCatching { add(LogEntry(f[0].toLong(), f[1].toLong(), f[2], f.getOrNull(3)?.toDoubleOrNull())) }
        }
    }

    private fun saveLog(key: String, list: List<LogEntry>) = KeyValueStore.put(
        key,
        list.joinToString("$RS") { listOf(it.id, it.timeMillis, it.name.replace(US, ' ').replace(RS, ' '), it.intervalH ?: "").joinToString("$US") }
            .ifEmpty { null },
    )

    private var lastId = 0L
    private fun newId(): Long { val n = maxOf(nowMillis(), lastId + 1); lastId = n; return n }

    fun addTourniquet(note: String) {
        tourniquets.add(0, LogEntry(newId(), nowMillis(), note.trim(), null))
        saveLog("tools.tq", tourniquets)
    }

    fun removeTourniquet(id: Long) { tourniquets.removeAll { it.id == id }; saveLog("tools.tq", tourniquets) }

    fun addMedication(name: String, intervalH: Double?) {
        medications.add(0, LogEntry(newId(), nowMillis(), name.trim(), intervalH))
        saveLog("tools.med", medications)
        org.offark.app.reminders.Reminders.sync()
    }

    fun removeMedication(id: Long) { medications.removeAll { it.id == id }; saveLog("tools.med", medications); org.offark.app.reminders.Reminders.sync() }

    // --- barometer (F30): readings of the last 48 h and the sea-level pressure ------------------
    // Plain preferences: air pressure says nothing about the user (no position is stored with it).
    var pressureLog by mutableStateOf(Pressure.decode(KeyValueStore.get("tools.baro")))
        private set

    fun logPressure(sample: PressureSample) {
        val next = Pressure.append(pressureLog, sample)
        if (next != pressureLog) { pressureLog = next; KeyValueStore.put("tools.baro", Pressure.encode(next).ifEmpty { null }) }
    }

    fun clearPressureLog() { pressureLog = emptyList(); KeyValueStore.put("tools.baro", null) }

    /** F69: read the barometer every ~15 min with OffArk closed and warn of a quick fall (off by default). */
    var stormWatch by mutableStateOf(KeyValueStore.get("tools.storm") == "1")
        private set

    fun updateStormWatch(on: Boolean) {
        stormWatch = on
        KeyValueStore.put("tools.storm", if (on) "1" else null)
        StormWatchPlatform.schedule(on)
    }

    var qnh by mutableStateOf(KeyValueStore.get("tools.qnh")?.toDoubleOrNull() ?: Pressure.STANDARD_HPA)
        private set

    /** Altitude (m) of the place where the barometer was last calibrated: gives sea-level pressure for the forecast. */
    var baroAlt by mutableStateOf(KeyValueStore.get("tools.baroAlt")?.toDoubleOrNull())
        private set

    fun updateBaroAlt(v: Double?) {
        baroAlt = v
        KeyValueStore.put("tools.baroAlt", v?.toString())
    }

    fun updateQnh(v: Double) {
        qnh = v
        KeyValueStore.put("tools.qnh", if (v == Pressure.STANDARD_HPA) null else v.toString())
    }

    // --- pedometer (F31f) ---------------------------------------------------------------------------
    var stepLength by mutableStateOf(KeyValueStore.get("tools.stepLen")?.toDoubleOrNull() ?: 0.71)
        private set

    fun updateStepLength(m: Double) { stepLength = m; KeyValueStore.put("tools.stepLen", m.toString()) }

    /** Steps counted by hand (+10 / +1). */
    var manualSteps by mutableStateOf(KeyValueStore.get("tools.steps")?.toIntOrNull() ?: 0)
        private set

    fun updateManualSteps(n: Int) { manualSteps = n.coerceAtLeast(0); KeyValueStore.put("tools.steps", manualSteps.takeIf { it > 0 }?.toString()) }

    /** Step counter value (steps since boot) when counting started; null = sensor not in use. */
    var stepBaseline by mutableStateOf(KeyValueStore.get("tools.stepBase")?.toLongOrNull())
        private set

    fun updateStepBaseline(v: Long?) { stepBaseline = v; KeyValueStore.put("tools.stepBase", v?.toString()) }

    /** Wipes everything the tools stored (used by Settings -> "Delete my data"). */
    fun clearAll() {
        for (k in KeyValueStore.keys("tools.")) KeyValueStore.put(k, null)
        trueNorth = true // the GPS fix, return point and manual place: SecureLocation.forget()
        timers.clear(); tourniquets.clear(); medications.clear()
        pressureLog = emptyList(); qnh = Pressure.STANDARD_HPA; baroAlt = null
        stepLength = 0.71; manualSteps = 0; stepBaseline = null
        Whiteboard.reset() // its files live in SecurePlanStore, already wiped by PlanStore.deleteAll()
        cleanSharedPngs(all = true) // temporary images left from "share" (Android cache/pizarra/)
        Pantry.list.reset(); Diary.list.reset() // idem (encrypted documents tools.pantry, tools.diary)
        Documents.vault.reset() // idem (docs-index, doc-<id>-<n>)
        org.offark.app.sentinel.SentinelGuard.log.reset(); org.offark.app.sentinel.SentinelWatch.log.reset() // idem (sentinel-log-*)
    }
}
