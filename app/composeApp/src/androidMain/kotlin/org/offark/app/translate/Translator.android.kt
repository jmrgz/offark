package org.offark.app.translate

import android.os.Build
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.offark.app.platform.AndroidPlatform
import java.io.File

/**
 * JNI bridge to liboffark_translate.so (native/bergamot-android: bergamot-translator, MPL-2.0, unmodified,
 * plus OffArk's small C++ glue). Only arm64-v8a has the library, built for Android 9+ (API 28: iconv and glob,
 * used by bergamot's file-path library, appear in API 28); on older or other phones the tool says so.
 */
internal object BergamotNative {
    @JvmStatic external fun load(config: String): Long
    @JvmStatic external fun translate(model: Long, second: Long, text: String): String
    @JvmStatic external fun free(model: Long)
}

actual object Translator {
    private const val LIB = "offark_translate"

    actual val supported: Boolean by lazy {
        Build.VERSION.SDK_INT >= 28 && "arm64-v8a" in Build.SUPPORTED_ABIS && runCatching { System.loadLibrary(LIB) }.isSuccess
    }

    /** One thread for the engine: loading and translating never run at the same time. */
    @OptIn(ExperimentalCoroutinesApi::class)
    private val engine = Dispatchers.IO.limitedParallelism(1)

    /** Loaded directions by key ("es-en"), at most two (a pivot needs both). */
    private val loaded = LinkedHashMap<String, Pair<MtDirection, Long>>()

    private fun root() = File(AndroidPlatform.appContext.filesDir, "drive/" + MtModels.ROOT)

    actual suspend fun installed(): List<MtDirection> = withContext(Dispatchers.IO) {
        val r = root()
        if (!r.isDirectory) return@withContext emptyList()
        // Only complete files (a copy in progress is still *.part).
        MtModels.directions(r.walkTopDown().filter { it.isFile && !it.name.endsWith(".part") }.map { it.absolutePath }.toList())
    }

    actual suspend fun translate(from: String, to: String, text: String): TranslateOutcome {
        if (!supported) return TranslateOutcome.Unsupported
        val route = MtModels.route(installed(), from, to) ?: return TranslateOutcome.NotInstalled
        val input = text.trim().take(MtModels.MAX_CHARS)
        if (input.isEmpty()) return TranslateOutcome.Done("", 0, route.size > 1)
        return withContext(engine) {
            try {
                val handles = route.map { handle(it, keep = route.map { d -> d.key }.toSet()) }
                val t0 = System.nanoTime()
                val out = BergamotNative.translate(handles[0], handles.getOrElse(1) { 0L }, input)
                TranslateOutcome.Done(out, (System.nanoTime() - t0) / 1_000_000, route.size > 1)
            } catch (e: Throwable) {
                if (e is OutOfMemoryError) releaseNow()
                TranslateOutcome.Failed(e.message ?: e.javaClass.simpleName)
            }
        }
    }

    /** The native model for [d], loading it (and freeing the ones not in [keep]) if needed. */
    private fun handle(d: MtDirection, keep: Set<String>): Long {
        loaded[d.key]?.let { (dir, h) -> if (dir == d) return h }
        loaded.keys.filter { it !in keep || it == d.key }.forEach { k -> loaded.remove(k)?.let { BergamotNative.free(it.second) } }
        val h = BergamotNative.load(MtModels.config(d))
        if (h == 0L) throw IllegalStateException("model not loaded")
        loaded[d.key] = d to h
        return h
    }

    private fun releaseNow() {
        loaded.values.forEach { runCatching { BergamotNative.free(it.second) } }
        loaded.clear()
    }

    actual fun release() {
        if (!supported) return
        CoroutineScope(engine).launch { releaseNow() }
    }

    actual suspend fun remove(a: String, b: String) {
        withContext(engine) {
            releaseNow()
            listOf("$a-$b", "$b-$a").forEach { File(root(), it).deleteRecursively() }
        }
    }
}
