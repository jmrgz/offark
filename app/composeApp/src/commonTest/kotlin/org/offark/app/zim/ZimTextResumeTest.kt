package org.offark.app.zim

import org.offark.app.data.DriveStatus
import org.offark.app.zim.ZimTextResume.Decision
import org.offark.app.zim.ZimTextResume.Pending
import org.offark.app.zim.ZimTextResume.Presence
import org.offark.app.zim.ZimTextResume.Wait
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Automatic resume of library index builds (F44 phase C): the pure rules in ZimTextResume. */
class ZimTextResumeTest {
    private val onCharger = Pending("a", chargingOnly = true)
    private val anyTime = Pending("b", chargingOnly = false)

    @Test fun chargingOnlyWaitsForTheCharger() {
        assertEquals(Decision.Later(Wait.CHARGER), ZimTextResume.decide(onCharger, Presence.PRESENT, charging = false, battery = 90))
        assertEquals(Decision.Run, ZimTextResume.decide(onCharger, Presence.PRESENT, charging = true, battery = 5))
    }

    @Test fun lowBatteryWaitsUnlessCharging() {
        assertEquals(Decision.Later(Wait.BATTERY), ZimTextResume.decide(anyTime, Presence.PRESENT, charging = false, battery = 19))
        assertEquals(Decision.Run, ZimTextResume.decide(anyTime, Presence.PRESENT, charging = false, battery = 20))
        assertEquals(Decision.Run, ZimTextResume.decide(anyTime, Presence.PRESENT, charging = true, battery = 3))
        // Unknown level: not a reason to wait.
        assertEquals(Decision.Run, ZimTextResume.decide(anyTime, Presence.PRESENT, charging = false, battery = -1))
    }

    @Test fun missingDriveWaitsAndRemovedLibraryIsForgotten() {
        assertEquals(Decision.Later(Wait.DRIVE), ZimTextResume.decide(anyTime, Presence.DRIVE_MISSING, charging = true, battery = 100))
        assertEquals(Decision.Forget, ZimTextResume.decide(onCharger, Presence.REMOVED, charging = false, battery = 1))
        // The drive comes first: no point waiting for the charger if the library can't be read.
        assertEquals(Decision.Later(Wait.DRIVE), ZimTextResume.decide(onCharger, Presence.DRIVE_MISSING, charging = false, battery = 50))
    }

    @Test fun presenceFollowsTheDriveState() {
        assertEquals(Presence.PRESENT, ZimTextResume.presence(found = true, drive = DriveStatus.UNAVAILABLE))
        assertEquals(Presence.DRIVE_MISSING, ZimTextResume.presence(found = false, drive = DriveStatus.UNAVAILABLE))
        assertEquals(Presence.DRIVE_MISSING, ZimTextResume.presence(found = false, drive = DriveStatus.LOADING))
        assertEquals(Presence.DRIVE_MISSING, ZimTextResume.presence(found = false, drive = DriveStatus.NO_MANIFEST))
        // The drive is readable (or there is none) and the library is not there: it was removed.
        assertEquals(Presence.REMOVED, ZimTextResume.presence(found = false, drive = DriveStatus.READY))
        assertEquals(Presence.REMOVED, ZimTextResume.presence(found = false, drive = DriveStatus.NOT_CONFIGURED))
    }

    @Test fun buildStopsWhenTheChargerGoesOrTheBatteryRunsLow() {
        assertEquals(Wait.CHARGER, ZimTextResume.stopReason(chargingOnly = true, charging = false, battery = 80))
        assertNull(ZimTextResume.stopReason(chargingOnly = true, charging = true, battery = 2))
        assertNull(ZimTextResume.stopReason(chargingOnly = false, charging = false, battery = 15))
        assertEquals(Wait.BATTERY, ZimTextResume.stopReason(chargingOnly = false, charging = false, battery = 14))
        assertNull(ZimTextResume.stopReason(chargingOnly = false, charging = false, battery = -1))
        // Hysteresis: a build started at 20 % keeps going down to 15 %.
        assertTrue(ZimTextResume.STOP_BATTERY < ZimTextResume.MIN_BATTERY)
    }

