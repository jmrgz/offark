package org.offark.app.platform

import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.speech.tts.Voice
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.withTimeoutOrNull
import java.util.Locale

/**
 * android.speech.tts with on-device voices only. The engine is bound lazily on first use
 * (package visibility: the manifest's <queries> lists the TTS_SERVICE intent) and released
 * when the app goes to the background (MainActivity / MedicalCardActivity onStop).
 */
actual object Speech {
    actual val supported: Boolean = true

    private val main = Handler(Looper.getMainLooper())
    private var tts: TextToSpeech? = null
    private var ready: CompletableDeferred<Boolean>? = null
    /** Bumped on every speak()/stop() so callbacks of older utterances are ignored. */
    @Volatile private var generation = 0
    private var current: SpeechListener? = null

    private val pending = mutableListOf<(TextToSpeech?) -> Unit>()

    /** Runs [block] with the bound engine (null if it failed), binding it first if needed. Main thread. */
    private fun withEngine(block: (TextToSpeech?) -> Unit) {
        val d = ready
        if (d != null && d.isCompleted) { block(if (d.getCompleted()) tts else null); return }
        pending += block
        if (d != null) return
        val def = CompletableDeferred<Boolean>()
        ready = def
        tts = TextToSpeech(AndroidPlatform.appContext) { status ->
            val ok = status == TextToSpeech.SUCCESS
            def.complete(ok)
            main.post {
                val t = if (ok) tts else null
                val run = pending.toList(); pending.clear()
                run.forEach { it(t) }
                if (!ok) release()
            }
        }
    }

    private suspend fun engine(): TextToSpeech? {
        val result = CompletableDeferred<TextToSpeech?>()
        main.post { withEngine { result.complete(it) } }
        return withTimeoutOrNull(5000) { result.await() }
    }

    /** Some engines report Mandarin as "cmn"; Java may report legacy codes for a few languages. */
    private fun sameLanguage(voice: Locale, lang: String): Boolean {
        val v = voice.language.lowercase()
        return v == lang || (lang == "zh" && v == "cmn") || (lang == "he" && v == "iw") || (lang == "id" && v == "in")
    }

    /** Preferred region when there are several voices (matches the phrase book wording). */
    private val preferredCountry = mapOf("pt" to "BR", "zh" to "CN", "es" to "ES", "en" to "GB", "fr" to "FR", "de" to "DE", "ar" to "SA", "sw" to "KE")

    private fun offlineVoice(t: TextToSpeech, lang: String): Voice? {
        val all = runCatching { t.voices }.getOrNull().orEmpty()
        val voices = all.filter { v ->
            sameLanguage(v.locale, lang) && !v.isNetworkConnectionRequired &&
                TextToSpeech.Engine.KEY_FEATURE_NOT_INSTALLED !in v.features.orEmpty()
        }
        val pref = preferredCountry[lang]
        return voices.sortedWith(
            compareByDescending<Voice> { pref != null && it.locale.country.equals(pref, true) }.thenByDescending { it.quality }
        ).firstOrNull()
    }

    actual suspend fun voiceStatus(lang: String): VoiceStatus {
        val t = engine() ?: return VoiceStatus.NO_ENGINE
        return if (offlineVoice(t, lang) != null) VoiceStatus.READY else VoiceStatus.MISSING
    }

    actual fun speak(chunks: List<String>, from: Int, lang: String, rate: Float, listener: SpeechListener) {
        val gen = ++generation
        current = listener
        withEngine { t -> if (gen == generation) speakNow(t, gen, chunks, from, lang, rate, listener) }
    }

    private fun speakNow(t: TextToSpeech?, gen: Int, chunks: List<String>, from: Int, lang: String, rate: Float, listener: SpeechListener) {
        if (t == null || chunks.isEmpty()) { listener.onError(); return }
        val voice = offlineVoice(t, lang)
        if (voice == null) { listener.onError(); return }
        t.voice = voice
        t.setSpeechRate(rate)
        val last = chunks.lastIndex
        t.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            private fun idx(id: String?): Int? = id?.split(':')?.takeIf { it.size == 2 && it[0] == gen.toString() }?.get(1)?.toIntOrNull()
            override fun onStart(utteranceId: String?) {
                val i = idx(utteranceId) ?: return
                main.post { if (gen == generation) listener.onChunk(i) }
            }
            override fun onDone(utteranceId: String?) {
                val i = idx(utteranceId) ?: return
                if (i == last) main.post { if (gen == generation) listener.onDone() }
            }
            @Deprecated("Deprecated in Java")
            override fun onError(utteranceId: String?) {
                idx(utteranceId) ?: return
                main.post { if (gen == generation) listener.onError() }
            }
            override fun onError(utteranceId: String?, errorCode: Int) {
                idx(utteranceId) ?: return
                main.post { if (gen == generation) listener.onError() }
            }
        })
        val max = TextToSpeech.getMaxSpeechInputLength()
        for (i in from.coerceAtLeast(0)..last) {
            val text = chunks[i].take(max)
            t.speak(text, if (i == from) TextToSpeech.QUEUE_FLUSH else TextToSpeech.QUEUE_ADD, Bundle(), "$gen:$i")
        }
    }

    actual fun stop() {
        generation++
        current = null
        runCatching { tts?.stop() }
    }

    /** Stops speaking and unbinds the engine (app in the background). */
    fun release() {
        current?.let { l -> main.post { l.onInterrupted() } }
        current = null
        stop()
        if (ready?.isCompleted == false) return // still binding; keep it (pending callbacks)
        runCatching { tts?.shutdown() }
        tts = null
        ready = null
    }

    actual fun openSettings(): Boolean = runCatching {
        AndroidPlatform.appContext.startActivity(
            Intent("com.android.settings.TTS_SETTINGS").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        )
        true
    }.getOrDefault(false)
}
