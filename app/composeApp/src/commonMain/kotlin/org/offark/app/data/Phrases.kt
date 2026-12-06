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

/**
 * data/frases-emergencia.json (repo root), bundled by tools/build-content.mjs as
 * files/content/frases-emergencia.json. Tools > "Frases de emergencia".
 */
@Serializable
data class PhraseLanguage(val code: String, val name: String = code, val dir: String = "ltr") {
    val rtl: Boolean get() = dir.equals("rtl", ignoreCase = true)
}

@Serializable
data class Phrase(
    val id: String,
    val category: String,
    val pictogram: String? = null,
    /** Only for the "numbers" category: the digits ("0".."10"). */
    val digit: String? = null,
    val text: Map<String, String> = emptyMap(),
    /** Language -> review note; a language listed here has not been checked by a native speaker. */
    val review: Map<String, String> = emptyMap(),
) {
    fun textIn(lang: String): String = text[lang] ?: text["en"] ?: id
    fun needsReview(lang: String): Boolean = review[lang]?.isNotBlank() == true
}

@Serializable
data class PhraseBook(
    val version: Int = 1,
    val generated: String? = null,
    @SerialName("note_es") val noteEs: String? = null,
    @SerialName("note_en") val noteEn: String? = null,
    val languages: List<PhraseLanguage> = emptyList(),
    /** Category id -> {es, en} label, in display order. */
    val categories: Map<String, Map<String, String>> = emptyMap(),
    val phrases: List<Phrase> = emptyList(),
) {
    fun note(uiLang: String) = if (uiLang == "es") noteEs else noteEn
    fun language(code: String): PhraseLanguage? = languages.firstOrNull { it.code == code }
    fun categoryName(id: String, uiLang: String): String =
        categories[id]?.let { it[uiLang] ?: it["en"] } ?: id
    fun phrasesIn(category: String): List<Phrase> = phrases.filter { it.category == category }

    /** True if any phrase in [lang] is still a machine/unreviewed translation. */
    fun needsReview(lang: String): Boolean = phrases.any { it.needsReview(lang) }

    /**
     * Phrases whose text in any of [langs] contains every word of [query] (case and Latin accents ignored),
     * in book order. Blank query -> empty list.
     */
    fun search(query: String, langs: Collection<String>): List<Phrase> {
        val terms = ContentRepository.normalize(query).split(' ', ',', '.', '?', '!', '¿', '¡').filter { it.isNotBlank() }
        if (terms.isEmpty()) return emptyList()
        return phrases.filter { p ->
            val hay = langs.joinToString(" | ") { ContentRepository.normalize(p.textIn(it)) }
            terms.all { it in hay }
        }
    }
}

/** Loaded phrase book + the two remembered language choices. */
@OptIn(ExperimentalResourceApi::class)
object Phrases {
    private val json = Json { ignoreUnknownKeys = true; isLenient = true; coerceInputValues = true }
    private const val MINE = "phrases.mine"
    private const val THEIRS = "phrases.theirs"
    private const val FAVS = "phrases.fav"

    var book by mutableStateOf<PhraseBook?>(null)
        private set

    suspend fun load(): PhraseBook {
        book?.let { return it }
        val b = runCatching { parse(Res.readBytes("files/content/frases-emergencia.json").decodeToString()) }
            .getOrDefault(PhraseBook())
        book = b
        return b
    }

    fun parse(text: String): PhraseBook = json.decodeFromString(PhraseBook.serializer(), text)

    // lazy: parse() is unit-tested without a platform store
    private val mineState by lazy { mutableStateOf(KeyValueStore.get(MINE)) }
    private val theirsState by lazy { mutableStateOf(KeyValueStore.get(THEIRS)) }

    /** "Mi idioma": stored choice (null = use the app language). */
    val mine: String? get() = mineState.value

    /** "Su idioma": last language chosen (null = not chosen yet). */
    val theirs: String? get() = theirsState.value

    fun mineOr(appLang: String): String = mine ?: appLang
    fun theirsOr(appLang: String, b: PhraseBook): String =
        theirs?.takeIf { b.language(it) != null }
            ?: b.languages.firstOrNull { it.code != mineOr(appLang) }?.code ?: "en"

    fun chooseMine(code: String) { mineState.value = code; KeyValueStore.put(MINE, code) }
    fun chooseTheirs(code: String) { theirsState.value = code; KeyValueStore.put(THEIRS, code) }

    // Favourites ("Mis frases"): phrase ids, comma-separated, in the order they were starred.
    private val favState by lazy { mutableStateOf(decodeFavs(KeyValueStore.get(FAVS))) }
    val favourites: List<String> get() = favState.value
    fun isFavourite(id: String) = id in favState.value
    fun toggleFavourite(id: String) {
        val now = if (id in favState.value) favState.value - id else favState.value + id
        favState.value = now
        KeyValueStore.put(FAVS, encodeFavs(now))
    }

    fun decodeFavs(raw: String?): List<String> = raw.orEmpty().split(',').map { it.trim() }.filter { it.isNotEmpty() }.distinct()
    fun encodeFavs(ids: List<String>): String? = ids.takeIf { it.isNotEmpty() }?.joinToString(",")

    /** "Borrar mis datos": the stored keys are wiped by prefix; reset what is held in memory too. */
    fun forget() {
        mineState.value = null; theirsState.value = null; favState.value = emptyList()
    }
}
