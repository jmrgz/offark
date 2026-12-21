package org.offark.app.data

import androidx.compose.runtime.mutableStateMapOf
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import org.offark.app.platform.KeyValueStore
import org.offark.app.platform.SecurePlanStore
import org.offark.app.platform.nowMillis

// ---------------------------------------------------------------------------
// ```form spec (YAML in the guide, converted to JSON by tools/build-content.mjs)
// ---------------------------------------------------------------------------
@Serializable
data class FormField(val key: String, val label: String = key, val type: String = "text", val hint: String? = null)

@Serializable
data class FormSection(val title: String = "", val repeat: Boolean = false, val fields: List<FormField> = emptyList()) {
    /** Language-independent key of a repeatable section: keys are the same in every language. */
    val listKey: String get() = "list:" + (fields.firstOrNull()?.key ?: title)
}

@Serializable
data class FormSpec(val sections: List<FormSection> = emptyList())

// ---------------------------------------------------------------------------
// What the user typed. Stored as JSON, encrypted on Android (SecurePlanStore).
// ---------------------------------------------------------------------------
@Serializable
data class StoredPlan(
    val version: Int = 1,
    val updated: Long = 0,
    val values: Map<String, String> = emptyMap(),
    val lists: Map<String, List<Map<String, String>>> = emptyMap(),
) {
    val isEmpty: Boolean
        get() = values.values.all { it.isBlank() || it == "false" } &&
            lists.values.all { items -> items.all { item -> item.values.all { it.isBlank() || it == "false" } } }
}

object PlanStore {
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    private const val UPDATED = "planupd." // plain timestamps only (no personal data) for the Home card

    /** Plan id -> last update time, observable by the UI. */
    val updated = mutableStateMapOf<String, Long>().apply {
        KeyValueStore.keys(UPDATED).forEach { k -> KeyValueStore.get(k)?.toLongOrNull()?.let { put(k.removePrefix(UPDATED), it) } }
    }

    val encrypted: Boolean get() = SecurePlanStore.encrypted

    suspend fun load(id: String): StoredPlan? =
        SecurePlanStore.read(id)?.let { runCatching { json.decodeFromString<StoredPlan>(it) }.getOrNull() }

    suspend fun save(id: String, values: Map<String, String>, lists: Map<String, List<Map<String, String>>>): StoredPlan {
        val plan = StoredPlan(updated = nowMillis(), values = values, lists = lists)
        SecurePlanStore.write(id, json.encodeToString(StoredPlan.serializer(), plan))
        if (plan.isEmpty) {
            updated.remove(id); KeyValueStore.put(UPDATED + id, null)
        } else {
            updated[id] = plan.updated; KeyValueStore.put(UPDATED + id, plan.updated.toString())
        }
        return plan
    }

    /** "Borrar mis datos": every plan (and its key on Android), my map points and routes + checklist ticks + saved positions (tools, map). */
    suspend fun deleteAll() {
        // My points, routes and a recording in progress (maps M2): stop recording first, so nothing is written after the wipe.
        org.offark.app.maps.mine.MyMap.forget()
        SecurePlanStore.deleteAll()
        KeyValueStore.put("messages.hadIdentity", null) // the messaging key went too: a new one is expected
        KeyValueStore.keys(UPDATED).forEach { KeyValueStore.put(it, null) }
        updated.clear()
        AppSettings.clearAllChecks()
        org.offark.app.tools.ToolsData.clearAll() // also the manual place and the map's "return point" (tools.mark)
        org.offark.app.tools.SecureLocation.forget() // last GPS fix and last map camera (encrypted, maps M2b)
        org.offark.app.maps.MapZones.forgetPosition() // last map position; installed map zones are NOT deleted
        MedicalCardData.updateShowOnLockScreen(false)
        KeyValueStore.keys("phrases.").forEach { KeyValueStore.put(it, null) }
        Phrases.forget() // language choices and favourite phrases held in memory
    }

    /** Plain-text export of the filled-in fields only (for "share as text"). */
    fun toText(title: String, spec: FormSpec, plan: StoredPlan, yes: String, updatedLine: String?): String = buildString {
        appendLine(title)
        if (updatedLine != null) appendLine(updatedLine)
        for (section in spec.sections) {
            val block = StringBuilder()
            if (section.repeat) {
                plan.lists[section.listKey].orEmpty().forEachIndexed { i, item ->
                    val lines = section.fields.mapNotNull { f -> fieldLine(f, item[f.key], yes) }
                    if (lines.isNotEmpty()) {
                        block.appendLine("${i + 1}.")
                        lines.forEach { block.appendLine("   $it") }
                    }
                }
            } else {
                section.fields.mapNotNull { f -> fieldLine(f, plan.values[f.key], yes) }.forEach { block.appendLine(it) }
            }
            if (block.isNotEmpty()) {
                appendLine()
                appendLine("== ${section.title} ==")
                append(block)
            }
        }
    }.trimEnd()

    private fun fieldLine(f: FormField, v: String?, yes: String): String? = when {
        v.isNullOrBlank() -> null
        f.type == "checkbox" -> if (v == "true") "${f.label}: $yes" else null
        else -> "${f.label}: ${v.trim()}"
    }
}
