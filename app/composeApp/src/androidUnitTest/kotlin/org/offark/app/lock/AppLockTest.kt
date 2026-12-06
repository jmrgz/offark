package org.offark.app.lock

import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class AppLockTest {
    private val store = HashMap<String, String>()
    private var wiped = 0
    private fun newLock() = LockState(
        get = { store[it] },
        put = { k, v -> if (v == null) store.remove(k) else store[k] = v },
        wipePersonalData = { wiped++ },
    )

    @Test
    fun pinUnlocksAndNeverStoresThePin() = runBlocking {
        val lock = newLock()
        assertFalse(lock.enabled); assertFalse(lock.locked)
        lock.setPin("4321")
        assertTrue(lock.enabled); assertFalse(lock.locked, "unlocked right after setting it")
        assertFalse(store.values.any { "4321" in it })
        val again = newLock() // app restarted
        assertTrue(again.locked)
        assertEquals(UnlockResult.WRONG, again.tryUnlock("1234"))
        assertTrue(again.locked)
        assertEquals(UnlockResult.OK, again.tryUnlock("4321"))
        assertFalse(again.locked)
        assertEquals(0, again.failures)
    }

    @Test
    fun waitGrowsAfterFreeAttemptsAndSurvivesRestart() = runBlocking {
        val lock = newLock()
        assertEquals(0, lock.waitAfter(4))
        assertEquals(30_000, lock.waitAfter(5))
        assertEquals(60_000, lock.waitAfter(6))
        assertEquals(15 * 60_000L, lock.waitAfter(30))
        lock.setPin("1111"); lock.lockNow()
        val t = 1_000_000L
        repeat(5) { assertEquals(UnlockResult.WRONG, lock.tryUnlock("2222", t)) }
        assertEquals(30_000, lock.waitLeft(t))
        assertEquals(UnlockResult.WAIT, lock.tryUnlock("1111", t + 1_000), "even the right PIN waits")
        assertEquals(5, newLock().failures)
        assertEquals(t + 30_000, newLock().waitUntil)
        assertEquals(UnlockResult.OK, lock.tryUnlock("1111", t + 30_001))
        assertNull(store["lock.fails"])
    }

    @Test
    fun panicPinWipesSilentlyAndRemovesTheLock() = runBlocking {
        val lock = newLock()
        lock.setPin("1111")
        assertFalse(lock.setPanicPin("1111"), "must differ from the PIN")
        assertTrue(lock.setPanicPin("9999"))
        lock.lockNow()
        assertEquals(UnlockResult.PANIC, lock.tryUnlock("9999"))
        assertEquals(1, wiped)
        assertFalse(lock.enabled); assertFalse(lock.panicSet); assertFalse(lock.locked)
        assertTrue(store.keys.none { it == "lock.pin" || it == "lock.panic" })
    }

    @Test
    fun autoLockAfterTheChosenMinutesInBackground() = runBlocking {
        val lock = newLock()
        lock.setPin("1234")
        lock.updateAutoLock(5)
        lock.onBackground(1_000); lock.onForeground(1_000 + 4 * 60_000)
        assertFalse(lock.locked)
        lock.onBackground(10_000_000); lock.onForeground(10_000_000 + 5 * 60_000)
        assertTrue(lock.locked)
        lock.updateAutoLock(0) // not an option: ignored
        assertEquals(5, lock.autoLockMinutes)
    }

    @Test
    fun forgotPinWipesAndDisables() = runBlocking {
        val lock = newLock()
        lock.setPin("5555"); lock.lockNow()
        lock.forgotPin()
        assertEquals(1, wiped); assertFalse(lock.enabled); assertFalse(lock.locked)
    }

    @Test
    fun pinFormat() {
        val lock = newLock()
        assertTrue(lock.validPin("0000")); assertTrue(lock.validPin("12345678"))
        assertFalse(lock.validPin("123")); assertFalse(lock.validPin("123456789")); assertFalse(lock.validPin("12a4"))
    }
}
