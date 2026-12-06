package org.offark.app.llm

import android.app.ActivityManager
import android.content.Context
import android.os.Build
import android.os.PowerManager
import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.offark.app.platform.AndroidPlatform
import java.io.File
import java.util.concurrent.Executors

/**
 * JNI bridge to liboffark_llm.so (native/llama-android: llama.cpp, MIT, unmodified, plus OffArk's small C++
 * glue), in every build (src/androidMain/jniLibs, arm64-v8a, Android 9+); elsewhere [LocalLlm.supported] is
 * false. The engine never opens a network connection.
 */
internal object LlamaNative {
    /** Receives each piece of the answer (raw UTF-8). Return false to stop. Called from native code. */
    fun interface Sink {
        fun onPiece(bytes: ByteArray): Boolean
    }

    @JvmStatic external fun init(backendDir: String): Int
    @JvmStatic external fun load(path: String, nCtx: Int, nThreads: Int): Long
    @JvmStatic external fun generate(handle: Long, system: String, user: String, maxTokens: Int, temperature: Float, topP: Float, seed: Int, sink: Sink): Int
    @JvmStatic external fun cancel(handle: Long)
    @JvmStatic external fun free(handle: Long)
    @JvmStatic external fun lastError(): String

    // offark_llm.h, OffarkLlmStatus
    const val DONE = 0
    const val CANCELLED = 1
    const val TOO_LONG = 2
}

