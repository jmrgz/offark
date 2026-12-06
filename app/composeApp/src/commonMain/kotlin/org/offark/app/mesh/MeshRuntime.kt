package org.offark.app.mesh

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import org.offark.app.platform.KeyValueStore

/*
 * Settings and live state of the Bluetooth mesh, shared by the service (which writes the state) and
 * the screens (which read it). Same process: plain Compose state, no IPC.
 */

/** User-selectable duty cycle (docs/DISENO_MESH.md §2 "Ciclo de trabajo y batería"). */
enum class MeshMode(val code: String) {
    NORMAL("normal"), AHORRO("ahorro");

    companion object { fun of(c: String?) = entries.firstOrNull { it.code == c } ?: NORMAL }
}

/** Persistent mesh settings (KeyValueStore). Receipts/counter switches live in Messages (mesh.receipts / mesh.counter). */
object MeshPrefs {
    private const val ENABLED = "mesh.enabled"
    private const val MODE = "mesh.mode"
    private const val ASKED = "mesh.asked"
    private const val TEST = "mesh.testMode"
    private const val BATTERY_DONE = "mesh.batteryGuide"

    /** The user switched the mesh on (DM2: asked on first use of Messages). Survives reboots (BOOT_COMPLETED). */
    var enabled by mutableStateOf(KeyValueStore.get(ENABLED) == "1")
        private set
    var mode by mutableStateOf(MeshMode.of(KeyValueStore.get(MODE)))
        private set
    /** The activation explanation was shown once (DM2). */
    var asked by mutableStateOf(KeyValueStore.get(ASKED) == "1")
        private set
    /** "Modo prueba de la mesh": shows Probar la mesh, Diagnóstico and test messages. Off for normal users. */
    var testMode by mutableStateOf(KeyValueStore.get(TEST)?.let { it == "1" } ?: MeshPlatform.testBuild)
        private set
    var batteryGuideDone by mutableStateOf(KeyValueStore.get(BATTERY_DONE) == "1")
        private set

    fun updateEnabled(on: Boolean) {
        enabled = on
        KeyValueStore.put(ENABLED, if (on) "1" else "0")
        if (on) markAsked()
        if (on) MeshPlatform.start() else MeshPlatform.stop()
    }

    fun updateMode(m: MeshMode) {
        mode = m
        KeyValueStore.put(MODE, m.code)
        if (enabled) MeshPlatform.start()
    }

    fun markAsked() { asked = true; KeyValueStore.put(ASKED, "1") }

    fun updateTestMode(on: Boolean) {
        testMode = on
        KeyValueStore.put(TEST, if (on) "1" else "0")
        if (!on && MeshState.testing) MeshState.testing = false
    }

    fun markBatteryGuideDone() { batteryGuideDone = true; KeyValueStore.put(BATTERY_DONE, "1") }
}

enum class RadioState {
    /** Service not running. */
    OFF,
    STARTING,
    READY,
    BLUETOOTH_OFF,
    NO_PERMISSION,
    /** No Bluetooth LE on this phone. */
    UNSUPPORTED,
    ERROR,
}

/** Live state written by the service ([MeshEngine]) and read by the UI. */
object MeshState {
    var radio by mutableStateOf(RadioState.OFF)
    /** The phone can advertise (be found). False: it only finds others ("central only"). */
    var canAdvertise by mutableStateOf(true)
    /** Distinct phones seen within the profile's window. */
    var nearby by mutableIntStateOf(0)
    /** Last completed encounter. */
    var lastContact by mutableStateOf<Long?>(null)
    var links by mutableIntStateOf(0)
    var profile by mutableStateOf("")
    /** Automatic test running ("Probar la mesh"): fast profile and test messages. */
    var testing by mutableStateOf(false)
    /** Messages passed in completed sessions since the service started. */
    var itemsIn by mutableIntStateOf(0)
    var itemsOut by mutableIntStateOf(0)

    val running: Boolean get() = radio != RadioState.OFF

    /** The engine of the running service (same process), or null. Main thread only. */
    var engine: MeshEngine? = null

    fun reset() {
        radio = RadioState.OFF; nearby = 0; links = 0; profile = ""
    }
}

/** A screen to open from a notification (e.g. "tool:mensajes?v=sent"); AppRoot opens it and clears it. */
object PendingRoute {
    var route by mutableStateOf<String?>(null)
}
