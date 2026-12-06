package org.offark.app.data

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import org.jetbrains.compose.resources.ExperimentalResourceApi
import org.offark.app.generated.resources.Res
import org.offark.app.platform.KeyValueStore
import org.offark.app.platform.systemRegion

/** One row of data/emergency-numbers.json (repo root), bundled by tools/build-content.mjs. */
@Serializable
data class CountryNumbers(
    val iso2: String,
    @SerialName("name_es") val nameEs: String = iso2,
    @SerialName("name_en") val nameEn: String = iso2,
    val general: String? = null,
    val police: String? = null,
    val ambulance: String? = null,
    val fire: String? = null,
    val notes: String? = null,
    val source: String? = null,
    val checked: String? = null,
) {
    fun name(lang: String) = if (lang == "es") nameEs else nameEn

    /** The number to show in one line ("usa el número de tu país: X"). */
    val primary: String? get() = general ?: police ?: ambulance
}

@Serializable
data class EmergencyData(
    val version: Int = 1,
    val generated: String? = null,
    @SerialName("note_es") val noteEs: String? = null,
    @SerialName("note_en") val noteEn: String? = null,
    val countries: List<CountryNumbers> = emptyList(),
) {
    fun note(lang: String) = if (lang == "es") noteEs else noteEn
    fun country(iso2: String?): CountryNumbers? = iso2?.let { c -> countries.firstOrNull { it.iso2.equals(c, true) } }
}

/** Emergency numbers + the user's country choice (default: device region, if it is in the table). */
@OptIn(ExperimentalResourceApi::class)
object EmergencyNumbers {
    private const val NONE = "-"
    private val json = Json { ignoreUnknownKeys = true; isLenient = true; coerceInputValues = true }

    var data by mutableStateOf<EmergencyData?>(null)
        private set

    /** Stored choice: ISO code, NONE for "no country", or null = not chosen yet (use device region). */
    private var stored by mutableStateOf(KeyValueStore.get("country"))

    suspend fun load(): EmergencyData {
        data?.let { return it }
        val d = runCatching {
            json.decodeFromString<EmergencyData>(Res.readBytes("files/content/emergency-numbers.json").decodeToString())
        }.getOrDefault(EmergencyData())
        data = d
        return d
    }

    val selectedIso: String?
        get() = when (val s = stored) {
            null -> systemRegion()?.takeIf { data?.country(it) != null }
            NONE -> null
            else -> s
        }

    val selected: CountryNumbers? get() = data?.country(selectedIso)

    fun select(iso2: String?) {
        stored = iso2 ?: NONE
        KeyValueStore.put("country", stored)
    }
}
