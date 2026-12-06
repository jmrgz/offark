package org.offark.app.tools

import org.offark.app.maps.ui.MapNav
import org.offark.app.maps.ui.MapPick
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class SecureLocationTest {
    private val fix = GeoFix(40.4168, -3.7038, 12.0, 650.0, 1_700_000_000_000)

    @Test
    fun roundTripsFixAndCamera() {
        val cam = SavedCamera(40.42, -3.7, 14.5)
        val (f, c) = SecureLocation.decode(SecureLocation.encode(fix, cam))
        assertEquals(fix, f); assertEquals(cam, c)
        val (f2, c2) = SecureLocation.decode(SecureLocation.encode(null, cam))
        assertNull(f2); assertEquals(cam, c2)
        assertEquals(null to null, SecureLocation.decode(null))
        assertEquals(null to null, SecureLocation.decode("not json"))
    }

    @Test
    fun readsTheOldPlainFormats() {
        val old = listOf(40.4168, -3.7038, 12.0, 650.0, 1_700_000_000_000).joinToString("\u001F")
        assertEquals(fix, SecureLocation.parseOldFix(old))
        assertEquals(GeoFix(1.0, 2.0, null, null, 5), SecureLocation.parseOldFix("1.0\u001F2.0\u001F\u001F\u001F5"))
        assertNull(SecureLocation.parseOldFix("garbage"))
        assertEquals(SavedCamera(40.42, -3.7, 14.5), SecureLocation.parseOldCamera("40.42,-3.7,14.5"))
        assertNull(SecureLocation.parseOldCamera("40.42,-3.7"))
    }

    @Test
    fun mergeKeepsTheNewestFixAndTheCameraSetInMemory() {
        val older = fix.copy(timeMillis = fix.timeMillis - 1000)
        val newer = fix.copy(lat = 41.0, timeMillis = fix.timeMillis + 1000)
        val stored = older to SavedCamera(1.0, 2.0, 3.0)
        // migration: stored encrypted is older than the plain copy
        assertEquals(fix, SecureLocation.merge(stored, fix, null, null, null).first)
        // a fix taken while loading wins
        assertEquals(newer, SecureLocation.merge(stored, fix, null, newer, null).first)
        assertEquals(SavedCamera(1.0, 2.0, 3.0), SecureLocation.merge(stored, null, SavedCamera(9.0, 9.0, 9.0), null, null).second)
        assertEquals(SavedCamera(9.0, 9.0, 9.0), SecureLocation.merge(null to null, null, SavedCamera(9.0, 9.0, 9.0), null, null).second)
        assertEquals(SavedCamera(5.0, 5.0, 5.0), SecureLocation.merge(stored, null, null, null, SavedCamera(5.0, 5.0, 5.0)).second)
    }

    @Test
    fun roundTripsReturnPointAndManualPlace() {
        val mark = MarkedPoint(40.1, -3.1, 1000)
        val place = ManualPlace(41.2, -2.4, "Casa \u001F del pueblo", 2000)
        val s = SecureLocation.decodeAll(SecureLocation.encode(fix, null, mark, place))
        assertEquals(fix, s.fix); assertNull(s.camera); assertEquals(mark, s.mark); assertEquals(place, s.place)
        // a document written before maps M3 (fix and camera only) still reads
        val old = SecureLocation.decodeAll(SecureLocation.encode(fix, SavedCamera(1.0, 2.0, 3.0)))
        assertNull(old.mark); assertNull(old.place); assertEquals(fix, old.fix)
        assertEquals(SecureLocation.Snapshot(), SecureLocation.decodeAll("{"))
    }

    @Test
    fun readsTheOldPlainReturnPointAndPlace() {
        assertEquals(MarkedPoint(40.1, -3.1, 1000), SecureLocation.parseOldMark("40.1\u001F-3.1\u001F1000"))
        assertNull(SecureLocation.parseOldMark("40.1\u001F-3.1"))
        assertEquals(ManualPlace(41.2, -2.4, "Soria", 2000), SecureLocation.parseOldPlace("41.2\u001F-2.4\u001FSoria\u001F2000"))
        assertNull(SecureLocation.parseOldPlace(null))
    }

    @Test
    fun pickPrefersWhatTheUserJustDidThenTheNewest() {
        val a = MarkedPoint(1.0, 1.0, 10); val b = MarkedPoint(2.0, 2.0, 20); val m = MarkedPoint(3.0, 3.0, 5)
        assertEquals(b, SecureLocation.pick(a, b, null, false) { it.timeMillis })
        assertEquals(b, SecureLocation.pick(b, a, null, false) { it.timeMillis })
        assertEquals(a, SecureLocation.pick(a, null, null, false) { it.timeMillis })
        assertEquals(m, SecureLocation.pick(a, b, m, true) { it.timeMillis }, "set before loading")
        assertNull(SecureLocation.pick(a, b, null, true) { it.timeMillis }, "cleared before loading")
    }

    @Test
    fun mapPickGivesTheResultToTheFieldThatAsked() {
        val opened = ArrayList<String>()
        val before = MapNav.open
        MapNav.open = { opened += it }
        try {
            val a = MapPick.Target("mi_plan-plan-familiar", "meet_near_loc")
            val b = MapPick.Target("mi_plan-puntos-encuentro", "list:name/location", 1)
            MapPick.start(b, "40.4168, -3.7038")
            assertTrue(opened.last().startsWith("tool:mapa?v=elegir&lat=40.4168"), opened.last())
            MapPick.deliver(40.5, -3.6)
            assertNull(MapPick.take(a))
            val r = MapPick.take(b)!!
            assertEquals(40.5, r.lat); assertNull(MapPick.take(b), "only once")
            MapPick.start(a, "Calle Mayor 1")
            assertEquals("tool:mapa?v=elegir", opened.last())
            MapPick.cancel(); MapPick.deliver(1.0, 1.0)
            assertNull(MapPick.take(a), "cancelled: nothing comes back")
            assertTrue(MapPick.show("40.4168, -3.7038")); assertTrue(opened.last().startsWith("tool:mapa?v=ver&"))
            assertTrue(!MapPick.show("Calle Mayor 1"))
            assertEquals("40.500000, -3.600000", MapPick.format(40.5, -3.6))
        } finally { MapNav.open = before }
    }
}
