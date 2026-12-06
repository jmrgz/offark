package org.offark.app.zim

import androidx.compose.runtime.mutableStateMapOf
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.offark.app.data.DriveState
import org.offark.app.platform.KeyValueStore
import kotlin.time.TimeSource

/*
 * Background builds of the libraries' full-text indexes (F44 phase C). The Android foreground service
 * (ZimTextService) or, when Android does not allow one, a system job (ZimTextJobService) runs [ZimTextJobs.runQueue].
 * What the user asked for is saved (ZimTextResume.Pending) so it continues by itself after the app is
 * closed or the phone restarts; only an explicit Pause, the end of the build or removing the library forget it.
 */

enum class ZimTextJobStatus {
    QUEUED, WAITING_CHARGER, WAITING_BATTERY, WAITING_DRIVE,
    /** Stopped by Android (daily limit, end of a background window): continues by itself later. */
    WAITING_LATER,
    RUNNING,
    /** Paused by the user: does not continue by itself. */
    PAUSED,
    FAILED, NO_SPACE, DONE,
}

data class ZimTextJobState(
    val status: ZimTextJobStatus,
    val progress: Float = 0f,
    val chargingOnly: Boolean = false,
    val title: String = "",
    val message: String = "",
)

object ZimTextJobs {
    /** Builds by library id; Compose state (the library card and the notification read it). */
    val states = mutableStateMapOf<String, ZimTextJobState>()

    private class Request(val bookId: String, val chargingOnly: Boolean)
    private enum class Stop { USER, SYSTEM }

    private const val KEY_PENDING = "zimtext.pending"
    private val queue = ArrayList<Request>()
    private val lock = Mutex()
    /** Only one runner at a time (the service or the background job). */
    private val runLock = Mutex()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    @kotlin.concurrent.Volatile private var stopCurrent: Stop? = null
    @kotlin.concurrent.Volatile private var holdAll = false
    @kotlin.concurrent.Volatile var running: String? = null; private set
    private var watcher: Job? = null

    /** Rough phone speed (seconds per MB of ZIM); measured ~4x slower than the PC builder. */
    const val PHONE_SECONDS_PER_MB = 1.6
    /** Index size as a fraction of the ZIM (measured 10-16 %). */
    const val INDEX_FRACTION = 0.16

    fun estimateMinutes(zimBytes: Long): Int = maxOf(1, (zimBytes / 1_000_000.0 * PHONE_SECONDS_PER_MB / 60).toInt() + 1)
    /** Battery estimate in %: one core busy, ~0.25 % per minute on a typical phone. */
    fun estimateBatteryPercent(zimBytes: Long): Int = maxOf(1, (estimateMinutes(zimBytes) * 0.25).toInt())
    /** Space needed while building: segments plus the final index. */
    fun estimateSpace(zimBytes: Long): Long = (zimBytes * INDEX_FRACTION * 2.2).toLong()

    // ------------------------------------------------------------------ saved builds
    /** Builds the user asked for that are not finished (saved: they survive a restart). */
    fun pending(): List<ZimTextResume.Pending> =
        if (!ZimTextPlatform.supported) emptyList() else ZimTextResume.decode(runCatching { KeyValueStore.get(KEY_PENDING) }.getOrNull())

    /** Builds the user paused (under [lock]); a new [request] clears it. Covers a pause while the library is still being opened. */
    private val pausedIds = HashSet<String>()

    private fun savePending(list: List<ZimTextResume.Pending>) {
        runCatching { KeyValueStore.put(KEY_PENDING, if (list.isEmpty()) null else ZimTextResume.encode(list)) }
    }

    private fun forgetPending(bookId: String) = savePending(ZimTextResume.remove(pending(), bookId))

    private fun keepProgress(bookId: String, progress: Float) {
        val list = pending()
        list.firstOrNull { it.bookId == bookId }?.let { savePending(ZimTextResume.upsert(list, it.copy(progress = progress))) }
    }

