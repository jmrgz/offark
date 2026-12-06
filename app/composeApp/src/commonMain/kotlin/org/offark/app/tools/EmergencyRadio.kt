package org.offark.app.tools

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import org.jetbrains.compose.resources.ExperimentalResourceApi
import org.offark.app.generated.resources.Res
import org.offark.app.maps.PlaceList
import org.offark.app.platform.KeyValueStore
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sqrt

/*
 * F42: emergency radio per country. data/emergency-radio.json (repo root) is bundled as-is by
 * tools/build-content.mjs. Free texts are in English with optional Spanish twins (`*_es`); `fm` is the
 * other way round (Spanish, with `fm_en`). `uncertain` marks a country with data not confirmed on an
 * official source; `unverified` (optional) says which items exactly: broadcaster, role, fm, mw, lw, sw.
 */

/** One row of data/emergency-radio.json. */
@Serializable
data class RadioCountry(
    val iso2: String,
    @SerialName("name_es") val nameEs: String = iso2,
    @SerialName("name_en") val nameEn: String = iso2,
    val broadcaster: String? = null,
    @SerialName("broadcaster_es") val broadcasterEs: String? = null,
    @SerialName("emergency_role") val role: String? = null,
    @SerialName("emergency_role_es") val roleEs: String? = null,
    val fm: String? = null,
    @SerialName("fm_en") val fmEn: String? = null,
    @SerialName("mw_khz") val mwKhz: List<Double>? = null,
    @SerialName("lw_khz") val lwKhz: List<Double>? = null,
    @SerialName("sw_khz") val swKhz: List<Double>? = null,
    val other: String? = null,
    @SerialName("other_es") val otherEs: String? = null,
    val notes: String? = null,
    @SerialName("notes_es") val notesEs: String? = null,
    val uncertain: Boolean = false,
    val unverified: List<String>? = null,
    val source: String? = null,
    val source2: String? = null,
    val checked: String? = null,
) {
    fun name(lang: String) = if (lang == "es") nameEs else nameEn
    fun broadcaster(lang: String) = pick(lang, broadcasterEs, broadcaster)
    fun role(lang: String) = pick(lang, roleEs, role)
    fun fm(lang: String) = if (lang == "es") fm ?: fmEn else fmEn ?: fm
    fun other(lang: String) = pick(lang, otherEs, other)
    fun notes(lang: String) = pick(lang, notesEs, notes)

    /**
     * True when [item] (broadcaster, role, fm, mw, lw, sw) is not confirmed. Without an explicit
     * `unverified` list, an uncertain country flags its frequencies (the most likely to be wrong).
     */
    fun isUnverified(item: String): Boolean =
        if (unverified != null) item in unverified else uncertain && item in FREQ_ITEMS

    /** Bands with data, in the order shown: FM, MW, LW, SW. */
    val hasAnyBand: Boolean get() = !fm.isNullOrBlank() || !mwKhz.isNullOrEmpty() || !lwKhz.isNullOrEmpty() || !swKhz.isNullOrEmpty()

    private fun pick(lang: String, es: String?, en: String?) = if (lang == "es") es ?: en else en ?: es

    companion object {
        val FREQ_ITEMS = setOf("fm", "mw", "lw", "sw")

        /** "870 kHz", "6180 kHz" — whole numbers without decimals. */
        fun khz(v: Double): String = if (v == kotlin.math.floor(v)) "${v.toLong()} kHz" else "$v kHz"
    }
}

@Serializable
data class RadioData(
    val version: Int = 1,
    val generated: String? = null,
    @SerialName("note_es") val noteEs: String? = null,
    @SerialName("note_en") val noteEn: String? = null,
    val countries: List<RadioCountry> = emptyList(),
) {
    fun note(lang: String) = if (lang == "es") noteEs else noteEn
    fun country(iso2: String?): RadioCountry? = iso2?.let { c -> countries.firstOrNull { it.iso2.equals(c, true) } }
}

/** Where the country shown by default comes from (strongest first). */
enum class RadioFrom { CHOSEN, GPS, SETTINGS, MAP, NONE }

object EmergencyRadio {
    private const val KEY = "radio.country"

    var data by mutableStateOf<RadioData?>(null)
        private set

    @OptIn(ExperimentalResourceApi::class)
    suspend fun load(): RadioData {
        data?.let { return it }
        val d = runCatching { RadioRules.parse(Res.readBytes("files/content/emergency-radio.json").decodeToString()) }.getOrDefault(RadioData())
        data = d
        return d
    }

    /** Country picked by hand in this tool (it wins over every guess), or null. */
    var chosen by mutableStateOf(KeyValueStore.get(KEY))
        private set

    fun choose(iso2: String?) { chosen = iso2; KeyValueStore.put(KEY, iso2) }
}

/** Pure rules of the Radio tool (no stored state, so unit tests can use them). */
object RadioRules {
    private val json = Json { ignoreUnknownKeys = true; isLenient = true; coerceInputValues = true }

    fun parse(text: String): RadioData = runCatching { json.decodeFromString<RadioData>(text) }.getOrDefault(RadioData())

    /**
     * The country to show first. Order: picked by hand here, then where the last GPS fix was (the radio
     * you can hear is the local one, also when travelling), then the app country (settings, or the
     * phone's region), then the last map position. Only countries in the table count.
     */
    fun pick(chosen: String?, gps: String?, settings: String?, map: String?, available: Set<String>): Pair<String?, RadioFrom> {
        fun ok(c: String?) = c?.uppercase()?.takeIf { it in available }
        ok(chosen)?.let { return it to RadioFrom.CHOSEN }
        ok(gps)?.let { return it to RadioFrom.GPS }
        ok(settings)?.let { return it to RadioFrom.SETTINGS }
        ok(map)?.let { return it to RadioFrom.MAP }
        return null to RadioFrom.NONE
    }

    /**
     * ISO code of the table country at a point, offline: the country box of the bundled place list
     * (matched by name), else the nearest country centre if it is closer than [maxKm]. Null at sea or in
     * a country that is not in the table.
     */
    fun countryAt(lat: Double, lon: Double, places: PlaceList?, countries: List<RadioCountry>, maxKm: Double = 400.0): String? {
        val place = places?.countryAt(lat, lon)
        if (place != null) {
            val names = setOf(place.nameEs.lowercase(), place.nameEn.lowercase())
            return countries.firstOrNull { it.nameEs.lowercase() in names || it.nameEn.lowercase() in names }?.iso2
        }
        return countries.mapNotNull { c -> Countries.CENTROIDS[c.iso2]?.let { c.iso2 to km(lat, lon, it.first, it.second) } }
            .filter { it.second <= maxKm }.minByOrNull { it.second }?.first
    }

    private fun km(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double {
        var dLon = abs(lon2 - lon1); if (dLon > 180) dLon = 360 - dLon
        val x = dLon * cos((lat1 + lat2) / 2 * PI / 180)
        val y = lat2 - lat1
        return sqrt(x * x + y * y) * 111.32
    }
}
