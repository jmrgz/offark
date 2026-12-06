package org.offark.app.kit.receive

import kotlinx.coroutines.runBlocking
import org.offark.app.kit.share.LocalShareServer
import org.offark.app.kit.share.ShareCatalog
import org.offark.app.kit.share.ShareSource
import org.offark.app.share.ReceiveError
import org.offark.app.share.ReceiveItemState
import org.offark.app.share.ReceiveItemStatus
import org.offark.app.share.ReceiveProgress
import org.offark.app.share.ReceiveStatus
import org.offark.app.share.RetryBackoff
import org.offark.app.share.ShareItem
import org.offark.app.share.ShareManifest
import org.offark.app.share.ShareManifests
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.nio.file.Files
import java.security.MessageDigest
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** "Recibir de otro móvil" in the background (F36): retries with backoff, resume after cuts, notification state. */
class ReceiveBackgroundTest {

    // ------------------------------------------------------------------ backoff

    @Test
    fun backoffDoublesUpToTheCeilingAndGivesUp() {
        val b = RetryBackoff(baseMs = 1_000, maxMs = 5_000, maxTries = 5)
        assertEquals(listOf(1_000L, 2_000L, 4_000L, 5_000L), List(4) { assertNotNull(b.next(progressed = false)) })
        assertNull(b.next(progressed = false), "5 attempts in a row without new bytes: give up")
    }

    @Test
    fun anAttemptThatBroughtBytesStartsTheCountAgain() {
        val b = RetryBackoff(baseMs = 100, maxMs = 10_000, maxTries = 3)
        assertEquals(100L, b.next(false))
        assertEquals(200L, b.next(false))
        assertEquals(100L, b.next(true), "progress: back to the first wait")
        assertEquals(200L, b.next(false))
        assertNull(b.next(false))
        // A long transfer on a flaky Wi-Fi never gives up while bytes keep arriving.
        val flaky = RetryBackoff(baseMs = 100, maxMs = 1_000, maxTries = 2)
        repeat(50) { assertEquals(100L, flaky.next(true)) }
    }

    // ------------------------------------------------------------------ notification state

    private fun item(id: String, size: Long) = ShareItem(id, "kit", "zim", "Title $id", "$id.zim", size, path = "zim/$id.zim")
    private val a = item("a", 1_000)
    private val b = item("b", 3_000)
    private val c = item("c", 6_000)
    private fun status(running: Boolean, vararg states: Pair<ShareItem, ReceiveItemState>, batch: List<ShareItem> = listOf(a, b, c)) = ReceiveStatus(
        offer = listOf(a, b, c), batch = batch.map { it.id }, running = running, batchId = 3,
        items = states.associate { (i, s) -> i.id to s },
    )

    @Test
    fun summaryCountsFilesAndBytesOfTheRound() {
        val s = status(
            true,
            a to ReceiveItemState(ReceiveItemStatus.DONE, 1_000),
            b to ReceiveItemState(ReceiveItemStatus.DOWNLOADING, 1_500),
            c to ReceiveItemState(ReceiveItemStatus.WAITING, 600), // a partial file from before
        )
        val sum = ReceiveProgress.summary(s)
        assertEquals(2, sum.index)
        assertEquals(3, sum.count)
        assertEquals(1_000L + 1_500 + 600, sum.doneBytes)
        assertEquals(10_000L, sum.totalBytes)
        assertEquals(310, sum.permille)
        assertEquals(b, sum.current)
        assertEquals(1, sum.done)
        assertEquals(0, sum.failed)
        assertEquals(ReceiveProgress.Outcome.RUNNING, ReceiveProgress.outcome(s))
    }

    @Test
    fun summaryOnlyLooksAtTheItemsOfTheRound() {
        val s = status(false, a to ReceiveItemState(ReceiveItemStatus.DONE, 1_000), c to ReceiveItemState(ReceiveItemStatus.DONE, 6_000), batch = listOf(c))
        val sum = ReceiveProgress.summary(s)
        assertEquals(1, sum.count)
        assertEquals(6_000L, sum.totalBytes)
        assertEquals(1_000, sum.permille)
        assertEquals(ReceiveProgress.Outcome.DONE, ReceiveProgress.outcome(s))
        // Bytes never go over the size, nor below zero, whatever the state says.
        val odd = status(true, a to ReceiveItemState(ReceiveItemStatus.DOWNLOADING, 9_999), batch = listOf(a))
        assertEquals(1_000L, ReceiveProgress.summary(odd).doneBytes)
        assertEquals(0, ReceiveProgress.summary(ReceiveStatus()).permille)
    }