    private fun statusOf(d: ZimTextResume.Decision): ZimTextJobStatus = when (d) {
        ZimTextResume.Decision.Run -> ZimTextJobStatus.QUEUED
        is ZimTextResume.Decision.Later -> when (d.wait) {
            ZimTextResume.Wait.CHARGER -> ZimTextJobStatus.WAITING_CHARGER
            ZimTextResume.Wait.BATTERY -> ZimTextJobStatus.WAITING_BATTERY
            ZimTextResume.Wait.DRIVE -> ZimTextJobStatus.WAITING_DRIVE
        }
        ZimTextResume.Decision.Forget -> ZimTextJobStatus.FAILED
    }

    private fun runnable(r: Request, charging: Boolean, battery: Int) =
        ZimTextResume.decide(ZimTextResume.Pending(r.bookId, r.chargingOnly), ZimTextResume.Presence.PRESENT, charging, battery) ==
            ZimTextResume.Decision.Run

    // ------------------------------------------------------------------ what the user does
    /** Asks for [book]'s index to be built in the background (saved: it continues by itself after a restart). */
    fun request(book: ZimBook, chargingOnly: Boolean) {
        scope.launch {
            val progress = ZimTextSearch.partial(book) ?: 0f
            lock.withLock {
                queue.removeAll { it.bookId == book.id }
                queue += Request(book.id, chargingOnly)
                pausedIds -= book.id
                savePending(ZimTextResume.upsert(pending(), ZimTextResume.Pending(book.id, chargingOnly, book.title, book.location.key, progress)))
            }
            val d = ZimTextResume.decide(
                ZimTextResume.Pending(book.id, chargingOnly), ZimTextResume.Presence.PRESENT,
                ZimTextPlatform.isCharging(), ZimTextPlatform.batteryPercent(),
            )
            states[book.id] = ZimTextJobState(statusOf(d), progress, chargingOnly, book.title)
            startOrSchedule()
        }
    }

    /** Stops [bookId]'s build, keeping what is done. It does NOT continue by itself (the user taps Continue). */
    fun pause(bookId: String) {
        scope.launch {
            lock.withLock {
                queue.removeAll { it.bookId == bookId }
                forgetPending(bookId)
                pausedIds += bookId
            }
            if (running == bookId) stopCurrent = Stop.USER
            else states[bookId]?.let { states[bookId] = it.copy(status = ZimTextJobStatus.PAUSED) }
            sync()
        }
    }

    /**
     * Android stops the work (Android 15 daily limit, end of a background job window): stop now, keep
     * everything pending; it continues by itself later.
     */
    fun holdAll() {
        holdAll = true
        if (running != null) stopCurrent = Stop.SYSTEM
    }

    /** A new run is starting (service started, job window opened): Android's earlier stop no longer applies. */
    fun clearHold() { holdAll = false }

    // ------------------------------------------------------------------ continuing by itself
    /**
     * Looks at the saved builds again: forgets those whose library was removed, queues those that can
     * run now and marks the others as waiting (charger, battery, USB drive). True if something can run now.
     */
    suspend fun refreshPending(): Boolean {
        if (!ZimTextPlatform.supported) return false
        if (pending().isEmpty()) return hasRunnable()
        // The USB drive may have been plugged in since the last look.
        if (!DriveState.live) runCatching { DriveState.refresh() }
        val books = runCatching { ZimLibrary.books() }.getOrDefault(emptyList())
        val charging = ZimTextPlatform.isCharging()
        val battery = ZimTextPlatform.batteryPercent()
        lock.withLock {
            var list = pending()
            for (p in list) {
                if (p.bookId == running) continue
                val book = books.firstOrNull { it.id == p.bookId }
                when (val d = ZimTextResume.decide(p, ZimTextResume.presence(book != null, DriveState.status), charging, battery)) {
                    ZimTextResume.Decision.Forget -> {
                        list = ZimTextResume.remove(list, p.bookId)
                        queue.removeAll { it.bookId == p.bookId }
                        states.remove(p.bookId)
                    }
                    else -> {
                        val waitDrive = d == ZimTextResume.Decision.Later(ZimTextResume.Wait.DRIVE)
                        if (waitDrive) queue.removeAll { it.bookId == p.bookId }
                        else if (queue.none { it.bookId == p.bookId }) queue += Request(p.bookId, p.chargingOnly)
                        val progress = book?.let { ZimTextSearch.partial(it) } ?: states[p.bookId]?.progress ?: p.progress
                        states[p.bookId] = ZimTextJobState(statusOf(d), progress, p.chargingOnly, book?.title ?: p.title)
                    }
                }
            }
            savePending(list)
        }
        return hasRunnable()
    }

