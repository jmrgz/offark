package org.offark.app.data

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import org.offark.app.platform.KeyValueStore
import org.offark.app.platform.systemLanguage

enum class LanguagePref(val code: String?) { SYSTEM(null), ES("es"), EN("en"), FR("fr"), PT("pt") }
enum class ThemePref { SYSTEM, LIGHT, DARK, NIGHT }

/** F39 "Texto grande" choices: normal, large, extra large. */
val TEXT_SCALES = listOf(1f, 1.25f, 1.5f)

/** Stored text scale -> one of [TEXT_SCALES] (anything else, e.g. a corrupted value, is 1). */
fun parseTextScale(raw: String?): Float =
    raw?.toFloatOrNull()?.let { f -> TEXT_SCALES.firstOrNull { kotlin.math.abs(it - f) < 0.01f } } ?: 1f

/** App settings and per-guide checklist state, persisted in [KeyValueStore]. */
object AppSettings {
    val supported = listOf("es", "en", "fr", "pt")

    var language by mutableStateOf(
        LanguagePref.entries.firstOrNull { it.name == KeyValueStore.get("language") } ?: LanguagePref.SYSTEM
    )
        private set
    var theme by mutableStateOf(
        ThemePref.entries.firstOrNull { it.name == KeyValueStore.get("theme") } ?: ThemePref.SYSTEM
    )
        private set
    var disclaimerAccepted by mutableStateOf(KeyValueStore.get("disclaimer") == "1")
        private set

    /** Effective content/UI language: explicit choice, else system if supported, else English. */
    val effectiveLanguage: String
        get() = language.code ?: systemLanguage().let { if (it in supported) it else "en" }

    fun updateLanguage(value: LanguagePref) { language = value; KeyValueStore.put("language", value.name) }
    fun updateTheme(value: ThemePref) { theme = value; KeyValueStore.put("theme", value.name) }

    /**
     * Home's moon button cycles light → dark → night (red on black) → light.
     * [systemDark] resolves SYSTEM to what is on screen now. Returns true when it just entered night mode.
     */
    fun cycleTheme(systemDark: Boolean): Boolean {
        val shown = when (theme) {
            ThemePref.SYSTEM -> if (systemDark) ThemePref.DARK else ThemePref.LIGHT
            else -> theme
        }
        val next = when (shown) {
            ThemePref.LIGHT -> ThemePref.DARK
            ThemePref.DARK -> ThemePref.NIGHT
            else -> ThemePref.LIGHT
        }
        updateTheme(next)
        return next == ThemePref.NIGHT
    }

    /** True the first time night mode is reached from the moon button (to explain what it is for). */
    fun takeNightExplanation(): Boolean {
        if (KeyValueStore.get(KEY_NIGHT_EXPLAINED) == "1") return false
        KeyValueStore.put(KEY_NIGHT_EXPLAINED, "1")
        return true
    }
    private const val KEY_NIGHT_EXPLAINED = "theme.nightExplained"

    // --- F39 "Texto grande": font scale for guides, on top of the system's own font size ---
    /** Choices offered in Settings: normal, large, extra large. */
    val textScales = TEXT_SCALES
    var textScale by mutableStateOf(parseTextScale(KeyValueStore.get(KEY_TEXT_SCALE)))
        private set

    fun updateTextScale(value: Float) {
        val v = parseTextScale(value.toString())
        textScale = v
        KeyValueStore.put(KEY_TEXT_SCALE, if (v == 1f) null else v.toString())
    }

    private const val KEY_TEXT_SCALE = "textScale"

    // --- F39 "Lectura fácil": guide steps as cards with a pictogram, more space and tap-to-listen ---
    var easyRead by mutableStateOf(KeyValueStore.get(KEY_EASY_READ) == "1")
        private set

    fun updateEasyRead(value: Boolean) {
        easyRead = value
        KeyValueStore.put(KEY_EASY_READ, if (value) "1" else null)
    }

    private const val KEY_EASY_READ = "easyRead"

    fun acceptDisclaimer() { disclaimerAccepted = true; KeyValueStore.put("disclaimer", "1") }

    // --- checklists -------------------------------------------------------
    private val checks = mutableStateMapOf<String, Boolean>()
    private fun checkKey(guideId: String, item: String) = "chk.$guideId.${stableHash(item)}"

    fun isChecked(guideId: String, item: String): Boolean {
        val k = checkKey(guideId, item)
        return checks.getOrPut(k) { KeyValueStore.get(k) == "1" }
    }

    fun setChecked(guideId: String, item: String, value: Boolean) {
        val k = checkKey(guideId, item)
        checks[k] = value
        KeyValueStore.put(k, if (value) "1" else null)
    }

    fun clearChecks(guideId: String) {
        val prefix = "chk.$guideId."
        for (k in KeyValueStore.keys(prefix)) KeyValueStore.put(k, null)
        checks.keys.filter { it.startsWith(prefix) }.forEach { checks[it] = false }
    }

    fun clearAllChecks() {
        for (k in KeyValueStore.keys("chk.")) KeyValueStore.put(k, null)
        checks.keys.toList().forEach { checks[it] = false }
    }

    /** FNV-1a, stable across platforms and runs (String.hashCode is too, but be explicit). */
    private fun stableHash(s: String): String {
        var h = 0x811c9dc5.toInt()
        for (c in s.trim()) { h = h xor c.code; h *= 0x01000193 }
        return (h.toLong() and 0xffffffffL).toString(16)
    }
}
