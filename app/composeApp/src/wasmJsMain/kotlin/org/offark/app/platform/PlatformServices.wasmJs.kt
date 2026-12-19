@file:OptIn(ExperimentalWasmJsInterop::class)

package org.offark.app.platform

private fun jsNow(): Double = js("Date.now()")
private fun jsTzOffsetMinutes(): Int = js("new Date().getTimezoneOffset()")
private fun jsTzOffsetAt(ms: Double): Int = js("new Date(ms).getTimezoneOffset()")
private fun jsFormatDateTime(ms: Double, lang: String): String =
    js("new Date(ms).toLocaleString(lang, { dateStyle: 'short', timeStyle: 'short' })")
private fun jsFormatDate(ms: Double, lang: String): String =
    js("new Date(ms).toLocaleDateString(lang, { weekday: 'short', day: 'numeric', month: 'short', year: 'numeric' })")
private fun jsFormatTime(ms: Double, lang: String): String =
    js("new Date(ms).toLocaleTimeString(lang, { hour: '2-digit', minute: '2-digit' })")
private fun jsRegion(): String? = js(
    """(() => { try {
        const ls = (navigator.languages && navigator.languages.length) ? navigator.languages : [navigator.language];
        const l = ls.find(x => x && x.indexOf('-') > 0);
        return l ? l.split('-').pop() : null;
      } catch (e) { return null; } })()"""
)
private fun jsCopy(text: String): Unit =
    js("{ try { if (navigator.clipboard) navigator.clipboard.writeText(text); } catch (e) {} }")

actual fun nowMillis(): Long = jsNow().toLong()

actual fun todayEpochDay(): Long = (jsNow().toLong() - jsTzOffsetMinutes() * 60_000L) / 86_400_000L

actual fun utcOffsetMillis(millis: Long): Long = -jsTzOffsetAt(millis.toDouble()) * 60_000L

actual fun formatDateTime(millis: Long, lang: String): String = jsFormatDateTime(millis.toDouble(), lang)

actual fun formatDate(millis: Long, lang: String): String = jsFormatDate(millis.toDouble(), lang)

actual fun formatTime(millis: Long, lang: String): String = jsFormatTime(millis.toDouble(), lang)

actual fun systemRegion(): String? = jsRegion()?.takeIf { it.length == 2 }?.uppercase()

actual fun shareText(title: String, text: String): Boolean {
    jsCopy(text)
    return true
}

/** Browser preview only: NOT encrypted (the UI shows a warning banner). */
actual object SecurePlanStore {
    actual val encrypted: Boolean = false
    actual suspend fun read(id: String): String? = KeyValueStore.get("plan.$id")
    actual suspend fun write(id: String, plain: String) = KeyValueStore.put("plan.$id", plain)
    actual suspend fun delete(id: String) = KeyValueStore.put("plan.$id", null)
    actual suspend fun deleteAll() {
        KeyValueStore.keys("plan.").forEach { KeyValueStore.put(it, null) }
    }
}