    /** The app came to the screen, the phone restarted, a USB drive was mounted…: continue what can continue. */
    suspend fun resume() {
        if (!ZimTextPlatform.supported || pending().isEmpty()) return
        refreshPending()
        startOrSchedule()
    }

    /** The set of libraries changed (drive plugged in, copy made…): a build waiting for its drive may continue. */
    fun onLibrariesChanged() {
        if (states.values.none { it.status == ZimTextJobStatus.WAITING_DRIVE }) return
        scope.launch { runCatching { resume() } }
    }

    /** Starts the service if something can run and Android allows it; otherwise leaves it to the system job. */
    private suspend fun startOrSchedule() {
        val canRun = running == null && hasRunnable()
        val started = canRun && ZimTextPlatform.foregroundAllowed() && ZimTextPlatform.startService()
        sync(busy = started)
        watchCharger()
    }

    /** Waiting for the charger or the battery while the app is alive: look every 30 s. */
    private fun watchCharger() {
        if (watcher?.isActive == true) return
        watcher = scope.launch {
            while (lock.withLock { queue.isNotEmpty() }) {
                delay(30_000)
                if (running == null && hasRunnable()) {
                    sync(busy = ZimTextPlatform.foregroundAllowed() && ZimTextPlatform.startService())
                }
            }
        }
    }

    /**
     * Keeps the system job in step with the saved builds: scheduled (charging or battery-not-low,
     * maybe delayed) while something is pending, cancelled when nothing is.
     */
    fun sync(busy: Boolean = running != null) {
        if (!ZimTextPlatform.supported) return
        val list = pending()
        val decisions = list.map { p ->
            when (states[p.bookId]?.status) {
                ZimTextJobStatus.WAITING_DRIVE -> ZimTextResume.Decision.Later(ZimTextResume.Wait.DRIVE)
                ZimTextJobStatus.WAITING_BATTERY -> ZimTextResume.Decision.Later(ZimTextResume.Wait.BATTERY)
                ZimTextJobStatus.WAITING_CHARGER -> ZimTextResume.Decision.Later(ZimTextResume.Wait.CHARGER)
                else -> ZimTextResume.Decision.Run
            }
        }
        // Something is building in this process: the job is only a safety net if the process is killed.
        val plan = ZimTextResume.plan(list, decisions)?.let { if (busy) it.copy(delayMs = maxOf(it.delayMs, 15 * 60_000L)) else it }
        runCatching { ZimTextPlatform.scheduleResume(plan) }
    }

    // ------------------------------------------------------------------ running
    /** Something in the queue can run now. */
    suspend fun hasRunnable(): Boolean {
        val charging = ZimTextPlatform.isCharging()
        val battery = ZimTextPlatform.batteryPercent()
        return lock.withLock { queue.any { runnable(it, charging, battery) } }
    }

