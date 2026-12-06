package org.offark.app.data

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import org.jetbrains.compose.resources.DrawableResource
import org.jetbrains.compose.resources.ExperimentalResourceApi
import org.offark.app.generated.resources.Res
import org.offark.app.generated.resources.allDrawableResources

/**
 * Pictogram board (F24): data/pictogramas.json (repo root), bundled by tools/build-content.mjs as
 * files/content/pictogramas.json. The words use the phrase book's 12 languages; the pictures are
 * OpenMoji (CC BY-SA 4.0) converted to drawable/picto_<id>.xml by tools/pictos/build-pictos.mjs.
 */
@Serializable
data class Pictogram(
    val id: String,
    val category: String,
    /** OpenMoji hexcode the drawable was made from (attribution / regeneration). */
    val openmoji: String = "",
    /** Phrase-book `pictogram` ids that show this picture next to the phrase. */
    val aliases: List<String> = emptyList(),
    val text: Map<String, String> = emptyMap(),
) {
    fun textIn(lang: String): String = text[lang] ?: text["en"] ?: id
}

@Serializable
data class PictogramBoard(
    val version: Int = 1,
    @SerialName("note_es") val noteEs: String? = null,
    @SerialName("note_en") val noteEn: String? = null,
    /** Language -> review note: a language listed here has not been checked by a native speaker. */
    val review: Map<String, String> = emptyMap(),
    /** Category id -> {es, en} label, in display order. */
    val categories: Map<String, Map<String, String>> = emptyMap(),
    val pictograms: List<Pictogram> = emptyList(),
    /** F39 "Lectura fácil": keyword rules that pick a pictogram for a guide step (see [StepPictoMatcher]). */
    @SerialName("guide_steps") val guideSteps: StepPictoRules = StepPictoRules(),
) {
    fun note(uiLang: String) = if (uiLang == "es") noteEs else noteEn
    fun needsReview(lang: String): Boolean = review[lang]?.isNotBlank() == true
    fun categoryName(id: String, uiLang: String): String = categories[id]?.let { it[uiLang] ?: it["en"] } ?: id
    fun inCategory(category: String): List<Pictogram> = pictograms.filter { it.category == category }
    fun byId(id: String): Pictogram? = pictograms.firstOrNull { it.id == id }

    /** The pictogram for a phrase-book `pictogram` id (same id, or listed in [Pictogram.aliases]). */
    fun forPhrase(pictogramId: String?): Pictogram? {
        if (pictogramId.isNullOrBlank()) return null
        return byId(pictogramId) ?: pictograms.firstOrNull { pictogramId in it.aliases }
    }

    /**
     * A short "sentence" built from several pictograms, in [lang]: words joined with spaces (no spaces for
     * Chinese), the trailing "!"/"?" of single words kept only on the last one. Used for TTS and the big card.
     */
    fun sentence(ids: List<String>, lang: String): String {
        val words = ids.mapNotNull { byId(it)?.textIn(lang)?.trim() }.filter { it.isNotEmpty() }
        if (words.size <= 1) return words.firstOrNull() ?: ""
        val cleaned = words.mapIndexed { i, w ->
            if (i == words.lastIndex) w
            else w.trimStart('¡', '¿').trimEnd('!', '?', '！', '？', '؟', ' ')
        }
        return cleaned.joinToString(if (lang == "zh") "" else " ")
    }
}

/** Loaded board + the sentence being built (not stored: nothing personal, gone when the app closes). */
@OptIn(ExperimentalResourceApi::class)
object Pictograms {
    private val json = Json { ignoreUnknownKeys = true; isLenient = true; coerceInputValues = true }
    const val MAX_SENTENCE = 8

    var board by mutableStateOf<PictogramBoard?>(null)
        private set

    /** Pictogram ids tapped in "Hacer una frase" mode, in order. */
    var sentence by mutableStateOf<List<String>>(emptyList())

    suspend fun load(): PictogramBoard {
        board?.let { return it }
        val b = runCatching { parse(Res.readBytes("files/content/pictogramas.json").decodeToString()) }
            .getOrDefault(PictogramBoard())
        board = b
        return b
    }

    fun parse(text: String): PictogramBoard = json.decodeFromString(PictogramBoard.serializer(), text)

    fun add(id: String) { if (sentence.size < MAX_SENTENCE) sentence = sentence + id }
    fun removeLast() { sentence = sentence.dropLast(1) }
    fun clear() { sentence = emptyList() }

    /** drawable/picto_<id>.xml, or null if the board names a pictogram that was not generated. */
    fun drawable(id: String): DrawableResource? = Res.allDrawableResources["picto_$id"]
}