actual object LocalLlm {
    private const val TAG = "OffArkLlm"
    private const val LIB = "offark_llm"

    private val ctx: Context get() = AndroidPlatform.appContext

    actual val supported: Boolean by lazy {
        Build.VERSION.SDK_INT >= 28 && "arm64-v8a" in Build.SUPPORTED_ABIS && runCatching {
            System.loadLibrary(LIB)
            // The CPU variants (libggml-cpu-*.so) are loaded by ggml from the app's native library folder.
            LlamaNative.init(ctx.applicationInfo.nativeLibraryDir) > 0
        }.onFailure { if (it !is UnsatisfiedLinkError) Log.w(TAG, "engine not available", it) }.getOrDefault(false)
    }

    /** One thread for the engine: loading, generating and freeing never overlap, and native state stays on it. */
    private val engine = Executors.newSingleThreadExecutor { r -> Thread(r, "offark-llm") }.asCoroutineDispatcher()

    @Volatile private var loaded: Pair<String, Long>? = null
    /** Open file of a model read from the packs (kept open while it is loaded: the engine maps it). */
    private var packFile: android.os.ParcelFileDescriptor? = null
    @Volatile private var running = 0L
    @Volatile private var stopReason: LlmError? = null

    private fun memoryInfo(): ActivityManager.MemoryInfo? = runCatching {
        ActivityManager.MemoryInfo().also { ctx.getSystemService(ActivityManager::class.java).getMemoryInfo(it) }
    }.getOrNull()

    actual fun totalRamMb(): Long = (memoryInfo()?.totalMem ?: 0L) / (1024 * 1024)
    private fun availRamMb(): Long = (memoryInfo()?.availMem ?: 0L) / (1024 * 1024)

    /** Android 10+: the system says the phone is hot enough to throttle hard (SEVERE or worse). */
    private fun tooHot(): Boolean = Build.VERSION.SDK_INT >= 29 && runCatching {
        ctx.getSystemService(PowerManager::class.java).currentThermalStatus >= PowerManager.THERMAL_STATUS_SEVERE
    }.getOrDefault(false)

    private fun root() = File(ctx.filesDir, "drive")

    actual suspend fun installed(specs: List<LlmModelSpec>): List<InstalledModel> = withContext(Dispatchers.IO) {
        val r = root()
        if (!r.isDirectory) return@withContext emptyList()
        r.walkTopDown().maxDepth(4)
            .filter { it.isFile && it.name.endsWith(".gguf", ignoreCase = true) }
            .mapNotNull { f -> LlmModels.identify(f.name, f.length(), specs)?.let { InstalledModel(f.absolutePath, it) } }
            .toList()
    }

    actual suspend fun generate(installed: List<InstalledModel>, prompt: LlmPrompt, onText: (String) -> Unit): LlmOutcome {
        if (!supported) return LlmOutcome.Failed(LlmError.UNSUPPORTED)
        if (installed.isEmpty()) return LlmOutcome.Failed(LlmError.NO_MODEL)
        if (tooHot()) return LlmOutcome.Failed(LlmError.TOO_HOT)
        val total = totalRamMb()
        // The model already in memory needs no more free RAM.
        val current = loaded?.first
        val model = LlmModels.ranked(installed, total).firstOrNull()?.takeIf { it.path == current }
            ?: LlmModels.pick(installed, total, availRamMb()).let { (m, fit) ->
                m ?: return LlmOutcome.Failed(if (fit == RamFit.TOO_SMALL) LlmError.PHONE_TOO_SMALL else LlmError.LOW_MEMORY)
            }
        stopReason = null
        val t0 = System.currentTimeMillis()
        val watch = LlmWatch(t0, prompt.system.length + prompt.user.length)
        val text = StringBuilder()
        val utf8 = Utf8Stream()
        var pieces = 0
        return coroutineScope {
            // Watchdog: too slow, too hot, or the screen went away (this coroutine cancelled) -> stop the engine.
            val monitor = launch(Dispatchers.Default) {
                try {
                    while (isActive) {
                        delay(2_000)
                        val now = System.currentTimeMillis()
                        val reason = when {
                            tooHot() -> LlmError.TOO_HOT
                            synchronized(watch) { watch.tooSlow(now) } -> LlmError.TOO_SLOW
                            else -> null
                        }
                        if (reason != null) { stopReason = reason; cancelRunning(); break }
                    }
                } finally {
                    cancelRunning()
                }
            }
            val result = withContext(engine) {
                val handle = try {
                    handleFor(model)
                } catch (e: OutOfMemoryError) {
                    releaseNow()
                    return@withContext LlmOutcome.Failed(LlmError.LOW_MEMORY, e.message ?: "")
                }
                if (handle == 0L) {
                    val err = LlamaNative.lastError()
                    Log.w(TAG, "load failed (${if (LlmSources.isDrive(model)) "packs" else "phone"}): $err")
                    return@withContext LlmOutcome.Failed(if ("memory" in err) LlmError.LOW_MEMORY else LlmError.LOAD_FAILED, err)
                }
                running = handle
                val status = try {
                    LlamaNative.generate(
                        handle, prompt.system, prompt.user, prompt.maxTokens,
                        LlmPromptBuilder.TEMPERATURE, LlmPromptBuilder.TOP_P, 42,
                    ) { bytes ->
                        val s = utf8.feed(bytes)
                        if (s.isNotEmpty()) {
                            text.append(s)
                            onText(text.toString())
                        }
                        pieces++
                        synchronized(watch) { watch.onPiece(System.currentTimeMillis()) }
                        stopReason == null
                    }
                } finally {
                    running = 0L
                }
                val err = LlamaNative.lastError()
                text.append(utf8.finish())
                val millis = System.currentTimeMillis() - t0
                val reason = stopReason
                when {
                    reason != null && reason != LlmError.FAILED -> LlmOutcome.Failed(reason, err, text.toString())
                    status == LlamaNative.DONE -> LlmOutcome.Done(text.toString(), stopped = false, millis = millis, pieces = pieces)
                    status == LlamaNative.CANCELLED -> LlmOutcome.Done(text.toString(), stopped = true, millis = millis, pieces = pieces)
                    status == LlamaNative.TOO_LONG -> LlmOutcome.Failed(LlmError.TOO_LONG, err)
                    else -> LlmOutcome.Failed(if ("memory" in err) LlmError.LOW_MEMORY else LlmError.FAILED, err, text.toString())
                }
            }
            monitor.cancel()
            result
        }
    }

    /** The native handle for [model], loading it (and freeing any other) if needed. Engine thread only. */
    private fun handleFor(model: InstalledModel): Long {
        loaded?.let { (path, h) -> if (path == model.path) return h }
        releaseNow()
        val threads = LlmModels.threads(Runtime.getRuntime().availableProcessors())
        // A model in the packs is read where it is (SD card, pendrive, phone storage) through the packs folder:
        // the engine opens /proc/self/fd/<n> of the file Android gave us, no copy to the phone.
        val path = if (LlmSources.isDrive(model)) {
            val fd = org.offark.app.platform.UsbDrive.openDriveFile(model.path.removePrefix(LlmSources.DRIVE)) ?: return 0L
            packFile = fd
            "/proc/self/fd/${fd.fd}"
        } else model.path
        val h = LlamaNative.load(path, LlmModels.contextTokens(model.spec), threads)
        if (h != 0L) loaded = model.path to h else closePackFile()
        return h
    }

    private fun cancelRunning() {
        val h = running
        if (h != 0L) LlamaNative.cancel(h)
    }

    private fun releaseNow() {
        loaded?.let { (_, h) -> runCatching { LlamaNative.free(h) } }
        loaded = null
        closePackFile()
    }

    private fun closePackFile() {
        packFile?.let { runCatching { it.close() } }
        packFile = null
    }

    actual fun stop() {
        if (!supported) return
        cancelRunning()
    }

    actual fun release() {
        if (!supported) return
        cancelRunning()
        // Queued behind a running generation, which the line above has just stopped.
        engine.executor.execute { releaseNow() }
    }
}