    /**
     * Runs queued builds one after another; returns when nothing can run now or Android asked to stop.
     * False if another runner (service or job) is already at it, or Android asked to stop (holdAll). Called by the service and the job.
     */
    suspend fun runQueue(): Boolean {
        if (!runLock.tryLock()) return false
        try {
            while (!holdAll) {
                val charging = ZimTextPlatform.isCharging()
                val battery = ZimTextPlatform.batteryPercent()
                val req = lock.withLock { queue.firstOrNull { runnable(it, charging, battery) }?.also { queue.remove(it) } }
                if (req == null) {
                    lock.withLock { queue.toList() }.forEach { r ->
                        val d = ZimTextResume.decide(ZimTextResume.Pending(r.bookId, r.chargingOnly), ZimTextResume.Presence.PRESENT, charging, battery)
                        states[r.bookId]?.let { states[r.bookId] = it.copy(status = statusOf(d)) }
                    }
                    break
                }
                runOne(req)
            }
            // Android asked to stop: what had not started yet also continues later.
            if (holdAll) for ((k, v) in states.toMap()) if (v.status == ZimTextJobStatus.QUEUED) states[k] = v.copy(status = ZimTextJobStatus.WAITING_LATER)
            // Held: false, so the callers' "while (runQueue() && hasRunnable())" loops end (the stopped build
            // is back in the queue, so hasRunnable() stays true and the loop would spin without suspending).
            return !holdAll
        } finally {
            runLock.unlock()
        }
    }

    private suspend fun runOne(req: Request) = withContext(Dispatchers.Default) {
        val book = ZimLibrary.books().firstOrNull { it.id == req.bookId }
        if (book == null) {
            waitForDriveOrForget(req, null)
            return@withContext
        }
        val dir = ZimTextPlatform.workDir(book)
        val free = ZimTextPlatform.freeBytes()
        if (dir == null || (free >= 0 && free < estimateSpace(book.location.size) / 2)) {
            lock.withLock { forgetPending(book.id) }
            states[book.id] = ZimTextJobState(ZimTextJobStatus.NO_SPACE, chargingOnly = req.chargingOnly, title = book.title)
            return@withContext
        }
        // A private reader for the build: its cluster cache does not disturb the article viewer.
        val src = ZimPlatform.open(book.location)
        val zim = src?.let { runCatching { ZimFile.open(it, ZimPlatform.codecs) }.getOrNull() }
        if (src == null || zim == null) {
            runCatching { src?.close() }
            if (!waitForDriveOrForget(req, book)) {
                lock.withLock { forgetPending(book.id) }
                states[book.id] = ZimTextJobState(ZimTextJobStatus.FAILED, chargingOnly = req.chargingOnly, title = book.title, message = "open")
            }
            return@withContext
        }
        running = book.id
        stopCurrent = if (holdAll) Stop.SYSTEM else null
        // Paused while the library was being opened (running was still null then): don't start it.
        if (lock.withLock { book.id in pausedIds }) stopCurrent = Stop.USER
        var lastCheck = TimeSource.Monotonic.markNow()
        var lastUpdate = TimeSource.Monotonic.markNow()
        var waitFor: ZimTextResume.Wait? = null
        val probe = ByteArray(1)
        val st = ZimTextJobState(ZimTextJobStatus.RUNNING, ZimTextSearch.partial(book) ?: 0f, req.chargingOnly, book.title)
        states[book.id] = st
        val result = try {
            ZimTextBuilder(
                zim, ZimTextLang.of(book.language), dir, ZimTextPlatform.memoryBudget(),
                cancelled = {
                    if (waitFor == null && lastCheck.elapsedNow().inWholeSeconds >= 5) {
                        lastCheck = TimeSource.Monotonic.markNow()
                        waitFor = ZimTextResume.stopReason(req.chargingOnly, ZimTextPlatform.isCharging(), ZimTextPlatform.batteryPercent())
                        // The USB drive was unplugged: stop before every read fails (the builder would skip those articles).
                        if (waitFor == null && runCatching { src.readAt(src.size - 1, probe, 0, 1) }.getOrDefault(-1) < 0) waitFor = ZimTextResume.Wait.DRIVE
                    }
                    stopCurrent != null || waitFor != null
                },
                progress = { p ->
                    if (lastUpdate.elapsedNow().inWholeMilliseconds >= 500 || p.phase == ZimTextPhase.DONE) {
                        lastUpdate = TimeSource.Monotonic.markNow()
                        states[book.id] = st.copy(progress = p.overall)
                    }
                },
            ).build()
        } finally {
            zim.close()
            running = null
        }
        when (result) {
            is ZimTextBuildResult.Done -> {
                runCatching { ZimTextPlatform.install(book, dir) }
                ZimTextSearch.reload(book)
                lock.withLock { forgetPending(book.id) }
                states[book.id] = ZimTextJobState(ZimTextJobStatus.DONE, 1f, req.chargingOnly, book.title)
            }
            is ZimTextBuildResult.Cancelled -> {
                val f = if (result.articlesTotal > 0) 0.01f + 0.89f * result.articlesDone / result.articlesTotal else 0f
                val wait = waitFor
                when {
                    stopCurrent == Stop.USER -> states[book.id] = ZimTextJobState(ZimTextJobStatus.PAUSED, f, req.chargingOnly, book.title)
                    wait == ZimTextResume.Wait.DRIVE -> {
                        lock.withLock { keepProgress(book.id, f) }
                        runCatching { DriveState.refresh() }
                        runCatching { ZimLibrary.reset() }
                        states[book.id] = ZimTextJobState(ZimTextJobStatus.WAITING_DRIVE, f, req.chargingOnly, book.title)
                    }
                    else -> {
                        lock.withLock {
                            keepProgress(book.id, f)
                            if (queue.none { it.bookId == req.bookId }) queue.add(0, req)
                        }
                        val status = when (wait) {
                            ZimTextResume.Wait.CHARGER -> ZimTextJobStatus.WAITING_CHARGER
                            ZimTextResume.Wait.BATTERY -> ZimTextJobStatus.WAITING_BATTERY
                            else -> ZimTextJobStatus.WAITING_LATER
                        }
                        states[book.id] = ZimTextJobState(status, f, req.chargingOnly, book.title)
                    }
                }
                stopCurrent = null
                ZimTextSearch.refresh(listOf(book))
            }
            is ZimTextBuildResult.Failed -> {
                if (!waitForDriveOrForget(req, book)) {
                    lock.withLock { forgetPending(book.id) }
                    states[book.id] = ZimTextJobState(ZimTextJobStatus.FAILED, chargingOnly = req.chargingOnly, title = book.title, message = result.reason)
                }
            }
        }
    }

