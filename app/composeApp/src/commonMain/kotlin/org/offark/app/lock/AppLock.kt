package org.offark.app.lock

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.offark.app.platform.KeyValueStore
import org.offark.app.platform.nowMillis

/**
 * "Proteger mis datos" (F38): an optional PIN in front of the personal parts of the app (Mi plan forms,
 * the in-app medical card, my points and routes, messages), an optional panic PIN that wipes personal
 * data, auto-lock after some minutes in the background, and a growing wait after wrong PINs.
 *
 * Stored in KeyValueStore under `lock.` (never the PIN itself: PBKDF2 hashes, see [PinHash]). These
 * are settings, so "Borrar mis datos" keeps them; the panic PIN removes them (an empty app has no lock).
 * The ICE card opened from the launcher shortcut or the lock screen is never behind the PIN: it is
 * meant for whoever helps you.
 */
val AppLock: LockState by lazy {
    LockState(
        get = { KeyValueStore.get(it) },
        put = { k, v -> KeyValueStore.put(k, v) },
        wipePersonalData = { PersonalData.wipe() },
    )
}

/** The lock's state and rules; storage and the wipe are injected so the rules are unit-tested (AppLockTest). */
class LockState(
    private val get: (String) -> String?,
    private val put: (String, String?) -> Unit,
    private val wipePersonalData: suspend () -> Unit,
) {
    private val K_PIN = "lock.pin"
    private val K_PANIC = "lock.panic"
    private val K_AUTO = "lock.autoMin"
    private val K_BIO = "lock.biometric"
    private val K_FAILS = "lock.fails"
    private val K_UNTIL = "lock.until"

    /** Free attempts before the first wait; then 30 s, doubling per wrong PIN, at most 15 min. */
    val FREE_ATTEMPTS = 5
    private val FIRST_WAIT_MS = 30_000L
    private val MAX_WAIT_MS = 15 * 60_000L
    /** Minutes in the background before locking again. No "immediately": the camera app (QR photos) and
     *  the system pickers also send OffArk to the background, and locking then would lose their result. */
    val AUTO_LOCK_OPTIONS = listOf(1, 5, 15, 60)
    val PIN_MIN = 4
    val PIN_MAX = 8

    var enabled by mutableStateOf(get(K_PIN) != null); private set
    var panicSet by mutableStateOf(get(K_PANIC) != null); private set
    var autoLockMinutes by mutableStateOf(get(K_AUTO)?.toIntOrNull()?.takeIf { it in AUTO_LOCK_OPTIONS } ?: 1); private set
    var biometric by mutableStateOf(get(K_BIO) == "1"); private set

    /** True while the protected screens are open for this session. */
    var unlocked by mutableStateOf(false); private set
    private var backgroundSince = 0L

    /** Failed attempts and the end of the current wait (persisted: killing the app does not reset it). */
    var failures by mutableStateOf(get(K_FAILS)?.toIntOrNull() ?: 0); private set
    var waitUntil by mutableStateOf(get(K_UNTIL)?.toLongOrNull() ?: 0L); private set

    val locked: Boolean get() = enabled && !unlocked

    fun validPin(pin: String) = pin.length in PIN_MIN..PIN_MAX && pin.all { it in '0'..'9' }

    // ---- setup (from Settings → "Proteger mis datos") --------------------------------------

    suspend fun setPin(pin: String) {
        require(validPin(pin))
        val h = withContext(Dispatchers.Default) { PinHash.create(pin) }
        put(K_PIN, h)
        enabled = true; unlocked = true
        resetFailures()
    }

    /** Turns the lock off (and the panic PIN with it: it only works on the lock screen). */
    fun disable() {
        for (k in listOf(K_PIN, K_PANIC, K_BIO, K_FAILS, K_UNTIL)) put(k, null)
        enabled = false; panicSet = false; biometric = false; failures = 0; waitUntil = 0
    }

    /** The panic PIN must differ from the PIN. Returns false if it is the same. */
    suspend fun setPanicPin(pin: String): Boolean {
        require(validPin(pin))
        val same = withContext(Dispatchers.Default) { PinHash.verify(pin, get(K_PIN)) }
        if (same) return false
        val h = withContext(Dispatchers.Default) { PinHash.create(pin) }
        put(K_PANIC, h); panicSet = true
        return true
    }

    fun clearPanicPin() { put(K_PANIC, null); panicSet = false }

    fun updateAutoLock(min: Int) { if (min in AUTO_LOCK_OPTIONS) { autoLockMinutes = min; put(K_AUTO, min.toString()) } }

    fun updateBiometric(on: Boolean) { biometric = on; put(K_BIO, if (on) "1" else null) }

    // ---- unlocking ------------------------------------------------------------------------


    /** Milliseconds left before another try is allowed (0 = now). */
    fun waitLeft(now: Long = nowMillis()): Long = (waitUntil - now).coerceAtLeast(0)

    /**
     * Checks [pin]. The panic PIN is always checked too (same work either way, so timing does not
     * tell them apart) and, if it matches, personal data is wiped and the lock removed: the app then
     * opens as if empty, with no message.
     */
    suspend fun tryUnlock(pin: String, now: Long = nowMillis()): UnlockResult {
        if (waitLeft(now) > 0) return UnlockResult.WAIT
        val pinHash = get(K_PIN)
        val panicHash = get(K_PANIC)
        val (ok, panic) = withContext(Dispatchers.Default) {
            PinHash.verify(pin, pinHash) to (panicHash != null && PinHash.verify(pin, panicHash))
        }
        return when {
            panic -> { wipePersonalData(); disable(); unlocked = true; UnlockResult.PANIC }
            ok -> { resetFailures(); unlocked = true; UnlockResult.OK }
            else -> { registerFailure(now); UnlockResult.WRONG }
        }
    }

    /** Biometric success (Android, framework BiometricPrompt). */
    fun unlockByBiometric() { if (enabled) { resetFailures(); unlocked = true } }

    fun lockNow() { unlocked = false }

    /** Wait after the n-th consecutive failure (n starts at 1). Pure, unit-tested. */
    fun waitAfter(failures: Int): Long {
        if (failures < FREE_ATTEMPTS) return 0
        val steps = (failures - FREE_ATTEMPTS).coerceAtMost(20)
        return (FIRST_WAIT_MS shl steps).coerceAtMost(MAX_WAIT_MS)
    }

    private fun registerFailure(now: Long) {
        failures += 1
        val wait = waitAfter(failures)
        waitUntil = if (wait > 0) now + wait else 0
        put(K_FAILS, failures.toString())
        put(K_UNTIL, waitUntil.takeIf { it > 0 }?.toString())
    }

    private fun resetFailures() {
        failures = 0; waitUntil = 0
        put(K_FAILS, null); put(K_UNTIL, null)
    }

    // ---- auto-lock (MainActivity.onStop / onStart) ---------------------------------------------

    fun onBackground(now: Long = nowMillis()) { backgroundSince = now }

    fun onForeground(now: Long = nowMillis()) {
        val since = backgroundSince
        backgroundSince = 0
        if (since > 0 && unlocked && now - since >= autoLockMinutes * 60_000L) unlocked = false
    }

    /** "I forgot my PIN": the only way back in is to wipe personal data (there is no recovery). */
    suspend fun forgotPin() { wipePersonalData(); disable(); unlocked = true }

}

enum class UnlockResult { OK, WRONG, WAIT, PANIC }

/**
 * Personal data on this device, the same set as Settings → "Borrar mis datos": plans (Mi plan,
 * medical card), checklist ticks, tool logs, saved positions, my points and routes, whiteboards,
 * messages, contacts and the messaging key. Guides, installed map zones, Mi kit and settings stay.
 */
object PersonalData {
    suspend fun wipe() {
        org.offark.app.data.PlanStore.deleteAll()
        org.offark.app.messages.Messages.forget()
        // Privacy: a wipe also switches the mesh off (it would otherwise keep advertising with a new identity).
        org.offark.app.mesh.MeshPrefs.updateEnabled(false)
    }
}
