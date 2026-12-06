package org.offark.app.kit.receive

import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import org.offark.app.share.RetryBackoff
import org.offark.app.share.ShareItem
import org.offark.app.share.SharePolicy
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.security.MessageDigest

/** Where a received file is written while it arrives (a partial file that survives a cut). */
interface ReceiveSink {
    /** Bytes already there (0 if none). */
    fun size(): Long
    fun openRead(): InputStream
    /** Opens for writing at [offset], dropping anything after it. */
    fun openWrite(offset: Long): OutputStream
    fun discard()
}

class FileSink(val file: File) : ReceiveSink {
    override fun size(): Long = if (file.isFile) file.length() else 0
    override fun openRead(): InputStream = FileInputStream(file)
    override fun openWrite(offset: Long): OutputStream {
        file.parentFile?.mkdirs()
        val out = FileOutputStream(file, true)
        val ch = out.channel
        if (ch.size() > offset) ch.truncate(offset)
        if (ch.size() < offset) { out.close(); throw IOException("cannot resume at $offset") }
        ch.position(offset)
        return out
    }
    override fun discard() { file.delete() }
}

class ReceiveException(val reason: Reason, message: String = reason.name) : IOException(message) {
    enum class Reason { CUT, HASH, SIZE, GONE, NOT_OFFARK }
}

/**
 * Downloads one offered item from another phone into a [ReceiveSink], resuming what is already there
 * (Range), checking the size and, when the sender knows it, the SHA-256 of the whole file. A wrong
 * hash discards the partial file. Network errors (the Wi-Fi dropping for a moment, the screen going
 * off) are retried with a growing wait ([RetryBackoff]), resuming each time; an attempt that brought
 * new bytes resets the count, so only a connection that stays gone ends as [ReceiveException.Reason.CUT].
 */
class ShareDownloader(
    private val client: LanHttpClient,
    private val retryDelayMs: Long = 1_500,
    private val maxRetryDelayMs: Long = 15_000,
    private val attempts: Int = ATTEMPTS,
) {

    /** Returns the SHA-256 (hex) of the received file. [progress] gets the bytes there so far. */
    suspend fun fetch(target: LanTarget, item: ShareItem, sink: ReceiveSink, progress: (Long) -> Unit = {}): String {
        require(SharePolicy.isValid(item)) { "invalid item" }
        val backoff = RetryBackoff(retryDelayMs, maxRetryDelayMs, attempts)
        while (true) {
            var first = -1L
            var last = -1L
            try {
                return once(target, item, sink) { done ->
                    if (first < 0) first = done
                    last = done
                    progress(done)
                }
            } catch (e: ReceiveException) {
                throw e
            } catch (e: IOException) {
                currentCoroutineContext().ensureActive()
                val wait = backoff.next(progressed = first >= 0 && last > first)
                    ?: throw ReceiveException(ReceiveException.Reason.CUT, e.message ?: "cut")
                delay(wait)
            }
        }
    }

    private suspend fun once(target: LanTarget, item: ShareItem, sink: ReceiveSink, progress: (Long) -> Unit): String {
        var offset = sink.size()
        if (offset > item.size) { sink.discard(); offset = 0 }
        val md = MessageDigest.getInstance("SHA-256")
        if (offset > 0) offset = hashPrefix(sink, offset, md)
        progress(offset)
        if (offset < item.size || item.size == 0L) {
            client.get(target, item.href, offset).use { r ->
                when (r.code) {
                    200 -> { if (offset > 0) { md.reset(); offset = 0 } }
                    206 -> {
                        val start = r.headers["content-range"]?.let { Regex("""bytes (\d+)-""").find(it)?.groupValues?.get(1)?.toLongOrNull() }
                        if (start != offset) throw IOException("bad range")
                    }
                    404 -> throw ReceiveException(ReceiveException.Reason.GONE)
                    416 -> { sink.discard(); throw IOException("range not satisfiable") }
                    else -> throw IOException("HTTP ${r.code}")
                }
                if (r.contentLength >= 0 && offset + r.contentLength != item.size) throw ReceiveException(ReceiveException.Reason.SIZE)
                sink.openWrite(offset).use { out ->
                    val buf = ByteArray(256 * 1024)
                    var done = offset
                    var lastReport = 0L
                    try {
                        while (done < item.size) {
                            currentCoroutineContext().ensureActive()
                            val n = r.body.read(buf, 0, minOf(buf.size.toLong(), item.size - done).toInt())
                            if (n < 0) break
                            out.write(buf, 0, n)
                            md.update(buf, 0, n)
                            done += n
                            if (done - lastReport >= 1_000_000) { progress(done); lastReport = done }
                        }
                        out.flush()
                    } finally {
                        progress(done) // also when the Wi-Fi drops mid-read: the retry knows bytes arrived
                    }
                    if (done < item.size) throw IOException("cut at $done")
                }
            }
        }
        if (sink.size() != item.size) { sink.discard(); throw ReceiveException(ReceiveException.Reason.SIZE) }
        val hex = md.digest().joinToString("") { "%02x".format(it) }
        if (item.sha256 != null && item.sha256 != hex) { sink.discard(); throw ReceiveException(ReceiveException.Reason.HASH) }
        return hex
    }

    /** Hashes the first [offset] bytes already received; returns how many were really there. */
    private suspend fun hashPrefix(sink: ReceiveSink, offset: Long, md: MessageDigest): Long {
        var read = 0L
        sink.openRead().use { input ->
            val buf = ByteArray(1024 * 1024)
            while (read < offset) {
                currentCoroutineContext().ensureActive()
                val n = input.read(buf, 0, minOf(buf.size.toLong(), offset - read).toInt())
                if (n < 0) break
                md.update(buf, 0, n)
                read += n
            }
        }
        return read
    }

    companion object {
        /** Attempts in a row without new bytes (about a minute and a half of waiting) before giving up. */
        const val ATTEMPTS = 8
    }
}