    /**
     * The library could not be found or read. If its USB drive is away, wait for it (true); if the
     * library was removed, forget the build (true); false = a real failure.
     */
    private suspend fun waitForDriveOrForget(req: Request, book: ZimBook?): Boolean {
        val onDrive = book == null || book.location.key.startsWith("saf:")
        if (!onDrive) return false
        runCatching { DriveState.refresh() }
        if (book != null && DriveState.live) return false
        val saved = pending().firstOrNull { it.bookId == req.bookId }
        if (book == null && saved == null) { states.remove(req.bookId); return true } // paused meanwhile
        // Not open before: the drive may have just been plugged in (the library list follows the drive state).
        val found = book == null && runCatching { ZimLibrary.books().any { it.id == req.bookId } }.getOrDefault(false)
        if (found) {
            lock.withLock { if (queue.none { it.bookId == req.bookId }) queue.add(req) }
            return true
        }
        val presence = ZimTextResume.presence(found = false, drive = DriveState.status)
        if (presence == ZimTextResume.Presence.REMOVED) {
            lock.withLock { forgetPending(req.bookId) }
            states.remove(req.bookId)
        } else {
            runCatching { ZimLibrary.reset() }
            val old = states[req.bookId]
            states[req.bookId] = ZimTextJobState(
                ZimTextJobStatus.WAITING_DRIVE, old?.progress ?: saved?.progress ?: 0f, req.chargingOnly, book?.title ?: saved?.title ?: old?.title.orEmpty(),
            )
        }
        return true
    }
}
