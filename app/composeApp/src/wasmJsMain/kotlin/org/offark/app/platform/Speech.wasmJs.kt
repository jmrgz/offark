@file:OptIn(ExperimentalWasmJsInterop::class)

package org.offark.app.platform

import kotlinx.coroutines.await
import kotlin.js.Promise

/*
 * Browser preview: Web Speech API (speechSynthesis), local voices only (localService = true), so
 * the text is not sent to an online voice. Hidden when the browser has no speechSynthesis.
 */
private fun jsHasSpeech(): Boolean = js("(typeof window !== 'undefined' && 'speechSynthesis' in window && 'SpeechSynthesisUtterance' in window)")

/** Resolves with 1 if a local voice for [lang] exists, 0 otherwise (waits up to 1.5 s for the voice list). */
private fun jsHasLocalVoice(lang: String): Promise<JsAny?> = js(
    """
    new Promise((resolve) => {
      try {
        const s = window.speechSynthesis;
        const check = () => s.getVoices().some(v => v.localService && (v.lang || '').toLowerCase().split(/[-_]/)[0] === lang);
        if (s.getVoices().length > 0) { resolve(check() ? 1 : 0); return; }
        let done = false;
        const fin = () => { if (!done) { done = true; resolve(check() ? 1 : 0); } };
        s.addEventListener('voiceschanged', fin, { once: true });
        setTimeout(fin, 1500);
      } catch (e) { resolve(0); }
    })
    """
)

private fun jsSpeakChunk(text: String, lang: String, rate: Double, gen: Int, index: Int, last: Boolean): Unit = js(
    """{ try {
      const s = window.speechSynthesis;
      const v = s.getVoices().find(v => v.localService && (v.lang || '').toLowerCase().split(/[-_]/)[0] === lang);
      const u = new SpeechSynthesisUtterance(text);
      if (v) u.voice = v;
      u.lang = v ? v.lang : lang;
      u.rate = rate;
      const st = window.__oaSpeech = window.__oaSpeech || {};
      u.onstart = () => { if (st.gen === gen) st.index = index; };
      u.onend = () => { if (st.gen === gen && last) st.done = true; };
      u.onerror = (e) => { if (st.gen === gen && e.error !== 'interrupted' && e.error !== 'canceled') st.error = true; };
      s.speak(u);
    } catch (e) { const st = window.__oaSpeech = window.__oaSpeech || {}; st.error = true; } }"""
)

private fun jsSpeechReset(gen: Int): Unit = js(
    "{ try { window.speechSynthesis.cancel(); } catch (e) {} window.__oaSpeech = { gen: gen, index: -1, done: false, error: false }; }"
)

private fun jsSpeechIndex(): Int = js("((window.__oaSpeech && window.__oaSpeech.index) ?? -1)")
private fun jsSpeechDone(): Boolean = js("!!(window.__oaSpeech && window.__oaSpeech.done)")
private fun jsSpeechError(): Boolean = js("!!(window.__oaSpeech && window.__oaSpeech.error)")
private fun jsSetInterval(ms: Int, f: () -> Unit): Int = js("setInterval(f, ms)")
private fun jsClearInterval(id: Int): Unit = js("clearInterval(id)")

actual object Speech {
    actual val supported: Boolean = jsHasSpeech()
    private var generation = 0
    private var timer = -1

    actual suspend fun voiceStatus(lang: String): VoiceStatus {
        if (!supported) return VoiceStatus.NO_ENGINE
        val r = jsHasLocalVoice(lang).await<JsAny?>()
        return if (r?.toString() == "1") VoiceStatus.READY else VoiceStatus.MISSING
    }

    actual fun speak(chunks: List<String>, from: Int, lang: String, rate: Float, listener: SpeechListener) {
        if (!supported) { listener.onError(); return }
        val gen = ++generation
        clearTimer()
        jsSpeechReset(gen)
        val start = from.coerceAtLeast(0)
        for (i in start..chunks.lastIndex) jsSpeakChunk(chunks[i], lang, rate.toDouble(), gen, i, i == chunks.lastIndex)
        // Callbacks are polled: utterance events only write to a small JS state object.
        var lastIndex = -1
        timer = jsSetInterval(200) {
            if (gen != generation) return@jsSetInterval
            val idx = jsSpeechIndex()
            if (idx != lastIndex && idx >= 0) { lastIndex = idx; listener.onChunk(idx) }
            when {
                jsSpeechError() -> { clearTimer(); listener.onError() }
                jsSpeechDone() -> { clearTimer(); listener.onDone() }
            }
        }
    }

    private fun clearTimer() { if (timer >= 0) { jsClearInterval(timer); timer = -1 } }

    actual fun stop() {
        generation++
        clearTimer()
        jsSpeechReset(generation)
    }

    actual fun openSettings(): Boolean = false
}