    @Test
    fun howARoundEnded() {
        assertEquals(ReceiveProgress.Outcome.NONE, ReceiveProgress.outcome(ReceiveStatus()))
        val failed = status(
            false,
            a to ReceiveItemState(ReceiveItemStatus.DONE, 1_000),
            b to ReceiveItemState(ReceiveItemStatus.FAILED, 200, error = ReceiveError.CUT),
            c to ReceiveItemState(ReceiveItemStatus.PAUSED, 0),
        )
        assertEquals(ReceiveProgress.Outcome.FAILED, ReceiveProgress.outcome(failed))
        assertEquals(1, ReceiveProgress.summary(failed).done)
        assertEquals(1, ReceiveProgress.summary(failed).failed)
        assertEquals(2, ReceiveProgress.summary(failed).index)
        val stopped = status(false, a to ReceiveItemState(ReceiveItemStatus.DONE, 1_000), b to ReceiveItemState(ReceiveItemStatus.PAUSED, 2_000))
        assertEquals(ReceiveProgress.Outcome.STOPPED, ReceiveProgress.outcome(stopped))
        assertTrue(ReceiveProgress.stopsTheRest(ReceiveError.CUT))
        for (e in ReceiveError.entries - ReceiveError.CUT) assertFalse(ReceiveProgress.stopsTheRest(e), e.name)
        assertFalse(ReceiveProgress.stopsTheRest(null))
    }

    // ------------------------------------------------------------------ resume after cuts, against the real server

    private val dir = Files.createTempDirectory("offark-recv-bg").toFile()
    private val data = ByteArray(900_000) { ((it * 17) % 253).toByte() }
    private val src = File(dir, "wiki.zim").apply { writeBytes(data) }
    private val sha = MessageDigest.getInstance("SHA-256").digest(data).joinToString("") { "%02x".format(it) }
    private val wiki = ShareItem("kit-zim-wiki", "kit", "zim", "Wiki", "wiki.zim", data.size.toLong(), sha, path = "zim/wiki.zim")
    private val opened = mutableListOf<Long>()
    private var cutsLeft = 0
    private val opener: (Long) -> InputStream = { offset ->
        synchronized(opened) { opened += offset }
        val real = ShareCatalog.fileOpener(src)(offset)
        if (cutsLeft-- > 0) CutAfter(real, 150_000) else real
    }
    private val server = LocalShareServer({ "<html></html>" }, { ShareManifests.encode(ShareManifest(version = "1", items = listOf(wiki))) }, {
        listOf(ShareSource(wiki, "application/octet-stream", opener))
    })
    private val client = LanHttpClient(allowLoopback = true, connectTimeoutMs = 2_000, readTimeoutMs = 3_000)

    @AfterTest
    fun cleanup() { server.stop(); dir.deleteRecursively() }

    private fun target(): LanTarget = assertNotNull(LanAddress.parse("127.0.0.1:${server.start(0, loopbackOnly = true)}", allowLoopback = true))

    /** The Wi-Fi drops after [limit] bytes: the sender's side of the connection breaks. */
    private class CutAfter(private val input: InputStream, private var limit: Int) : InputStream() {
        override fun read(): Int = if (limit-- <= 0) throw IOException("wifi gone") else input.read()
        override fun read(b: ByteArray, off: Int, len: Int): Int {
            if (limit <= 0) throw IOException("wifi gone")
            val n = input.read(b, off, minOf(len, limit))
            if (n > 0) limit -= n
            return n
        }
        override fun close() = input.close()
    }

    @Test
    fun keepsResumingWithRangeWhileBytesKeepArriving() = runBlocking {
        val t = target()
        cutsLeft = 4 // four cuts in a row, more than the 2 attempts allowed without progress
        val sink = FileSink(File(dir, "out/wiki.zim.part"))
        val got = ShareDownloader(client, retryDelayMs = 5, maxRetryDelayMs = 20, attempts = 2).fetch(t, wiki, sink)
        assertEquals(sha, got)
        assertContentEquals(data, sink.file.readBytes())
        assertEquals(5, opened.size)
        assertEquals(0L, opened.first())
        assertTrue(opened.zipWithNext().all { (x, y) -> y > x }, "every retry asks only for what is missing (Range): $opened")
    }

    @Test
    fun aSenderThatStaysGoneEndsAsCutAndKeepsThePartialFile() = runBlocking {
        val t = target()
        cutsLeft = 1
        val sink = FileSink(File(dir, "out/wiki.zim.part"))
        // First attempt brings bytes then the sender disappears for good.
        val e = assertFailsWith<ReceiveException> {
            ShareDownloader(client, retryDelayMs = 1, maxRetryDelayMs = 4, attempts = 3).fetch(t, wiki, sink) { done ->
                if (done >= 150_000) server.stop()
            }
        }
        assertEquals(ReceiveException.Reason.CUT, e.reason)
        assertTrue(sink.size() in 1 until data.size, "the partial file stays to resume later: ${sink.size()}")
    }
}
