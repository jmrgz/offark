package org.offark.app.sentinel

import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** F46 A: the sentinel's history, kept across restarts. */
class SentinelLogTest {
    private class Memory : LogTextStore {
        val map = HashMap<String, String>()
        override suspend fun read(id: String) = map[id]
        override suspend fun write(id: String, text: String) { map[id] = text }
        override suspend fun delete(id: String) { map.remove(id) }
    }

    private val day = 24 * 3600_000L

    @Test
    fun keptAcrossRestartsNewestFirst() = runBlocking {
        val m = Memory()
        var now = 100 * day
        val log = SentinelLog(m, "log", now = { now })
        log.load()
        log.add(LogEntry(now - 2_000, "armed", "guard", "Salón"))
        log.add(LogEntry(now - 1_000, "noise", "+15 dB", "Salón"))
        assertEquals(listOf("noise", "armed"), log.entries.map { it.kind })
        // The app opened again: the same history
        val again = SentinelLog(m, "log", now = { now })
        again.load()
        assertEquals(log.entries, again.entries)
        // Older than 30 days is dropped
        now += 31 * day
        again.add(LogEntry(now, "disarmed", "screen"))
        assertEquals(listOf("disarmed"), again.entries.map { it.kind })
    }

    @Test
    fun photosGoWithTheirEntry() = runBlocking {
        val m = Memory()
        var now = 50 * day
        val log = SentinelLog(m, "g", now = { now })
        log.load()
        val jpeg = byteArrayOf(1, 2, 3, -1)
        log.addPhoto(LogEntry(now, "photo", "", "Salón"), "aaaaaaaaaaaaaaaa", jpeg)
        assertEquals("photo", log.entries.first().kind)
        assertTrue(log.photo("aaaaaaaaaaaaaaaa")!!.contentEquals(jpeg))
        // Cap on photos: the oldest photo goes, with its file
        repeat(SentinelLog.MAX_PHOTOS) { log.addPhoto(LogEntry(now + 1 + it, "photo"), it.toString(16).padStart(16, '0'), jpeg) }
        assertNull(log.photo("aaaaaaaaaaaaaaaa"))
        assertEquals(SentinelLog.MAX_PHOTOS, log.entries.count { it.kind == "photo" })
        // 30 days later, all gone with their entries
        now += 31 * day
        log.add(LogEntry(now, "armed"))
        assertEquals(setOf("g"), m.map.keys, "only the history file is left")
        log.clear()
        assertTrue(m.map.isEmpty())
    }

    @Test
    fun boundedClearedAndSafe() = runBlocking {
        val m = Memory()
        val log = SentinelLog(m, "log", max = 5, now = { 10 * day })
        // Added before loading finished: kept and saved once loaded
        log.add(LogEntry(10 * day - 5_000, "motion", "12 %"))
        m.map["log"].let { assertNull(it) }
        log.load()
        assertTrue(m.map["log"]!!.contains("motion"))
        repeat(10) { log.add(LogEntry(10 * day - 1000 + it, "knock", "$it")) }
        assertEquals(5, log.entries.size)
        assertEquals("9", log.entries.first().detail)
        log.clear()
        assertTrue(log.entries.isEmpty()); assertNull(m.map["log"])
        // A damaged file is ignored, not a crash
        m.map["bad"] = "{not json"
        val bad = SentinelLog(m, "bad"); bad.load()
        assertTrue(bad.entries.isEmpty())
        assertTrue("noise" in SentinelLog.ALARMS && "armed" !in SentinelLog.ALARMS)
    }
}