    @Test fun foregroundServiceRules() {
        fun allowed(visible: Boolean = false, boot: Boolean = false, sdk: Int = 34, exempt: Boolean = false, quota: Boolean = false) =
            ZimTextResume.foregroundAllowed(visible, boot, sdk, exempt, quota)
        assertTrue(allowed(visible = true, quota = true), "on screen: always (Android resets the daily time)")
        assertTrue(allowed(sdk = 30), "before Android 12: from anywhere")
        assertFalse(allowed(sdk = 31), "Android 12+ in the background: no")
        assertTrue(allowed(sdk = 33, exempt = true), "battery optimisation off: allowed")
        assertTrue(allowed(boot = true, sdk = 34), "after boot on Android 14: allowed")
        assertFalse(allowed(boot = true, sdk = 35), "Android 15: no dataSync from BOOT_COMPLETED")
        assertFalse(allowed(boot = true, sdk = 36), "Android 16: the same")
        assertFalse(allowed(sdk = 35, exempt = true, quota = true), "daily time used up: not from the background")
    }

    @Test fun quotaWindowIs24Hours() {
        val h = 60L * 60 * 1000
        assertFalse(ZimTextResume.quotaUsed(0, 100 * h))
        assertTrue(ZimTextResume.quotaUsed(10 * h, 10 * h))
        assertTrue(ZimTextResume.quotaUsed(10 * h, 33 * h))
        assertFalse(ZimTextResume.quotaUsed(10 * h, 34 * h))
        assertFalse(ZimTextResume.quotaUsed(10 * h, 9 * h), "clock went back: ignore")
    }

    @Test fun jobPlan() {
        assertNull(ZimTextResume.plan(emptyList(), emptyList()))
        assertNull(ZimTextResume.plan(listOf(anyTime), listOf(Decision.Forget)))

        val charging = ZimTextResume.plan(listOf(onCharger), listOf(Decision.Later(Wait.CHARGER)))
        assertEquals(ZimTextResume.JobPlan(requiresCharging = true, batteryNotLow = false, delayMs = 0), charging)

        // One build may run on battery: no charging constraint, but not on a low battery.
        val mixed = ZimTextResume.plan(listOf(onCharger, anyTime), listOf(Decision.Later(Wait.CHARGER), Decision.Run))
        assertEquals(ZimTextResume.JobPlan(requiresCharging = false, batteryNotLow = true, delayMs = 0), mixed)

        val battery = ZimTextResume.plan(listOf(anyTime), listOf(Decision.Later(Wait.BATTERY)))
        assertEquals(ZimTextResume.BATTERY_RECHECK_MS, battery?.delayMs)

        val drive = assertNotNull(ZimTextResume.plan(listOf(anyTime, onCharger), listOf(Decision.Later(Wait.DRIVE), Decision.Later(Wait.DRIVE))))
        assertEquals(ZimTextResume.DRIVE_RECHECK_MS, drive.delayMs)
        assertFalse(drive.requiresCharging)

        // A forgotten build does not count for the constraints.
        val rest = ZimTextResume.plan(listOf(anyTime, onCharger), listOf(Decision.Forget, Decision.Later(Wait.CHARGER)))
        assertEquals(true, rest?.requiresCharging)
    }

    @Test fun savedFormRoundTrip() {
        val list = listOf(
            Pending("0123456789abcdef", true, "Wikipedia\tmédica\nES", "saf:zim/wikipedia_es_medicine.zim", 0.4567f),
            Pending("fedcba9876543210", false, "", "file:/data/x.zim", 0f),
        )
        val back = ZimTextResume.decode(ZimTextResume.encode(list))
        assertEquals(2, back.size)
        assertEquals("Wikipedia médica ES", back[0].title)
        assertEquals("saf:zim/wikipedia_es_medicine.zim", back[0].locationKey)
        assertTrue(back[0].chargingOnly)
        assertEquals(0.456f, back[0].progress, 0.0001f)
        assertFalse(back[1].chargingOnly)
        assertEquals(list[1], back[1])
    }

    @Test fun savedFormIgnoresJunk() {
        assertTrue(ZimTextResume.decode(null).isEmpty())
        assertTrue(ZimTextResume.decode("").isEmpty())
        val back = ZimTextResume.decode("garbage\nid1\t2\nid2\t1\t9999\nid2\t0\n\t1\nid3\t0\tx")
        assertEquals(listOf("id2", "id3"), back.map { it.bookId })
        assertEquals(1f, back[0].progress)
        assertTrue(back[0].chargingOnly, "the first entry of a duplicate wins")
        assertEquals(0f, back[1].progress)
    }

    @Test fun upsertAndRemove() {
        val one = ZimTextResume.upsert(emptyList(), anyTime)
        val two = ZimTextResume.upsert(one, onCharger)
        val replaced = ZimTextResume.upsert(two, anyTime.copy(chargingOnly = true))
        assertEquals(2, replaced.size)
        assertTrue(replaced.first { it.bookId == "b" }.chargingOnly)
        assertEquals(listOf("a"), ZimTextResume.remove(replaced, "b").map { it.bookId })
    }
}
